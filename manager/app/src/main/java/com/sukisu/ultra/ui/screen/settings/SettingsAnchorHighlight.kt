package com.sukisu.ultra.ui.screen.settings

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

/**
 * 设置搜索/AI 跳转到一级页时，在目标行上播放一次两秒的高亮。
 *
 * 一级页的锚点此前只做 bringIntoView 滚动；目标行本来就在屏幕里时用户看不到任何反馈，
 * 容易误以为没有跳转成功。这里用淡入的圆角底色 + 细描边标出目标行，并与二级页的
 * 2 秒高亮节奏保持一致。颜色由调用方按当前主题传入，避免这里耦合 Miuix/Material。
 */
@Composable
fun Modifier.settingsAnchorHighlight(
    anchor: String,
    highlightedAnchor: String?,
    color: Color,
): Modifier {
    val progress by animateFloatAsState(
        targetValue = if (anchor == highlightedAnchor) 1f else 0f,
        animationSpec = tween(durationMillis = 220),
        label = "settingsAnchorHighlight",
    )
    // 必须画在卡片内容之上：一级页入口行自带白色卡片背景，drawBehind 会被卡片背景盖住。
    return drawWithContent {
        drawContent()
        if (progress > 0f) {
            val radius = CornerRadius(12.dp.toPx())
            drawRoundRect(
                color = color.copy(alpha = 0.12f * progress),
                cornerRadius = radius,
            )
            drawRoundRect(
                color = color.copy(alpha = 0.45f * progress),
                cornerRadius = radius,
                style = Stroke(width = 2.dp.toPx()),
            )
        }
    }
}
