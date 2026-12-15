package com.sukisu.ultra.ui.theme

import android.app.Activity
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.core.view.WindowInsetsControllerCompat
import com.sukisu.ultra.ui.LocalUiMode
import com.sukisu.ultra.ui.UiMode
import com.sukisu.ultra.ui.webui.MonetColorsProvider

/**
 * Wraps assistant entry points that can render inside the Miuix shell. In the
 * Material shell the outer theme already is MD3, so this only adds a nested
 * theme under Miuix rather than re-deriving the palette on every recomposition.
 */
@Composable
fun AiAssistantMaterialTheme(
    uiMode: UiMode = LocalUiMode.current,
    content: @Composable () -> Unit,
) {
    when (uiMode) {
        UiMode.Material -> content()
        UiMode.Miuix -> MaterialExpressivePalette(content)
    }
}

/**
 * Material 3 Expressive colours for pages that stay MD3 inside the Miuix shell
 * (the AI assistant, theme store and source management). Same pipeline as
 * [MaterialKernelSUTheme] so light/dark, AMOLED, key colour and monet follow the
 * manager's appearance settings, without touching the window bars the outer
 * shell already owns.
 */
@Composable
fun MaterialExpressivePalette(
    content: @Composable () -> Unit,
) {
    val appSettings = LocalAppSettings.current ?: ThemeController.getAppSettings()
    val systemDarkTheme = isSystemInDarkTheme()
    val darkTheme = appSettings.colorMode.isDark || (appSettings.colorMode.isSystem && systemDarkTheme)
    val colorScheme = rememberKernelSUColorScheme(
        seedColor = if (appSettings.keyColor == 0) Color.Unspecified else Color(appSettings.keyColor),
        isDark = darkTheme,
        isAmoled = appSettings.colorMode.isAmoled,
        paletteStyle = appSettings.paletteStyle,
        colorSpec = appSettings.colorSpec,
    )
    val overlayTokens = appSettings.appearance?.colorsFor(darkTheme)
    val overlaidScheme = remember(colorScheme, overlayTokens, darkTheme) {
        val themed = colorScheme.withAppearance(overlayTokens)
        // 错误容器前景按明暗取：深色配白，浅色保留方案自带的深色 on 色（与主外壳同规则）。
        themed.copy(onErrorContainer = if (darkTheme) Color.White else themed.onErrorContainer)
    }
    MaterialExpressiveTheme(
        colorScheme = overlaidScheme,
        motionScheme = MotionScheme.expressive(),
        shapes = Shapes,
        typography = Typography,
        content = content,
    )
}

@Composable
fun MaterialKernelSUTheme(
    appSettings: AppSettings,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val systemDarkTheme = isSystemInDarkTheme()
    val darkTheme = appSettings.colorMode.isDark || (appSettings.colorMode.isSystem && systemDarkTheme)
    val amoledMode = appSettings.colorMode.isAmoled
    val dynamicColor = appSettings.keyColor == 0

    val colorScheme = rememberKernelSUColorScheme(
        seedColor = if (dynamicColor) Color.Unspecified else Color(appSettings.keyColor),
        isDark = darkTheme,
        isAmoled = amoledMode,
        paletteStyle = appSettings.paletteStyle,
        colorSpec = appSettings.colorSpec,
    )

    LaunchedEffect(darkTheme) {
        val window = (context as? Activity)?.window ?: return@LaunchedEffect
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = !darkTheme
            isAppearanceLightNavigationBars = !darkTheme
        }
    }

    val animatedColorScheme = colorScheme.animateAsState()

    val hasCustomBackground = LocalBackgroundImagePath.current.isNotEmpty()
    val cardAlpha = LocalCardBackgroundAlpha.current
    // Default Card/Surface containers bypass backgroundAwareColor(), so apply the card opacity
    // to the card surface roles themselves. Menu/dialog/sheet tokens stay opaque: making them
    // translucent lets their elevation shadow show through (a dark rectangular halo behind the
    // rounded popup).
    val surfaceAwareColorScheme = remember(animatedColorScheme, hasCustomBackground, cardAlpha) {
        if (!hasCustomBackground) {
            animatedColorScheme
        } else {
            animatedColorScheme.copy(
                surfaceBright = animatedColorScheme.surfaceBright.copy(alpha = cardAlpha),
                surfaceContainerLowest = animatedColorScheme.surfaceContainerLowest.copy(alpha = cardAlpha),
                surfaceContainerHighest = animatedColorScheme.surfaceContainerHighest.copy(alpha = cardAlpha),
            )
        }
    }
    val overlayTokens = appSettings.appearance?.colorsFor(darkTheme)
    val overlaidScheme = remember(surfaceAwareColorScheme, overlayTokens, darkTheme) {
        // 警告卡 / 状态标签 / 失败横幅一律「errorContainer 底」，调用点仍只取底色、不用自己传前景色。
        // 配套前景按明暗走：深色 / AMOLED 容器是深红，配白字；浅色容器是浅粉，保留方案自带的
        // 深色 on 色，避免白字压浅底对比度不足。
        val themed = surfaceAwareColorScheme.withAppearance(overlayTokens)
        themed.copy(onErrorContainer = if (darkTheme) Color.White else themed.onErrorContainer)
    }

    MaterialExpressiveTheme(
        colorScheme = overlaidScheme,
        motionScheme = MotionScheme.expressive(),
        shapes = Shapes,
        typography = Typography,
        content = {
            MonetColorsProvider.UpdateCss(overlaidScheme)
            content()
        }
    )
}
