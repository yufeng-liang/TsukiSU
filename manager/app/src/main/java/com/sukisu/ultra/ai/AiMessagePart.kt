package com.sukisu.ultra.ai

import androidx.compose.runtime.Immutable
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 一条助手消息内部按事件顺序记录的内容分段。
 *
 * 对齐 rikkahub 的 `UIMessagePart`：模型可能在同一条消息里先思考、再输出一段正文、
 * 再思考……单靠 message 级的 `reasoning` + `content` 两个字段会丢掉这个顺序。
 * 工具消息仍由独立的 `role = TOOL` 消息承载，它们在时间线分组时与相邻的推理步骤
 * 一起并入同一个思维块。
 *
 * 新字段都有默认值；旧会话 JSON 没有 `parts` 时会由 [AiChatMessage.effectiveParts]
 * 用旧字段推导出「先思考、后正文」的顺序，仍可正常恢复。
 */
@Immutable
@Serializable
sealed interface AiMessagePart {
    val text: String

    /** 思考分段；时间字段与旧版 message 级字段口径一致（uptimeMillis）。 */
    @Immutable
    @Serializable
    @SerialName("reasoning")
    data class Reasoning(
        override val text: String = "",
        val reasoningMs: Long = 0L,
        val startedAt: Long = 0L,
        val finishedAt: Long = 0L,
    ) : AiMessagePart

    /** 正文分段。 */
    @Immutable
    @Serializable
    @SerialName("text")
    data class Text(
        override val text: String = "",
    ) : AiMessagePart
}

/**
 * 助手消息实际用于渲染/分组的 part 顺序。
 *
 * 新数据以 `parts` 为准；旧数据没有 `parts` 时按旧展示语义还原成「思考在前、正文在后」。
 */
internal fun AiChatMessage.effectiveParts(): List<AiMessagePart> {
    if (role != AiMessageRole.ASSISTANT) return emptyList()
    if (parts.isNotEmpty()) return parts
    return buildList {
        if (reasoning.isNotBlank() || reasoningMs > 0L) {
            add(
                AiMessagePart.Reasoning(
                    text = reasoning,
                    reasoningMs = reasoningMs,
                    startedAt = startedAt,
                    finishedAt = finishedAt,
                ),
            )
        }
        if (content.isNotBlank()) {
            add(AiMessagePart.Text(content))
        }
    }
}

/** 相邻的思考增量合并进同一个分段，中间没有别的 part 时不会拆成多条思考链。 */
internal fun appendReasoningPart(
    parts: List<AiMessagePart>,
    chunk: String,
    now: Long,
    fallbackStartedAt: Long = 0L,
): List<AiMessagePart> {
    if (chunk.isEmpty()) return parts
    val last = parts.lastOrNull()
    return if (last is AiMessagePart.Reasoning) {
        parts.dropLast(1) + last.copy(
            text = last.text + chunk,
            startedAt = last.startedAt.takeIf { it > 0L } ?: fallbackStartedAt.takeIf { it > 0L } ?: now,
            finishedAt = now,
        )
    } else {
        // message 级 startedAt 记录的是第一条思考的起点；同一条消息里正文之后才开始的
        // 第二段思考不能沿用它，否则实时计时与结算耗时都会从第一段开始时算起。
        val start = if (parts.any { it is AiMessagePart.Reasoning }) {
            now
        } else {
            fallbackStartedAt.takeIf { it > 0L } ?: now
        }
        parts + AiMessagePart.Reasoning(
            text = chunk,
            startedAt = start,
            finishedAt = now,
        )
    }
}

/** 相邻的正文增量合并进同一个分段；与推理分段交错时各占一段，顺序保持不变。 */
internal fun appendTextPart(
    parts: List<AiMessagePart>,
    chunk: String,
): List<AiMessagePart> {
    if (chunk.isEmpty()) return parts
    val last = parts.lastOrNull()
    return if (last is AiMessagePart.Text) {
        parts.dropLast(1) + last.copy(text = last.text + chunk)
    } else {
        parts + AiMessagePart.Text(text = chunk)
    }
}

/**
 * 一轮回复结束时补齐思考分段的耗时与起止时间。
 *
 * 单段思考沿用 message 级的精确口径（与旧版展示完全一致）；多条思考分段时按各自
 * 起止时间结算，避免把整轮所有思考时长重复加到每一段上。
 */
internal fun applyReasoningMetaToParts(
    parts: List<AiMessagePart>,
    reasoningMs: Long,
    startedAt: Long,
    finishedAt: Long,
): List<AiMessagePart> {
    if (parts.isEmpty()) return parts
    val reasoningCount = parts.count { it is AiMessagePart.Reasoning }
    if (reasoningCount == 0) return parts
    return parts.map { part ->
        if (part !is AiMessagePart.Reasoning) return@map part
        val partStart = if (reasoningCount == 1) {
            startedAt.takeIf { it > 0L }
                ?: part.startedAt.takeIf { it > 0L }
                ?: 0L
        } else {
            part.startedAt.takeIf { it > 0L }
                ?: startedAt.takeIf { it > 0L }
                ?: 0L
        }
        val partEnd = if (reasoningCount == 1) {
            finishedAt.takeIf { it > 0L }
                ?: part.finishedAt.takeIf { it > 0L }
                ?: 0L
        } else {
            part.finishedAt.takeIf { it > 0L }
                ?: finishedAt.takeIf { it > 0L }
                ?: 0L
        }
        val ms = when {
            reasoningCount == 1 && reasoningMs > 0L -> reasoningMs
            partEnd > partStart -> partEnd - partStart
            part.reasoningMs > 0L -> part.reasoningMs
            else -> 0L
        }
        part.copy(
            reasoningMs = ms,
            startedAt = partStart,
            finishedAt = partEnd,
        )
    }
}