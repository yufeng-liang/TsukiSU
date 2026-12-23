package com.sukisu.ultra.ai

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.component.miuix.destructiveTextButtonColorsMiuix
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme

/**
 * miuix 版错误体验增强卡片（模块④ D，已接入聊天页横幅与 ERROR 气泡）。
 *
 * 与 Material 版一一对应：分类 / 可重试走 [classifyAiError]；不直接碰剪贴板，
 * 复制由 [onCopy] 回调交调用方完成。现有横幅错误仍来自 state.error，ERROR 消息仍入时间线。
 */

/**
 * 输入区错误横幅：分类标题 + 原始消息 + 复制 + 可行恢复动作 + 关闭；
 * 多条错误时通过 [onClearAll] 暴露「全部清除」入口。
 */
@Composable
internal fun AiErrorBannerMiuix(
    message: String,
    onCopy: () -> Unit,
    onAction: (AiErrorAction) -> Unit,
    onDismiss: () -> Unit,
    onClearAll: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val presentation = classifyAiError(message)
    val haptics = rememberAiHaptics()
    AiAppCard(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.defaultColors(color = colorScheme.errorContainer),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = presentation.title,
                        style = MiuixTheme.textStyles.title4,
                        color = colorScheme.error,
                    )
                    if (presentation.message.isNotBlank()) {
                        Text(
                            text = presentation.message,
                            style = MiuixTheme.textStyles.body2,
                            color = colorScheme.error,
                        )
                    }
                }
                if (presentation.canCopy) {
                    IconButton(onClick = { haptics.tap(); onCopy() }) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = stringResource(R.string.ai_error_copy),
                            modifier = Modifier.size(18.dp),
                            tint = colorScheme.error,
                        )
                    }
                }
                IconButton(onClick = { haptics.tap(); onDismiss() }) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.ai_error_dismiss),
                        modifier = Modifier.size(18.dp),
                        tint = colorScheme.error,
                    )
                }
            }
            if (presentation.actions.isNotEmpty() || onClearAll != null) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    presentation.actions.forEach { action ->
                        TextButton(
                            text = aiErrorActionLabel(action),
                            onClick = { haptics.tap(); onAction(action) },
                        )
                    }
                    if (onClearAll != null) {
                        TextButton(
                            text = stringResource(R.string.ai_error_clear_all),
                            onClick = { haptics.tap(); onClearAll() },
                            colors = destructiveTextButtonColorsMiuix(),
                        )
                    }
                }
            }
        }
    }
}

/**
 * 时间线 ERROR 气泡卡：分类标题 + 原始消息 + 复制 + 关闭；
 * 仅当错误可重试且调用方提供了 [onRetry] 时才显示重试按钮，避免误导。
 */
@Composable
internal fun AiInlineErrorCardMiuix(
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
    AiAppCard(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.defaultColors(color = colorScheme.errorContainer),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = presentation.title,
                        style = MiuixTheme.textStyles.title4,
                        color = colorScheme.error,
                    )
                    if (presentation.message.isNotBlank()) {
                        Text(
                            text = presentation.message,
                            style = MiuixTheme.textStyles.body1,
                            color = colorScheme.error,
                        )
                    }
                    if (!timestamp.isNullOrBlank()) {
                        Text(
                            text = timestamp,
                            style = MiuixTheme.textStyles.body2,
                            color = colorScheme.onErrorContainer,
                        )
                    }
                }
                if (presentation.canCopy) {
                    IconButton(onClick = { haptics.tap(); onCopy() }) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = stringResource(R.string.ai_error_copy),
                            modifier = Modifier.size(18.dp),
                            tint = colorScheme.error,
                        )
                    }
                }
                IconButton(onClick = { haptics.tap(); onDismiss() }) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.ai_error_dismiss),
                        modifier = Modifier.size(18.dp),
                        tint = colorScheme.error,
                    )
                }
            }
            if (presentation.retryable || presentation.actions.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (presentation.retryable && onRetry != null) {
                        TextButton(
                            text = stringResource(R.string.ai_error_retry),
                            onClick = { haptics.tap(); onRetry() },
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                        )
                    }
                    // RETRY 动作已由上方重试按钮承载，避免并列出现两个重试入口。
                    presentation.actions
                        .filterNot { it.target == AiErrorRecoveryTarget.RETRY }
                        .forEach { action ->
                            TextButton(
                                text = aiErrorActionLabel(action),
                                onClick = { haptics.tap(); onAction(action) },
                            )
                        }
                }
            }
        }
    }
}
