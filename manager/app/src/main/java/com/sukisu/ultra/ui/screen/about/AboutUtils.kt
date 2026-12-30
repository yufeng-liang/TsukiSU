package com.sukisu.ultra.ui.screen.about

import android.os.SystemClock
import android.text.Html
import android.text.Spanned
import android.text.style.URLSpan
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.sukisu.ultra.R

/**
 * 关于页外链的语义图标。UiState 只带语义，不直接引用图标库：
 * 两套皮肤各自映射到自己的图标（Material 用 Material Icons，Miuix 用 MiuixIcons.Symbol）。
 */
enum class AboutLinkIcon {
    SourceCode,
    IssueFeedback,
    ModuleUpload,
    Generic,
}

@Immutable
data class LinkInfo(
    val fullText: String,
    val url: String,
    val icon: AboutLinkIcon = AboutLinkIcon.Generic,
)

fun extractLinks(
    html: String,
    icon: AboutLinkIcon = AboutLinkIcon.Generic,
): List<LinkInfo> {
    val lines = html.split("<br/>", "<br>", "\n")
    val result = mutableListOf<LinkInfo>()

    for (line in lines) {
        val spanned: Spanned = Html.fromHtml(line, Html.FROM_HTML_MODE_LEGACY)
        val spans = spanned.getSpans(0, spanned.length, URLSpan::class.java)
        val text = spanned.toString().trim()

        for (span in spans) {
            val url = span.url
            result.add(LinkInfo(text, url, icon))
        }
    }
    return result
}

/** 隐藏入口「连续点 Logo 三次」的相邻点击最大间隔。 */
internal const val PRERELEASE_UNLOCK_TAP_INTERVAL_MS = 2_000L

/**
 * 关于页隐藏入口：连续点按 App Logo（月牙 + 名称）三次后调用 [onUnlock]。
 *
 * 相邻两次点击间隔超过 [PRERELEASE_UNLOCK_TAP_INTERVAL_MS] 就从 1 重新数；点满三次后
 * 重置计数并弹 Toast 提示已解锁。返回的 lambda 直接挂到可点击区域上即可。
 */
@Composable
internal fun rememberPrereleaseUnlockTapHandler(onUnlock: () -> Unit): () -> Unit {
    val context = LocalContext.current
    var taps by remember { mutableIntStateOf(0) }
    var lastTapAt by remember { mutableLongStateOf(0L) }
    return {
        val now = SystemClock.elapsedRealtime()
        taps = if (now - lastTapAt in 0L..PRERELEASE_UNLOCK_TAP_INTERVAL_MS) taps + 1 else 1
        lastTapAt = now
        if (taps >= 3) {
            taps = 0
            lastTapAt = 0L
            onUnlock()
            Toast.makeText(context, R.string.settings_check_prerelease_unlocked, Toast.LENGTH_SHORT).show()
        }
    }
}

