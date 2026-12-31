package com.sukisu.ultra.ui.screen.install

import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.SdStorage
import androidx.compose.runtime.Composable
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
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.component.RevealAnimatedVisibility
import com.sukisu.ultra.ui.component.miuix.AppCard
import com.sukisu.ultra.ui.component.miuix.AppFloatingTextField
import com.sukisu.ultra.ui.component.miuix.AppScaffold
import com.sukisu.ultra.ui.component.miuix.GlassBarSurface
import com.sukisu.ultra.ui.component.miuix.GlassDropdownPreferenceOrFallback as OverlayDropdownPreference
import com.sukisu.ultra.ui.component.miuix.MiuixBackButton
import com.sukisu.ultra.ui.component.miuix.TopAppBar
import com.sukisu.ultra.ui.component.miuix.TopBarIconButton
import com.sukisu.ultra.ui.component.miuix.dangerTextButtonColorsMiuix
import com.sukisu.ultra.ui.kernelFlash.KpmPatchOption
import com.sukisu.ultra.ui.theme.LocalBackgroundImagePath
import com.sukisu.ultra.ui.theme.LocalEnableBlur
import com.sukisu.ultra.ui.theme.backgroundAwareColor
import com.sukisu.ultra.ui.util.BlurredBar
import com.sukisu.ultra.ui.util.CustomTextKey
import com.sukisu.ultra.ui.util.customText
import com.sukisu.ultra.ui.util.LkmSelection
import com.sukisu.ultra.ui.util.rememberBlurBackdrop
import com.sukisu.ultra.ui.util.stableNavigationBars
import com.sukisu.ultra.ui.util.stableSystemBarsForVisualComponents
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.SnackbarHost
import top.yukonga.miuix.kmp.basic.SnackbarHostState
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.CheckboxPreference
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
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

    val handleMethodClick = rememberInstallMethodClickHandler(
        onSelected = actions.onSelectMethod,
        onDownloadFile = actions.onDownloadFile,
        onSelectBootImage = actions.onSelectBootImage,
    )

    // 没有「直接安装」时其他方式直接平铺；等 root 探测结束再强制展开，避免已 root 设备首帧闪跳。
    val forceOtherMethodsExpanded = uiState.rootProbeDone && !uiState.hasDirectInstallOption

    val selectedOtherTitle: String? = when {
        uiState.installMethod != null && uiState.installMethod !is InstallMethod.DirectInstall -> {
            val method = uiState.installMethod
            if (method != null) stringResource(installMethodTitleRes(method)) else null
        }
        uiState.kpmOnlySelected && uiState.installMethod == null ->
            stringResource(R.string.install_method_kpm_only_title)
        else -> null
    }

    AppScaffold(
        topBar = {
            TopBar(
                onBack = actions.onBack,
                onOpenGuide = actions.onOpenGuide,
                scrollBehavior = scrollBehavior,
                backdrop = backdrop,
                barColor = barColor,
            )
        },
        bottomBar = {
            GlassBarSurface(backdrop = backdrop) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        // 底部导航栏 + 输入法：内容区为了顶到系统栏下面只保留了水平 insets，
                        // 吸底按钮栏要自己补；union 避免键盘弹起时导航栏高度被重复叠加。
                        .padding(
                            start = 16.dp,
                            end = 16.dp,
                            top = 12.dp,
                            bottom = 12.dp + WindowInsets.stableNavigationBars.union(WindowInsets.ime)
                                .asPaddingValues().calculateBottomPadding(),
                        ),
                ) {
                    TextButton(
                        modifier = Modifier.fillMaxWidth(),
                        text = stringResource(id = R.string.install_next),
                        enabled = uiState.canInstall,
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                            actions.onNext()
                        },
                    )
                }
            }
        },
        popupHost = { },
        snackbarHost = {
            SnackbarHost(
                state = snackbarHost,
                modifier = Modifier.padding(bottom = 20.dp),
            )
        },
        contentWindowInsets = WindowInsets.stableSystemBarsForVisualComponents.only(WindowInsetsSides.Horizontal),
    ) { innerPadding ->
        Box(modifier = if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .scrollEndHaptic()
                    .overScrollVertical()
                    .nestedScroll(scrollBehavior.nestedScrollConnection),
                contentPadding = PaddingValues(
                    top = innerPadding.calculateTopPadding() + 12.dp,
                    bottom = innerPadding.calculateBottomPadding() + 12.dp,
                ),
                overscrollEffect = null,
            ) {
                item(key = "install-device-status") {
                    InstallDeviceInfoCardMiuix(
                        isGki = uiState.isGkiDevice,
                        kmi = uiState.currentKmi,
                        slot = if (uiState.isAbDevice) uiState.currentSlotSuffix else "",
                        supportingText = if (!uiState.isGkiDevice) {
                            stringResource(R.string.install_device_non_gki_support)
                        } else {
                            null
                        },
                        modifier = Modifier
                            .padding(horizontal = 12.dp)
                            .padding(bottom = 12.dp),
                    )
                }

                // 尚未获取 Root 时给出可执行的刷入指引
                if (uiState.rootProbeDone && !uiState.rootAvailable) {
                    item(key = "install-no-root") {
                        InstallNoRootNoticeMiuix(
                            isGki = uiState.isGkiDevice,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp)
                                .padding(bottom = 12.dp),
                        )
                    }
                }

                // 主卡片：直接安装（推荐），默认不预选
                uiState.installMethodOptions.firstOrNull { it is InstallMethod.DirectInstall }?.let { directOption ->
                    item(key = "install-direct") {
                        InstallMethodCardMiuix(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp)
                                .padding(bottom = 12.dp),
                            title = stringResource(R.string.direct_install),
                            summary = directOption.summary,
                            selected = uiState.installMethod is InstallMethod.DirectInstall,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                handleMethodClick(directOption)
                            },
                        )
                    }
                }

                // 安装参数：分区下拉 + 仅在「选择镜像文件并修补」时出现的强制备份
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
                    item(key = "install-params") {
                        AppCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp)
                                .padding(bottom = 12.dp),
                        ) {
                            if (showPartition) {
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
                                            contentDescription = null,
                                        )
                                    },
                                )
                            }
                            if (uiState.canForceBackup) {
                                CheckboxPreference(
                                    title = stringResource(id = R.string.install_force_backup),
                                    checked = uiState.forceBackup,
                                    summary = stringResource(id = R.string.install_force_backup_summary),
                                    onCheckedChange = actions.onSelectForceBackup,
                                )
                            }
                        }
                    }
                }

                // 其他安装方式（默认折叠；与展开内容同属一张分组卡片）
                if (uiState.otherMethodsCount > 0) {
                    item(key = "install-other") {
                        val headerSummary = selectedOtherTitle?.let {
                            stringResource(R.string.install_other_methods_selected, it)
                        } ?: stringResource(R.string.install_other_methods_count, uiState.otherMethodsCount)
                        AppCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp)
                                .padding(bottom = 12.dp),
                        ) {
                            Column {
                                if (forceOtherMethodsExpanded) {
                                    BasicComponent(
                                        title = stringResource(R.string.install_other_methods_title),
                                        summary = headerSummary,
                                    )
                                } else {
                                    BasicComponent(
                                        title = stringResource(R.string.install_other_methods_title),
                                        summary = headerSummary,
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                            actions.onToggleOtherMethods()
                                        },
                                        endActions = {
                                            Icon(
                                                rememberSymbolPainter(
                                                    if (uiState.otherMethodsExpanded) {
                                                        MiuixIcons.Symbol.CollapseList
                                                    } else {
                                                        MiuixIcons.Symbol.ExpandList
                                                    }
                                                ),
                                                modifier = Modifier.size(16.dp),
                                                tint = colorScheme.onSurfaceVariantActions,
                                                contentDescription = stringResource(R.string.expand),
                                            )
                                        },
                                    )
                                }
                                RevealAnimatedVisibility(
                                    visible = uiState.otherMethodsExpanded || forceOtherMethodsExpanded,
                                    enter = expandVertically() + fadeIn(),
                                    exit = shrinkVertically() + fadeOut(),
                                ) {
                                    Column(modifier = Modifier.selectableGroup()) {
                                        uiState.otherMethodOptions.forEach { option ->
                                            val selected = uiState.installMethod?.let { option::class == it::class } ?: false
                                            InstallMethodRowMiuix(
                                                title = stringResource(installMethodTitleRes(option)),
                                                summary = option.summary,
                                                selected = selected,
                                                onClick = {
                                                    handleMethodClick(option)
                                                },
                                            )
                                        }
                                        if (uiState.canSelectKpmOnly) {
                                            InstallMethodRowMiuix(
                                                title = stringResource(R.string.install_method_kpm_only_title),
                                                summary = stringResource(R.string.install_method_kpm_only_summary),
                                                selected = uiState.kpmOnlySelected && uiState.installMethod == null,
                                                onClick = actions.onSelectKpmOnly,
                                            )
                                        }
                                        (uiState.installMethod as? InstallMethod.HorizonKernel)?.let { method ->
                                            if (uiState.isAbDevice && method.slot != null) {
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
                                                            contentDescription = null,
                                                        )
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

                // KPM 设置（进阶，默认折叠）
                if (uiState.canPatchKpm && (uiState.rootAvailable || uiState.isGkiDevice)) {
                    item(key = "install-kpm") {
                        val kpmStateSummary = stringResource(
                            when {
                                uiState.kpmKernelModuleEnabled -> R.string.install_kpm_state_module
                                uiState.kpmPatchOption == KpmPatchOption.PATCH_KPM -> R.string.install_kpm_state_patch
                                uiState.kpmPatchOption == KpmPatchOption.UNDO_PATCH_KPM -> R.string.install_kpm_state_undo
                                else -> R.string.install_kpm_state_none
                            }
                        )
                        AppCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp)
                                .padding(bottom = 12.dp),
                        ) {
                            Column {
                                BasicComponent(
                                    title = stringResource(R.string.install_kpm_section_title),
                                    summary = kpmStateSummary,
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                        actions.onToggleKpm()
                                    },
                                    endActions = {
                                        Icon(
                                            rememberSymbolPainter(
                                                if (uiState.kpmExpanded) MiuixIcons.Symbol.CollapseList
                                                else MiuixIcons.Symbol.ExpandList
                                            ),
                                            modifier = Modifier.size(16.dp),
                                            tint = colorScheme.onSurfaceVariantActions,
                                            contentDescription = stringResource(R.string.expand),
                                        )
                                    },
                                )
                                RevealAnimatedVisibility(
                                    visible = uiState.kpmExpanded,
                                    enter = expandVertically() + fadeIn(),
                                    exit = shrinkVertically() + fadeOut(),
                                ) {
                                    Column {
                                        RevealAnimatedVisibility(
                                            visible = !uiState.rootAvailable || !uiState.kpmKernelModuleEnabled,
                                            enter = expandVertically() + fadeIn(),
                                            exit = shrinkVertically() + fadeOut(),
                                        ) {
                                            OverlayDropdownPreference(
                                                backdropOverride = backdrop,
                                                title = stringResource(R.string.install_kpm_operation),
                                                summary = stringResource(R.string.install_kpm_summary),
                                                items = listOf(
                                                    stringResource(R.string.kpm_follow_kernel_file),
                                                    stringResource(R.string.enable_kpm_patch),
                                                    stringResource(R.string.enable_kpm_undo_patch),
                                                ),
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
                                                                Icon(
                                                                    rememberSymbolPainter(MiuixIcons.Symbol.Clear),
                                                                    stringResource(R.string.install_kpm_module_clear),
                                                                )
                                                            }
                                                        }
                                                    },
                                                )
                                            }
                                        }
                                        // 测试加载 / 移除加载只在「作为内核模块安装」打开时显示
                                        RevealAnimatedVisibility(
                                            visible = uiState.rootAvailable && uiState.kpmKernelModuleAvailable &&
                                                uiState.kpmKernelModuleEnabled,
                                            enter = expandVertically() + fadeIn(),
                                            exit = shrinkVertically() + fadeOut(),
                                        ) {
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
                                                            rememberSymbolPainter(
                                                                if (uiState.kpmBootExpanded) MiuixIcons.Symbol.CollapseList
                                                                else MiuixIcons.Symbol.ExpandList
                                                            ),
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
                        }
                    }
                }

                // 高级选项（默认折叠）；非 GKI 且无 Root 时没有可执行的安装方式，不显示死入口
                if (uiState.isGkiDevice || uiState.rootAvailable || !uiState.rootProbeDone) {
                item(key = "install-advanced") {
                    AppCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp)
                            .padding(bottom = 12.dp),
                    ) {
                        Column {
                            BasicComponent(
                                title = stringResource(id = R.string.advanced_options),
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                    actions.onAdvancedOptionsClicked()
                                },
                                endActions = {
                                    Icon(
                                        rememberSymbolPainter(
                                            if (uiState.advancedOptionsShown) MiuixIcons.Symbol.CollapseList
                                            else MiuixIcons.Symbol.ExpandList
                                        ),
                                        modifier = Modifier.size(16.dp),
                                        tint = colorScheme.onSurfaceVariantActions,
                                        contentDescription = stringResource(R.string.expand),
                                    )
                                },
                            )
                            RevealAnimatedVisibility(
                                visible = uiState.advancedOptionsShown,
                                enter = expandVertically() + fadeIn(),
                                exit = shrinkVertically() + fadeOut(),
                            ) {
                                Column {
                                    // 本地 LKM 文件（仅 GKI 且非 AnyKernel3）
                                    if (uiState.isGkiDevice && uiState.installMethod !is InstallMethod.HorizonKernel) {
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
                                                    contentDescription = null,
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
                                                            tint = colorScheme.onSurfaceVariantActions,
                                                        )
                                                    }
                                                } else {
                                                    val layoutDirection = LocalLayoutDirection.current
                                                    Icon(
                                                        modifier = Modifier
                                                            .size(width = 10.dp, height = 16.dp)
                                                            .graphicsLayer {
                                                                scaleX = if (layoutDirection == LayoutDirection.Rtl) -1f else 1f
                                                            }
                                                            .align(Alignment.CenterVertically),
                                                        painter = rememberSymbolPainter(MiuixIcons.Symbol.ChevronForward),
                                                        contentDescription = null,
                                                        tint = colorScheme.onSurfaceVariantActions,
                                                    )
                                                }
                                            },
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
                                                            shape = RoundedCornerShape(50),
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
                                    CheckboxPreference(
                                        title = stringResource(id = R.string.allow_shell),
                                        checked = uiState.allowShell,
                                        summary = stringResource(id = R.string.allow_shell_summary),
                                        onCheckedChange = actions.onSelectAllowShell,
                                    )
                                    CheckboxPreference(
                                        title = stringResource(id = R.string.enable_adb),
                                        checked = uiState.enableAdb,
                                        summary = stringResource(id = R.string.enable_adb_summary),
                                        onCheckedChange = actions.onSelectEnableAdb,
                                    )
                                    CheckboxPreference(
                                        title = stringResource(id = R.string.install_block_modules),
                                        checked = uiState.blockModulesEnabled,
                                        summary = stringResource(id = R.string.install_block_modules_warning),
                                        onCheckedChange = actions.onSelectBlockModules,
                                    )
                                    if (uiState.blockModulesEnabled) {
                                        AppFloatingTextField(
                                            value = uiState.blockModules,
                                            onValueChange = actions.onBlockModulesChange,
                                            label = stringResource(id = R.string.install_block_modules_list),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp, vertical = 8.dp),
                                            singleLine = true,
                                            isError = !uiState.blockModulesValid,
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
                                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                                        )
                                    }
                                    CheckboxPreference(
                                        title = stringResource(id = R.string.kernel_spoof),
                                        checked = uiState.spoofEnabled,
                                        summary = stringResource(id = R.string.kernel_spoof_summary),
                                        onCheckedChange = actions.onSpoofEnabledChange,
                                    )
                                    RevealAnimatedVisibility(
                                        visible = uiState.spoofEnabled,
                                        enter = expandVertically() + fadeIn(),
                                        exit = shrinkVertically() + fadeOut(),
                                    ) {
                                        Column {
                                            AppFloatingTextField(
                                                value = uiState.spoofRelease,
                                                onValueChange = actions.onSpoofReleaseChange,
                                                label = stringResource(R.string.kernel_spoof_release),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                                                singleLine = true,
                                            )
                                            AppFloatingTextField(
                                                value = uiState.spoofVersion,
                                                onValueChange = actions.onSpoofVersionChange,
                                                label = stringResource(R.string.kernel_spoof_version),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                                                singleLine = true,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                }
            }
        }
    }
}

@Composable
private fun InstallMethodCardMiuix(
    title: String,
    summary: String?,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AppCard(
        modifier = modifier.semantics {
            role = Role.RadioButton
            this.selected = selected
        },
        colors = CardDefaults.defaultColors(
            color = if (selected) colorScheme.secondaryContainer
            else backgroundAwareColor(colorScheme.surfaceContainer)
        ),
        insideMargin = PaddingValues(0.dp),
        glassRim = false,
        onClick = onClick,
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
                    text = title,
                    style = MiuixTheme.textStyles.body1,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface,
                )
                if (!summary.isNullOrBlank()) {
                    Text(
                        text = summary,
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

@Composable
private fun InstallMethodRowMiuix(
    title: String,
    summary: String?,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (selected) colorScheme.secondaryContainer else Color.Transparent)
            .selectable(
                selected = selected,
                role = Role.RadioButton,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                },
            )
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MiuixTheme.textStyles.body1,
                fontWeight = FontWeight.Bold,
                color = colorScheme.onSurface,
            )
            if (!summary.isNullOrBlank()) {
                Text(
                    text = summary,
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
private fun TopBar(
    onBack: () -> Unit = {},
    onOpenGuide: () -> Unit = {},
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
                MiuixBackButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                        onBack()
                    },
                    tint = colorScheme.onSurface,
                )
            },
            actions = {
                TopBarIconButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                        onOpenGuide()
                    },
                ) {
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Info),
                        contentDescription = stringResource(R.string.install_guide_open),
                        tint = colorScheme.onSurface,
                        modifier = Modifier.size(24.dp),
                    )
                }
            },
            scrollBehavior = scrollBehavior,
        )
    }
}
