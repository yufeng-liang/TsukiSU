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
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.component.material.ExpressiveScaffold
import com.sukisu.ultra.ui.component.material.LargeFlexibleTopAppBar
import com.sukisu.ultra.ui.component.material.SegmentedDropdownItem
import com.sukisu.ultra.ui.component.material.SegmentedSwitchItem
import com.sukisu.ultra.ui.component.material.SegmentedTextField
import com.sukisu.ultra.ui.component.material.TonalCard
import com.sukisu.ultra.ui.component.material.destructiveTextButtonColors
import com.sukisu.ultra.ui.component.material.TopBarBackButton
import com.sukisu.ultra.ui.component.dialog.ConfirmResult
import com.sukisu.ultra.ui.component.dialog.rememberConfirmDialog
import com.sukisu.ultra.ui.component.material.expressiveTopAppBarColors
import com.sukisu.ultra.ui.viewmodel.KpmDetailViewModel
import kotlinx.coroutines.launch

@Composable
fun KpmDetailMaterial(moduleId: String, onBack: () -> Unit) {
    val viewModel = viewModel<KpmDetailViewModel>(key = moduleId)
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val confirmDialog = rememberConfirmDialog()
    var confirmingUninstall by remember { mutableStateOf(false) }
    LaunchedEffect(moduleId) { viewModel.bind(moduleId) }
    LaunchedEffect(state.finished) { if (state.finished) onBack() }
    val errorText = state.errorRes?.let { stringResource(it) } ?: state.error

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    ExpressiveScaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text(stringResource(R.string.kpm_detail_title)) },
                navigationIcon = {
                    TopBarBackButton(
                        onClick = onBack,
                        contentDescription = stringResource(R.string.kpm_detail_back),
                    )
                },
                scrollBehavior = scrollBehavior,
                colors = expressiveTopAppBarColors(),
            )
        },
        contentWindowInsets = WindowInsets.systemBars.add(WindowInsets.displayCutout)
            .only(WindowInsetsSides.Horizontal),
    ) { padding ->
        Column(Modifier.fillMaxSize()) {
            if (state.isLoading && state.module == null) {
                Box(
                    Modifier.fillMaxSize().padding(padding),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(Modifier.size(32.dp))
                }
            } else {
                val module = state.module
                val installed = module?.installed != false
                val configEditable = state.configSupported && !state.configReadFailed
                val configOverLimit = state.configSize > KPM_CONFIG_LIMIT
                var argsDraft by remember(module?.args) { mutableStateOf(module?.args.orEmpty()) }

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = padding.calculateTopPadding() + 8.dp,
                        bottom = padding.calculateBottomPadding() +
                            WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 24.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
            item(key = "header") {
                TonalCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(module?.name ?: state.moduleId, style = MaterialTheme.typography.titleLarge)
                        val metadata = listOfNotNull(
                            module?.version?.takeIf { it.isNotBlank() },
                            module?.author?.takeIf { it.isNotBlank() },
                        ).joinToString(" · ")
                        if (metadata.isNotBlank()) Text(metadata, style = MaterialTheme.typography.bodySmall)
                        Text(
                            stringResource(if (module?.loaded == true) R.string.kpm_detail_loaded else R.string.kpm_detail_not_loaded),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        if (!installed) {
                            Text(
                                stringResource(R.string.kpm_detail_transient),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        module?.description?.takeIf { it.isNotBlank() }?.let {
                            Text(it, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }

            if (installed) item(key = "autostart") {
                TonalCard(Modifier.fillMaxWidth()) {
                    SegmentedSwitchItem(
                        title = stringResource(R.string.kpm_detail_autostart),
                        summary = stringResource(R.string.kpm_detail_autostart_summary),
                        checked = module?.enabled == true,
                        enabled = module != null && !state.isBusy,
                        onCheckedChange = viewModel::setEnabled,
                    )
                    SegmentedDropdownItem(
                        title = stringResource(R.string.kpm_detail_stage),
                        items = KPM_BOOT_STAGES,
                        selectedIndex = KPM_BOOT_STAGES.indexOf(module?.bootStage).coerceAtLeast(0),
                        enabled = module != null && !state.isBusy,
                        onItemSelected = { viewModel.setStage(KPM_BOOT_STAGES[it]) },
                    )
                }
            }

            if (installed) item(key = "args") {
                TonalCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SegmentedTextField(
                            label = stringResource(R.string.kpm_detail_args),
                            value = argsDraft,
                            onValueChange = { argsDraft = it },
                            enabled = module != null && !state.isBusy,
                            singleLine = true,
                        )
                        OutlinedButton(
                            onClick = { viewModel.setArgs(argsDraft) },
                            enabled = module != null && !state.isBusy && argsDraft != module.args,
                        ) {
                            Text(stringResource(R.string.kpm_detail_save_args))
                        }
                    }
                }
            }

            if (installed) item(key = "config") {
                TonalCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.kpm_detail_config), style = MaterialTheme.typography.titleMedium)
                        if (!state.configSupported) {
                            Text(
                                stringResource(R.string.kpm_detail_config_unsupported),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                        SegmentedTextField(
                            label = stringResource(R.string.kpm_detail_config_hint),
                            value = state.configText,
                            onValueChange = viewModel::updateConfig,
                            enabled = module != null && !state.isBusy && configEditable,
                            minLines = 10,
                            maxLines = 18,
                            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            isError = configOverLimit || state.configReadFailed,
                            supportingContent = {
                                Text(stringResource(R.string.kpm_detail_config_size, state.configSize, KPM_CONFIG_LIMIT))
                            },
                        )
                        FlowRow(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedButton(
                                onClick = { viewModel.saveConfig(context, false) },
                                enabled = !state.isBusy && configEditable && !configOverLimit && state.configDirty,
                            ) { Text(stringResource(R.string.kpm_detail_save)) }
                            Button(
                                onClick = { viewModel.saveConfig(context, true) },
                                enabled = !state.isBusy && module != null && configEditable && !configOverLimit,
                            ) { Text(stringResource(R.string.kpm_detail_save_apply)) }
                            OutlinedButton(
                                onClick = viewModel::capture,
                                enabled = !state.isBusy && module?.loaded == true && configEditable,
                            ) { Text(stringResource(R.string.kpm_detail_capture)) }
                            TextButton(
                                onClick = viewModel::clearConfig,
                                enabled = !state.isBusy && state.configExists && configEditable,
                            ) { Text(stringResource(R.string.kpm_detail_clear)) }
                        }
                    }
                }
            }

            item(key = "actions") {
                FlowRow(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (installed) {
                        FilledTonalButton(
                            onClick = viewModel::reload,
                            enabled = !state.isBusy && module != null,
                        ) { Text(stringResource(R.string.kpm_detail_reload)) }
                    }
                    TextButton(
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
                        colors = if (installed) {
                            destructiveTextButtonColors()
                        } else {
                            ButtonDefaults.textButtonColors()
                        },
                    ) {
                        Text(stringResource(if (installed) R.string.kpm_uninstall else R.string.kpm_unload))
                    }
                }
            }

            if (state.degraded) item(key = "degraded") {
                TonalCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            stringResource(R.string.kpm_degraded_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                        Text(stringResource(R.string.kpm_degraded_message), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            errorText?.let { error -> item(key = "error") { Text(error, color = MaterialTheme.colorScheme.error) } }
            state.messageRes?.let { res -> item(key = "message") { Text(stringResource(res), color = MaterialTheme.colorScheme.primary) } }
                }
            }
        }
    }
}
