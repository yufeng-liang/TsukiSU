package com.sukisu.ultra.ai

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.PressFeedbackType

/**
 * 聊天加号弹层里的「添加 MCP」向导（Miuix）：全程在 sheet 内完成，不弹对话框。
 * 与 Material 版共用同一套纯逻辑（[importMcpServers]/[detectMcpAuth]/[buildMcpHeaders]/
 * [isValidMcpUrl]/[McpAuthFieldsMiuix]），只替换外壳组件。
 */
@Composable
internal fun AiPlusAddMcpMiuix(
    page: AiPlusSheetPage,
    prefill: AiMcpServer?,
    onPrefillChange: (AiMcpServer?) -> Unit,
    onNavigate: (AiPlusSheetPage) -> Unit,
    onSave: (AiMcpServer) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MiuixTheme.colorScheme
    var importText by remember { mutableStateOf("") }
    var importFailed by remember { mutableStateOf(false) }
    val context = LocalContext.current

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        when (page) {
            AiPlusSheetPage.ADD_MCP -> {
                AiPlusAddChoiceRowMiuix(
                    icon = R.drawable.ai_ic_plus_file,
                    title = stringResource(R.string.ai_mcp_add_import),
                    subtitle = stringResource(R.string.ai_mcp_add_import_desc),
                    onClick = { onNavigate(AiPlusSheetPage.ADD_MCP_IMPORT) },
                )
                AiPlusAddChoiceRowMiuix(
                    icon = R.drawable.ai_ic_mcp_manual,
                    title = stringResource(R.string.ai_mcp_add_form),
                    subtitle = stringResource(R.string.ai_mcp_add_form_desc),
                    onClick = {
                        onPrefillChange(null)
                        onNavigate(AiPlusSheetPage.ADD_MCP_FORM)
                    },
                )
            }

            AiPlusSheetPage.ADD_MCP_IMPORT -> {
                AiGlassTextFieldOrFallback(
                    glass = true,
                    value = importText,
                    onValueChange = { importText = it; importFailed = false },
                    label = stringResource(R.string.ai_mcp_import_placeholder),
                    useLabelAsPlaceholder = true,
                    minLines = 7,
                    maxLines = 12,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = stringResource(if (importFailed) R.string.ai_mcp_import_invalid else R.string.ai_mcp_import_hint),
                    style = MiuixTheme.textStyles.footnote1,
                    color = if (importFailed) colorScheme.error else colorScheme.onSurfaceVariantSummary,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    TextButton(
                        text = stringResource(R.string.ai_mcp_cancel),
                        onClick = { onNavigate(AiPlusSheetPage.ADD_MCP) },
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        text = stringResource(R.string.ai_mcp_import_confirm),
                        onClick = {
                            val imported = importMcpServers(importText)
                            if (imported == null) {
                                importFailed = true
                            } else {
                                if (imported.skipped.isNotEmpty()) {
                                    Toast.makeText(
                                        context,
                                        context.getString(R.string.ai_mcp_import_skipped, imported.skipped.size),
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                }
                                if (imported.servers.size == 1) {
                                    importText = ""
                                    importFailed = false
                                    onPrefillChange(imported.servers.first())
                                    onNavigate(AiPlusSheetPage.ADD_MCP_FORM)
                                } else {
                                    imported.servers.forEach(onSave)
                                    importText = ""
                                    importFailed = false
                                    onDone()
                                }
                            }
                        },
                        enabled = importText.isNotBlank(),
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                    )
                }
            }

            AiPlusSheetPage.ADD_MCP_FORM -> {
                AiPlusAddMcpFormMiuix(
                    prefill = prefill,
                    onSave = onSave,
                    onBack = { onNavigate(AiPlusSheetPage.ADD_MCP) },
                    onDone = onDone,
                )
            }

            else -> Unit
        }
    }
}

@Composable
private fun AiPlusAddChoiceRowMiuix(icon: Int, title: String, subtitle: String, onClick: () -> Unit) {
    val colorScheme = MiuixTheme.colorScheme
    Card(
        modifier = Modifier.fillMaxWidth(),
        insideMargin = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        colors = CardDefaults.defaultColors(color = colorScheme.surface),
        pressFeedbackType = PressFeedbackType.Sink,
        showIndication = true,
        onClick = onClick,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                painter = painterResource(icon),
                contentDescription = null,
                modifier = Modifier.size(24.dp),
                tint = colorScheme.primary,
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, style = MiuixTheme.textStyles.body1, color = colorScheme.onSurface)
                Text(text = subtitle, style = MiuixTheme.textStyles.footnote1, color = colorScheme.onSurfaceVariantSummary)
            }
        }
    }
}

@Composable
private fun AiPlusAddMcpFormMiuix(
    prefill: AiMcpServer?,
    onSave: (AiMcpServer) -> Unit,
    onBack: () -> Unit,
    onDone: () -> Unit,
) {
    val colorScheme = MiuixTheme.colorScheme
    val prefilledAuth = remember(prefill) { prefill?.headers?.let { detectMcpAuth(it) } }
    var name by remember { mutableStateOf(prefill?.name.orEmpty()) }
    var url by remember { mutableStateOf(prefill?.url.orEmpty()) }
    var enabled by remember { mutableStateOf(true) }
    var authMode by remember { mutableStateOf(prefilledAuth?.mode ?: McpAuthMode.Bearer) }
    var apiKey by remember { mutableStateOf(prefilledAuth?.key.orEmpty()) }
    var extraHeaders by remember { mutableStateOf(prefilledAuth?.extraHeaders.orEmpty()) }
    val urlValid = url.isBlank() || isValidMcpUrl(url)

    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = stringResource(R.string.ai_mcp_enabled),
            style = MiuixTheme.textStyles.body1,
            modifier = Modifier.weight(1f),
        )
        Switch(checked = enabled, onCheckedChange = { enabled = it })
    }
    AiGlassTextFieldOrFallback(
        glass = true,
        value = name,
        onValueChange = { name = it },
        label = stringResource(R.string.ai_mcp_name) + stringResource(R.string.ai_field_required),
        useLabelAsPlaceholder = true,
        maxLines = 1,
        modifier = Modifier.fillMaxWidth(),
    )
    AiGlassTextFieldOrFallback(
        glass = true,
        value = url,
        onValueChange = { url = it },
        label = stringResource(R.string.ai_mcp_url_label) + stringResource(R.string.ai_field_required),
        useLabelAsPlaceholder = true,
        maxLines = 1,
        modifier = Modifier.fillMaxWidth(),
    )
    if (!urlValid) {
        Text(
            text = stringResource(R.string.ai_mcp_url_invalid),
            style = MiuixTheme.textStyles.footnote1,
            color = colorScheme.error,
        )
    }
    McpAuthFieldsMiuix(
        mode = authMode,
        onModeChange = { authMode = it },
        apiKey = apiKey,
        onApiKeyChange = { apiKey = it },
        extraHeaders = extraHeaders,
        onExtraHeadersChange = { extraHeaders = it },
        glass = true,
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        TextButton(
            text = stringResource(R.string.ai_mcp_cancel),
            onClick = onBack,
            modifier = Modifier.weight(1f),
        )
        TextButton(
            text = stringResource(R.string.ai_mcp_save),
            onClick = {
                onSave(
                    AiMcpServer(
                        id = "mcp_" + System.currentTimeMillis(),
                        name = name.trim(),
                        url = url.trim(),
                        enabled = enabled,
                        headers = buildMcpHeaders(authMode, apiKey, extraHeaders),
                    ),
                )
                onDone()
            },
            enabled = name.isNotBlank() && isValidMcpUrl(url),
            modifier = Modifier.weight(1f),
            colors = ButtonDefaults.textButtonColorsPrimary(),
        )
    }
}
