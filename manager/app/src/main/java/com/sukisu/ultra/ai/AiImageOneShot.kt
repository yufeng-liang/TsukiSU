package com.sukisu.ultra.ai

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.window.DialogWindowProvider
import com.sukisu.ultra.ui.util.LocalOneShotTransitionEnabled
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.min

/**
 * 全屏看图「一镜到底」的源缩略图信息：点击缩略图时记录它在窗口里的位置、圆角和
 * 已解码的小图，浮层打开时把这张小图从原位置展开到全屏，关闭时再缩回原位置。
 *
 * 看图浮层是独立 Dialog 窗口，没法直接用 miuix-nav 的 route 共享元素；这里在浮层内
 * 叠一层从缩略图坐标出发的展开/收起画面，视觉语义与页面一镜到底一致。
 */
internal data class AiImageOneShotOrigin(
    val bounds: Rect,
    val cornerRadiusDp: Float,
    val placeholder: AiPreviewPlaceholder?,
    val contentScale: ContentScale = ContentScale.Fit,
    val targetHorizontalPaddingDp: Float = 0f,
    val targetVerticalPaddingDp: Float = 0f,
    val timestampMs: Long = SystemClock.uptimeMillis(),
)

internal object AiImageOneShotOriginStore {
    private const val MAX_AGE_MS = 1_500L
    private var origin: AiImageOneShotOrigin? = null

    fun record(
        bounds: Rect,
        cornerRadiusDp: Float,
        placeholder: AiPreviewPlaceholder?,
        contentScale: ContentScale = ContentScale.Fit,
        targetHorizontalPaddingDp: Float = 0f,
        targetVerticalPaddingDp: Float = 0f,
    ) {
        if (!bounds.width.isFinite() || !bounds.height.isFinite() ||
            bounds.width <= 0f || bounds.height <= 0f
        ) {
            origin = null
            return
        }
        origin = AiImageOneShotOrigin(
            bounds = bounds,
            cornerRadiusDp = cornerRadiusDp,
            placeholder = placeholder,
            contentScale = contentScale,
            targetHorizontalPaddingDp = targetHorizontalPaddingDp,
            targetVerticalPaddingDp = targetVerticalPaddingDp,
        )
    }

    fun consumeFresh(): AiImageOneShotOrigin? {
        val current = origin
        origin = null
        if (current == null) return null
        val age = SystemClock.uptimeMillis() - current.timestampMs
        if (age !in 0..MAX_AGE_MS) return null
        if (current.placeholder?.isValid != true) return null
        return current
    }

    fun clear() {
        origin = null
    }
}

/** 在缩略图点击前调用；bounds 还没测量出来时清空记录，避免下次误用旧位置。 */
internal fun recordAiImageOneShot(
    bounds: Rect?,
    cornerRadiusDp: Float,
    placeholder: AiPreviewPlaceholder?,
    contentScale: ContentScale = ContentScale.Fit,
    targetHorizontalPaddingDp: Float = 0f,
    targetVerticalPaddingDp: Float = 0f,
) {
    if (bounds == null) {
        AiImageOneShotOriginStore.clear()
        return
    }
    AiImageOneShotOriginStore.record(
        bounds = bounds,
        cornerRadiusDp = cornerRadiusDp,
        placeholder = placeholder,
        contentScale = contentScale,
        targetHorizontalPaddingDp = targetHorizontalPaddingDp,
        targetVerticalPaddingDp = targetVerticalPaddingDp,
    )
}

/** 记录缩略图在窗口坐标系里的实时位置，供看图浮层做展开/收起动画。 */
internal fun Modifier.onAiImageBoundsChanged(onBounds: (Rect) -> Unit): Modifier =
    onGloballyPositioned { onBounds(it.boundsInWindow()) }

internal class AiImageOneShotController(
    val origin: AiImageOneShotOrigin?,
    private val scope: CoroutineScope,
    private val onDismissed: () -> Unit,
) {
    val progress = Animatable(if (origin == null) 1f else 0f)
    var started by mutableStateOf(origin == null)
        private set
    var dismissing by mutableStateOf(false)
        private set
    private var closed = false

    /** 进入尚未结束、正在收起或进度还没到全屏时，才把展开画面叠在 ImagePager 之上。 */
    val overlayVisible: Boolean
        get() = origin != null && (!started || dismissing || progress.value < 0.999f)

    suspend fun playEnter() {
        if (started) return
        started = true
        if (origin == null) return
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 300, easing = FastOutSlowInEasing),
        )
    }

    /** 关闭浮层：有一镜到底源时先播收起动画，结束后再通知宿主真正关闭。 */
    fun requestClose(animate: Boolean = true) {
        if (closed) return
        if (!animate || origin == null || !started) {
            closed = true
            onDismissed()
            return
        }
        if (dismissing) return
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

@Composable
internal fun rememberAiImageOneShot(
    containerSize: IntSize,
    onDismiss: () -> Unit,
): AiImageOneShotController {
    val scope = rememberCoroutineScope()
    val enabled = LocalOneShotTransitionEnabled.current
    val origin = remember(enabled) {
        if (enabled) {
            AiImageOneShotOriginStore.consumeFresh()
        } else {
            AiImageOneShotOriginStore.clear()
            null
        }
    }
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    val controller = remember(origin, scope) {
        AiImageOneShotController(
            origin = origin,
            scope = scope,
            onDismissed = { currentOnDismiss() },
        )
    }
    LaunchedEffect(controller, containerSize) {
        if (controller.origin != null && containerSize != IntSize.Zero) {
            controller.playEnter()
        }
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

/**
 * 看图浮层的黑色遮罩由 [AiImageOneShotController] 的进度自行控制淡入淡出；
 * 关掉系统 Dialog 自带的背景压暗，避免打开第一帧源缩略图周围突然变暗、破坏一镜到底连续性。
 */
@Composable
internal fun DisableDialogDimBehind() {
    val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
    SideEffect {
        dialogWindow?.setDimAmount(0f)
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