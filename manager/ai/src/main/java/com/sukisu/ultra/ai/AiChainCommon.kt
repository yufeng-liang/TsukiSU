package com.sukisu.ultra.ai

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
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.material3.LocalContentColor
import androidx.compose.ui.unit.dp

// 项目没有 hugeicons，用 Material 的灯泡路径复刻 rikkahub 的 Idea01 观感。
private const val AI_BULB_PATH =
    "M9 21c0 .55.45 1 1 1h4c.55 0 1-.45 1-1v-1H9v1zm3-19C8.14 2 5 5.14 5 9c0 " +
        "2.38 1.19 4.47 3 5.74V17c0 .55.45 1 1 1h6c.55 0 1-.45 1-1v-2.26c1.81-1.27 " +
        "3-3.36 3-5.74 0-3.86-3.14-7-7-7z"

internal val AiBulbIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "AiBulb",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).addPath(
        pathData = PathParser().parsePathString(AI_BULB_PATH).toNodes(),
        fill = SolidColor(Color.Black),
    ).build()
}

/**
 * 生成中的标题/耗时用一道扫过的亮带表示「还在动」。
 * 只画在已有文字上（SrcAtop），不会糊到卡片背景。
 */
internal fun Modifier.aiShimmer(active: Boolean): Modifier = composed {
    if (!active) return@composed this
    val color = LocalContentColor.current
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
    drawWithContent {
        drawContent()
        // 亮带窄一点、两端多留一档渐隐，扫过时是「一道柔光」而不是一块灰矩形。
        val band = size.width * 0.22f
        val x = -band + progress * (size.width + band * 2f)
        drawRect(
            brush = Brush.horizontalGradient(
                colors = listOf(
                    Color.Transparent,
                    color.copy(alpha = 0.14f),
                    color.copy(alpha = 0.44f),
                    color.copy(alpha = 0.14f),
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
