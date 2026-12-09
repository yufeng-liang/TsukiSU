package com.sukisu.ultra.ui.screen.settings

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * 设置搜索/AI 跳转到一级页时，在目标行上播放一次两秒的高亮。
 *
 * 一级页的锚点此前只做 bringIntoView 滚动；目标行本来就在屏幕里时用户看不到任何反馈，
 * 容易误以为没有跳转成功。这里复用按压反馈的中性 10% 圆角底色标出目标行，不再使用
 * 蓝色底 + 蓝色描边；与二级页的按压高亮保持同一种视觉语言。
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
            drawRoundRect(
                color = color.copy(alpha = 0.10f * progress),
                cornerRadius = CornerRadius(12.dp.toPx()),
            )
        }
    }
}
