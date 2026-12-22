package com.sukisu.ultra.ui.screen.builtinzygisk

import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.component.miuix.AppCard
import com.sukisu.ultra.ui.component.miuix.AppScaffold
import com.sukisu.ultra.ui.theme.LocalBackgroundImagePath
import com.sukisu.ultra.ui.theme.LocalEnableBlur
import com.sukisu.ultra.ui.theme.isInDarkTheme
import com.sukisu.ultra.ai.api.UiSemanticColors
import com.sukisu.ultra.ui.util.BlurredBar
import com.sukisu.ultra.ui.util.CustomTextKey
import com.sukisu.ultra.ui.util.InjectedZygiskModule
import com.sukisu.ultra.ui.util.customText
import com.sukisu.ultra.ui.util.rememberBlurBackdrop
import com.sukisu.ultra.ui.util.stableSystemBarsForVisualComponents
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import com.sukisu.ultra.ui.component.miuix.TopAppBar
import top.yukonga.miuix.kmp.blur.layerBackdrop



import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.textStyles
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

@Composable
fun BuiltinZygiskMiuix(
    uiState: BuiltinZygiskUiState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onSwitch: (String, String) -> Unit,
    onToggleInjected: (String) -> Unit,
    onSetOption: (String, String) -> Unit,
    onToggleGroup: () -> Unit,
) {
    val scrollBehavior = MiuixScrollBehavior()
    val hasCustomBackground = LocalBackgroundImagePath.current.isNotEmpty()
    val enableBlur = LocalEnableBlur.current
    val backdrop = rememberBlurBackdrop(enableBlur)
    val blurActive = backdrop != null
    val barColor = if (blurActive || hasCustomBackground) Color.Transparent else colorScheme.surface

    AppScaffold(
        topBar = {
            BlurredBar(backdrop) {
                TopAppBar(
                    title = customText(CustomTextKey.ZYGISK_DASHBOARD_TITLE),
                    color = barColor,
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            val layoutDirection = LocalLayoutDirection.current
                            Icon(
                                modifier = Modifier.graphicsLayer {
                                    if (layoutDirection == LayoutDirection.Rtl) scaleX = -1f
                                },
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.Back),
                                contentDescription = null,
                                tint = colorScheme.onBackground,
                            )
                        }
                    },
                    scrollBehavior = scrollBehavior,
                )
            }
        },
        contentWindowInsets = WindowInsets.stableSystemBarsForVisualComponents
            .only(WindowInsetsSides.Horizontal),
    ) { padding ->
        Box(modifier = if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxHeight()
                    .scrollEndHaptic()
                    .overScrollVertical()
                    .nestedScroll(scrollBehavior.nestedScrollConnection)
                    .padding(padding)
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                contentPadding = PaddingValues(top = 16.dp, bottom = 32.dp),
            ) {
                item {
                    val status = uiState.status

                    // One card: the live state first, then the modules each daemon is serving.
                    AppCard(
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 20.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.builtin_zygisk_status_title),
                                style = textStyles.title4,
                                color = colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = onRefresh, enabled = !uiState.isLoading) {
                                Icon(
                                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Refresh),
                                    contentDescription = null,
                                    tint = colorScheme.onBackground,
                                )
                            }
                        }

                        HorizontalDivider()
                        BasicComponent(
                            title = stringResource(R.string.builtin_zygisk_monitor_status),
                            summary = status.monitor?.label
                                ?: stringResource(R.string.builtin_zygisk_status_stopped),
                            endActions = {
                                StatusChipMiuix(
                                    text = stringResource(
                                        when {
                                            !status.monitorRunning -> R.string.builtin_zygisk_status_stopped
                                            status.monitorDetached -> R.string.builtin_zygisk_status_detached
                                            else -> R.string.builtin_zygisk_status_running
                                        }
                                    ),
                                    ok = status.monitorRunning
                                )
                            }
                        )

                        // One row per zygote ABI: which zygotes actually carry the loader.
                        status.zygotes.forEach { zygote ->
                            HorizontalDivider()
                            BasicComponent(
                                title = stringResource(R.string.builtin_zygisk_zygote_status, zygote.abi),
                                endActions = {
                                    StatusChipMiuix(
                                        text = stringResource(zygoteStateText(zygote.status)),
                                        ok = zygote.status == "injected"
                                    )
                                }
                            )
                        }

                        HorizontalDivider()
                        BasicComponent(
                            title = stringResource(R.string.builtin_zygisk_daemon_status),
                            summary = status.daemons
                                .takeIf { it.isNotEmpty() }
                                ?.joinToString("\n") { it.label }
                                ?: stringResource(R.string.builtin_zygisk_status_stopped),
                            endActions = {
                                StatusChipMiuix(
                                    text = stringResource(
                                        if (status.daemonRunning) {
                                            R.string.builtin_zygisk_status_running
                                        } else {
                                            R.string.builtin_zygisk_status_stopped
                                        }
                                    ),
                                    ok = status.daemonRunning
                                )
                            }
                        )

                        if (uiState.injectedModules.isEmpty()) {
                            HorizontalDivider()
                            BasicComponent(
                                title = stringResource(R.string.builtin_zygisk_injected_empty)
                            )
                        }

                        if (uiState.injectedModules.isNotEmpty()) {
                            HorizontalDivider()
                            GroupRowMiuix(
                                title = stringResource(
                                    R.string.builtin_zygisk_injected_group,
                                    uiState.injectedModules.size
                                ),
                                expanded = uiState.injectedGroupExpanded,
                                onClick = onToggleGroup
                            )
                            if (uiState.injectedGroupExpanded) {
                                uiState.injectedModules.forEach { module ->
                                    val isNext = module.type == "next"
                                    val isExpanded = isNext &&
                                        uiState.expandedInjectedId == module.id
                                    HorizontalDivider()
                                    BasicComponent(
                                        title = module.name,
                                        summary = buildString {
                                            append(moduleSummaryMiuix(module))
                                            if (module.targets.isNotEmpty()) {
                                                append("\n").append(
                                                    stringResource(
                                                        R.string.builtin_zygisk_targets,
                                                        module.targets.joinToString(", ")
                                                    )
                                                )
                                            }
                                        },
                                        onClick = if (isNext) {
                                            { onToggleInjected(module.id) }
                                        } else {
                                            null
                                        },
                                        endActions = {
                                            if (isNext && module.processes.isNotEmpty()) {
                                                ZygiskBadgeMiuix(
                                                    stringResource(
                                                        R.string.builtin_zygisk_process_count,
                                                        module.processes.size
                                                    ),
                                                    primary = true
                                                )
                                                Spacer(Modifier.width(6.dp))
                                            }
                                            module.abi.forEach { abi ->
                                                ZygiskBadgeMiuix(abi, primary = false)
                                                Spacer(Modifier.width(4.dp))
                                            }
                                            if (isNext) {
                                                Icon(
                                                    painter = rememberSymbolPainter(
                                                        if (isExpanded) MiuixIcons.Symbol.CollapseList
                                                        else MiuixIcons.Symbol.ExpandList,
                                                    ),
                                                    contentDescription = null,
                                                    tint = colorScheme.onSurfaceVariantSummary,
                                                )
                                            }
                                        }
                                    )
                                    if (isExpanded) {
                                        if (module.processes.isEmpty()) {
                                            HorizontalDivider()
                                            BasicComponent(
                                                title = stringResource(R.string.builtin_zygisk_no_processes),
                                                modifier = Modifier.padding(start = 16.dp)
                                            )
                                        } else {
                                            module.processes.forEach { process ->
                                                HorizontalDivider()
                                                BasicComponent(
                                                    title = process.name,
                                                    modifier = Modifier.padding(start = 16.dp),
                                                    endActions = {
                                                        PidTagMiuix(process.pid)
                                                    }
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
                    Text(
                        text = stringResource(R.string.builtin_zygisk_options_title),
                        // 卡片上方的分组标题走 SmallTitle 那一档（14sp 加粗、中性灰），
                        // 18sp 是卡片标题的字号，两者用同一档会让分组和卡片抢层级。
                        style = textStyles.subtitle,
                        color = colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(start = 12.dp, bottom = 4.dp)
                    )
                    Text(
                        text = stringResource(R.string.builtin_zygisk_options_hint),
                        style = textStyles.footnote1,
                        color = colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(start = 12.dp, bottom = 8.dp)
                    )

                    AppCard(
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        SwitchPreference(
                            title = stringResource(R.string.builtin_zygisk_opt_anonymous_memory),
                            summary = stringResource(R.string.builtin_zygisk_opt_anonymous_memory_summary),
                            checked = uiState.config.anonymousMemory,
                            onCheckedChange = { onSetOption("anonymous_memory", if (it) "1" else "0") }
                        )
                        SwitchPreference(
                            title = stringResource(R.string.builtin_zygisk_opt_custom_linker),
                            summary = stringResource(R.string.builtin_zygisk_opt_custom_linker_summary),
                            checked = uiState.config.customLinker,
                            onCheckedChange = { onSetOption("custom_linker", if (it) "1" else "0") }
                        )
                        SwitchPreference(
                            title = stringResource(R.string.builtin_zygisk_opt_detach_init),
                            summary = stringResource(R.string.builtin_zygisk_opt_detach_init_summary),
                            checked = uiState.config.detachInitAfterBoot,
                            onCheckedChange = { onSetOption("detach_init_after_boot", if (it) "1" else "0") }
                        )
                        SwitchPreference(
                            title = stringResource(R.string.builtin_zygisk_opt_yukiplt),
                            summary = stringResource(R.string.builtin_zygisk_opt_yukiplt_summary),
                            checked = uiState.config.pltEngine != "lsplt",
                            onCheckedChange = { onSetOption("plt_engine", if (it) "yukiplt" else "lsplt") }
                        )
                    }
                }

                item {
                    Text(
                        text = stringResource(R.string.builtin_zygisk_modules_title),
                        // 同「选项」：分组标题 14sp 加粗 + 中性灰，别再和卡片标题同档。
                        style = textStyles.subtitle,
                        color = colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(start = 12.dp, bottom = 4.dp)
                    )
                    Text(
                        text = stringResource(R.string.builtin_zygisk_impl_hint),
                        style = textStyles.footnote1,
                        color = colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(start = 12.dp, bottom = 8.dp)
                    )
                }

                if (uiState.zygiskModules.isEmpty()) {
                    item {
                        AppCard(
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = stringResource(R.string.builtin_zygisk_no_modules),
                                style = textStyles.body2,
                                color = colorScheme.onBackground.copy(alpha = 0.75f),
                                modifier = Modifier.padding(24.dp)
                            )
                        }
                    }
                } else {
                    item {
                        AppCard(
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            val providers = uiState.implementation.providers
                            val currentId = uiState.implementation.id
                            val primaryColor = colorScheme.primary
                            val errorColor = colorScheme.error
                            val successColor = if (isInDarkTheme()) {
                                UiSemanticColors.SuccessDark
                            } else {
                                UiSemanticColors.SuccessLight
                            }
                            uiState.zygiskModules.forEachIndexed { index, module ->
                                val isProvider = providers.contains(module.id)
                                val isCurrent = module.id == currentId &&
                                    uiState.implementation.state == "running"
                                if (index > 0) HorizontalDivider()
                                val moduleSummary = buildString {
                                    append("${module.version} (${module.author})\n")
                                    if (module.suppressedByBuiltin) {
                                        append(stringResource(R.string.builtin_zygisk_suppressed_hint))
                                    } else if (module.description.isNotEmpty()) {
                                        append(module.description)
                                    }
                                }.trimEnd()
                                val isSuppressed = module.suppressedByBuiltin
                                val suppressedTag = stringResource(R.string.module_suppressed_by_builtin)
                                val errorContainerColor = colorScheme.errorContainer
                                val onErrorContainerColor = colorScheme.onErrorContainer

                                BasicComponent(
                                    title = module.name,
                                    summary = moduleSummary,
                                    onClick = if (isProvider && !isCurrent) {
                                        { onSwitch(module.id, module.name) }
                                    } else {
                                        null
                                    },
                                    startAction = {
                                        Icon(
                                            imageVector = Icons.Rounded.Extension,
                                            contentDescription = null,
                                            tint = if (isSuppressed) errorColor else primaryColor,
                                            modifier = Modifier.padding(end = 12.dp)
                                        )
                                    },
                                    endActions = {
                                        if (isSuppressed) {
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(4.dp))
                                                    .background(errorContainerColor)
                                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                                            ) {
                                                Text(
                                                    text = suppressedTag,
                                                    style = textStyles.body2,
                                                    color = onErrorContainerColor
                                                )
                                            }
                                        }
                                        if (isCurrent) {
                                            Icon(
                                                imageVector = Icons.Rounded.CheckCircle,
                                                contentDescription = null,
                                                tint = successColor
                                            )
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/// A small label for the module API and its ABIs, matching the Material rows.
@Composable
private fun ZygiskBadgeMiuix(text: String, primary: Boolean) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (primary) colorScheme.secondaryContainer else colorScheme.surfaceVariant)
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(
            text = text,
            style = textStyles.body2,
            color = if (primary) colorScheme.onSecondaryContainer else colorScheme.onSurfaceVariantSummary
        )
    }
}

/// The tag carrying a process id: Miuix labels are rounded rectangles, not pills.
@Composable
private fun PidTagMiuix(pid: Int) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(colorScheme.surfaceContainerHigh)
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(
            text = stringResource(R.string.builtin_zygisk_pid_tag, pid),
            style = textStyles.footnote1,
            color = colorScheme.onSurfaceVariantSummary
        )
    }
}

/// A collapsible group of served modules inside the status card.
@Composable
private fun GroupRowMiuix(title: String, expanded: Boolean, onClick: () -> Unit) {
    BasicComponent(
        title = title,
        onClick = onClick,
        endActions = {
            // 展开时用 CollapseList、收起时用 ExpandList：静止状态就能看出这一组是开着的。
            Icon(
                painter = rememberSymbolPainter(
                    if (expanded) MiuixIcons.Symbol.CollapseList else MiuixIcons.Symbol.ExpandList,
                ),
                contentDescription = null,
                tint = colorScheme.onSurfaceVariantSummary,
            )
        }
    )
}

/// The version and state line shared by both module groups.
@Composable
private fun moduleSummaryMiuix(module: InjectedZygiskModule): String =
    listOf(module.version, stringResource(injectedStateText(module.state)))
        .filter { it.isNotEmpty() }
        .joinToString(" · ")

/// The rounded state chip of the live rows.
@Composable
private fun StatusChipMiuix(text: String, ok: Boolean) {
    val successContainer = if (isInDarkTheme()) {
        UiSemanticColors.SuccessTagDark
    } else {
        UiSemanticColors.SuccessTagLight
    }
    val successContent = if (isInDarkTheme()) {
        UiSemanticColors.OnSuccessTagDark
    } else {
        UiSemanticColors.OnSuccessTagLight
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (ok) successContainer else colorScheme.errorContainer)
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(
            text = text,
            style = textStyles.body2,
            color = if (ok) successContent else colorScheme.onErrorContainer
        )
    }
}
