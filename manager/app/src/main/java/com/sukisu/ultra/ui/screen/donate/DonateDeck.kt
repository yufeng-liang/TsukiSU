package com.sukisu.ultra.ui.screen.donate

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/** 后一张卡以底边为轴旋开的角度（度）；朝哪边旋由拖动方向决定。 */
private const val BackRotation = 22f

/** 后一张卡缩到的比例：配 22° 时边缘会从前一张后面探出来，又不会顶到屏幕外。 */
private const val BackScale = 0.78f

/** 甩出去那一刻的角度与比例。 */
private const val TossRotation = -22f
private const val TossScale = 0.94f

/** 甩出阶段结束的进度，之后卡片开始绕回牌堆底下。 */
private const val TossEnd = 0.45f

/** 手指横划多少 dp 等于把一张卡翻满；调小更灵敏。 */
private const val DragSpanDp = 132f

/** 松手时进度到多少就认定要翻牌，否则回弹。 */
private const val CommitFraction = 0.38f

/** 后一张卡静止时的不透明度：压在前卡后面，略微透出来才有堆叠感。 */
private const val BackAlpha = 0.62f

/**
 * 前后两张卡的 z 序交叉点。
 *
 * 两张卡的 zIndex 分别是 0.6 + 2p 与 2 - 1.4p，在 p ≈ 0.412 处相等。
 * 交叉前后各取一个固定 z 值，卡片只需要在这一帧重组一次，不必每帧读进度。
 */
internal const val DeckCrossPoint = 0.412f

/**
 * 牌堆里一张卡的几何量。
 *
 * 位移单位是像素，由调用方把 dp 换算好传进来；旋转轴心是卡片底边中点。
 */
internal data class DonateDeckVisual(
    val rotationZ: Float,
    val scale: Float,
    val translationX: Float,
    val translationY: Float,
    val zIndex: Float,
    val alpha: Float = 1f,
)

/**
 * 牌堆状态：记住哪张在前、拖动方向，以及当前翻牌进度。
 *
 * 进度由手指直接驱动（跟手），松手后再用弹簧补齐或回弹；
 * 翻满时把 front 换成另一张再把进度归零——进度 1 的变换正好等于另一张的静止态，
 * 所以交换那一帧前后画面完全一致，看不到跳变。
 */
@Stable
internal class DonateDeckState {
    var front by mutableIntStateOf(0)
        private set

    private val progressState = mutableFloatStateOf(0f)
    private val signState = mutableFloatStateOf(1f)
    private var busy = false
    private var settleToken = 0

    /** 0 表示静止在初始姿态，1 表示原前卡已经绕到牌堆底下。 */
    val progress: Float
        get() = progressState.floatValue

    /** +1 表示后卡在右侧露边（向左拖），-1 表示在左侧露边（向右拖）。 */
    val sign: Float
        get() = signState.floatValue

    /** 手指越过横向滑动阈值时调用：打断进行中的收尾动画，从当前进度接着跟手。 */
    fun beginDrag(directionX: Float) {
        settleToken++
        busy = false
        signState.floatValue = if (directionX <= 0f) 1f else -1f
    }

    /** 拖动过程中把进度钉在手指位置，超出 1 的部分不再前进。 */
    fun dragTo(fraction: Float) {
        progressState.floatValue = fraction.coerceIn(0f, 1f)
    }

    /**
     * 松手收尾：[flip] 为 true 时补完剩下的行程并交换前后两张，否则弹回原位。
     * 动画期间再次拖动会被 [beginDrag] 打断，不会互相抢进度。
     */
    suspend fun settle(flip: Boolean) {
        if (busy) return
        busy = true
        val token = ++settleToken
        animate(
            initialValue = progressState.floatValue,
            targetValue = if (flip) 1f else 0f,
            animationSpec = spring(dampingRatio = 0.82f, stiffness = 260f),
        ) { value, _ ->
            if (token == settleToken) progressState.floatValue = value
        }
        if (token != settleToken) return
        if (flip) front = 1 - front
        progressState.floatValue = 0f
        busy = false
    }
}

@Composable
internal fun rememberDonateDeckState(): DonateDeckState = remember { DonateDeckState() }

/** 0..1 之间的平滑插值，两端导数为 0，运动不会有折角。 */
private fun smoothStep(edge0: Float, edge1: Float, value: Float): Float {
    val t = ((value - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

private fun lerp(start: Float, stop: Float, fraction: Float) = start + (stop - start) * fraction

/**
 * 算出牌堆里某一张卡此刻的变换。
 *
 * - [incoming] = false：正在前面那张。先朝拖走的方向甩出去（反向旋开、略缩小、抬起一点），
 *   再绕过牌堆底部回到后一张的位置。
 * - [incoming] = true：正在后面那张。等前一张甩开一点才起步，转正、放大、顶到最上层。
 * - [sign]：+1 表示后卡在右侧露边、前卡向左甩；-1 镜像到左侧。
 */
internal fun donateDeckVisual(
    progress: Float,
    incoming: Boolean,
    tossShift: Float,
    tossLift: Float,
    sign: Float = 1f,
): DonateDeckVisual {
    val p = progress.coerceIn(0f, 1f)
    if (incoming) {
        val rise = smoothStep(0.18f, 1f, p)
        return DonateDeckVisual(
            rotationZ = lerp(BackRotation * sign, 0f, rise),
            scale = lerp(BackScale, 1f, rise),
            translationX = 0f,
            translationY = 0f,
            zIndex = 0.6f + 2f * p,
            alpha = lerp(BackAlpha, 1f, rise),
        )
    }
    val toss = smoothStep(0f, TossEnd, p)
    val tuck = smoothStep(TossEnd, 1f, p)
    val tossed = p <= TossEnd
    return DonateDeckVisual(
        rotationZ = if (tossed) {
            lerp(0f, TossRotation * sign, toss)
        } else {
            lerp(TossRotation * sign, BackRotation * sign, tuck)
        },
        scale = if (tossed) {
            lerp(1f, TossScale, toss)
        } else {
            lerp(TossScale, BackScale, tuck)
        },
        translationX = if (tossed) lerp(0f, tossShift * sign, toss) else lerp(tossShift * sign, 0f, tuck),
        translationY = -(tossLift * sin(p * PI.toFloat())),
        zIndex = 2f - 1.4f * p,
        alpha = if (tossed) lerp(1f, 0f, toss) else lerp(0f, BackAlpha, tuck),
    )
}

/**
 * 牌堆的手势：横向拖动时卡片实时跟手，松手按行程决定翻牌或回弹；点一下则直接翻牌。
 *
 * 只用一个 pointerInput 自己判手势，不用 detectHorizontalDragGestures 与 detectTapGestures 叠加：
 * 真机上那套写法点击会被拖动检测器吞掉，点卡片毫无反应（滑动却正常）。
 * 竖向滑动到这里就判定为「让列表滚动」，不消费事件也不翻牌。
 */
@Composable
internal fun Modifier.donateDeckGestures(state: DonateDeckState): Modifier {
    val scope = rememberCoroutineScope()
    val dragSpan = with(LocalDensity.current) { DragSpanDp.dp.toPx() }
    return pointerInput(state, dragSpan) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val touchSlop = viewConfiguration.touchSlop
            var dx = 0f
            var dy = 0f
            var dragging = false
            var cancelled = false
            var released = false
            while (!released && !cancelled) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id }
                if (change == null) {
                    // 跟丢的那根手指抬起时，屏上还有别的手指就当作被打断，否则就是正常松手。
                    if (event.changes.none { it.pressed }) released = true else cancelled = true
                    break
                }
                dx += change.positionChange().x
                dy += change.positionChange().y
                if (!dragging) {
                    val horizontal = abs(dx) > touchSlop && abs(dx) > abs(dy)
                    val vertical = abs(dy) > touchSlop && abs(dy) >= abs(dx)
                    if (horizontal) {
                        dragging = true
                        state.beginDrag(dx)
                    } else if (vertical) {
                        cancelled = true
                        break
                    }
                }
                if (dragging) {
                    change.consume()
                    // 扣掉 touchSlop 的行程，否则手指刚过阈值时进度会先跳一截。
                    state.dragTo((abs(dx) - touchSlop).coerceAtLeast(0f) / dragSpan)
                }
                if (change.changedToUpIgnoreConsumed()) released = true
            }
            when {
                cancelled -> if (dragging) scope.launch { state.settle(false) }
                dragging -> {
                    val commit = (abs(dx) - touchSlop).coerceAtLeast(0f) / dragSpan >= CommitFraction
                    scope.launch { state.settle(commit) }
                }
                released -> scope.launch { state.settle(true) }
            }
        }
    }
}
