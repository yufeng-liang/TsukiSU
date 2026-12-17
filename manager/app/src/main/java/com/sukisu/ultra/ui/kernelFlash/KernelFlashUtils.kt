package com.sukisu.ultra.ui.kernelFlash

import android.content.Context
import android.net.Uri
import com.sukisu.ultra.ui.kernelFlash.state.HorizonKernelState
import java.util.concurrent.atomic.AtomicReference

object KernelFlashStateHolder {
    var currentState: HorizonKernelState? = null
    var currentUri: Uri? = null
    var currentSlot: String? = null
    var currentKpmPatchEnabled: Boolean = false
    var currentKpmUndoPatch: Boolean = false

    fun clear() {
        currentState = null
        currentUri = null
        currentSlot = null
        currentKpmPatchEnabled = false
        currentKpmUndoPatch = false
    }
}

/**
 * 刷写会话的磁盘持久化。
 *
 * 背景：刷写跑在普通子线程里，进程一旦被系统回收、崩溃或被杀，内存里的进行中状态
 * 就全丢了。这里把「进行中 / 步骤 / 进度 / 结束结果」写进 SharedPreferences：
 * - 任务真正跑完（成功、失败、取消）时一定会覆盖写结束态，进行中标记随之清除；
 * - 只有进程没走到结束路径就死掉，残留的才是 [STATE_RUNNING]，下次进页据此提示
 *   「上次刷写未正常结束」，提醒用户先确认当前内核可用。
 *
 * 不引入新依赖，用应用私有 SharedPreferences；关键写入用 commit() 同步落盘，
 * 避免 apply() 的异步写在进程被杀前来不及刷盘。
 */
object KernelFlashSessionStore {

    private const val PREFS = "kernel_flash_session"

    /** 任务尚未走到结束路径：成功 / 失败 / 取消都会把它覆盖掉。 */
    const val STATE_RUNNING = "running"

    /** 任务正常结束（内核已写入）。 */
    const val STATE_SUCCESS = "success"

    /** 任务以错误结束。 */
    const val STATE_FAILED = "failed"

    /** 用户主动取消，未当成成功。 */
    const val STATE_CANCELED = "canceled"

    private const val KEY_STATE = "state"
    private const val KEY_STEP = "current_step"
    private const val KEY_PROGRESS = "progress"
    private const val KEY_UPDATED_AT = "updated_at"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** 刷写真正启动时落一条「进行中」；之后每步更新步骤与进度。 */
    fun markRunning(context: Context, step: String, progress: Float) {
        runCatching {
            prefs(context).edit()
                .putString(KEY_STATE, STATE_RUNNING)
                .putString(KEY_STEP, step)
                .putFloat(KEY_PROGRESS, progress)
                .putLong(KEY_UPDATED_AT, System.currentTimeMillis())
                .commit()
        }
    }

    /** 刷写过程中刷新步骤 / 进度，供下次进页读到上次停在哪一步。 */
    fun updateStepProgress(context: Context, step: String, progress: Float) {
        runCatching {
            prefs(context).edit()
                .putString(KEY_STEP, step)
                .putFloat(KEY_PROGRESS, progress)
                .putLong(KEY_UPDATED_AT, System.currentTimeMillis())
                .apply()
        }
    }

    /** 结束路径统一走这里：覆盖写成结束态并清掉进行中标记，避免下次误报中断。 */
    private fun finish(context: Context, result: String) {
        runCatching {
            prefs(context).edit()
                .putString(KEY_STATE, result)
                .remove(KEY_STEP)
                .remove(KEY_PROGRESS)
                .putLong(KEY_UPDATED_AT, System.currentTimeMillis())
                .commit()
        }
    }

    fun markSuccess(context: Context) = finish(context, STATE_SUCCESS)

    fun markFailed(context: Context) = finish(context, STATE_FAILED)

    fun markCanceled(context: Context) = finish(context, STATE_CANCELED)

    /**
     * 上次记录仍是「进行中」即视为被中断：没有任何结束路径会把状态留在 running。
     * 读失败按「没中断」处理，不让存储异常挡住刷写页。
     */
    fun isInterrupted(context: Context): Boolean {
        val raw = runCatching {
            prefs(context).getString(KEY_STATE, null)
        }.getOrNull() ?: return false
        return raw == STATE_RUNNING
    }
}

/**
 * 进程级刷写互斥锁：单飞（single-flight）兜底，防止旧 worker 尚未结束时
 * 重进页面再发起一个并发刷写会话。锁只在内存中，进程被回收后随进程一起消失，
 * 磁盘侧的中断残留仍由 [KernelFlashSessionStore] 负责提示。
 */
object KernelFlashGlobalLock {
    private val holder = AtomicReference<HorizonKernelState?>(null)

    /** 尝试获取锁；已有其他刷写会话持锁时返回 false。 */
    fun tryAcquire(state: HorizonKernelState): Boolean = holder.compareAndSet(null, state)

    /** 释放锁；仅当持有者匹配时才清空，避免误释放后续会话持有的锁。 */
    fun release(state: HorizonKernelState) {
        holder.compareAndSet(state, null)
    }
}
