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
    return AiTurnView(
        turnId = messages.firstOrNull()?.turnId.orEmpty(),
        messages = messages,
        reasoningText = reasoning.joinToString("\n\n"),
        reasoningMs = assistants.sumOf { it.reasoningMs },
        reasoningStartedAt = started,
        reasoningFinishedAt = finished,
        toolMessages = messages.filter { it.role == AiMessageRole.TOOL },
        contentMessages = assistants.filter { it.content.isNotBlank() },
        finalAssistant = assistants.lastOrNull(),
        streaming = messages.any { it.streaming },
        stopped = assistants.any { it.stopped },
    )
}
