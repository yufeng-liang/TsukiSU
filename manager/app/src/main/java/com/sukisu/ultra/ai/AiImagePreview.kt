package com.sukisu.ultra.ai

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.compose.AsyncImagePainter
import coil.request.ImageRequest
import com.sukisu.ultra.R
import com.sukisu.ultra.ksuApp
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request

/**
 * 聊天里刚显示过的缩略图画布缓存（路径 → 已解码小图）。缩略图还在列表里时点开全屏，
 * 可以直接拿它先占位，不用等原图重新解码出第一帧；只保留最近少量条目，避免长期占内存。
 */
private object AiLoadedThumbnailCache {
    // 单张宽图最多约 1080×720×4 ≈ 3MB；限制 8 条且总估算内存不超过 12MB，
    // 避免全局单例长期把大图 painter 钉在内存里（Coil 自己的内存缓存还会另持一份）。
    private const val MAX_ENTRIES = 8
    private const val MAX_BYTES = 12L * 1024 * 1024
    private val entries = object : LinkedHashMap<String, AiPreviewPlaceholder>(16, 0.75f, true) {}
    private val entryBytes = HashMap<String, Long>()
    private var totalBytes = 0L

    private fun estimateBytes(placeholder: AiPreviewPlaceholder): Long {
        val width = placeholder.size.width
        val height = placeholder.size.height
        if (width <= 0f || height <= 0f) return 0L
        return (width * height * 4f).toLong().coerceAtLeast(1L)
    }

    @Synchronized
    fun put(path: String, placeholder: AiPreviewPlaceholder) {
        entries.remove(path)?.let { old ->
            totalBytes -= entryBytes.remove(path) ?: estimateBytes(old)
        }
        val bytes = estimateBytes(placeholder)
        entries[path] = placeholder
        entryBytes[path] = bytes
        totalBytes += bytes
        val iterator = entries.entries.iterator()
        while (iterator.hasNext() && (entries.size > MAX_ENTRIES || totalBytes > MAX_BYTES)) {
            val eldest = iterator.next()
            iterator.remove()
            totalBytes -= entryBytes.remove(eldest.key) ?: estimateBytes(eldest.value)
        }
        totalBytes = totalBytes.coerceAtLeast(0L)
    }

    @Synchronized
    fun get(path: String): AiPreviewPlaceholder? = entries[path]
}

/** 工具图片的展示样式，调用方按所在位置区分，避免把详情大图塞进同一种网格。 */
internal enum class AiImageStripStyle {
    /** 工具步骤里的紧凑横向缩略图条：64dp 高、4dp 间距、可横向滑动。 */
    Compact,

    /** 工具详情弹层里的大图区：每张图占满可用宽度，纵向铺开，适合全宽查看。 */
    FullWidth,
}

private val CompactThumbHeight = 64.dp
// rikkahub 用 `height(64.dp).wrapContentWidth()` 让宽图自然变宽；这里保留自适应宽度，
// 但给竖图/加载占位兜底 64dp 最小宽度，否则竖屏截图缩略图会窄到看不清失败提示。
private val CompactThumbMinWidth = 64.dp
private val CompactThumbMaxWidth = 160.dp
private val CompactThumbSpacing = 4.dp
private val FullWidthThumbFallbackHeight = 180.dp
private val FullWidthThumbSpacing = 8.dp

/**
 * 聊天里的图片（AI 生图、MCP 工具图）共用这一层缩略图：加载中流光占位、加载失败明确提示、点一下进全屏看图。
 *
 * - [AiImageStripStyle.Compact] 对齐 rikkahub `ChatMessageTools` 的工具输出图片：
 *   64dp 高、4dp 间距、横向可滑的 `LazyRow`，宽图按原始比例变宽；
 * - [AiImageStripStyle.FullWidth] 对齐 rikkahub `DefaultToolPreview` 的详情图片：
 *   每张图 `fillMaxWidth()` 纵向排列，适合在弹层里查看整张大图。
 *
 * 全屏看图复用 [AiImagePagerDialog]（底层是 rikkahub 同款 image-viewer 库），同一条消息里的多张图可左右滑动。
 */
@Composable
internal fun AiImageStrip(
    paths: List<String>,
    style: AiImageStripStyle,
    originKeys: List<Any>,
    onPreview: (Int) -> Unit,
) {
    if (paths.isEmpty()) return
    val haptics = rememberAiHaptics()
    when (style) {
        AiImageStripStyle.Compact -> {
            LazyRow(
                modifier = Modifier.wrapContentWidth(),
                horizontalArrangement = Arrangement.spacedBy(CompactThumbSpacing),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                items(paths.size, key = { it }) { index ->
                    val path = paths[index]
                    AiImageThumb(
                        path = path,
                        originKey = originKeys.getOrNull(index),
                        compactHeight = CompactThumbHeight,
                        onLoaded = { placeholder -> AiLoadedThumbnailCache.put(path, placeholder) },
                        onClick = {
                            haptics.tap()
                            onPreview(index)
                        },
                    )
                }
            }
        }

        AiImageStripStyle.FullWidth -> {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(FullWidthThumbSpacing),
            ) {
                paths.forEachIndexed { index, path ->
                    AiImageThumb(
                        path = path,
                        originKey = originKeys.getOrNull(index),
                        fullWidth = true,
                        onLoaded = { placeholder -> AiLoadedThumbnailCache.put(path, placeholder) },
                        onClick = {
                            haptics.tap()
                            onPreview(index)
                        },
                    )
                }
            }
        }
    }
}

private enum class AiImageThumbState { Loading, Loaded, Failed }

@Composable
private fun AiImageThumb(
    path: String,
    originKey: Any?,
    onLoaded: (AiPreviewPlaceholder) -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    compactHeight: Dp? = null,
    fullWidth: Boolean = false,
) {
    val context = LocalContext.current
    var state by remember(path) { mutableStateOf(AiImageThumbState.Loading) }
    var bounds by remember(path) { mutableStateOf<Rect?>(null) }
    var loadedPlaceholder by remember(path) { mutableStateOf<AiPreviewPlaceholder?>(null) }
    var aspectRatio by remember(path) { mutableStateOf<Float?>(null) }
    RegisterAiImageOneShot(
        originKey = originKey,
        bounds = bounds,
        cornerRadiusDp = 12f,
        placeholder = loadedPlaceholder,
    )
    // 流式期间父级每几十毫秒就重组一次：请求必须随路径缓存，否则每帧都要重新构建请求，
    // Coil 反复比较/切换请求会让底部静止图片出现闪烁。
    val request = remember(context, path) {
        ImageRequest.Builder(context)
            .data(File(path))
            .crossfade(false)
            .build()
    }
    val clickModifier = if (state == AiImageThumbState.Failed) Modifier else Modifier.clickable(onClick = onClick)
    val frame: @Composable (Modifier) -> Unit = { containerModifier ->
        Box(
            modifier = containerModifier
                .clip(RoundedCornerShape(12.dp))
                .background(ImagePlaceholderBackground)
                .onAiImageBoundsChanged { bounds = it }
                .then(clickModifier),
            contentAlignment = Alignment.Center,
        ) {
            if (state == AiImageThumbState.Failed) {
                // 失败态也撑满容器，避免图片从加载占位骤然缩成提示文字导致下方内容跳动。
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText(
                        text = stringResource(R.string.ai_image_load_failed),
                        style = TextStyle(
                            color = ImagePlaceholderText,
                            fontSize = if (compactHeight != null) 10.sp else 13.sp,
                            textAlign = TextAlign.Center,
                        ),
                        maxLines = if (compactHeight != null) 3 else 2,
                        modifier = Modifier.padding(horizontal = if (compactHeight != null) 4.dp else 12.dp),
                    )
                }
            } else {
                AsyncImage(
                    model = request,
                    contentDescription = stringResource(R.string.ai_image_preview),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                    onState = { imageState ->
                        when (imageState) {
                            is AsyncImagePainter.State.Success -> {
                                state = AiImageThumbState.Loaded
                                val painter = imageState.painter
                                val size = painter.intrinsicSize
                                if (size.isSpecified && size.width > 0f && size.height > 0f) {
                                    aspectRatio = size.width / size.height
                                    val placeholder = AiPreviewPlaceholder(painter, size)
                                    loadedPlaceholder = placeholder
                                    onLoaded(placeholder)
                                }
                            }

                            is AsyncImagePainter.State.Error -> state = AiImageThumbState.Failed
                            else -> Unit
                        }
                    },
                )
                if (state == AiImageThumbState.Loading) {
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .aiShimmer(
                                isLoading = true,
                                baseColor = ImageShimmerBase,
                                shimmerColor = ImageShimmerHighlight,
                            ),
                    )
                }
            }
        }
    }
    when {
        compactHeight != null -> {
            val width = aspectRatio
                ?.takeIf { it > 0f }
                ?.let { (compactHeight * it).coerceIn(CompactThumbMinWidth, CompactThumbMaxWidth) }
                ?: CompactThumbMinWidth
            frame(Modifier.height(compactHeight).width(width))
        }

        fullWidth -> {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val height = aspectRatio
                    ?.takeIf { it > 0f }
                    ?.let { (maxWidth / it).coerceAtLeast(1.dp) }
                    ?: FullWidthThumbFallbackHeight
                frame(Modifier.fillMaxWidth().height(height))
            }
        }

        else -> frame(modifier)
    }
}

/** 已发送的工具图 / AI 生图的全屏看图宿主：initialIndex 为 null 时不显示，非 null 时打开对应那一页。 */
@Composable
internal fun AiImagePreviewHost(
    paths: List<String>,
    originKeys: List<Any>,
    initialIndex: Int?,
    onDismiss: () -> Unit,
) {
    if (initialIndex == null || paths.isEmpty()) return
    val images = remember(paths) {
        paths.map { path -> AiPreviewImage.LocalFile(path, AiLoadedThumbnailCache.get(path)) }
    }
    AiImagePagerDialog(
        images = images,
        originKeys = originKeys,
        initialPage = initialIndex,
        closeLabel = stringResource(R.string.ai_image_close),
        onDismiss = onDismiss,
    )
}

/** 待发送图片的全屏看图宿主：base64 走统一看图浮层，多条待发图片可左右滑动、缩放与保存。 */
@Composable
internal fun AiPendingImagePreviewHost(
    images: List<AiImage>,
    originKeys: List<Any>,
    initialIndex: Int?,
    onDismiss: () -> Unit,
    thumbnails: List<ImageBitmap?> = emptyList(),
) {
    if (initialIndex == null || images.isEmpty()) return
    val previewImages = remember(images, thumbnails) {
        images.mapIndexed { index, image ->
            val placeholder = thumbnails.getOrNull(index)?.let { bitmap ->
                AiPreviewPlaceholder(
                    painter = BitmapPainter(bitmap),
                    size = Size(bitmap.width.toFloat(), bitmap.height.toFloat()),
                )
            }
            AiPreviewImage.fromAiImage(image).withPlaceholder(placeholder)
        }
    }
    AiImagePagerDialog(
        images = previewImages,
        originKeys = originKeys,
        initialPage = initialIndex,
        closeLabel = stringResource(R.string.ai_image_close),
        onDismiss = onDismiss,
    )
}

/**
 * 把图片存进系统相册。Android 10 起走 MediaStore 的 Pictures/TsukiSU，不需要存储权限；
 * 更老的系统直接写公共 Pictures 目录，没有权限时返回 false 由调用方提示失败。
 */
internal fun saveImageToGallery(context: Context, path: String): Boolean = runCatching {
    val file = File(path)
    if (!file.isFile) return false
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, file.name)
            put(MediaStore.Images.Media.MIME_TYPE, mimeOf(file.name))
            put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/TsukiSU")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
        resolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out) } } ?: return false
        values.clear()
        values.put(MediaStore.Images.Media.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
        true
    } else {
        @Suppress("DEPRECATION")
        val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "TsukiSU")
        if (!dir.isDirectory && !dir.mkdirs()) return false
        file.copyTo(File(dir, file.name), overwrite = true)
        true
    }
}.getOrDefault(false)

/**
 * Markdown 图片 / base64 图片存相册：支持 data:image base64 与 http(s) 网络图。
 * 对应 rikkahub FilesManager.saveMessageImage 的多种来源，额外做了 20MB 大小上限与 10s/20s 超时保护。
 */
internal suspend fun saveAiUrlImageToGallery(
    context: Context,
    rawUrl: String,
    headers: Map<String, String> = emptyMap(),
): Boolean =
    withContext(Dispatchers.IO) {
        runCatching {
            val url = rawUrl.trim()
            val bytes = when {
                url.startsWith("data:", ignoreCase = true) -> {
                    val base64 = extractBase64FromDataUri(url) ?: return@runCatching false
                    if (!base64WithinDecodeLimit(base64)) return@runCatching false
                    Base64.decode(base64, Base64.DEFAULT)
                }

                url.startsWith("http://", ignoreCase = true) ||
                    url.startsWith("https://", ignoreCase = true) -> {
                    if (url.length > MAX_REMOTE_IMAGE_URL_LENGTH) return@runCatching false
                    downloadRemoteImageBytes(url, headers) ?: return@runCatching false
                }

                else -> return@runCatching false
            }
            val file = writeTempImageFile(context, bytes)
            try {
                saveImageToGallery(context, file.absolutePath)
            } finally {
                file.delete()
            }
        }.getOrDefault(false)
    }

private fun downloadRemoteImageBytes(
    url: String,
    headers: Map<String, String> = emptyMap(),
): ByteArray? {
    // 公网 Markdown 图：http/https 都放行，但内网/环回/链路本地/元数据主机禁止，
    // 每一跳重定向都重新过 scheme + 主机名校验，DNS 建连侧再复验一次。
    val guarded = AiImageUrlGuard.validate(url, AiImageUrlGuard.Policy.PUBLIC_MARKDOWN) ?: return null
    val client = ksuApp.okhttpClient.newBuilder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .dns(AiImageUrlGuard.verifyingDns(allowPrivate = false))
        .addNetworkInterceptor(
            AiImageUrlGuard.redirectGuardInterceptor(AiImageUrlGuard.Policy.PUBLIC_MARKDOWN, null),
        )
        .build()
    val request = Request.Builder()
        .url(guarded)
        .apply { headers.forEach { (name, value) -> header(name, value) } }
        .build()
    return runCatching {
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return@use null
            val body = response.body ?: return@use null
            val source = body.source()
            if (source.request(MAX_REMOTE_IMAGE_BYTES + 1)) return@use null
            source.readByteArray()
        }
    }.getOrNull()
}

private fun writeTempImageFile(context: Context, bytes: ByteArray): File {
    val ext = when {
        bytes.size >= 3 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() -> "jpg"
        bytes.size >= 4 && bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() -> "png"
        bytes.size >= 6 && bytes[0] == 'G'.code.toByte() && bytes[1] == 'I'.code.toByte() -> "gif"
        bytes.size >= 12 && bytes[0] == 'R'.code.toByte() && bytes[8] == 'W'.code.toByte() -> "webp"
        else -> "png"
    }
    val file = File(context.cacheDir, "ai-gallery-${System.currentTimeMillis()}.$ext")
    file.writeBytes(bytes)
    return file
}

private const val MAX_REMOTE_IMAGE_BYTES = 20L * 1024 * 1024
private const val MAX_REMOTE_IMAGE_URL_LENGTH = 4096

/** 按扩展名猜 MIME；工具图目前只会有 png/jpeg/webp/gif 这几种。 */
private fun mimeOf(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
    "jpg", "jpeg" -> "image/jpeg"
    "webp" -> "image/webp"
    "gif" -> "image/gif"
    else -> "image/png"
}

// 无主题上下文依赖的占位流光配色：暗色聊天背景上都能看清的一层浅灰扫光。
private val ImageShimmerBase = Color(0xFF808080).copy(alpha = 0.28f)
private val ImageShimmerHighlight = Color(0xFFB0B0B0).copy(alpha = 0.50f)
private val ImagePlaceholderBackground = Color(0xFF808080).copy(alpha = 0.16f)
private val ImagePlaceholderText = Color(0xFF8A8A8A)
