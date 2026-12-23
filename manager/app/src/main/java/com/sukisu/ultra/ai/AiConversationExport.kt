package com.sukisu.ultra.ai

import android.content.Context
import android.net.Uri
import androidx.core.content.edit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * 会话导出选项。
 *
 * @param includeThinking 是否把助手思考过程（reasoning / thinking）写进导出文档。
 * @param includeToolDetails 是否在工具调用段附带参数与结果摘要；关闭后只保留工具名。
 */
data class AiExportOptions(
    val includeThinking: Boolean = true,
    val includeToolDetails: Boolean = true,
)

/**
 * 导出偏好（复用与分享图相同的 `ai_assistant` SharedPreferences）。
 *
 * 纯读写键值，不做任何 UI 组装；是否包含思考由用户在导出入口选择，这里只负责记忆上次选择。
 */
object AiExportPrefs {
    private const val PREFS = "ai_assistant"
    private const val KEY_INCLUDE_THINKING = "export_include_thinking"

    fun includeThinking(context: Context): Boolean =
        prefs(context).getBoolean(KEY_INCLUDE_THINKING, true)

    fun setIncludeThinking(context: Context, value: Boolean) {
        prefs(context).edit { putBoolean(KEY_INCLUDE_THINKING, value) }
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}

/** 正文摘要截断长度；工具参数 / 结果摘要另用更短的上限，避免单条工具记录把文档撑爆。 */
private const val BODY_TRUNCATE_LIMIT = 1500
private const val DETAIL_TRUNCATE_LIMIT = 600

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

    messages.forEach { message -> appendMessage(out, message, options) }

    out.append("\n---\n\n")
    out.append("由 TsukiSU AI 助手导出。\n")
    return out.toString()
}

private fun appendMessage(
    out: StringBuilder,
    message: AiChatMessage,
    options: AiExportOptions,
) {
    when (message.role) {
        AiMessageRole.USER -> appendUserMessage(out, message)
        AiMessageRole.ASSISTANT -> appendAssistantMessage(out, message, options)
        AiMessageRole.TOOL -> appendToolMessage(out, message, options)
        AiMessageRole.ERROR -> {
            out.append("## 错误\n\n")
            out.append(truncate(message.content, BODY_TRUNCATE_LIMIT)).append("\n\n")
        }
    }
}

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
        when (part) {
            is AiMessagePart.Reasoning -> {
                if (!options.includeThinking) return@forEach
                if (part.text.isBlank()) return@forEach
                out.append("### 思考过程\n\n")
                out.append(truncate(part.text, BODY_TRUNCATE_LIMIT)).append("\n\n")
            }
            is AiMessagePart.Text -> {
                if (part.text.isBlank()) return@forEach
                out.append("### 回复\n\n")
                out.append(truncate(part.text, BODY_TRUNCATE_LIMIT)).append("\n\n")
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
    return text.take(limit) + "\n…（内容过长已截断）"
}

private const val DEFAULT_TITLE = "AI 对话"
private const val MAX_NAME_LENGTH = 80
