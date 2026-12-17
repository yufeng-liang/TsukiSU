package com.sukisu.ultra.ai

import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.compose.AsyncImagePainter
import coil.request.ImageRequest
import com.sukisu.ultra.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.rerere.bettertext.markdown.MarkdownInline

/**
 * 助手正文里 Markdown 图片（`![alt](url)` 或 `<img src>`）的实际渲染，排版参数对齐 rikkahub 的 Markdown.kt：
 * `clip(RoundedCornerShape(8.dp)).widthIn(min = 120.dp).heightIn(min = 120.dp)`，不额外限死最大尺寸，
 * 图片按自身比例撑开、宽度不超过正文可用宽度。
 *
 * - http(s) 网络图交给 Coil 加载；`data:image/...;base64` 内联图在 IO 线程采样解码；
 * - 加载中显示和 rikkahub 一样的流光占位（`splash shimmer`），加载完成后自动消失；
 * - 加载失败 / 不支持的来源退回“🖼 alt/链接”占位胶囊；
 * - 点击图片进入全屏看图（rikkahub 同款 ImagePager：缩放/拖动惯性/双击缩放/翻页），底部可保存到相册。
 */
@Composable
internal fun AiMarkdownImage(
    image: MarkdownInline.Image,
    placeholderBackground: Color,
    placeholderTextColor: Color,
    placeholderStyle: TextStyle,
    modifier: Modifier = Modifier,
) {
    val source = remember(image.url) { parseAiMarkdownImageSource(image.url) }
    var previewOpen by remember(image.url) { mutableStateOf(false) }
    val shimmerColor = remember(placeholderBackground) {
        if (placeholderBackground.luminance() > 0.5f) {
            lerp(placeholderBackground, Color.Black, 0.12f)
        } else {
            lerp(placeholderBackground, Color.White, 0.18f)
        }
    }

    when (source) {
        is AiMarkdownImageSource.Network -> AiMarkdownNetworkImage(
            url = source.url,
            image = image,
            placeholderBackground = placeholderBackground,
            placeholderTextColor = placeholderTextColor,
            placeholderStyle = placeholderStyle,
            shimmerColor = shimmerColor,
            modifier = modifier,
            onClick = { previewOpen = true },
        )

        is AiMarkdownImageSource.Inline -> {
            val bitmap by produceState<ImageBitmap?>(initialValue = null, key1 = source.base64) {
                value = withContext(Dispatchers.IO) { decodeAiInlineImage(source.base64) }
            }
            val shown = bitmap
            if (shown == null) {
                Box(
                    modifier = modifier
                        .size(MarkdownImageMinSize)
                        .clip(RoundedCornerShape(8.dp))
                        .aiShimmer(
                            isLoading = true,
                            baseColor = placeholderBackground,
                            shimmerColor = shimmerColor,
                        ),
                )
            } else {
                BoxWithConstraints(
                    modifier = modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { previewOpen = true },
                ) {
                    val density = LocalDensity.current
                    val hasBoundedWidth = constraints.hasBoundedWidth
                    val hasBoundedHeight = constraints.hasBoundedHeight
                    val maxW = if (hasBoundedWidth) maxWidth else 320.dp
                    val maxH = if (hasBoundedHeight) maxHeight else null
                    val scale = minOf(
                        1f,
                        with(density) { maxW.toPx() } / shown.width.toFloat(),
                        maxH?.let { with(density) { it.toPx() } / shown.height.toFloat() } ?: 1f,
                    )
                    var targetW = with(density) { (shown.width * scale).toDp() }.coerceAtLeast(MarkdownImageMinSize)
                    var targetH = with(density) { (shown.height * scale).toDp() }.coerceAtLeast(MarkdownImageMinSize)
                    if (hasBoundedWidth && targetW > maxW) targetW = maxW
                    if (maxH != null && targetH > maxH) targetH = maxH
                    Image(
                        bitmap = shown,
                        contentDescription = image.alt,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.size(targetW, targetH),
                    )
                }
            }
        }

        null -> AiMarkdownImagePlaceholder(
            image = image,
            background = placeholderBackground,
            textColor = placeholderTextColor,
            style = placeholderStyle,
            modifier = modifier,
        )
    }
    if (previewOpen && source != null) {
        val previewImage = when (source) {
            is AiMarkdownImageSource.Network -> AiPreviewImage.RemoteUrl(source.url)
            is AiMarkdownImageSource.Inline -> AiPreviewImage.DataUri(image.url.trim())
        }
        AiImagePagerDialog(
            images = listOf(previewImage),
            initialPage = 0,
            closeLabel = stringResource(R.string.ai_image_close),
            onDismiss = { previewOpen = false },
        )
    }
}

@Composable
private fun AiMarkdownNetworkImage(
    url: String,
    image: MarkdownInline.Image,
    placeholderBackground: Color,
    placeholderTextColor: Color,
    placeholderStyle: TextStyle,
    shimmerColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val request = remember(url) {
        ImageRequest.Builder(context)
            .data(url)
            .crossfade(false)
            .build()
    }
    var loading by remember(url) { mutableStateOf(true) }
    var failed by remember(url) { mutableStateOf(false) }

    if (failed) {
        AiMarkdownImagePlaceholder(
            image = image,
            background = placeholderBackground,
            textColor = placeholderTextColor,
            style = placeholderStyle,
            modifier = modifier,
        )
    } else {
        Box(
            modifier = modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onClick),
        ) {
            AsyncImage(
                model = request,
                contentDescription = image.alt,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .widthIn(min = MarkdownImageMinSize)
                    .heightIn(min = MarkdownImageMinSize),
                onState = { state ->
                    when (state) {
                        is AsyncImagePainter.State.Success -> loading = false
                        is AsyncImagePainter.State.Error -> {
                            loading = false
                            failed = true
                        }

                        else -> Unit
                    }
                },
            )
            // 与 rikkahub 的 ZoomableAsyncImage 一致：只在加载中挂 shimmer，完成即移除
            if (loading) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .aiShimmer(
                            isLoading = true,
                            baseColor = placeholderBackground,
                            shimmerColor = shimmerColor,
                        ),
                )
            }
        }
    }
}

@Composable
private fun AiMarkdownImagePlaceholder(
    image: MarkdownInline.Image,
    background: Color,
    textColor: Color,
    style: TextStyle,
    modifier: Modifier = Modifier,
) {
    val rawUrl = image.url.trim()
    val label = "🖼 " + (image.alt?.takeIf { it.isNotBlank() } ?: when {
        rawUrl.startsWith("data:", ignoreCase = true) -> "图片"
        rawUrl.isNotEmpty() -> rawUrl.take(MaxPlaceholderUrlLength)
        else -> ""
    })
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(background)
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        BasicText(
            text = label,
            style = style.copy(color = textColor),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private sealed interface AiMarkdownImageSource {
    data class Network(val url: String) : AiMarkdownImageSource
    data class Inline(val base64: String) : AiMarkdownImageSource
}

private fun parseAiMarkdownImageSource(raw: String): AiMarkdownImageSource? {
    val url = raw.trim()
    if (url.isEmpty()) return null
    if (url.startsWith("https://", ignoreCase = true) || url.startsWith("http://", ignoreCase = true)) {
        return AiMarkdownImageSource.Network(url)
    }
    if (url.startsWith("data:", ignoreCase = true)) {
        val base64 = extractBase64FromDataUri(url) ?: return null
        return AiMarkdownImageSource.Inline(base64)
    }
    return null
}

private val MarkdownImageMinSize = 120.dp
private const val MaxPlaceholderUrlLength = 160