package com.sukisu.ultra.ai
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.component.miuix.AppFloatingTextField

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

/**
 * 聊天加号弹层里的「添加 MCP」向导（Material3）：全程在 sheet 内完成，不弹对话框。
 *
 * 复用设置页同一套逻辑（[importMcpServers]、[detectMcpAuth]、[buildMcpHeaders]、
 * [isValidMcpUrl]、[McpAuthFieldsMaterial]），只是把容器从 AlertDialog 换成 sheet 内容区，
 * 入口从「设置页按钮」换成 MCP 面板里的「添加 MCP」一行。
 */
@Composable
internal fun AiPlusAddMcpMaterial(
    page: AiPlusSheetPage,
    prefill: AiMcpServer?,
    onPrefillChange: (AiMcpServer?) -> Unit,
    onNavigate: (AiPlusSheetPage) -> Unit,
    onSave: (AiMcpServer) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var importText by remember { mutableStateOf("") }
    var importFailed by remember { mutableStateOf(false) }
    val context = LocalContext.current

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        when (page) {
            AiPlusSheetPage.ADD_MCP -> {
                AiPlusAddChoiceRowMaterial(
                    icon = R.drawable.ai_ic_plus_file,
                    title = stringResource(R.string.ai_mcp_add_import),
                    subtitle = stringResource(R.string.ai_mcp_add_import_desc),
                    onClick = { onNavigate(AiPlusSheetPage.ADD_MCP_IMPORT) },
                )
                AiPlusAddChoiceRowMaterial(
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
                OutlinedTextField(
                    value = importText,
                    onValueChange = { importText = it; importFailed = false },
                    placeholder = { Text(stringResource(R.string.ai_mcp_import_placeholder), style = MaterialTheme.typography.bodySmall) },
                    minLines = 7,
                    maxLines = 12,
                    isError = importFailed,
                    supportingText = { Text(stringResource(if (importFailed) R.string.ai_mcp_import_invalid else R.string.ai_mcp_import_hint)) },
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TextButton(
                        onClick = { onNavigate(AiPlusSheetPage.ADD_MCP) },
                        modifier = Modifier.weight(1f),
                    ) { Text(stringResource(R.string.ai_mcp_cancel)) }
                    TextButton(
                        enabled = importText.isNotBlank(),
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
                        modifier = Modifier.weight(1f),
                    ) { Text(stringResource(R.string.ai_mcp_import_confirm)) }
                }
            }

            AiPlusSheetPage.ADD_MCP_FORM -> {
                AiPlusAddMcpFormMaterial(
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
private fun AiPlusAddChoiceRowMaterial(icon: Int, title: String, subtitle: String, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceBright,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painter = painterResource(icon),
                contentDescription = null,
                modifier = Modifier.size(24.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun AiPlusAddMcpFormMaterial(
    prefill: AiMcpServer?,
    onSave: (AiMcpServer) -> Unit,
    onBack: () -> Unit,
    onDone: () -> Unit,
) {
    val prefilledAuth = remember(prefill) { prefill?.headers?.let { detectMcpAuth(it) } }
    var name by remember { mutableStateOf(prefill?.name.orEmpty()) }
    var url by remember { mutableStateOf(prefill?.url.orEmpty()) }
    var enabled by remember { mutableStateOf(true) }
    var authMode by remember { mutableStateOf(prefilledAuth?.mode ?: McpAuthMode.Bearer) }
    var apiKey by remember { mutableStateOf(prefilledAuth?.key.orEmpty()) }
    var extraHeaders by remember { mutableStateOf(prefilledAuth?.extraHeaders.orEmpty()) }
    val urlValid = url.isBlank() || isValidMcpUrl(url)

    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = stringResource(R.string.ai_mcp_enabled),
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyLarge,
        )
        AiExpressiveSwitch(checked = enabled, onCheckedChange = { enabled = it })
    }
    AppFloatingTextField(
        value = name,
        onValueChange = { name = it },
        label = stringResource(R.string.ai_mcp_name) + stringResource(R.string.ai_field_required),
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    AppFloatingTextField(
        value = url,
        onValueChange = { url = it },
        label = stringResource(R.string.ai_mcp_url_label) + stringResource(R.string.ai_field_required),
        singleLine = true,
        isError = url.isNotBlank() && !urlValid,
        supportingText = {
            when {
                url.isNotBlank() && !urlValid -> Text(stringResource(R.string.ai_mcp_url_invalid))
                url.isBlank() -> Text(stringResource(R.string.ai_fix_ui_mcp_url_placeholder))
            }
        },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
        modifier = Modifier.fillMaxWidth(),
    )
    McpAuthFieldsMaterial(
        mode = authMode,
        onModeChange = { authMode = it },
        apiKey = apiKey,
        onApiKeyChange = { apiKey = it },
        extraHeaders = extraHeaders,
        onExtraHeadersChange = { extraHeaders = it },
    )
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        TextButton(onClick = onBack, modifier = Modifier.weight(1f)) {
            Text(stringResource(R.string.ai_mcp_cancel))
        }
        TextButton(
            enabled = name.isNotBlank() && isValidMcpUrl(url),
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
            modifier = Modifier.weight(1f),
        ) { Text(stringResource(R.string.ai_mcp_save)) }
    }
}
