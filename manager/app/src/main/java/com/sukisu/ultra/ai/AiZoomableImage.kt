package com.sukisu.ultra.ai

import android.content.Context
import android.graphics.BitmapFactory
import android.util.Base64
import android.util.LruCache
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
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
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImagePainter
import coil.compose.rememberAsyncImagePainter
import coil.imageLoader
import coil.request.ImageRequest
import com.jvziyaoyao.scale.image.pager.ImagePager
import com.jvziyaoyao.scale.zoomable.pager.PagerGestureScope
import com.jvziyaoyao.scale.zoomable.pager.rememberZoomablePagerState
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.util.DisableDialogDimBehind
import com.sukisu.ultra.ui.util.rememberVpnActive
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import com.sukisu.ultra.ui.util.stableSafeDrawing
import com.sukisu.ultra.ui.util.stableNavigationBarsPadding

// 全屏原图请求最多等 12 秒；超时后即使小图占位还在，也浮出轻量重试提示，避免“看起来没问题实际卡死”。
private const val PREVIEW_LOAD_TIMEOUT_MS = 12_000L

// VPN / 代理下新建 TLS 连接偶发被对端提前关闭（SSLHandshakeException: connection closed），
// 原图请求连续重试几次并逐次拉长间隔，比一失败就直接报“原图加载失败”更贴近真实网络状况。
internal val PREVIEW_RETRY_DELAYS_MS = longArrayOf(400L, 900L, 1_600L, 2_800L)

/**
 * 聊天缩略图里已经成功解码的同一张图。点开全屏时先把它顶上去，避免重新转圈等原图；
 * [painter] 保持原图宽高比，[size] 用作全屏页的初始布局尺寸。
 */
internal data class AiPreviewPlaceholder(
    val painter: Painter,
    val size: Size,
) {
    val isValid: Boolean
        get() = size.isSpecified && size.width > 0f && size.height > 0f
}

/**
 * 全屏看图页里原图的加载阶段。
 * 有缩略图占位时 [ImagePager] 不会进 loading 槽（画面一开始就是用占位画的），
 * 所以必须单独上报阶段，由浮层顶部的「加载原图中」提示把「正在加载」和「加载失败」说清楚。
 */
internal enum class AiPreviewLoadState { Loading, Loaded, Failed }

/**
 * 聊天里所有需要全屏看图的图片统一成这三种来源，和 rikkahub 的 `images: List<String>` 对应：
 * 本地文件路径 / http(s) 远程图 / data:image base64。
 */
internal sealed interface AiPreviewImage {
    /** 缩略图已加载好的低清版本；全屏时先显示它，同时后台加载原图再淡入替换。 */
    val placeholder: AiPreviewPlaceholder?

    data class LocalFile(
        val path: String,
        override val placeholder: AiPreviewPlaceholder? = null,
    ) : AiPreviewImage

    /** [headers] 用于需要特定 UA / Referer 才放行的网络图床（例如酷安）；普通公网图片留空即可。 */
    data class RemoteUrl(
        val url: String,
        val headers: Map<String, String> = emptyMap(),
        override val placeholder: AiPreviewPlaceholder? = null,
    ) : AiPreviewImage

    data class DataUri(
        val rawUrl: String,
        override val placeholder: AiPreviewPlaceholder? = null,
    ) : AiPreviewImage

    fun withPlaceholder(placeholder: AiPreviewPlaceholder?): AiPreviewImage = when (this) {
        is LocalFile -> copy(placeholder = placeholder)
        is RemoteUrl -> copy(placeholder = placeholder)
        is DataUri -> copy(placeholder = placeholder)
    }

    companion object {
        fun fromAiImage(image: AiImage): AiPreviewImage =
            DataUri("data:${image.mimeType};base64,${image.base64}")
    }
}

/**
 * 全屏看图浮层，与 rikkahub 的 `ImagePreviewDialog` 完全同一套实现：
 * - 底层直接用 `com.jvziyaoyao.scale:image-viewer` 的 [ImagePager]（rikkahub 用的同一个库）：
 *   双指缩放、放大后拖动带惯性滑动与边界回弹、双击缩放、旋转手势，未放大时左右滑动翻页，切页重置缩放；
 * - 图片加载中每页居中显示转圈指示；有缩略图占位时先显示小图、原图成功后淡入；
 *   加载失败时显示失败遮罩和重试入口（已有小图时只浮一条轻量重试提示，不挡画面）；
 * - 长按图片弹出「保存到相册」按钮，保存中显示“正在保存…”提示，完成后 toast 成功/失败；
 *   平时不显示任何常驻操作按钮，保证看图区域干净；
 * - 单击图片关闭（不触发触感反馈；弹出保存按钮时单击先收起按钮），右上角关闭按钮等操作保留触感反馈；
 *   打开时隐藏手机状态栏，系统返回键也可关闭。
 */
@Composable
internal fun AiImagePagerDialog(
    images: List<AiPreviewImage>,
    originKeys: List<Any?> = emptyList(),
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
    val vpnActive = rememberVpnActive()
    val showCoolapkVpnHint = vpnActive &&
        (images.getOrNull(state.currentPage) as? AiPreviewImage.RemoteUrl)
            ?.url
            ?.contains("coolapk.com", ignoreCase = true) == true
    var saving by remember { mutableStateOf(false) }
    var saveActionVisible by remember { mutableStateOf(false) }
    // 保存按钮跟随长按位置弹出：记录按下点、根容器尺寸和按钮自身尺寸来夹紧位置。
    var saveActionAnchor by remember { mutableStateOf<Offset?>(null) }
    val pointerDownPosition = remember { arrayOfNulls<Offset>(1) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    var saveButtonSize by remember { mutableStateOf(IntSize.Zero) }
    var captionHeightPx by remember { mutableStateOf(0) }
    var reloadKey by remember { mutableIntStateOf(0) }
    // 每页原图的加载阶段：失败提示和顶部「加载原图中」都读它。缺省视为加载中，避免提示闪烁。
    val pageStates = remember { mutableStateMapOf<Int, AiPreviewLoadState>() }
    // 页码指示器和右上角关闭按钮共享同一套显隐：打开或切页时出现 1.5 秒后淡出，图片放大后立即隐藏。
    val isZoomed by remember(state) {
        derivedStateOf {
            (state.zoomableViewState.value?.scale?.value ?: 1f) > 1.01f
        }
    }
    var viewerChromeVisible by remember { mutableStateOf(true) }
    // 翻页后收起上一页弹出的保存按钮，避免把操作带到新图片上。
    LaunchedEffect(state.currentPage) {
        saveActionVisible = false
        saveActionAnchor = null
    }
    LaunchedEffect(state.currentPage, images.size) {
        viewerChromeVisible = true
        delay(1_500L)
        viewerChromeVisible = false
    }
    LaunchedEffect(isZoomed) {
        if (isZoomed) viewerChromeVisible = false
    }
    // 当前页左右相邻的远程原图主动预加载到 Coil 内存/磁盘缓存；
    // ImagePager 只组合当前页，避免相邻页和预加载同时发重复请求，滑到相邻页时直接命中缓存。
    val prefetchDisposables = remember { mutableMapOf<Int, coil.request.Disposable>() }
    var prefetchReloadKey by remember { mutableIntStateOf(reloadKey) }
    DisposableEffect(Unit) {
        onDispose {
            prefetchDisposables.values.forEach { it.dispose() }
            prefetchDisposables.clear()
        }
    }
    LaunchedEffect(state.currentPage, images, reloadKey) {
        val loader = context.imageLoader
        // 手动重试会更新 reloadKey：先取消旧预取，再按新请求重新预取相邻页。
        if (prefetchReloadKey != reloadKey) {
            prefetchReloadKey = reloadKey
            prefetchDisposables.values.forEach { it.dispose() }
            prefetchDisposables.clear()
        }
        val keepPages = setOf(state.currentPage - 1, state.currentPage, state.currentPage + 1)
        prefetchDisposables.keys.filter { it !in keepPages }.forEach { index ->
            prefetchDisposables.remove(index)?.dispose()
        }
        val adjacentPages = listOf(state.currentPage - 1, state.currentPage + 1)
        for (index in adjacentPages) {
            if (index !in images.indices) continue
            val image = images[index] as? AiPreviewImage.RemoteUrl ?: continue
            if (prefetchDisposables[index] != null) continue
            val request = buildPreviewImageRequest(
                context = context,
                model = image.url,
                headers = image.headers,
            )
            prefetchDisposables[index] = loader.enqueue(request)
        }
    }
    // 按钮弹出后 5 秒没有操作就自动收起，不在画面上常驻。
    LaunchedEffect(saveActionVisible) {
        if (saveActionVisible) {
            delay(5_000L)
            saveActionVisible = false
            saveActionAnchor = null
        }
    }
    LaunchedEffect(caption) {
        if (caption.isEmpty()) captionHeightPx = 0
    }
    val saveCurrentImage: () -> Unit = {
        if (!saving) {
            haptics.tap()
            saveActionVisible = false
            saveActionAnchor = null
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
    }

    val initialClampedPage = initialPage.coerceIn(0, images.lastIndex)
    val oneShot = rememberAiImageOneShot(
        containerSize = containerSize,
        initialOriginKey = originKeys.getOrNull(initialClampedPage),
        currentOriginKey = { originKeys.getOrNull(state.currentPage) },
        onDismiss = onDismiss,
    )
    val closeViewer: () -> Unit = {
        oneShot.requestClose()
    }
    Dialog(
        onDismissRequest = closeViewer,
        properties = DialogProperties(
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        // 黑色半透明看图浮层：铺满整屏并隐藏状态栏（沉浸式看图），图标固定为浅色。
        // 隐藏状态栏会让宿主页面拿到的实时 insets 归零，宿主页面与浮层控件都改用 stable* insets 留白，
        // 布局不随状态栏显隐变化，所以不会出现页面高度跳变。
        DialogSystemBarAppearance(darkTheme = true, hideStatusBar = true)
        DisableDialogDimBehind()
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.78f * oneShot.progress.value))
                .onSizeChanged { containerSize = it }
                .pointerInput(Unit) {
                    // PagerGestureScope.onLongPress 不带坐标，先在按下阶段（Initial pass）记住按压点，
                    // 等长按回调触发时再据此把「保存到相册」放到手指附近。
                    awaitEachGesture {
                        val down = awaitFirstDown(
                            requireUnconsumed = false,
                            pass = PointerEventPass.Initial,
                        )
                        pointerDownPosition[0] = down.position
                    }
                },
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = oneShot.progress.value },
            ) {
            ImagePager(
                modifier = Modifier
                    .fillMaxSize()
                    .semantics {
                        // TalkBack 用户没法“长按”原始手势层，通过自定义无障碍操作提供保存入口。
                        customActions = listOf(
                            CustomAccessibilityAction(saveLabel) {
                                if (!saving) {
                                    saveActionAnchor = null
                                    saveActionVisible = true
                                }
                                true
                            },
                        )
                    },
                pagerState = state,
                beyondViewportPageCount = 0,
                detectGesture = PagerGestureScope(
                    onTap = {
                        if (saveActionVisible) {
                            saveActionVisible = false
                            saveActionAnchor = null
                        } else {
                            closeViewer()
                        }
                    },
                    onLongPress = {
                        if (!saving) {
                            haptics.longPress()
                            saveActionAnchor = pointerDownPosition[0]
                            saveActionVisible = true
                        }
                    },
                ),
                imageLoader = { index ->
                    val image = images.getOrElse(index) { images.first() }
                    rememberAiPreviewPainter(
                        image = image,
                        reloadKey = reloadKey,
                        onStateChange = { pageStates[index] = it },
                    )
                },
                imageLoading = {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = Color.LightGray)
                    }
                },
            )
            val hasPlaceholder = images.getOrNull(state.currentPage)
                ?.placeholder
                ?.isValid == true
            val originalState = pageStates[state.currentPage] ?: AiPreviewLoadState.Loading
            if (originalState == AiPreviewLoadState.Failed) {
                if (hasPlaceholder) {
                    // 小图已经能看，原图失败时不要用整屏失败卡片挡住画面：
                    // 在画面底部浮一条轻量提示，点一下重新请求原图。
                    val captionHeightDp = with(density) { captionHeightPx.toDp() }
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .stableNavigationBarsPadding()
                            .padding(horizontal = 24.dp)
                            .padding(
                                bottom = 16.dp +
                                    if (caption.isNotEmpty()) captionHeightDp + 8.dp else 0.dp,
                            ),
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(Color.Black.copy(alpha = 0.58f))
                                .clickable(role = Role.Button) {
                                    haptics.tap()
                                    pageStates.clear()
                                    reloadKey++
                                }
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.ai_image_load_failed) + " · " +
                                    stringResource(R.string.ai_image_retry),
                                color = Color.White,
                                fontSize = 13.sp,
                            )
                        }
                        if (showCoolapkVpnHint) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = stringResource(R.string.module_coolapk_vpn_image_hint),
                                color = Color.White.copy(alpha = 0.84f),
                                fontSize = 11.sp,
                                lineHeight = 15.sp,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .widthIn(max = 300.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color.Black.copy(alpha = 0.5f))
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                            )
                        }
                    }
                } else {
                    // 原图加载失败不能永远停在转圈：给出明确失败态与手动重试入口。
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color.Black.copy(alpha = 0.62f))
                                .clickable(role = Role.Button) {
                                    haptics.tap()
                                    pageStates.clear()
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
                            if (showCoolapkVpnHint) {
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    text = stringResource(R.string.module_coolapk_vpn_image_hint),
                                    color = Color.White.copy(alpha = 0.78f),
                                    fontSize = 11.sp,
                                    lineHeight = 15.sp,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.widthIn(max = 240.dp),
                                )
                            }
                        }
                    }
                }
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .stableNavigationBarsPadding()
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 16.dp),
            ) {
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
            }
            // 顶部提示区：页码指示器（图床大图浏览用）和「加载原图中」上下排列，避免互相遮挡。
            // 有缩略图占位时画面先显示的是模糊小图，原图到位前必须给出明确提示，否则会被当成一直糊着。
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .windowInsetsPadding(WindowInsets.stableSafeDrawing.only(WindowInsetsSides.Top))
                    .padding(top = 18.dp),
            ) {
                AnimatedVisibility(
                    visible = showPageIndicator && images.size > 1 && viewerChromeVisible && !isZoomed,
                    enter = fadeIn(animationSpec = tween(durationMillis = 180)) +
                        scaleIn(initialScale = 0.92f, animationSpec = tween(durationMillis = 180)),
                    exit = fadeOut(animationSpec = tween(durationMillis = 280)) +
                        scaleOut(targetScale = 0.96f, animationSpec = tween(durationMillis = 280)),
                ) {
                    Text(
                        text = "${state.currentPage + 1} / ${images.size}",
                        color = Color.White,
                        fontSize = 13.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color.Black.copy(alpha = 0.45f))
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
                // 原图加载中：无论当前页有没有缩略图占位都显示；加载完成或被判定失败后淡出。
                // 底色压得比其他浮层更实一点，避免透出背后页面的标题文字互相干扰。
                AnimatedVisibility(
                    visible = originalState == AiPreviewLoadState.Loading,
                    enter = fadeIn(animationSpec = tween(durationMillis = 180)),
                    exit = fadeOut(animationSpec = tween(durationMillis = 280)),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color.Black.copy(alpha = 0.78f))
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            color = Color.White,
                            strokeWidth = 1.8.dp,
                        )
                        Text(
                            text = stringResource(R.string.ai_image_loading_original),
                            color = Color.White,
                            fontSize = 13.sp,
                        )
                    }
                }
            }
            AnimatedVisibility(
                visible = viewerChromeVisible && !isZoomed,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .windowInsetsPadding(WindowInsets.stableSafeDrawing.only(WindowInsetsSides.Top))
                    .padding(16.dp),
                enter = fadeIn(animationSpec = tween(durationMillis = 180)) +
                    scaleIn(initialScale = 0.92f, animationSpec = tween(durationMillis = 180)),
                exit = fadeOut(animationSpec = tween(durationMillis = 280)) +
                    scaleOut(targetScale = 0.96f, animationSpec = tween(durationMillis = 280)),
            ) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.45f))
                        .clickable(role = Role.Button) {
                            haptics.tap()
                            closeViewer()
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
            if (saveActionVisible) {
                val anchor = saveActionAnchor
                if (anchor != null) {
                    // 优先贴着长按点弹出：水平居中对齐手指，优先放在手指上方；
                    // 上方空间不够就翻到下方，并夹紧在容器内部，避免贴边或跑出屏幕。
                    val marginPx = with(density) { 12.dp.roundToPx() }
                    val buttonWidth = saveButtonSize.width
                    val buttonHeight = saveButtonSize.height
                    val maxX = (containerSize.width - buttonWidth - marginPx).coerceAtLeast(marginPx)
                    val maxY = (containerSize.height - buttonHeight - marginPx).coerceAtLeast(marginPx)
                    val desiredX = anchor.x - buttonWidth / 2f
                    val aboveY = anchor.y - buttonHeight - marginPx
                    val desiredY = if (aboveY >= marginPx) aboveY else anchor.y + marginPx
                    val buttonX = desiredX.roundToInt().coerceIn(marginPx, maxX)
                    val buttonY = desiredY.roundToInt().coerceIn(marginPx, maxY)
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .offset { IntOffset(buttonX, buttonY) }
                            .onSizeChanged { saveButtonSize = it },
                    ) {
                        SaveImageActionButton(
                            label = saveLabel,
                            saving = saving,
                            onClick = saveCurrentImage,
                        )
                    }
                } else {
                    // 无障碍自定义操作拿不到触屏坐标，退回到图注上方的底部居中位置。
                    val captionHeightDp = with(density) { captionHeightPx.toDp() }
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .stableNavigationBarsPadding()
                            .padding(horizontal = 24.dp)
                            .padding(
                                bottom = 16.dp +
                                    if (caption.isNotEmpty()) captionHeightDp + 8.dp else 0.dp,
                            ),
                    ) {
                        SaveImageActionButton(
                            label = saveLabel,
                            saving = saving,
                            onClick = saveCurrentImage,
                        )
                    }
                }
            }
            }
            if (oneShot.overlayVisible) {
                AiImageOneShotOverlay(
                    controller = oneShot,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

@Composable
private fun SaveImageActionButton(
    label: String,
    saving: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(Color.Black.copy(alpha = 0.62f))
            .clickable(enabled = !saving, role = Role.Button) {
                if (!saving) onClick()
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
            text = label,
            color = Color.White,
            fontSize = 14.sp,
        )
    }
}

/**
 * 全屏原图统一请求构造：
 * 显式给屏幕长边作为解码上限，既保证原图清晰度，也不依赖 AsyncImagePainter 首次绘制才拿到尺寸。
 */
private fun buildPreviewImageRequest(
    context: Context,
    model: Any,
    headers: Map<String, String>,
    retryAttempt: Int = 0,
): ImageRequest {
    val metrics = context.resources.displayMetrics
    val maxSide = maxOf(metrics.widthPixels, metrics.heightPixels)
    return ImageRequest.Builder(context)
        .data(model)
        // 有小图占位时原图 painter 交给 ProgressivePreviewPainter 叠画、本身不会收到 draw 回调，
        // 不显式指定尺寸会让 Coil 一直卡在等 drawSize，原图请求永远不开始（也就没有成功/失败）。
        .size(maxSide, maxSide)
        .crossfade(false)
        .apply {
            headers.forEach { (name, value) -> addHeader(name, value) }
            if (retryAttempt > 0) {
                // ImageRequest 重写了 equals（包含 tags）：加一个仅本地可见的 tag 让重试请求
                // 与上一次失败请求不相等，Coil Compose 的 snapshotFlow 才会真正重新发起加载。
                tag(PreviewRetryTag(retryAttempt))
            }
        }
        .build()
}

private data class PreviewRetryTag(val attempt: Int)

/** 把三种来源统一解析成 ImagePager 需要的 (model, intrinsicSize)；未加载完成时返回 (null, null) 显示加载圈。 */
@Composable
private fun rememberAiPreviewPainter(
    image: AiPreviewImage,
    reloadKey: Int,
    onStateChange: (AiPreviewLoadState) -> Unit,
): Pair<Any?, Size?> {
    val placeholder = image.placeholder?.takeIf { it.isValid }
    val full: Pair<Any?, Size?> = when (image) {
        is AiPreviewImage.LocalFile -> rememberCoilPreviewPainter(
            model = File(image.path),
            reloadKey = reloadKey,
            onStateChange = onStateChange,
        )

        is AiPreviewImage.RemoteUrl -> rememberCoilPreviewPainter(
            model = image.url,
            headers = image.headers,
            reloadKey = reloadKey,
            onStateChange = onStateChange,
        )

        is AiPreviewImage.DataUri -> rememberDataUriPreviewPainter(
            rawUrl = image.rawUrl,
            reloadKey = reloadKey,
            onStateChange = onStateChange,
        )
    }
    if (placeholder == null) return full

    // 先把已加载的小图直接交给 ImagePager，同时后台已经在加载上面的原图请求；
    // 原图完成后用 420ms 淡入覆盖小图，视觉上就是“先显示、再慢慢变清晰”。
    val fullPainter = full.first as? Painter
    val fade by animateFloatAsState(
        targetValue = if (fullPainter != null) 1f else 0f,
        animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
        label = "AiPreviewCrossfade",
    )
    val progressive = remember(placeholder) { ProgressivePreviewPainter(placeholder) }
    SideEffect {
        progressive.fullPainter = fullPainter
        progressive.crossfadeAlpha = fade
    }
    return progressive to placeholder.size
}

/**
 * 全屏看图的渐进加载画布：
 * 1. 始终先画缩略图（低清但同宽高比），所以点开第一帧就有画面，不再转圈；
 * 2. 原图解码完成后再把原图以 0→1 透明度叠在缩略图上方，完成自然变清晰。
 */
private class ProgressivePreviewPainter(
    private val placeholder: AiPreviewPlaceholder,
) : Painter() {
    var fullPainter: Painter? by mutableStateOf(null)
    var crossfadeAlpha: Float by mutableFloatStateOf(0f)

    override val intrinsicSize: Size get() = placeholder.size

    override fun DrawScope.onDraw() {
        val targetSize = size
        with(placeholder.painter) { draw(targetSize) }
        val full = fullPainter ?: return
        val alpha = crossfadeAlpha.coerceIn(0f, 1f)
        if (alpha > 0f) {
            with(full) { draw(targetSize, alpha = alpha) }
        }
    }
}

@Composable
private fun rememberCoilPreviewPainter(
    model: Any,
    headers: Map<String, String> = emptyMap(),
    reloadKey: Int = 0,
    onStateChange: (AiPreviewLoadState) -> Unit = {},
): Pair<Any?, Size?> {
    val context = LocalContext.current
    var retryAttempt by remember(model, headers, reloadKey) { mutableIntStateOf(0) }
    val request = remember(model, headers, reloadKey, retryAttempt) {
        buildPreviewImageRequest(context, model, headers, retryAttempt)
    }
    val painter = rememberAsyncImagePainter(request)
    val painterState = painter.state
    // 每次重试都会生成新的请求，超时计时也随 retryAttempt 重新开始，避免退避期间被上一轮超时误判。
    LaunchedEffect(model, headers, reloadKey, retryAttempt) {
        delay(PREVIEW_LOAD_TIMEOUT_MS)
        val state = painter.state
        if (state !is AsyncImagePainter.State.Success && state !is AsyncImagePainter.State.Error) {
            onStateChange(AiPreviewLoadState.Failed)
            android.util.Log.w(
                "AiPreviewImage",
                "Coil load timeout: model=$model attempt=$retryAttempt headers=${headers.keys}",
            )
        }
    }
    LaunchedEffect(painterState) {
        when (painterState) {
            is AsyncImagePainter.State.Error -> {
                val throwable = painterState.result.throwable
                if (throwable.isTransientPreviewNetworkError() &&
                    retryAttempt < PREVIEW_RETRY_DELAYS_MS.size
                ) {
                    val retryNumber = retryAttempt + 1
                    val retryDelayMs = PREVIEW_RETRY_DELAYS_MS[retryAttempt]
                    // 自动重试期间原图还没到位，仍然算加载中：撤掉可能由超时触发的失败提示，
                    // 顶部「加载原图中」提示保持显示，不在退避等待里闪一下消失。
                    onStateChange(AiPreviewLoadState.Loading)
                    android.util.Log.w(
                        "AiPreviewImage",
                        "Coil load retry $retryNumber/${PREVIEW_RETRY_DELAYS_MS.size} " +
                            "in ${retryDelayMs}ms: model=$model " +
                            "cause=${throwable?.javaClass?.simpleName}: ${throwable?.message}",
                    )
                    delay(retryDelayMs)
                    retryAttempt = retryNumber
                } else {
                    onStateChange(AiPreviewLoadState.Failed)
                    val modelDetail = (model as? File)?.let { file ->
                        " fileExists=${file.exists()} fileBytes=${file.length()}"
                    }.orEmpty()
                    android.util.Log.w(
                        "AiPreviewImage",
                        "Coil load failed: model=$model$modelDetail headers=${headers.keys}",
                        throwable,
                    )
                }
            }

            is AsyncImagePainter.State.Success -> {
                onStateChange(AiPreviewLoadState.Loaded)
                android.util.Log.d(
                    "AiPreviewImage",
                    "Coil loaded: model=$model size=${painterState.painter.intrinsicSize}",
                )
            }

            // Loading/Empty 都是原图还没到位；这里上报「加载中」也让重试后的状态能回到加载中。
            else -> onStateChange(AiPreviewLoadState.Loading)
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

/** VPN/代理下 TLS 握手被提前关闭等瞬时网络错误值得自动重试；本地文件不存在、HTTP 4xx 等不重试。 */
internal fun Throwable?.isTransientPreviewNetworkError(): Boolean {
    var cause: Throwable? = this
    val seen = hashSetOf<Throwable>()
    while (cause != null && seen.add(cause)) {
        when (cause) {
            is javax.net.ssl.SSLException,
            is java.net.SocketException,
            is java.net.SocketTimeoutException,
            is java.io.EOFException -> return true

            is java.io.IOException -> {
                val message = cause.message.orEmpty().lowercase()
                if (message.contains("connection closed") ||
                    message.contains("unexpected end of stream") ||
                    message.contains("connection reset") ||
                    message.contains("broken pipe")
                ) {
                    return true
                }
            }
        }
        cause = cause.cause
    }
    return false
}

@Composable
private fun rememberDataUriPreviewPainter(
    rawUrl: String,
    reloadKey: Int,
    onStateChange: (AiPreviewLoadState) -> Unit,
): Pair<Any?, Size?> {
    val base64 = remember(rawUrl) { extractBase64FromDataUri(rawUrl) }
    val decodeFinished = remember(base64, reloadKey) { mutableStateOf(false) }
    val bitmap by produceState<ImageBitmap?>(initialValue = null, key1 = base64, key2 = reloadKey) {
        value = if (base64 == null) {
            null
        } else {
            withContext(Dispatchers.IO) {
                decodeAiInlineImage(base64, PreviewMaxDecodedImageSide)
            }
        }
        decodeFinished.value = true
    }
    val failed = (base64 == null || decodeFinished.value) && bitmap == null
    val shown = bitmap
    // 解码中 / 解码完成 / 解码失败 三种阶段都上报，顶部「加载原图中」提示跟着它显隐。
    LaunchedEffect(failed, shown) {
        when {
            shown != null -> onStateChange(AiPreviewLoadState.Loaded)
            failed -> {
                onStateChange(AiPreviewLoadState.Failed)
                android.util.Log.w(
                    "AiPreviewImage",
                    "DataUri decode failed: base64Present=${base64 != null} base64Length=${base64?.length ?: 0} maxSide=$PreviewMaxDecodedImageSide",
                )
            }
            else -> onStateChange(AiPreviewLoadState.Loading)
        }
    }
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
): ImageBitmap? {
    val cacheKey = AiInlineImageCacheKey(maxSide, base64)
    aiInlineImageCache.get(cacheKey)?.let { return it }
    val decoded = runCatching {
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
    if (decoded != null) aiInlineImageCache.put(cacheKey, decoded)
    return decoded
}

private data class AiInlineImageCacheKey(val maxSide: Int, val base64: String)

/**
 * 聊天正文里内联 base64 图的解码结果缓存（按位图占用内存限 12MB）。
 *
 * 消息滑出屏幕后图片节点会被 LazyColumn 销毁，再滑回来原本又要重新 Base64 解码 + 采样解码，
 * 期间还要先放一遍流光占位，来回滑过带图消息时会闪。命中后直接返回同一张图，省掉重复解码与闪烁。
 */
private val aiInlineImageCache = object : LruCache<AiInlineImageCacheKey, ImageBitmap>(12 * 1024 * 1024) {
    override fun sizeOf(key: AiInlineImageCacheKey, value: ImageBitmap): Int =
        value.width * value.height * 4
}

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