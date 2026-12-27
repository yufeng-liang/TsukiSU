package com.sukisu.ultra.ui.screen.upload

import com.sukisu.ultra.R
import com.sukisu.ultra.ui.util.ContributionText
import com.sukisu.ultra.ui.util.ModuleContribution
import com.sukisu.ultra.ui.util.text

/**
 * 「从 GitHub 仓库获取」弹窗轮询 status.json 时，**一轮状态判定**的结果。
 *
 * 为什么从 `RepoImportController.poll()` 里抽出来：网络请求、`delay`、协程取消与超时都绑在
 * 协程编排上，纯 JVM 单测很难稳定驱动；而最容易写错、也真出过回归的恰恰是判定本身
 * （choose 提交后读到旧 choose 又把用户打回候选页）。[decideRepoImportPoll] 是不碰
 * Android / 网络 / 协程的纯函数：喂进一轮 [ModuleContribution.RepoImportStatus]（可为 null），
 * 返回这一轮该做什么；Controller 只负责把结果写回 Compose 状态、回调 onReady 与判超时。
 *
 * 整个层级随接口一起标 `internal`：Kotlin 接口成员不能再单独写 `internal`（编译器不允许），
 * 但接口本身 internal 后，外部模块无法引用接口及其嵌套子类型，可见性边界仍是同模块。
 *
 * 各子类型与弹窗阶段的对应关系：
 * - [Wait]：继续转圈轮询（WORKING）；
 * - [ShowCandidates]：进入候选页（CHOOSE）；
 * - [ChooseRequired] / [NotReady] / [Failed]：进入错误页（ERROR），错误文案已本地化；
 * - [Ready]：校验通过，携带 [RemoteZip] 与模块字段回调父级。
 */
internal sealed interface RepoImportPollStep {

    /**
     * 本轮没有终态、也没有可展示的候选：继续按间隔轮询。
     *
     * 覆盖：status 为 null（404 / 镜像未缓存 / 网络抖动 / 脏 JSON）、queued / resolving /
     * archiving 等中间态、未知 state，以及 **choose 提交后（allowChoose=false）读到的旧 choose**
     * ——后者绝不能再把界面打回候选页。
     */
    object Wait : RepoImportPollStep

    /** 首次轮询读到 choose 且候选非空：展示候选列表。 */
    data class ShowCandidates(
        val candidates: List<ModuleContribution.RepoImportCandidate>,
    ) : RepoImportPollStep

    /** choose 状态但候选为空：提示先选一个 Release 资产（choose_required）。 */
    data class ChooseRequired(val error: ContributionText) : RepoImportPollStep

    /** ready 且 module.id / sha256 / size 全部合法：携带构造好的 [RemoteZip] 与模块字段。 */
    data class Ready(
        val remoteZip: RemoteZip,
        val module: ModuleContribution.RepoImportModule,
    ) : RepoImportPollStep

    /** ready 但 module 缺失、id 空白、sha256 形状不对或 size<=0：提示包还没准备好（not_ready）。 */
    data class NotReady(val error: ContributionText) : RepoImportPollStep

    /** error / failed 终态：[error] 已经过 [ModuleContribution.repoImportErrorCopy] 本地化映射。 */
    data class Failed(val error: ContributionText) : RepoImportPollStep
}

/** ready 时对 sha256 的形状校验：64 位小写十六进制（与 ModuleContribution 内 proof 的同一条正则口径）。 */
internal val REPO_IMPORT_SHA256_RE = Regex("^[0-9a-f]{64}$")

/**
 * 判定一轮 status.json 轮询结果该做什么（纯函数，无副作用）。
 *
 * @param status 本轮读到的状态；null 表示这一轮没读到合法 JSON，按继续等待处理。
 * @param allowChoose 是否允许把 choose 当作「展示候选」。只有 prepare 后的首次轮询传 true；
 *   用户在候选页选定并成功调用 /choose 后传 false——此时服务端可能还没把 status.json 从
 *   choose 翻成 resolving（通常 10~40s），这段时间读到的旧 choose 必须按 [RepoImportPollStep.Wait]
 *   处理，否则轮询提前结束、用户被迫重点一次。
 * @param ticket 当前票据，用于构造 [RemoteZip]（同时是 status.json 分支名与提交凭据）。
 * @param fallbackRepoUrl status.repo 缺失/空白时回退的仓库地址，由 Controller 传入用户输入
 *   （调用前已 trim）；status.repo 是 Actions 写入的完整仓库 URL（如
 *   https://github.com/owner/repo），正常情况下优先用它。
 */
internal fun decideRepoImportPoll(
    status: ModuleContribution.RepoImportStatus?,
    allowChoose: Boolean,
    ticket: String,
    fallbackRepoUrl: String,
): RepoImportPollStep {
    // 没读到状态（404 分支未推、镜像未缓存、网络抖动、脏 JSON）：一律继续等。
    if (status == null) return RepoImportPollStep.Wait

    if (status.isChoose) {
        // choose 后 Worker 已把票据记为 chosen，但新派发的 Actions 还没把 status.json
        // 从 choose 改成 resolving；allowChoose=false 时读到旧 choose 不能退回候选页，
        // 也不能因为候选列表为空就报 choose_required，要一直等到 ready/error/超时。
        if (!allowChoose) return RepoImportPollStep.Wait
        if (status.candidates.isEmpty()) {
            return RepoImportPollStep.ChooseRequired(
                text(R.string.module_upload_repo_import_choose_required),
            )
        }
        return RepoImportPollStep.ShowCandidates(status.candidates)
    }

    if (status.isReady) {
        val module = status.module
        val sha = status.sha256.trim().lowercase()
        // 客户端只做形状与正数校验：真正的哈希复核在 Worker submit 时从 status.json 重做，
        // 这里放行一个坏字段只会让用户走到下一步才失败，所以缺任何一格都按「还没准备好」处理。
        if (module == null || module.id.isBlank() ||
            !REPO_IMPORT_SHA256_RE.matches(sha) || status.size <= 0L
        ) {
            return RepoImportPollStep.NotReady(
                text(R.string.module_upload_repo_import_not_ready),
            )
        }
        val remote = RemoteZip(
            ticket = ticket,
            // status.repo 是 Actions 写入的完整仓库 URL；缺失时回退用户输入。
            repoUrl = status.repo.takeIf { it.isNotBlank() } ?: fallbackRepoUrl,
            sha256 = sha,
            size = status.size,
        )
        return RepoImportPollStep.Ready(remote, module)
    }

    if (status.isError) {
        // status.json 是 GET 来的固定文件，HTTP 状态恒为 200（失败写在 state=error/failed 里），
        // 所以这里固定传 200，只把服务端机器码与原话交给统一映射。
        return RepoImportPollStep.Failed(
            ModuleContribution.repoImportErrorCopy(
                status = 200,
                code = status.code.ifBlank { null },
                serverError = status.message.ifBlank { null },
            ),
        )
    }

    // queued / resolving / archiving：继续等。
    // 其余未在本弹窗处理的 state（例如提交归档后才出现的 done，由 ViewModel 的
    // pollRemoteArchive 负责）同样不提前结束，继续轮询直到超时或终态。
    return RepoImportPollStep.Wait
}
