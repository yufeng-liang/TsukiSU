package com.sukisu.ultra.ui.screen.upload

import top.yukonga.miuix.kmp.squircle.squircleClip
import android.annotation.SuppressLint
import android.util.Log
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text as MaterialText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.LocalUiMode
import com.sukisu.ultra.ui.UiMode
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import top.yukonga.miuix.kmp.basic.Icon as MiuixIcon
import top.yukonga.miuix.kmp.basic.IconButton as MiuixIconButton
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 人机校验 token 的来源。
 *
 * 单独抽成接口只为一件事：让「拿不到 token 就不提交」这条规则在任何实现下都成立。
 * 生产实现是 [WebViewTurnstileProvider]；单测或以后换验证码服务时，换一个实现即可，
 * 提交路径不需要知道验证码长什么样。
 */
interface TurnstileTokenProvider {
    /** 返回 null 表示**没有完成**校验（用户取消、页面出错、超时）。调用方必须放弃本次提交。 */
    suspend fun getToken(): String?
}

/**
 * 校验页地址。页面由网站侧提供，App 只负责把它装进 WebView 并接收回调。
 *
 * 用 Pages 的规范路径 `/turnstile`：`/turnstile.html` 会被 308 到它。
 * 站点密钥绑的是主机名，两者都能出题；少一跳就少一个 WebView 可能拦下的重定向。
 */
const val TURNSTILE_URL = "https://cool-module.pages.dev/turnstile"

/** 取令牌页的源。顶层文档只许待在这里（子框架放行给 Cloudflare）。 */
private const val TURNSTILE_HOST = "cool-module.pages.dev"

private const val TURNSTILE_LOG_TAG = "TurnstileWebView"

/**
 * 用 WebView 跑人机校验。
 *
 * 页面通过 JS 接口 `TurnstileBridge` 回调：`onToken(String)` / `onError(String)`。
 * 这里刻意**不伪造 token**：拿不到就是 null，界面显示「人机校验没完成，本次没有提交」。
 * 一次只允许一个校验在跑（[gate]）：两个提交并发弹两个 WebView 没有意义，
 * 第二个直接拿不到 token。
 *
 * 页面卡住不回调时靠 [TURNSTILE_TIMEOUT_MS] 收尾，否则提交按钮会永远停在「校验中」。
 */
class WebViewTurnstileProvider : TurnstileTokenProvider {

    private val gate = Mutex()
    private var pending: CompletableDeferred<String?>? = null

    private val _showing = MutableStateFlow(false)

    /** 界面据此决定要不要把 WebView 弹出来。 */
    val showing: StateFlow<Boolean> = _showing.asStateFlow()

    override suspend fun getToken(): String? = gate.withLock {
        val deferred = CompletableDeferred<String?>()
        pending = deferred
        _showing.value = true
        val startedAt = System.currentTimeMillis()
        Log.i(TURNSTILE_LOG_TAG, "turnstile dialog opened")
        try {
            val token = withTimeoutOrNull(TURNSTILE_TIMEOUT_MS) { deferred.await() }
            if (token == null && System.currentTimeMillis() - startedAt >= TURNSTILE_TIMEOUT_MS) {
                Log.w(TURNSTILE_LOG_TAG, "turnstile timed out after ${TURNSTILE_TIMEOUT_MS}ms")
            }
            token
        } finally {
            Log.i(TURNSTILE_LOG_TAG, "turnstile dialog closed in ${System.currentTimeMillis() - startedAt}ms")
            _showing.value = false
            pending = null
        }
    }

    /** 页面回调 token；空白 token 一律按失败处理。 */
    fun deliverToken(token: String) {
        Log.i(TURNSTILE_LOG_TAG, "turnstile token received (len=${token.length})")
        pending?.complete(token.takeIf { it.isNotBlank() })
    }

    /**
     * 页面 JS 的 `TurnstileBridge.onError(reason)`：把错误码/原因写入 logcat 供诊断。
     *
     * 这是**可恢复**错误：页面自己已经展示错误并给出「重新校验」按钮，不能像以前那样
     * 直接 complete(null) 把整个对话框关掉——那会让页面重试按钮永远来不及被点。
     */
    fun onBridgeError(reason: String) {
        Log.w(TURNSTILE_LOG_TAG, "turnstile bridge error (recoverable): ${reason.take(500)}")
    }

    /** 致命错误 / 用户取消：结束这一趟校验并记录原因（reason 会进诊断日志，不回显给用户）。 */
    fun deliverError(reason: String = "unknown") {
        Log.w(TURNSTILE_LOG_TAG, "turnstile failed: ${reason.take(500)}")
        pending?.complete(null)
    }

    /** 用户取消 / 关闭对话框。 */
    fun cancel() {
        Log.i(TURNSTILE_LOG_TAG, "turnstile cancelled by user")
        pending?.complete(null)
    }

    private companion object {

        /** 与整次上传同一个量级：再久用户只会盯着一个不会动的页面。 */
        const val TURNSTILE_TIMEOUT_MS = 120_000L
    }
}

/** 页面里的 `TurnstileBridge.onToken/onError/onFatalError` 落到这里。 */
private class TurnstileBridge(private val provider: WebViewTurnstileProvider) {

    @JavascriptInterface
    fun onToken(token: String) {
        provider.deliverToken(token)
    }

    @JavascriptInterface
    fun onError(reason: String) {
        // 可恢复错误：保留 reason 写日志，但不关闭弹窗；页面自己会显示错误和「重新校验」。
        provider.onBridgeError(reason)
    }

    @JavascriptInterface
    fun onFatalError(reason: String) {
        // 页面配置缺失等不可重试错误（新页面会优先调用；旧页面没有此方法则走 onError）。
        provider.deliverError("bridge_fatal:$reason")
    }
}

/**
 * 人机校验的模态窗口：一个 WebView + 一个取消按钮。
 *
 * 只在 [WebViewTurnstileProvider.showing] 为真时出现；关闭（返回键 / 取消）会 complete(null)，
 * 提交路径因此不会继续。
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun TurnstileDialog(provider: WebViewTurnstileProvider) {
    val showing by provider.showing.collectAsStateWithLifecycle()
    if (!showing) return

    val uiMode = LocalUiMode.current
    val containerColor = when (uiMode) {
        UiMode.Miuix -> MiuixTheme.colorScheme.surface
        UiMode.Material -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val contentColor = when (uiMode) {
        UiMode.Miuix -> MiuixTheme.colorScheme.onSurface
        UiMode.Material -> MaterialTheme.colorScheme.onSurface
    }
    var webView by remember { mutableStateOf<WebView?>(null) }
    var loading by remember { mutableStateOf(true) }

    Dialog(
        onDismissRequest = { provider.cancel() },
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .squircleClip(24.dp)
                .background(containerColor)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                when (uiMode) {
                    UiMode.Miuix -> MiuixText(
                        text = stringResource(R.string.module_upload_turnstile_title),
                        color = contentColor,
                    )

                    UiMode.Material -> MaterialText(
                        text = stringResource(R.string.module_upload_turnstile_title),
                        color = contentColor,
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
                when (uiMode) {
                    UiMode.Miuix -> MiuixIconButton(onClick = { provider.cancel() }) {
                        MiuixIcon(
                            painter = rememberSymbolPainter(MiuixIcons.Symbol.Close1),
                            contentDescription = stringResource(android.R.string.cancel),
                            tint = contentColor,
                        )
                    }

                    UiMode.Material -> IconButton(onClick = { provider.cancel() }) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(android.R.string.cancel),
                            tint = contentColor,
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(420.dp)
                    .squircleClip(12.dp)
                    .background(
                        when (uiMode) {
                            UiMode.Miuix -> MiuixTheme.colorScheme.surfaceContainer
                            UiMode.Material -> MaterialTheme.colorScheme.surfaceContainerLowest
                        }
                    ),
            ) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT,
                            )
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            // Turnstile 的 iframe 在 challenges.cloudflare.com 域名下，部分 WebView
                            // 默认策略会隔离第三方 Cookie；显式允许可减少挑战页初始化失败。
                            runCatching { CookieManager.getInstance().setAcceptThirdPartyCookies(this, true) }
                            // 只需要渲染这一页：文件 / content 访问与混合内容都不开。
                            settings.allowFileAccess = false
                            settings.allowContentAccess = false
                            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                            settings.javaScriptCanOpenWindowsAutomatically = false
                            settings.setSupportMultipleWindows(false)
                            Log.i(TURNSTILE_LOG_TAG, "turnstile webview created ua=${settings.userAgentString?.take(160)}")
                            addJavascriptInterface(TurnstileBridge(provider), "TurnstileBridge")
                            webChromeClient = object : WebChromeClient() {
                                override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
                                    if (consoleMessage != null) {
                                        val msg = "console[${consoleMessage.messageLevel()}] " +
                                            "${consoleMessage.message().take(300)} " +
                                            "(${consoleMessage.sourceId()}:${consoleMessage.lineNumber()})"
                                        if (consoleMessage.messageLevel() == ConsoleMessage.MessageLevel.ERROR) {
                                            Log.w(TURNSTILE_LOG_TAG, msg)
                                        } else {
                                            Log.d(TURNSTILE_LOG_TAG, msg)
                                        }
                                    }
                                    return true
                                }
                            }
                            webViewClient = object : WebViewClient() {
                                /**
                                 * 只让顶层文档待在取令牌页所在的源。
                                 *
                                 * JS 接口是挂在 WebView 上的：一旦顶层被导航到别处，那个页面
                                 * 也能调 `TurnstileBridge`。令牌本身服务端会验，但一个随便的
                                 * 页面不该有机会冒充这道对话框。
                                 * 子框架（Turnstile 自己的 iframe）不拦：它需要和 Cloudflare 通信。
                                 */
                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                ): Boolean {
                                    if (request == null || !request.isForMainFrame) return false
                                    val url = request.url
                                    val trusted = (url.scheme == "https" && url.host == TURNSTILE_HOST) ||
                                        url.scheme == "about"
                                    if (trusted) return false
                                    provider.deliverError("blocked_navigation:$url")
                                    return true
                                }

                                override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                                    Log.d(TURNSTILE_LOG_TAG, "turnstile page started: $url")
                                    loading = true
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    Log.d(TURNSTILE_LOG_TAG, "turnstile page finished: $url")
                                    loading = false
                                }

                                override fun onReceivedError(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                    error: android.webkit.WebResourceError?,
                                ) {
                                    // 只有主文档失败才算「校验页打不开」。favicon / 子资源失败
                                    // 不该把一次可能成功的挑战提前收掉。
                                    if (request?.isForMainFrame == true) {
                                        provider.deliverError(
                                            "main_error:${error?.errorCode}:${error?.description}:${request.url}",
                                        )
                                    }
                                }

                                override fun onReceivedHttpError(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                    errorResponse: android.webkit.WebResourceResponse?,
                                ) {
                                    if (request?.isForMainFrame == true &&
                                        (errorResponse?.statusCode ?: 0) >= 400
                                    ) {
                                        provider.deliverError(
                                            "main_http:${errorResponse?.statusCode}:${request.url}",
                                        )
                                    }
                                }

                                override fun onRenderProcessGone(
                                    view: WebView?,
                                    detail: RenderProcessGoneDetail?,
                                ): Boolean {
                                    // 渲染进程被杀（低内存等）：收尾并让系统回收这个 WebView，
                                    // 否则要么卡到 120 秒，要么整个 App 被带走。
                                    provider.deliverError("render_process_gone:crash=${detail?.didCrash()}")
                                    view?.destroy()
                                    webView = null
                                    return true
                                }
                            }
                            Log.i(TURNSTILE_LOG_TAG, "turnstile loadUrl: $TURNSTILE_URL")
                            loadUrl(TURNSTILE_URL)
                            webView = this
                        }
                    },
                )
                // 页面在加载完成之前先给一个「正在进行」的提示，
                // 免得一块白底 WebView 看起来像卡死。
                if (loading) {
                    CircularProgressIndicator(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(28.dp),
                        strokeWidth = 2.dp,
                    )
                }
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            webView?.let { view ->
                // 先摘掉 JS 接口再销毁：销毁后的 renderer 仍可能被引用一会儿，
                // 那个接口不该跟着活到那时。
                view.removeJavascriptInterface("TurnstileBridge")
                view.stopLoading()
                view.destroy()
            }
            webView = null
            // 窗口被系统收走（旋转、Activity 重建）也要让提交路径立刻收尾。
            provider.cancel()
        }
    }
}
