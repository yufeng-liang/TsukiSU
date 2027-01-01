package com.sukisu.ultra.ai

import java.security.MessageDigest

/**
 * 对话上下文压缩（纯逻辑，便于单测）。
 *
 * 历史超出 [AiHistoryWindow] 预算时，以前会把更早的轮次直接丢掉；现在先用当前模型把
 * 最早被挤出去的一段旧轮次压缩成一段摘要，摘要随 [AiSession] 落盘，之后的请求带
 * 「摘要 + 最近轮次」，旧对话的关键信息不会无声消失。
 *
 * 摘要记录覆盖了前多少条轮次以及这些轮次的指纹：用户编辑 / 删除早期消息后指纹对不上，
 * 旧摘要自动作废，不会被错误地套在改过的历史上。
 *
 * 对齐 rikkahub 的上下文检查点（checkpoint）思路，并避开它修过的坑：
 * 摘要请求强制走流式（长请求在非流式下容易被网关掐断），并用响应是否正常结束来校验摘要完整性。
 */
internal object AiContextCompression {

    /** 摘要消息在发给模型时的开头标记。 */
    const val SUMMARY_USER_PREFIX = "[更早对话的压缩摘要]"

    /** 单份摘要保留的最大字符数，超出的部分截掉，避免摘要自己把预算吃光。 */
    const val MAX_SUMMARY_CHARS = 8_000

    /** 一次压缩请求最多带多少字的旧对话记录（按每条截断后再累计）。 */
    const val MAX_TRANSCRIPT_CHARS = 60_000

    /** 一次压缩最多合并多少条轮次。 */
    const val MAX_BATCH_TURNS = 40

    private const val MAX_USER_TURN_CHARS = 2_000
    private const val MAX_ASSISTANT_TURN_CHARS = 2_000
    private const val MAX_TOOL_TURN_CHARS = 600

    /** 摘要请求的系统提示：只输出摘要正文，不调用工具（请求本身也不带工具）。 */
    val SYSTEM_PROMPT: String = """
        你是对话上下文压缩助手。你的唯一任务是把较早的对话记录压缩成一份简洁、信息密度高的中文摘要，供后续对话继续使用。
        只输出摘要正文，不要输出解释、前言、标题或 Markdown 代码块。
    """.trimIndent()

    /** 摘要请求合法的正常结束原因；空表示网关没上报 reason，只依赖流结束标记。 */
    private val NORMAL_FINISH_REASONS = setOf(
        "stop", "end_turn", "stop_sequence", "completed", "done",
    )

    /**
     * 判断一次摘要响应是否完整可用：
     * - 流必须真的走到结束标记（[streamComplete]）；
     * - 结束原因不能是 `length` / `max_tokens` / `content_filter` 等截断或过滤原因，
     *   否则会把半截摘要当成完整历史落盘，导致被覆盖的旧对话永久丢失。
     */
    fun finishAllowsSummary(streamComplete: Boolean, finishReason: String?): Boolean {
        if (!streamComplete) return false
        val reason = finishReason?.trim()?.lowercase().orEmpty()
        return reason.isEmpty() || reason in NORMAL_FINISH_REASONS
    }

    /** 已生效的摘要：覆盖了前 [coveredTurns] 条轮次。 */
    data class EffectiveSummary(
        val text: String = "",
        val coveredTurns: Int = 0,
    )

    /**
     * 取会话当前有效的摘要。没有、覆盖范围越界或指纹对不上（历史被改动过）都按「无摘要」处理，
     * 这样旧摘要不会套在改过的历史上。
     */
    fun effectiveSummary(session: AiSession?): EffectiveSummary {
        if (session == null) return EffectiveSummary()
        val count = session.contextSummaryTurns
        val text = session.contextSummary
        if (count <= 0 || count > session.turns.size || text.isBlank()) return EffectiveSummary()
        if (session.contextSummaryFingerprint.isEmpty()) return EffectiveSummary()
        val actual = fingerprint(session.turns, count)
        if (actual != session.contextSummaryFingerprint) return EffectiveSummary()
        return EffectiveSummary(sanitizeSummary(text), count)
    }

    /**
     * 前缀指纹：对前 [count] 条轮次的身份与正文做 SHA-256。
     * 只依赖前缀，后面追加新轮次不会让旧摘要失效；改到前缀里任何一条就会变。
     */
    fun fingerprint(turns: List<AiTurn>, count: Int): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val end = count.coerceIn(0, turns.size)
        for (i in 0 until end) {
            val turn = turns[i]
            updateField(digest, turn.role)
            updateField(digest, turn.turnId)
            updateField(digest, turn.toolName.orEmpty())
            updateField(digest, turn.toolArguments)
            updateField(digest, turn.content)
        }
        val bytes = digest.digest()
        val hex = StringBuilder(32)
        for (i in 0 until 16) {
            val value = bytes[i].toInt() and 0xFF
            hex.append("0123456789abcdef"[value shr 4])
            hex.append("0123456789abcdef"[value and 0x0F])
        }
        return hex.toString()
    }

    private fun updateField(digest: MessageDigest, value: String) {
        digest.update(value.toByteArray(Charsets.UTF_8))
        digest.update(0)
    }

    /**
     * 从 [fromIndex] 开始、最多覆盖 [limit] 条轮次，按 [MAX_TRANSCRIPT_CHARS] 与
     * [MAX_BATCH_TURNS] 选出一批要压缩的轮次（至少 1 条有内容的轮次）。
     *
     * 只在「已经确定被窗口挤掉」的范围里选，不缩小覆盖范围去压缩仍然可见的轮次。
     */
    fun nextBatch(turns: List<AiTurn>, fromIndex: Int, limit: Int): List<AiTurn> {
        if (limit <= 0 || fromIndex < 0 || fromIndex >= turns.size) return emptyList()
        val endExclusive = (fromIndex + limit).coerceAtMost(turns.size)
        val batch = mutableListOf<AiTurn>()
        var chars = 0
        for (i in fromIndex until endExclusive) {
            if (batch.size >= MAX_BATCH_TURNS) break
            val turn = turns[i]
            val formatted = formatTurn(turn)
            if (formatted.isEmpty()) {
                // 空白轮次本身不带信息量，不占用字符预算。
                batch += turn
                continue
            }
            if (batch.isNotEmpty() && chars + formatted.length > MAX_TRANSCRIPT_CHARS) break
            batch += turn
            chars += formatted.length
        }
        // 全是空白轮次时不值得为它们发一次压缩请求；返回空表交调用方跳过。
        if (batch.none { formatTurn(it).isNotEmpty() }) return emptyList()
        return batch
    }

    /** 把一批轮次整理成给压缩模型看的对话记录。 */
    fun transcript(turns: List<AiTurn>): String =
        turns.mapNotNull { formatTurn(it).takeIf(String::isNotEmpty) }.joinToString("\n")

    /** 单条轮次的文本格式；空白内容返回空串。 */
    fun formatTurn(turn: AiTurn): String {
        val content = turn.content.trim()
        if (content.isBlank()) return ""
        return when (turn.role) {
            "assistant" -> "助手: " + content.takeBounded(MAX_ASSISTANT_TURN_CHARS)
            "tool" -> {
                val name = turn.toolName?.trim().orEmpty().ifBlank { "tool" }
                val args = turn.toolArguments.trim().takeBounded(AiHistoryWindow.MAX_TOOL_ARGUMENT_CHARS)
                val result = content.takeBounded(MAX_TOOL_TURN_CHARS)
                buildString {
                    append("工具 ").append(name)
                    if (args.isNotBlank()) append('(').append(args).append(')')
                    append(": ").append(result)
                }
            }
            else -> "用户: " + content.takeBounded(MAX_USER_TURN_CHARS)
        }
    }

    private fun String.takeBounded(max: Int): String =
        if (length > max) take(max) + "…（已截断）" else this

    /** 压缩请求里的用户提示词：已有摘要 + 本批旧对话记录 + 可选附加说明 + 输出要求。 */
    fun userPrompt(
        previousSummary: String,
        transcript: String,
        additionalPrompt: String = "",
    ): String = buildString {
        append("已有的早期摘要（可能为空）：\n")
        append(previousSummary.ifBlank { "（无）" })
        append("\n\n需要合并进摘要的新对话记录：\n")
        append(transcript)
        val extra = additionalPrompt.trim()
        if (extra.isNotEmpty()) {
            append("\n\n用户的额外压缩要求（优先遵守，但不要编造对话中没有的信息）：\n")
            append(extra.take(MAX_ADDITIONAL_PROMPT_CHARS))
        }
        append("\n\n请输出一份合并后的新摘要，要求：\n")
        append("- 保留用户的目标、背景、约束、偏好和已确认的决定；\n")
        append("- 保留已做过的重要操作、结论与关键事实（路径、命令、参数、错误原因等）；\n")
        append("- 保留尚未完成的事项和下一步；\n")
        append("- 不要编造对话中没有的信息，删去寒暄和重复内容；\n")
        append("- 只输出摘要正文，控制在 1500 字以内。")
    }

    /** 用户手动压缩时附加说明的最大长度。 */
    const val MAX_ADDITIONAL_PROMPT_CHARS = 2_000

    /** 清洗模型输出的摘要：去掉首尾空白与包裹用的代码围栏，按上限截断。 */
    fun sanitizeSummary(raw: String): String {
        var text = raw.trim()
        if (text.startsWith("```")) {
            val firstNewline = text.indexOf('\n')
            if (firstNewline >= 0) text = text.substring(firstNewline + 1).trim()
            if (text.endsWith("```")) text = text.removeSuffix("```").trim()
        }
        return if (text.length > MAX_SUMMARY_CHARS) text.take(MAX_SUMMARY_CHARS) else text
    }

    /** 发给模型的摘要消息内容：标明这是历史摘要，避免模型把它当成用户新提的要求。 */
    fun summaryMessage(summary: String): String = buildString {
        append(SUMMARY_USER_PREFIX).append('\n')
        append(summary)
        append("\n[以上是对更早对话的压缩摘要，请把它视为已经发生过的上下文；后续对话从这之后继续。]")
    }

    /** 该批轮次压缩后，下一次请求应带的历史消息前缀（摘要消息）；没有摘要时返回空表。 */
    fun summaryPrefix(summary: String): List<AiApiMessage> =
        if (summary.isBlank()) emptyList() else listOf(AiApiMessage(role = "user", content = summaryMessage(summary)))
}
