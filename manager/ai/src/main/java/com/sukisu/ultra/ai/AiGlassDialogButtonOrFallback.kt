package com.sukisu.ultra.ai

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * AI 对话框动作按钮的玻璃包装。
 *
 * 有玻璃表面采样源时用官方 GlassDialogButton；标准档/无采样源时退回普通 TextButton，
 * 避免玻璃按钮的 50dp 高度和透明材质落在不透明弹窗上。
 */
@Composable
fun AiGlassDialogButtonOrFallback(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    role: GlassDialogButtonRole = GlassDialogButtonRole.Normal,
) {
    if (aiGlassSurfaceBackdrop() != null) {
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
