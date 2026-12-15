package com.sukisu.ultra.ui.screen.kpm

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.component.miuix.AppCard
import com.sukisu.ultra.ui.component.miuix.AppScaffold
import com.sukisu.ultra.ui.component.miuix.GlassDropdownPreferenceOrFallback
import com.sukisu.ultra.ui.component.dialog.ConfirmResult
import com.sukisu.ultra.ui.component.dialog.rememberConfirmDialog
import com.sukisu.ultra.ui.component.miuix.TopAppBar
import com.sukisu.ultra.ui.theme.LocalBackgroundImagePath
import com.sukisu.ultra.ui.theme.LocalEnableBlur
import com.sukisu.ultra.ui.util.BlurredBar
import com.sukisu.ultra.ui.util.rememberBlurBackdrop
import com.sukisu.ultra.ui.viewmodel.KpmDetailViewModel
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme

@Composable
fun KpmDetailMiuix(moduleId: String, onBack: () -> Unit) {
    val viewModel = viewModel<KpmDetailViewModel>(key = moduleId)
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val confirmDialog = rememberConfirmDialog()
    var confirmingUninstall by remember { mutableStateOf(false) }
    LaunchedEffect(moduleId) { viewModel.bind(moduleId) }
    LaunchedEffect(state.finished) { if (state.finished) onBack() }
    val errorText = state.errorRes?.let { stringResource(it) } ?: state.error

    val scrollBehavior = MiuixScrollBehavior()
    val backdrop = rememberBlurBackdrop(LocalEnableBlur.current)
    val hasCustomBackground = LocalBackgroundImagePath.current.isNotEmpty()
    val layoutDirection = LocalLayoutDirection.current

    AppScaffold(
        topBar = {
            BlurredBar(backdrop) {
                TopAppBar(
                    title = stringResource(R.string.kpm_detail_title),
                    color = if (backdrop != null || hasCustomBackground) Color.Transparent else colorScheme.surface,
                    scrollBehavior = scrollBehavior,
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(
                                Icons.AutoMirrored.Rounded.ArrowBack,
                                stringResource(R.string.kpm_detail_back),
                                tint = colorScheme.onBackground,
                            )
                        }
                    },
                )
            }
        },
        contentWindowInsets = WindowInsets.systemBars.add(WindowInsets.displayCutout)
            .only(WindowInsetsSides.Horizontal),
    ) { padding ->
        Box(
            Modifier
                .fillMaxSize()
                .then(if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier)
        ) {
            Column(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())) {
                if (state.isLoading && state.module == null) {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
                CircularProgressIndicator(Modifier.padding(24.dp).size(32.dp))
            }
            return@Column
        }

        val module = state.module
        val installed = module?.installed != false
        val configEditable = state.configSupported && !state.configReadFailed
        val configOverLimit = state.configSize > KPM_CONFIG_LIMIT
        var argsDraft by remember(module?.args) { mutableStateOf(module?.args.orEmpty()) }
        LazyColumn(
            modifier = Modifier.fillMaxSize().nestedScroll(scrollBehavior.nestedScrollConnection),
            contentPadding = PaddingValues(
                start = padding.calculateStartPadding(layoutDirection) + 12.dp,
                end = padding.calculateEndPadding(layoutDirection) + 12.dp,
                top = 8.dp,
                bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 24.dp,
            ),
        ) {
            item(key = "header") {
                AppCard(Modifier.fillMaxWidth().padding(bottom = 12.dp), insideMargin = PaddingValues(20.dp)) {
                    Text(module?.name ?: state.moduleId, style = MiuixTheme.textStyles.title3, color = colorScheme.onSurface)
                    val metadata = listOfNotNull(module?.version?.takeIf { it.isNotBlank() }, module?.author?.takeIf { it.isNotBlank() }).joinToString(" · ")
                    if (metadata.isNotBlank()) Text(metadata, style = MiuixTheme.textStyles.footnote1, color = colorScheme.onSurfaceVariantSummary)
                    Text(
                        stringResource(if (module?.loaded == true) R.string.kpm_detail_loaded else R.string.kpm_detail_not_loaded),
                        style = MiuixTheme.textStyles.footnote1,
                        color = colorScheme.primary,
                    )
                    if (!installed) {
                        Text(
                            stringResource(R.string.kpm_detail_transient),
                            style = MiuixTheme.textStyles.footnote1,
                            color = colorScheme.onSurfaceVariantSummary,
                        )
                    }
                    module?.description?.takeIf { it.isNotBlank() }?.let {
                        Text(it, style = MiuixTheme.textStyles.body2, color = colorScheme.onSurfaceVariantSummary)
                    }
                }
            }
            if (installed) item(key = "autostart") {
                AppCard(Modifier.fillMaxWidth().padding(bottom = 12.dp), insideMargin = PaddingValues(16.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(stringResource(R.string.kpm_detail_autostart), style = MiuixTheme.textStyles.body1)
                            Text(stringResource(R.string.kpm_detail_autostart_summary), style = MiuixTheme.textStyles.footnote1, color = colorScheme.onSurfaceVariantSummary)
                        }
                        Switch(
                            checked = module?.enabled == true,
                            onCheckedChange = viewModel::setEnabled,
                            enabled = module != null && !state.isBusy,
                        )
                    }
                    GlassDropdownPreferenceOrFallback(
                        backdropOverride = backdrop,
                        title = stringResource(R.string.kpm_detail_stage),
                        items = KPM_BOOT_STAGES,
                        selectedIndex = KPM_BOOT_STAGES.indexOf(module?.bootStage).coerceAtLeast(0),
                        enabled = module != null && !state.isBusy,
                        // 卡片本身已经有 16dp insideMargin，preference 再带 16dp 就变成 32dp：
                        // 「启动阶段」会比上面的「自动启动」右缩一截。水平归零，两者共用一条左边线。
                        insideMargin = PaddingValues(horizontal = 0.dp, vertical = 8.dp),
                    ) { index -> viewModel.setStage(KPM_BOOT_STAGES[index]) }
                }
            }
            if (installed) item(key = "args") {
                AppCard(Modifier.fillMaxWidth().padding(bottom = 12.dp), insideMargin = PaddingValues(16.dp)) {
                    TextField(
                        value = argsDraft,
                        onValueChange = { argsDraft = it },
                        label = stringResource(R.string.kpm_detail_args),
                        singleLine = true,
                        enabled = module != null && !state.isBusy,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    TextButton(
                        text = stringResource(R.string.kpm_detail_save_args),
                        onClick = { viewModel.setArgs(argsDraft) },
                        enabled = module != null && !state.isBusy && argsDraft != module.args,
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                    )
                }
            }
            if (installed) item(key = "config") {
                AppCard(Modifier.fillMaxWidth().padding(bottom = 12.dp), insideMargin = PaddingValues(16.dp)) {
                    Text(stringResource(R.string.kpm_detail_config), style = MiuixTheme.textStyles.title4, color = colorScheme.onSurface)
                    if (!state.configSupported) {
                        Text(stringResource(R.string.kpm_detail_config_unsupported), style = MiuixTheme.textStyles.footnote1, color = colorScheme.error)
                    }
                    TextField(
                        value = state.configText,
                        onValueChange = viewModel::updateConfig,
                        label = stringResource(R.string.kpm_detail_config_hint),
                        singleLine = false,
                        enabled = module != null && !state.isBusy && configEditable,
                        textStyle = MiuixTheme.textStyles.body2.copy(fontFamily = FontFamily.Monospace),
                        modifier = Modifier.fillMaxWidth().height(220.dp),
                    )
                    Text(
                        stringResource(R.string.kpm_detail_config_size, state.configSize, KPM_CONFIG_LIMIT),
                        style = MiuixTheme.textStyles.footnote1,
                        color = if (configOverLimit || state.configReadFailed) colorScheme.error else colorScheme.onSurfaceVariantSummary,
                    )
                    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(text = stringResource(R.string.kpm_detail_save), onClick = { viewModel.saveConfig(context, false) }, enabled = !state.isBusy && configEditable && !configOverLimit && state.configDirty, colors = ButtonDefaults.textButtonColorsPrimary())
                        TextButton(text = stringResource(R.string.kpm_detail_save_apply), onClick = { viewModel.saveConfig(context, true) }, enabled = !state.isBusy && module != null && configEditable && !configOverLimit, colors = ButtonDefaults.textButtonColorsPrimary())
                        TextButton(text = stringResource(R.string.kpm_detail_capture), onClick = viewModel::capture, enabled = !state.isBusy && module?.loaded == true && configEditable)
                        TextButton(text = stringResource(R.string.kpm_detail_clear), onClick = viewModel::clearConfig, enabled = !state.isBusy && state.configExists && configEditable)
                    }
                }
            }
            item(key = "actions") {
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (installed) {
                        TextButton(
                            text = stringResource(R.string.kpm_detail_reload),
                            onClick = viewModel::reload,
                            enabled = !state.isBusy && module != null,
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                        )
                    }
                    TextButton(
                        text = stringResource(if (installed) R.string.kpm_uninstall else R.string.kpm_unload),
                        onClick = {
                            if (!confirmingUninstall) {
                                confirmingUninstall = true
                                scope.launch {
                                    try {
                                        val result = confirmDialog.awaitConfirm(
                                            title = context.getString(R.string.confirm_uninstall_title_with_filename),
                                            content = context.getString(
                                                if (installed) R.string.confirm_uninstall_content
                                                else R.string.confirm_unload_content,
                                                state.moduleId,
                                            ),
                                            confirm = context.getString(
                                                if (installed) R.string.uninstall else R.string.kpm_unload,
                                            ),
                                            dismiss = context.getString(R.string.cancel),
                                            destructive = installed,
                                        )
                                        if (result == ConfirmResult.Confirmed) {
                                            if (installed) viewModel.uninstall() else viewModel.unload()
                                        }
                                    } finally {
                                        confirmingUninstall = false
                                    }
                                }
                            }
                        },
                        enabled = !state.isBusy && module != null,
                        colors = ButtonDefaults.textButtonColors(textColor = if (installed) colorScheme.error else colorScheme.onSurfaceVariantSummary),
                    )
                }
            }
            if (state.degraded) item(key = "degraded") {
                AppCard(Modifier.fillMaxWidth().padding(bottom = 12.dp), insideMargin = PaddingValues(16.dp)) {
                    Text(stringResource(R.string.kpm_degraded_title), style = MiuixTheme.textStyles.body2, color = colorScheme.error)
                    Text(stringResource(R.string.kpm_degraded_message), style = MiuixTheme.textStyles.footnote1, color = colorScheme.onSurfaceVariantSummary)
                }
            }
            errorText?.let { error -> item(key = "error") { Text(error, color = colorScheme.error) } }
            state.messageRes?.let { res -> item(key = "message") { Text(stringResource(res), color = colorScheme.primary) } }
                }
            }
        }
    }
}
