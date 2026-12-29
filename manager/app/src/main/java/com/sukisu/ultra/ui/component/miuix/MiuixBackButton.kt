package com.sukisu.ultra.ui.component.miuix

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.sukisu.ultra.R
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 顶栏返回按钮。
 *
 * 玻璃顶栏槽位里用 28.dp 的 ChevronBackward（由 TopBarIconButton 使用官方 GlassIconButton
 * 并按官方 demo 统一放大图标），标准顶栏使用 24.dp 的 Back。RTL 下只镜像一次方向性图标，
 * 并始终提供本地化的无障碍操作名称。
 */
@Composable
fun MiuixBackButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentDescription: String = stringResource(R.string.action_back),
    tint: Color = MiuixTheme.colorScheme.onSurface,
    minWidth: Dp = 40.dp,
    minHeight: Dp = 40.dp,
) {
    TopBarIconButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        minWidth = minWidth,
        minHeight = minHeight,
    ) {
        val inGlassTopBar = LocalInGlassTopBar.current
        val layoutDirection = LocalLayoutDirection.current
        val symbol = if (inGlassTopBar) MiuixIcons.Symbol.ChevronBackward else MiuixIcons.Symbol.Back
        Icon(
            painter = rememberSymbolPainter(symbol, defaultSize = 24.dp),
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier
                .size(24.dp)
                .graphicsLayer {
                    if (layoutDirection == LayoutDirection.Rtl) scaleX = -1f
                },
        )
    }
}