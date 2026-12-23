package com.sukisu.ultra.ai

import com.sukisu.ultra.ai.api.AiModuleFlashPhase
import com.sukisu.ultra.ai.api.AiModuleFlashState

/** 后台任务的通用状态；对齐宿主刷入任务的终态口径。 */
enum class AiBackgroundTaskStatus {
    /** 正在执行（下载 / 刷入阶段）。 */
    RUNNING,

    /** 正常完成。 */
    SUCCEEDED,

    /** 执行失败。 */
    FAILED,

    /** 被用户取消或中断。 */
    CANCELLED,
}

/**
 * 面板里展示的一条后台任务，与具体宿主实现解耦。
 *
 * @param id 任务唯一标识，取消 / 去重都按它走。
 * @param title 展示名（模块包名 / 文件名等）。
 * @param status 通用状态。
 * @param progress 0-100；无法给出确定进度时为 null。
 * @param log 可滚动的完整日志（宿主已截断的尾部）。
 * @param canCancel 当前阶段是否允许取消。
 * @param cancelHint 不可取消时给用户的说明；可取消时为空。
 * @param startedAt 开始时间（口径与宿主状态一致，uptimeMillis）。
 * @param finishedAt 结束时间；0 表示仍在进行或未记录。
 * @param raw 宿主原始状态快照；面板需要读阶段专属字段时可取，纯展示不依赖它。
 */
data class AiBackgroundTask(
    val id: String,
    val title: String,
    val status: AiBackgroundTaskStatus,
    val progress: Int?,
    val log: String,
    val canCancel: Boolean,
    val cancelHint: String,
    val startedAt: Long,
    val finishedAt: Long,
    val raw: AiModuleFlashState?,
)

/** 状态对应的中文标签，双主题面板共用。 */
internal fun AiBackgroundTask.statusLabel(): String = when (status) {
    AiBackgroundTaskStatus.RUNNING -> "进行中"
    AiBackgroundTaskStatus.SUCCEEDED -> "已完成"
    AiBackgroundTaskStatus.FAILED -> "失败"
    AiBackgroundTaskStatus.CANCELLED -> "已取消"
}

/** 状态 + 进度的一句话副标题；无确定进度时只给状态。 */
internal fun AiBackgroundTask.progressLabel(): String = when (status) {
    AiBackgroundTaskStatus.RUNNING -> if (progress != null) "$progress%" else "进行中"
    AiBackgroundTaskStatus.SUCCEEDED -> "已完成"
    AiBackgroundTaskStatus.FAILED -> "失败"
    AiBackgroundTaskStatus.CANCELLED -> "已取消"
}

/** 宿主刷入状态 → 通用后台任务；null（从没有过任务）映射为 null。 */
fun AiModuleFlashState?.toBackgroundTask(): AiBackgroundTask? {
    val state = this ?: return null
    val status = when (state.phase) {
        AiModuleFlashPhase.DOWNLOADING,
        AiModuleFlashPhase.FLASHING,
        -> AiBackgroundTaskStatus.RUNNING

        AiModuleFlashPhase.SUCCESS -> AiBackgroundTaskStatus.SUCCEEDED
        AiModuleFlashPhase.FAILED -> AiBackgroundTaskStatus.FAILED
        AiModuleFlashPhase.CANCELLED -> AiBackgroundTaskStatus.CANCELLED
    }
    // 只有下载阶段可撤：刷入阶段脚本已经在改分区，中途中断可能留下半成品，宿主 cancel 也返回 false。
    val canCancel = state.phase == AiModuleFlashPhase.DOWNLOADING
    val cancelHint = when (state.phase) {
        AiModuleFlashPhase.FLASHING -> "刷入阶段不可中断，请等待脚本执行结束"
        AiModuleFlashPhase.SUCCESS,
        AiModuleFlashPhase.FAILED,
        AiModuleFlashPhase.CANCELLED,
        -> ""

        AiModuleFlashPhase.DOWNLOADING -> ""
    }
    val title = state.displayName
        .ifBlank { state.moduleId.ifBlank { state.id } }
    val progress = state.progress.coerceIn(0, 100).takeIf { state.isRunning }
    val log = state.error.ifBlank { state.text }
    return AiBackgroundTask(
        id = state.id,
        title = title,
        status = status,
        progress = progress,
        log = log,
        canCancel = canCancel,
        cancelHint = cancelHint,
        startedAt = state.startedAt,
        finishedAt = state.finishedAt,
        raw = state,
    )
}

/** 顶栏后台任务入口是否显示：只在存在进行中的任务时显示，没有任务或全部结束后隐藏。 */
fun hasRunningBackgroundTask(state: AiModuleFlashState?): Boolean =
    state?.toBackgroundTask()?.status == AiBackgroundTaskStatus.RUNNING

/**
 * 历史聚合：把上一版任务列表与当前宿主状态合并。
 *
 * - 按 id 去重，同一任务以最新快照覆盖旧条目；
 * - 当前任务排在最前，其余历史按原有顺序保留；
 * - 只保留最近 [maxHistory] 条终态 + 当前任务，避免面板无限堆积。
 */
fun mergeBackgroundTasks(
    previous: List<AiBackgroundTask>,
    current: AiModuleFlashState?,
    maxHistory: Int = 10,
): List<AiBackgroundTask> {
    val currentTask = current?.toBackgroundTask() ?: return previous
    val byId = LinkedHashMap<String, AiBackgroundTask>()
    previous.forEach { byId[it.id] = it }
    byId[currentTask.id] = currentTask

    val rest = byId.values.filter { it.id != currentTask.id }.takeLast(maxHistory)
    return listOf(currentTask) + rest
}
