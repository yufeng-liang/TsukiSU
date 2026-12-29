package com.sukisu.ultra.ui.screen.templateeditor

import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.captionBar
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.component.miuix.AppCard
import com.sukisu.ultra.ui.component.miuix.AppScaffold
import com.sukisu.ultra.ui.component.miuix.AppFloatingTextField
import com.sukisu.ultra.ui.component.profile.RootProfileConfig
import com.sukisu.ultra.ui.theme.LocalBackgroundImagePath
import com.sukisu.ultra.ui.theme.LocalEnableBlur
import com.sukisu.ultra.ui.util.BlurredBar
import com.sukisu.ultra.ui.util.rememberBlurBackdrop
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import com.sukisu.ultra.ui.component.miuix.TopAppBar
import com.sukisu.ultra.ui.component.miuix.TopBarIconButton
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop




import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import com.sukisu.ultra.ui.util.stableNavigationBars
import com.sukisu.ultra.ui.util.stableSystemBarsForVisualComponents
import com.sukisu.ultra.ui.component.miuix.MiuixBackButton

/**
 * @author weishu
 * @date 2023/10/20.
 */
@Composable
fun TemplateEditorScreenMiuix(
    state: TemplateEditorUiState,
    actions: TemplateEditorActions,
) {
    val scrollBehavior = MiuixScrollBehavior()
    val enableBlur = LocalEnableBlur.current
    val backdrop = rememberBlurBackdrop(enableBlur)
    val blurActive = backdrop != null
    val hasCustomBackground = LocalBackgroundImagePath.current.isNotEmpty()
    val barColor = if (blurActive || hasCustomBackground) Color.Transparent else colorScheme.surface
    val baseColors = colorScheme
    // In the read-only viewer every field is disabled for input, but its content must stay
    // readable. Replace the muted disabled foreground colors with their normal counterparts.
    //
    // Do not remember the copy by Colors identity: the theme mutates the same instance, so a
    // remembered snapshot would keep the palette from before a light/dark or dynamic color change.
    val viewColors = if (state.readOnly) {
        baseColors.copy(
            disabledOnPrimary = baseColors.onPrimary,
            disabledOnPrimaryButton = baseColors.onPrimary,
            disabledOnSecondary = baseColors.onSecondary,
            disabledOnSecondaryVariant = baseColors.onSurface,
            disabledOnSurface = baseColors.onSurface,
        )
    } else {
        baseColors
    }

    AppScaffold(
        topBar = {
            TopBar(
                title = if (state.isCreation) {
                    stringResource(R.string.app_profile_template_create)
                } else if (state.readOnly) {
                    stringResource(R.string.app_profile_template_view)
                } else {
                    stringResource(R.string.app_profile_template_edit)
                },
                readOnly = state.readOnly,
                isCreation = state.isCreation,
                onBack = actions.onBack,
                onDelete = actions.onDelete,
                onSave = actions.onSave,
                scrollBehavior = scrollBehavior,
                backdrop = backdrop,
                barColor = barColor,
            )
        },
        popupHost = { },
        contentWindowInsets = WindowInsets.stableSystemBarsForVisualComponents.only(WindowInsetsSides.Horizontal)
    ) { innerPadding ->
        Box(modifier = if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxHeight()
                    .scrollEndHaptic()
                    .overScrollVertical()
                    .nestedScroll(scrollBehavior.nestedScrollConnection),
                contentPadding = innerPadding,
                overscrollEffect = null
            ) {
                item {
                    AppCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                    ) {
                        MiuixTheme(colors = viewColors) {
                            TextEdit(
                                label = stringResource(id = R.string.app_profile_template_name),
                                text = state.template.name,
                                enabled = !state.readOnly,
                                onValueChange = actions.onNameChange,
                            )

                            TextEdit(
                                label = stringResource(id = R.string.app_profile_template_id),
                                text = state.template.id,
                                isError = state.idErrorHint.isNotEmpty(),
                                enabled = !state.readOnly,
                                onValueChange = actions.onIdChange,
                            )
                            TextEdit(
                                label = stringResource(R.string.module_author),
                                text = state.template.author,
                                enabled = !state.readOnly,
                                onValueChange = actions.onAuthorChange,
                            )

                            TextEdit(
                                label = stringResource(id = R.string.app_profile_template_description),
                                text = state.template.description,
                                enabled = !state.readOnly,
                                onValueChange = actions.onDescriptionChange,
                            )

                            RootProfileConfig(
                                fixedName = true,
                                enabled = !state.readOnly,
                                profile = toNativeProfile(state.template),
                                onProfileChange = actions.onProfileChange,
                            )
                        }
                    }
                    Spacer(
                        Modifier.height(
                            WindowInsets.stableNavigationBars.asPaddingValues().calculateBottomPadding() +
                                    WindowInsets.captionBar.asPaddingValues().calculateBottomPadding()
                        )
                    )
                }
            }
        }
    }
}


@Composable
private fun TopBar(
    title: String,
    readOnly: Boolean,
    isCreation: Boolean,
    onBack: () -> Unit,
    onDelete: () -> Unit = {},
    onSave: () -> Unit = {},
    scrollBehavior: ScrollBehavior,
    backdrop: LayerBackdrop?,
    barColor: Color,
) {
    BlurredBar(backdrop) {
        TopAppBar(
            color = barColor,
            title = title,
            navigationIcon = {
                MiuixBackButton(
                    onClick = onBack,
                    tint = colorScheme.onSurface,
                )
            },
            actions = {
                when {
                    !readOnly && !isCreation -> {
                        TopBarIconButton(
                            onClick = onDelete
                        ) {
                            Icon(
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.Delete),
                                contentDescription = stringResource(id = R.string.app_profile_template_delete),
                                tint = colorScheme.error
                            )
                        }
                    }

                    isCreation -> {
                        TopBarIconButton(
                            onClick = onSave
                        ) {
                            Icon(
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.Ok),
                                contentDescription = stringResource(id = R.string.app_profile_template_save),
                                tint = colorScheme.onBackground
                            )
                        }
                    }
                }
            },
            scrollBehavior = scrollBehavior
        )
    }
}

@Composable
private fun TextEdit(
    label: String,
    text: String,
    isError: Boolean = false,
    enabled: Boolean = true,
    onValueChange: (String) -> Unit = {}
) {
    // 复用官方 TextField（AppFloatingTextField 统一浮动标签样式与错误态描边）。
    AppFloatingTextField(
        value = text,
        onValueChange = onValueChange,
        label = label.uppercase(),
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Ascii,
        ),
        isError = isError,
        enabled = enabled,
        // 透明底色：与同一张 AppCard 内的 RootProfileConfig Preference 行保持同一底色，
        // 不再让四个信息栏浮出 secondaryContainer 浅色块（Material 版本的行本身也是卡片底色）。
        containerColor = Color.Transparent,
        modifier = Modifier.fillMaxWidth(),
    )
}

