package com.sukisu.ultra.ai

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.component.material.destructiveTextButtonColors

/**
 * Material 3 版错误体验增强卡片（模块④ D，已接入聊天页横幅与 ERROR 气泡）。
 *
 * 错误分类 / 可重试判定全部走 [classifyAiError]；本组件不直接碰剪贴板，
 * 复制由 [onCopy] 回调交调用方完成。现有横幅错误仍来自 state.error，ERROR 消息仍入时间线，
 * 这里只替换上屏形态，不改数据流。
 */

/** 恢复动作的本地化按钮文案；模型层保留稳定的默认 label 供纯逻辑测试与无上下文调用。 */
@Composable
internal fun aiErrorActionLabel(action: AiErrorAction): String = if (action.url.isNullOrBlank()) {
    when (action.target) {
        AiErrorRecoveryTarget.RETRY -> stringResource(R.string.ai_error_action_retry)
        AiErrorRecoveryTarget.OPEN_AI_SETTINGS -> stringResource(R.string.ai_error_action_open_ai_settings)
        AiErrorRecoveryTarget.OPEN_WRITE_PERMISSIONS -> stringResource(R.string.ai_error_action_open_write_permissions)
        AiErrorRecoveryTarget.OPEN_SEARCH_SETTINGS -> stringResource(R.string.ai_error_action_open_search_settings)
        AiErrorRecoveryTarget.OPEN_NETWORK_SETTINGS -> stringResource(R.string.ai_error_action_open_network_settings)
        AiErrorRecoveryTarget.NONE -> action.label
    }
} else {
    action.label
}

/**
 * 输入区错误横幅：分类标题 + 原始消息 + 复制 + 可行恢复动作 + 关闭；
 * 当存在多条错误时通过 [onClearAll] 暴露「全部清除」入口。
 */
@Composable
private fun AiErrorBadgeMaterial() {
    Box(
        modifier = Modifier
            .size(22.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.error.copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.ErrorOutline,
            contentDescription = null,
            modifier = Modifier.size(14.dp),
            tint = MaterialTheme.colorScheme.error,
        )
    }
}

@Composable
private fun AiErrorIconButtonMaterial(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
) {
    val haptics = rememberAiHaptics()
    // 紧凑错误卡：点击区收到 32dp，避免 48dp 热区把整张卡片撑高。
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button) {
                haptics.tap()
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            modifier = Modifier.size(16.dp),
            tint = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.72f),
        )
    }
}

@Composable
private fun AiErrorActionButtonMaterial(
    text: String,
    onClick: () -> Unit,
    colors: androidx.compose.material3.ButtonColors = ButtonDefaults.textButtonColors(),
) {
    TextButton(
        onClick = onClick,
        modifier = Modifier.height(32.dp),
        contentPadding = PaddingValues(horizontal = 8.dp),
        colors = colors,
    ) {
        Text(text = text, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
internal fun AiErrorBannerMaterial(
    message: String,
    onCopy: () -> Unit,
    onAction: (AiErrorAction) -> Unit,
    onDismiss: () -> Unit,
    onClearAll: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val presentation = classifyAiError(message)
    val haptics = rememberAiHaptics()
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AiErrorBadgeMaterial()
                Text(
                    text = presentation.title,
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 8.dp, end = 2.dp),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.error,
                )
                if (presentation.canCopy) {
                    AiErrorIconButtonMaterial(
                        icon = Icons.Rounded.ContentCopy,
                        contentDescription = stringResource(R.string.ai_error_copy),
                        onClick = onCopy,
                    )
                }
                AiErrorIconButtonMaterial(
                    icon = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.ai_error_dismiss),
                    onClick = onDismiss,
                )
            }
            if (presentation.message.isNotBlank()) {
                Text(
                    text = presentation.message,
                    modifier = Modifier.padding(start = 30.dp, end = 6.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
            if (presentation.actions.isNotEmpty() || onClearAll != null) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    presentation.actions.forEach { action ->
                        AiErrorActionButtonMaterial(
                            text = aiErrorActionLabel(action),
                            onClick = { haptics.tap(); onAction(action) },
                        )
                    }
                    if (onClearAll != null) {
                        AiErrorActionButtonMaterial(
                            text = stringResource(R.string.ai_error_clear_all),
                            onClick = { haptics.tap(); onClearAll() },
                            colors = destructiveTextButtonColors(),
                        )
                    }
                }
            }
        }
    }
}

/**
 * 时间线 ERROR 气泡卡：分类标题 + 原始消息 + 复制 + 关闭；
 * 仅当错误可重试且调用方提供了 [onRetry] 时才显示重试按钮，避免把配置 / 权限 / 内容类错误误导成可重试。
 */
@Composable
internal fun AiInlineErrorCardMaterial(
    message: String,
    timestamp: String? = null,
    onCopy: () -> Unit,
    onRetry: (() -> Unit)? = null,
    onAction: (AiErrorAction) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val presentation = classifyAiError(message)
    val haptics = rememberAiHaptics()
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AiErrorBadgeMaterial()
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 8.dp, end = 2.dp),
                ) {
                    Text(
                        text = presentation.title,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.error,
                    )
                    if (!timestamp.isNullOrBlank()) {
                        Text(
                            text = timestamp,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.65f),
                        )
                    }
                }
                if (presentation.canCopy) {
                    AiErrorIconButtonMaterial(
                        icon = Icons.Rounded.ContentCopy,
                        contentDescription = stringResource(R.string.ai_error_copy),
                        onClick = onCopy,
                    )
                }
                AiErrorIconButtonMaterial(
                    icon = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.ai_error_dismiss),
                    onClick = onDismiss,
                )
            }
            if (presentation.message.isNotBlank()) {
                Text(
                    text = presentation.message,
                    modifier = Modifier.padding(start = 30.dp, end = 6.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
            if (presentation.retryable || presentation.actions.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (presentation.retryable && onRetry != null) {
                        FilledTonalButton(
                            onClick = { haptics.tap(); onRetry() },
                            modifier = Modifier.height(32.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = stringResource(R.string.ai_error_retry),
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                    }
                    // RETRY 动作已由上方重试按钮承载，避免并列出现两个重试入口。
                    presentation.actions
                        .filterNot { it.target == AiErrorRecoveryTarget.RETRY }
                        .forEach { action ->
                            AiErrorActionButtonMaterial(
                                text = aiErrorActionLabel(action),
                                onClick = { haptics.tap(); onAction(action) },
                            )
                        }
                }
            }
        }
    }
}
