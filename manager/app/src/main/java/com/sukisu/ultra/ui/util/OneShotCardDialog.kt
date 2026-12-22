package com.sukisu.ultra.ui.util

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.min

/**
 * 「卡片 → 弹窗/浮层」一镜到底的源卡片信息。
 *
 * 页面级跳转由 miuix-nav 的 [oneShotSource] 负责；但弹窗（Dialog / OverlayDialog）不在
 * NavDisplay 路由树里，没法直接用 route 共享元素。这里在源卡片存活期间持续登记它在窗口里的
 * 矩形、圆角和底色，弹窗打开时按 key 取出来做容器展开，关闭时再缩回卡片位置。
 */
internal data class OneShotCardOrigin(
    val bounds: Rect,
    val cornerRadiusDp: Float,
    val containerColor: Color,
)

internal object OneShotCardOriginStore {
    private val origins = HashMap<Any, OneShotCardOrigin>()

    fun update(key: Any, bounds: Rect?, cornerRadiusDp: Float, containerColor: Color) {
        if (bounds == null || !bounds.width.isFinite() || !bounds.height.isFinite() ||
            bounds.width <= 0f || bounds.height <= 0f
        ) {
            origins.remove(key)
            return
        }
        origins[key] = OneShotCardOrigin(
            bounds = bounds,
            cornerRadiusDp = cornerRadiusDp,
            containerColor = containerColor,
        )
    }

    fun remove(key: Any) {
        origins.remove(key)
    }

    /** 源卡片已不在当前窗口可见范围内（滚走 / 被回收 / 尺寸非法）时返回 null，调用方直接打开弹窗。 */
    fun resolve(key: Any?, containerSize: IntSize): OneShotCardOrigin? {
        if (key == null) return null
        val current = origins[key] ?: return null
        if (!current.bounds.width.isFinite() || !current.bounds.height.isFinite() ||
            current.bounds.width <= 0f || current.bounds.height <= 0f
        ) return null
        if (containerSize.width > 0 && containerSize.height > 0) {
            val left = max(current.bounds.left, 0f)
            val top = max(current.bounds.top, 0f)
            val right = min(current.bounds.right, containerSize.width.toFloat())
            val bottom = min(current.bounds.bottom, containerSize.height.toFloat())
            if (right - left <= 0f || bottom - top <= 0f) return null
        }
        return current
    }

    fun clear() {
        origins.clear()
    }
}

@Composable
internal fun RegisterOneShotCardOrigin(
    originKey: Any?,
    bounds: Rect?,
    cornerRadiusDp: Float,
    containerColor: Color,
) {
    if (originKey == null) return
    DisposableEffect(originKey) {
        onDispose { OneShotCardOriginStore.remove(originKey) }
    }
    SideEffect {
        OneShotCardOriginStore.update(
            key = originKey,
            bounds = bounds,
            cornerRadiusDp = cornerRadiusDp,
            containerColor = containerColor,
        )
    }
}

/**
 * 源卡片修饰符：跟踪卡片在窗口里的实时矩形，并按 key 登记。
 *
 * 放在卡片外层 padding 之后、surface/clip 之前；[cornerRadius] 与 [containerColor]
 * 填卡片实际的圆角和底色，展开起点才能和静止态对齐。
 */
@Composable
fun Modifier.oneShotDialogSource(
    originKey: Any?,
    cornerRadius: Dp,
    containerColor: Color,
): Modifier {
    val radiusDp = cornerRadius.value
    var bounds by remember(originKey) { mutableStateOf<Rect?>(null) }
    RegisterOneShotCardOrigin(originKey, bounds, radiusDp, containerColor)
    return onGloballyPositioned { bounds = it.boundsInWindow() }
}

internal class OneShotCardDialogController(
    initialOrigin: OneShotCardOrigin?,
    private val resolveCurrentOrigin: (IntSize) -> OneShotCardOrigin?,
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
    var containerSize by mutableStateOf(IntSize.Zero)
    private var closed = false

    suspend fun playEnter() {
        if (started) return
        started = true
        if (origin == null) return
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 300, easing = FastOutSlowInEasing),
        )
    }

    /**
     * 关闭弹窗：优先缩回源卡片当前实时位置；源卡片滚出屏幕/已被回收、开关关闭、
     * 或弹窗还没拿到可用锚点时直接关闭（不播半截动画）。
     */
    fun requestClose(animate: Boolean = true) {
        if (closed) return
        if (dismissing) return
        val target = if (animate && started) resolveCurrentOrigin(containerSize) else null
        if (!animate || target == null || !started) {
            closed = true
            onDismissed()
            return
        }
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

@Composable
internal fun rememberOneShotCardDialogController(
    originKey: Any?,
    onDismiss: () -> Unit,
): OneShotCardDialogController {
    val scope = rememberCoroutineScope()
    val enabled = LocalOneShotTransitionEnabled.current
    val enabledState = rememberUpdatedState(enabled)
    val currentKeyState = rememberUpdatedState(originKey)
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    val initialOrigin = remember(enabled, originKey) {
        if (enabled) OneShotCardOriginStore.resolve(originKey, IntSize.Zero) else null
    }
    return remember(initialOrigin, scope) {
        OneShotCardDialogController(
            initialOrigin = initialOrigin,
            resolveCurrentOrigin = resolve@{ size ->
                if (!enabledState.value) {
                    null
                } else {
                    OneShotCardOriginStore.resolve(
                        key = currentKeyState.value,
                        containerSize = size,
                    )
                }
            },
            scope = scope,
            onDismissed = { currentOnDismiss() },
        )
    }
}

/**
 * 卡片 → 弹窗一镜到底的帧：负责画遮罩和「源卡片矩形 → 目标弹窗矩形」的插值底板，
 * 并把真正弹窗内容按进度淡入/淡出。
 *
 * [containerModifier] 应包含弹窗原本的外边距与系统栏避让，用来测量最终弹窗矩形的边界；
 * [content] 里的弹窗本体不再自己画不透明背景，由本帧的插值底板负责，保证动画中底色连续。
 */
@Composable
internal fun OneShotCardDialogFrame(
    controller: OneShotCardDialogController,
    targetCornerRadius: Dp,
    targetColor: Color,
    modifier: Modifier = Modifier,
    containerModifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    var targetBounds by remember { mutableStateOf<Rect?>(null) }
    val density = LocalDensity.current
    val progress = controller.progress.value.coerceIn(0f, 1f)
    val origin = controller.origin
    val targetCornerPx = with(density) { targetCornerRadius.toPx() }
    val sourceCornerPx = with(density) {
        (origin?.cornerRadiusDp ?: targetCornerRadius.value).dp.toPx()
    }
    val contentAlpha = if (origin == null) {
        1f
    } else {
        val t = ((progress - 0.25f) / 0.75f).coerceIn(0f, 1f)
        t * t * (3f - 2f * t)
    }

    LaunchedEffect(controller, targetBounds) {
        if (targetBounds != null) controller.playEnter()
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { size ->
                controller.containerSize = size
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val t = progress
            if (t > 0f) {
                val scrimAlpha = if (targetColor.alpha < 0.99f) {
                    0.32f * (1f - t)
                } else {
                    0.32f * t
                }
                drawRect(color = Color.Black.copy(alpha = scrimAlpha))
            }
            val target = targetBounds ?: return@Canvas
            val rect: Rect
            val radiusPx: Float
            val color: Color
            if (origin != null) {
                rect = lerpRect(origin.bounds, target, t)
                radiusPx = sourceCornerPx + (targetCornerPx - sourceCornerPx) * t
                color = lerp(origin.containerColor, targetColor, t)
            } else {
                rect = target
                radiusPx = targetCornerPx
                color = targetColor
            }
            drawRoundRect(
                color = color,
                topLeft = Offset(rect.left, rect.top),
                size = Size(rect.width, rect.height),
                cornerRadius = CornerRadius(radiusPx.coerceAtLeast(0f)),
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(containerModifier),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .onGloballyPositioned { targetBounds = it.boundsInWindow() },
            ) {
                Box(
                    modifier = Modifier
                        .alpha(contentAlpha),
                ) {
                    content()
                }
            }
        }
    }
}

/** 关掉 Dialog 自带的窗口遮罩，改由 [OneShotCardDialogFrame] 自己随动画进度画遮罩。 */
@Composable
internal fun DisableOneShotDialogDimBehind() {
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