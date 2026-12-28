package com.sukisu.ultra.ui.screen.kpm

import top.yukonga.miuix.kmp.squircle.squircleClip
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sukisu.ultra.R
import com.sukisu.ultra.data.model.KpmModule
import com.sukisu.ultra.ui.component.ConfigResults
import com.sukisu.ultra.ui.component.miuix.AppCard
import com.sukisu.ultra.ui.component.miuix.appCardGlassRim
import com.sukisu.ultra.ui.component.miuix.AppScaffold
import com.sukisu.ultra.ui.component.miuix.TopAppBar
import com.sukisu.ultra.ui.component.miuix.rememberAppBackgroundGlassBackdrop
import com.sukisu.ultra.ui.theme.LocalBackgroundImagePath
import com.sukisu.ultra.ui.theme.LocalEnableBlur
import com.sukisu.ultra.ui.theme.LocalTopBarStyle
import com.sukisu.ultra.ui.theme.backgroundAwareColor
import com.sukisu.ultra.ui.navigation3.Route
import com.sukisu.ultra.ui.util.oneShotSource
import top.yukonga.miuix.kmp.basic.CardDefaults
import com.sukisu.ultra.ui.util.BlurredBar
import com.sukisu.ultra.ui.util.horizontalOnly
import com.sukisu.ultra.ui.util.verticalOnly
import com.sukisu.ultra.ui.util.CustomTextKey
import com.sukisu.ultra.ui.util.customText
import com.sukisu.ultra.ui.util.rememberBlurBackdrop
import com.sukisu.ultra.ui.util.stableSystemBarsForVisualComponents
import com.sukisu.ultra.ui.viewmodel.KpmViewModel
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.FloatingActionButton
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.PullToRefresh
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.basic.TextFieldDefaults
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.glass.GlassSearchOverlayDefaults
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.glass.glassPanel
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import com.sukisu.ultra.ui.component.miuix.miuixGlassDialogSurface
import com.sukisu.ultra.ui.component.miuix.rememberBridgedTextFieldState
import com.sukisu.ultra.ui.component.miuix.miuixGlassDialogMotion
import com.sukisu.ultra.ui.component.miuix.TopBarIconButton
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

@Composable
fun KpmMiuix(viewModel: KpmViewModel, actions: KpmActions, bottomInnerPadding: Dp = 0.dp) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val haptic = LocalHapticFeedback.current
    val listState = rememberLazyListState()
    val scrollBehavior = MiuixScrollBehavior()
    val backdrop = rememberBlurBackdrop(LocalEnableBlur.current)
    val hasCustomBackground = LocalBackgroundImagePath.current.isNotEmpty()
    val isDark = colorScheme.background.luminance() < 0.5f
    // 搜索框位于 LazyColumn 的 layerBackdrop 录制子树内，只能采样应用背景层，避免自采样递归。
    val searchGlassBackdrop = rememberAppBackgroundGlassBackdrop()
    val glassSearch = LocalTopBarStyle.current.isGlass && LocalEnableBlur.current && searchGlassBackdrop != null
    val preferences = LocalContext.current.getSharedPreferences("app_preferences", Context.MODE_PRIVATE)
    var noticeClosed by remember { mutableStateOf(preferences.getBoolean("is_notice_closed", false)) }
    val modules = remember(state.moduleList, state.searchQuery) { state.visibleModules }

    AppScaffold(
        topBar = {
            BlurredBar(backdrop) {
                TopAppBar(
                    title = customText(CustomTextKey.EXTENSION_KPM),
                    color = if (backdrop != null || hasCustomBackground) Color.Transparent else colorScheme.surface,
                    scrollBehavior = scrollBehavior,
                    actions = {
                        TopBarIconButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                actions.onRefresh()
                            },
                            enabled = !state.isRefreshing && !state.isBusy,
                        ) {
                            Icon(Icons.Rounded.Refresh, stringResource(R.string.refresh), tint = colorScheme.onSurface)
                        }
                    }
                )
            }
        },
        floatingActionButton = {
            FloatingActionButton(
                modifier = Modifier.padding(bottom = bottomInnerPadding + 20.dp, end = 20.dp)
                    .semantics { if (state.isBusy) disabled() },
                shape = RoundedCornerShape(20.dp),
                containerColor = if (state.isBusy) colorScheme.secondaryContainer else colorScheme.primary,
                shadowElevation = 0.dp,
                onClick = {
                    if (!state.isBusy) {
                        haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                        actions.onRequestInstall()
                    }
                }
            ) {
                Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val contentColor = if (state.isBusy) colorScheme.onSurfaceVariantSummary else colorScheme.onPrimary
                    Icon(Icons.Rounded.Add, stringResource(R.string.kpm_install_mode), tint = contentColor)
                    Text(stringResource(R.string.kpm_install_mode), color = contentColor, fontWeight = FontWeight.Medium)
                }
            }
        },
        contentWindowInsets = WindowInsets.stableSystemBarsForVisualComponents.only(WindowInsetsSides.Horizontal)
    ) { padding ->
        val verticalPadding = padding.verticalOnly()
        val contentPadding = PaddingValues(
            top = verticalPadding.calculateTopPadding() + 8.dp,
            start = 16.dp,
            end = 16.dp,
            bottom = bottomInnerPadding + 112.dp
        )
        Box(modifier = Modifier.fillMaxSize().then(if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier)) {
        PullToRefresh(
            modifier = Modifier.padding(padding.horizontalOnly()),
            isRefreshing = state.isRefreshing, onRefresh = actions.onRefresh,
            refreshTexts = listOf(stringResource(R.string.refresh_pulling), stringResource(R.string.refresh_release),
                stringResource(R.string.refresh_refresh), stringResource(R.string.refresh_complete)),
            contentPadding = PaddingValues(top = verticalPadding.calculateTopPadding())
        ) {
            Box {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize().scrollEndHaptic()
                        .nestedScroll(scrollBehavior.nestedScrollConnection),
                    contentPadding = contentPadding, verticalArrangement = Arrangement.spacedBy(12.dp),
                    overscrollEffect = null
                ) {
                    item(key = "overview") {
                        AppCard(insideMargin = PaddingValues(16.dp)) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                Box(Modifier.squircleClip(18.dp).background(colorScheme.primaryContainer).padding(16.dp)) {
                                    Icon(Icons.Rounded.Extension, null, Modifier.size(28.dp), tint = colorScheme.onPrimaryContainer)
                                }
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(stringResource(R.string.kpm_modules_title), fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = colorScheme.onSurface)
                                    Text(if (state.hasLoaded) stringResource(R.string.kpm_loaded_count, state.moduleList.size)
                                        else stringResource(R.string.kpm_overview_description), style = MiuixTheme.textStyles.body2, color = colorScheme.onSurfaceVariantSummary)
                                }
                            }
                        }
                    }
                    item(key = "search") {
                        val searchState = rememberBridgedTextFieldState(
                            state.searchQuery,
                            actions.onSearchTextChange,
                        )
                        val searchField: @Composable () -> Unit = {
                            TextField(
                                state = searchState,
                                label = stringResource(R.string.kpm_search),
                                modifier = Modifier.fillMaxWidth(),
                                lineLimits = TextFieldLineLimits.SingleLine,
                                useLabelAsPlaceholder = state.searchQuery.isEmpty(),
                                colors = if (glassSearch) {
                                    TextFieldDefaults.textFieldColors(backgroundColor = Color.Transparent)
                                } else {
                                    TextFieldDefaults.textFieldColors(
                                        backgroundColor = backgroundAwareColor(colorScheme.surfaceContainerHigh),
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.Search,
                                        contentDescription = null,
                                        tint = colorScheme.onSurfaceContainerHigh,
                                    )
                                },
                                trailingIcon = {
                                    if (state.searchQuery.isNotEmpty()) {
                                        IconButton(onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                            actions.onSearchTextChange("")
                                        }) {
                                            Icon(
                                                imageVector = Icons.Rounded.Close,
                                                contentDescription = stringResource(R.string.kpm_clear_search),
                                                tint = colorScheme.onSurface,
                                            )
                                        }
                                    }
                                },
                            )
                        }
                        if (glassSearch) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .glassPanel(
                                        backdrop = searchGlassBackdrop,
                                        shape = GlassShape(22.5.dp),
                                        style = GlassDefaults.style(isDark),
                                        material = GlassSearchOverlayDefaults.material(),
                                        stroke = GlassTopAppBarDefaults.buttonStroke(),
                                        shading = false,
                                        fallback = Modifier.background(
                                            color = backgroundAwareColor(colorScheme.surfaceContainerHigh),
                                            shape = RoundedCornerShape(22.5.dp),
                                        ),
                                    ),
                            ) {
                                searchField()
                            }
                        } else {
                            Box(modifier = Modifier.fillMaxWidth()) {
                                searchField()
                            }
                        }
                    }
                    if (state.isBusy) item(key = "busy") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                            Text(stringResource(R.string.kpm_working), style = MiuixTheme.textStyles.body2, color = colorScheme.onSurfaceVariantSummary)
                        }
                    }
                    if (state.operationResults.isNotEmpty()) item(key = "results") {
                        Card(modifier = Modifier.fillMaxWidth().appCardGlassRim()) { ConfigResults(state.operationResults) }
                    }
                    if (state.degraded) item(key = "degraded") {
                        AppCard(insideMargin = PaddingValues(16.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Icon(Icons.Rounded.Info, null, tint = colorScheme.error)
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        stringResource(R.string.kpm_degraded_title),
                                        fontWeight = FontWeight.SemiBold,
                                        color = colorScheme.error,
                                    )
                                    Text(
                                        stringResource(R.string.kpm_degraded_message),
                                        style = MiuixTheme.textStyles.footnote1,
                                        color = colorScheme.onSurfaceVariantSummary,
                                    )
                                }
                            }
                        }
                    }
                    state.error?.let { error -> item(key = "error") {
                        AppCard(insideMargin = PaddingValues(16.dp)) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(stringResource(R.string.kpm_refresh_failed), fontWeight = FontWeight.SemiBold, color = colorScheme.onSurface)
                                Text(error.localizedMessage.orEmpty(), color = colorScheme.onSurfaceVariantSummary)
                                TextButton(
                                    text = stringResource(R.string.kpm_retry),
                                    enabled = !state.isRefreshing && !state.isBusy,
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                        actions.onRefresh()
                                    },
                                )
                            }
                        }
                    } }
                    if (!noticeClosed) item(key = "notice") {
                        AppCard(insideMargin = PaddingValues(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Icon(Icons.Rounded.Info, null, tint = colorScheme.primary)
                                Text(stringResource(R.string.kernel_module_notice), modifier = Modifier.weight(1f), style = MiuixTheme.textStyles.footnote1, color = colorScheme.onSurfaceVariantSummary)
                                IconButton(onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                    noticeClosed = true
                                    preferences.edit { putBoolean("is_notice_closed", true) }
                                }) { Icon(Icons.Rounded.Close, stringResource(R.string.close_notice), tint = colorScheme.onSurface) }
                            }
                        }
                    }
                    if (modules.isEmpty()) item(key = "empty") {
                        Column(Modifier.fillMaxWidth().padding(vertical = 32.dp, horizontal = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            if (!state.hasLoaded && state.error == null) {
                                CircularProgressIndicator()
                                Text(stringResource(R.string.refresh_refresh), color = colorScheme.onSurfaceVariantSummary)
                            } else if (state.error == null || state.hasLoaded) {
                                Icon(if (state.searchQuery.isBlank()) Icons.Rounded.Extension else Icons.Rounded.SearchOff, null,
                                    Modifier.size(56.dp), tint = colorScheme.primary)
                                Text(stringResource(if (state.searchQuery.isBlank()) R.string.kpm_empty else R.string.kpm_search_empty),
                                    textAlign = TextAlign.Center, color = colorScheme.onSurfaceVariantSummary)
                                if (state.searchQuery.isNotBlank()) {
                                    TextButton(text = stringResource(R.string.kpm_clear_search),
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                            actions.onSearchTextChange("")
                                        },
                                        colors = ButtonDefaults.textButtonColorsPrimary())
                                }
                            }
                        }
                    }
                    items(modules, key = { "module:${it.id}" }, contentType = { "module" }) { module ->
                        KpmMiuixModule(module, state.isBusy, actions, Modifier.animateItem())
                    }
                }
            }
        }
        }
    }
    KpmMiuixDialogs(state, actions)
}

@Composable
private fun KpmMiuixModule(module: KpmModule, busy: Boolean, actions: KpmActions, modifier: Modifier) {
    val haptic = LocalHapticFeedback.current
    AppCard(
        modifier = modifier
            .fillMaxWidth()
            .oneShotSource(
                route = Route.KpmDetail(module.id),
                containerColor = colorScheme.surfaceContainer,
                cornerRadius = CardDefaults.CornerRadius,
                sourceKey = "kpm-card-miuix-${module.id}",
            ),
        insideMargin = PaddingValues(20.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.squircleClip(14.dp).background(colorScheme.secondaryContainer).padding(12.dp)) {
                    Icon(Icons.Rounded.Extension, null, Modifier.size(24.dp), tint = colorScheme.onSurface)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(module.name, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = colorScheme.onSurface)
                    val metadata = listOf(module.version, module.author).filter { it.isNotBlank() }.joinToString(" · ")
                    if (metadata.isNotBlank()) Text(metadata, style = MiuixTheme.textStyles.footnote1, color = colorScheme.onSurfaceVariantSummary)
                }
            }
            if (module.description.isNotBlank()) Text(module.description, style = MiuixTheme.textStyles.body2, color = colorScheme.onSurfaceVariantSummary,
                maxLines = 4, overflow = TextOverflow.Ellipsis)
            if (module.args.isNotBlank()) Column(Modifier.fillMaxWidth().squircleClip(12.dp)
                .background(colorScheme.surfaceContainerHigh).padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.kpm_args), style = MiuixTheme.textStyles.footnote1, color = colorScheme.onSurfaceVariantSummary)
                Text(module.args, style = MiuixTheme.textStyles.footnote1, fontFamily = FontFamily.Monospace, color = colorScheme.onSurface, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
            HorizontalDivider(color = colorScheme.outline.copy(alpha = 0.25f))
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(text = stringResource(R.string.kpm_detail_open), onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                    actions.onOpenDetail(module.id)
                }, enabled = !busy, colors = ButtonDefaults.textButtonColorsPrimary())
                if (module.hasAction) TextButton(text = stringResource(R.string.kpm_control), onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                    actions.onShowInputDialog(module.id)
                },
                    enabled = !busy, colors = ButtonDefaults.textButtonColorsPrimary())
                TextButton(text = stringResource(R.string.kpm_uninstall), onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                    actions.onRequestUninstall(module.id)
                }, enabled = !busy)
            }
        }
    }
}

@Composable
private fun KpmMiuixDialogs(state: KpmUiState, actions: KpmActions) {
    val haptic = LocalHapticFeedback.current
    if (state.showInstallModeDialog) OverlayDialog(surface = miuixGlassDialogSurface(), 
    motion = miuixGlassDialogMotion(),
        show = true, title = stringResource(R.string.kpm_install_mode), onDismissRequest = actions.onDismissInstallDialog,
        content = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(state.tempModuleName.orEmpty(), fontWeight = FontWeight.SemiBold, color = colorScheme.onSurface)
                Text(stringResource(R.string.kpm_load_description), color = colorScheme.onSurfaceVariantSummary)
                TextButton(text = stringResource(R.string.kpm_install_mode_load), onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                    actions.onConfirmInstall(false)
                },
                    enabled = !state.isBusy, modifier = Modifier.fillMaxWidth())
                Text(stringResource(R.string.kpm_embed_description), color = colorScheme.onSurfaceVariantSummary)
                TextButton(text = stringResource(R.string.kpm_install_mode_embed), onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                    actions.onConfirmInstall(true)
                },
                    enabled = !state.isBusy, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.textButtonColorsPrimary())
                if (state.isBusy) LinearProgressIndicator(Modifier.fillMaxWidth())
                TextButton(text = stringResource(R.string.cancel), onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                    actions.onDismissInstallDialog()
                },
                    enabled = !state.isBusy, modifier = Modifier.fillMaxWidth())
            }
        }
    )
    KpmMiuixControlDialog(state.inputDialogState, state.isBusy, actions)
}
