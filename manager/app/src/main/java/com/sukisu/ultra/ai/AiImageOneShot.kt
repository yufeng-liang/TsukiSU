package com.sukisu.ultra.ai

import android.view.View
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.sukisu.ultra.ui.util.LocalOneShotTransitionEnabled
import com.sukisu.ultra.ui.util.OneShotCloseAction
import com.sukisu.ultra.ui.util.decideOneShotCloseAction
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.min

/**
 * 全屏看图「一镜到底」的源缩略图信息：点击缩略图时记录它在窗口里的位置、圆角和
 * 已解码的小图，浮层打开时把这张小图从原位置展开到全屏，关闭时再缩回目标图片的缩略图位置。
 *
 * 看图浮层是独立 Dialog 窗口，没法直接用 miuix-nav 的 route 共享元素；这里在浮层内
 * 叠一层从缩略图坐标出发的展开/收起画面，视觉语义与页面一镜到底一致。
 *
 * 缩略图存活期间会持续登记在 [AiImageOneShotOriginStore] 中，因此翻到下一张图再返回时，
 * 只要那张图的缩略图还在当前页面可见，也能缩回它的位置；缩略图已被滚出/回收则直接关闭。
 */
internal data class AiImageOneShotOrigin(
    val bounds: Rect,
    val cornerRadiusDp: Float,
    val placeholder: AiPreviewPlaceholder?,
    val contentScale: ContentScale = ContentScale.Fit,
    val targetHorizontalPaddingDp: Float = 0f,
    val targetVerticalPaddingDp: Float = 0f,
    /** 缩略图所属 View；Activity 重建/旋转后旧登记随视图销毁自动失效。 */
    val ownerView: View? = null,
)

internal object AiImageOneShotOriginStore {
    private val origins = HashMap<Any, AiImageOneShotOrigin>()

    fun update(
        key: Any,
        bounds: Rect?,
        cornerRadiusDp: Float,
        placeholder: AiPreviewPlaceholder?,
        contentScale: ContentScale = ContentScale.Fit,
        targetHorizontalPaddingDp: Float = 0f,
        targetVerticalPaddingDp: Float = 0f,
        ownerView: View? = null,
    ) {
        if (bounds == null || !bounds.width.isFinite() || !bounds.height.isFinite() ||
            bounds.width <= 0f || bounds.height <= 0f
        ) {
            origins.remove(key)
            return
        }
        origins[key] = AiImageOneShotOrigin(
            bounds = bounds,
            cornerRadiusDp = cornerRadiusDp,
            placeholder = placeholder,
            contentScale = contentScale,
            targetHorizontalPaddingDp = targetHorizontalPaddingDp,
            targetVerticalPaddingDp = targetVerticalPaddingDp,
            ownerView = ownerView,
        )
    }

    fun remove(key: Any) {
        origins.remove(key)
    }

    /**
     * 查找目标页缩略图的实时位置。找不到、没有占位图、缩略图所属视图已随 Activity 销毁、
     * 或者缩略图已经不在当前窗口可见范围时返回 null，调用方直接关闭浮层，避免动画飞向屏幕外
     * 或已经销毁的缩略图。
     */
    fun resolve(key: Any?, containerSize: IntSize): AiImageOneShotOrigin? {
        if (key == null) return null
        val current = origins[key] ?: return null
        if (current.ownerView?.isAttachedToWindow == false) {
            origins.remove(key)
            return null
        }
        if (!current.bounds.width.isFinite() || !current.bounds.height.isFinite() ||
            current.bounds.width <= 0f || current.bounds.height <= 0f
        ) return null
        if (current.placeholder?.isValid != true) return null
        if (containerSize.width > 0 && containerSize.height > 0) {
            val left = max(current.bounds.left, 0f)
            val top = max(current.bounds.top, 0f)
            val right = min(current.bounds.right, containerSize.width.toFloat())
            val bottom = min(current.bounds.bottom, containerSize.height.toFloat())
            if (right - left <= 0f || bottom - top <= 0f) return null
        }
        return current
    }
}

/**
 * 在缩略图可组合项里调用：缩略图的窗口位置 / 占位图 / 圆角变化时更新实时登记，
 * 离开组合或切到非一镜到底风格时注销。
 *
 * 关闭/非 ONE_SHOT 时与页面/弹窗锚点保持一致：立即清理同 key 的旧登记并短路，
 * 不再挂 SideEffect 更新，也不再让 [onAiImageBoundsChanged] 挂位置监听。
 */
@Composable
internal fun RegisterAiImageOneShot(
    originKey: Any?,
    bounds: Rect?,
    cornerRadiusDp: Float,
    placeholder: AiPreviewPlaceholder?,
    contentScale: ContentScale = ContentScale.Fit,
    targetHorizontalPaddingDp: Float = 0f,
    targetVerticalPaddingDp: Float = 0f,
) {
    val key = originKey ?: return
    val enabled = LocalOneShotTransitionEnabled.current
    val ownerView = LocalView.current
    DisposableEffect(key, enabled) {
        if (!enabled) {
            // 切到 MIUIX/AOSP 或自定义背景时清掉上一次启用时留下的锚点，避免全局表残留。
            AiImageOneShotOriginStore.remove(key)
        }
        onDispose {
            if (enabled) {
                AiImageOneShotOriginStore.remove(key)
            }
        }
    }
    if (!enabled) return
    SideEffect {
        AiImageOneShotOriginStore.update(
            key = key,
            bounds = bounds,
            cornerRadiusDp = cornerRadiusDp,
            placeholder = placeholder,
            contentScale = contentScale,
            targetHorizontalPaddingDp = targetHorizontalPaddingDp,
            targetVerticalPaddingDp = targetVerticalPaddingDp,
            ownerView = ownerView,
        )
    }
}

/**
 * 看图浮层也是独立 Dialog 窗口：源缩略图与浮层都用 `boundsInWindow()` 记录/测量，
 * 依赖页面窗口与 Dialog 窗口都铺满全屏（`usePlatformDefaultWidth = false` 且
 * `decorFitsSystemWindows = false`）处于同一坐标系，调用方不要改成带默认边距的 Dialog。
 */
@Composable
internal fun Modifier.onAiImageBoundsChanged(onBounds: (Rect) -> Unit): Modifier {
    if (!LocalOneShotTransitionEnabled.current) return this
    return onGloballyPositioned { onBounds(it.boundsInWindow()) }
}

internal class AiImageOneShotController(
    initialOrigin: AiImageOneShotOrigin?,
    private val resolveCurrentOrigin: () -> AiImageOneShotOrigin?,
    private val scope: CoroutineScope,
    private val onDismissed: () -> Unit,
) {
    var origin by mutableStateOf(initialOrigin)
        private set
    val progress = Animatable(if (initialOrigin == null) 1f else 0f)
    var started by mutableStateOf(initialOrigin == null)
        private set
    var dismissing by mutableStateOf(false)
        private set
    private var closed = false

    /** 进入尚未结束、正在收起或进度还没到全屏时，才把展开画面叠在 ImagePager 之上。 */
    val overlayVisible: Boolean
        get() = aiImageOverlayVisible(
            hasOrigin = origin != null,
            started = started,
            dismissing = dismissing,
            progress = progress.value,
        )

    suspend fun playEnter() {
        if (!aiImageShouldRunEnter(dismissing, closed, origin != null, started, progress.value)) return
        started = true
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 300, easing = FastOutSlowInEasing),
        )
    }

    /**
     * 关闭浮层：先按「当前停留在哪一页」查那张图缩略图的实时位置，找到且仍在当前页面可见时
     * 缩回它的位置；找不到（翻到没有可见缩略图的图片、或缩略图被滚走）则直接关闭。
     */
    fun requestClose(animate: Boolean = true) {
        if (closed) return
        if (dismissing) return
        val target = if (animate && started) resolveCurrentOrigin() else null
        when (decideOneShotCloseAction(animate, started, target != null)) {
            OneShotCloseAction.DISMISS -> {
                closed = true
                onDismissed()
                return
            }
            OneShotCloseAction.ANIMATE_BACK -> {
                origin = target
                dismissing = true
                scope.launch {
                    progress.animateTo(
                        targetValue = 0f,
                        animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
                    )
                    closed = true
                    onDismissed()
                }
            }
        }
    }
}

/**
 * 与 [oneShotShouldRunEnter] 同一条护栏：容器尺寸/insets 变化会重启 LaunchedEffect，
 * 中途被取消的展开动画必须能重新接上，否则 started=true 但进度停在 0，大图只剩遮罩/空白。
 */
internal fun aiImageShouldRunEnter(
    dismissing: Boolean,
    closed: Boolean,
    hasOrigin: Boolean,
    started: Boolean,
    progress: Float,
): Boolean = !dismissing && !closed && hasOrigin && (!started || progress < 1f)

/** 看图展开遮罩是否仍需要显示（进入未完成、正在收起、或进度尚未到全屏）。 */
internal fun aiImageOverlayVisible(
    hasOrigin: Boolean,
    started: Boolean,
    dismissing: Boolean,
    progress: Float,
): Boolean = hasOrigin && (!started || dismissing || progress < 0.999f)

@Composable
internal fun rememberAiImageOneShot(
    containerSize: IntSize,
    initialOriginKey: Any?,
    currentOriginKey: () -> Any?,
    onDismiss: () -> Unit,
): AiImageOneShotController {
    val scope = rememberCoroutineScope()
    val enabled = LocalOneShotTransitionEnabled.current
    val enabledState = rememberUpdatedState(enabled)
    val currentKeyState = rememberUpdatedState(currentOriginKey)
    val containerSizeState = rememberUpdatedState(containerSize)
    val initialOrigin = remember(enabled, initialOriginKey) {
        if (enabled) {
            AiImageOneShotOriginStore.resolve(initialOriginKey, IntSize.Zero)
        } else {
            null
        }
    }
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    val controller = remember(initialOrigin, scope) {
        AiImageOneShotController(
            initialOrigin = initialOrigin,
            resolveCurrentOrigin = resolve@{
                if (!enabledState.value) {
                    null
                } else {
                    AiImageOneShotOriginStore.resolve(
                        key = currentKeyState.value(),
                        containerSize = containerSizeState.value,
                    )
                }
            },
            scope = scope,
            onDismissed = { currentOnDismiss() },
        )
    }
    val readyToEnter = controller.origin != null && containerSize != IntSize.Zero
    LaunchedEffect(controller, readyToEnter) {
        if (readyToEnter) controller.playEnter()
    }
    return controller
}

/**
 * 叠在浮层内容之上的展开/收起画面：从缩略图矩形插值到全屏居中 Fit 矩形，
 * 同时按进度淡入黑色遮罩；进入结束或关闭结束后由调用方隐藏。
 */
@Composable
internal fun AiImageOneShotOverlay(
    controller: AiImageOneShotController,
    modifier: Modifier = Modifier,
) {
    val origin = controller.origin ?: return
    val placeholder = origin.placeholder?.takeIf { it.isValid } ?: return
    val density = LocalDensity.current
    val progress = controller.progress.value.coerceIn(0f, 1f)
    val source = origin.bounds
    val painter = placeholder.painter
    val imageWidth = placeholder.size.width.coerceAtLeast(1f)
    val imageHeight = placeholder.size.height.coerceAtLeast(1f)
    val horizontalPaddingPx = with(density) { origin.targetHorizontalPaddingDp.dp.toPx() }
    val verticalPaddingPx = with(density) { origin.targetVerticalPaddingDp.dp.toPx() }
    val startCornerPx = with(density) { origin.cornerRadiusDp.dp.toPx() }
    val startCrop = origin.contentScale == ContentScale.Crop ||
        origin.contentScale == ContentScale.FillWidth ||
        origin.contentScale == ContentScale.FillHeight
    val startCoverScale = max(source.width / imageWidth, source.height / imageHeight)
    val startFitScale = min(source.width / imageWidth, source.height / imageHeight)
    val startScale = if (startCrop) startCoverScale else startFitScale

    Canvas(modifier = modifier.fillMaxSize()) {
        val availableWidth = (size.width - horizontalPaddingPx * 2f).coerceAtLeast(1f)
        val availableHeight = (size.height - verticalPaddingPx * 2f).coerceAtLeast(1f)
        val endScale = min(availableWidth / imageWidth, availableHeight / imageHeight)
        val targetWidth = imageWidth * endScale
        val targetHeight = imageHeight * endScale
        val targetRect = Rect(
            left = horizontalPaddingPx + (availableWidth - targetWidth) / 2f,
            top = verticalPaddingPx + (availableHeight - targetHeight) / 2f,
            right = horizontalPaddingPx + (availableWidth + targetWidth) / 2f,
            bottom = verticalPaddingPx + (availableHeight + targetHeight) / 2f,
        )
        val clipRect = lerpRect(source, targetRect, progress)
        val radius = startCornerPx * (1f - progress)
        val scale = startScale + (endScale - startScale) * progress
        val drawWidth = imageWidth * scale
        val drawHeight = imageHeight * scale
        val drawLeft = clipRect.center.x - drawWidth / 2f
        val drawTop = clipRect.center.y - drawHeight / 2f
        val path = Path().apply {
            addRoundRect(
                RoundRect(
                    clipRect.left,
                    clipRect.top,
                    clipRect.right,
                    clipRect.bottom,
                    CornerRadius(radius.coerceAtLeast(0f)),
                ),
            )
        }
        clipPath(path) {
            translate(left = drawLeft, top = drawTop) {
                with(painter) {
                    draw(size = Size(drawWidth, drawHeight))
                }
            }
        }
    }
}

private fun lerpRect(start: Rect, end: Rect, fraction: Float): Rect {
    val t = fraction.coerceIn(0f, 1f)
    return Rect(
        left = start.left + (end.left - start.left) * t,
        top = start.top + (end.top - start.top) * t,
        right = start.right + (end.right - start.right) * t,
        bottom = start.bottom + (end.bottom - start.bottom) * t,
    )
}