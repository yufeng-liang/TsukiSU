package com.sukisu.ultra.ui.component.material

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** 危险按钮描边透明度：一半的红边，既不抢眼也看得出是个按钮。 */
private const val DANGER_BORDER_ALPHA = 0.5f

/**
 * 危险操作（卸载 / 删除 / 移除 / 清空 / 回滚）按钮的统一配色（Material 皮肤）。
 *
 * 形态对齐备份页的「删除勾选」：透明底 + 红字 + 半透明红细边。
 * 不铺 errorContainer：这套配色里它是一块偏暖的珊瑚色，铺满整行会变成页面上最大的一块颜色，
 * 危险动作是「提示」而不是「主操作」，用描边就够醒目了。
 */
@Composable
fun dangerOutlinedButtonColors() = ButtonDefaults.outlinedButtonColors(
    contentColor = MaterialTheme.colorScheme.error,
)

/** 配套描边：1dp，红，半透明；禁用时自己会淡下去（内容色由 ButtonDefaults 处理）。 */
@Composable
fun dangerOutlinedBorder(): BorderStroke = BorderStroke(
    width = 1.dp,
    color = MaterialTheme.colorScheme.error.copy(alpha = DANGER_BORDER_ALPHA),
)

/**
 * 对话框 / 行内破坏性文本按钮：透明默认底 + 红字，不带描边、不铺容器色。
 * 形态与整行宽的 [DangerOutlinedButton] 区分，这里只收口配色；按钮的尺寸、留白、
 * 全宽还是 wrap 由调用点自己控制，helper 不抹平这些差异。
 */
@Composable
fun destructiveTextButtonColors(): ButtonColors = ButtonDefaults.textButtonColors(
    contentColor = MaterialTheme.colorScheme.error,
)

/** 整行宽的危险操作按钮，直接调用即可拿到统一形态。 */
@Composable
fun DangerOutlinedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        colors = dangerOutlinedButtonColors(),
        border = dangerOutlinedBorder(),
        content = content,
    )
}