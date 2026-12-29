package com.sukisu.ultra.ai

import com.sukisu.ultra.ui.component.miuix.MiuixAnimatedOverlayDialog
import com.sukisu.ultra.R

import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter

import com.sukisu.ultra.ui.component.RevealAnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.launch
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.sukisu.ultra.ai.api.AiNavigationTarget
import com.sukisu.ultra.ai.api.AiModuleFlashState
import com.sukisu.ultra.ai.api.AiSettingsFocus
import com.sukisu.ultra.ai.host.ManagerAiTarget
import com.sukisu.ultra.ui.navigation3.Route
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.squircle.squircleSurface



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
    /** 多张助手/工具图片时打开多选分享弹窗。 */
    onShareImages: (List<String>) -> Unit = {},
    onNavigate: (AiNavigationTarget) -> Unit,
    onCapabilityChange: (AiCapability, Boolean) -> Unit,
    onGrantRoot: () -> Unit,
    /** 权限卡片上点「暂不开启」：结束本次等待，把拒绝结果交回模型。 */
    onDeclineCapability: () -> Unit = {},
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
    val context = LocalContext.current
    // 本轮网页来源 + 帮助引用合并成底部参考引用；条目按当前语言从内置帮助资产解析。
    val citationItems = remember(context, turn.sources, turn.helpCitations) {
        buildAiCitationItems(context, turn.sources, turn.helpCitations)
    }
    val scope = rememberCoroutineScope()
    val exportArtifact = rememberAiArtifactExporter(context)
    var detailMessage by remember(turn.turnId) { mutableStateOf<AiChatMessage?>(null) }
    // 风险/根授权弹窗状态同样按轮次 key：续发/重生成换轮次后不带上一轮的弹窗残留。
    var pendingRiskCapability by remember(turn.turnId) { mutableStateOf<AiCapability?>(null) }
    var pendingRootGrant by remember(turn.turnId) { mutableStateOf(false) }
    val finalAssistant = turn.finalAssistant
    val actionMessage = turn.contentMessages.lastOrNull { it.content.isNotBlank() }
    val assistantShareImages = remember(turn.messages) {
        collectShareableImages(turn.messages.filter { it.role != AiMessageRole.USER })
    }
    // 数据层 streaming 转 false 后，正文逐字动画还要跑几百毫秒；操作行必须等显示层追平再出现，
    // 否则「复制/分享」会比最后几个字先冒出来。初始为 true，历史消息不挂回调，视为已追平。
    var contentSettled by remember(turn.turnId) { mutableStateOf(true) }
    // 整轮共用一个 100ms 心跳，所有思维块与工具步骤共用；时长文字下沉到叶子后不再整链重组。
    val elapsedClock = rememberAiElapsedClock(turn.streaming && !paused)
    val lastContentKey = remember(turn.blocks) {
        turn.blocks.filterIsInstance<AiTurnBlock.Content>().lastOrNull()?.key
    }
    val onCapabilityToggle: (AiCapability, Boolean) -> Unit = { capability, enabled ->
        if (!enabled) {
            onCapabilityChange(capability, false)
        } else if (capability.riskKind() != null) {
            pendingRiskCapability = capability
        } else {
            onCapabilityChange(capability, true)
        }
    }
    val onRootGrantRequest: () -> Unit = { pendingRootGrant = true }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // 按 rikkahub 的分组粒度顺序渲染：思维块与正文块交错，不再整轮聚合成「一条链 + 全部正文」。
        turn.blocks.forEach { block ->
            key(block.key) {
                when (block) {
                    is AiTurnBlock.Thinking -> {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            AiThinkingChainMiuix(
                                block = block,
                                tailStreaming = turn.streaming &&
                                    turn.blocks.lastOrNull()?.key == block.key,
                                config = config,
                                paused = paused,
                                clock = elapsedClock,
                                onOpenTool = { detailMessage = it },
                            )
                            // 能力开关与页面跳转必须保持可见；工具附加区默认（after_text）抽到整轮
                            // 正文之后统一渲染（turn.trailingCards），不会被后续长正文顶到上面；
                            // 模型显式传 before_text 时才留在所属思维块内、正文之前。
                            block.steps.forEach { step ->
                                if (step is AiThinkingStep.Tool &&
                                    step.message.cardPlacement != AiCardPlacement.AFTER_TEXT &&
                                    step.message.effectiveCardId() !in turn.placedCardIds
                                ) {
                                    key(step.key) {
                                        AiToolExtrasMiuix(
                                            message = step.message,
                                            config = config,
                                            rootGrantedForRequest = rootGrantedForRequest,
                                            onNavigate = onNavigate,
                                            onCapabilityChange = onCapabilityToggle,
                                            onGrantRoot = onRootGrantRequest,
                                            onDeclineCapability = onDeclineCapability,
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
                                }
                            }
                        }
                    }
                    is AiTurnBlock.Content -> {
                        // 正文按 `[[ui_card:<id>]]` 切成「文本 / 卡片」片段：标记所在位置渲染对应工具卡，
                        // 标记本身不显示；没写标记的卡片仍由下方 trailingCardGroups 默认放回复底部。
                        val segments = turn.contentSegments[block.key]
                            ?: listOf(AiContentSegment.Markdown(block.text, 0))
                        val lastMarkdownIndex = segments.indexOfLast { it is AiContentSegment.Markdown }
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            segments.forEachIndexed { index, segment ->
                                when (segment) {
                                    is AiContentSegment.Markdown -> {
                                        if (segment.text.isNotBlank()) {
                                            val isLastMarkdown = index == lastMarkdownIndex
                                            key(block.key + ":" + segment.key + ":md") {
                                                AiMarkdownMiuix(
                                                    content = rememberAiLinkedCitations(segment.text, turn.sources),
                                                    allowCodeExecution = config.allowCodeExecution,
                                                    onRunCode = onRunCode,
                                                    // 只有最后一段正文还在流式；前面已经闭合的段落按历史渲染。
                                                    streaming = block.streaming && isLastMarkdown,
                                                    // 只让最后一个正文块的最后一段上报，避免门控永久卡在未追平状态。
                                                    onStreamingSettled = if (
                                                        block.key == lastContentKey && isLastMarkdown
                                                    ) {
                                                        { settled -> contentSettled = settled }
                                                    } else {
                                                        null
                                                    },
                                                )
                                            }
                                        }
                                    }

                                    is AiContentSegment.Cards -> {
                                        key(block.key + ":" + segment.key) {
                                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                segment.group.messages.forEach { message ->
                                                    key("marker-card:${segment.group.cardId}:${message.id}") {
                                                        AiToolExtrasMiuix(
                                                            message = message,
                                                            config = config,
                                                            rootGrantedForRequest = rootGrantedForRequest,
                                                            onNavigate = onNavigate,
                                                            onCapabilityChange = onCapabilityToggle,
                                                            onGrantRoot = onRootGrantRequest,
                                                            onDeclineCapability = onDeclineCapability,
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
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 默认为底部兜底的工具卡片（after_text 且正文里没写定位标记）：排在整轮正文之后、
        // 来源卡/操作行之前，按 cardId 合并分组，保证同一张卡只渲染一次。
        turn.trailingCardGroups.forEach { group ->
            key("card-group:" + group.cardId) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    group.messages.forEach { message ->
                        key("card:${group.cardId}:${message.id}") {
                            AiToolExtrasMiuix(
                                message = message,
                                config = config,
                                rootGrantedForRequest = rootGrantedForRequest,
                                onNavigate = onNavigate,
                                onCapabilityChange = onCapabilityToggle,
                                onGrantRoot = onRootGrantRequest,
                                onDeclineCapability = onDeclineCapability,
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
                    }
                }
            }
        }

        if (turn.streaming) {
            if (turn.reasoningText.isBlank() && turn.contentMessages.none { it.content.isNotBlank() }) {
                AiSlowStatusTextMiuix()
            }
        }

        if (turn.stopped) {
            Text(
                text = stringResource(R.string.ai_generation_stopped),
                style = MiuixTheme.textStyles.footnote1,
                color = colorScheme.onSurfaceVariantSummary,
            )
        }

        if (citationItems.isNotEmpty()) {
            AiCitationSourcesCardMiuix(
                items = citationItems,
                onOpenUrl = { url ->
                    haptics.tap()
                    if (!openAiExternalUrl(context, url)) {
                        android.widget.Toast.makeText(
                            context,
                            context.getString(R.string.ai_citation_open_failed),
                            android.widget.Toast.LENGTH_SHORT,
                        ).show()
                    }
                },
                onOpenHelp = { item ->
                    haptics.tap()
                    // 帮助来源保留跳转能力：有对应页面/设置锚点就直接前往，否则打开应用使用帮助页。
                    val target = item.helpEntry?.let { HelpToolGroup.targetFor(it.target) }
                        ?: ManagerAiTarget.Push(Route.AppHelp())
                    onNavigate(target)
                },
                modifier = Modifier.fillMaxWidth(),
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
                            tint = colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
                IconButton(
                    onClick = {
                        haptics.tap()
                        copy(readableAssistantCopyText(stripAiCardMarkers(actionMessage.content)))
                    },
                    modifier = Modifier.size(34.dp),
                ) {
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Copy),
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
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Share),
                        contentDescription = stringResource(R.string.ai_share),
                        modifier = Modifier.size(18.dp),
                        tint = colorScheme.onSurfaceVariantSummary,
                    )
                }
                if (assistantShareImages.size > 1) {
                    IconButton(
                        onClick = {
                            haptics.tap()
                            onShareImages(assistantShareImages)
                        },
                        modifier = Modifier.size(34.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PhotoLibrary,
                            contentDescription = stringResource(R.string.ai_share_images_multi),
                            modifier = Modifier.size(18.dp),
                            tint = colorScheme.onSurfaceVariantSummary,
                        )
                    }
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

    var lastDetailMessage by remember { mutableStateOf(detailMessage) }
    if (detailMessage != null) lastDetailMessage = detailMessage
    lastDetailMessage?.let { message ->
        AiToolDetailDialogMiuix(
            show = detailMessage != null,
            message = message,
            onDismiss = { detailMessage = null },
            onOpenArtifact = { artifact ->
                scope.launch {
                    if (!openAiArtifact(context, artifact)) {
                        android.widget.Toast.makeText(
                            context,
                            context.getString(R.string.ai_artifact_unavailable),
                            android.widget.Toast.LENGTH_SHORT,
                        ).show()
                    }
                }
            },
            onShareArtifact = { artifact ->
                scope.launch {
                    if (!shareAiArtifact(context, artifact)) {
                        android.widget.Toast.makeText(
                            context,
                            context.getString(R.string.ai_artifact_unavailable),
                            android.widget.Toast.LENGTH_SHORT,
                        ).show()
                    }
                }
            },
            onExportArtifact = exportArtifact,
        )
    }

    var lastRiskCapability by remember { mutableStateOf(pendingRiskCapability) }
    var lastRiskKind by remember { mutableStateOf(lastRiskCapability?.riskKind()) }
    if (pendingRiskCapability != null) {
        val capability = pendingRiskCapability
        if (capability?.riskKind() != null) {
            lastRiskCapability = capability
            lastRiskKind = capability.riskKind()
        }
    }
    val riskCapability = lastRiskCapability
    val riskKind = lastRiskKind
    if (riskCapability != null && riskKind != null) {
        AiRiskDialogMiuix(
            show = pendingRiskCapability != null && pendingRiskCapability?.riskKind() != null,
            kind = riskKind,
            onConfirm = {
                pendingRiskCapability = null
                onCapabilityChange(riskCapability, true)
            },
            onDismiss = { pendingRiskCapability = null },
        )
    }
    AiRiskDialogMiuix(
        show = pendingRootGrant,
        kind = AiRiskKind.ROOT,
        onConfirm = {
            pendingRootGrant = false
            onGrantRoot()
        },
        onDismiss = { pendingRootGrant = false },
    )
}

private val AiChainRailWidth = 22.dp
private val AiChainTrailingWidth = 16.dp
private val AiChainNodeSize = 16.dp
// 标题行本身的上下内边距，节点中心要加上它才能和标题第一行对齐。
private val AiThinkingTitleVerticalPadding = 2.dp
private val AiToolTitleVerticalPadding = 4.dp

// 左侧纵向时间线轨道：竖线穿过每个步骤，首尾节点不画多余线段。
//
// 这里用两子 Layout 自己摆位：节点和正文各测一次，正文高度就是整行高度。
// 旧写法让轨道 fillMaxHeight() 撑满，外层 Row 就必须挂 height(IntrinsicSize.Min)，
// 等于每帧多一次内在测量（正文是多行文本，代价不低）；改成 Layout 后这次测量彻底消失。
//
// nodeCenterY 由调用方按「标题第一行行高 / 2 + 标题行顶部内边距」算好传进来：
// 以前写死 9dp，只能保证节点在轨道里居中，和标题文字（尤其是两行工具卡）对不齐。
// 标题行顶对齐（Row = Top）：标题/工具名第一行始终从 Row 顶部开始，
// nodeCenterY = 顶部内边距 + 首行行高/2 在任何字号、换行情况下都精确；右侧箭头单独垂直居中。
@Composable
private fun AiChainStepMiuix(
    first: Boolean,
    last: Boolean,
    nodeCenterY: Dp,
    node: @Composable () -> Unit,
    content: @Composable () -> Unit,
) {
    val lineColor = colorScheme.outline.copy(alpha = 0.4f)
    Layout(
        modifier = Modifier
            .fillMaxWidth()
            .drawBehind {
                val centerX = AiChainRailWidth.toPx() / 2f
                val centerY = nodeCenterY.toPx()
                val nodeHalf = AiChainNodeSize.toPx() / 2f
                val stroke = 1.dp.toPx()
                if (!first) {
                    drawLine(lineColor, Offset(centerX, 0f), Offset(centerX, centerY - nodeHalf), stroke)
                }
                if (!last) {
                    drawLine(lineColor, Offset(centerX, centerY + nodeHalf), Offset(centerX, size.height), stroke)
                }
            },
        content = {
            // 轨道槽高度取节点中心的两倍，节点在其中垂直居中，中心正好落在 nodeCenterY。
            Box(
                modifier = Modifier.width(AiChainRailWidth).height(nodeCenterY * 2),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier.size(AiChainNodeSize),
                    contentAlignment = Alignment.Center,
                ) {
                    node()
                }
            }
            Box(
                modifier = Modifier.fillMaxWidth().padding(start = AiChainRailWidth),
            ) {
                content()
            }
        },
    ) { measurables, constraints ->
        // minWidth 必须清零：LazyColumn 的固定宽度约束会把 22dp 轨道 Box 拉满整行，
        // 图标就会被 contentAlignment 居中到屏幕中间，而不是待在正文左侧。
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val nodePlaceable = measurables[0].measure(loose)
        val contentPlaceable = measurables[1].measure(loose)
        val height = maxOf(nodePlaceable.height, contentPlaceable.height)
        val width = maxOf(contentPlaceable.width, nodePlaceable.width)
        layout(width, height) {
            nodePlaceable.place(0, 0)
            contentPlaceable.place(0, 0)
        }
    }
}

@Composable
private fun AiThinkingChainMiuix(
    block: AiTurnBlock.Thinking,
    tailStreaming: Boolean,
    config: AiConfig,
    paused: Boolean,
    clock: State<Long>,
    onOpenTool: (AiChatMessage) -> Unit,
) {
    val haptics = rememberAiHaptics()
    // 当前最后一个思维块在整轮流式期间保持展开（包括工具刚结束、下一段推理还没到的间隙），
    // 避免折叠/展开来回跳；较早的块一旦被正文打断就按 autoCloseThinking 收起。
    val active = block.active || tailStreaming
    var chainExpanded by remember(block.key) {
        mutableStateOf(active || !config.autoCloseThinking)
    }
    LaunchedEffect(active, config.autoCloseThinking) {
        chainExpanded = if (active) true else !config.autoCloseThinking
    }
    val steps = block.steps
    // 对齐 rikkahub：等待审批的步骤不能被折叠隐藏，从本块第一条 pending 工具起全部露出。
    val firstPendingStep = steps
        .indexOfFirst { it is AiThinkingStep.Tool && it.message.streaming }
        .takeIf { it >= 0 }
    val collapse = aiChainCollapseState(
        totalSteps = steps.size,
        firstPendingStep = firstPendingStep,
        expanded = chainExpanded,
    )
    val canCollapse = collapse.canCollapse
    val visibleStart = collapse.visibleStart
    val visibleSteps = steps.drop(visibleStart)
    val hiddenCount = collapse.hiddenCount

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(animationSpec = tween(220)),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        // 只有步骤超过两步时才显示折叠控制；单个思考/工具步骤不再额外加一行摘要。
        if (canCollapse) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .squircleClip(cornerRadius = 10.dp)
                    .clickable {
                        haptics.select()
                        chainExpanded = !chainExpanded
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
                        painter = rememberSymbolPainter(
                            if (chainExpanded) MiuixIcons.Symbol.CollapseList else MiuixIcons.Symbol.ExpandList,
                        ),
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = colorScheme.primary,
                    )
                }
                Text(
                    text = if (chainExpanded) {
                        stringResource(R.string.ai_chain_collapse)
                    } else {
                        stringResource(R.string.ai_chain_expand_remaining, hiddenCount)
                    },
                    style = MiuixTheme.textStyles.footnote1,
                    color = colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        if (visibleSteps.isNotEmpty()) {
            Column {
                visibleSteps.forEachIndexed { index, step ->
                    key(step.key) {
                        val first = index == 0
                        val last = index == visibleSteps.lastIndex
                        when (step) {
                            is AiThinkingStep.Reasoning -> AiThinkingStepMiuix(
                                step = step,
                                config = config,
                                paused = paused,
                                clock = clock,
                                first = first,
                                last = last,
                            )
                            is AiThinkingStep.Tool -> AiToolStepMiuix(
                                tool = step.message,
                                paused = paused,
                                clock = clock,
                                first = first,
                                last = last,
                                onClick = { onOpenTool(step.message) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AiThinkingStepMiuix(
    step: AiThinkingStep.Reasoning,
    config: AiConfig,
    paused: Boolean,
    clock: State<Long>,
    first: Boolean,
    last: Boolean,
) {
    val haptics = rememberAiHaptics()
    val reasoningScroll = rememberScrollState()
    // 每个思考分段分别管理正文展开状态：默认值/自动收起与 rikkahub 的思考内容开关一致。
    var reasoningExpanded by remember(step.key) {
        mutableStateOf(config.showThinkingContent && (step.live || !config.autoCloseThinking))
    }
    LaunchedEffect(step.live, config.showThinkingContent, config.autoCloseThinking) {
        when {
            step.live -> if (config.showThinkingContent) reasoningExpanded = true
            config.autoCloseThinking -> reasoningExpanded = false
        }
    }
    val reasoningDuration = rememberReasoningDurationMiuix(step, paused, clock)
    val thinkingTitle = remember(step.text, step.live) {
        if (step.live) extractAiThinkingTitle(step.text) else null
    }
    val hasBody = step.text.isNotBlank()
    // 节点图标对齐标题文字第一行的中心，而不是固定在轨道顶部。
    val titleLineHeight = rememberChainFirstLineHeight(MiuixTheme.textStyles.body2)
    AiChainStepMiuix(
        first = first,
        last = last,
        nodeCenterY = AiThinkingTitleVerticalPadding + titleLineHeight / 2,
        node = {
            Icon(
                imageVector = AiBulbIcon,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                // 用 MIUIX 中级正文色 token onSurfaceSecondary，不再手写 onSurface 75% alpha。
                tint = colorScheme.onSurfaceSecondary,
            )
        },
        content = {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 7.dp, bottom = 6.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .squircleClip(cornerRadius = 8.dp)
                    .clickable {
                        haptics.tap()
                        reasoningExpanded = !reasoningExpanded
                    }
                    .padding(vertical = AiThinkingTitleVerticalPadding),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                AiReasoningTitleMiuix(
                    duration = reasoningDuration,
                    live = step.live,
                    title = thinkingTitle,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    modifier = Modifier
                        .width(AiChainTrailingWidth)
                        .align(Alignment.CenterVertically),
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    if (hasBody) {
                        Icon(
                            painter = rememberSymbolPainter(
                                if (reasoningExpanded) MiuixIcons.Symbol.CollapseList else MiuixIcons.Symbol.ExpandList,
                            ),
                            contentDescription = stringResource(
                                if (reasoningExpanded) R.string.ai_chain_collapse else R.string.ai_tool_expand,
                            ),
                            modifier = Modifier.size(16.dp),
                            tint = colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }
            if (reasoningExpanded && hasBody) {
                // 思考区文本直接铺在聊天列表里，每来一段都可能把下面的图片顶下去；
                // 只在这里（真正展开且可见时）补贴底，折叠时完全不触发。
                // 贴底放在组合期 SideEffect，与正文 Markdown 文档换新同口径：文本长度变化、
                // 或折叠→展开重新进入分支时补贴一次；用户不在底部时 pinTailNow 内部守卫空操作。
                val pinTailState = rememberUpdatedState(LocalAiChatTailPinner.current)
                val lastThinkingPinKey = remember(step.key) { arrayOfNulls<Pair<Int, Boolean>>(1) }
                SideEffect {
                    val pinKey = step.text.length to reasoningExpanded
                    if (lastThinkingPinKey[0] != pinKey) {
                        lastThinkingPinKey[0] = pinKey
                        pinTailState.value?.invoke()
                    }
                }
                // 思考框内部自动滚动仍挂在文本长度变化上；step.live 只控制动画是否播放。
                // 重新展开时也补滚到底部，避免 live 期间收起再打开后停在旧的顶部。
                LaunchedEffect(step.text.length, reasoningExpanded, step.live) {
                    if (step.live && reasoningExpanded) {
                        reasoningScroll.animateScrollTo(reasoningScroll.maxValue)
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 200.dp),
                ) {
                    SelectionContainer {
                        Text(
                            text = step.text,
                            modifier = Modifier
                                .fillMaxWidth()
                                // 思考区滚到边缘后吃掉拖拽与惯性滚动，避免外层聊天列表跟着滑动。
                                .consumeScrollAtEdge(reasoningScroll)
                                .verticalScroll(reasoningScroll)
                                .padding(vertical = 2.dp),
                            style = MiuixTheme.textStyles.body2,
                            color = colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }
        }
        },
    )
}

/**
 * 思考时长：只在整轮共享的 [clock] 上算差值，不再自己起心跳。
 * 返回 State 而不是 Long，让读取下沉到时长文字那一个叶子。
 */
@Composable
private fun rememberReasoningDurationMiuix(
    step: AiThinkingStep.Reasoning,
    paused: Boolean,
    clock: State<Long>,
): State<Long> {
    val timer = remember(step.key) { AiElapsedTimer() }
    LaunchedEffect(paused) { timer.onPauseChanged(paused) }
    // 已结算的思考分段直接用 reasoningMs；只有仍在 live 的当前分段叠加实时时长，
    // 工具执行与等待授权期间不会再往上拉。
    val live = step.live
    val startedAt = step.startedAt
    val settled = step.reasoningMs
    return remember(timer, live, startedAt, settled) {
        derivedStateOf {
            if (!live) settled else settled + timer.elapsedMs(clock.value, startedAt)
        }
    }
}

/** 工具时长：同上，挂在整轮共享时钟上。 */
@Composable
private fun rememberToolDurationMiuix(
    message: AiChatMessage,
    paused: Boolean,
    clock: State<Long>,
): State<Long> {
    val timer = remember(message.id) { AiElapsedTimer() }
    LaunchedEffect(paused) { timer.onPauseChanged(paused) }
    val startedAt = message.startedAt
    val finishedAt = message.finishedAt
    val streaming = message.streaming
    return remember(timer, startedAt, finishedAt, streaming) {
        derivedStateOf {
            when {
                startedAt <= 0L -> 0L
                finishedAt > startedAt -> finishedAt - startedAt
                streaming -> timer.elapsedMs(clock.value, startedAt)
                else -> 0L
            }
        }
    }
}

/**
 * 思考标题里的时长：自己读 [duration]，心跳只重组这一个 Text，
 * 不再连带整条步骤（图标、箭头、点击区）一起重组。
 */
@Composable
private fun AiReasoningTitleMiuix(
    duration: State<Long>,
    live: Boolean,
    title: String?,
    modifier: Modifier = Modifier,
) {
    if (live && title != null) {
        // 对齐 rikkahub：思考进行中如果最后一条独占一行的加粗文本是标题，
        // 标题本身做流光，右边的实时计时单独成一个 Text，长标题省略时不会把时间截掉。
        Row(
            modifier = modifier,
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = title,
                style = MiuixTheme.textStyles.body2,
                color = colorScheme.onSurface,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .aiShimmer(live, colorScheme.onSurface),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = formatDurationShort(duration.value),
                style = MiuixTheme.textStyles.footnote1,
                color = colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.aiShimmer(live, colorScheme.onSurfaceVariantSummary),
                maxLines = 1,
            )
        }
    } else {
        Text(
            text = stringResource(R.string.ai_chain_thinking_done, formatDurationShort(duration.value)),
            style = MiuixTheme.textStyles.body2,
            color = colorScheme.onSurface,
            modifier = modifier.aiShimmer(live, colorScheme.onSurface),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 工具行尾的「· 8.2s」同样下沉，心跳不带动状态文字与图标。 */
@Composable
private fun AiToolDurationMiuix(duration: State<Long>) {
    val ms = duration.value
    if (ms < 100L) return
    Text(
        text = "· " + formatDurationShort(ms),
        style = MiuixTheme.textStyles.footnote1,
        color = colorScheme.onSurfaceVariantSummary,
    )
}

/** 工具详情浮层里的时长。 */
@Composable
private fun AiDetailDurationMiuix(duration: State<Long>) {
    val ms = duration.value
    if (ms < 100L) return
    Text(
        text = formatDurationShort(ms),
        style = MiuixTheme.textStyles.footnote1,
        color = colorScheme.onSurfaceVariantSummary,
    )
}

@Composable
private fun AiToolStepMiuix(
    tool: AiChatMessage,
    paused: Boolean,
    clock: State<Long>,
    first: Boolean,
    last: Boolean,
    onClick: () -> Unit,
) {
    val duration = rememberToolDurationMiuix(tool, paused, clock)
    val denied = isToolDeniedMiuix(tool)
    val statusRes = aiToolStatusResMiuix(tool)
    val statusColor = when {
        denied -> colorScheme.error
        tool.streaming -> colorScheme.secondary
        else -> colorScheme.onSurfaceVariantSummary
    }
    // 静态工具图标与本侧思考区灯泡同色：Miuix 侧用本主题 onSurfaceSecondary（中级正文色 token），
    // 不再手写 onSurface 75% alpha；与 Material 侧各自对齐本侧灯泡色（Material 侧用 secondary），
    // 不是跨主题要求同色。运行中圆点保留主题强调色 secondary，denied 保持 error。
    val nodeTint = if (denied) colorScheme.error else colorScheme.onSurfaceSecondary
    val titleLineHeight = rememberChainFirstLineHeight(MiuixTheme.textStyles.body2)
    AiChainStepMiuix(
        first = first,
        last = last,
        nodeCenterY = AiToolTitleVerticalPadding + titleLineHeight / 2,
        node = {
            if (tool.streaming) {
                AiDotLoading(
                    modifier = Modifier.size(width = 14.dp, height = 14.dp),
                    // 运行中保留主题强调色 secondary，和「正在执行」的状态语义一致；只有静态图标用 onSurfaceSecondary。
                    color = colorScheme.secondary,
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.Terminal,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                    tint = nodeTint,
                )
            }
        },
        content = {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 7.dp)
                .squircleClip(cornerRadius = 8.dp)
                .clickable(onClick = onClick)
                .padding(vertical = AiToolTitleVerticalPadding),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = tool.toolName ?: stringResource(R.string.ai_tool),
                    style = MiuixTheme.textStyles.body2,
                    color = colorScheme.onSurface,
                    modifier = Modifier.aiShimmer(tool.streaming, colorScheme.onSurface),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = stringResource(statusRes),
                        style = MiuixTheme.textStyles.footnote1,
                        color = statusColor,
                        modifier = Modifier.aiShimmer(tool.streaming, statusColor),
                    )
                    AiToolDurationMiuix(duration)
                }
            }
            Box(
                modifier = Modifier
                    .width(AiChainTrailingWidth)
                    .align(Alignment.CenterVertically),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = stringResource(R.string.ai_tool_details_title),
                    modifier = Modifier.size(16.dp).rotate(-90f),
                    tint = colorScheme.onSurfaceVariantSummary,
                )
            }
        }
        },
    )
}

private fun isToolDeniedMiuix(message: AiChatMessage): Boolean =
    message.content.startsWith(AI_DENIED_MESSAGE)

private fun aiToolStatusResMiuix(message: AiChatMessage): Int = when {
    isToolDeniedMiuix(message) -> R.string.ai_tool_status_denied
    message.streaming -> R.string.ai_tool_status_running
    else -> R.string.ai_tool_status_done
}

@Composable
private fun AiToolExtrasMiuix(
    message: AiChatMessage,
    config: AiConfig,
    rootGrantedForRequest: Boolean,
    onNavigate: (AiNavigationTarget) -> Unit,
    onCapabilityChange: (AiCapability, Boolean) -> Unit,
    onGrantRoot: () -> Unit,
    onDeclineCapability: () -> Unit = {},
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
    val shotPaths = remember(message.id, message.imagePath, message.imagePaths) {
        listOfNotNull(message.imagePath) + message.imagePaths
    }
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
    RevealAnimatedVisibility(
        visible = flash != null,
        enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut(),
    ) {
        (flash ?: lastFlash[0])?.let { state ->
            // 点历史卡片上的按钮时先把它接管成当前状态，浮层与「卸载残留」才读得到模块 id。
            val adopt = { if (live == null) onFlashAdopt(state) }
            AiModuleFlashCardMiuix(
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
        // 对齐 rikkahub：工具输出有图时，即使思考链折叠也保持可见；这里固定挂在工具步骤下方，
        // 用紧凑横向缩略图条展示（详情弹层里再切换成全宽大图）。
        AiImageStrip(paths = shotPaths, style = AiImageStripStyle.Compact, onPreview = { previewIndex = it })
        AiImagePreviewHost(
            paths = shotPaths,
            initialIndex = previewIndex,
            onDismiss = { previewIndex = null },
        )
    }
    message.navigation?.let { navigation ->
        // 统一的导航卡片：不再用一整条实心主按钮，改成圆角浅色卡片 + 图标徽标 + 右箭头，
        // 更像「下一步入口」而不是阻塞式主操作；双主题通过 colorScheme 自动适配深浅色。
        val open = {
            navigation.settingsFocus?.let(AiSettingsFocus::request)
            onNavigate(navigation)
        }
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .squircleSurface(color = colorScheme.secondaryContainer, cornerRadius = 16.dp)
                .clickable(onClick = open),
        ) {
            AiNavigationCardContentMiuix(
                navigation = navigation,
                navigationTitle = message.navigationTitle,
            )
        }
    }
    message.capability?.let { capability ->
        AiCapabilityRequestCardMiuix(
            capability = capability,
            enabled = config.capabilityEnabled(capability),
            // 工具消息还在 streaming = 这一轮正停在卡片上等用户打开开关（等待状态才给「暂不开启」）。
            waiting = message.streaming,
            rootGrantedForRequest = rootGrantedForRequest,
            onCapabilityChange = onCapabilityChange,
            onGrantRoot = onGrantRoot,
            onDecline = onDeclineCapability,
        )
    }
}

/**
 * 对话里的能力权限卡片（MIUIX）：图标徽标 + 标题/说明 + 整行可点的开关。
 * 正停在这里等用户决定时，说明改为「打开后自动继续刚才的操作」，并在底部提供
 * 「暂不开启」；root 额外提供「仅本次允许」（只对正在等待的申请展示，历史卡片不留死按钮）。
 */
@Composable
private fun AiCapabilityRequestCardMiuix(
    capability: AiCapability,
    enabled: Boolean,
    waiting: Boolean,
    rootGrantedForRequest: Boolean,
    onCapabilityChange: (AiCapability, Boolean) -> Unit,
    onGrantRoot: () -> Unit,
    onDecline: () -> Unit,
) {
    val haptics = rememberAiHaptics()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .squircleSurface(color = colorScheme.tertiaryContainer, cornerRadius = 16.dp)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .squircleSurface(color = colorScheme.surface, cornerRadius = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.VpnKey,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = colorScheme.primary,
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = stringResource(R.string.ai_capability_needed),
                    style = MiuixTheme.textStyles.body1,
                    color = colorScheme.onTertiaryContainer,
                )
                Text(
                    text = stringResource(
                        if (waiting) R.string.ai_capability_waiting_hint else R.string.ai_capability_hint
                    ),
                    style = MiuixTheme.textStyles.footnote1,
                    color = colorScheme.onTertiaryContainer.copy(alpha = 0.72f),
                )
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .squircleSurface(color = colorScheme.surface, cornerRadius = 12.dp)
                .clickable {
                    haptics.tap()
                    onCapabilityChange(capability, !enabled)
                }
                .padding(start = 12.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(capability.labelRes()),
                modifier = Modifier.weight(1f),
                style = MiuixTheme.textStyles.body2,
                color = colorScheme.onSurface,
            )
            Switch(
                checked = enabled,
                onCheckedChange = { enabledNow -> onCapabilityChange(capability, enabledNow) },
            )
        }
        if (capability == AiCapability.ROOT && rootGrantedForRequest) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = colorScheme.primary,
                )
                Text(
                    text = stringResource(R.string.ai_root_granted_for_request),
                    style = MiuixTheme.textStyles.footnote1,
                    color = colorScheme.onTertiaryContainer,
                )
            }
        }
        if (waiting && !enabled) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (capability == AiCapability.ROOT) {
                    // 「仅本次允许」：不改长期设置，只为当前这次请求放行 root。
                    TextButton(
                        text = stringResource(R.string.ai_root_allow_once),
                        onClick = {
                            haptics.tap()
                            onGrantRoot()
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(if (capability == AiCapability.ROOT) 0.7f else 1f)
                        .squircleClip(cornerRadius = 12.dp)
                        .clickable {
                            haptics.tap()
                            onDecline()
                        }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.ai_capability_decline),
                        style = MiuixTheme.textStyles.button,
                        color = colorScheme.onTertiaryContainer.copy(alpha = 0.8f),
                    )
                }
            }
        }
    }
}

@Composable
private fun AiToolDetailDialogMiuix(
    show: Boolean = true,
    message: AiChatMessage,
    onDismiss: () -> Unit,
    onOpenArtifact: (AiEditedFileArtifact) -> Unit,
    onShareArtifact: (AiEditedFileArtifact) -> Unit,
    onExportArtifact: (AiEditedFileArtifact) -> Unit,
) {
    val duration = rememberToolDurationMiuix(message, paused = false, clock = rememberAiElapsedClock(message.streaming))
    MiuixAnimatedOverlayDialog(surface = aiGlassDialogSurface(), 
    motion = aiGlassDialogMotion(),
        show = show,
        title = message.toolName ?: stringResource(R.string.ai_tool),
        onDismissRequest = onDismiss,
        content = { dismiss, dismissAfter ->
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
                        text = stringResource(aiToolStatusResMiuix(message)),
                        style = MiuixTheme.textStyles.footnote1,
                        color = if (isToolDeniedMiuix(message)) colorScheme.error else colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.weight(1f),
                    )
                    AiDetailDurationMiuix(duration)
                }
                val shotPaths = remember(message.id, message.imagePath, message.imagePaths) {
                    listOfNotNull(message.imagePath) + message.imagePaths
                }
                if (shotPaths.isNotEmpty()) {
                    var previewIndex by remember { mutableStateOf<Int?>(null) }
                    AiImageStrip(paths = shotPaths, style = AiImageStripStyle.FullWidth, onPreview = { previewIndex = it })
                    AiImagePreviewHost(
                        paths = shotPaths,
                        initialIndex = previewIndex,
                        onDismiss = { previewIndex = null },
                    )
                }
                val artifacts = remember(message.id, message.toolName, message.toolArguments, message.content) {
                    extractEditedFileArtifacts(
                        message.toolName.orEmpty(),
                        message.toolArguments,
                        message.content,
                    )
                }
                if (artifacts.isNotEmpty()) {
                    HorizontalDivider()
                    Text(
                        text = stringResource(R.string.ai_tool_artifacts),
                        style = MiuixTheme.textStyles.body2,
                    )
                    AiToolArtifactsRowMiuix(
                        artifacts = artifacts,
                        onOpen = onOpenArtifact,
                        onShare = onShareArtifact,
                        onExport = onExportArtifact,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (message.toolArguments.isNotBlank()) {
                    HorizontalDivider()
                    Text(
                        text = stringResource(R.string.ai_tool_arguments),
                        style = MiuixTheme.textStyles.body2,
                    )
                    AiJsonHighlightedTextMiuix(
                        raw = message.toolArguments,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 160.dp),
                    )
                }
                HorizontalDivider()
                Text(
                    text = stringResource(R.string.ai_tool_output),
                    style = MiuixTheme.textStyles.body2,
                )
                if (message.content.isNotBlank()) {
                    AiJsonHighlightedTextMiuix(
                        raw = message.content,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 320.dp),
                    )
                } else {
                    Text(
                        text = stringResource(R.string.ai_tool_no_output),
                        style = MiuixTheme.textStyles.body2,
                        color = colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
        },
    )
}

/**
 * 导航卡片内容（MIUIX）：短标题保持「图标 + 前往 页面名 + 右箭头」紧凑单行；
 * 页面名过长、单行放不下时，动作短标签（前往 / 去设置）留在第一行，
 * 页面名另起一行占满内容宽度完整换行，卡片高度随内容自适应。
 */
@Composable
private fun AiNavigationCardContentMiuix(
    navigation: AiNavigationTarget,
    navigationTitle: String?,
) {
    val title = navigationTitle.orEmpty().trim()
    val compactLabel = stringResource(R.string.ai_go_to_page, title).trim()
    val actionLabel = stringResource(
        if (isSettingsNavigationTarget(navigation)) {
            R.string.ai_go_to_settings_action
        } else {
            R.string.ai_go_to_page_action
        }
    )
    val textStyle = MiuixTheme.textStyles.body1
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        // 紧凑单行里文字可用宽度 = 卡片宽度 - 左右内边距 24dp - 左图标 36dp - 两处间距 20dp - 右箭头 18dp。
        val availableCompactWidthPx = with(density) {
            (maxWidth - 24.dp - 36.dp - 20.dp - 18.dp).toPx()
        }.coerceAtLeast(1f)
        val compactLabelWidthPx = remember(compactLabel, textStyle, density) {
            textMeasurer.measure(
                text = compactLabel,
                style = textStyle,
                maxLines = 1,
                softWrap = false,
            ).size.width.toFloat()
        }
        val stacked = aiNavigationTitleMode(
            targetLabel = title,
            compactLabelWidthPx = compactLabelWidthPx,
            availableCompactWidthPx = availableCompactWidthPx,
        ) == AiNavigationTitleMode.Stacked
        if (stacked) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        AiNavigationBadgeMiuix()
                        Text(
                            text = actionLabel,
                            style = MiuixTheme.textStyles.body2,
                            color = colorScheme.onSecondaryContainer.copy(alpha = 0.78f),
                            maxLines = 1,
                        )
                    }
                    // 页面名独占一行，不限制行数也不省略，长标题完整换行展示。
                    Text(
                        text = title,
                        modifier = Modifier.fillMaxWidth(),
                        style = textStyle,
                        color = colorScheme.onSecondaryContainer,
                    )
                }
                // 右箭头保持右对齐并相对整张卡片垂直居中。
                AiNavigationArrowMiuix()
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                AiNavigationBadgeMiuix()
                Text(
                    text = compactLabel,
                    modifier = Modifier.weight(1f),
                    style = textStyle,
                    color = colorScheme.onSecondaryContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                AiNavigationArrowMiuix()
            }
        }
    }
}

@Composable
private fun AiNavigationBadgeMiuix() {
    Box(
        modifier = Modifier
            .size(36.dp)
            .squircleSurface(color = colorScheme.surface, cornerRadius = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = colorScheme.primary,
        )
    }
}

@Composable
private fun AiNavigationArrowMiuix() {
    Icon(
        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
        contentDescription = null,
        modifier = Modifier.size(18.dp),
        tint = colorScheme.onSecondaryContainer.copy(alpha = 0.72f),
    )
}
