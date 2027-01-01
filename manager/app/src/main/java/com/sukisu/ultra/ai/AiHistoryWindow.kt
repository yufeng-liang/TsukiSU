package com.sukisu.ultra.ai

/**
 * 把落盘的会话轮次裁成发给模型的历史消息（纯逻辑，不碰 Android，便于单测）。
 *
 * 规则：
 * - 只保留 user / assistant / tool 三类轮次；空白内容跳过；
 * - [maxTurns] 只数「对话轮次」（user + assistant），工具记录不占轮次名额；
 * - [maxChars] 限制所有带入消息的正文字符总数，从最新往回累加，装不下就停（更早的整段丢弃）；
 * - tool 轮次（之前执行过的工具）转成一条带明确标注的 user 消息，模型能看到当时工具返回了什么，
 *   而不是只剩助手转述的结论。单条工具记录本身也会截断，避免一次大输出吃光整个预算。
 */
internal object AiHistoryWindow {

    /** 单条工具记录里展示的参数最多保留多少字符。 */
    const val MAX_TOOL_ARGUMENT_CHARS = 200

    /** 单条工具执行结果最多保留多少字符（超出截断并注明）。 */
    const val MAX_TOOL_RESULT_CHARS = 1_200

    /** 工具记录的开头标记：让模型知道这不是用户新说的话，而是之前工具调用的执行结果。 */
    const val TOOL_DIGEST_PREFIX = "[之前的工具调用]"

    /**
     * 一次裁剪的结果。
     *
     * [droppedPrefixTurns] 是从 [turns] 开头起连续没能装进窗口的轮次数（0 表示全部装下；
     * 预算为 0 时不裁剪也不做上下文压缩，固定返回 0）。上下文压缩据此决定把哪一段旧轮次压成摘要。
     */
    data class Plan(
        val messages: List<AiApiMessage>,
        val droppedPrefixTurns: Int,
    )

    fun build(turns: List<AiTurn>, maxTurns: Int, maxChars: Int): List<AiApiMessage> =
        plan(turns, maxTurns, maxChars).messages

    fun plan(turns: List<AiTurn>, maxTurns: Int, maxChars: Int): Plan {
        if (maxTurns <= 0 || maxChars <= 0 || turns.isEmpty()) {
            return Plan(emptyList(), 0)
        }
        val kept = ArrayDeque<Pair<Int, AiApiMessage>>()
        var chars = 0
        var dialogueCount = 0
        for (index in turns.indices.reversed()) {
            val turn = turns[index]
            val message = toMessage(turn) ?: continue
            val isDialogue = turn.role != "tool"
            if (isDialogue && dialogueCount >= maxTurns) break
            if (chars + message.content.length > maxChars) {
                // 对话轮次装不下就停（更早的对话连同其间的工具记录一起丢）；
                // 工具记录只是补充信息，装不下就跳过这一条，让更早的短对话还有机会带上。
                if (isDialogue) break else continue
            }
            kept.addFirst(index to message)
            chars += message.content.length
            if (isDialogue) dialogueCount++
        }
        val firstKeptIndex = kept.firstOrNull()?.first
        val droppedPrefix = when {
            firstKeptIndex == null -> turns.size
            else -> firstKeptIndex
        }
        return Plan(kept.map { it.second }, droppedPrefix)
    }

    private fun toMessage(turn: AiTurn): AiApiMessage? = when (turn.role) {
        "assistant" -> turn.content.takeIf { it.isNotBlank() }?.let { AiApiMessage("assistant", it) }
        "tool" -> toolDigest(turn)?.let { AiApiMessage("user", it) }
        else -> turn.content.takeIf { it.isNotBlank() }?.let { AiApiMessage("user", it) }
    }

    /** 工具轮次 → 一条紧凑的记录文本；结果本身为空时不带入（没有信息量）。 */
    private fun toolDigest(turn: AiTurn): String? {
        val content = turn.content.trim()
        if (content.isBlank()) return null
        val name = turn.toolName?.trim().orEmpty().ifBlank { "tool" }
        val args = turn.toolArguments.trim().limit(MAX_TOOL_ARGUMENT_CHARS)
        val result = content.limit(MAX_TOOL_RESULT_CHARS)
        return buildString {
            append(TOOL_DIGEST_PREFIX).append(' ').append(name)
            if (args.isNotBlank()) append('(').append(args).append(')')
            append('\n').append(result)
        }
    }

    private fun String.limit(max: Int): String =
        if (length > max) take(max) + "…（已截断）" else this
}
