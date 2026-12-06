package com.sukisu.ultra.ui.component.miuix

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 对话框动作按钮的玻璃包装。
 *
 * 仅在真正的玻璃对话框表面内使用官方 GlassDialogButton；普通对话框继续使用
 * Miuix TextButton，保持原有紧凑高度与配色。
 */
@Composable
fun GlassDialogButtonOrFallback(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    role: GlassDialogButtonRole = GlassDialogButtonRole.Normal,
) {
    if (isAppGlassDialogActive()) {
        GlassDialogButton(
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            role = role,
        ) {
            Text(text = text, style = MiuixTheme.textStyles.button)
        }
    } else {
        val colors = when (role) {
            GlassDialogButtonRole.Primary -> ButtonDefaults.textButtonColorsPrimary()
            GlassDialogButtonRole.Destructive -> ButtonDefaults.textButtonColors(
                textColor = MiuixTheme.colorScheme.error,
            )
            GlassDialogButtonRole.Normal -> ButtonDefaults.textButtonColors()
        }
        TextButton(
            text = text,
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            colors = colors,
        )
    }
}
