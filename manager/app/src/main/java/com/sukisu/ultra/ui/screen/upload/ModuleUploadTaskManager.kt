package com.sukisu.ultra.ui.screen.upload

import android.util.Log
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.util.BatchLimits
import com.sukisu.ultra.ui.util.BatchSubmitResult
import com.sukisu.ultra.ui.util.BatchZip
import com.sukisu.ultra.ui.util.ContributionText
import com.sukisu.ultra.ui.util.ModuleContribution
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 正在进行的上传任务状态。
 *
 * [inFlight] 为真时 [bytesSent] / [totalBytes] 是真实字节进度（计数请求体逐块上报）；
 * 任务落定后 [result] 带回整批结果（成功清单 / 失败原因 / 逐枚明细），[inFlight] 转假。
 * [submittedUid] / [submittedNonce] 是发起这一批时的身份与口令，结果落定时回填用，
 * 这样页面重建后新 ViewModel 不需要再从内存里找旧上下文。
 */
data class UploadTaskState(
    val inFlight: Boolean = false,
    val bytesSent: Long = 0L,
    val totalBytes: Long = 0L,
    val result: BatchSubmitResult? = null,
    val submittedUid: String = "",
    val submittedNonce: String = "",
)

/**
 * 进程级上传任务管理器。
 *
 * 背景：上传协程原先绑在 ViewModel 生命周期上，切后台 / 锁屏 / 页面重建后屏幕销毁，
 * 协程跟着取消，回来上传就没了。这里把真正的 multipart 上传挪到独立作用域：
 *
 * - 作用域是 [SupervisorJob] + [Dispatchers.IO]，不挂在任何 ViewModel / 屏幕上；
 * - 状态留在本对象的 [state] 里，页面重建后新 ViewModel 直接 attach 回当前进度继续显示；
 * - 单例只在进程内存里活：进程被系统真正杀掉后状态随之消失，不存在跨进程续传
 *   （服务端接口也不支持断点续传，见批次回报说明）；重新进入页面时草稿里的包还在，
 *   用户可以重发。
 *
 * 刻意不引前台 Service：上传是短时间批量动作（整批预算 180 秒），为它常驻一个前台
 * 通知与权限成本不匹配；进程被回收时本就允许任务中断，重进页面按「上次上传中断」处理。
 */
object ModuleUploadTaskManager {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow(UploadTaskState())
    val state: StateFlow<UploadTaskState> = _state.asStateFlow()

    private var job: Job? = null

    /** 取当前状态：页面重建后 attach 用，不订阅也能读到在飞进度。 */
    fun current(): UploadTaskState = _state.value

    /**
     * 启动一次批量上传。
     *
     * 已经有任务在飞时直接忽略（重复点击不另起一路）；人机校验令牌由上层在调用前取好，
     * 这里只负责把 multipart 发出去并回报字节进度。
     */
    fun start(
        modules: List<BatchZip>,
        uid: String,
        nickname: String,
        nonce: String,
        turnstileToken: String,
        limits: BatchLimits?,
        sessionToken: String?,
    ) {
        if (_state.value.inFlight) return
        _state.update {
            it.copy(
                inFlight = true,
                bytesSent = 0L,
                totalBytes = 0L,
                result = null,
                submittedUid = uid,
                submittedNonce = nonce,
            )
        }
        job = scope.launch {
            try {
                val settled = ModuleContribution.submitBatch(
                    modules = modules,
                    uid = uid,
                    nickname = nickname,
                    nonce = nonce,
                    turnstileToken = turnstileToken,
                    limits = limits,
                    sessionToken = sessionToken,
                    onProgress = { sent, total ->
                        _state.update { s -> s.copy(bytesSent = sent, totalBytes = total) }
                    },
                )
                _state.update { it.copy(inFlight = false, result = settled) }
            } catch (e: CancellationException) {
                // 用户主动取消 / 页面被销毁打断：落定成「无结果」，不再带着半截结果写界面。
                _state.update { it.copy(inFlight = false, result = null) }
                throw e
            } catch (e: Throwable) {
                // 意外异常（读盘失败、OutOfMemory 等）：submitBatch 内部已把网络类错误收成
                // 失败结果，走到这里的都是它没料到的。这里必须落定成一个失败结果——作用域
                // 是 SupervisorJob 且不挂在界面上，漏出去就是「上传卡在进行中」+ 进程崩溃。
                Log.w("UploadTask", "submitBatch threw", e)
                _state.update {
                    it.copy(
                        inFlight = false,
                        result = BatchSubmitResult(
                            ok = false,
                            prUrl = null,
                            modules = emptyList(),
                            message = ContributionText.Res(R.string.module_upload_request_failed),
                        ),
                    )
                }
            }
        }
    }

    /**
     * 取消在飞任务。
     *
     * 只取消本管理器持有的那次上传；取消后任务状态落定为「无结果」，上层按取消提示处理。
     */
    fun cancel() {
        job?.cancel()
        job = null
        if (_state.value.inFlight) {
            _state.update { it.copy(inFlight = false, result = null) }
        }
    }

    /** 结果已被界面消费后清掉：避免下次进页面把上一批结果又画出来。 */
    fun consumeResult() {
        _state.update { it.copy(result = null) }
    }
}
