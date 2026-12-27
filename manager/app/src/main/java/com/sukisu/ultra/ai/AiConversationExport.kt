package com.sukisu.ultra.ai

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** 分享 / 导出的内容范围。 */
enum class AiShareScope {
    /** 仅当前点击分享的这条助手消息（连同对应提问上下文）。 */
    CURRENT_MESSAGE,

    /** 整个会话，按消息时间顺序输出。 */
    WHOLE_CONVERSATION,
}

/** 分享 / 导出的格式。 */
enum class AiShareFormat { IMAGE, MARKDOWN }

/**
 * 分享预览里的设置，默认值固定且不跨会话记忆：
 * 当前这条消息、图片格式、浅色、包含我的提问、不包含思考 / 工具过程。
 */
data class AiShareSettings(
    val scope: AiShareScope = AiShareScope.CURRENT_MESSAGE,
    val format: AiShareFormat = AiShareFormat.IMAGE,
    val darkTheme: Boolean = false,
    val includeUser: Boolean = true,
    val includeThinkingTools: Boolean = false,
)

/**
 * 会话导出选项。
 *
 * @param includeThinking 是否把助手思考过程（reasoning / thinking）写进导出文档。
 * @param includeToolDetails 是否在工具调用段附带参数与结果摘要；关闭后只保留工具名。
 * @param includeUser 是否包含用户的提问消息。
 * @param includeTools 是否输出工具调用消息；关闭后整段工具记录都不写。
 */
data class AiExportOptions(
    val includeThinking: Boolean = true,
    val includeToolDetails: Boolean = true,
    val includeUser: Boolean = true,
    val includeTools: Boolean = true,
)

/**
 * 按分享范围挑出实际参与渲染 / 导出的消息，保持原始时间顺序。
 *
 * 当前消息：取它所在的那一整轮（最近一条用户提问到目标助手消息之间，保持原始消息顺序），
 * 这样「当前这条消息」与单轮会话的「整个会话」内容完全一致，切换范围可复用同一份预览缓存；
 * [includeUser] 为 false 时只滤掉用户消息。整个会话：全部消息按时间顺序返回，[includeUser] 为 false
 * 时滤掉用户消息。工具消息始终保留在列表里，是否显示过程由渲染器 / [AiExportOptions] 决定
 * （工具图片与 UI 卡片不因关闭过程而丢失）。
 */
fun collectAiShareMessages(
    messages: List<AiChatMessage>,
    targetMessageId: String,
    scope: AiShareScope,
    includeUser: Boolean,
): List<AiChatMessage> {
    if (scope == AiShareScope.WHOLE_CONVERSATION) {
        return messages.filter { includeUser || it.role != AiMessageRole.USER }
    }
    val targetIndex = messages.indexOfLast { it.id == targetMessageId }
    if (targetIndex < 0) return emptyList()
    val userIndex = messages.subList(0, targetIndex)
        .indexOfLast { it.role == AiMessageRole.USER }
    val turnStart = if (userIndex >= 0) userIndex else targetIndex
    return messages.subList(turnStart, targetIndex + 1)
        .filter { includeUser || it.role != AiMessageRole.USER }
}

/** 当前范围下是否存在可包含的提问（用于禁用“包含我的提问”开关）。 */
fun hasUserQuestionForShare(
    messages: List<AiChatMessage>,
    targetMessageId: String,
    scope: AiShareScope,
): Boolean = when (scope) {
    AiShareScope.WHOLE_CONVERSATION -> messages.any { it.role == AiMessageRole.USER }
    AiShareScope.CURRENT_MESSAGE -> {
        val targetIndex = messages.indexOfLast { it.id == targetMessageId }
        targetIndex > 0 && messages.subList(0, targetIndex).any { it.role == AiMessageRole.USER }
    }
}

/** 根据分享设置把对应范围的消息拼成 Markdown 文档；纯函数便于单测。 */
fun buildShareMarkdown(
    title: String,
    exportedAtMillis: Long,
    messages: List<AiChatMessage>,
    targetMessageId: String,
    settings: AiShareSettings,
): String {
    val scoped = collectAiShareMessages(
        messages = messages,
        targetMessageId = targetMessageId,
        scope = settings.scope,
        includeUser = settings.includeUser,
    )
    val options = AiExportOptions(
        includeThinking = settings.includeThinkingTools,
        includeToolDetails = settings.includeThinkingTools,
        includeUser = settings.includeUser,
        includeTools = settings.includeThinkingTools,
    )
    return buildConversationMarkdown(title, exportedAtMillis, scoped, options)
}

/** 正文摘要截断长度；工具参数 / 结果摘要用另一档上限，整体另有硬上限兜底。 */
internal const val BODY_TRUNCATE_LIMIT = 20_000
internal const val DETAIL_TRUNCATE_LIMIT = 4_000

/** 单份导出文档的硬上限（字符数），避免极端长会话在预览 / 保存 / 分享时占满内存。 */
internal const val MAX_EXPORT_TOTAL_CHARS = 200_000

private const val EXPORT_TOTAL_FOOTER = "\n---\n\n由 TsukiSU AI 助手导出。\n"
private const val EXPORT_TOTAL_TRUNCATED_NOTICE = "\n\n…（导出内容过长，后续已截断）\n"
private val EXPORT_BODY_BUDGET = MAX_EXPORT_TOTAL_CHARS - EXPORT_TOTAL_FOOTER.length

/**
 * 把整轮会话拼成一份 Markdown 文档。
 *
 * 组装全程不触碰 Android Context，方便单测直接验证；附件只写「张数 / 文件名 / 大小」，
 * 绝不落 base64 原文。
 *
 * @param title 会话标题；空白时使用默认标题。
 * @param exportedAtMillis 导出时刻（epoch 毫秒）。
 * @param messages 按时间顺序排列的消息。
 * @param options 导出开关。
 */
fun buildConversationMarkdown(
    title: String,
    exportedAtMillis: Long,
    messages: List<AiChatMessage>,
    options: AiExportOptions = AiExportOptions(),
): String {
    val out = StringBuilder()
    val displayTitle = title.trim().ifBlank { DEFAULT_TITLE }
    // 标题里的换行 / 回车压成空格，避免把一级标题折断成多行。
    out.append("# ").append(displayTitle.replace(Regex("[\\r\\n]"), " ")).append("\n\n")
    out.append("导出于 ").append(formatExportTime(exportedAtMillis)).append("\n\n")

    var truncatedByTotalLimit = false
    for (message in messages) {
        if (out.length >= EXPORT_BODY_BUDGET) {
            truncatedByTotalLimit = true
            break
        }
        appendMessage(out, message, options)
    }
    if (truncatedByTotalLimit || out.length > EXPORT_BODY_BUDGET) {
        val cutLimit = (EXPORT_BODY_BUDGET - EXPORT_TOTAL_TRUNCATED_NOTICE.length).coerceAtLeast(0)
        out.setLength(safeCharPrefixLength(out, cutLimit))
        out.append(EXPORT_TOTAL_TRUNCATED_NOTICE)
    }
    out.append(EXPORT_TOTAL_FOOTER)
    return out.toString()
}

private fun appendMessage(
    out: StringBuilder,
    message: AiChatMessage,
    options: AiExportOptions,
) {
    if (out.length >= EXPORT_BODY_BUDGET) return
    when (message.role) {
        AiMessageRole.USER -> if (options.includeUser) appendUserMessage(out, message)
        AiMessageRole.ASSISTANT -> appendAssistantMessage(out, message, options)
        AiMessageRole.TOOL -> if (options.includeTools) appendToolMessage(out, message, options)
        AiMessageRole.ERROR -> {
            out.append("## 错误\n\n")
            out.append(truncate(message.content, BODY_TRUNCATE_LIMIT)).append("\n\n")
        }
    }
}

/**
 * 注意：用户 / 模型正文、思考与工具参数结果均按原文写入 Markdown，**刻意不做 Markdown 转义**
 * （`#`、`|`、`[]`、`>`、反引号等控制字符原样保留）。模型回复本身常带标题、列表、代码块等排版，
 * 这里优先保真展示排版；代价是正文里的 Markdown 控制字符可能影响导出文档的结构，属有意取舍，不要顺手「修」成转义。
 */
private fun appendUserMessage(out: StringBuilder, message: AiChatMessage) {
    out.append("## 用户\n\n")
    if (message.content.isNotBlank()) {
        out.append(truncate(message.content, BODY_TRUNCATE_LIMIT)).append("\n\n")
    }
    // 附件只做引用：图片写张数，文件写名字与字节数；base64 原文绝不进入文档。
    if (message.images.isNotEmpty()) {
        out.append("- 附件：${message.images.size} 张图片\n")
    }
    message.files.forEach { file ->
        out.append("- 附件：${file.name}（${file.sizeBytes} 字节）\n")
    }
    if (message.images.isNotEmpty() || message.files.isNotEmpty()) out.append("\n")
}

private fun appendAssistantMessage(
    out: StringBuilder,
    message: AiChatMessage,
    options: AiExportOptions,
) {
    // 以 effectiveParts 为准：思考 / 正文交错顺序保留；旧消息没有 parts 时由它回退到
    // reasoning + content，不会把同一段正文重复写两遍。
    val parts = message.effectiveParts()
    parts.forEach { part ->
        if (out.length >= EXPORT_BODY_BUDGET) return@forEach
        when (part) {
            is AiMessagePart.Reasoning -> {
                if (!options.includeThinking) return@forEach
                val cleanReasoning = stripAiCardMarkers(part.text)
                if (cleanReasoning.isBlank()) return@forEach
                out.append("### 思考过程\n\n")
                out.append(truncate(cleanReasoning, BODY_TRUNCATE_LIMIT)).append("\n\n")
            }
            is AiMessagePart.Text -> {
                // 卡片定位标记只给渲染器用，绝不能出现在用户导出的 Markdown 正文里；
                // 帮助引用语法也收敛为正文后的「参考引用」列表，与聊天页底部引用区一致。
                val rawText = stripAiCardMarkers(part.text)
                val helpRef = parseHelpCitationRefs(rawText)
                val cleanText = stripHelpCitationMarkup(rawText)
                if (cleanText.isBlank() && helpRef.isEmpty) return@forEach
                if (cleanText.isNotBlank()) {
                    out.append("### 回复\n\n")
                    out.append(truncate(cleanText, BODY_TRUNCATE_LIMIT)).append("\n\n")
                }
                if (!helpRef.isEmpty) {
                    val labels = helpRef.titles.ifEmpty { helpRef.ids }.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
                    if (labels.isNotEmpty()) {
                        out.append("**参考引用：**\n\n")
                        labels.forEachIndexed { index, label ->
                            out.append("${index + 1}. 应用使用帮助 · $label\n")
                        }
                        out.append("\n")
                    }
                }
            }
        }
    }
}

private fun appendToolMessage(
    out: StringBuilder,
    message: AiChatMessage,
    options: AiExportOptions,
) {
    val name = message.toolName?.takeIf { it.isNotBlank() } ?: "tool"
    out.append("### 工具调用：$name\n\n")
    if (options.includeToolDetails) {
        if (message.toolArguments.isNotBlank()) {
            out.append("**参数：**\n\n")
            out.append(truncate(message.toolArguments, DETAIL_TRUNCATE_LIMIT)).append("\n\n")
        }
        if (message.content.isNotBlank()) {
            out.append("**结果：**\n\n")
            out.append(truncate(message.content, DETAIL_TRUNCATE_LIMIT)).append("\n\n")
        }
    }
}

/**
 * 把 epoch 毫秒格式化为本地时间字符串。
 *
 * 单独抽成函数便于测试传入固定 timestamp；默认用系统时区，避免在脆弱的时区换算上写断言。
 */
fun formatExportTime(
    millis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
): String {
    val formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
    return Instant.ofEpochMilli(millis).atZone(zone).format(formatter)
}

/**
 * 生成安全的导出文件名（不含 `.md` 后缀，后缀由调用方追加）。
 *
 * 规则：
 * - 去掉 `\ / : * ? " < > |` 与控制字符；
 * - 首尾点号、空格清掉，连续空白压成 `-`；
 * - 长度上限 80；
 * - 空白标题退化为 `ai-chat-<yyyyMMddHHmmss>`。
 */
fun safeExportFileName(title: String, nowMillis: Long): String {
    val cleaned = title.trim()
        .replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "")
        .trim()
        .trimStart('.', ' ')
    if (cleaned.isBlank()) {
        val stamp = DateTimeFormatter
            .ofPattern("yyyyMMddHHmmss", Locale.US)
            .format(Instant.ofEpochMilli(nowMillis).atZone(ZoneId.systemDefault()))
        return "ai-chat-$stamp"
    }
    return cleaned.replace(Regex("\\s+"), "-").take(MAX_NAME_LENGTH)
}

/**
 * 写出到 SAF 选择的 Uri。
 *
 * 在 IO 线程执行；任意异常（权限拒绝、流写入失败等）都吞掉并返回 false，不向上抛。
 * 调用方负责 Uri 的持久化授权与文件名后缀。
 */
suspend fun writeExportToUri(
    context: Context,
    uri: Uri,
    markdown: String,
): Boolean = withContext(Dispatchers.IO) {
    runCatching {
        val out = context.contentResolver.openOutputStream(uri) ?: return@runCatching false
        out.use { stream -> stream.write(markdown.toByteArray(Charsets.UTF_8)) }
        true
    }.getOrDefault(false)
}

private fun truncate(text: String, limit: Int): String {
    if (text.length <= limit) return text
    return text.substring(0, safeCharPrefixLength(text, limit)) + "\n…（内容过长已截断）"
}

/** 截断位置避开代理对中间，避免把 emoji 等补充平面字符从中间切开。 */
private fun safeCharPrefixLength(text: CharSequence, limit: Int): Int {
    var end = limit.coerceIn(0, text.length)
    if (end in 1 until text.length &&
        Character.isHighSurrogate(text[end - 1]) &&
        Character.isLowSurrogate(text[end])
    ) {
        end -= 1
    }
    return end
}

private const val DEFAULT_TITLE = "AI 对话"
private const val MAX_NAME_LENGTH = 80
