package com.sukisu.ultra.ui.screen.appearanceoverlay

import com.sukisu.ultra.ui.component.miuix.MiuixAnimatedOverlayDialog

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text as MaterialText
import androidx.compose.material3.TextButton as MaterialTextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sukisu.ultra.ui.viewmodel.sharedSettingsViewModel
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.LocalUiMode
import com.sukisu.ultra.ui.UiMode
import com.sukisu.ultra.ui.component.appearance.AppearanceColorPickerDialog
import com.sukisu.ultra.ui.component.appearance.AppearanceOverlayDialog
import com.sukisu.ultra.ui.component.appearance.titleRes
import com.sukisu.ultra.ui.component.material.ExpressiveDialog
import com.sukisu.ultra.ui.theme.isInDarkTheme
import com.sukisu.ultra.ui.util.AppearanceColorMode
import com.sukisu.ultra.ui.util.AppearanceColorToken
import com.sukisu.ultra.ui.util.AppearanceOverlayData
import com.sukisu.ultra.ui.util.AppearanceOverlayStore
import com.sukisu.ultra.ui.util.colorTokenValue
import com.sukisu.ultra.ui.util.effectiveColorToken
import com.sukisu.ultra.ui.util.partnerToken
import com.sukisu.ultra.ui.util.readabilityThreshold
import com.sukisu.ultra.ui.util.resolveArgb
import com.sukisu.ultra.ui.util.toOverlayColorString
import com.sukisu.ultra.ui.util.withColorToken
import com.sukisu.ultra.ui.viewmodel.SettingsViewModel
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.TextButton as MiuixTextButton
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import com.sukisu.ultra.ui.component.miuix.miuixGlassDialogSurface
import com.sukisu.ultra.ui.component.miuix.miuixGlassDialogMotion

/** 取色器兜底前景色 ARGB：令牌未覆盖（继承主题）时使用；深色模式默认白字，浅色模式默认黑字。 */
private const val FALLBACK_TEXT_BLACK_ARGB: Int = 0xFF000000.toInt()
private const val FALLBACK_TEXT_WHITE_ARGB: Int = 0xFFFFFFFF.toInt()

@Immutable
data class OverlayColorTarget(
    val mode: AppearanceColorMode,
    val token: AppearanceColorToken,
)

data class AppearanceOverlayActions(
    val onBack: () -> Unit,
    val onUpdate: (AppearanceOverlayData) -> Unit,
    val onPickColor: (OverlayColorTarget) -> Unit,
    val onOpenJson: () -> Unit,
    /** Immediate reset used by the top-bar rescue action. */
    val onResetAll: () -> Unit,
    /** Asks for confirmation before clearing from the advanced section. */
    val onRequestClear: () -> Unit,
)

private data class AppearancePickerSnapshot(
    val target: OverlayColorTarget,
    val initialArgb: Int,
    val clearable: Boolean,
    val partnerArgb: Int?,
    val contrastThreshold: Double,
)

@Composable
fun AppearanceOverlayScreen(onBack: () -> Unit) {
    val viewModel = sharedSettingsViewModel()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val data = uiState.appearanceData ?: AppearanceOverlayData()
    val isDark = isInDarkTheme()

    var pickerTarget by remember { mutableStateOf<OverlayColorTarget?>(null) }
    var showJsonEditor by rememberSaveable { mutableStateOf(false) }
    var showClearConfirm by rememberSaveable { mutableStateOf(false) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.refreshCustomAppearance()
    }

    val actions = AppearanceOverlayActions(
        onBack = onBack,
        onUpdate = viewModel::applyCustomAppearance,
        onPickColor = { pickerTarget = it },
        onOpenJson = { showJsonEditor = true },
        onResetAll = viewModel::resetCustomAppearance,
        onRequestClear = { showClearConfirm = true },
    )

    var pickerSnapshot by remember { mutableStateOf<AppearancePickerSnapshot?>(null) }
    val target = pickerTarget
    if (target != null) {
        val effective = data.effectiveColorToken(target.mode, target.token)
        val defaultArgb = when (target.mode) {
            AppearanceColorMode.LIGHT -> FALLBACK_TEXT_BLACK_ARGB
            AppearanceColorMode.DARK -> FALLBACK_TEXT_WHITE_ARGB
            AppearanceColorMode.SHARED -> if (isDark) FALLBACK_TEXT_WHITE_ARGB else FALLBACK_TEXT_BLACK_ARGB
        }
        val initialArgb = effective?.second
            ?.let(AppearanceOverlayStore::parseColorValue)
            ?: defaultArgb
        pickerSnapshot = AppearancePickerSnapshot(
            target = target,
            initialArgb = initialArgb,
            clearable = data.colorTokenValue(target.mode, target.token) != null,
            partnerArgb = target.token.partnerToken()?.let { data.resolveArgb(target.mode, it) },
            contrastThreshold = target.token.readabilityThreshold(),
        )
    }
    pickerSnapshot?.let { snapshot ->
        val snapshotTarget = snapshot.target
        AppearanceColorPickerDialog(
            show = pickerTarget != null,
            title = "${stringResource(snapshotTarget.token.titleRes())} · ${
                stringResource(snapshotTarget.mode.titleRes())
            }",
            initialColor = Color(snapshot.initialArgb),
            clearable = snapshot.clearable,
            partnerArgb = snapshot.partnerArgb,
            contrastThreshold = snapshot.contrastThreshold,
            onDismissRequest = { pickerTarget = null },
            onConfirm = { color ->
                actions.onUpdate(
                    data.withColorToken(
                        snapshotTarget.mode,
                        snapshotTarget.token,
                        color.toArgb().toOverlayColorString(),
                    )
                )
                pickerTarget = null
            },
            onClear = {
                actions.onUpdate(data.withColorToken(snapshotTarget.mode, snapshotTarget.token, null))
                pickerTarget = null
            },
        )
    }

    AppearanceOverlayDialog(
        show = showJsonEditor,
        initialJson = uiState.customAppearanceJson,
        onDismissRequest = { showJsonEditor = false },
        onApply = viewModel::applyCustomAppearance,
        onReset = viewModel::resetCustomAppearance,
    )

    when (LocalUiMode.current) {
        UiMode.Miuix -> MiuixAnimatedOverlayDialog(surface = miuixGlassDialogSurface(), 
        motion = miuixGlassDialogMotion(),
            show = showClearConfirm,
                title = stringResource(R.string.appearance_clear_all_confirm_title),
                summary = stringResource(R.string.appearance_clear_all_confirm_message),
                onDismissRequest = { showClearConfirm = false },
                insideMargin = DpSize(0.dp, 24.dp),
                content = { dismiss, dismissAfter ->
                    Row(
                        modifier = Modifier.padding(horizontal = 24.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        MiuixTextButton(
                            text = stringResource(R.string.cancel),
                            onClick = { dismiss() },
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(20.dp))
                        MiuixTextButton(
                            text = stringResource(R.string.appearance_clear),
                            onClick = {
                                viewModel.resetCustomAppearance()
                                dismiss()
                            },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                        )
                    }
                },
            )

        UiMode.Material -> if (showClearConfirm) ExpressiveDialog(
            onDismissRequest = { showClearConfirm = false },
                title = { MaterialText(stringResource(R.string.appearance_clear_all_confirm_title)) },
                text = { MaterialText(stringResource(R.string.appearance_clear_all_confirm_message)) },
                confirmButton = {
                    MaterialTextButton(
                        onClick = {
                            viewModel.resetCustomAppearance()
                            showClearConfirm = false
                        },
                    ) {
                        MaterialText(stringResource(R.string.appearance_clear))
                    }
                },
                dismissButton = {
                    MaterialTextButton(onClick = { showClearConfirm = false }) {
                        MaterialText(stringResource(R.string.cancel))
                    }
                },
            )
    }

    when (LocalUiMode.current) {
        UiMode.Miuix -> AppearanceOverlayScreenMiuix(
            state = uiState,
            data = data,
            actions = actions,
        )

        UiMode.Material -> AppearanceOverlayScreenMaterial(
            state = uiState,
            data = data,
            actions = actions,
        )
    }
}
