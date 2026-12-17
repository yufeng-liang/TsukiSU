package com.sukisu.ultra.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import com.sukisu.ultra.ai.api.UiSemanticColors
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.isDynamicColor

// Used instead of the system's dynamic color (Android 12+) on older releases.
// 取 Miuix 预设主色蓝，不再使用项目自定的粉色种子，保证旧系统上也落在同一套色板。
/** 壁纸取色失败时的兜底种子色（ARGB）；theme 层与 ImageStorage 共用同一常量。 */
const val FallbackSeedColorArgb: Int = 0xFF3482FF.toInt()

val FallbackSeedColor = Color(FallbackSeedColorArgb)

/** Miuix 页面统一的成功色：按当前 surface 明暗取深绿/亮绿，避免各页面自写绿色。 */
@Composable
fun miuixSuccessColor(): Color =
    if (MiuixTheme.colorScheme.surface.luminance() < 0.5f) {
        UiSemanticColors.SuccessDark
    } else {
        UiSemanticColors.SuccessLight
    }

/** Notice 警示卡的容器色：动态取色跟主题，否则恢复旧的浅黄/深黄两档。 */
@Composable
fun miuixWarningContainer(): Color = when {
    isDynamicColor -> MiuixTheme.colorScheme.tertiaryContainer
    MiuixTheme.colorScheme.surface.luminance() < 0.5f ->
        UiSemanticColors.WarningContainerDark
    else -> UiSemanticColors.WarningContainerLight
}

/** Notice 警示卡的文字与图标色：恢复旧的琥珀色。 */
@Composable
fun miuixWarningContent(): Color = when {
    isDynamicColor -> MiuixTheme.colorScheme.onTertiaryContainer
    MiuixTheme.colorScheme.surface.luminance() < 0.5f ->
        UiSemanticColors.WarningContentDark
    else -> UiSemanticColors.WarningContentLight
}

/**
 * 固定种子色板：用户手动挑选主题主色时展示的候选强调色。
 *
 * 这些是写死的常用品牌/强调色，不跟随动态取色（Material You）派生；
 * 调整本列表只会影响候选色板，不会改动运行时主题令牌。色值按红→粉→紫→蓝→青→绿→黄→橙→棕→灰的色相顺序排列。
 */
private val SeedColorRed = Color(0xFFF44336)
private val SeedColorPink = Color(0xFFE91E63)
private val SeedColorPurple = Color(0xFF9C27B0)
private val SeedColorDeepPurple = Color(0xFF673AB7)
private val SeedColorIndigo = Color(0xFF3F51B5)
private val SeedColorBlue = Color(0xFF2196F3)
private val SeedColorCyan = Color(0xFF00BCD4)
private val SeedColorTeal = Color(0xFF009688)
private val SeedColorGreen = Color(0xFF4FAF50)
private val SeedColorYellow = Color(0xFFFFEB3B)
private val SeedColorAmber = Color(0xFFFFC107)
private val SeedColorOrange = Color(0xFFFF9800)
private val SeedColorBrown = Color(0xFF795548)
private val SeedColorBlueGrey = Color(0xFF607D8F)
private val SeedColorLightPink = Color(0xFFFF9CA8)

val keyColorOptions = listOf(
    SeedColorRed.toArgb(),
    SeedColorPink.toArgb(),
    SeedColorPurple.toArgb(),
    SeedColorDeepPurple.toArgb(),
    SeedColorIndigo.toArgb(),
    SeedColorBlue.toArgb(),
    SeedColorCyan.toArgb(),
    SeedColorTeal.toArgb(),
    SeedColorGreen.toArgb(),
    SeedColorYellow.toArgb(),
    SeedColorAmber.toArgb(),
    SeedColorOrange.toArgb(),
    SeedColorBrown.toArgb(),
    SeedColorBlueGrey.toArgb(),
    SeedColorLightPink.toArgb(),
)
