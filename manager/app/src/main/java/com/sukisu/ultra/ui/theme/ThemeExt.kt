package com.sukisu.ultra.ui.theme

import android.content.Context
import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamiccolor.ColorSpec
import com.materialkolor.dynamiccolor.DynamicScheme
import com.materialkolor.hct.Hct
import com.materialkolor.scheme.SchemeContent
import com.materialkolor.scheme.SchemeExpressive
import com.materialkolor.scheme.SchemeFidelity
import com.materialkolor.scheme.SchemeFruitSalad
import com.materialkolor.scheme.SchemeMonochrome
import com.materialkolor.scheme.SchemeNeutral
import com.materialkolor.scheme.SchemeRainbow
import com.materialkolor.scheme.SchemeTonalSpot
import com.materialkolor.scheme.SchemeVibrant

/**
 * 调色板页色块只需要五个颜色，不必为每个色块建一整份 ColorScheme。
 *
 * 一整份 ColorScheme 有五十多个颜色、每个都要跑一次 material-color-utilities
 * 的取色计算；调色板一屏二十来个色块就等于算二十来份，进页面那一帧全压在主线程上。
 */
@Immutable
data class ColorButtonPalette(
    val surfaceContainer: Color,
    val primaryContainer: Color,
    val tertiaryContainer: Color,
    val primary: Color,
    val onPrimary: Color,
)

fun ColorScheme.toColorButtonPalette(): ColorButtonPalette = ColorButtonPalette(
    surfaceContainer = surfaceContainer,
    primaryContainer = primaryContainer,
    tertiaryContainer = tertiaryContainer,
    primary = primary,
    onPrimary = onPrimary,
)

/** 未指定种子色时（`Color.Unspecified`）用的默认色：取系统动态色的主色。 */
fun resolveDefaultSeedColor(context: Context, isDark: Boolean): Color =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        (if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)).primary
    } else {
        FallbackSeedColor
    }

/** 只算色块需要的五个颜色，可在任意线程调用。 */
fun computeColorButtonPalette(
    seedColor: Color,
    isDark: Boolean,
    isAmoled: Boolean,
    paletteStyle: PaletteStyle,
    colorSpec: ColorSpec.SpecVersion,
): ColorButtonPalette {
    val scheme = createDynamicScheme(
        seedColor = seedColor,
        isDark = isDark,
        paletteStyle = paletteStyle,
        specVersion = colorSpec.effectiveFor(paletteStyle),
    )
    return ColorButtonPalette(
        surfaceContainer = if (isAmoled) Color.Black else Color(scheme.surfaceContainer),
        primaryContainer = Color(scheme.primaryContainer),
        tertiaryContainer = Color(scheme.tertiaryContainer),
        primary = Color(scheme.primary),
        onPrimary = Color(scheme.onPrimary),
    )
}

/** paletteStyle 映射到 MCPU 6.x 的对应 scheme，调用方不要再各自写一份 when。 */
private fun createDynamicScheme(
    seedColor: Color,
    isDark: Boolean,
    paletteStyle: PaletteStyle,
    specVersion: ColorSpec.SpecVersion,
): DynamicScheme {
    val hct = Hct.fromInt(seedColor.toArgb())
    val platform = DynamicScheme.Platform.PHONE
    return when (paletteStyle) {
        PaletteStyle.TonalSpot -> SchemeTonalSpot(hct, isDark, 0.0, specVersion, platform)
        PaletteStyle.Neutral -> SchemeNeutral(hct, isDark, 0.0, specVersion, platform)
        PaletteStyle.Vibrant -> SchemeVibrant(hct, isDark, 0.0, specVersion, platform)
        PaletteStyle.Expressive -> SchemeExpressive(hct, isDark, 0.0, specVersion, platform)
        PaletteStyle.Rainbow -> SchemeRainbow(hct, isDark, 0.0, specVersion, platform)
        PaletteStyle.FruitSalad -> SchemeFruitSalad(hct, isDark, 0.0, specVersion, platform)
        PaletteStyle.Monochrome -> SchemeMonochrome(hct, isDark, 0.0, specVersion, platform)
        PaletteStyle.Fidelity -> SchemeFidelity(hct, isDark, 0.0, specVersion, platform)
        PaletteStyle.Content -> SchemeContent(hct, isDark, 0.0, specVersion, platform)
    }
}

fun ColorScheme.amoledBackground(amoled: Boolean): ColorScheme =
    if (!amoled) this
    else copy(
        background = Color.Black,
        surface = Color.Black,
        surfaceDim = Color.Black,
        surfaceContainerLowest = Color.Black,
        surfaceContainerLow = Color.Black,
        surfaceContainer = Color.Black,
        surfaceContainerHigh = Color.Black,
        surfaceContainerHighest = Color.Black,
    )

@Composable
fun rememberKernelSUColorScheme(
    seedColor: Color,
    isDark: Boolean,
    isAmoled: Boolean,
    paletteStyle: PaletteStyle,
    colorSpec: ColorSpec.SpecVersion,
): ColorScheme {
    val context = LocalContext.current
    val seed = when {
        seedColor != Color.Unspecified -> seedColor
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            (if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)).primary
        else -> FallbackSeedColor
    }
    val specVersion = colorSpec.effectiveFor(paletteStyle)
    val seedArgb = seed.toArgb()
    // 直接调用 material-color-utilities 6.x 的 scheme API：
    // material-kolor 5.0.1 的 rememberDynamicColorScheme 编译期引用旧包
    // com.materialkolor.scheme.DynamicScheme$Platform，而 miuix 0.9.5-rc03 把
    // material-color-utilities 顶到了 6.1.0（DynamicScheme 迁移到 dynamiccolor 包），
    // 二者类布局不兼容，运行时会 NoClassDefFoundError。这里绕开旧封装自行组装。
    return remember(seedArgb, isDark, isAmoled, paletteStyle, specVersion) {
        buildDynamicColorScheme(seedArgb, isDark, paletteStyle, specVersion)
            .amoledBackground(isAmoled)
    }
}

/** 用 MCPU 6.x 的 SchemeXxx 生成 Material3 ColorScheme；paletteStyle 映射到对应 scheme。 */
private fun buildDynamicColorScheme(
    seedArgb: Int,
    isDark: Boolean,
    paletteStyle: PaletteStyle,
    specVersion: ColorSpec.SpecVersion,
): ColorScheme {
    val scheme = createDynamicScheme(Color(seedArgb), isDark, paletteStyle, specVersion)
    return ColorScheme(
        primary = Color(scheme.primary),
        onPrimary = Color(scheme.onPrimary),
        primaryContainer = Color(scheme.primaryContainer),
        onPrimaryContainer = Color(scheme.onPrimaryContainer),
        inversePrimary = Color(scheme.inversePrimary),
        secondary = Color(scheme.secondary),
        onSecondary = Color(scheme.onSecondary),
        secondaryContainer = Color(scheme.secondaryContainer),
        onSecondaryContainer = Color(scheme.onSecondaryContainer),
        tertiary = Color(scheme.tertiary),
        onTertiary = Color(scheme.onTertiary),
        tertiaryContainer = Color(scheme.tertiaryContainer),
        onTertiaryContainer = Color(scheme.onTertiaryContainer),
        background = Color(scheme.background),
        onBackground = Color(scheme.onBackground),
        surface = Color(scheme.surface),
        onSurface = Color(scheme.onSurface),
        surfaceVariant = Color(scheme.surfaceVariant),
        onSurfaceVariant = Color(scheme.onSurfaceVariant),
        surfaceTint = Color(scheme.surfaceTint),
        inverseSurface = Color(scheme.inverseSurface),
        inverseOnSurface = Color(scheme.inverseOnSurface),
        error = Color(scheme.error),
        onError = Color(scheme.onError),
        errorContainer = Color(scheme.errorContainer),
        onErrorContainer = Color(scheme.onErrorContainer),
        outline = Color(scheme.outline),
        outlineVariant = Color(scheme.outlineVariant),
        scrim = Color(scheme.scrim),
        surfaceBright = Color(scheme.surfaceBright),
        surfaceDim = Color(scheme.surfaceDim),
        surfaceContainer = Color(scheme.surfaceContainer),
        surfaceContainerHigh = Color(scheme.surfaceContainerHigh),
        surfaceContainerHighest = Color(scheme.surfaceContainerHighest),
        surfaceContainerLow = Color(scheme.surfaceContainerLow),
        surfaceContainerLowest = Color(scheme.surfaceContainerLowest),
        primaryFixed = Color(scheme.primaryFixed),
        primaryFixedDim = Color(scheme.primaryFixedDim),
        onPrimaryFixed = Color(scheme.onPrimaryFixed),
        onPrimaryFixedVariant = Color(scheme.onPrimaryFixedVariant),
        secondaryFixed = Color(scheme.secondaryFixed),
        secondaryFixedDim = Color(scheme.secondaryFixedDim),
        onSecondaryFixed = Color(scheme.onSecondaryFixed),
        onSecondaryFixedVariant = Color(scheme.onSecondaryFixedVariant),
        tertiaryFixed = Color(scheme.tertiaryFixed),
        tertiaryFixedDim = Color(scheme.tertiaryFixedDim),
        onTertiaryFixed = Color(scheme.onTertiaryFixed),
        onTertiaryFixedVariant = Color(scheme.onTertiaryFixedVariant),
    )
}

@Composable
fun ColorScheme.animateAsState(): ColorScheme {
    @Composable
    fun animateColor(color: Color): Color = animateColorAsState(
        targetValue = color,
        animationSpec = spring(),
        label = "theme_color_animation"
    ).value

    return ColorScheme(
        primary = animateColor(primary),
        onPrimary = animateColor(onPrimary),
        primaryContainer = animateColor(primaryContainer),
        onPrimaryContainer = animateColor(onPrimaryContainer),
        inversePrimary = animateColor(inversePrimary),
        secondary = animateColor(secondary),
        onSecondary = animateColor(onSecondary),
        secondaryContainer = animateColor(secondaryContainer),
        onSecondaryContainer = animateColor(onSecondaryContainer),
        tertiary = animateColor(tertiary),
        onTertiary = animateColor(onTertiary),
        tertiaryContainer = animateColor(tertiaryContainer),
        onTertiaryContainer = animateColor(onTertiaryContainer),
        background = animateColor(background),
        onBackground = animateColor(onBackground),
        surface = animateColor(surface),
        onSurface = animateColor(onSurface),
        surfaceVariant = animateColor(surfaceVariant),
        onSurfaceVariant = animateColor(onSurfaceVariant),
        surfaceTint = animateColor(surfaceTint),
        inverseSurface = animateColor(inverseSurface),
        inverseOnSurface = animateColor(inverseOnSurface),
        error = animateColor(error),
        onError = animateColor(onError),
        errorContainer = animateColor(errorContainer),
        onErrorContainer = animateColor(onErrorContainer),
        outline = animateColor(outline),
        outlineVariant = animateColor(outlineVariant),
        scrim = animateColor(scrim),
        surfaceBright = animateColor(surfaceBright),
        surfaceDim = animateColor(surfaceDim),
        surfaceContainer = animateColor(surfaceContainer),
        surfaceContainerHigh = animateColor(surfaceContainerHigh),
        surfaceContainerHighest = animateColor(surfaceContainerHighest),
        surfaceContainerLow = animateColor(surfaceContainerLow),
        surfaceContainerLowest = animateColor(surfaceContainerLowest),

        primaryFixed = animateColor(primaryFixed),
        primaryFixedDim = animateColor(primaryFixedDim),
        onPrimaryFixed = animateColor(onPrimaryFixed),
        onPrimaryFixedVariant = animateColor(onPrimaryFixedVariant),
        secondaryFixed = animateColor(secondaryFixed),
        secondaryFixedDim = animateColor(secondaryFixedDim),
        onSecondaryFixed = animateColor(onSecondaryFixed),
        onSecondaryFixedVariant = animateColor(onSecondaryFixedVariant),
        tertiaryFixed = animateColor(tertiaryFixed),
        tertiaryFixedDim = animateColor(tertiaryFixedDim),
        onTertiaryFixed = animateColor(onTertiaryFixed),
        onTertiaryFixedVariant = animateColor(onTertiaryFixedVariant)
    )
}
