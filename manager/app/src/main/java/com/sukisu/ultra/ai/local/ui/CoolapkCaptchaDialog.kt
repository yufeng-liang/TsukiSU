package com.sukisu.ultra.ai.local.ui

import top.yukonga.miuix.kmp.squircle.squircleClip
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color as AndroidColor
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sukisu.ultra.R
import com.sukisu.ultra.ai.local.CoolapkCaptchaHub
import com.sukisu.ultra.ai.local.CoolapkCaptchaChallenge
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.squircle.squircleBackground
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme
import java.util.Locale
import java.util.UUID

/** 易盾组件固定走这个源，页面 CSP 也只放它 */
private const val CAPTCHA_BASE_URL = "https://cstaticdun.126.net/"

/** 页面模板在 assets 里：文案与颜色都靠占位符替换，页面本身不带中英文 */
private const val CAPTCHA_PAGE_ASSET = "ai/coolapk_captcha.html"

/**
 * 挂在聊天页/模块详情外层的验证码门。
 *
 * 网络层命中易盾挑战后，[CoolapkCaptchaHub.prompt] 会变成非空；
 * 这里弹出验证窗口，用户验完凭证落盘，原请求在 [CoolapkCaptchaHub.request] 里继续。
 * 只有挂了这个门的界面才能弹窗：后台任务不该干等两分钟。
 *
 * 多窗口/双栏时可能同时挂着多个门（聊天页 + 模块详情自述 tab）。每个门用自己的 token
 * 向 Hub 登记，归属先到先得：只有当前持有归属（[CoolapkCaptchaHub.activeGate] 等于自己）
 * 的那个门才渲染弹窗；它离开后归属自动交给下一个仍可用的门。所有门都不可用时 Hub 会
 * 主动失败 pending，不再空等 45 秒超时。
 *
 * @param visible 本门当前是否需要出窗；false 时不登记也不渲染（默认 true，兼容聊天页旧调用）
 */
@Composable
internal fun CoolapkCaptchaGate(miuix: Boolean, visible: Boolean = true) {
    val prompt by CoolapkCaptchaHub.prompt.collectAsStateWithLifecycle()
    val activeGate by CoolapkCaptchaHub.activeGate.collectAsStateWithLifecycle()
    // 每个门实例一个稳定 token，用于在 Hub 里标识「是谁在挂载/谁持有归属」
    val gateToken = remember { Any() }
    // 只有真正在前台（RESUMED）且 visible 时才算「有界面能弹验证窗」。只挂 DisposableEffect(Unit)
    // 的话，App 退到后台、页面已经 STOPPED 但组合还在时 attachCount 依然是 1，网络层
    // 会以为有人在看，于是白等到超时；而后台根本弹不出窗口。
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, visible, gateToken) {
        val lifecycle = lifecycleOwner.lifecycle
        var attached = false
        fun sync(state: Lifecycle.State) {
            val should = visible && state.isAtLeast(Lifecycle.State.RESUMED)
            if (should == attached) return
            attached = should
            if (should) {
                CoolapkCaptchaHub.attach()
                CoolapkCaptchaHub.attachGate(gateToken)
            } else {
                CoolapkCaptchaHub.detachGate(gateToken)
                CoolapkCaptchaHub.detach()
            }
        }
        val observer = LifecycleEventObserver { _, _ -> sync(lifecycle.currentState) }
        lifecycle.addObserver(observer)
        // 组合可能发生在页面已经 RESUMED 之后：补一次当前状态，别漏掉首次登记
        sync(lifecycle.currentState)
        onDispose {
            lifecycle.removeObserver(observer)
            // 退到 CREATED 走一次 false 分支：摘 observer 同时注销自己与归属
            sync(Lifecycle.State.CREATED)
        }
    }
    val current = prompt ?: return
    // 多重把关：不可见、没有挑战、或归属在别的门手上时都不出窗；归属变化会触发重组再判定
    if (!visible || activeGate !== gateToken) return
    if (miuix) {
        CoolapkCaptchaDialogMiuix(current)
    } else {
        CoolapkCaptchaDialogMaterial(current)
    }
}

/** Material 皮肤：与设置页里那张卡同一套配色，不额外引入新的视觉语言 */
@Composable
private fun CoolapkCaptchaDialogMaterial(prompt: CoolapkCaptchaHub.Prompt) {
    var accepted by remember(prompt.id) { mutableStateOf(false) }
    val onDismiss = { if (!accepted) CoolapkCaptchaHub.cancel(prompt.id) }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false),
    ) {
        Box(
            modifier = Modifier.fillMaxSize().padding(16.dp),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                // 宽屏（横屏/平板）下保持居中的窄卡片，避免卡片被拉成一整块空白大屏
                modifier = Modifier.widthIn(max = 440.dp).fillMaxWidth().fillMaxHeight(),
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                Column(modifier = Modifier.fillMaxSize().padding(20.dp)) {
                    Text(
                        text = stringResource(R.string.ai_coolapk_captcha_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.ai_coolapk_captcha_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    // 给足高度而不是固定 236dp：易盾的 popup 弹层比这小窗高得多，
                    // 高度不够会把滑条裁掉，用户根本拖不动
                    CaptchaWebContent(
                        prompt = prompt,
                        foreground = MaterialTheme.colorScheme.onSurface,
                        secondary = MaterialTheme.colorScheme.onSurfaceVariant,
                        accent = MaterialTheme.colorScheme.primary,
                        onAccent = MaterialTheme.colorScheme.onPrimary,
                        error = MaterialTheme.colorScheme.error,
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        onAccepted = { accepted = true },
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        TextButton(onClick = onDismiss) {
                            Text(stringResource(R.string.ai_coolapk_captcha_close))
                        }
                    }
                }
            }
        }
    }
}

/** Miuix 皮肤：圆角卡片与 Miuix 的字号，按钮用同一套主色 */
@Composable
private fun CoolapkCaptchaDialogMiuix(prompt: CoolapkCaptchaHub.Prompt) {
    var accepted by remember(prompt.id) { mutableStateOf(false) }
    val onDismiss = { if (!accepted) CoolapkCaptchaHub.cancel(prompt.id) }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false),
    ) {
        Box(
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 440.dp)
                    .fillMaxWidth()
                    .fillMaxHeight()
                    .squircleBackground(color = colorScheme.surface, cornerRadius = 24.dp)
                    .padding(20.dp),
            ) {
                MiuixText(
                    text = stringResource(R.string.ai_coolapk_captcha_title),
                    style = MiuixTheme.textStyles.title3,
                    color = colorScheme.onSurface,
                )
                MiuixText(
                    text = stringResource(R.string.ai_coolapk_captcha_subtitle),
                    style = MiuixTheme.textStyles.footnote1,
                    color = colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(top = 4.dp),
                )
                Spacer(modifier = Modifier.height(12.dp))
                // 同 Material 分支：验证弹层需要整块高度，固定高度会裁掉滑条
                CaptchaWebContent(
                    prompt = prompt,
                    foreground = colorScheme.onSurface,
                    secondary = colorScheme.onSurfaceVariantSummary,
                    accent = colorScheme.primary,
                    onAccent = colorScheme.onPrimary,
                    error = colorScheme.error,
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    onAccepted = { accepted = true },
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    MiuixText(
                        text = stringResource(R.string.ai_coolapk_captcha_close),
                        style = MiuixTheme.textStyles.button,
                        color = colorScheme.primary,
                        modifier = Modifier
                            .padding(top = 4.dp, end = 4.dp)
                            .squircleClip(10.dp)
                            .clickable(role = Role.Button, onClick = onDismiss)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    )
                }
            }
        }
    }
}

/**
 * 验证页面本体：一个开着 JS 桥的 WebView。
 *
 * 页面自己不带文案，`label(key)` 每次都回字符串资源，切系统语言立刻跟着变；
 * 页面也不联网提交结果，`onValidate` 直接把 validate 交给 Kotlin 落盘。
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun CaptchaWebContent(
    prompt: CoolapkCaptchaHub.Prompt,
    foreground: Color,
    secondary: Color,
    accent: Color,
    onAccent: Color,
    error: Color,
    modifier: Modifier,
    onAccepted: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var webView by remember(prompt.id) { mutableStateOf<WebView?>(null) }
    val page = remember(prompt.id, foreground, secondary, accent, onAccent, error) {
        buildCaptchaPage(context, prompt.challenge, foreground, secondary, accent, onAccent, error)
    }
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            WebView(ctx).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                // 页面只需要加载 CDN 上的组件：本地文件与 content:// 一概不开，降低被页面脚本摸到本地的面
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                setBackgroundColor(AndroidColor.TRANSPARENT)
                webViewClient = object : WebViewClient() {
                    // 页面不该跳走：验证组件用 iframe 弹层，主框架一旦要跳转就说明出了意外
                    override fun shouldOverrideUrlLoading(
                        view: WebView?,
                        request: WebResourceRequest?,
                    ): Boolean = true

                    override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
                        // 渲染进程被系统回收或崩溃时返回 true 接管善后，否则整个 App 会跟着闪退。
                        // 验证已无法继续：主动失败这条挑战，弹窗随状态清空卸载，DisposableEffect 负责销毁旧 WebView。
                        CoolapkCaptchaHub.cancel(prompt.id)
                        return true
                    }
                }
                addJavascriptInterface(
                    CaptchaBridge(
                        labels = { key -> context.getString(captchaLabelRes(key)) },
                        onValidate = { token ->
                            scope.launch {
                                if (CoolapkCaptchaHub.complete(prompt.id, token)) {
                                    onAccepted()
                                } else {
                                    // 页面已经把「已完成」写上去了，这里要回滚成「再试一次」
                                    evaluateJavascript("window.__nativeFailed && window.__nativeFailed()", null)
                                }
                            }
                        },
                    ),
                    "CoolapkCaptcha",
                )
                loadDataWithBaseURL(CAPTCHA_BASE_URL, page, "text/html", "utf-8", null)
                webView = this
            }
        },
    )
    DisposableEffect(prompt.id) {
        onDispose {
            // 先停掉在途加载、再摘桥、最后销毁：页面可能还在跑 JS 回调，
            // 一边加载一边 destroy 会让回调打到已经拆掉的桥上
            webView?.stopLoading()
            webView?.removeJavascriptInterface("CoolapkCaptcha")
            webView?.destroy()
            webView = null
            // 兜底：窗口被销毁却没走到 complete/cancel 时，主动失败这条 pending，不再白等 45 秒（P2-26）
            CoolapkCaptchaHub.cancel(prompt.id)
        }
    }
}

/** 页面里的 `window.CoolapkCaptcha` 落到这里 */
private class CaptchaBridge(
    private val labels: (String) -> String,
    private val onValidate: (String) -> Unit,
) {

    /** 文案由原生给，页面只负责摆放 */
    @JavascriptInterface
    fun label(key: String): String = labels(key)

    /** 验证通过：validate 串交给 Kotlin，页面不参与提交 */
    @JavascriptInterface
    fun onValidate(token: String) {
        onValidate(token)
    }

    /** 组件加载或初始化失败的提示由页面自己显示，这里不再重复上报 */
    @JavascriptInterface
    fun onError(reason: String) {
        // 页面已显示对应文案；保留方法是为了 JS 契约稳定，不把原因外传到工具结果里
    }
}

/** 页面文案键 → 字符串资源；未知键回落到提示句，页面永远有字可显示 */
private fun captchaLabelRes(key: String): Int = when (key) {
    "loading" -> R.string.ai_coolapk_captcha_loading
    "start" -> R.string.ai_coolapk_captcha_start
    "verifying" -> R.string.ai_coolapk_captcha_verifying
    "done" -> R.string.ai_coolapk_captcha_done
    "doneButton" -> R.string.ai_coolapk_captcha_done_button
    "failed" -> R.string.ai_coolapk_captcha_failed
    "retry" -> R.string.ai_coolapk_captcha_retry
    "loadFailed" -> R.string.ai_coolapk_captcha_load_failed
    "notReady" -> R.string.ai_coolapk_captcha_not_ready
    "invalid" -> R.string.ai_coolapk_captcha_invalid
    "initFailed" -> R.string.ai_coolapk_captcha_init_failed
    else -> R.string.ai_coolapk_captcha_hint
}

/**
 * 拼页面：占位符替换比在 Kotlin 里拼 HTML 更稳，也便于以后单独改视觉。
 *
 * nonce 每弹一次重生成；captchaId 走 JSON 字符串形态注入，避免拼接出可执行的代码。
 */
private fun buildCaptchaPage(
    context: Context,
    challenge: CoolapkCaptchaChallenge,
    foreground: Color,
    secondary: Color,
    accent: Color,
    onAccent: Color,
    error: Color,
): String {
    val raw = context.assets.open(CAPTCHA_PAGE_ASSET).use { it.readBytes() }.toString(Charsets.UTF_8)
    val nonce = UUID.randomUUID().toString().replace("-", "")
    return raw
        .replace("__CSP_NONCE__", nonce)
        .replace("__CAPTCHA_ID__", "\"" + challenge.captchaId + "\"")
        .replace("__FG__", hexOf(foreground))
        .replace("__SUB__", hexOf(secondary))
        .replace("__ACCENT__", hexOf(accent))
        .replace("__ON_ACCENT__", hexOf(onAccent))
        .replace("__ERROR__", hexOf(error))
}

private fun hexOf(color: Color): String =
    String.format(Locale.US, "#%06X", color.toArgb() and 0xFFFFFF)
