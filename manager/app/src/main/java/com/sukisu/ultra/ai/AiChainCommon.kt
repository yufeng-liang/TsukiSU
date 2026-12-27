package com.sukisu.ultra.ai

import android.os.SystemClock
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material3.LocalContentColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

// 项目没有 hugeicons，按 HugeIcons Idea01 的原始路径与描边参数复刻，保持与 rikkahub 一致的观感。
internal val AiBulbIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "AiIdea01",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        // 灯泡外轮廓
        path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.5f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Miter,
        ) {
            moveTo(8f, 16.4998f)
            curveTo(6.7725f, 15.4011f, 6f, 13.7768f, 6f, 11.9998f)
            curveTo(6f, 8.68605f, 8.68629f, 5.99976f, 12f, 5.99976f)
            curveTo(15.3137f, 5.99976f, 18f, 8.68605f, 18f, 11.9998f)
            curveTo(18f, 13.7768f, 17.2275f, 15.4011f, 16f, 16.4998f)
        }
        // 灯丝
        path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.5f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            moveTo(12f, 11.9998f)
            verticalLineTo(16.4998f)
        }
        // 灯座两条横线
        path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.5f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            moveTo(9.5f, 18.9998f)
            horizontalLineTo(14.5f)
        }
        path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.5f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            moveTo(10.5f, 21.4998f)
            horizontalLineTo(13.5f)
        }
        // 顶部光线
        path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.5f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            moveTo(3.5f, 11.9998f)
            horizontalLineTo(2.5f)
            moveTo(5.98438f, 5.97632f)
            lineTo(5.23438f, 5.23022f)
            moveTo(18.0195f, 5.97632f)
            lineTo(18.7695f, 5.23022f)
            moveTo(21.5f, 11.9998f)
            horizontalLineTo(20.5f)
            moveTo(12f, 2.49976f)
            verticalLineTo(3.49976f)
        }
    }.build()
}

/** 折叠时默认保留的尾部步骤数，对齐 rikkahub 的 `COLLAPSED_VISIBLE_STEPS`。 */
internal const val AiChainCollapsedVisibleSteps = 2

/**
 * 思考链折叠后的可见窗口。
 *
 * 与 rikkahub `ChainOfThought` 一致：普通情况只保留最后 [AiChainCollapsedVisibleSteps] 步；
 * 从第一个等待审批的步骤开始必须全部露出（否则批准按钮会被折起来，整轮一直卡住）。
 */
internal data class AiChainCollapseState(
    val canCollapse: Boolean,
    val visibleStart: Int,
    val hiddenCount: Int,
)

internal fun aiChainCollapseState(
    totalSteps: Int,
    firstPendingStep: Int?,
    expanded: Boolean,
): AiChainCollapseState {
    if (totalSteps <= 0) return AiChainCollapseState(canCollapse = false, visibleStart = 0, hiddenCount = 0)
    val pendingStepCount = firstPendingStep
        ?.takeIf { it in 0 until totalSteps }
        ?.let { totalSteps - it } ?: 0
    val collapsedVisibleCount = maxOf(AiChainCollapsedVisibleSteps, pendingStepCount)
        .coerceAtMost(totalSteps)
    val canCollapse = totalSteps > collapsedVisibleCount
    if (expanded || !canCollapse) {
        return AiChainCollapseState(canCollapse = canCollapse, visibleStart = 0, hiddenCount = 0)
    }
    val hiddenCount = totalSteps - collapsedVisibleCount
    return AiChainCollapseState(canCollapse = true, visibleStart = hiddenCount, hiddenCount = hiddenCount)
}

/** 与 rikkahub `extractThinkingTitle` 一致：最后一条独占一行的加粗文本视为思考标题。 */
private val AiThinkingTitlePattern = Regex("^\\*\\*(.+?)\\*\\*$")

internal fun extractAiThinkingTitle(text: String): String? {
    if (text.isBlank()) return null
    return text.lines().asReversed().firstNotNullOfOrNull { rawLine ->
        val match = AiThinkingTitlePattern.matchEntire(rawLine.trim()) ?: return@firstNotNullOfOrNull null
        match.groupValues[1].trim().takeIf(String::isNotEmpty)
    }
}

/**
 * 量出某个文字样式排一行时的实际行高，供时间线节点对齐标题第一行的视觉中心。
 *
 * 不能直接读 style.lineHeight：Miuix 的 body2 只设了 fontSize，没写 lineHeight，
 * 实际行高由字体度量决定；用 TextMeasurer 按真实排版量一遍，字体缩放变化时也会跟着更新。
 *
 * 结果按「样式 + 屏幕密度」缓存在全局小表里：同一个样式在列表里每个思考步骤、工具步骤都要量一次，
 * 滑出屏幕再滑回来时不重复排版测量。
 */
@Composable
internal fun rememberChainFirstLineHeight(style: TextStyle): Dp {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    return remember(style, density, measurer) {
        val key = AiChainLineHeightKey(style, density.density, density.fontScale)
        AiChainLineHeightCache.get(key) ?: run {
            val measured = measurer.measure(
                text = AnnotatedString("Mg"),
                style = style,
                maxLines = 1,
                softWrap = false,
            )
            with(density) { measured.size.height.toDp() }.also { AiChainLineHeightCache.put(key, it) }
        }
    }
}

private data class AiChainLineHeightKey(
    val style: TextStyle,
    val density: Float,
    val fontScale: Float,
)

private object AiChainLineHeightCache {
    private const val MAX_ENTRIES = 16
    private val entries = HashMap<AiChainLineHeightKey, Dp>()

    @Synchronized
    fun get(key: AiChainLineHeightKey): Dp? = entries[key]

    @Synchronized
    fun put(key: AiChainLineHeightKey, value: Dp) {
        if (entries.size >= MAX_ENTRIES && key !in entries) entries.clear()
        entries[key] = value
    }
}

/**
 * 生成中的标题/耗时用一道扫过的亮带表示「还在动」。
 * 先把文字画进独立图层，再用 SrcAtop 只给文字叠一层高光，形成「字在发光」的效果，
 * 不会在卡片背景上扫过一块矩形色块。
 */
internal fun Modifier.aiShimmer(active: Boolean, color: Color = Color.Unspecified): Modifier = composed {
    if (!active) return@composed this
    val shimmerColor = if (color == Color.Unspecified) LocalContentColor.current else color
    val transition = rememberInfiniteTransition(label = "aiShimmer")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "aiShimmerProgress",
    )
    this
        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            // 亮带窄一点、两端多留一档渐隐，扫过时是文字亮度的柔光变化。
            val band = size.width * 0.22f
            val x = -band + progress * (size.width + band * 2f)
            // 深色文字叠白光、浅色文字叠黑光，保证两套主题下都能看到流动的亮带。
            val highlight = if (shimmerColor.luminance() > 0.5f) Color.Black else Color.White
            drawRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        Color.Transparent,
                        highlight.copy(alpha = 0.18f),
                        highlight.copy(alpha = 0.60f),
                        highlight.copy(alpha = 0.18f),
                        Color.Transparent,
                    ),
                    startX = x - band,
                    endX = x + band,
                ),
                blendMode = BlendMode.SrcAtop,
            )
        }
}

/** 三个呼吸的小点，替代整圈转圈，和 rikkahub 的工具执行中状态一致。 */
@Composable
internal fun AiDotLoading(
    modifier: Modifier = Modifier,
    color: Color = LocalContentColor.current,
) {
    val transition = rememberInfiniteTransition(label = "aiDots")
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        repeat(3) { index ->
            val alpha by transition.animateFloat(
                initialValue = 0.25f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(
                        durationMillis = 520,
                        delayMillis = index * 130,
                        easing = LinearEasing,
                    ),
                    repeatMode = RepeatMode.Reverse,
                ),
                label = "aiDot$index",
            )
            Box(
                modifier = Modifier
                    .size(4.dp)
                    .drawWithContent {
                        drawContent()
                    },
            ) {
                androidx.compose.foundation.Canvas(Modifier.size(4.dp)) {
                    drawCircle(color = color.copy(alpha = alpha))
                }
            }
        }
    }
}

/**
 * 整轮回复共用的 100ms 心跳。
 *
 * 以前思考步骤和每条工具各自起一个 `while (true) { now = …; delay(100) }`，
 * 流式期间十几个定时器同时在改 state，每次都把所在那一行重组一遍。
 * 现在整轮只留一个时钟，时长文字用 [State] 下沉到叶子 composable 里读，
 * 心跳只重组那一小段文字，思考链本身不再跟着抖。
 */
@Composable
internal fun rememberAiElapsedClock(active: Boolean): State<Long> {
    val tick = remember { mutableLongStateOf(SystemClock.uptimeMillis()) }
    LaunchedEffect(active) {
        if (!active) return@LaunchedEffect
        while (true) {
            tick.longValue = SystemClock.uptimeMillis()
            delay(100)
        }
    }
    return tick
}

/**
 * 暂停累计：等用户审批工具期间模型并没有在干活，时长不该继续往上走。
 *
 * 暂停时把时间冻结在暂停点，恢复时把这段空转累进 [pausedTotalMs]，
 * 之后 [elapsedMs] 减掉即可，不需要额外的心跳。
 */
@Stable
internal class AiElapsedTimer {
    private var pausedTotalMs by mutableLongStateOf(0L)
    private var pauseStartedAt = 0L

    fun onPauseChanged(paused: Boolean) {
        val now = SystemClock.uptimeMillis()
        if (paused) {
            if (pauseStartedAt == 0L) pauseStartedAt = now
            return
        }
        if (pauseStartedAt > 0L) {
            pausedTotalMs += now - pauseStartedAt
            pauseStartedAt = 0L
        }
    }

    fun elapsedMs(now: Long, startedAt: Long): Long {
        if (startedAt <= 0L) return 0L
        val effectiveNow = if (pauseStartedAt > 0L) pauseStartedAt else now
        return (effectiveNow - startedAt - pausedTotalMs).coerceAtLeast(0L)
    }
}
