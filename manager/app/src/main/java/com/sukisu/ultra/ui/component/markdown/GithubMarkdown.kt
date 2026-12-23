package com.sukisu.ultra.ui.component.markdown

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color

/**
 * 兼容层：老调用点还按 WebView 版本的签名传 `containerColor` / `onLoadingChange`，
 * 渲染已经换成 [NativeDocumentContent]（原生 Compose，不再起 WebView）。
 *
 * 原生渲染没有「网页加载完成」这一说，拿到内容就算就绪，所以立刻回调一次
 * `onLoadingChange(false)`，让调用方的占位动画收掉。
 */
@Suppress("UNUSED_PARAMETER")
@Composable
fun GithubMarkdown(
    modifier: Modifier = Modifier,
    content: String,
    isMarkdown: Boolean = false,
    onLoadingChange: (Boolean) -> Unit = {},
    containerColor: Color? = null,
    restrictedBaseUrl: String? = null,
) {
    LaunchedEffect(content) { onLoadingChange(false) }
    // README/Release 这类 Markdown 会放 shields.io 徽章、图床等外部图片，允许跨域 HTTPS 图片；
    // 注册表预渲染的 HTML（isMarkdown=false）继续只允许同源资源，保持原有安全边界。
    val imageOrigin = if (isMarkdown) null else restrictedBaseUrl
    NativeDocumentContent(
        content = content,
        baseUrl = restrictedBaseUrl,
        modifier = modifier.fillMaxWidth(),
        isMarkdown = isMarkdown,
        imageOrigin = imageOrigin,
    ) {
        Box(Modifier.fillMaxWidth())
    }
}
