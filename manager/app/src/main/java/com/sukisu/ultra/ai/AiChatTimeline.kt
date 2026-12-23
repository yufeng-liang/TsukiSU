package com.sukisu.ultra.ai

import androidx.compose.runtime.Immutable

/**
 * 聊天列表的渲染单元。
 *
 * 一次提问与它触发的助手消息、工具消息属于同一轮；把整轮合成一个 Turn 后，
 * 思考过程、工具步骤和正文才能像 rikkahub 那样串在同一条时间线上，
 * 而不是三张互不相干的卡片。
 */
// 全部标 @Immutable：列表项参数只要被判成不稳定，父级每次重组都会连带重绘整条消息；
// 这里字段实际不可变（消息对象换新实例而非就地修改），标上才能让 Compose 跳过没变的项。
@Immutable
internal sealed interface AiTimelineEntry {
    val key: String

    @Immutable
    data class Single(val message: AiChatMessage) : AiTimelineEntry {
        override val key: String = message.id
    }

    @Immutable
    data class Turn(
        val turnId: String,
        val messages: List<AiChatMessage>,
    ) : AiTimelineEntry {
        override val key: String = "turn-" + messages.first().id
    }
}

internal fun buildAiTimeline(messages: List<AiChatMessage>): List<AiTimelineEntry> {
    val entries = mutableListOf<AiTimelineEntry>()
    var pending = mutableListOf<AiChatMessage>()

    fun flush() {
        if (pending.isEmpty()) return
        entries += AiTimelineEntry.Turn(pending.first().turnId, pending.toList())
        pending = mutableListOf()
    }

    for (message in messages) {
        when (message.role) {
            AiMessageRole.USER, AiMessageRole.ERROR -> {
                flush()
                entries += AiTimelineEntry.Single(message)
            }
            AiMessageRole.ASSISTANT -> {
                if (pending.isNotEmpty() && message.turnId != pending.first().turnId) flush()
                // 旧版历史没有 turnId：连续的消息自然合成一组，直到下一条用户消息。
                pending += message
            }
            AiMessageRole.TOOL -> {
                // MCP 图片等补写的工具消息没有 turnId，挂到当前轮，避免多出一张孤立卡片。
                pending += message
            }
        }
    }
    flush()
    return entries
}

/**
 * 思考链里的一个步骤：思考分段或工具调用。
 *
 * 对齐 rikkahub 的 `ThinkingStep`：连续出现的推理/工具步骤按原始顺序排在同一条链里，
 * 正文或图片内容出现时打断当前思维块，开启下一段。
 */
@Immutable
internal sealed interface AiThinkingStep {
    val key: String
    val live: Boolean

    @Immutable
    data class Reasoning(
        override val key: String,
        val messageId: String,
        val text: String,
        val reasoningMs: Long,
        val startedAt: Long,
        val finishedAt: Long,
        override val live: Boolean,
    ) : AiThinkingStep

    @Immutable
    data class Tool(
        override val key: String,
        val message: AiChatMessage,
    ) : AiThinkingStep {
        override val live: Boolean get() = message.streaming
    }
}

/**
 * 一轮回复按原始事件顺序切出的渲染块。
 *
 * 对齐 rikkahub `groupMessageParts` 的粒度：连续 Reasoning/Tool 组成一个 [Thinking]，
 * 非空正文出现时先结束当前思维块再生成 [Content]；之后若再次出现思考/工具，会开新的思维块。
 */
@Immutable
internal sealed interface AiTurnBlock {
    val key: String

    @Immutable
    data class Thinking(
        override val key: String,
        val steps: List<AiThinkingStep>,
    ) : AiTurnBlock {
        /** 当前块里是否还有正在推理/执行的步骤；用于决定流式期整条链展开、结束后收起。 */
        val active: Boolean get() = steps.any { it.live }
    }

    @Immutable
    data class Content(
        override val key: String,
        val message: AiChatMessage,
        val text: String,
        val streaming: Boolean,
    ) : AiTurnBlock
}

@Immutable
internal data class AiTurnView(
    val turnId: String,
    val messages: List<AiChatMessage>,
    val reasoningText: String,
    val reasoningMs: Long,
    val reasoningStartedAt: Long,
    val reasoningFinishedAt: Long,
    val toolMessages: List<AiChatMessage>,
    val contentMessages: List<AiChatMessage>,
    /** 本轮工具消息汇总的搜索来源（含旧会话正文回退），供正文角标与来源卡使用。 */
    val sources: List<AiCitationSource> = emptyList(),
    /** 按原始 part/事件顺序切出的渲染块（思考块与正文块交错）。 */
    val blocks: List<AiTurnBlock>,
    val finalAssistant: AiChatMessage?,
    val streaming: Boolean,
    val stopped: Boolean,
) {
    val usage: AiUsage? get() = finalAssistant?.usage
    val showUsage: Boolean get() = usage != null || stopped
    // 极短的 reasoning（<300ms）只是模型礼貌性思考，折叠后只剩一条空条，直接不渲染；
    // 旧历史没有耗时（<=0）时仍按有内容处理。
    val hasThinking: Boolean get() =
        toolMessages.isNotEmpty() ||
            (reasoningText.isNotBlank() && (streaming || reasoningMs <= 0L || reasoningMs >= 300L))
    val pendingApproval: Boolean get() = toolMessages.any { it.streaming }
    // 这一轮绑定的刷入任务 id（没有则为 null）：用来只把匹配的刷入状态传给本项，
    // 否则别的轮次在刷模块时，所有消息项都会收到一个新对象而白重绘一遍。
    val flashId: String? get() = messages.firstNotNullOfOrNull { it.flashId }
}

internal fun buildAiTurnView(messages: List<AiChatMessage>): AiTurnView {
    val assistants = messages.filter { it.role == AiMessageRole.ASSISTANT }
    val reasoning = assistants.mapNotNull { it.reasoning.takeIf(String::isNotBlank) }
    val started = assistants.map { it.startedAt }.filter { it > 0L }.minOrNull() ?: 0L
    val finished = assistants.map { it.finishedAt }.filter { it > 0L }.maxOrNull() ?: 0L
    val toolMessages = messages.filter { it.role == AiMessageRole.TOOL }
    val pendingApproval = toolMessages.any { it.streaming }
    return AiTurnView(
        turnId = messages.firstOrNull()?.turnId.orEmpty(),
        messages = messages,
        reasoningText = reasoning.joinToString("\n\n"),
        reasoningMs = assistants.sumOf { it.reasoningMs },
        reasoningStartedAt = started,
        reasoningFinishedAt = finished,
        toolMessages = toolMessages,
        contentMessages = assistants.filter { it.content.isNotBlank() },
        sources = mergeTurnSources(messages) { it.sources },
        blocks = buildAiTurnBlocks(messages, pendingApproval),
        finalAssistant = assistants.lastOrNull(),
        streaming = messages.any { it.streaming },
        stopped = assistants.any { it.stopped },
    )
}

/**
 * 按原始消息与消息内部 part 顺序切分思维块 / 正文块。
 *
 * 规则与 rikkahub `groupMessageParts` 对齐：
 * - 连续 Reasoner 分段与 Tool 消息累积进当前思维块，彼此不打断；
 * - 空白正文分段直接忽略，不打断当前思维块；
 * - 非空正文先把当前思维块 flush 出来，再生成正文块；
 * - 一轮结束时 flush 剩余思考/工具步骤。
 *
 * 旧消息没有 `parts` 时由 [effectiveParts] 还原成「思考在前、正文在后」，因此旧会话
 * 也能按相同的多段顺序渲染；单段旧会话的展示与改动前保持一致。
 */
internal fun buildAiTurnBlocks(
    messages: List<AiChatMessage>,
    pendingApproval: Boolean = messages.any { it.role == AiMessageRole.TOOL && it.streaming },
): List<AiTurnBlock> {
    val blocks = mutableListOf<AiTurnBlock>()
    var currentSteps = mutableListOf<AiThinkingStep>()

    fun flushThinking() {
        if (currentSteps.isEmpty()) return
        blocks += AiTurnBlock.Thinking(
            key = "thinking:" + currentSteps.first().key,
            steps = currentSteps.toList(),
        )
        currentSteps = mutableListOf()
    }

    val lastAssistantId = messages.lastOrNull { it.role == AiMessageRole.ASSISTANT }?.id

    for (message in messages) {
        when (message.role) {
            AiMessageRole.ASSISTANT -> {
                val parts = message.effectiveParts()
                val reasoningCount = parts.count { it is AiMessagePart.Reasoning }
                parts.forEachIndexed { index, part ->
                    when (part) {
                        is AiMessagePart.Reasoning -> {
                            val startedAt = part.startedAt.takeIf { it > 0L } ?: message.startedAt
                            val finishedAt = part.finishedAt.takeIf { it > 0L } ?: message.finishedAt
                            val ms = when {
                                part.reasoningMs > 0L -> part.reasoningMs
                                finishedAt > startedAt -> finishedAt - startedAt
                                reasoningCount == 1 -> message.reasoningMs
                                else -> 0L
                            }
                            if (part.text.isNotBlank() || ms > 0L) {
                                val live = message.id == lastAssistantId &&
                                    message.streaming &&
                                    message.finishedAt <= 0L &&
                                    !pendingApproval &&
                                    index == parts.lastIndex &&
                                    startedAt > 0L
                                currentSteps += AiThinkingStep.Reasoning(
                                    key = "${message.id}:reasoning:$index",
                                    messageId = message.id,
                                    text = part.text,
                                    reasoningMs = ms,
                                    startedAt = startedAt,
                                    finishedAt = finishedAt,
                                    live = live,
                                )
                            }
                        }
                        is AiMessagePart.Text -> {
                            if (part.text.isNotBlank()) {
                                flushThinking()
                                blocks += AiTurnBlock.Content(
                                    key = "${message.id}:text:$index",
                                    message = message,
                                    text = part.text,
                                    streaming = message.streaming && index == parts.lastIndex,
                                )
                            }
                        }
                    }
                }
            }
            AiMessageRole.TOOL -> {
                currentSteps += AiThinkingStep.Tool(
                    key = "tool:${message.id}",
                    message = message,
                )
            }
            else -> Unit
        }
    }
    flushThinking()
    return blocks
}
