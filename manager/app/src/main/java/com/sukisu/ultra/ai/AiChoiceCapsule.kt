package com.sukisu.ultra.ai

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * AI 设置页的独占一行胶囊选择器。
 *
 * 轨道是整条胶囊，选中项是一颗会滑过去的内胶囊；同一时间只能选中一项。
 * 选项宽度默认等分，也可以通过 [AiCapsuleOption.weight] 按文案长度分配，
 * 选项较多或窄屏时由文字自身省略，不会把控件挤出屏幕。
 *
 * [selectedIndicatorColor] 是选中指示器的填充色，必须传主题色 primary；
 * 选中项的文字颜色由调用方配合使用 onPrimary，保证对比可读。
 */
internal data class AiCapsuleOption<T>(
    val value: T,
    val label: String,
    val enabled: Boolean = true,
    val weight: Float = 1f,
)

@Composable
internal fun <T> AiChoiceCapsule(
    options: List<AiCapsuleOption<T>>,
    selected: T,
    onSelect: (T) -> Unit,
    trackColor: Color,
    selectedIndicatorColor: Color,
    modifier: Modifier = Modifier,
    height: Dp = 44.dp,
    label: @Composable (option: AiCapsuleOption<T>, selected: Boolean) -> Unit,
) {
    if (options.isEmpty()) return
    val haptics = LocalHapticFeedback.current
    val safeOptions = options.map { option ->
        option.copy(weight = option.weight.takeIf { it > 0f } ?: 1f)
    }
    val totalWeight = safeOptions.fold(0f) { acc, option -> acc + option.weight }
        .takeIf { it > 0f } ?: 1f
    // selected 不在选项集合中（脏数据 / 枚举被裁剪后残留旧值），或命中的项已被禁用
    // （如换模型后旧推理档位不再受支持）时，不绘制滑块指示器，避免把禁用项高亮为主题色；
    // 不回退首项高亮；正常命中且可用的路径行为不变。
    val selectedIndex = safeOptions.indexOfFirst { it.value == selected && it.enabled }.takeIf { it >= 0 }
    val selectedOffsetWeight = selectedIndex
        ?.let { idx -> safeOptions.take(idx).fold(0f) { acc, option -> acc + option.weight } }
        ?: 0f
    val selectedWeight = selectedIndex?.let { safeOptions[it].weight } ?: 0f

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(CircleShape)
            .background(trackColor)
            .padding(3.dp),
    ) {
        val indicatorOffset by animateDpAsState(
            targetValue = maxWidth * (selectedOffsetWeight / totalWeight),
            animationSpec = spring(dampingRatio = 0.85f, stiffness = 700f),
            label = "ai-choice-capsule-indicator-offset",
        )
        if (selectedIndex != null) {
            val indicatorWidth = maxWidth * (selectedWeight / totalWeight)
            Box(
                modifier = Modifier
                    .offset(x = indicatorOffset)
                    .width(indicatorWidth)
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(selectedIndicatorColor),
            )
        }
        Row(
            modifier = Modifier
                .fillMaxSize()
                .selectableGroup(),
        ) {
            safeOptions.forEach { option ->
                val isSelected = option.value == selected
                Box(
                    modifier = Modifier
                        .weight(option.weight)
                        .fillMaxHeight()
                        // 先裁成胶囊再挂点击：否则水波纹按选项矩形铺开，四个角会冒出轨道。
                        .clip(CircleShape)
                        .selectable(
                            selected = isSelected,
                            enabled = option.enabled,
                            role = Role.RadioButton,
                            onClick = {
                                if (!isSelected) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelect(option.value)
                                }
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    label(option, isSelected)
                }
            }
        }
    }
}