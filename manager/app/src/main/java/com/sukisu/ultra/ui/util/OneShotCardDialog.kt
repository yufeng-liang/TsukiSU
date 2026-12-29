package com.sukisu.ultra.ui.util

import android.view.View
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.min

/**
 * 「卡片 → 弹窗/浮层」一镜到底的源卡片信息。
 *
 * [cornerRadiiDp] 按物理角顺序记录 `[左上, 右上, 右下, 左下]` 的圆角，分段列表里的卡片
 * 四个角半径可能不同，逐角插值才不会在展开/收回时出现形状跳变；等圆角卡片四项相同。
 * [ownerView] 用来在 Activity 重建/旋转后判断登记的坐标是否还属于当前窗口里的源视图。
 */
internal data class OneShotCardOrigin(
    val bounds: Rect,
    val cornerRadiiDp: List<Float>,
    val containerColor: Color,
    val ownerView: View? = null,
) {
    val cornerRadiusDp: Float
        get() = cornerRadiiDp.maxOrNull() ?: 0f
}

internal object OneShotCardOriginStore {
    private val origins = HashMap<Any, OneShotCardOrigin>()

    fun update(
        key: Any,
        bounds: Rect?,
        cornerRadiiDp: List<Float>,
        containerColor: Color,
        ownerView: View? = null,
    ) {
        if (bounds == null || !bounds.width.isFinite() || !bounds.height.isFinite() ||
            bounds.width <= 0f || bounds.height <= 0f
        ) {
            origins.remove(key)
            return
        }
        origins[key] = OneShotCardOrigin(
            bounds = bounds,
            cornerRadiiDp = cornerRadiiDp,
            containerColor = containerColor,
            ownerView = ownerView,
        )
    }

    fun remove(key: Any) {
        origins.remove(key)
    }

    /**
     * 源卡片已不在当前窗口可见范围内（滚走 / 被回收 / 尺寸非法 / 所属视图已随 Activity 销毁）时
     * 返回 null，调用方直接打开弹窗。
     */
    fun resolve(key: Any?, containerSize: IntSize): OneShotCardOrigin? {
        if (key == null) return null
        val current = origins[key] ?: return null
        if (current.ownerView?.isAttachedToWindow == false) {
            origins.remove(key)
            return null
        }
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
}

@Composable
internal fun RegisterOneShotCardOrigin(
    originKey: Any?,
    bounds: Rect?,
    cornerRadiiDp: List<Float>,
    containerColor: Color,
) {
    if (originKey == null) return
    val enabled = LocalOneShotTransitionEnabled.current
    val ownerView = LocalView.current
    DisposableEffect(originKey, enabled) {
        if (!enabled) {
            // 调用方通常已用 enabled 门控短路；这里再兜底一次，兼容任何直接调用者并清残留。
            OneShotCardOriginStore.remove(originKey)
        }
        onDispose {
            if (enabled) OneShotCardOriginStore.remove(originKey)
        }
    }
    if (!enabled) return
    SideEffect {
        OneShotCardOriginStore.update(
            key = originKey,
            bounds = bounds,
            cornerRadiiDp = cornerRadiiDp,
            containerColor = containerColor,
            ownerView = ownerView,
        )
    }
}

/**
 * 源卡片修饰符：跟踪卡片在窗口里的实时矩形，并按 key 登记。
 *
 * 放在卡片外层 padding 之后、surface/clip 之前；[cornerRadius] 与 [containerColor]
 * 填卡片实际的圆角和底色，展开起点才能和静止态对齐。
 * 未启用一镜到底（转场风格非 ONE_SHOT，或自定义背景降级）时直接短路，不挂布局监听也不登记源信息。
 */
@Composable
fun Modifier.oneShotDialogSource(
    originKey: Any?,
    cornerRadius: Dp,
    containerColor: Color,
): Modifier = oneShotDialogSource(
    originKey = originKey,
    shape = RoundedCornerShape(cornerRadius),
    containerColor = containerColor,
)

/**
 * 与 [oneShotDialogSource] 相同，但用真实的 [Shape] 登记四个角的圆角，适合分段列表等
 * 四角半径不一致的卡片。
 */
@Composable
fun Modifier.oneShotDialogSource(
    originKey: Any?,
    shape: Shape,
    containerColor: Color,
): Modifier {
    if (!LocalOneShotTransitionEnabled.current) return this
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val radiiDp = remember(shape, density, layoutDirection) {
        shape.roundCornerRadiiDp(density = density, layoutDirection = layoutDirection)
    }
    var bounds by remember(originKey) { mutableStateOf<Rect?>(null) }
    RegisterOneShotCardOrigin(originKey, bounds, radiiDp, containerColor)
    return onGloballyPositioned { bounds = it.boundsInWindow() }
}

/** 从 [Shape] 的圆角轮廓里取出四个角的 dp 半径；非圆角形状回退为 0。 */
private fun Shape.roundCornerRadiiDp(
    density: androidx.compose.ui.unit.Density,
    layoutDirection: androidx.compose.ui.unit.LayoutDirection,
): List<Float> {
    val fallback = List(4) { 0f }
    return runCatching {
        val outline = createOutline(Size(1000f, 1000f), layoutDirection, density)
        val rounded = outline as? Outline.Rounded ?: return@runCatching fallback
        val rect = rounded.roundRect
        listOf(
            rect.topLeftCornerRadius.x,
            rect.topRightCornerRadius.x,
            rect.bottomRightCornerRadius.x,
            rect.bottomLeftCornerRadius.x,
        ).map { px -> with(density) { px.toDp().value }.coerceAtLeast(0f) }
    }.getOrDefault(fallback)
}

/** 目标内容相对展开进度的淡入曲线：前 25% 只展开底板，之后内容才开始显现。 */
internal fun oneShotContentAlpha(progress: Float, hasOrigin: Boolean): Float {
    if (!hasOrigin) return 1f
    val p = progress.coerceIn(0f, 1f)
    val t = ((p - 0.25f) / 0.75f).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/** 遮罩随展开进度线性淡入，所有目标统一同一条曲线，避免透明目标首尾帧跳暗/中段变亮。 */
internal fun oneShotScrimAlpha(progress: Float, maxScrimAlpha: Float): Float {
    val p = progress.coerceIn(0f, 1f)
    return (maxScrimAlpha * p).coerceIn(0f, 1f)
}

internal enum class OneShotCloseAction { DISMISS, ANIMATE_BACK }

/**
 * 是否还需要播放「展开」动画。
 *
 * 展开动画所在的 LaunchedEffect 可能因布局/系统栏 insets 变化而重组：
 * 只要还没到 1f 且没在收起/关闭，就允许重新接上 animateTo；
 * 否则中途被取消一次后 started 已经置 true，进度会永远停在 0（弹窗只剩源卡片色的空底板）。
 */
internal fun oneShotShouldRunEnter(
    dismissing: Boolean,
    closed: Boolean,
    hasOrigin: Boolean,
    started: Boolean,
    progress: Float,
): Boolean = !dismissing && !closed && hasOrigin && (!started || progress < 1f)

/** 关闭决策：只有动画已开始、有可用目标且调用方允许动画时才缩回，否则直接关闭。 */
internal fun decideOneShotCloseAction(
    animate: Boolean,
    started: Boolean,
    hasTarget: Boolean,
): OneShotCloseAction = if (!animate || !started || !hasTarget) {
    OneShotCloseAction.DISMISS
} else {
    OneShotCloseAction.ANIMATE_BACK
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
        if (!oneShotShouldRunEnter(dismissing, closed, origin != null, started, progress.value)) return
        started = true
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 300, easing = FastOutSlowInEasing),
        )
    }

    /**
     * 关闭弹窗：优先缩回源卡片当前实时位置；源卡片滚出屏幕/已被回收、一镜到底未启用、
     * 或弹窗还没拿到可用锚点时直接关闭（不播半截动画）。
     */
    fun requestClose(animate: Boolean = true) {
        if (closed) return
        if (dismissing) return
        val target = if (animate && started) resolveCurrentOrigin(containerSize) else null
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
 *
 * 坐标系前提：源卡片用 `boundsInWindow()` 记录，本帧也在 Dialog 窗口里用 `boundsInWindow()`
 * 测量目标；两者只有在页面窗口与 Dialog 窗口都铺满全屏（edge-to-edge、`decorFitsSystemWindows = false`）
 * 时才处在同一坐标系。调用方必须给承载本帧的 Dialog 设置 `usePlatformDefaultWidth = false`
 * 与 `decorFitsSystemWindows = false`，否则源/目标坐标会因系统栏或窗口边距错位。
 *
 * [scrimAlpha] 是本帧自绘遮罩的最大不透明度；目标弹窗自己已经画全屏黑底（如看图浮层）时传 0，
 * 由内容自己的黑底随 [content] 淡入，避免遮罩叠两层导致中段变亮或首尾跳变。
 */
@Composable
internal fun OneShotCardDialogFrame(
    controller: OneShotCardDialogController,
    targetCornerRadius: Dp,
    targetColor: Color,
    modifier: Modifier = Modifier,
    containerModifier: Modifier = Modifier,
    scrimAlpha: Float = 0.32f,
    content: @Composable () -> Unit,
) {
    var targetBounds by remember { mutableStateOf<Rect?>(null) }
    val density = LocalDensity.current
    val progress = controller.progress.value.coerceIn(0f, 1f)
    val origin = controller.origin
    val targetCornerPx = with(density) { targetCornerRadius.toPx() }
    val targetRadiiPx = remember(targetCornerPx) { List(4) { targetCornerPx } }
    val sourceRadiiPx = origin?.cornerRadiiDp?.map { with(density) { it.dp.toPx() } }
        ?.takeIf { it.size == 4 }
        ?: targetRadiiPx
    val contentAlpha = oneShotContentAlpha(progress, hasOrigin = origin != null)

    LaunchedEffect(controller, targetBounds != null) {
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
            val alpha = oneShotScrimAlpha(t, scrimAlpha)
            if (alpha > 0f) {
                drawRect(color = Color.Black.copy(alpha = alpha))
            }
            val target = targetBounds ?: return@Canvas
            val rect: Rect
            val radiiPx: List<Float>
            val color: Color
            if (origin != null) {
                rect = lerpRect(origin.bounds, target, t)
                radiiPx = List(4) { index ->
                    sourceRadiiPx[index] + (targetRadiiPx[index] - sourceRadiiPx[index]) * t
                }
                color = lerp(origin.containerColor, targetColor, t)
            } else {
                rect = target
                radiiPx = targetRadiiPx
                color = targetColor
            }
            if (color.alpha <= 0f) return@Canvas
            val path = Path().apply {
                addRoundRect(
                    RoundRect(
                        rect.left,
                        rect.top,
                        rect.right,
                        rect.bottom,
                        CornerRadius(radiiPx[0].coerceAtLeast(0f)),
                        CornerRadius(radiiPx[1].coerceAtLeast(0f)),
                        CornerRadius(radiiPx[2].coerceAtLeast(0f)),
                        CornerRadius(radiiPx[3].coerceAtLeast(0f)),
                    ),
                )
            }
            drawPath(path = path, color = color)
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

/**
 * 关掉 Dialog 自带的窗口遮罩，改由 [OneShotCardDialogFrame] / [com.sukisu.ultra.ai.AiImageOneShotOverlay]
 * 自己随动画进度画遮罩。所有带一镜到底的独立 Dialog 都统一调用这一份，避免多处重复实现。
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