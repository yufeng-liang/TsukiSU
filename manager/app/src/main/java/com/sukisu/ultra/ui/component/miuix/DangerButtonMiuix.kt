package com.sukisu.ultra.ui.component.miuix

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonColors
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButtonColors
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 危险操作（卸载 / 删除 / 移除 / 清空 / 回滚）按钮的统一配色（Miuix 皮肤）。
 *
 * 规则：中性底 + error 红字（图标也取 error）。红色只落在文字和图标上，底色不染色，
 * 这样和模块列表里的卸载胶囊是同一套观感，也不会和页面主操作（主色实底）抢视觉。
 *
 * 收在一处是为了不再各页面手拼：此前同是「回滚」，有的用 errorContainer 浅红底，
 * 有的用 error 实底，深浅不一；想调规则得全仓找。
 */
@Composable
fun dangerButtonColorsMiuix(): ButtonColors = ButtonDefaults.buttonColors(
    color = MiuixTheme.colorScheme.secondaryContainer,
    contentColor = MiuixTheme.colorScheme.error,
)

/** 同上，给 [top.yukonga.miuix.kmp.basic.TextButton] 用（成对按钮、行内动作）。 */
@Composable
fun dangerTextButtonColorsMiuix(): TextButtonColors = ButtonDefaults.textButtonColors(
    color = MiuixTheme.colorScheme.secondaryContainer,
    textColor = MiuixTheme.colorScheme.error,
)

/**
 * 对话框 / 行内破坏性文本按钮：保留默认容器色，只把文字改成 error 红。
 * 与 [dangerTextButtonColorsMiuix] 的中性胶囊形态区分；按钮尺寸、留白、全宽还是 wrap
 * 由调用点自己控制，helper 不抹平这些差异。
 */
@Composable
fun destructiveTextButtonColorsMiuix(): TextButtonColors = ButtonDefaults.textButtonColors(
    textColor = MiuixTheme.colorScheme.error,
)

/** 整行宽的危险操作按钮：中性底 + error 红字，字号沿用正文 15sp。 */
@Composable
fun DangerButtonMiuix(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Button(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        colors = dangerButtonColorsMiuix(),
    ) {
        Text(text = text, fontSize = 15.sp)
    }
}