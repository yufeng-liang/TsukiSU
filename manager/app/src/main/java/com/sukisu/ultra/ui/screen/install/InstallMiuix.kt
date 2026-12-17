package com.sukisu.ultra.ui.screen.install

import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter

import com.sukisu.ultra.ui.component.miuix.AppCard
import com.sukisu.ultra.ui.component.miuix.dangerTextButtonColorsMiuix
import com.sukisu.ultra.ui.component.miuix.AppScaffold
import com.sukisu.ultra.ui.kernelFlash.KpmPatchOption
import com.sukisu.ultra.ui.util.customText
import com.sukisu.ultra.ui.util.CustomTextKey

import com.sukisu.ultra.ui.component.RevealAnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.captionBar
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.SdStorage
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sukisu.ultra.R
import com.sukisu.ultra.getKernelVersion
import com.sukisu.ultra.ui.component.dialog.rememberConfirmDialog
import com.sukisu.ultra.ui.theme.LocalBackgroundImagePath
import com.sukisu.ultra.ui.theme.LocalEnableBlur
import com.sukisu.ultra.ui.theme.backgroundAwareColor
import com.sukisu.ultra.ui.util.BlurredBar
import com.sukisu.ultra.ui.util.LkmSelection
import com.sukisu.ultra.ui.util.rememberBlurBackdrop
import com.sukisu.ultra.ui.util.isAbDevice
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.basic.SnackbarHost
import top.yukonga.miuix.kmp.basic.SnackbarHostState
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import com.sukisu.ultra.ui.component.miuix.TopAppBar
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop

import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter






import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.CheckboxPreference
import com.sukisu.ultra.ui.component.miuix.GlassDropdownPreferenceOrFallback as OverlayDropdownPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme
import top.yukonga.miuix.kmp.utils.PressFeedbackType
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

/**
 * @author weishu
 * @date 2024/3/12.
 */
@Composable
internal fun InstallScreenMiuix(
    uiState: InstallUiState,
    actions: InstallScreenActions,
    snackbarHost: SnackbarHostState,
) {
    val enableBlur = LocalEnableBlur.current
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scrollBehavior = MiuixScrollBehavior()
    val backdrop = rememberBlurBackdrop(enableBlur)
    val blurActive = backdrop != null
    val hasCustomBackground = LocalBackgroundImagePath.current.isNotEmpty()
    val barColor = if (blurActive || hasCustomBackground) Color.Transparent else colorScheme.surface
    val isAbDevice by produceState(initialValue = false) {
        value = isAbDevice()
    }
    val isGkiDevice by produceState(initialValue = false) {
        value = getKernelVersion().isGKI()
    }

    AppScaffold(
        topBar = {
            TopBar(
                onBack = actions.onBack,
                scrollBehavior = scrollBehavior,
                backdrop = backdrop,
                barColor = barColor,
            )
        },
        popupHost = { },
        snackbarHost = {
            SnackbarHost(
                state = snackbarHost,
                modifier = Modifier.padding(bottom = 20.dp),
            )
        },
        contentWindowInsets = WindowInsets.systemBars.add(WindowInsets.displayCutout).only(WindowInsetsSides.Horizontal)
    ) { innerPadding ->
        Box(modifier = if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxHeight()
                    .scrollEndHaptic()
                    .overScrollVertical()
                    .nestedScroll(scrollBehavior.nestedScrollConnection)
                    .padding(top = 12.dp)
                    .padding(horizontal = 16.dp),
                contentPadding = innerPadding,
                overscrollEffect = null,
            ) {
                item {
                    AppCard(
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        SelectInstallMethod(
                            state = uiState,
                            onSelected = actions.onSelectMethod,
                            onDownloadFile = actions.onDownloadFile,
                            onSelectBootImage = actions.onSelectBootImage,
                        )
                    }
                }
                item {
                    RevealAnimatedVisibility(
                        visible = isGkiDevice && uiState.canSelectPartition,
                        enter = expandVertically(),
                        exit = shrinkVertically()
                    ) {
                        val isDownload = uiState.installMethod is InstallMethod.DownloadFile
                        val partitionItems = if (isDownload) {
                            uiState.remoteDisplayPartitions
                        } else {
                            uiState.displayPartitions
                        }
                        val partitionIndex = if (isDownload) {
                            uiState.remotePartitionSelectionIndex
                        } else {
                            uiState.partitionSelectionIndex
                        }
                        AppCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 12.dp),
                        ) {
                            OverlayDropdownPreference(
                                backdropOverride = backdrop,
                                items = partitionItems,
                                selectedIndex = partitionIndex,
                                title = if (isDownload) {
                                    stringResource(R.string.install_select_partition)
                                } else {
                                    "${stringResource(R.string.install_select_partition)} (${uiState.slotSuffix})"
                                },
                                onSelectedIndexChange = actions.onSelectPartition,
                                startAction = {
                                    Icon(
                                        rememberSymbolPainter(MiuixIcons.Symbol.ConvertFile),
                                        tint = colorScheme.onSurface,
                                        modifier = Modifier.padding(end = 12.dp),
                                        contentDescription = null
                                    )
                                }
                            )
                        }
                    }
                }
                item {
                    RevealAnimatedVisibility(
                        visible = uiState.canForceBackup,
                        enter = expandVertically(),
                        exit = shrinkVertically()
                    ) {
                        AppCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 12.dp),
                        ) {
                            CheckboxPreference(
                                title = stringResource(id = R.string.install_force_backup),
                                checked = uiState.forceBackup,
                                summary = stringResource(id = R.string.install_force_backup_summary),
                                onCheckedChange = actions.onSelectForceBackup
                            )
                        }
                    }
                }
                item {
                    // LKM 上传（仅 GKI）
                    if (isGkiDevice && uiState.installMethod !is InstallMethod.HorizonKernel) {
                        AppCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 12.dp),
                        ) {
                            val lkmKmi = uiState.currentKmi
                            BasicComponent(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                    actions.onUploadLkm()
                                },
                                startAction = {
                                    Icon(
                                        rememberSymbolPainter(MiuixIcons.Symbol.MoveFile),
                                        tint = colorScheme.onSurface,
                                        modifier = Modifier.padding(end = 12.dp),
                                        contentDescription = null
                                    )
                                },
                                endActions = {
                                    if (uiState.lkmSelection is LkmSelection.LkmUri) {
                                        IconButton(onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                            actions.onClearLkm()
                                        }) {
                                            Icon(
                                                imageVector = Icons.Rounded.Close,
                                                modifier = Modifier.size(16.dp),
                                                contentDescription = stringResource(android.R.string.cancel),
                                                tint = colorScheme.onSurfaceVariantActions
                                            )
                                        }
                                    } else {
                                        val layoutDirection = LocalLayoutDirection.current
                                        Icon(
                                            modifier = Modifier
                                                .size(width = 10.dp, height = 16.dp)
                                                .graphicsLayer {
                                                    scaleX =
                                                        if (layoutDirection == LayoutDirection.Rtl) -1f else 1f
                                                }
                                                .align(Alignment.CenterVertically),
                                            painter = rememberSymbolPainter(MiuixIcons.Symbol.ChevronForward),
                                            contentDescription = null,
                                            tint = colorScheme.onSurfaceVariantActions,
                                        )
                                    }
                                }
                            ) {
                                Text(
                                    text = stringResource(R.string.install_upload_lkm_file),
                                    style = MiuixTheme.textStyles.main,
                                    fontWeight = FontWeight.Medium,
                                    color = colorScheme.onSurface,
                                )
                                if (lkmKmi.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = stringResource(R.string.install_lkm_kmi_badge, lkmKmi),
                                        style = MiuixTheme.textStyles.footnote1,
                                        fontWeight = FontWeight.Medium,
                                        color = colorScheme.onPrimaryContainer,
                                        modifier = Modifier
                                            .background(
                                                color = colorScheme.primaryContainer,
                                                shape = RoundedCornerShape(50)
                                            )
                                            .padding(horizontal = 8.dp, vertical = 3.dp),
                                    )
                                }
                                (uiState.lkmSelection as? LkmSelection.LkmUri)?.let {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = stringResource(
                                            R.string.selected_lkm,
                                            displayNameOf(context, it.uri) ?: "(file)"
                                        ),
                                        style = MiuixTheme.textStyles.footnote1,
                                        color = colorScheme.onSurfaceVariantSummary,
                                    )
                                }
                            }
                        }
                    }
                }
                item {
                    if (uiState.canPatchKpm) {
                        AppCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 12.dp),
                        ) {
                            RevealAnimatedVisibility(
                                visible = !uiState.rootAvailable || !uiState.kpmKernelModuleEnabled,
                                enter = expandVertically() + fadeIn(),
                                exit = shrinkVertically() + fadeOut(),
                            ) {
                                OverlayDropdownPreference(
                                    backdropOverride = backdrop,
                                    title = stringResource(R.string.install_kpm_operation),
                                    summary = stringResource(R.string.install_kpm_summary),
                                    items = listOf(stringResource(R.string.kpm_follow_kernel_file), stringResource(R.string.enable_kpm_patch), stringResource(R.string.enable_kpm_undo_patch)),
                                    selectedIndex = KpmPatchOption.entries.indexOf(uiState.kpmPatchOption),
                                    onSelectedIndexChange = { actions.onKpmOptionChange(KpmPatchOption.entries[it]) },
                                )
                            }
                            RevealAnimatedVisibility(
                                visible = uiState.rootAvailable && uiState.kpmKernelModuleAvailable,
                                enter = expandVertically() + fadeIn(),
                                exit = shrinkVertically() + fadeOut(),
                            ) {
                                CheckboxPreference(
                                    title = stringResource(R.string.install_kpm_kernel_module),
                                    summary = stringResource(R.string.install_kpm_kernel_module_summary),
                                    checked = uiState.kpmKernelModuleEnabled,
                                    onCheckedChange = actions.onToggleKpmKernelModule,
                                )
                            }
                            RevealAnimatedVisibility(
                                visible = uiState.rootAvailable && uiState.kpmKernelModuleAvailable &&
                                    uiState.kpmKernelModuleEnabled,
                                enter = expandVertically() + fadeIn(),
                                exit = shrinkVertically() + fadeOut(),
                            ) {
                                Column {
                                    val custom = uiState.kpmKernelModuleUri
                                    val summary = when {
                                        custom != null -> custom.lastPathSegment.orEmpty()
                                        uiState.kpmBundledModuleAvailable ->
                                            stringResource(R.string.install_kpm_module_bundled, "kpm-${uiState.currentKmi}.ko")
                                        else -> stringResource(R.string.install_kpm_module_bundled_missing)
                                    }
                                    BasicComponent(
                                        title = stringResource(R.string.install_kpm_module_custom),
                                        summary = summary,
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                            actions.onSelectKpmKernelModule()
                                        },
                                        endActions = {
                                            if (custom != null) {
                                                IconButton(onClick = {
                                                    haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                                    actions.onClearKpmKernelModule()
                                                }) {
                                                    Icon(rememberSymbolPainter(MiuixIcons.Symbol.Clear), stringResource(R.string.install_kpm_module_clear))
                                                }
                                            }
                                        },
                                    )
                                }
                            }
                            if (uiState.rootAvailable && uiState.kpmKernelModuleAvailable) {
                                KpmModuleActionsMiuix(
                                    onTestLoad = actions.onTestKpmKernelModule,
                                    onRemoveLoad = actions.onRemoveKpmKernelModule,
                                )
                            }
                            RevealAnimatedVisibility(visible = uiState.rootAvailable && uiState.canSelectKpmBoot) {
                                Column {
                                    BasicComponent(
                                        title = stringResource(R.string.install_kpm_manual),
                                        summary = uiState.kpmBootUri?.lastPathSegment
                                            ?: stringResource(
                                                if (uiState.installMethod == null) R.string.install_kpm_auto_current_boot
                                                else R.string.install_kpm_auto
                                            ),
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                            actions.onToggleKpmBoot()
                                        },
                                        endActions = {
                                            Icon(
                                                rememberSymbolPainter(if (uiState.kpmBootExpanded) MiuixIcons.Symbol.CollapseList else MiuixIcons.Symbol.ExpandList),
                                                contentDescription = stringResource(R.string.expand),
                                                modifier = Modifier.size(16.dp),
                                            )
                                        },
                                    )
                                    RevealAnimatedVisibility(visible = uiState.kpmBootExpanded) {
                                        Column {
                                            BasicComponent(
                                                title = stringResource(R.string.select_file),
                                                summary = uiState.kpmBootUri?.lastPathSegment,
                                                onClick = {
                                                    haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                                    actions.onPatchKpmFile()
                                                },
                                            )
                                            if (uiState.kpmBootUri != null) {
                                                BasicComponent(
                                                    title = stringResource(R.string.install_kpm_clear),
                                                    onClick = {
                                                        haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                                        actions.onClearKpmBoot()
                                                    },
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                item {
                    AppCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp),
                    ) {
                        BasicComponent(
                            title = stringResource(id = R.string.advanced_options),
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                actions.onAdvancedOptionsClicked()
                            },
                            endActions = {
                                Icon(
                                    rememberSymbolPainter(if (uiState.advancedOptionsShown) MiuixIcons.Symbol.CollapseList else MiuixIcons.Symbol.ExpandList),
                                    modifier = Modifier.size(16.dp),
                                    tint = colorScheme.onSurfaceVariantActions,
                                    contentDescription = stringResource(R.string.expand),
                                )
                            }
                        )
                        RevealAnimatedVisibility(
                            visible = uiState.advancedOptionsShown,
                            enter = expandVertically() + fadeIn(),
                            exit = shrinkVertically() + fadeOut()
                        ) {
                            Column {
                                CheckboxPreference(
                                    title = stringResource(id = R.string.allow_shell),
                                    checked = uiState.allowShell,
                                    summary = stringResource(id = R.string.allow_shell_summary),
                                    onCheckedChange = actions.onSelectAllowShell
                                )
                                CheckboxPreference(
                                    title = stringResource(id = R.string.enable_adb),
                                    checked = uiState.enableAdb,
                                    summary = stringResource(id = R.string.enable_adb_summary),
                                    onCheckedChange = actions.onSelectEnableAdb
                                )
                                CheckboxPreference(
                                    title = stringResource(id = R.string.install_block_modules),
                                    checked = uiState.blockModulesEnabled,
                                    summary = stringResource(id = R.string.install_block_modules_warning),
                                    onCheckedChange = actions.onSelectBlockModules
                                )
                                if (uiState.blockModulesEnabled) {
                                    TextField(
                                        value = uiState.blockModules,
                                        onValueChange = actions.onBlockModulesChange,
                                        label = stringResource(id = R.string.install_block_modules_list),
                                        useLabelAsPlaceholder = true,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 8.dp),
                                        singleLine = true
                                    )
                                    Text(
                                        text = stringResource(
                                            if (uiState.blockModulesValid) {
                                                R.string.install_block_modules_summary
                                            } else {
                                                R.string.install_block_modules_invalid
                                            }
                                        ),
                                        style = MiuixTheme.textStyles.footnote1,
                                        color = if (uiState.blockModulesValid) {
                                            colorScheme.onSurfaceVariantSummary
                                        } else {
                                            colorScheme.error
                                        },
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                                    )
                                }
                                CheckboxPreference(
                                    title = stringResource(id = R.string.kernel_spoof),
                                    checked = uiState.spoofEnabled,
                                    summary = stringResource(id = R.string.kernel_spoof_summary),
                                    onCheckedChange = actions.onSpoofEnabledChange
                                )
                                RevealAnimatedVisibility(
                                    visible = uiState.spoofEnabled,
                                    enter = expandVertically() + fadeIn(),
                                    exit = shrinkVertically() + fadeOut()
                                ) {
                                    Column {
                                        TextField(
                                            value = uiState.spoofRelease,
                                            onValueChange = actions.onSpoofReleaseChange,
                                            label = stringResource(R.string.kernel_spoof_release),
                                            useLabelAsPlaceholder = true,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp, vertical = 8.dp),
                                            singleLine = true
                                        )
                                        TextField(
                                            value = uiState.spoofVersion,
                                            onValueChange = actions.onSpoofVersionChange,
                                            label = stringResource(R.string.kernel_spoof_version),
                                            useLabelAsPlaceholder = true,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp, vertical = 8.dp),
                                            singleLine = true
                                        )
                                    }
                                }
                            }
                        }
                    }

                }
                item {
                    // AnyKernel3 刷写
                    (uiState.installMethod as? InstallMethod.HorizonKernel)?.let { method ->
                        if (isAbDevice && method.slot != null) {
                            AppCard(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 12.dp),
                            ) {
                                ArrowPreference(
                                    title = stringResource(
                                        id = R.string.selected_slot,
                                        if (method.slot == "a") stringResource(id = R.string.slot_a)
                                        else stringResource(id = R.string.slot_b)
                                    ),
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                        actions.onReopenSlotDialog(method)
                                    },
                                    startAction = {
                                        Icon(
                                            Icons.Rounded.SdStorage,
                                            tint = colorScheme.primary,
                                            modifier = Modifier.padding(end = 16.dp),
                                            contentDescription = null
                                        )
                                    }
                                )
                            }
                        }
                    }
                }
                item {
                    TextButton(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 12.dp),
                            text = stringResource(id = R.string.install_next),
                            enabled = uiState.canInstall,
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                actions.onNext()
                            }
                        )
                }
                item {
                    Spacer(
                        Modifier.height(
                            WindowInsets.navigationBars.asPaddingValues()
                                .calculateBottomPadding() +
                                    WindowInsets.captionBar.asPaddingValues()
                                        .calculateBottomPadding() + 12.dp
                        )
                    )
                }
            }
        }
    }
}

/**
 * miuix 的 TextButton 自带独立底色，这里补一层内边距让两颗按钮与上方偏好项对齐，
 * 并给「移除」这类破坏性操作换上 error 容器色。
 */
@Composable
private fun KpmModuleActionsMiuix(
    onTestLoad: () -> Unit,
    onRemoveLoad: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = stringResource(R.string.install_kpm_module_actions_summary),
            style = MiuixTheme.textStyles.footnote2,
            color = colorScheme.onSurfaceVariantSummary,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TextButton(
                modifier = Modifier.weight(1f),
                text = stringResource(R.string.install_kpm_test_load),
                colors = ButtonDefaults.textButtonColorsPrimary(),
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                    onTestLoad()
                },
            )
            TextButton(
                modifier = Modifier.weight(1f),
                text = stringResource(R.string.install_kpm_remove_load),
                colors = dangerTextButtonColorsMiuix(),
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                    onRemoveLoad()
                },
            )
        }
    }
}

@Composable
private fun SelectInstallMethod(
    state: InstallUiState,
    onSelected: (InstallMethod) -> Unit,
    onDownloadFile: () -> Unit,
    onSelectBootImage: (InstallMethod) -> Unit,
) {
    val confirmDialog = rememberConfirmDialog(
        onConfirm = {
            onSelected(InstallMethod.DirectInstallToInactiveSlot)
        }
    )
    val dialogTitle = stringResource(id = android.R.string.dialog_alert_title)
    val dialogContent = stringResource(id = R.string.install_inactive_slot_warning)
    val haptic = LocalHapticFeedback.current

    val onClick = { option: InstallMethod ->
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        when (option) {
            is InstallMethod.SelectFile -> onSelectBootImage(option)
            is InstallMethod.HorizonKernel -> onSelectBootImage(option)
            is InstallMethod.DownloadFile -> onDownloadFile()
            is InstallMethod.DirectInstall -> onSelected(option)
            is InstallMethod.DirectInstallToInactiveSlot -> confirmDialog.showConfirm(dialogTitle, dialogContent)
        }
    }

    Column(
        modifier = Modifier.selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        state.installMethodOptions.forEach { option ->
            val selected = state.installMethod?.let { option::class == it::class } ?: false
            AppCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { role = Role.RadioButton; this.selected = selected },
                colors = CardDefaults.defaultColors(
                    color = if (selected) colorScheme.secondaryContainer else backgroundAwareColor(colorScheme.surfaceContainer)
                ),
                insideMargin = PaddingValues(0.dp),
                glassRim = false,
                onClick = { onClick(option) },
                pressFeedbackType = PressFeedbackType.Sink,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            width = 2.dp,
                            color = if (selected) colorScheme.primary else Color.Transparent,
                            shape = RoundedCornerShape(CardDefaults.CornerRadius),
                        )
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = stringResource(id = option.label),
                            style = MiuixTheme.textStyles.body1,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onSurface,
                        )
                        if (!option.summary.isNullOrBlank()) {
                            Text(
                                text = option.summary.orEmpty(),
                                style = MiuixTheme.textStyles.footnote1,
                                color = colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    }
                    if (selected) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircleOutline,
                            contentDescription = null,
                            tint = colorScheme.primary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TopBar(
    onBack: () -> Unit = {},
    scrollBehavior: ScrollBehavior,
    backdrop: LayerBackdrop?,
    barColor: Color,
) {
    val haptic = LocalHapticFeedback.current
    BlurredBar(backdrop) {
        TopAppBar(
            color = barColor,
            title = customText(CustomTextKey.PAGE_INSTALL),
            navigationIcon = {
                IconButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                        onBack()
                    }
                ) {
                    val layoutDirection = LocalLayoutDirection.current
                    Icon(
                        modifier = Modifier.graphicsLayer {
                            if (layoutDirection == LayoutDirection.Rtl) scaleX = -1f
                        },
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Back),
                        tint = colorScheme.onSurface,
                        contentDescription = null,
                    )
                }
            },
            scrollBehavior = scrollBehavior
        )
    }
}
