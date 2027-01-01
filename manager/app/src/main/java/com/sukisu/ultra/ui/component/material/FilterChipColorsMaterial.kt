package com.sukisu.ultra.ui.component.material

import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableChipColors
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * 筛选胶囊（FilterChip）统一的选中配色。
 *
 * 选中的胶囊走 primary 强调色，与 Miuix 主题的筛选胶囊保持一致；
 * 不要用 inverseSurface 反色块（浅色主题下是黑色，会被读成正文强调块）或 secondaryContainer，
 * 让用户一眼看出这是「当前筛选条件」而不是普通内容。
 *
 * @param containerColor 选中时的胶囊底色，需要处理自定义背景透明度时可传入 backgroundAwareColor(primary)。
 * @param contentColor 选中时的文字与前后置图标颜色。
 */
@Composable
fun primaryFilterChipColors(
    containerColor: Color = MaterialTheme.colorScheme.primary,
    contentColor: Color = MaterialTheme.colorScheme.onPrimary,
): SelectableChipColors = FilterChipDefaults.filterChipColors(
    selectedContainerColor = containerColor,
    selectedLabelColor = contentColor,
    selectedLeadingIconColor = contentColor,
    selectedTrailingIconColor = contentColor,
)
