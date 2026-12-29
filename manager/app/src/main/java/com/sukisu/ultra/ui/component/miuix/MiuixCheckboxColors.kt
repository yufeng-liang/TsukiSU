package com.sukisu.ultra.ui.component.miuix

import androidx.compose.runtime.Composable
import top.yukonga.miuix.kmp.basic.CheckboxColors
import top.yukonga.miuix.kmp.basic.CheckboxDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * MIUIX 默认的未选中勾选框用 `secondary` / `disabledSecondary`（浅色主题下几乎等于白色），
 * 在玻璃弹窗或浅色卡片上几乎和底色融在一起，用户会以为勾选框没画出来。这里把未选中（含禁用）
 * 的底色换成可见的中性色：可用状态稍深、禁用状态稍浅但仍能看清轮廓。
 */
@Composable
fun miuixReadableCheckboxColors(): CheckboxColors {
    val scheme = MiuixTheme.colorScheme
    return CheckboxDefaults.checkboxColors(
        uncheckedBackgroundColor = scheme.onSurfaceVariantSummary.copy(alpha = 0.28f),
        disabledUncheckedBackgroundColor = scheme.onSurfaceVariantSummary.copy(alpha = 0.20f),
        disabledUncheckedForegroundColor = scheme.onSurfaceVariantSummary,
    )
}