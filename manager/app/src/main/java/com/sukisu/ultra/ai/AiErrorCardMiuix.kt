package com.sukisu.ultra.ai

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.component.miuix.destructiveTextButtonColorsMiuix
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Icon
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
private fun AiErrorBadgeMiuix() {
    Box(
        modifier = Modifier
            .size(22.dp)
            .clip(CircleShape)
            .background(colorScheme.error.copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.ErrorOutline,
            contentDescription = null,
            modifier = Modifier.size(14.dp),
            tint = colorScheme.error,
        )
    }
}

@Composable
private fun AiErrorIconButtonMiuix(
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
            tint = colorScheme.onErrorContainer.copy(alpha = 0.72f),
        )
    }
}

@Composable
private fun AiErrorActionButtonMiuix(
    text: String,
    onClick: () -> Unit,
    colors: top.yukonga.miuix.kmp.basic.TextButtonColors = ButtonDefaults.textButtonColors(),
) {
    TextButton(
        text = text,
        onClick = onClick,
        minHeight = 32.dp,
        insideMargin = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
        textStyle = MiuixTheme.textStyles.body2,
        colors = colors,
    )
}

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
            modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AiErrorBadgeMiuix()
                Text(
                    text = presentation.title,
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 8.dp, end = 2.dp),
                    style = MiuixTheme.textStyles.body1,
                    fontWeight = FontWeight.Medium,
                    color = colorScheme.error,
                )
                if (presentation.canCopy) {
                    AiErrorIconButtonMiuix(
                        icon = Icons.Rounded.ContentCopy,
                        contentDescription = stringResource(R.string.ai_error_copy),
                        onClick = onCopy,
                    )
                }
                AiErrorIconButtonMiuix(
                    icon = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.ai_error_dismiss),
                    onClick = onDismiss,
                )
            }
            if (presentation.message.isNotBlank()) {
                Text(
                    text = presentation.message,
                    modifier = Modifier.padding(start = 30.dp, end = 6.dp),
                    style = MiuixTheme.textStyles.body2,
                    color = colorScheme.onErrorContainer,
                )
            }
            if (presentation.actions.isNotEmpty() || onClearAll != null) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    presentation.actions.forEach { action ->
                        AiErrorActionButtonMiuix(
                            text = aiErrorActionLabel(action),
                            onClick = { haptics.tap(); onAction(action) },
                        )
                    }
                    if (onClearAll != null) {
                        AiErrorActionButtonMiuix(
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
            modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AiErrorBadgeMiuix()
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 8.dp, end = 2.dp),
                ) {
                    Text(
                        text = presentation.title,
                        style = MiuixTheme.textStyles.body1,
                        fontWeight = FontWeight.Medium,
                        color = colorScheme.error,
                    )
                    if (!timestamp.isNullOrBlank()) {
                        Text(
                            text = timestamp,
                            style = MiuixTheme.textStyles.footnote2,
                            color = colorScheme.onErrorContainer.copy(alpha = 0.65f),
                        )
                    }
                }
                if (presentation.canCopy) {
                    AiErrorIconButtonMiuix(
                        icon = Icons.Rounded.ContentCopy,
                        contentDescription = stringResource(R.string.ai_error_copy),
                        onClick = onCopy,
                    )
                }
                AiErrorIconButtonMiuix(
                    icon = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.ai_error_dismiss),
                    onClick = onDismiss,
                )
            }
            if (presentation.message.isNotBlank()) {
                Text(
                    text = presentation.message,
                    modifier = Modifier.padding(start = 30.dp, end = 6.dp),
                    style = MiuixTheme.textStyles.body2,
                    color = colorScheme.onErrorContainer,
                )
            }
            if (presentation.retryable || presentation.actions.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (presentation.retryable && onRetry != null) {
                        AiErrorActionButtonMiuix(
                            text = stringResource(R.string.ai_error_retry),
                            onClick = { haptics.tap(); onRetry() },
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                        )
                    }
                    // RETRY 动作已由上方重试按钮承载，避免并列出现两个重试入口。
                    presentation.actions
                        .filterNot { it.target == AiErrorRecoveryTarget.RETRY }
                        .forEach { action ->
                            AiErrorActionButtonMiuix(
                                text = aiErrorActionLabel(action),
                                onClick = { haptics.tap(); onAction(action) },
                            )
                        }
                }
            }
        }
    }
}
