package com.sukisu.ultra.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.core.view.WindowInsetsControllerCompat
import com.materialkolor.dynamiccolor.ColorSpec
import com.sukisu.ultra.ui.webui.MonetColorsProvider
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.LocalContentColor
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeColorSpec
import top.yukonga.miuix.kmp.theme.ThemeController
import top.yukonga.miuix.kmp.theme.ThemePaletteStyle

@Composable
fun MiuixKernelSUTheme(
    appSettings: AppSettings,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val systemDarkTheme = isSystemInDarkTheme()
    val darkTheme = appSettings.colorMode.isDark || (appSettings.colorMode.isSystem && systemDarkTheme)
    val colorStyle = appSettings.paletteStyle
    val colorSpec = appSettings.colorSpec

    val miuixPaletteStyle = try {
        ThemePaletteStyle.valueOf(colorStyle.name)
    } catch (_: Exception) {
        ThemePaletteStyle.TonalSpot
    }

    val miuixColorSpec = if (colorSpec.effectiveFor(colorStyle) == ColorSpec.SpecVersion.SPEC_2025) {
        ThemeColorSpec.Spec2025
    } else {
        ThemeColorSpec.Spec2021
    }

    val resolvedKeyColor: Color? = when {
        appSettings.keyColor != 0 -> Color(appSettings.keyColor)
        // Android 12+ 交给 Miuix 自己读取系统动态色；不要再拿 Material3 的 primary
        // 当种子色，否则会重新生成一套与系统不一致的色板（连 error 语义色也会偏）。
        appSettings.colorMode.isMonet && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> null

        // No system dynamic colors before Android 12.
        appSettings.colorMode.isMonet -> FallbackSeedColor

        else -> null
    }

    val controller = remember(
        appSettings.colorMode,
        resolvedKeyColor,
        darkTheme,
        miuixPaletteStyle,
        miuixColorSpec,
    ) {
        ThemeController(
            when (appSettings.colorMode) {
                ColorMode.SYSTEM -> ColorSchemeMode.System
                ColorMode.LIGHT -> ColorSchemeMode.Light
                ColorMode.DARK -> ColorSchemeMode.Dark
                ColorMode.MONET_SYSTEM -> ColorSchemeMode.MonetSystem
                ColorMode.MONET_LIGHT -> ColorSchemeMode.MonetLight
                ColorMode.MONET_DARK, ColorMode.DARK_AMOLED -> ColorSchemeMode.MonetDark
            },
            keyColor = resolvedKeyColor,
            isDark = darkTheme,
            paletteStyle = miuixPaletteStyle,
            colorSpec = miuixColorSpec,
        )
    }

    MiuixTheme(
        controller = controller,
        content = {
            LaunchedEffect(darkTheme) {
                val window = (context as? Activity)?.window ?: return@LaunchedEffect
                WindowInsetsControllerCompat(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !darkTheme
                    isAppearanceLightNavigationBars = !darkTheme
                }
            }
            val baseColors = MiuixTheme.colorScheme
            val hasCustomBackground = LocalBackgroundImagePath.current.isNotEmpty()
            // Miuix mutes disabled text to ~38% alpha. Over a translucent card on top of a
            // custom background that is barely legible, so keep the disabled look but raise
            // the contrast.
            //
            // Always hand a fresh Colors instance to the nested theme. MiuixTheme() copies into
            // a remembered Colors object and a remembered snapshot here would keep the palette
            // from before a light/dark, key color or monet change (until the app is restarted).
            val readableColors = if (hasCustomBackground) {
                baseColors.copy(
                    disabledOnSurface = baseColors.onSurface.copy(alpha = 0.85f),
                    disabledOnSecondary = baseColors.onSecondary.copy(alpha = 0.85f),
                    disabledOnSecondaryVariant = baseColors.onSurface.copy(alpha = 0.85f),
                )
            } else {
                baseColors.copy()
            }
            // Miuix 的 onSecondaryContainer 是低对比度的灰字（深色 tone50 / 浅色 tone68），
            // 放在 secondaryContainer 上（深色 tone25 / 浅色 tone90）只有 2:1 左右，像「已合并」
            // 进度徽标、行首图标块这类"浅灰底 + 图标/小字"几乎糊成一团。换成同色系高对比的
            // onSecondaryContainerVariant（深色 tone90 / 浅色 tone25），底色保持中性不变。
            val highContrastColors = readableColors.copy(
                onSecondaryContainer = readableColors.onSecondaryContainerVariant,
            )
            // Overlay after the background-aware contrast tweak: an explicit theme/user colour
            // always wins. The tokens are resolved once per theme change, not per frame.
            val overlaidColors = highContrastColors.withAppearance(appSettings.appearance?.colorsFor(darkTheme))
            MiuixTheme(overlaidColors) {
                MonetColorsProvider.UpdateCss()
                CompositionLocalProvider(
                    LocalContentColor provides MiuixTheme.colorScheme.onBackground,
                ) {
                    content()
                }
            }
        }
    )
}
