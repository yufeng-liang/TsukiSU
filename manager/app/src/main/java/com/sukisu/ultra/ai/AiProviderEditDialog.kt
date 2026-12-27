package com.sukisu.ultra.ai
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.component.miuix.AppFloatingTextField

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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * 供应商地址是否合法（唯一判定口径）：带主机名的 http:// 或 https:// 地址。
 *
 * 明文 http（含公网）同样允许：自建/中转服务常见只提供 http，由用户自行选择并承担风险。
 * 直接委托给 [AiSettings.isEndpointUrlAllowed]，保存入口、备份恢复与界面校验始终一致。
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
    // 删除是不可撤销的破坏性操作（删空还会清掉旧的单配置字段），必须二次确认。
    var confirmingDelete by remember(provider?.id) { mutableStateOf(false) }
    val haptics = rememberAiHaptics()

    val editable = provider
    if (confirmingDelete && editable != null && onDelete != null) {
        AlertDialog(
            onDismissRequest = { confirmingDelete = false },
            title = { Text(stringResource(R.string.ai_provider_delete_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.ai_provider_delete_message,
                        editable.name.ifBlank { suggestedName },
                    )
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        haptics.tap()
                        onDelete(editable)
                    },
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                    ),
                ) {
                    Text(stringResource(R.string.ai_delete_message_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    haptics.tap()
                    confirmingDelete = false
                }) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )
        return
    }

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
                AppFloatingTextField(
                    value = name,
                    onValueChange = { name = it },
                    // 名称可留空，保存时兜底 suggestedName；校验只强制 endpoint，因此不标必填。
                    label = stringResource(R.string.ai_provider_name),
                    singleLine = true,
                    // 原 placeholder 为建议名，仅在为空时以 supportingText 等价展示。
                    supportingText = if (name.isEmpty()) {
                        { Text(suggestedName) }
                    } else {
                        null
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = stringResource(R.string.ai_format),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                AiChoiceCapsule(
                    options = AiProviderFormat.entries.map { item ->
                        val label = stringResource(item.labelRes())
                        AiCapsuleOption(
                            value = item,
                            label = label,
                            weight = label.length.coerceAtLeast(4).toFloat(),
                        )
                    },
                    selected = format,
                    onSelect = { format = it },
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    selectedIndicatorColor = MaterialTheme.colorScheme.primary,
                ) { option, isSelected ->
                    Text(
                        text = option.label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                AppFloatingTextField(
                    value = endpoint,
                    onValueChange = { endpoint = it },
                    label = stringResource(R.string.ai_endpoint) + stringResource(R.string.ai_field_required),
                    singleLine = true,
                    isError = endpoint.isNotBlank() && !isEndpointUrlAllowed(endpoint),
                    supportingText = {
                        when {
                            endpoint.isBlank() -> Text(stringResource(R.string.ai_endpoint_hint))
                            !isEndpointUrlAllowed(endpoint) ->
                                Text(stringResource(R.string.ai_endpoint_invalid))
                            endpoint.trim().startsWith("http://", ignoreCase = true) ->
                                Text(stringResource(R.string.ai_endpoint_plain_http_hint))
                            else -> Unit
                        }
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth(),
                )
                AppFloatingTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    // 字符串本身就带「（可选）」：本地推理服务通常不校验密钥。
                    label = stringResource(R.string.ai_api_key),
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
                    // 原 placeholder 密钥提示仅在为空时展示，用条件 supportingText 保留。
                    supportingText = if (apiKey.isEmpty()) {
                        { Text(stringResource(R.string.ai_api_key_hint)) }
                    } else {
                        null
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = endpoint.isNotBlank() && isEndpointUrlAllowed(endpoint),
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
            if (editable != null && onDelete != null) {
                TextButton(
                    onClick = {
                        haptics.tap()
                        confirmingDelete = true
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
