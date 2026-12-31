package com.sukisu.ultra.ui.screen.install

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SdStorage
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.component.dialog.rememberConfirmDialog
import com.sukisu.ultra.ui.component.material.ExpressiveScaffold
import com.sukisu.ultra.ui.component.material.IconTile
import com.sukisu.ultra.ui.component.material.LargeFlexibleTopAppBar
import com.sukisu.ultra.ui.component.material.SegmentedCheckboxItem
import com.sukisu.ultra.ui.component.material.SegmentedColumn
import com.sukisu.ultra.ui.component.material.SegmentedDropdownItem
import com.sukisu.ultra.ui.component.material.SegmentedItemContainer
import com.sukisu.ultra.ui.component.material.SegmentedListItem
import com.sukisu.ultra.ui.component.material.SegmentedTextField
import com.sukisu.ultra.ui.component.material.SnackBarHost
import com.sukisu.ultra.ui.component.material.TonalCard
import com.sukisu.ultra.ui.component.material.TopBarBackButton
import com.sukisu.ultra.ui.component.material.dangerOutlinedBorder
import com.sukisu.ultra.ui.component.material.dangerOutlinedButtonColors
import com.sukisu.ultra.ui.component.material.expressiveTopAppBarColors
import com.sukisu.ultra.ui.component.miuix.AppFloatingTextField
import com.sukisu.ultra.ui.kernelFlash.KpmPatchOption
import com.sukisu.ultra.ui.util.CustomTextKey
import com.sukisu.ultra.ui.util.LkmSelection
import com.sukisu.ultra.ui.util.customText
import com.sukisu.ultra.ui.util.stableNavigationBars
import com.sukisu.ultra.ui.util.stableSafeDrawing
import com.sukisu.ultra.ui.util.stableSafeDrawingPadding

/**
 * @author weishu
 * @date 2024/3/12.
 */
@Composable
internal fun InstallScreenMaterial(
    uiState: InstallUiState,
    actions: InstallScreenActions,
    snackBarHost: SnackbarHostState,
) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current

    val handleMethodClick = rememberInstallMethodClickHandler(
        onSelected = actions.onSelectMethod,
        onDownloadFile = actions.onDownloadFile,
        onSelectBootImage = actions.onSelectBootImage,
    )

    LaunchedEffect(Unit) {
        scrollBehavior.state.heightOffset = scrollBehavior.state.heightOffsetLimit
    }

    val statusText = when {
        !uiState.isGkiDevice -> stringResource(R.string.install_device_status_non_gki)
        uiState.isAbDevice && uiState.currentSlotSuffix.isNotBlank() -> stringResource(
            R.string.install_device_status_gki,
            uiState.currentKmi.ifBlank { "—" },
            uiState.currentSlotSuffix,
        )
        else -> stringResource(
            R.string.install_device_status_gki_no_slot,
            uiState.currentKmi.ifBlank { "—" },
        )
    }

    ExpressiveScaffold(
        topBar = {
            TopBar(
                onBack = actions.onBack,
                onOpenGuide = actions.onOpenGuide,
                scrollBehavior = scrollBehavior,
            )
        },
        bottomBar = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    // 底部导航栏 + 输入法：内容区只保留了上方和水平 insets，
                    // 吸底按钮栏要自己补底部留白；union 避免键盘弹起时重复叠加导航栏高度。
                    .padding(
                        start = 16.dp,
                        end = 16.dp,
                        top = 12.dp,
                        bottom = 12.dp + WindowInsets.stableNavigationBars.union(WindowInsets.ime)
                            .asPaddingValues().calculateBottomPadding(),
                    ),
            ) {
                Button(
                    modifier = Modifier.fillMaxWidth(),
                    enabled = uiState.canInstall,
                    onClick = actions.onNext,
                ) { Text(stringResource(R.string.install_next)) }
            }
        },
        snackbarHost = { SnackBarHost(hostState = snackBarHost, modifier = Modifier.stableSafeDrawingPadding()) },
        contentWindowInsets = WindowInsets.stableSafeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxHeight()
                .nestedScroll(scrollBehavior.nestedScrollConnection)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(13.dp),
        ) {
            // 设备状态
            TonalCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
            ) {
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                )
            }

            // 主卡片：直接安装（推荐），默认不预选
            uiState.installMethodOptions.firstOrNull { it is InstallMethod.DirectInstall }?.let { directOption ->
                InstallMethodCard(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    title = stringResource(R.string.direct_install),
                    summary = directOption.summary,
                    selected = uiState.installMethod is InstallMethod.DirectInstall,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                        handleMethodClick(directOption)
                    },
                )
            }

            // 安装参数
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
            val showPartition = uiState.isGkiDevice && uiState.canSelectPartition && partitionItems.isNotEmpty()
            if (showPartition || uiState.canForceBackup) {
                SegmentedColumn(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    content = buildList {
                        if (showPartition) add {
                            SegmentedDropdownItem(
                                items = partitionItems,
                                selectedIndex = partitionIndex,
                                title = if (isDownload) {
                                    stringResource(R.string.install_select_partition)
                                } else {
                                    "${stringResource(R.string.install_select_partition)} (${uiState.slotSuffix})"
                                },
                                onItemSelected = actions.onSelectPartition,
                                icon = Icons.Filled.Edit,
                            )
                        }
                        if (uiState.canForceBackup) add {
                            SegmentedCheckboxItem(
                                title = stringResource(R.string.install_force_backup),
                                summary = stringResource(R.string.install_force_backup_summary),
                                onCheckedChange = actions.onSelectForceBackup,
                                checked = uiState.forceBackup,
                            )
                        }
                    },
                )
            }

            // 其他安装方式（默认折叠；无直接安装时平铺为静态列表）
            if (uiState.otherMethodsCount > 0) {
                val forceOtherMethodsExpanded = uiState.rootProbeDone && !uiState.hasDirectInstallOption
                val selectedOtherTitle = when {
                    uiState.installMethod != null && uiState.installMethod !is InstallMethod.DirectInstall -> {
                        val method = uiState.installMethod
                        if (method != null) stringResource(installMethodTitleRes(method)) else null
                    }
                    uiState.kpmOnlySelected && uiState.installMethod == null ->
                        stringResource(R.string.install_method_kpm_only_title)
                    else -> null
                }
                val headerSummary = selectedOtherTitle?.let {
                    stringResource(R.string.install_other_methods_selected, it)
                } ?: stringResource(R.string.install_other_methods_count, uiState.otherMethodsCount)
                SegmentedColumn(
                    modifier = Modifier.padding(horizontal = 16.dp),
                ) {
                    item {
                        if (forceOtherMethodsExpanded) {
                            SegmentedListItem(
                                headlineContent = { Text(stringResource(R.string.install_other_methods_title)) },
                                supportingContent = { Text(headerSummary) },
                            )
                        } else {
                            SegmentedListItem(
                                headlineContent = { Text(stringResource(R.string.install_other_methods_title)) },
                                supportingContent = { Text(headerSummary) },
                                trailingContent = {
                                    Icon(
                                        imageVector = if (uiState.otherMethodsExpanded) {
                                            Icons.Filled.ExpandLess
                                        } else {
                                            Icons.Filled.ExpandMore
                                        },
                                        contentDescription = stringResource(R.string.expand),
                                    )
                                },
                                onClick = actions.onToggleOtherMethods,
                            )
                        }
                    }
                }
                val expanded = uiState.otherMethodsExpanded || forceOtherMethodsExpanded
                if (expanded) {
                    Column(
                        modifier = Modifier.selectableGroup(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        uiState.otherMethodOptions.forEach { option ->
                            val selected = uiState.installMethod?.let { option::class == it::class } ?: false
                            InstallMethodCard(
                                modifier = Modifier.padding(horizontal = 16.dp),
                                title = stringResource(installMethodTitleRes(option)),
                                summary = option.summary,
                                selected = selected,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                    handleMethodClick(option)
                                },
                            )
                        }
                        if (uiState.canSelectKpmOnly) {
                            InstallMethodCard(
                                modifier = Modifier.padding(horizontal = 16.dp),
                                title = stringResource(R.string.install_method_kpm_only_title),
                                summary = stringResource(R.string.install_method_kpm_only_summary),
                                selected = uiState.kpmOnlySelected && uiState.installMethod == null,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                    actions.onSelectKpmOnly()
                                },
                            )
                        }
                        (uiState.installMethod as? InstallMethod.HorizonKernel)?.let { method ->
                            if (uiState.isAbDevice && method.slot != null) {
                                SegmentedColumn(
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                ) {
                                    item {
                                        SegmentedListItem(
                                            onClick = { actions.onReopenSlotDialog(method) },
                                            leadingContent = { IconTile(Icons.Filled.SdStorage, null) },
                                            headlineContent = {
                                                Text(
                                                    stringResource(
                                                        id = R.string.selected_slot,
                                                        if (method.slot == "a") stringResource(id = R.string.slot_a)
                                                        else stringResource(id = R.string.slot_b)
                                                    )
                                                )
                                            },
                                            trailingContent = {
                                                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // KPM 设置（进阶，默认折叠）
            if (uiState.canPatchKpm) {
                val kpmStateSummary = stringResource(
                    when {
                        uiState.kpmKernelModuleEnabled -> R.string.install_kpm_state_module
                        uiState.kpmPatchOption == KpmPatchOption.PATCH_KPM -> R.string.install_kpm_state_patch
                        uiState.kpmPatchOption == KpmPatchOption.UNDO_PATCH_KPM -> R.string.install_kpm_state_undo
                        else -> R.string.install_kpm_state_none
                    }
                )
                SegmentedColumn(
                    modifier = Modifier.padding(horizontal = 16.dp),
                ) {
                    item {
                        SegmentedListItem(
                            headlineContent = { Text(stringResource(R.string.install_kpm_section_title)) },
                            supportingContent = { Text(kpmStateSummary) },
                            trailingContent = {
                                Icon(
                                    imageVector = if (uiState.kpmExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                    contentDescription = stringResource(R.string.expand),
                                )
                            },
                            onClick = actions.onToggleKpm,
                        )
                    }
                    item(visible = uiState.kpmExpanded && (!uiState.rootAvailable || !uiState.kpmKernelModuleEnabled)) {
                        SegmentedDropdownItem(
                            title = stringResource(R.string.install_kpm_operation),
                            summary = stringResource(R.string.install_kpm_summary),
                            items = listOf(
                                stringResource(R.string.kpm_follow_kernel_file),
                                stringResource(R.string.enable_kpm_patch),
                                stringResource(R.string.enable_kpm_undo_patch),
                            ),
                            selectedIndex = KpmPatchOption.entries.indexOf(uiState.kpmPatchOption),
                            onItemSelected = { actions.onKpmOptionChange(KpmPatchOption.entries[it]) },
                        )
                    }
                    item(visible = uiState.kpmExpanded && uiState.rootAvailable && uiState.kpmKernelModuleAvailable) {
                        SegmentedCheckboxItem(
                            title = stringResource(R.string.install_kpm_kernel_module),
                            summary = stringResource(R.string.install_kpm_kernel_module_summary),
                            checked = uiState.kpmKernelModuleEnabled,
                            onCheckedChange = actions.onToggleKpmKernelModule,
                        )
                    }
                    item(
                        visible = uiState.kpmExpanded && uiState.rootAvailable &&
                            uiState.kpmKernelModuleAvailable && uiState.kpmKernelModuleEnabled,
                    ) {
                        val custom = uiState.kpmKernelModuleUri
                        val summary = when {
                            custom != null -> custom.lastPathSegment.orEmpty()
                            uiState.kpmBundledModuleAvailable ->
                                stringResource(R.string.install_kpm_module_bundled, "kpm-${uiState.currentKmi}.ko")
                            else -> stringResource(R.string.install_kpm_module_bundled_missing)
                        }
                        SegmentedListItem(
                            headlineContent = { Text(stringResource(R.string.install_kpm_module_custom)) },
                            supportingContent = { Text(summary) },
                            onClick = actions.onSelectKpmKernelModule,
                            trailingContent = {
                                if (custom != null) {
                                    IconButton(onClick = actions.onClearKpmKernelModule) {
                                        Icon(Icons.Filled.Close, stringResource(R.string.install_kpm_module_clear))
                                    }
                                }
                            },
                        )
                    }
                    // 测试加载 / 移除加载只在「作为内核模块安装」打开时显示
                    item(
                        visible = uiState.kpmExpanded && uiState.rootAvailable &&
                            uiState.kpmKernelModuleAvailable && uiState.kpmKernelModuleEnabled,
                    ) {
                        KpmModuleActionCard(
                            onTestLoad = actions.onTestKpmKernelModule,
                            onRemoveLoad = actions.onRemoveKpmKernelModule,
                        )
                    }
                    item(visible = uiState.kpmExpanded && uiState.rootAvailable && uiState.canSelectKpmBoot) {
                        SegmentedListItem(
                            headlineContent = { Text(stringResource(R.string.install_kpm_manual)) },
                            supportingContent = {
                                Text(
                                    uiState.kpmBootUri?.lastPathSegment ?: stringResource(
                                        if (uiState.installMethod == null) R.string.install_kpm_auto_current_boot
                                        else R.string.install_kpm_auto
                                    )
                                )
                            },
                            trailingContent = {
                                Icon(
                                    imageVector = if (uiState.kpmBootExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                    contentDescription = stringResource(R.string.expand),
                                )
                            },
                            onClick = actions.onToggleKpmBoot,
                        )
                    }
                    item(visible = uiState.kpmExpanded && uiState.rootAvailable && uiState.canSelectKpmBoot && uiState.kpmBootExpanded) {
                        SegmentedListItem(
                            headlineContent = { Text(stringResource(R.string.select_file)) },
                            supportingContent = { uiState.kpmBootUri?.let { Text(it.lastPathSegment.orEmpty()) } },
                            onClick = actions.onPatchKpmFile,
                            trailingContent = {
                                if (uiState.kpmBootUri != null) {
                                    IconButton(onClick = actions.onClearKpmBoot) {
                                        Icon(Icons.Filled.Close, stringResource(R.string.install_kpm_clear))
                                    }
                                }
                            },
                        )
                    }
                }
            }

            // 高级选项（默认折叠）
            SegmentedColumn(
                modifier = Modifier.padding(horizontal = 16.dp),
            ) {
                item {
                    SegmentedListItem(
                        headlineContent = { Text(stringResource(R.string.advanced_options)) },
                        trailingContent = {
                            Icon(
                                imageVector = if (uiState.advancedOptionsShown) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                contentDescription = stringResource(R.string.expand),
                            )
                        },
                        onClick = actions.onAdvancedOptionsClicked,
                    )
                }
                item(
                    visible = uiState.advancedOptionsShown &&
                        uiState.isGkiDevice && uiState.installMethod !is InstallMethod.HorizonKernel,
                ) {
                    SegmentedListItem(
                        leadingContent = {
                            IconTile(Icons.AutoMirrored.Filled.DriveFileMove, null)
                        },
                        headlineContent = {
                            Text(stringResource(R.string.install_upload_lkm_file))
                        },
                        supportingContent = {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                val kmi = uiState.currentKmi
                                if (kmi.isNotBlank()) {
                                    Text(
                                        text = stringResource(R.string.install_lkm_kmi_badge, kmi),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier
                                            .background(
                                                color = MaterialTheme.colorScheme.secondaryContainer,
                                                shape = RoundedCornerShape(50),
                                            )
                                            .padding(horizontal = 8.dp, vertical = 3.dp),
                                    )
                                }
                                (uiState.lkmSelection as? LkmSelection.LkmUri)?.let {
                                    Text(
                                        stringResource(
                                            R.string.selected_lkm,
                                            displayNameOf(context, it.uri) ?: "(file)"
                                        )
                                    )
                                }
                            }
                        },
                        trailingContent = {
                            if (uiState.lkmSelection is LkmSelection.LkmUri) {
                                IconButton(onClick = actions.onClearLkm) {
                                    Icon(
                                        Icons.Filled.Close,
                                        contentDescription = stringResource(android.R.string.cancel),
                                    )
                                }
                            } else {
                                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
                            }
                        },
                        onClick = actions.onUploadLkm,
                    )
                }
                item(visible = uiState.advancedOptionsShown) {
                    SegmentedCheckboxItem(
                        title = stringResource(id = R.string.allow_shell),
                        summary = stringResource(id = R.string.allow_shell_summary),
                        checked = uiState.allowShell,
                        onCheckedChange = actions.onSelectAllowShell,
                    )
                }
                item(visible = uiState.advancedOptionsShown) {
                    SegmentedCheckboxItem(
                        title = stringResource(id = R.string.enable_adb),
                        summary = stringResource(id = R.string.enable_adb_summary),
                        checked = uiState.enableAdb,
                        onCheckedChange = actions.onSelectEnableAdb,
                    )
                }
                item(visible = uiState.advancedOptionsShown) {
                    SegmentedCheckboxItem(
                        title = stringResource(id = R.string.install_block_modules),
                        summary = stringResource(id = R.string.install_block_modules_warning),
                        checked = uiState.blockModulesEnabled,
                        onCheckedChange = actions.onSelectBlockModules,
                    )
                }
                item(visible = uiState.advancedOptionsShown && uiState.blockModulesEnabled) {
                    AppFloatingTextField(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        value = uiState.blockModules,
                        onValueChange = actions.onBlockModulesChange,
                        label = stringResource(id = R.string.install_block_modules_list),
                        supportingText = {
                            Text(
                                stringResource(
                                    if (uiState.blockModulesValid) {
                                        R.string.install_block_modules_summary
                                    } else {
                                        R.string.install_block_modules_invalid
                                    }
                                )
                            )
                        },
                        isError = !uiState.blockModulesValid,
                        singleLine = true,
                    )
                }
                item(visible = uiState.advancedOptionsShown) {
                    SegmentedCheckboxItem(
                        title = stringResource(id = R.string.kernel_spoof),
                        summary = stringResource(id = R.string.kernel_spoof_summary),
                        checked = uiState.spoofEnabled,
                        onCheckedChange = actions.onSpoofEnabledChange,
                    )
                }
                item(visible = uiState.advancedOptionsShown && uiState.spoofEnabled) {
                    SegmentedTextField(
                        value = uiState.spoofRelease,
                        onValueChange = actions.onSpoofReleaseChange,
                        label = stringResource(R.string.kernel_spoof_release),
                        singleLine = true,
                    )
                }
                item(visible = uiState.advancedOptionsShown && uiState.spoofEnabled) {
                    SegmentedTextField(
                        value = uiState.spoofVersion,
                        onValueChange = actions.onSpoofVersionChange,
                        label = stringResource(R.string.kernel_spoof_version),
                        singleLine = true,
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}

/**
 * 内核模块的动作单独放进一张分段卡片：分段列里裸摆一行按钮没有自己的底色，
 * 按钮会直接浮在页面背景上，这里让两组 M3 药丸按钮与卡片贴合。
 */
@Composable
private fun KpmModuleActionCard(
    onTestLoad: () -> Unit,
    onRemoveLoad: () -> Unit,
) {
    SegmentedItemContainer {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.install_kpm_module_actions_summary),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilledTonalButton(
                    onClick = onTestLoad,
                    modifier = Modifier.weight(1f),
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.size(8.dp))
                    Text(
                        text = stringResource(R.string.install_kpm_test_load),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                OutlinedButton(
                    onClick = onRemoveLoad,
                    modifier = Modifier.weight(1f),
                    shapes = ButtonDefaults.shapes(),
                    // 危险动作统一形态：透明底 + 红字 + 半透明红细边。
                    colors = dangerOutlinedButtonColors(),
                    border = dangerOutlinedBorder(),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Delete,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.size(8.dp))
                    Text(
                        text = stringResource(R.string.install_kpm_remove_load),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun InstallMethodCard(
    title: String,
    summary: String?,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val borderColor by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
        label = "install_method_border"
    )
    Surface(
        selected = selected,
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceBright,
        border = BorderStroke(2.dp, borderColor),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RadioButton(selected = selected, onClick = null)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
                if (!summary.isNullOrBlank()) {
                    Text(
                        text = summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun TopBar(
    onBack: () -> Unit = {},
    onOpenGuide: () -> Unit = {},
    scrollBehavior: TopAppBarScrollBehavior? = null
) {
    LargeFlexibleTopAppBar(
        title = { Text(customText(CustomTextKey.PAGE_INSTALL)) },
        navigationIcon = {
            TopBarBackButton(onClick = onBack)
        },
        actions = {
            IconButton(onClick = onOpenGuide) {
                Icon(
                    imageVector = Icons.Outlined.Info,
                    contentDescription = stringResource(R.string.install_guide_open),
                )
            }
        },
        colors = expressiveTopAppBarColors(),
        windowInsets = WindowInsets.stableSafeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
        scrollBehavior = scrollBehavior
    )
}
