package com.sukisu.ultra.ai

import java.security.MessageDigest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import kotlinx.serialization.json.putJsonArray

/**
 * 长文本附件的按需读取（对齐 rikkahub 提交 194e83f 的 read_document 思路）。
 *
 * 以前 `AiApi.fileDataUriText()` 把所有文本附件截断在 8K 字符处，模型看不到后面的内容，
 * 也没有办法再取。现在超过 [MAX_INLINE_TEXT_CHARS] 的文本附件只内联开头
 * [PREVIEW_CHARS] 字的预览和一份 `<UploadFile id="..." ...>` 标记；模型需要更多内容时
 * 调用 [TOOL_NAME] 工具，按 offset 分段读取或按 query 关键词搜索，工具从当前消息的附件里
 * 取全文（附件只随当前用户消息发送，不会进入历史，所以这里只查当前消息的附件）。
 */
object AiAttachmentReader {
    const val TOOL_NAME = "read_attachment"

    /** 文本内容不超过该字符数时整段内联，超过后改为预览 + 工具按需读取。 */
    const val MAX_INLINE_TEXT_CHARS = 20_000

    /** 长文本内联预览的字符数。 */
    const val PREVIEW_CHARS = 1_000

    /** 工具单次读取的默认字符数。 */
    const val DEFAULT_READ_CHARS = 8_000

    /** 工具单次读取允许的最大字符数；再多会挤占模型上下文。 */
    const val MAX_READ_CHARS = 20_000

    const val MAX_SEARCH_RESULTS = 20

    /** 搜索命中片段前后各保留的上下文字符数。 */
    const val SNIPPET_CONTEXT_CHARS = 80

    private const val ID_HEX_LEN = 8

    /** 稳定的短文件 id：文件名 + 大小 + base64 首尾片段做 SHA-256，只取前 8 位十六进制。 */
    fun attachmentId(file: AiFileAttachment): String {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(file.name.toByteArray(Charsets.UTF_8))
        digest.update(0)
        digest.update(file.sizeBytes.toString().toByteArray(Charsets.UTF_8))
        digest.update(0)
        digest.update(file.base64.take(1024).toByteArray(Charsets.UTF_8))
        digest.update(0)
        digest.update(file.base64.takeLast(1024).toByteArray(Charsets.UTF_8))
        val bytes = digest.digest()
        val hex = StringBuilder(ID_HEX_LEN)
        for (i in 0 until ID_HEX_LEN / 2) {
            val value = bytes[i].toInt() and 0xFF
            hex.append("0123456789abcdef"[value shr 4])
            hex.append("0123456789abcdef"[value and 0x0F])
        }
        return hex.toString()
    }

    /** 只保留能安全写进 `<UploadFile name="...">` 标记的名字：去引号/换行并限长。 */
    fun markerName(name: String): String = name
        .replace('"', '\'')
        .replace('\n', ' ')
        .replace('\r', ' ')
        .take(120)

    /** 如果附件是长文本则返回其解码后的全文，否则 null（二进制、非文本或短文本）。 */
    fun longText(file: AiFileAttachment): String? {
        val text = AiTextAttachmentSniffer.decodeText(file.base64) ?: return null
        return text.takeIf { it.length > MAX_INLINE_TEXT_CHARS }
    }

    /** 从一组附件里挑出需要工具按需读取的长文本附件；短文本/二进制不暴露工具。 */
    fun longTextAttachments(files: List<AiFileAttachment>): List<AiFileAttachment> =
        files.filter { longText(it) != null }

    /**
     * 长文本附件的内联块：`<UploadFile>` 标记 + 前 [PREVIEW_CHARS] 字预览 + 提示调用工具。
     * 短文本附件不走这里，保持原来的整段内联行为。
     */
    fun previewBlock(file: AiFileAttachment, text: String): String = buildString {
        val id = attachmentId(file)
        append("<UploadFile id=\"").append(id).append("\" name=\"")
            .append(markerName(file.name)).append("\" chars=\"").append(text.length).append("\">\n")
        append(text, 0, minOf(PREVIEW_CHARS, text.length))
        append("\n[Preview truncated: only the first ")
            .append(minOf(PREVIEW_CHARS, text.length))
            .append(" of ").append(text.length)
            .append(" characters are shown. Use the ").append(TOOL_NAME)
            .append(" tool with file_id=\"").append(id)
            .append("\" and offset to read more, or query to search this file.]\n</UploadFile>")
    }

    /** 工具声明：只在本次消息带长文本附件时加入工具列表，避免给普通对话增加无关 token。 */
    fun toolSpec(): AiToolSpec = AiToolSpec(
        name = TOOL_NAME,
        description = "Read more of a long text attachment that was truncated to a preview. " +
            "Use the file_id from the <UploadFile id=\"...\"> marker in the user message. " +
            "Pass offset to read a slice, or query to search for matching text with surrounding context.",
        parameters = buildJsonObject {
            put("type", "object")
            putJsonObject("properties") {
                putJsonObject("file_id") {
                    put("type", "string")
                    put("description", "The id attribute from the <UploadFile> marker.")
                }
                putJsonObject("offset") {
                    put("type", "integer")
                    put("description", "0-based character offset to start reading from when query is omitted.")
                }
                putJsonObject("query") {
                    put("type", "string")
                    put("description", "Optional case-insensitive literal search text; matching snippets are returned.")
                }
            }
            putJsonArray("required") { add(JsonPrimitive("file_id")) }
        },
    )

    /** 执行工具调用：返回给模型的可读文本（出错也以普通文本返回，不抛异常）。 */
    fun execute(args: JsonObject, attachments: List<AiFileAttachment>): String {
        val fileId = args.str("file_id")
        if (fileId.isNullOrBlank()) {
            return "Error: file_id is required. Available: " + describeAvailable(attachments)
        }
        val file = attachments.firstOrNull { attachmentId(it) == fileId }
            ?: return "Error: attachment not found: $fileId. Available: " + describeAvailable(attachments)
        val text = longText(file)
            ?: return "Error: attachment $fileId is not a long text attachment. Available: " + describeAvailable(attachments)
        val query = args.str("query").orEmpty()
        if (query.isNotBlank()) {
            return search(file, text, query, args.int("max_results"))
        }
        val offset = args.int("offset") ?: 0
        val maxChars = (args.int("max_chars") ?: DEFAULT_READ_CHARS).coerceIn(1, MAX_READ_CHARS)
        return read(file, text, offset, maxChars)
    }

    /** 按 offset 读取一段文本，优先在换行处收尾，不拆开代理对（emoji 等）。 */
    fun read(file: AiFileAttachment, text: String, offset: Int, maxChars: Int): String {
        val total = text.length
        if (total == 0) return "[${file.name}] is empty."
        var start = offset.coerceIn(0, total)
        // 调用方给的 offset 落在低位代理上时往回收一格，保证不拆开代理对。
        if (start in 1 until total && text[start].isLowSurrogate() && text[start - 1].isHighSurrogate()) {
            start--
        }
        if (start >= total) {
            return "[${file.name}] offset $offset is beyond the end of the file (total $total chars). " +
                "Use offset 0..${(total - 1).coerceAtLeast(0)}."
        }
        var end = (start.toLong() + maxChars).coerceAtMost(total.toLong()).toInt()
        if (end < total && end > start &&
            text[end].isLowSurrogate() && text[end - 1].isHighSurrogate()
        ) {
            // 正文至少已有 1 个字就往回收一格；只允许 1 个字时往前扩一格，避免返回半个 emoji。
            if (end - start > 1) end-- else end++
        }
        if (end < total) {
            val lastNewline = text.lastIndexOf('\n', end - 1)
            if (lastNewline >= start + maxChars / 2) {
                end = lastNewline + 1
            }
        }
        val body = text.substring(start, end)
        val header = "[${file.name} | chars $start-$end of $total]"
        return if (end < total) {
            "$header\n$body\n[next offset: $end]"
        } else {
            "$header\n$body\n[end of file]"
        }
    }

    /** 字面量、大小写不敏感地搜索关键词，返回命中位置与上下文片段。 */
    fun search(file: AiFileAttachment, text: String, query: String, limit: Int?): String {
        val maxResults = (limit ?: MAX_SEARCH_RESULTS).coerceIn(1, MAX_SEARCH_RESULTS)
        val hits = mutableListOf<String>()
        var from = 0
        var totalHits = 0
        while (hits.size < maxResults) {
            val index = text.indexOf(query, startIndex = from, ignoreCase = true)
            if (index < 0) break
            totalHits++
            val snippetStart = (index - SNIPPET_CONTEXT_CHARS).coerceAtLeast(0)
            var snippetEnd = (index + query.length + SNIPPET_CONTEXT_CHARS).coerceAtMost(text.length)
            // 不拆代理对
            if (snippetEnd < text.length && snippetEnd > 0 &&
                text[snippetEnd].isLowSurrogate() && text[snippetEnd - 1].isHighSurrogate()
            ) {
                snippetEnd++
            }
            val snippet = text.substring(snippetStart, snippetEnd).replace("\n", "\\n")
            hits += "#$totalHits @$index: $snippet"
            from = index + query.length.coerceAtLeast(1)
        }
        return if (hits.isEmpty()) {
            "No matches for \"$query\" in ${file.name} (total ${text.length} chars)."
        } else {
            val truncatedNote = if (text.indexOf(query, from, ignoreCase = true) >= 0) {
                "\n[more matches omitted; refine the query or use offset to read a range]"
            } else {
                ""
            }
            "[${file.name} | query \"$query\" | ${hits.size} match(es)]\n" +
                hits.joinToString("\n") + truncatedNote
        }
    }

    private fun describeAvailable(attachments: List<AiFileAttachment>): String =
        if (attachments.isEmpty()) {
            "(none)"
        } else {
            attachments.joinToString(", ") { "${attachmentId(it)}=${markerName(it.name)}" }
        }

    private fun JsonObject.str(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull

    private fun JsonObject.int(key: String): Int? =
        (this[key] as? JsonPrimitive)?.let { it.intOrNull ?: it.contentOrNull?.trim()?.toIntOrNull() }
}
