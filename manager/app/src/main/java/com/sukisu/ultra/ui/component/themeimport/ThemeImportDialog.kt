package com.sukisu.ultra.ui.component.themeimport

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.screen.settings.ThemePackageOptions
import com.sukisu.ultra.ui.util.ImportedTheme
import com.sukisu.ultra.ui.util.customTextGroupsIn

@Composable
fun ThemeImportDialog(
    show: Boolean,
    theme: ImportedTheme?,
    onDismissRequest: () -> Unit,
    onConfirm: (ThemePackageOptions) -> Unit,
    forceMaterial: Boolean = true,
) {
    var lastTheme by remember { mutableStateOf(theme) }
    if (theme != null) lastTheme = theme
    val activeTheme = theme ?: lastTheme ?: return

    val data = activeTheme.data
    val customTextGroups = remember(data.customTexts, data.customHomeTitle) {
        customTextGroupsIn(data.customTexts ?: emptyMap(), data.customHomeTitle.orEmpty())
    }
    ThemeOptionsDialog(
        show = show && theme != null,
        title = stringResource(R.string.theme_import_dialog_title),
        message = stringResource(R.string.theme_import_dialog_message),
        hasBackgroundImage = activeTheme.backgroundPath != null ||
            activeTheme.light?.backgroundPath != null ||
            activeTheme.dark?.backgroundPath != null ||
            (!activeTheme.isAdaptive && data.hasBackground == false),
        hasCardImage = activeTheme.cardBackgroundPath != null ||
            activeTheme.light?.cardBackgroundPath != null ||
            activeTheme.dark?.cardBackgroundPath != null ||
            (!activeTheme.isAdaptive && data.hasCardBackground == false),
        hasStickers = activeTheme.stickerPaths.isNotEmpty() ||
            activeTheme.light?.stickerPaths?.isNotEmpty() == true ||
            activeTheme.dark?.stickerPaths?.isNotEmpty() == true ||
            (!activeTheme.isAdaptive && data.homeCardStickerTransforms != null),
        hasAppIcon = data.appIconId != null,
        availableCustomTextGroups = customTextGroups,
        onDismissRequest = onDismissRequest,
        onConfirm = onConfirm,
        formatVersion = activeTheme.data.version,
        adaptive = activeTheme.isAdaptive,
        forceMaterial = forceMaterial,
        hasCustomColors = data.appearance?.colors != null,
        hasImageEffects = data.appearance?.image != null,
        hasBottomBarIcons = data.bottomBarIcons != null || activeTheme.bottomBarIconPaths.isNotEmpty(),
        hasDynamicWallpaper = activeTheme.dynamicWallpaperPath != null ||
            data.dynamic?.hasWallpaper != null,
        hasDynamicHomeCard = activeTheme.dynamicHomeCardPath != null ||
            data.dynamic?.hasHomeCard != null,
    )
}
