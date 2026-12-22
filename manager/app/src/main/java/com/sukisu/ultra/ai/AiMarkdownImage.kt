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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.painter.BitmapPainter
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
import com.sukisu.ultra.ui.screen.modulerepo.coolapkImageHeadersFor
import com.sukisu.ultra.ui.screen.modulerepo.coolapkOriginalImageUrl
import com.sukisu.ultra.ui.screen.modulerepo.coolapkThumbnailImageUrl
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
    val headers = remember(source) {
        (source as? AiMarkdownImageSource.Network)?.let { coolapkImageHeadersFor(it.url) }.orEmpty()
    }
    val previewImage = remember(source, image.url, headers) {
        when (source) {
            is AiMarkdownImageSource.Network ->
                AiPreviewImage.RemoteUrl(coolapkOriginalImageUrl(source.url), headers)

            is AiMarkdownImageSource.Inline -> AiPreviewImage.DataUri(image.url.trim())
            null -> null
        }
    }
    var loadedPlaceholder by remember(image.url) { mutableStateOf<AiPreviewPlaceholder?>(null) }
    // 把同一条消息里的所有 Markdown 图片登记到共享列表，点开任意一张都能左右滑看其它图片。
    val gallery = LocalAiMarkdownImageGallery.current
    val originKey = remember { Any() }
    val onPlaceholderLoaded: (AiPreviewPlaceholder) -> Unit = { placeholder ->
        if (loadedPlaceholder?.painter !== placeholder.painter) {
            loadedPlaceholder = placeholder
            gallery?.updatePlaceholder(originKey, placeholder)
        }
    }
    DisposableEffect(gallery, previewImage) {
        if (gallery != null && previewImage != null) {
            gallery.register(originKey, previewImage)
            loadedPlaceholder?.let { gallery.updatePlaceholder(originKey, it) }
        }
        onDispose { gallery?.unregister(originKey) }
    }
    LaunchedEffect(loadedPlaceholder) {
        gallery?.updatePlaceholder(originKey, loadedPlaceholder)
    }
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
            originKey = originKey,
            url = source.url,
            headers = headers,
            image = image,
            placeholderBackground = placeholderBackground,
            placeholderTextColor = placeholderTextColor,
            placeholderStyle = placeholderStyle,
            shimmerColor = shimmerColor,
            modifier = modifier,
            onClick = { previewOpen = true },
            onLoaded = onPlaceholderLoaded,
        )

        is AiMarkdownImageSource.Inline -> {
            // 必须区分「正在解码」和「解码失败」：失败也停留在流光状态会让坏图永远转圈。
            val inlineState by produceState<AiInlineImageState>(
                initialValue = AiInlineImageState.Loading,
                key1 = source.base64,
            ) {
                val decoded = withContext(Dispatchers.IO) { decodeAiInlineImage(source.base64) }
                value = if (decoded != null) AiInlineImageState.Ready(decoded) else AiInlineImageState.Failed
            }
            when (val current = inlineState) {
                AiInlineImageState.Loading -> Box(
                    modifier = modifier
                        .size(MarkdownImageMinSize)
                        .clip(RoundedCornerShape(8.dp))
                        .aiShimmer(
                            isLoading = true,
                            baseColor = placeholderBackground,
                            shimmerColor = shimmerColor,
                        ),
                )

                AiInlineImageState.Failed -> AiMarkdownImagePlaceholder(
                    image = image,
                    background = placeholderBackground,
                    textColor = placeholderTextColor,
                    style = placeholderStyle,
                    modifier = modifier,
                )

                is AiInlineImageState.Ready -> {
                    val shown = current.bitmap
                    val placeholder = remember(shown) {
                        AiPreviewPlaceholder(
                            painter = BitmapPainter(shown),
                            size = Size(shown.width.toFloat(), shown.height.toFloat()),
                        )
                    }
                    LaunchedEffect(placeholder) { onPlaceholderLoaded(placeholder) }
                    var inlineBounds by remember(image.url, shown) { mutableStateOf<Rect?>(null) }
                    RegisterAiImageOneShot(
                        originKey = originKey,
                        bounds = inlineBounds,
                        cornerRadiusDp = 8f,
                        placeholder = placeholder,
                    )
                    BoxWithConstraints(
                        modifier = modifier
                            .clip(RoundedCornerShape(8.dp))
                            .onAiImageBoundsChanged { inlineBounds = it }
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
        }

        null -> AiMarkdownImagePlaceholder(
            image = image,
            background = placeholderBackground,
            textColor = placeholderTextColor,
            style = placeholderStyle,
            modifier = modifier,
        )
    }
    if (previewOpen && previewImage != null) {
        val galleryImages = gallery?.snapshot().orEmpty()
        val galleryKeys = gallery?.originKeys().orEmpty()
        val fallbackImage = previewImage.withPlaceholder(loadedPlaceholder)
        val pagerImages = galleryImages.takeIf { it.isNotEmpty() } ?: listOfNotNull(fallbackImage)
        val pagerKeys = galleryKeys.takeIf { it.size == pagerImages.size } ?: listOf(originKey)
        val page = gallery?.indexOf(originKey)?.takeIf { it in pagerImages.indices } ?: 0
        AiImagePagerDialog(
            images = pagerImages,
            originKeys = pagerKeys,
            initialPage = page,
            closeLabel = stringResource(R.string.ai_image_close),
            onDismiss = { previewOpen = false },
        )
    }
}

@Composable
private fun AiMarkdownNetworkImage(
    originKey: Any,
    url: String,
    headers: Map<String, String>,
    image: MarkdownInline.Image,
    placeholderBackground: Color,
    placeholderTextColor: Color,
    placeholderStyle: TextStyle,
    shimmerColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onLoaded: (AiPreviewPlaceholder) -> Unit,
) {
    val context = LocalContext.current
    val thumbnailUrl = remember(url) { coolapkThumbnailImageUrl(url) }
    val originalUrl = remember(url) { coolapkOriginalImageUrl(url) }
    var useOriginalOnRetry by remember(url) { mutableStateOf(false) }
    val requestUrl = if (useOriginalOnRetry) originalUrl else thumbnailUrl
    val request = remember(requestUrl, headers) {
        ImageRequest.Builder(context)
            .data(requestUrl)
            .crossfade(false)
            .apply {
                headers.forEach { (name, value) -> addHeader(name, value) }
            }
            .build()
    }
    var loading by remember(url) { mutableStateOf(true) }
    var failed by remember(url) { mutableStateOf(false) }
    var placeholderReported by remember(url) { mutableStateOf(false) }
    var bounds by remember(url) { mutableStateOf<Rect?>(null) }
    var loadedPlaceholder by remember(url) { mutableStateOf<AiPreviewPlaceholder?>(null) }
    RegisterAiImageOneShot(
        originKey = originKey,
        bounds = if (failed) null else bounds,
        cornerRadiusDp = 8f,
        placeholder = if (failed) null else loadedPlaceholder,
    )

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
                .onAiImageBoundsChanged { bounds = it }
                .clickable { onClick() },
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
                        is AsyncImagePainter.State.Success -> {
                            loading = false
                            if (!placeholderReported) {
                                val painter = state.painter
                                val size = painter.intrinsicSize
                                if (size.isSpecified && size.width > 0f && size.height > 0f) {
                                    placeholderReported = true
                                    val placeholder = AiPreviewPlaceholder(painter, size)
                                    loadedPlaceholder = placeholder
                                    onLoaded(placeholder)
                                }
                            }
                        }
                        is AsyncImagePainter.State.Error -> {
                            if (!useOriginalOnRetry && originalUrl != thumbnailUrl) {
                                // 缩略图变体失败时自动退回原图再试一次，与列表配图的降级策略一致。
                                useOriginalOnRetry = true
                                loading = true
                                placeholderReported = false
                                loadedPlaceholder = null
                                failed = false
                            } else {
                                loading = false
                                failed = true
                            }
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

private sealed interface AiInlineImageState {
    data object Loading : AiInlineImageState
    data object Failed : AiInlineImageState
    data class Ready(val bitmap: ImageBitmap) : AiInlineImageState
}

/**
 * 同一条助手消息内 Markdown 图片的共享登记表：用于点击大图时拿到整条消息的图片列表与当前索引。
 * 用 SnapshotStateList，缩略图加载完成后补 placeholder 时已打开的浮层能收到更新并重组；
 * token 用引用相等定位，重复 URL 的多张图也能各占一页。
 */
internal class AiMarkdownImageGallery {
    private data class Entry(val token: Any, val image: AiPreviewImage, val order: Long)

    private companion object {
        // 一条长消息里可能有很多图，只给最近 12 张保留已解码缩略图占位，避免把整条消息的位图都钉在内存。
        const val MAX_PLACEHOLDERS = 12
    }

    private val entries = mutableStateListOf<Entry>()
    private var nextOrder = 0L

    fun register(token: Any, image: AiPreviewImage) {
        entries += Entry(token, image, nextOrder++)
    }

    fun unregister(token: Any?) {
        if (token != null) entries.removeAll { it.token === token }
    }

    /** 缩略图加载完成后补上 placeholder，全屏打开时可立即显示小图再淡入原图。 */
    fun updatePlaceholder(token: Any?, placeholder: AiPreviewPlaceholder?) {
        if (token == null || placeholder == null) return
        val index = entries.indexOfFirst { it.token === token }
        if (index >= 0) {
            val entry = entries[index]
            if (entry.image.placeholder == null &&
                entries.count { it.image.placeholder != null } >= MAX_PLACEHOLDERS
            ) {
                val oldestIndex = entries.indexOfFirst { it.image.placeholder != null && it.token !== token }
                if (oldestIndex >= 0) {
                    val oldest = entries[oldestIndex]
                    entries[oldestIndex] = oldest.copy(image = oldest.image.withPlaceholder(null))
                }
            }
            entries[index] = entry.copy(image = entry.image.withPlaceholder(placeholder))
        }
    }

    fun snapshot(): List<AiPreviewImage> = entries.map { it.image }

    /** 与 [snapshot] 一一对应的缩略图登记 key，供看图浮层按当前页解析缩略图位置。 */
    fun originKeys(): List<Any> = entries.map { it.token }

    fun indexOf(token: Any?): Int =
        if (token == null) -1 else entries.indexOfFirst { it.token === token }
}

internal val LocalAiMarkdownImageGallery = staticCompositionLocalOf<AiMarkdownImageGallery?> { null }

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