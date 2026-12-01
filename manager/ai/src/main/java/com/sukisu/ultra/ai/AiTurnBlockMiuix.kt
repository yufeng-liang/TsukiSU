package com.sukisu.ultra.ai

import android.os.SystemClock
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sukisu.ultra.ai.api.AiNavigationTarget
import com.sukisu.ultra.ai.api.AiSettingsFocus
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Copy
import top.yukonga.miuix.kmp.icon.extended.Share
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme

/** Miuix 版的一整轮助手回复，结构与 [AiTurnBlockMaterial] 一致。 */
@Composable
internal fun AiTurnBlockMiuix(
    turn: AiTurnView,
    config: AiConfig,
    rootGrantedForRequest: Boolean,
    isLastAssistant: Boolean,
    contextWindow: Int,
    onRegenerate: () -> Unit,
    onShareMessage: (String) -> Unit,
    onNavigate: (AiNavigationTarget) -> Unit,
    onCapabilityChange: (AiCapability, Boolean) -> Unit,
    onGrantRoot: () -> Unit,
    onRunCode: (String) -> Unit,
    paused: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val copy = rememberAiCopyText()
    val haptics = rememberAiHaptics()
    var detailMessage by remember(turn.turnId) { mutableStateOf<AiChatMessage?>(null) }
    var pendingRiskCapability by remember { mutableStateOf<AiCapability?>(null) }
    var pendingRootGrant by remember { mutableStateOf(false) }
    val finalAssistant = turn.finalAssistant
    val actionMessage = turn.contentMessages.lastOrNull { it.content.isNotBlank() }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (turn.hasThinking && (config.showThinkingContent || turn.toolMessages.isNotEmpty())) {
            AiThinkingChainMiuix(
                turn = turn,
                config = config,
                paused = paused,
                onOpenTool = { detailMessage = it },
            )
        }

        turn.contentMessages.forEach { message ->
            AiMarkdownMiuix(
                content = message.content,
                allowCodeExecution = config.allowCodeExecution,
                onRunCode = onRunCode,
                streaming = message.streaming,
            )
        }

        if (turn.streaming) {
            if (turn.reasoningText.isBlank() && turn.contentMessages.isEmpty()) {
                AiSlowStatusTextMiuix()
            } else {
                CircularProgressIndicator(
                    modifier = Modifier.size(14.dp),
                    size = 14.dp,
                    strokeWidth = 2.dp,
                )
            }
        }

        if (turn.stopped) {
            Text(
                text = stringResource(R.string.ai_generation_stopped),
                style = MiuixTheme.textStyles.footnote1,
                color = colorScheme.onSurfaceVariantSummary,
            )
        }

        turn.toolMessages.forEach { tool ->
            AiToolExtrasMiuix(
                message = tool,
                config = config,
                rootGrantedForRequest = rootGrantedForRequest,
                onNavigate = onNavigate,
                onCapabilityChange = { capability, enabled ->
                    if (!enabled) {
                        onCapabilityChange(capability, false)
                    } else if (capability.riskKind() != null) {
                        pendingRiskCapability = capability
                    } else {
                        onCapabilityChange(capability, true)
                    }
                },
                onGrantRoot = { pendingRootGrant = true },
            )
        }

        if (!turn.streaming && finalAssistant != null && isLastAssistant && actionMessage != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                if (isLastAssistant) {
                    IconButton(
                        onClick = {
                            haptics.tap()
                            onRegenerate()
                        },
                        modifier = Modifier.size(34.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = stringResource(R.string.ai_regenerate),
                            modifier = Modifier.size(18.dp),
                            tint = colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
                IconButton(
                    onClick = {
                        haptics.tap()
                        copy(actionMessage.content)
                    },
                    modifier = Modifier.size(34.dp),
                ) {
                    Icon(
                        imageVector = MiuixIcons.Copy,
                        contentDescription = stringResource(R.string.ai_copy),
                        modifier = Modifier.size(18.dp),
                        tint = colorScheme.onSurfaceVariantSummary,
                    )
                }
                IconButton(
                    onClick = {
                        haptics.tap()
                        onShareMessage(actionMessage.id)
                    },
                    modifier = Modifier.size(34.dp),
                ) {
                    Icon(
                        imageVector = MiuixIcons.Share,
                        contentDescription = stringResource(R.string.ai_share),
                        modifier = Modifier.size(18.dp),
                        tint = colorScheme.onSurfaceVariantSummary,
                    )
                }
                Spacer(Modifier.weight(1f))
                if (config.showTokenUsage && turn.showUsage && finalAssistant.usage != null) {
                    AiUsageLineMiuix(
                        message = finalAssistant,
                        toolCount = turn.toolMessages.size,
                        contextWindow = contextWindow,
                        showContinue = turn.stopped && isLastAssistant,
                        onContinue = onRegenerate,
                    )
                }
            }
        }
    }

    detailMessage?.let { message ->
        AiToolDetailDialogMiuix(message = message, onDismiss = { detailMessage = null })
    }

    pendingRiskCapability?.let { capability ->
        val kind = capability.riskKind()
        if (kind != null) {
            AiRiskDialogMiuix(
                kind = kind,
                onConfirm = {
                    pendingRiskCapability = null
                    onCapabilityChange(capability, true)
                },
                onDismiss = { pendingRiskCapability = null },
            )
        }
    }
    if (pendingRootGrant) {
        AiRiskDialogMiuix(
            kind = AiRiskKind.ROOT,
            onConfirm = {
                pendingRootGrant = false
                onGrantRoot()
            },
            onDismiss = { pendingRootGrant = false },
        )
    }
}

@Composable
private fun AiThinkingChainMiuix(
    turn: AiTurnView,
    config: AiConfig,
    paused: Boolean,
    onOpenTool: (AiChatMessage) -> Unit,
) {
    val haptics = rememberAiHaptics()
    var expanded by remember(turn.turnId) { mutableStateOf(!config.autoCloseThinking) }
    LaunchedEffect(turn.streaming, config.autoCloseThinking) {
        if (turn.streaming) {
            expanded = false
        } else {
            expanded = !config.autoCloseThinking
        }
    }
    val tools = turn.toolMessages
    val visibleTools = when {
        expanded || tools.size <= 2 || turn.pendingApproval -> tools
        else -> tools.takeLast(2)
    }
    val hiddenCount = (tools.size - visibleTools.size).coerceAtLeast(0)
    val reasoningScroll = rememberScrollState()
    val reasoningDuration = rememberReasoningDurationMiuix(turn, paused)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(colorScheme.surfaceContainerHigh)
            .animateContentSize()
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = turn.reasoningText.isNotBlank()) {
                    haptics.select()
                    expanded = !expanded
                },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = AiBulbIcon,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = colorScheme.secondary,
            )
            Text(
                text = if (turn.streaming && reasoningDuration <= 0L) {
                    stringResource(R.string.ai_thought_process)
                } else {
                    stringResource(R.string.ai_thought_for, formatDurationShort(reasoningDuration))
                },
                style = MiuixTheme.textStyles.title4,
                color = colorScheme.secondary,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .aiShimmer(turn.streaming),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (turn.reasoningText.isNotBlank()) {
                Icon(
                    imageVector = if (expanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                    contentDescription = stringResource(
                        if (expanded) R.string.ai_chain_collapse else R.string.ai_tool_expand
                    ),
                    modifier = Modifier.size(18.dp),
                    tint = colorScheme.onSurfaceVariantSummary,
                )
            }
        }

        val showPreview = config.showThinkingContent &&
            turn.reasoningText.isNotBlank() &&
            (turn.streaming || expanded)
        if (showPreview) {
            LaunchedEffect(turn.reasoningText.length) {
                if (turn.streaming) reasoningScroll.animateScrollTo(reasoningScroll.maxValue)
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 100.dp),
            ) {
                SelectionContainer {
                    Text(
                        text = turn.reasoningText,
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(reasoningScroll)
                            .padding(vertical = 2.dp),
                        style = MiuixTheme.textStyles.body2,
                        color = colorScheme.onSurfaceVariantSummary,
                    )
                }
                Box(
                    Modifier
                        .matchParentSize()
                        .background(
                            Brush.verticalGradient(
                                0f to colorScheme.surfaceContainerHigh,
                                0.18f to colorScheme.surfaceContainerHigh.copy(alpha = 0f),
                                0.82f to colorScheme.surfaceContainerHigh.copy(alpha = 0f),
                                1f to colorScheme.surfaceContainerHigh,
                            )
                        )
                )
            }
        }

        if (hiddenCount > 0) {
            TextButton(
                text = stringResource(R.string.ai_chain_expand_remaining, hiddenCount),
                onClick = {
                    haptics.tap()
                    expanded = true
                },
                modifier = Modifier.heightIn(min = 28.dp),
            )
        }
        visibleTools.forEach { tool ->
            AiToolStepMiuix(tool = tool, paused = paused, onClick = { onOpenTool(tool) })
        }
    }
}

@Composable
private fun rememberReasoningDurationMiuix(turn: AiTurnView, paused: Boolean): Long {
    var now by remember { mutableLongStateOf(SystemClock.uptimeMillis()) }
    var pausedTotal by remember(turn.turnId) { mutableLongStateOf(0L) }
    var pauseStartedAt by remember(turn.turnId) { mutableLongStateOf(0L) }
    LaunchedEffect(turn.streaming, paused, turn.reasoningStartedAt) {
        if (!turn.streaming) return@LaunchedEffect
        if (paused) {
            if (pauseStartedAt == 0L) pauseStartedAt = SystemClock.uptimeMillis()
            return@LaunchedEffect
        }
        if (pauseStartedAt > 0L) {
            pausedTotal += SystemClock.uptimeMillis() - pauseStartedAt
            pauseStartedAt = 0L
        }
        while (true) {
            now = SystemClock.uptimeMillis()
            delay(100)
        }
    }
    // 结算过的轮次直接累加 reasoningMs；只有正在推理的最后一条才叠加实时时长。
    val lastAssistant = remember(turn.messages) {
        turn.messages.lastOrNull { it.role == AiMessageRole.ASSISTANT }
    }
    val liveStart = lastAssistant?.startedAt ?: 0L
    val liveActive = turn.streaming && liveStart > 0L && (lastAssistant?.finishedAt ?: 0L) <= liveStart
    val live = if (liveActive) (now - liveStart - pausedTotal).coerceAtLeast(0L) else 0L
    return turn.reasoningMs + live
}

@Composable
private fun rememberToolDurationMiuix(message: AiChatMessage, paused: Boolean = false): Long {
    var now by remember { mutableLongStateOf(SystemClock.uptimeMillis()) }
    var pausedTotal by remember(message.id) { mutableLongStateOf(0L) }
    var pauseStartedAt by remember(message.id) { mutableLongStateOf(0L) }
    LaunchedEffect(message.streaming, paused, message.startedAt) {
        if (!message.streaming) return@LaunchedEffect
        if (paused) {
            if (pauseStartedAt == 0L) pauseStartedAt = SystemClock.uptimeMillis()
            return@LaunchedEffect
        }
        if (pauseStartedAt > 0L) {
            pausedTotal += SystemClock.uptimeMillis() - pauseStartedAt
            pauseStartedAt = 0L
        }
        while (true) {
            now = SystemClock.uptimeMillis()
            delay(100)
        }
    }
    return when {
        message.startedAt <= 0L -> 0L
        message.finishedAt > message.startedAt -> message.finishedAt - message.startedAt
        message.streaming -> (now - message.startedAt - pausedTotal).coerceAtLeast(0L)
        else -> 0L
    }
}

@Composable
private fun AiToolStepMiuix(
    tool: AiChatMessage,
    paused: Boolean,
    onClick: () -> Unit,
) {
    val duration = rememberToolDurationMiuix(tool, paused)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        if (tool.streaming) {
            AiDotLoading(modifier = Modifier.size(width = 16.dp, height = 16.dp), color = colorScheme.secondary)
        } else {
            Icon(
                imageVector = Icons.Rounded.Terminal,
                contentDescription = null,
                modifier = Modifier.size(15.dp),
                tint = colorScheme.secondary,
            )
        }
        Text(
            text = tool.toolName ?: stringResource(R.string.ai_tool),
            style = MiuixTheme.textStyles.body2,
            color = colorScheme.onSurface,
            modifier = Modifier
                .weight(1f, fill = false)
                .aiShimmer(tool.streaming),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.weight(1f))
        if (duration >= 100L) {
            Text(
                text = formatDurationShort(duration),
                style = MiuixTheme.textStyles.footnote1,
                color = colorScheme.onSurfaceVariantSummary,
            )
        }
        Icon(
            imageVector = Icons.Rounded.KeyboardArrowDown,
            contentDescription = stringResource(R.string.ai_tool_details_title),
            modifier = Modifier
                .size(16.dp)
                .rotate(-90f),
            tint = colorScheme.onSurfaceVariantSummary,
        )
    }
}

@Composable
private fun AiToolExtrasMiuix(
    message: AiChatMessage,
    config: AiConfig,
    rootGrantedForRequest: Boolean,
    onNavigate: (AiNavigationTarget) -> Unit,
    onCapabilityChange: (AiCapability, Boolean) -> Unit,
    onGrantRoot: () -> Unit,
) {
    val shotPaths = listOfNotNull(message.imagePath) + message.imagePaths
    var previewIndex by remember(message.id) { mutableStateOf<Int?>(null) }
    if (shotPaths.isNotEmpty()) {
        AiImageStrip(paths = shotPaths, onPreview = { previewIndex = it })
        AiImagePreviewHost(
            paths = shotPaths,
            initialIndex = previewIndex,
            onDismiss = { previewIndex = null },
        )
    }
    message.navigation?.let { navigation ->
        Button(
            onClick = {
                navigation.settingsFocus?.let(AiSettingsFocus::request)
                onNavigate(navigation)
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Text(stringResource(R.string.ai_go_to_page, message.navigationTitle.orEmpty()))
            }
        }
    }
    message.capability?.let { capability ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(colorScheme.tertiaryContainer)
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = stringResource(R.string.ai_capability_needed),
                style = MiuixTheme.textStyles.body1,
                color = colorScheme.onTertiaryContainer,
            )
            Text(
                text = stringResource(R.string.ai_capability_hint),
                style = MiuixTheme.textStyles.body2,
                color = colorScheme.onTertiaryContainer,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(capability.labelRes()),
                    modifier = Modifier.weight(1f),
                    style = MiuixTheme.textStyles.body2,
                    color = colorScheme.onTertiaryContainer,
                )
                Switch(
                    checked = config.capabilityEnabled(capability),
                    onCheckedChange = { enabled -> onCapabilityChange(capability, enabled) },
                )
            }
            if (capability == AiCapability.ROOT) {
                if (rootGrantedForRequest) {
                    Text(
                        text = stringResource(R.string.ai_root_granted_for_request),
                        style = MiuixTheme.textStyles.body2,
                        color = colorScheme.onTertiaryContainer,
                    )
                } else if (!config.allowRootAccess) {
                    TextButton(
                        text = stringResource(R.string.ai_root_allow_once),
                        onClick = onGrantRoot,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Composable
private fun AiToolDetailDialogMiuix(
    message: AiChatMessage,
    onDismiss: () -> Unit,
) {
    val duration = rememberToolDurationMiuix(message)
    OverlayDialog(
        show = true,
        title = message.toolName ?: stringResource(R.string.ai_tool),
        onDismissRequest = onDismiss,
        content = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 480.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (message.streaming) {
                            stringResource(R.string.ai_tool_status_running)
                        } else {
                            stringResource(R.string.ai_tool_status_done)
                        },
                        style = MiuixTheme.textStyles.footnote1,
                        color = colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.weight(1f),
                    )
                    if (duration >= 100L) {
                        Text(
                            text = formatDurationShort(duration),
                            style = MiuixTheme.textStyles.footnote1,
                            color = colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
                val shotPaths = listOfNotNull(message.imagePath) + message.imagePaths
                if (shotPaths.isNotEmpty()) {
                    var previewIndex by remember { mutableStateOf<Int?>(null) }
                    AiImageStrip(paths = shotPaths, onPreview = { previewIndex = it })
                    AiImagePreviewHost(
                        paths = shotPaths,
                        initialIndex = previewIndex,
                        onDismiss = { previewIndex = null },
                    )
                }
                if (message.toolArguments.isNotBlank()) {
                    HorizontalDivider()
                    Text(
                        text = stringResource(R.string.ai_tool_arguments),
                        style = MiuixTheme.textStyles.body2,
                    )
                    SelectionContainer {
                        Text(
                            text = message.toolArguments,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 160.dp)
                                .verticalScroll(rememberScrollState()),
                            style = MiuixTheme.textStyles.body2,
                            fontFamily = FontFamily.Monospace,
                            color = colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
                HorizontalDivider()
                Text(
                    text = stringResource(R.string.ai_tool_output),
                    style = MiuixTheme.textStyles.body2,
                )
                SelectionContainer {
                    Text(
                        text = message.content.ifBlank { stringResource(R.string.ai_tool_no_output) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 280.dp)
                            .verticalScroll(rememberScrollState()),
                        style = MiuixTheme.textStyles.body2,
                        fontFamily = FontFamily.Monospace,
                        color = colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
        },
    )
}
