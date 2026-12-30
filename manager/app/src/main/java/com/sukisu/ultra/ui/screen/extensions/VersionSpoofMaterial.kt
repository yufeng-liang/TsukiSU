package com.sukisu.ultra.ui.screen.extensions

import com.sukisu.ultra.ui.component.material.LargeFlexibleTopAppBar
import com.sukisu.ultra.ui.component.material.HapticSwitch

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.util.CustomTextKey
import com.sukisu.ultra.ui.util.customText
import com.sukisu.ultra.ui.component.material.ExpressiveScaffold
import com.sukisu.ultra.ui.component.material.TopBarBackButton
import com.sukisu.ultra.ui.component.miuix.AppFloatingTextField
import com.sukisu.ultra.ui.component.material.expressiveTopAppBarColors
import com.sukisu.ultra.ui.theme.backgroundAwareColor

/**
 * TsukiSU 版本信息自定义（Material 3 皮肤）。
 *
 * 与 Miuix 版同一套层级：区块标题 16sp 中性色 → 正文 14sp → 字段说明 12sp；
 * 卡片水平 16dp、卡片间 12dp；保存用整宽实底按钮，恢复用整宽描边按钮。
 */
@Composable
internal fun VersionSpoofMaterial(
    s: VersionSpoofState,
    a: VersionSpoofActions,
    version: String,
    uapi: String,
) {
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    ExpressiveScaffold(
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text(customText(CustomTextKey.EXTENSION_VERSION_SPOOF)) },
                navigationIcon = { TopBarBackButton(onClick = a.onBack) },
                colors = expressiveTopAppBarColors(), scrollBehavior = scroll,
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .nestedScroll(scroll.nestedScrollConnection)
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (s.busy) LinearWavyProgressIndicator(Modifier.fillMaxWidth())
            MaterialVersionSection(R.string.version_spoof_section_info) {
                Text(
                    text = stringResource(R.string.version_spoof_warning),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = stringResource(R.string.version_spoof_compiled_target, version, uapi),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            MaterialVersionSection(R.string.version_spoof_section_fields) {
                VersionField(s.version, a.onVersion, R.string.version_spoof_code, s.originalVersion, !s.busy && s.loaded, !validVersionNumber(s.version))
                VersionField(s.full, a.onFull, R.string.version_spoof_full, s.originalFull, !s.busy && s.loaded,
                    s.full.toByteArray(Charsets.UTF_8).size > 254 || '\u0000' in s.full)
                VersionField(s.uapi, a.onUapi, R.string.version_spoof_uapi, s.originalUapi, !s.busy && s.loaded, !validVersionNumber(s.uapi))
                Text(
                    text = stringResource(R.string.version_spoof_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Checkbox(
                        checked = s.acknowledged,
                        onCheckedChange = { a.onAcknowledge(it) },
                        enabled = !s.busy,
                    )
                    Text(stringResource(R.string.version_spoof_ack), style = MaterialTheme.typography.bodyMedium)
                }
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = a.onSave,
                    enabled = s.canSave,
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp),
                ) {
                    Text(stringResource(R.string.susfs_save))
                }
                val feedback = s.error ?: stringResource(R.string.version_spoof_success).takeIf { s.success }
                if (feedback != null) {
                    VersionFeedbackMaterial(success = s.error == null, message = feedback)
                }
                OutlinedButton(
                    onClick = a.onReset,
                    enabled = !s.busy && !s.warningBusy,
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp),
                ) {
                    Text(stringResource(R.string.version_spoof_reset))
                }
            }
            MaterialVersionSection(R.string.version_spoof_section_recovery) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.version_spoof_hide_warning), style = MaterialTheme.typography.titleSmall)
                        Text(
                            stringResource(R.string.version_spoof_hide_warning_summary),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    HapticSwitch(s.hideWarning, a.onHideWarning, enabled = !s.busy && !s.warningBusy)
                }
                SelectionContainer {
                    Text(
                        stringResource(R.string.version_spoof_recovery),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (!s.loaded && !s.busy) {
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    TextButton(a.onReload) { Text(stringResource(R.string.refresh)) }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun MaterialVersionSection(title: Int, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = backgroundAwareColor(MaterialTheme.colorScheme.surfaceContainerLow),
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(title),
                style = MaterialTheme.typography.titleMedium,
                // 区块标题用中性色：主色留给保存按钮与开关。
                color = MaterialTheme.colorScheme.onSurface,
            )
            content()
        }
    }
}

@Composable
private fun VersionFeedbackMaterial(success: Boolean, message: String) {
    val container = if (success) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        MaterialTheme.colorScheme.errorContainer
    }
    val content = if (success) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        // 失败提示：errorContainer 底配 onErrorContainer（这套配色里是白字）。
        MaterialTheme.colorScheme.onErrorContainer
    }
    Surface(shape = MaterialTheme.shapes.medium, color = container) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = if (success) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = content,
            )
            Text(
                text = message,
                modifier = Modifier.weight(1f),
                color = content,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
private fun VersionField(value: String, change: (String) -> Unit, label: Int, original: String, enabled: Boolean, invalid: Boolean) {
    AppFloatingTextField(value, change, label = stringResource(label),
        supportingText = { SelectionContainer { Text(stringResource(R.string.version_spoof_original_value, original)) } },
        enabled = enabled, isError = invalid, singleLine = true,
        modifier = Modifier.fillMaxWidth())
}