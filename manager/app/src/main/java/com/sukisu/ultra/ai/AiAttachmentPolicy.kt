package com.sukisu.ultra.ai

import java.text.SimpleDateFormat
import java.util.Base64
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * 粘贴到输入框的长文本如何处理：
 * - [PlainText]：直接作为普通文本留在输入框；
 * - [AsAttachment]：文本过长，改走附件（UTF-8 编码后 base64，mime `text/plain`）；
 * - [Truncated]：附件名额已满，长文本只能截断保留前 N 字。
 */
sealed interface PasteTextDecision {
    /** 直接作为输入框普通文本。 */
    data class PlainText(val text: String) : PasteTextDecision

    /** 长文本转为附件；[sizeBytes] 为 UTF-8 原始字节数。 */
    data class AsAttachment(
        val name: String,
        val mimeType: String,
        val base64: String,
        val sizeBytes: Long,
    ) : PasteTextDecision

    /** 名额已满被截断；[text] 为前 [AiAttachmentPolicy.MAX_PASTE_TEXT_CHARS] 字，[originalChars] 为原长度。 */
    data class Truncated(val text: String, val originalChars: Int) : PasteTextDecision
}

/** 附件粗分类：决定 UI 图标与发送侧路由。 */
enum class AttachmentMediaKind { IMAGE, AUDIO, VIDEO, DOCUMENT, ARCHIVE, OTHER }

/**
 * 粘贴 / 附件策略常量与纯函数；不持有 Android Context，可在纯 JVM 单测里直接调用。
 * 附件文件总数上限沿用 ViewModel 现有的 MAX_PENDING_FILES，这里不另设冲突常量。
 */
object AiAttachmentPolicy {

    /** 粘贴文本超过该字符数不再直接进输入框，优先转附件。 */
    const val MAX_PASTE_TEXT_CHARS = 12_000

    private const val MAX_NAME_LENGTH = 120

    private val ARCHIVE_EXTENSIONS = setOf(
        "zip", "jar", "apk", "7z", "rar", "tar", "gz", "tgz", "xz", "bz2", "iso", "dmg", "cab", "lz", "zst",
    )

    private val DOCUMENT_EXTENSIONS = setOf(
        "pdf", "doc", "docx", "txt", "md", "markdown", "csv", "xls", "xlsx", "ppt", "pptx", "rtf",
        "json", "xml", "html", "htm", "epub", "ps", "odt", "ods", "odp", "pages", "key", "numbers",
    )

    /**
     * 判定一段粘贴文本的去向。
     *
     * @param raw 原始粘贴内容；
     * @param existingFileCount 输入框里已有的附件数；
     * @param maxFiles 附件名额上限（沿用现有 MAX_PENDING_FILES）；
     * @param nowMillis 时间戳，便于单测固定文件名。
     */
    fun preparePastedText(
        raw: String,
        existingFileCount: Int,
        maxFiles: Int,
        nowMillis: Long = System.currentTimeMillis(),
    ): PasteTextDecision {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return PasteTextDecision.PlainText("")
        if (trimmed.length <= MAX_PASTE_TEXT_CHARS) return PasteTextDecision.PlainText(trimmed)

        val bytes = trimmed.toByteArray(Charsets.UTF_8)
        if (existingFileCount < maxFiles) {
            // 统一 UTC 打戳，避免设备时区不同导致同一份草稿文件名漂移。
            val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }.format(Date(nowMillis))
            val rawName = "粘贴文本-$stamp.txt"
            return PasteTextDecision.AsAttachment(
                name = safeAttachmentFileName(rawName),
                mimeType = "text/plain",
                base64 = Base64.getEncoder().encodeToString(bytes),
                sizeBytes = bytes.size.toLong(),
            )
        }
        return PasteTextDecision.Truncated(
            text = trimmed.take(MAX_PASTE_TEXT_CHARS),
            originalChars = trimmed.length,
        )
    }

    /** 按 MIME 优先、扩展名兜底给附件分类。 */
    fun classifyAttachment(name: String, mimeType: String?): AttachmentMediaKind {
        val mime = mimeType?.lowercase(Locale.US).orEmpty()
        when {
            mime.startsWith("image/") -> return AttachmentMediaKind.IMAGE
            mime.startsWith("audio/") -> return AttachmentMediaKind.AUDIO
            mime.startsWith("video/") -> return AttachmentMediaKind.VIDEO
        }
        val extension = name.substringAfterLast('.', "").lowercase(Locale.US)
        return when {
            extension in ARCHIVE_EXTENSIONS -> AttachmentMediaKind.ARCHIVE
            extension in DOCUMENT_EXTENSIONS -> AttachmentMediaKind.DOCUMENT
            else -> AttachmentMediaKind.OTHER
        }
    }

    /** 图片 / 音频 / 视频属于可预览媒体附件；文档、压缩包、其他按普通文件附件处理。 */
    fun isSupportedMediaAttachment(name: String, mimeType: String?): Boolean =
        when (classifyAttachment(name, mimeType)) {
            AttachmentMediaKind.IMAGE, AttachmentMediaKind.AUDIO, AttachmentMediaKind.VIDEO -> true
            AttachmentMediaKind.DOCUMENT, AttachmentMediaKind.ARCHIVE, AttachmentMediaKind.OTHER -> false
        }

    /**
     * 清洗附件文件名：去掉路径前缀与控制字符，替换非法文件名字符，限制长度 120。
     * 结果不包含目录分隔符，可安全拼进本地临时文件路径。
     */
    fun safeAttachmentFileName(raw: String): String {
        val segment = raw
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .trim()
        val cleaned = segment
            .replace(Regex("[\\p{Cntrl}:\"*?<>|\\\\/]"), "_")
            .trim('.', ' ')
            .ifBlank { "attachment" }
        if (cleaned.length <= MAX_NAME_LENGTH) return cleaned
        val ext = cleaned.substringAfterLast('.', "")
        val base = cleaned.substringBeforeLast('.', cleaned)
        val keepBase = base.take(MAX_NAME_LENGTH - ext.length - 1)
        return if (ext.isEmpty()) keepBase else "$keepBase.$ext"
    }
}
