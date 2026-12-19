package com.sukisu.ultra.ui.screen.about

import android.text.Html
import android.text.Spanned
import android.text.style.URLSpan
import androidx.compose.runtime.Immutable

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

