package com.sukisu.ultra.ai

import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sukisu.ultra.ai.api.AiNavigationTarget
import com.sukisu.ultra.ai.api.AiModuleFlashState
import com.sukisu.ultra.ai.api.AiSettingsFocus
import kotlinx.coroutines.delay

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
    /** 宿主当前的刷入状态；只有 id 与本条工具消息的 flashId 相同才渲染卡片。 */
    flashState: AiModuleFlashState? = null,
    flashSoftReboot: Boolean = false,
    /** 已经清理过残留的刷入任务 id：这些卡片上的「卸载残留」要显示成不可点的「已清理」。 */
    flashCleanedIds: Set<String> = emptySet(),
    /** 点历史卡片时把快照接管成当前状态，浮层与「卸载残留」才读得到模块 id。 */
    onFlashAdopt: (AiModuleFlashState) -> Unit = {},
    onFlashOpen: () -> Unit = {},
    onFlashReboot: () -> Unit = {},
    onFlashUninstall: (String) -> Unit = {},
    onFlashAsk: () -> Unit = {},
    onFlashCancel: () -> Unit = {},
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
    // 数据层 streaming 转 false 后，正文逐字动画还要跑几百毫秒；操作行必须等显示层追平再出现，
    // 否则「复制/分享」会比最后几个字先冒出来。初始为 true，历史消息不挂回调，视为已追平。
    var contentSettled by remember(turn.turnId) { mutableStateOf(true) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if ((turn.reasoningText.isNotBlank() || turn.reasoningMs > 0L || turn.toolMessages.isNotEmpty()) &&
            (config.showThinkingContent || turn.toolMessages.isNotEmpty())
        ) {
            AiThinkingChainMaterial(
                turn = turn,
                config = config,
                paused = paused,
                onOpenTool = { detailMessage = it },
            )
        }

        turn.contentMessages.forEachIndexed { index, message ->
            AiMarkdownMaterial(
                content = message.content,
                allowCodeExecution = config.allowCodeExecution,
                onRunCode = onRunCode,
                streaming = message.streaming,
                // 只让最后一条正文上报：历史消息若也上报，会把门控永久卡在未追平状态。
                onStreamingSettled = if (index == turn.contentMessages.lastIndex) {
                    { settled -> contentSettled = settled }
                } else {
                    null
                },
            )
        }

        if (turn.streaming) {
            if (turn.reasoningText.isBlank() && turn.contentMessages.none { it.content.isNotBlank() }) {
                AiSlowStatusTextMaterial()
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
                flashState = flashState,
                flashSoftReboot = flashSoftReboot,
                flashCleanedIds = flashCleanedIds,
                onFlashAdopt = onFlashAdopt,
                onFlashOpen = onFlashOpen,
                onFlashReboot = onFlashReboot,
                onFlashUninstall = onFlashUninstall,
                onFlashAsk = onFlashAsk,
                onFlashCancel = onFlashCancel,
            )
        }

        // 历史轮次也保留复制/分享与用量行，只有「重新生成」继续限定最后一条。
        if (!turn.streaming && contentSettled && finalAssistant != null && actionMessage != null) {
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

private val AiChainRailWidth = 22.dp
private val AiChainTrailingWidth = 16.dp

// 左侧纵向时间线轨道：竖线穿过每个步骤，首尾节点不画多余线段。
@Composable
private fun AiChainRailMaterial(
    first: Boolean,
    last: Boolean,
    content: @Composable () -> Unit,
) {
    val lineColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
    Box(
        modifier = Modifier
            .width(AiChainRailWidth)
            .fillMaxHeight()
            .drawBehind {
                val centerX = size.width / 2f
                val centerY = 9.dp.toPx()
                val nodeHalf = 8.dp.toPx()
                val stroke = 1.dp.toPx()
                if (!first) {
                    drawLine(lineColor, Offset(centerX, 0f), Offset(centerX, centerY - nodeHalf), stroke)
                }
                if (!last) {
                    drawLine(lineColor, Offset(centerX, centerY + nodeHalf), Offset(centerX, size.height), stroke)
                }
            },
        contentAlignment = Alignment.TopCenter,
    ) {
        Box(
            modifier = Modifier.padding(top = 1.dp).size(16.dp),
            contentAlignment = Alignment.Center,
        ) {
            content()
        }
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
    var expanded by remember(turn.turnId) { mutableStateOf(turn.streaming || !config.autoCloseThinking) }
    LaunchedEffect(turn.streaming, config.autoCloseThinking) {
        // 流式生成时保持展开，结束后再按 autoCloseThinking 决定默认折叠状态。
        expanded = if (turn.streaming) true else !config.autoCloseThinking
    }
    val tools = turn.toolMessages
    val hasReasoning = turn.reasoningText.isNotBlank() || turn.reasoningMs > 0L
    val thinkingStepCount = if (hasReasoning) 1 else 0
    val totalSteps = thinkingStepCount + tools.size
    // 与 rikkahub 一致：包含思考步骤在内超过两步才折叠，折叠时只保留最后两步。
    val canCollapse = totalSteps > 2
    val visibleStart = if (expanded || !canCollapse) 0 else totalSteps - 2
    val visibleTools = tools.filterIndexed { index, _ -> thinkingStepCount + index >= visibleStart }
    val showThinkingStep = hasReasoning && visibleStart == 0
    val hiddenCount = if (expanded || !canCollapse) 0 else totalSteps - 2
    val reasoningDuration = rememberReasoningDuration(turn, paused)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(animationSpec = tween(220)),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        // 只有步骤超过两步时才显示折叠控制；单个思考步骤不再额外加一行摘要。
        if (canCollapse) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable {
                        haptics.select()
                        expanded = !expanded
                    }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier.width(AiChainRailWidth),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (expanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = scheme.primary,
                    )
                }
                Text(
                    text = if (expanded) {
                        stringResource(R.string.ai_chain_collapse)
                    } else {
                        stringResource(R.string.ai_chain_expand_remaining, hiddenCount)
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        if (totalSteps > 0) {
            Column {
                if (showThinkingStep && hasReasoning) {
                    AiThinkingStepMaterial(
                        turn = turn,
                        config = config,
                        expanded = expanded,
                        first = true,
                        last = visibleTools.isEmpty(),
                        reasoningDuration = reasoningDuration,
                        onToggle = {
                            haptics.tap()
                            expanded = !expanded
                        },
                    )
                }
                visibleTools.forEachIndexed { index, tool ->
                    AiToolStepMaterial(
                        tool = tool,
                        paused = paused,
                        first = !(showThinkingStep && hasReasoning) && index == 0,
                        last = index == visibleTools.lastIndex,
                        onClick = { onOpenTool(tool) },
                    )
                }
            }
        }
    }
}

@Composable
private fun AiThinkingStepMaterial(
    turn: AiTurnView,
    config: AiConfig,
    expanded: Boolean,
    first: Boolean,
    last: Boolean,
    reasoningDuration: Long,
    onToggle: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val reasoningScroll = rememberScrollState()
    // 流光只在「这段思考自身还在生成」时出现：turn.streaming 表示整轮回复还在流式输出，
    // 正文一开始吐字思考就已经结束，标题必须立刻静止，否则会一直闪到整轮结束。
    val lastAssistant = remember(turn.messages) {
        turn.messages.lastOrNull { it.role == AiMessageRole.ASSISTANT }
    }
    // 等用户审批工具时模型并没有在思考，标题不该继续流光；正文一吐字也算思考结束。
    val reasoningLive = lastAssistant?.let {
        it.streaming && it.startedAt > 0L && it.content.isBlank() && !turn.pendingApproval
    } == true
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
        verticalAlignment = Alignment.Top,
    ) {
        AiChainRailMaterial(first = first, last = last) {
            Icon(
                imageVector = AiBulbIcon,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = scheme.secondary,
            )
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 7.dp, bottom = 6.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onToggle)
                    .padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = stringResource(
                        R.string.ai_chain_thinking_done,
                        formatDurationShort(reasoningDuration),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurface,
                    modifier = Modifier
                        .weight(1f)
                        .aiShimmer(reasoningLive, scheme.onSurface),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Box(
                    modifier = Modifier.width(AiChainTrailingWidth),
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    if (turn.reasoningText.isNotBlank()) {
                        Icon(
                            imageVector = if (expanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                            contentDescription = stringResource(if (expanded) R.string.ai_chain_collapse else R.string.ai_tool_expand),
                            modifier = Modifier.size(16.dp),
                            tint = scheme.onSurfaceVariant,
                        )
                    }
                }
            }
            if (expanded && config.showThinkingContent && turn.reasoningText.isNotBlank()) {
                LaunchedEffect(turn.reasoningText.length) {
                    if (reasoningLive) reasoningScroll.animateScrollTo(reasoningScroll.maxValue)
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
                                // 思考区滚到边缘后吃掉手势，避免外层聊天列表跟着滑动。
                                .consumeScrollAtEdge(reasoningScroll)
                                .verticalScroll(reasoningScroll)
                                .padding(vertical = 2.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                }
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
    first: Boolean,
    last: Boolean,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val duration = rememberToolDuration(tool, paused)
    val denied = isToolDenied(tool)
    val statusRes = aiToolStatusRes(tool)
    val statusColor = when {
        denied -> scheme.error
        tool.streaming -> scheme.secondary
        else -> scheme.onSurfaceVariant
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
        verticalAlignment = Alignment.Top,
    ) {
        AiChainRailMaterial(first = first, last = last) {
            if (tool.streaming) {
                AiDotLoading(
                    modifier = Modifier.size(width = 14.dp, height = 14.dp),
                    color = scheme.secondary,
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.Terminal,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                    tint = if (denied) scheme.error else scheme.secondary,
                )
            }
        }
        Row(
            modifier = Modifier
                .weight(1f)
                .padding(start = 7.dp)
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onClick)
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = tool.toolName ?: stringResource(R.string.ai_tool),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurface,
                    modifier = Modifier.aiShimmer(tool.streaming, scheme.onSurface),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = stringResource(statusRes),
                        style = MaterialTheme.typography.labelSmall,
                        color = statusColor,
                        modifier = Modifier.aiShimmer(tool.streaming, statusColor),
                    )
                    if (duration >= 100L) {
                        Text(
                            text = "· " + formatDurationShort(duration),
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                }
            }
            Box(
                modifier = Modifier.width(AiChainTrailingWidth),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = stringResource(R.string.ai_tool_details_title),
                    modifier = Modifier.size(16.dp).rotate(-90f),
                    tint = scheme.onSurfaceVariant,
                )
            }
        }
    }
}

private fun isToolDenied(message: AiChatMessage): Boolean =
    message.content.startsWith(AI_DENIED_MESSAGE)

private fun aiToolStatusRes(message: AiChatMessage): Int = when {
    isToolDenied(message) -> R.string.ai_tool_status_denied
    message.streaming -> R.string.ai_tool_status_running
    else -> R.string.ai_tool_status_done
}

@Composable
private fun AiToolExtrasMaterial(
    message: AiChatMessage,
    config: AiConfig,
    rootGrantedForRequest: Boolean,
    onNavigate: (AiNavigationTarget) -> Unit,
    onCapabilityChange: (AiCapability, Boolean) -> Unit,
    onGrantRoot: () -> Unit,
    /** 刷入状态与回调；由调用方从 ViewModel 传进来。 */
    flashState: AiModuleFlashState? = null,
    flashSoftReboot: Boolean = false,
    flashCleanedIds: Set<String> = emptySet(),
    onFlashAdopt: (AiModuleFlashState) -> Unit = {},
    onFlashOpen: () -> Unit = {},
    onFlashReboot: () -> Unit = {},
    onFlashUninstall: (String) -> Unit = {},
    onFlashAsk: () -> Unit = {},
    onFlashCancel: () -> Unit = {},
) {
    val shotPaths = listOfNotNull(message.imagePath) + message.imagePaths
    var previewIndex by remember(message.id) { mutableStateOf<Int?>(null) }
    // 刷入卡片：宿主状态里的任务 id 与这条工具消息记下的 flashId 相同才画，
    // 否则刷新历史时会拿当前任务的状态去渲染旧消息。
    val live = flashState?.takeIf { it.id == message.flashId }
    // 宿主状态只活在进程内存里，进程被回收后重进会话就查不到这条任务；
    // 这时退回消息里落盘的终态快照，卡片仍然画得出来。
    val flash = live ?: message.flashSnapshot?.toFlashState()
    // 卡片是任务跑起来之后才出现的，原来直接 if 插入会让下面内容瞬间顶开一截；
    // 这里做纵向展开 + 淡入。历史消息首次组合时 visible 已经是 true，不会重放动画。
    // 收起时内容要留最后一次的卡片：跟着 flash 一起变 null 的话内容先空掉，收起动画来不及演。
    // 用普通数组做持有器而不是 snapshot state：在组合期写 state 会多触发一轮重组。
    val lastFlash = remember(message.id) { arrayOfNulls<AiModuleFlashState>(1) }
    if (flash != null) lastFlash[0] = flash
    AnimatedVisibility(
        visible = flash != null,
        enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut(),
    ) {
        (flash ?: lastFlash[0])?.let { state ->
            // 点历史卡片上的按钮时先把它接管成当前状态，浮层与「卸载残留」才读得到模块 id。
            val adopt = { if (live == null) onFlashAdopt(state) }
            AiModuleFlashCardMaterial(
                state = state,
                softReboot = flashSoftReboot,
                onOpen = { adopt(); onFlashOpen() },
                onReboot = onFlashReboot,
                onUninstall = { moduleId -> adopt(); onFlashUninstall(moduleId) },
                onAsk = { adopt(); onFlashAsk() },
                onCancel = onFlashCancel,
                // 这条工具消息记下的刷入任务清理过了，按钮就换成不可点的「已清理」。
                cleaned = message.flashId != null && message.flashId in flashCleanedIds,
            )
        }
    }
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
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        dragHandle = { AiCompactSheetDragHandle() },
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
                    text = stringResource(aiToolStatusRes(message)),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isToolDenied(message)) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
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
