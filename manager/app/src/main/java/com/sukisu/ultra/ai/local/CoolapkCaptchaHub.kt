package com.sukisu.ultra.ai.local

import android.content.Context
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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

    private val mutex = Mutex()

    @Volatile
    private var attachCount = 0

    @Volatile
    private var pending: Pending? = null

    @Volatile
    private var counter = 0L

    /** 聊天页挂载时登记，离开时注销；卸载不会打断正在进行的那一次 */
    fun attach() {
        attachCount += 1
    }

    fun detach() {
        if (attachCount > 0) attachCount -= 1
    }

    /** 当前是否有界面能弹验证窗；分屏下两个聊天页都挂载时不能因为一个退出就判「没人」 */
    fun canPrompt(): Boolean = attachCount > 0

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
        if (attachCount <= 0) return false
        val app = context.applicationContext
        val deferred = CompletableDeferred<Boolean>()
        var replaced: CompletableDeferred<Boolean>? = null
        mutex.withLock {
            replaced = pending?.deferred
            pending = Pending(challenge, identityKey, deferred, app)
            counter += 1
            _prompt.value = Prompt(counter, challenge)
        }
        replaced?.complete(false)
        return try {
            withTimeoutOrNull(timeoutMillis) { deferred.await() } ?: false
        } finally {
            mutex.withLock {
                if (pending?.deferred === deferred) {
                    pending = null
                    _prompt.value = null
                }
            }
        }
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
        val credential = CoolapkCaptchaCredential.build(current.challenge, validate) ?: return false
        withContext(Dispatchers.IO) {
            CoolapkCaptchaStore.save(current.context, current.identityKey, credential)
            CoolapkCaptchaStore.cleanup(current.context)
        }
        current.deferred.complete(true)
        return true
    }

    /** 用户关掉窗口：这一趟按失败处理，原请求会把「需要验证」写回工具结果 */
    fun cancel(promptId: Long) {
        if (promptId != counter) return
        pending?.deferred?.complete(false)
    }
}
