package com.sukisu.ultra.ui.component.material

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Material 3 顶栏动作/导航图标。
 *
 * Miuix 玻璃顶栏的图标是 28dp，Material 3 的 [Icon] 默认按 24dp 绘制；
 * 顶栏里统一走这里，保证两套主题的顶栏图标视觉尺寸一致。
 * 触控区域仍由外层 IconButton 的 48dp 负责，不改动。
 */
@Composable
fun TopBarActionIcon(
    imageVector: ImageVector,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    size: Dp = 28.dp,
) {
    Icon(
        imageVector = imageVector,
        contentDescription = contentDescription,
        modifier = modifier.size(size),
        tint = tint,
    )
}