package com.sukisu.ultra.ui.screen.themestore

import androidx.compose.material3.IconButtonColors
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.sukisu.ultra.ui.theme.LocalBackgroundImagePath
import com.sukisu.ultra.ui.theme.isInDarkTheme
import com.sukisu.ultra.ui.theme.LocalTopBarStyle

@Composable
internal fun themeStoreCardColor(): Color {
    if (LocalBackgroundImagePath.current.isEmpty()) {
        return MaterialTheme.colorScheme.surfaceContainerLow
    }
    // 背景图之上的卡片：取主题色板上的容器令牌，再按明暗叠透明度，不再写死深色十六进制值。
    return MaterialTheme.colorScheme.surfaceContainerLow.copy(
        alpha = if (isInDarkTheme()) 0.56f else 0.64f,
    )
}

@Composable
internal fun themeStoreSearchColor(): Color {
    if (LocalBackgroundImagePath.current.isEmpty()) {
        return MaterialTheme.colorScheme.surfaceContainerHigh
    }
    return MaterialTheme.colorScheme.surfaceContainerHigh.copy(
        alpha = if (isInDarkTheme()) 0.56f else 0.60f,
    )
}

@Composable
internal fun themeStoreCardBorderColor(): Color {
    if (LocalBackgroundImagePath.current.isEmpty()) {
        return MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.12f)
    }
    return MaterialTheme.colorScheme.outlineVariant.copy(
        alpha = if (isInDarkTheme()) 0.14f else 0.70f,
    )
}


@Composable
internal fun themeStoreTopBarIconColors(): IconButtonColors =
    IconButtonDefaults.iconButtonColors(
        // The floating top bar paints its own glass circle; a filled container here would nest a
        // second circle inside it.
        containerColor = if (LocalTopBarStyle.current.isFloating) {
            Color.Transparent
        } else {
            MaterialTheme.colorScheme.surfaceContainerHighest
        },
        contentColor = MaterialTheme.colorScheme.onSurface,
    )
