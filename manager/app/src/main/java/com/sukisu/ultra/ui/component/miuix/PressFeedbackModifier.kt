package com.sukisu.ultra.ui.component.miuix

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.pressable

/**
 * 设置页入口/搜索结果的按压反馈。
 *
 * Miuix 的 ArrowPreference 走 BasicComponent，默认 MiuixIndication 的按压覆盖在白色卡片里
 * 太浅；而设置项点击后会立刻 push 二级页，用户几乎看不到按压反馈。这里在行体上叠一层
 * 按下即出现、松手后短暂渐隐的圆角高亮，提供一个明确的触摸指示。
 *
 * 只做视觉反馈、不消费点击事件，因此可以安全地包在 ArrowPreference 外层。
 */
@Composable
fun Modifier.sinkPressFeedback(): Modifier {
    val color = MiuixTheme.colorScheme.onSurface
    return pressable(
        interactionSource = null,
        indication = PressHighlightIndication(color = color, maxAlpha = 0.10f),
        delay = null,
    )
}

@Immutable
private class PressHighlightIndication(
    private val color: Color,
    private val maxAlpha: Float,
    private val cornerRadius: Dp = 12.dp,
) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode =
        PressHighlightNode(interactionSource, color, maxAlpha, cornerRadius)

    override fun equals(other: Any?): Boolean =
        other is PressHighlightIndication &&
            other.color == color &&
            other.maxAlpha == maxAlpha &&
            other.cornerRadius == cornerRadius

    override fun hashCode(): Int {
        var result = color.hashCode()
        result = 31 * result + maxAlpha.hashCode()
        result = 31 * result + cornerRadius.hashCode()
        return result
    }
}

private class PressHighlightNode(
    private val interactionSource: InteractionSource,
    private val color: Color,
    private val maxAlpha: Float,
    private val cornerRadius: Dp,
) : Modifier.Node(), DrawModifierNode {
    private val progress = Animatable(0f)

    override fun onAttach() {
        coroutineScope.launch {
            interactionSource.interactions.collect { interaction ->
                when (interaction) {
                    is PressInteraction.Press ->
                        launch { progress.animateTo(1f, tween(durationMillis = 60, easing = LinearEasing)) }
                    is PressInteraction.Release, is PressInteraction.Cancel ->
                        launch { progress.animateTo(0f, tween(durationMillis = 220, easing = LinearEasing)) }
                    else -> Unit
                }
            }
        }
    }

    override fun ContentDrawScope.draw() {
        drawContent()
        if (progress.value > 0f) {
            drawRoundRect(
                color = color.copy(alpha = maxAlpha * progress.value),
                cornerRadius = CornerRadius(cornerRadius.toPx()),
            )
        }
    }
}
