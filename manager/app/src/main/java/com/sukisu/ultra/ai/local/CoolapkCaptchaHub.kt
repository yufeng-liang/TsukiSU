package com.sukisu.ultra.ai.local

import android.content.Context
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * 验证码的「请求方 ↔ 界面」中转站。
 *
 * 网络层命中易盾挑战时让请求挂在这里，由 [prompt] 通知聊天页弹出验证窗口；
 * 用户验完后界面把 validate 交回来，凭证落盘，原请求继续往下跑。
 *
 * 只有界面挂载过（[attach]）才会等：后台、导出、定时任务这些没有人在看的时候，
 * 干等两分钟毫无意义，直接按失败返回，让工具把「去验证」写进错误提示里。
 */
internal object CoolapkCaptchaHub {

    /** 一次待验证的请求；id 用来区分「重开了一次」，界面按它丢弃过期的回调 */
    data class Prompt(val id: Long, val challenge: CoolapkCaptchaChallenge)

    /**
     * 等待上限。
     *
     * 必须明显短于 MCP 工具的超时（LocalMcpProtocol.TOOL_TIMEOUT_SECONDS = 60 秒）：
     * 比工具超时长的话，用户在 60~120 秒之间验完，凭证虽然落了盘，但发起这次请求的
     * 那个工具调用早已被取消，用户看到的是「超时」而不是「验完了」；更糟的是这期间
     * 工具线程池（只有 4 个 worker）会被白白占住一个。留 15 秒余量收在 45 秒。
     */
    private const val PROMPT_TIMEOUT_MILLIS = 45_000L

    private data class Pending(
        val challenge: CoolapkCaptchaChallenge,
        val identityKey: String,
        val deferred: CompletableDeferred<Boolean>,
        val context: Context,
    )

    private val _prompt = MutableStateFlow<Prompt?>(null)

    /** 界面观察这个流：非空就要弹窗，空就关窗 */
    val prompt: StateFlow<Prompt?> = _prompt.asStateFlow()

    private val lock = Any()

    @Volatile
    private var attachCount = 0

    @Volatile
    private var pending: Pending? = null

    @Volatile
    private var counter = 0L

    /** 已挂载界面的 token：先挂载的优先，多窗口/双栏时只允许一个界面渲染弹窗 */
    private val gateTokens = LinkedHashSet<Any>()
    private val _activeGate = MutableStateFlow<Any?>(null)

    /** 当前有权渲染弹窗的界面 token；空表示没有任何界面可用，由 Gate 自己判断是否该出窗 */
    val activeGate: StateFlow<Any?> = _activeGate.asStateFlow()

    /** 聊天页挂载时登记，离开时注销；卸载不会打断正在进行的那一次 */
    fun attach() {
        synchronized(lock) {
            attachCount += 1
        }
    }

    fun detach() {
        synchronized(lock) {
            if (attachCount > 0) attachCount -= 1
        }
    }

    /** 当前是否有界面能弹验证窗；分屏下两个聊天页都挂载时不能因为一个退出就判「没人」 */
    fun canPrompt(): Boolean = attachCount > 0

    /** 界面可用（前台且可见）时登记自己；先登记的拿到弹窗归属，后续挂载的排队等待 */
    fun attachGate(token: Any) {
        synchronized(lock) {
            if (gateTokens.add(token) && _activeGate.value == null) _activeGate.value = token
        }
    }

    /**
     * 界面离开前台/不可见时注销。归属随队首转移；若所有界面都没了，主动失败当前 pending，
     * 不再空等 45 秒超时（[failAllPending] 在锁外调用，避免与 finish 内部的锁自锁）。
     */
    fun detachGate(token: Any) {
        val emptied = synchronized(lock) {
            gateTokens.remove(token)
            if (_activeGate.value === token) _activeGate.value = gateTokens.firstOrNull()
            gateTokens.isEmpty()
        }
        if (emptied) failAllPending()
    }

    /**
     * 请界面弹一次验证并等结果。
     *
     * @return true 表示用户验完且凭证已落盘，调用方可以重试原请求；false 表示没人验、取消或超时
     */
    suspend fun request(
        context: Context,
        identityKey: String,
        challenge: CoolapkCaptchaChallenge,
        timeoutMillis: Long = PROMPT_TIMEOUT_MILLIS,
    ): Boolean {
        reconcileOrphan(context)
        if (attachCount <= 0) return false
        val app = context.applicationContext
        val deferred = CompletableDeferred<Boolean>()
        var replaced: CompletableDeferred<Boolean>? = null
        synchronized(lock) {
            replaced = pending?.deferred
            pending = Pending(challenge, identityKey, deferred, app)
            counter += 1
            _prompt.value = Prompt(counter, challenge)
        }
        replaced?.complete(false)
        CoolapkCaptchaStore.markPendingActive(app, identityKey)
        return try {
            withTimeoutOrNull(timeoutMillis) { deferred.await() } ?: false
        } finally {
            synchronized(lock) {
                if (pending?.deferred === deferred) {
                    pending = null
                    _prompt.value = null
                }
            }
            CoolapkCaptchaStore.clearPendingMarker(app)
        }
    }

    /**
     * 进程重建后的孤儿清理：新进程里内存 pending 必然为空，磁盘上还在的 pending 标记
     * 只可能来自上一个被杀的进程。清掉残留标记，避免下次启动误以为还有未完成挑战（P2-26）。
     */
    private fun reconcileOrphan(context: Context) {
        if (pending == null && CoolapkCaptchaStore.hasPendingMarker(context)) {
            CoolapkCaptchaStore.clearPendingMarker(context)
        }
    }

    /** 界面重建等场景下主动失败当前 pending：清弹窗与标记，不再白等到 45 秒超时（P2-26） */
    fun failAllPending() {
        val current = pending ?: return
        finish(current, false)
    }

    /**
     * 收尾：清磁盘标记与弹窗，deferred 以给定结果结束。
     * 落盘抛异常也在这里兜底完成 deferred，不再让它一直挂到 45 秒超时（P2-25）。
     */
    private fun finish(current: Pending, success: Boolean) {
        CoolapkCaptchaStore.clearPendingMarker(current.context)
        synchronized(lock) {
            if (pending === current) {
                pending = null
                _prompt.value = null
            }
        }
        current.deferred.complete(success)
    }

    /**
     * 页面验完，交出 validate。
     *
     * @param promptId 发起时看到的那个 id：界面可能在重新挂载后交出旧结果，过期的一律丢弃
     * @return 凭证是否被接受；false 时页面应提示「验证结果无效，再试一次」
     */
    suspend fun complete(promptId: Long, validate: String): Boolean {
        val current = pending ?: return false
        if (promptId != counter) return false
        val credential = CoolapkCaptchaCredential.build(current.challenge, validate)
        if (credential == null) {
            finish(current, false)
            return false
        }
        val saved = runCatching {
            withContext(Dispatchers.IO) {
                CoolapkCaptchaStore.save(current.context, current.identityKey, credential)
                CoolapkCaptchaStore.cleanup(current.context)
            }
        }
        finish(current, saved.isSuccess)
        return saved.isSuccess
    }

    /** 用户关掉窗口：这一趟按失败处理，原请求会把「需要验证」写回工具结果 */
    fun cancel(promptId: Long) {
        val current = pending ?: return
        if (promptId != counter) return
        finish(current, false)
    }
}
