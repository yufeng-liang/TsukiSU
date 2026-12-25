package com.sukisu.ultra.ai

import androidx.compose.runtime.Immutable

/** 工具结果里发给模型的 UI 卡片占位标记格式：`[[ui_card:<cardId>]]`。 */
internal const val AI_UI_CARD_MARKER_PREFIX = "[[ui_card:"
internal val AI_UI_CARD_MARKER_REGEX = Regex("""\[\[ui_card:([A-Za-z0-9_-]+)]]""")

/** 只保留标记安全字符，防止模型返回的 tool_call_id 含空白/括号把标记语法弄坏。 */
internal fun sanitizeUiCardId(raw: String?, fallback: String = "card"): String {
    val cleaned = raw.orEmpty().trim()
        .filter { ch -> ch in 'a'..'z' || ch in 'A'..'Z' || ch in '0'..'9' || ch == '_' || ch == '-' }
        .take(80)
    if (cleaned.isNotEmpty()) return cleaned
    val fallbackId = fallback
        .filter { ch -> ch in 'a'..'z' || ch in 'A'..'Z' || ch in '0'..'9' || ch == '_' || ch == '-' }
        .take(48)
    return "card_" + fallbackId.ifEmpty { "ui" }
}

internal fun uiCardMarker(cardId: String): String = "$AI_UI_CARD_MARKER_PREFIX$cardId]]"

/** 没有显式 cardId 的旧消息用自身 id 兜底，保证同一张工具卡在恢复后仍能分组。 */
internal fun AiChatMessage.effectiveCardId(): String =
    cardId?.takeIf { it.isNotBlank() } ?: sanitizeUiCardId(null, id)

/** 去掉所有完整卡片标记；用于复制正文、Markdown 导出等纯文本场景。 */
internal fun stripAiCardMarkers(text: String): String = AI_UI_CARD_MARKER_REGEX.replace(text, "")

internal fun extractAiCardMarkerIds(text: String): List<String> =
    AI_UI_CARD_MARKER_REGEX.findAll(text).map { it.groupValues[1] }.toList()

/**
 * 流式输出时标记已经吐到 `[[ui_card:call_1` 这种形态、尚未闭合时的尾巴先隐藏，
 * 完整后由 [splitAiMarkdownSegments] 消费，避免标记字样闪现在正文里。
 * 只有完整的 `ui_card:` 前缀才隐藏：单独 `[[`、`[[ui_c` 等太短的前缀仍按普通文本保留，
 * 免得把 Markdown/普通双括号误删。
 */
internal fun stripTrailingPartialCardMarker(text: String): String {
    if (text.isEmpty()) return text
    val idx = text.lastIndexOf("[[")
    if (idx < 0) return text
    val tail = text.substring(idx)
    if (tail.contains("]]")) {
        // 已经闭合的完整标记在尾部时直接去掉；普通双括号文本保持不动。
        return if (AI_UI_CARD_MARKER_REGEX.matches(tail)) text.substring(0, idx) else text
    }
    val after = tail.removePrefix("[[")
    if (after.length > AI_UI_CARD_MARKER_PREFIX.length - 2 + 80) return text
    val prefix = AI_UI_CARD_MARKER_PREFIX.removePrefix("[[")
    if (!after.startsWith(prefix)) return text
    val idPart = after.removePrefix(prefix)
    if (idPart.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '_' || it == '-' }) {
        return text.substring(0, idx)
    }
    return text
}

/** 卡片分组：一次工具调用可能补出主消息 + 图片消息（共享 cardId），按 id 合并成一组一起渲染。 */
@Immutable
internal data class AiCardGroup(
    val cardId: String,
    val messages: List<AiChatMessage>,
)

/** 回复正文按标记切出来的片段：Markdown 文本或一张/一组 UI 卡片。 */
@Immutable
internal sealed interface AiContentSegment {
    val key: String

    @Immutable
    data class Markdown(
        val text: String,
        val index: Int,
    ) : AiContentSegment {
        override val key: String = "md:$index"
    }

    @Immutable
    data class Cards(
        val group: AiCardGroup,
    ) : AiContentSegment {
        override val key: String = "cards:${group.cardId}"
    }
}

@Immutable
internal data class AiCardPlacementPlan(
    val cardGroups: List<AiCardGroup>,
    val placedCardIds: Set<String>,
    val segmentsByBlockKey: Map<String, List<AiContentSegment>>,
)

/** 把有可渲染附加区的工具消息按 cardId 分组，保持首次出现顺序。 */
internal fun groupAiCardMessages(toolMessages: List<AiChatMessage>): List<AiCardGroup> {
    val groups = LinkedHashMap<String, MutableList<AiChatMessage>>()
    toolMessages.forEach { message ->
        if (message.role == AiMessageRole.TOOL && message.hasRenderableToolExtras()) {
            groups.getOrPut(message.effectiveCardId()) { mutableListOf() } += message
        }
    }
    return groups.map { (cardId, messages) -> AiCardGroup(cardId, messages) }
}

/**
 * 把一段助手正文按 `[[ui_card:<cardId>]]` 切成「文本 / 卡片」片段。
 *
 * - 已知且首次出现的 cardId：在标记处插入卡片，并从正文中移除标记；
 * - 未知或重复标记：只移除标记文字，不打断前后文，对应卡片仍走默认底部兜底（不会丢卡）；
 * - 没写标记的卡片不在这里出现，由调用方按旧规则放到回复底部（after_text）或思考块（before_text）。
 */
internal fun splitAiMarkdownSegments(
    raw: String,
    groupsById: Map<String, AiCardGroup>,
    placedCardIds: MutableSet<String>,
    streaming: Boolean = false,
): List<AiContentSegment> {
    val segments = mutableListOf<AiContentSegment>()
    val pending = StringBuilder()
    var last = 0
    var markdownIndex = 0

    fun flush() {
        var text = pending.toString().trim()
        pending.setLength(0)
        if (streaming) text = stripTrailingPartialCardMarker(text).trimEnd('\n', '\r')
        if (text.isNotEmpty()) {
            segments += AiContentSegment.Markdown(text, markdownIndex++)
        }
    }

    AI_UI_CARD_MARKER_REGEX.findAll(raw).forEach { match ->
        pending.append(raw, last, match.range.first)
        val id = match.groupValues[1]
        val group = groupsById[id]
        if (group != null && placedCardIds.add(id)) {
            flush()
            segments += AiContentSegment.Cards(group)
        }
        // 未知/重复标记只丢弃标记本身，继续累积后面的文字，避免把一句话拆成两段。
        last = match.range.last + 1
    }
    pending.append(raw, last, raw.length)
    flush()
    if (segments.isEmpty()) {
        val plain = if (streaming) stripTrailingPartialCardMarker(raw).trim() else raw.trim()
        segments += AiContentSegment.Markdown(plain, 0)
    }
    return segments
}

internal fun buildAiCardPlacementPlan(
    blocks: List<AiTurnBlock>,
    toolMessages: List<AiChatMessage>,
): AiCardPlacementPlan {
    val groups = groupAiCardMessages(toolMessages)
    val groupsById = groups.associateBy { it.cardId }
    val placed = mutableSetOf<String>()
    val segments = LinkedHashMap<String, List<AiContentSegment>>()
    blocks.forEach { block ->
        if (block is AiTurnBlock.Content) {
            segments[block.key] = splitAiMarkdownSegments(
                raw = block.text,
                groupsById = groupsById,
                placedCardIds = placed,
                streaming = block.streaming,
            )
        }
    }
    return AiCardPlacementPlan(
        cardGroups = groups,
        placedCardIds = placed.toSet(),
        segmentsByBlockKey = segments,
    )
}

/**
 * 给模型看的卡片定位说明：工具结果返回唯一 cardId 和标记写法，模型可在回复任意位置插标记。
 */
internal fun appendUiCardMarkerHint(result: String, cardId: String): String = buildString {
    append(result)
    if (isNotEmpty()) append("\n\n")
    append("UI card id: `").append(cardId).append("`. ")
    append("To place this card at a chosen position in your reply, put the exact marker ")
    append(uiCardMarker(cardId))
    append(" on its own line before or after any paragraph (for example right after the paragraph mentioning the card, or before the paragraph that introduces it). ")
    append("Omit the marker to keep the card at the bottom of the reply after all text. ")
    append("Use the marker at most once; it is hidden from the user and your prose must match where you put it.")
}