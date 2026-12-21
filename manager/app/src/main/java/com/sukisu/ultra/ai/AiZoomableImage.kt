package com.sukisu.ultra.ai

import android.graphics.BitmapFactory
import android.util.Base64
import android.widget.Toast
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImagePainter
import coil.compose.rememberAsyncImagePainter
import coil.request.ImageRequest
import com.jvziyaoyao.scale.image.pager.ImagePager
import com.jvziyaoyao.scale.zoomable.pager.PagerGestureScope
import com.jvziyaoyao.scale.zoomable.pager.rememberZoomablePagerState
import com.sukisu.ultra.R
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 聊天里所有需要全屏看图的图片统一成这三种来源，和 rikkahub 的 `images: List<String>` 对应：
 * 本地文件路径 / http(s) 远程图 / data:image base64。
 */
internal sealed interface AiPreviewImage {
    data class LocalFile(val path: String) : AiPreviewImage

    /** [headers] 用于需要特定 UA / Referer 才放行的网络图床（例如酷安）；普通公网图片留空即可。 */
    data class RemoteUrl(
        val url: String,
        val headers: Map<String, String> = emptyMap(),
    ) : AiPreviewImage

    data class DataUri(val rawUrl: String) : AiPreviewImage

    companion object {
        fun fromAiImage(image: AiImage): AiPreviewImage =
            DataUri("data:${image.mimeType};base64,${image.base64}")
    }
}

/**
 * 全屏看图浮层，与 rikkahub 的 `ImagePreviewDialog` 完全同一套实现：
 * - 底层直接用 `com.jvziyaoyao.scale:image-viewer` 的 [ImagePager]（rikkahub 用的同一个库）：
 *   双指缩放、放大后拖动带惯性滑动与边界回弹、双击缩放、旋转手势，未放大时左右滑动翻页，切页重置缩放；
 * - 图片加载中每页居中显示转圈指示；加载失败时保持加载态；
 * - 长按图片弹出「保存到相册」按钮，保存中显示“正在保存…”提示，完成后 toast 成功/失败；
 *   平时不显示任何常驻操作按钮，保证看图区域干净；
 * - 单击图片关闭（弹出保存按钮时单击先收起按钮），右上角保留关闭按钮，系统返回键也可关闭。
 */
@Composable
internal fun AiImagePagerDialog(
    images: List<AiPreviewImage>,
    initialPage: Int,
    closeLabel: String,
    onDismiss: () -> Unit,
    showPageIndicator: Boolean = false,
    captions: List<String> = emptyList(),
) {
    if (images.isEmpty()) return
    val context = LocalContext.current
    val haptics = rememberAiHaptics()
    val scope = rememberCoroutineScope()
    val state = rememberZoomablePagerState(
        initialPage = initialPage.coerceIn(0, images.lastIndex),
    ) { images.size }
    val saveLabel = stringResource(R.string.ai_image_save_to_gallery)
    val savingText = stringResource(R.string.ai_image_saving)
    val savedText = stringResource(R.string.ai_image_saved)
    val failedText = stringResource(R.string.ai_image_save_failed)
    val density = LocalDensity.current
    val caption = captions.getOrNull(state.currentPage)?.trim().orEmpty()
    var saving by remember { mutableStateOf(false) }
    var saveActionVisible by remember { mutableStateOf(false) }
    var captionHeightPx by remember { mutableStateOf(0) }
    var reloadKey by remember { mutableIntStateOf(0) }
    val failedPages = remember { mutableStateMapOf<Int, Boolean>() }
    // 翻页后收起上一页弹出的保存按钮，避免把操作带到新图片上。
    LaunchedEffect(state.currentPage) {
        saveActionVisible = false
    }
    // 按钮弹出后 5 秒没有操作就自动收起，不在画面上常驻。
    LaunchedEffect(saveActionVisible) {
        if (saveActionVisible) {
            delay(5_000L)
            saveActionVisible = false
        }
    }
    LaunchedEffect(caption) {
        if (caption.isEmpty()) captionHeightPx = 0
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        // 黑色半透明看图浮层：固定用浅色系统栏图标，浅色主题下也不会变成看不清的深色图标。
        DialogSystemBarAppearance(darkTheme = true)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.78f)),
        ) {
            ImagePager(
                modifier = Modifier
                    .fillMaxSize()
                    .semantics {
                        // TalkBack 用户没法“长按”原始手势层，通过自定义无障碍操作提供保存入口。
                        customActions = listOf(
                            CustomAccessibilityAction(saveLabel) {
                                if (!saving) saveActionVisible = true
                                true
                            },
                        )
                    },
                pagerState = state,
                detectGesture = PagerGestureScope(
                    onTap = {
                        if (saveActionVisible) {
                            saveActionVisible = false
                        } else {
                            haptics.tap()
                            onDismiss()
                        }
                    },
                    onLongPress = {
                        if (!saving) {
                            haptics.longPress()
                            saveActionVisible = true
                        }
                    },
                ),
                imageLoader = { index ->
                    val image = images.getOrElse(index) { images.first() }
                    rememberAiPreviewPainter(
                        image = image,
                        reloadKey = reloadKey,
                        onErrorChange = { failed ->
                            if (failed) {
                                failedPages[index] = true
                            } else {
                                failedPages.remove(index)
                            }
                        },
                    )
                },
                imageLoading = {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = Color.LightGray)
                    }
                },
            )
            if (failedPages[state.currentPage] == true) {
                // 加载失败不能永远停在转圈：给出明确失败态与手动重试入口。
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.Black.copy(alpha = 0.62f))
                            .clickable(role = Role.Button) {
                                haptics.tap()
                                failedPages.remove(state.currentPage)
                                reloadKey++
                            }
                            .padding(horizontal = 24.dp, vertical = 18.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.ai_image_load_failed),
                            color = Color.White,
                            fontSize = 14.sp,
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = stringResource(R.string.ai_image_retry),
                            color = Color(0xFF7BB8FF),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 16.dp),
            ) {
                val captionHeightDp = with(density) { captionHeightPx.toDp() }
                if (caption.isNotEmpty()) {
                    Text(
                        text = caption,
                        color = Color.White,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        textAlign = TextAlign.Center,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .onSizeChanged { captionHeightPx = it.height }
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.Black.copy(alpha = 0.45f))
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
                if (saveActionVisible) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            // 浮在图注上方，不参与图注布局，弹出/收起时图注位置保持不动。
                            .padding(
                                bottom = if (caption.isNotEmpty()) captionHeightDp + 8.dp else 0.dp,
                            )
                            .clip(RoundedCornerShape(50))
                            .background(Color.Black.copy(alpha = 0.62f))
                            .clickable(enabled = !saving, role = Role.Button) {
                                if (saving) return@clickable
                                haptics.tap()
                                saveActionVisible = false
                                saving = true
                                val current = images.getOrElse(state.currentPage) { images.first() }
                                // 与 rikkahub 一样：保存期间一直显示进行中提示，结束后收起再弹结果 toast
                                val progressToast = Toast.makeText(context, savingText, Toast.LENGTH_LONG)
                                progressToast.show()
                                scope.launch {
                                    var ok = false
                                    try {
                                        ok = saveAiPreviewImageToGallery(context, current)
                                    } finally {
                                        // 看图页在保存途中被关闭时协程会被取消，也要收起进度提示。
                                        progressToast.cancel()
                                        saving = false
                                    }
                                    if (!isActive) return@launch
                                    Toast.makeText(
                                        context,
                                        if (ok) savedText else failedText,
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                }
                            }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FileDownload,
                            contentDescription = null,
                            tint = Color.White,
                        )
                        Text(
                            text = saveLabel,
                            color = Color.White,
                            fontSize = 14.sp,
                        )
                    }
                }
            }
            if (showPageIndicator && images.size > 1) {
                Text(
                    text = "${state.currentPage + 1} / ${images.size}",
                    color = Color.White,
                    fontSize = 13.sp,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .statusBarsPadding()
                        .padding(top = 18.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color.Black.copy(alpha = 0.45f))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(16.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.45f))
                    .clickable(role = Role.Button) {
                        haptics.tap()
                        onDismiss()
                    }
                    .padding(10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = closeLabel,
                    tint = Color.White,
                )
            }
        }
    }
}

/** 把三种来源统一解析成 ImagePager 需要的 (model, intrinsicSize)；未加载完成时返回 (null, null) 显示加载圈。 */
@Composable
private fun rememberAiPreviewPainter(
    image: AiPreviewImage,
    reloadKey: Int,
    onErrorChange: (Boolean) -> Unit,
): Pair<Any?, Size?> = when (image) {
    is AiPreviewImage.LocalFile -> rememberCoilPreviewPainter(
        model = File(image.path),
        reloadKey = reloadKey,
        onErrorChange = onErrorChange,
    )
    is AiPreviewImage.RemoteUrl -> rememberCoilPreviewPainter(
        model = image.url,
        headers = image.headers,
        reloadKey = reloadKey,
        onErrorChange = onErrorChange,
    )
    is AiPreviewImage.DataUri -> rememberDataUriPreviewPainter(
        rawUrl = image.rawUrl,
        reloadKey = reloadKey,
        onErrorChange = onErrorChange,
    )
}

@Composable
private fun rememberCoilPreviewPainter(
    model: Any,
    headers: Map<String, String> = emptyMap(),
    reloadKey: Int = 0,
    onErrorChange: (Boolean) -> Unit = {},
): Pair<Any?, Size?> {
    val context = LocalContext.current
    val request = remember(model, headers, reloadKey) {
        ImageRequest.Builder(context)
            .data(model)
            .crossfade(false)
            .apply {
                headers.forEach { (name, value) -> addHeader(name, value) }
            }
            .build()
    }
    val painter = rememberAsyncImagePainter(request)
    val painterState = painter.state
    LaunchedEffect(painterState) {
        val failed = painterState is AsyncImagePainter.State.Error
        onErrorChange(failed)
        if (failed) {
            android.util.Log.w(
                "AiPreviewImage",
                "Coil load failed: model=$model headers=${headers.keys}",
                painterState.result.throwable,
            )
        }
    }
    val size = remember(painter, painterState) {
        if (painterState is AsyncImagePainter.State.Success) {
            painter.intrinsicSize.takeIf { it.isSpecified && it.width > 0f && it.height > 0f }
        } else {
            null
        }
    }
    return if (size != null) painter to size else null to null
}

@Composable
private fun rememberDataUriPreviewPainter(
    rawUrl: String,
    reloadKey: Int,
    onErrorChange: (Boolean) -> Unit,
): Pair<Any?, Size?> {
    val base64 = remember(rawUrl) { extractBase64FromDataUri(rawUrl) }
    val bitmap by produceState<ImageBitmap?>(initialValue = null, key1 = base64, key2 = reloadKey) {
        value = if (base64 == null) {
            null
        } else {
            withContext(Dispatchers.IO) {
                decodeAiInlineImage(base64, PreviewMaxDecodedImageSide)
            }
        }
    }
    val failed = base64 == null
    LaunchedEffect(failed) { onErrorChange(failed) }
    val shown = bitmap
    return if (shown == null) {
        null to null
    } else {
        rememberBitmapPreviewPainter(shown)
    }
}

@Composable
private fun rememberBitmapPreviewPainter(bitmap: ImageBitmap): Pair<Any?, Size?> {
    val painter: Painter = remember(bitmap) { BitmapPainter(bitmap) }
    return painter to Size(bitmap.width.toFloat(), bitmap.height.toFloat())
}

/** 从 data:image/...;base64,xxx 里取出 base64 主体；不合法返回 null。 */
internal fun extractBase64FromDataUri(raw: String): String? {
    val url = raw.trim()
    if (!url.startsWith("data:", ignoreCase = true)) return null
    val comma = url.indexOf(',')
    if (comma <= 0) return null
    val meta = url.substring(5, comma)
    if (!meta.endsWith(";base64", ignoreCase = true)) return null
    val mime = meta.dropLast(7).substringBefore(';').trim().lowercase()
    if (!mime.startsWith("image/")) return null
    return url.substring(comma + 1).takeIf { it.isNotBlank() }
}

/** 内联 base64 图采样解码：全屏用 2560px 上限（接近原图），正文缩略用 1280px 上限。 */
internal fun decodeAiInlineImage(
    base64: String,
    maxSide: Int = DefaultDecodedImageSide,
): ImageBitmap? = runCatching {
    if (!base64WithinDecodeLimit(base64)) return@runCatching null
    val bytes = Base64.decode(base64, Base64.DEFAULT)
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > maxSide) sample *= 2
    BitmapFactory.decodeByteArray(
        bytes,
        0,
        bytes.size,
        BitmapFactory.Options().apply { inSampleSize = sample },
    )?.asImageBitmap()
}.getOrNull()

internal suspend fun saveAiPreviewImageToGallery(
    context: android.content.Context,
    image: AiPreviewImage,
): Boolean = when (image) {
    is AiPreviewImage.LocalFile -> withContext(Dispatchers.IO) {
        saveImageToGallery(context, image.path)
    }

    is AiPreviewImage.RemoteUrl -> saveAiUrlImageToGallery(context, image.url, image.headers)
    is AiPreviewImage.DataUri -> saveAiUrlImageToGallery(context, image.rawUrl)
}

/**
 * rikkahub 同款图片加载流光（ui/modifier/Shimmer.kt）：一条斜向亮带在占位块上循环扫过。
 * 只有 [isLoading] 为 true 时才挂动画，加载完成后自动失效不再重组。
 */
@Composable
internal fun Modifier.aiShimmer(
    isLoading: Boolean,
    baseColor: Color,
    shimmerColor: Color,
    durationMillis: Int = 1200,
    angle: Float = 20f,
    gradientWidthRatio: Float = 0.5f,
): Modifier = composed {
    if (!isLoading) {
        this
    } else {
        var size by remember { mutableStateOf(IntSize.Zero) }
        val transition = rememberInfiniteTransition(label = "AiShimmerTransition")
        val translateAnimation = transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = durationMillis, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "AiShimmerTranslate",
        )
        val angleRad = Math.toRadians(angle.toDouble()).toFloat()
        this
            .onGloballyPositioned { layoutCoordinates ->
                size = layoutCoordinates.size
            }
            .drawBehind {
                drawRect(baseColor)
                if (size == IntSize.Zero) return@drawBehind
                val width = size.width.toFloat()
                val height = size.height.toFloat()
                if (width <= 0f || height <= 0f) return@drawBehind
                val diagonal = sqrt(width * width + height * height)
                val gradientWidth = diagonal * gradientWidthRatio
                val totalDistance = diagonal + gradientWidth
                val currentOffset = translateAnimation.value * totalDistance - gradientWidth
                val startX = currentOffset * cos(angleRad)
                val startY = currentOffset * sin(angleRad)
                val endX = (currentOffset + gradientWidth) * cos(angleRad)
                val endY = (currentOffset + gradientWidth) * sin(angleRad)
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(baseColor, shimmerColor, baseColor),
                        start = Offset(startX, startY),
                        end = Offset(endX, endY),
                    ),
                )
            }
    }
}

private const val DefaultDecodedImageSide = 1280
private const val PreviewMaxDecodedImageSide = 2560