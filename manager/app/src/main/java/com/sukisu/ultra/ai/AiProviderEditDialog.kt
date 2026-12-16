package com.sukisu.ultra.ai
import com.sukisu.ultra.R

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp

/** 供应商地址是否是格式合法的 http(s) URL（只查 scheme 与 host，不区分内网/公网）。 */
internal fun isHttpEndpoint(value: String): Boolean {
    val uri = runCatching { java.net.URI(value.trim()) }.getOrNull() ?: return false
    return (uri.scheme == "http" || uri.scheme == "https") && !uri.host.isNullOrBlank()
}

/**
 * 供应商地址是否可保存：格式合法，且明文 http 只用于本机/局域网。
 *
 * 公网 http 会把 API Key 与对话内容暴露在链路中间，保存入口必须拦下；
 * 判定口径与 [AiSettings.isLocalEndpointHost] 一致。
 */
internal fun isEndpointUrlAllowed(value: String): Boolean =
    AiSettings.isEndpointUrlAllowed(value)

/**
 * Material 版新增/编辑供应商的弹窗（与 [AiProviderEditDialogMiuix] 同构）。
 *
 * 之前新增供应商是直接在当前页面塞一个“新供应商”，字段散落在卡片里，既没有“正在新增”的反馈，
 * 也容易让人以为是在改当前供应商。改成弹窗后：明确标题、明确保存/取消，字段一次填完。
 */
@Composable
internal fun AiProviderEditDialogMaterial(
    provider: AiProvider?,
    suggestedName: String,
    onDismiss: () -> Unit,
    onConfirm: (AiProvider) -> Unit,
    // 编辑已有提供商时，底部「取消」换成「删除」；新增时仍保留取消。
    onDelete: ((AiProvider) -> Unit)? = null,
) {
    val context = LocalContext.current
    var name by remember(provider?.id) { mutableStateOf(provider?.name.orEmpty()) }
    var format by remember(provider?.id) { mutableStateOf(provider?.format ?: AiProviderFormat.AUTO) }
    var endpoint by remember(provider?.id) { mutableStateOf(provider?.endpoint.orEmpty()) }
    var apiKey by remember(provider?.id) { mutableStateOf(provider?.apiKey.orEmpty()) }
    var showKey by remember { mutableStateOf(false) }
    val haptics = rememberAiHaptics()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(
                    if (provider == null) R.string.ai_provider_add_title else R.string.ai_provider_edit_title
                )
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    // 名称留空会自动补「提供商 N」，但仍属于必填项的可视占位，标星号提示。
                    label = { Text(stringResource(R.string.ai_provider_name) + stringResource(R.string.ai_field_required)) },
                    placeholder = { Text(suggestedName) },
                    singleLine = true,
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth(),
                )
                AiDropdownField(
                    label = stringResource(R.string.ai_format),
                    selectedLabel = stringResource(format.labelRes()),
                    options = AiProviderFormat.entries.map { stringResource(it.labelRes()) },
                    onSelect = { format = AiProviderFormat.entries[it] },
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = endpoint,
                    onValueChange = { endpoint = it },
                    label = { Text(stringResource(R.string.ai_endpoint) + stringResource(R.string.ai_field_required)) },
                    placeholder = { Text(stringResource(R.string.ai_endpoint_hint)) },
                    singleLine = true,
                    isError = endpoint.isNotBlank() && !isEndpointUrlAllowed(endpoint),
                    supportingText = {
                        when {
                            endpoint.isBlank() -> Unit
                            !isHttpEndpoint(endpoint) -> Text(stringResource(R.string.ai_endpoint_invalid))
                            else -> Text(stringResource(R.string.ai_fix_backup_endpoint_public_http))
                        }
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    // 字符串本身就带「（可选）」：本地推理服务通常不校验密钥。
                    label = { Text(stringResource(R.string.ai_api_key)) },
                    placeholder = { Text(stringResource(R.string.ai_api_key_hint)) },
                    singleLine = true,
                    visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { haptics.tap(); showKey = !showKey }) {
                            Icon(
                                imageVector = if (showKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = stringResource(
                                    if (showKey) R.string.ai_hide_key else R.string.ai_show_key
                                ),
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    },
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = endpoint.isBlank() || isEndpointUrlAllowed(endpoint),
                onClick = {
                    haptics.tap()
                    val finalName = name.trim().ifBlank { suggestedName }
                    onConfirm(
                        (provider ?: AiProvider(
                            id = "p" + System.currentTimeMillis(),
                            name = finalName,
                        )).copy(
                            name = finalName,
                            format = format,
                            endpoint = endpoint.trim(),
                            apiKey = apiKey.trim(),
                        )
                    )
                },
            ) {
                Text(stringResource(R.string.ai_provider_save))
            }
        },
        dismissButton = {
            val editable = provider
            if (editable != null && onDelete != null) {
                TextButton(
                    onClick = {
                        haptics.tap()
                        onDelete(editable)
                    },
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                    ),
                ) {
                    Text(stringResource(R.string.ai_provider_delete_action))
                }
            } else {
                TextButton(onClick = {
                    haptics.tap()
                    onDismiss()
                }) {
                    Text(stringResource(android.R.string.cancel))
                }
            }
        },
    )
}

/** 默认名称：按最小未占用序号取「提供商 N」（规则在共享层，两套外壳一致）。 */
internal fun nextProviderName(existing: List<AiProvider>, template: String): String =
    nextNumberedName(existing.map { it.name }, template)
