package com.sukisu.ultra.ai

import android.os.SystemClock
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sukisu.ultra.ai.api.AiNavigationTarget
import com.sukisu.ultra.ai.api.AiSettingsFocus
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * 一整轮助手回复：思考链 + 正文 + 工具能力卡 + 操作行。
 * 与 rikkahub 的 ChatMessage 结构对齐：思考与工具先成链，正文按段输出，用量挂在末尾。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AiTurnBlockMaterial(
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
            AiThinkingChainMaterial(
                turn = turn,
                config = config,
                paused = paused,
                onOpenTool = { detailMessage = it },
            )
        }

        turn.contentMessages.forEach { message ->
            AiMarkdownMaterial(
                content = message.content,
                allowCodeExecution = config.allowCodeExecution,
                onRunCode = onRunCode,
                streaming = message.streaming,
            )
        }

        if (turn.streaming) {
            if (turn.reasoningText.isBlank() && turn.contentMessages.isEmpty()) {
                AiSlowStatusTextMaterial()
            } else {
                CircularProgressIndicator(
                    modifier = Modifier.size(14.dp),
                    strokeWidth = 2.dp,
                )
            }
        }

        if (turn.stopped) {
            Text(
                text = stringResource(R.string.ai_generation_stopped),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        // 能力开关与页面跳转必须保持可见：它们不是纯展示，藏在详情面板里用户找不到。
        turn.toolMessages.forEach { tool ->
            AiToolExtrasMaterial(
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
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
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
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = stringResource(R.string.ai_copy),
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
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
                        imageVector = Icons.Rounded.Share,
                        contentDescription = stringResource(R.string.ai_share),
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.weight(1f))
                if (config.showTokenUsage && turn.showUsage && finalAssistant.usage != null) {
                    AiUsageLineMaterial(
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
        AiToolDetailSheetMaterial(message = message, onDismiss = { detailMessage = null })
    }

    pendingRiskCapability?.let { capability ->
        val kind = capability.riskKind()
        if (kind != null) {
            AiRiskDialogMaterial(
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
        AiRiskDialogMaterial(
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
private fun AiThinkingChainMaterial(
    turn: AiTurnView,
    config: AiConfig,
    paused: Boolean,
    onOpenTool: (AiChatMessage) -> Unit,
) {
    val haptics = rememberAiHaptics()
    val scheme = MaterialTheme.colorScheme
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
    val reasoningDuration = rememberReasoningDuration(turn, paused)

    Surface(
        shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
        color = scheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .animateContentSize(animationSpec = tween(220))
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
                    tint = scheme.secondary,
                )
                Text(
                    text = if (turn.streaming && reasoningDuration <= 0L) {
                        stringResource(R.string.ai_thought_process)
                    } else {
                        stringResource(R.string.ai_thought_for, formatDurationShort(reasoningDuration))
                    },
                    style = MaterialTheme.typography.titleSmall,
                    color = scheme.secondary,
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
                        tint = scheme.onSurfaceVariant,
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
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                    // 上下各留一道同色渐隐，长思考在 100dp 内看起来是「继续滚动」而不是被硬切。
                    Box(
                        Modifier
                            .matchParentSize()
                            .background(
                                Brush.verticalGradient(
                                    0f to scheme.surfaceContainerHigh,
                                    0.18f to scheme.surfaceContainerHigh.copy(alpha = 0f),
                                    0.82f to scheme.surfaceContainerHigh.copy(alpha = 0f),
                                    1f to scheme.surfaceContainerHigh,
                                )
                            )
                    )
                }
            }

            if (hiddenCount > 0) {
                TextButton(
                    onClick = {
                        haptics.tap()
                        expanded = true
                    },
                    modifier = Modifier.heightIn(min = 28.dp),
                ) {
                    Text(
                        text = stringResource(R.string.ai_chain_expand_remaining, hiddenCount),
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
            visibleTools.forEach { tool ->
                AiToolStepMaterial(tool = tool, paused = paused, onClick = { onOpenTool(tool) })
            }
        }
    }
}

@Composable
private fun rememberReasoningDuration(turn: AiTurnView, paused: Boolean): Long {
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
    // 结算过的轮次直接累加 reasoningMs；只有正在推理的最后一条才叠加实时时长，
    // 工具执行与等待授权期间不会再把思考时间往上拉。
    val lastAssistant = remember(turn.messages) {
        turn.messages.lastOrNull { it.role == AiMessageRole.ASSISTANT }
    }
    val liveStart = lastAssistant?.startedAt ?: 0L
    val liveActive = turn.streaming && liveStart > 0L && (lastAssistant?.finishedAt ?: 0L) <= liveStart
    val live = if (liveActive) (now - liveStart - pausedTotal).coerceAtLeast(0L) else 0L
    return turn.reasoningMs + live
}

@Composable
private fun rememberToolDuration(message: AiChatMessage, paused: Boolean = false): Long {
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
private fun AiToolStepMaterial(
    tool: AiChatMessage,
    paused: Boolean,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val duration = rememberToolDuration(tool, paused)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        if (tool.streaming) {
            AiDotLoading(modifier = Modifier.size(width = 16.dp, height = 16.dp), color = scheme.secondary)
        } else {
            Icon(
                imageVector = Icons.Rounded.Terminal,
                contentDescription = null,
                modifier = Modifier.size(15.dp),
                tint = scheme.secondary,
            )
        }
        Text(
            text = tool.toolName ?: stringResource(R.string.ai_tool),
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurface,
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
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
            )
        }
        Icon(
            imageVector = Icons.Rounded.KeyboardArrowDown,
            contentDescription = stringResource(R.string.ai_tool_details_title),
            modifier = Modifier
                .size(16.dp)
                .rotate(-90f),
            tint = scheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun AiToolExtrasMaterial(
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
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = stringResource(R.string.ai_go_to_page, message.navigationTitle.orEmpty()),
                modifier = Modifier.padding(start = 6.dp),
            )
        }
    }
    message.capability?.let { capability ->
        Surface(
            shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = stringResource(R.string.ai_capability_needed),
                    style = MaterialTheme.typography.labelLarge,
                )
                Text(
                    text = stringResource(R.string.ai_capability_hint),
                    style = MaterialTheme.typography.bodySmall,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(capability.labelRes()),
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    AiExpressiveSwitch(
                        checked = config.capabilityEnabled(capability),
                        onCheckedChange = { enabled -> onCapabilityChange(capability, enabled) },
                    )
                }
                if (capability == AiCapability.ROOT) {
                    if (rootGrantedForRequest) {
                        Text(
                            text = stringResource(R.string.ai_root_granted_for_request),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    } else if (!config.allowRootAccess) {
                        TextButton(onClick = onGrantRoot) {
                            Text(stringResource(R.string.ai_root_allow_once))
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AiToolDetailSheetMaterial(
    message: AiChatMessage,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val duration = rememberToolDuration(message)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Terminal,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.secondary,
                )
                Text(
                    text = message.toolName ?: stringResource(R.string.ai_tool),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = if (message.streaming) {
                        stringResource(R.string.ai_tool_status_running)
                    } else {
                        stringResource(R.string.ai_tool_status_done)
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (duration >= 100L) {
                Text(
                    text = formatDurationShort(duration),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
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
                    style = MaterialTheme.typography.labelLarge,
                )
                SelectionContainer {
                    Text(
                        text = message.toolArguments,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 160.dp)
                            .verticalScroll(rememberScrollState()),
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            HorizontalDivider()
            Text(
                text = stringResource(R.string.ai_tool_output),
                style = MaterialTheme.typography.labelLarge,
            )
            SelectionContainer {
                Text(
                    text = message.content.ifBlank { stringResource(R.string.ai_tool_no_output) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState()),
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
