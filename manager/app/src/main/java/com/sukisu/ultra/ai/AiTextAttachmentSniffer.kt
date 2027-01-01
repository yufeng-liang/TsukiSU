package com.sukisu.ultra.ai

import java.nio.charset.Charset
import java.util.Base64

/**
 * 文本附件识别：直接看内容而不是只看 MIME。
 *
 * Android 的文件选择器对 `.log`、`.conf`、`.kt` 这类扩展名经常给出
 * `application/octet-stream`；只信 MIME 白名单会把真正的纯文本当成二进制丢掉。
 * 这里按 rikkahub 提交 f9b7ba0 的做法嗅探文件开头的一小段字节：
 * - 带 UTF-16 BOM（FE FF / FF FE）按 UTF-16 解码；
 * - 出现 0 字节（NUL）判为二进制；
 * - 控制字符（不含换行、回车、制表符与 ESC）占比超过约 2% 判为二进制
 *   （压缩数据的控制字节约占 9%，纯文本几乎为 0）；
 * - 其余按 UTF-8 处理。
 */
object AiTextAttachmentSniffer {
    /** 只解码开头这么多字节来判断类型，够用且不用把 10MB 附件整个解码一遍。 */
    private const val SNIFF_BYTES = 8 * 1024

    /** 8KB 原始字节对应的 base64 前缀长度（必须是 4 的倍数）。 */
    private const val SNIFF_BASE64_CHARS = ((SNIFF_BYTES + 2) / 3) * 4

    /** 判定文件内容的字符集；返回 null 表示看起来是二进制。 */
    fun detectCharset(base64: String): Charset? {
        val head = decodeHead(base64) ?: return null
        return detectCharset(head)
    }

    /** 从文件开头字节推断字符集；供单测和内部复用。 */
    fun detectCharset(head: ByteArray): Charset? {
        if (head.isEmpty()) return Charsets.UTF_8
        if (head.size >= 2) {
            val b0 = head[0].toInt() and 0xFF
            val b1 = head[1].toInt() and 0xFF
            if ((b0 == 0xFE && b1 == 0xFF) || (b0 == 0xFF && b1 == 0xFE)) return Charsets.UTF_16
        }
        var controls = 0
        for (byte in head) {
            val value = byte.toInt() and 0xFF
            if (value == 0) return null
            // 允许换行 LF/CR、制表符 TAB、退格 BS、换页 FF 与 ESC（日志里的 ANSI 颜色码）。
            val isControl = value in 1..7 || value in 14..26 || value in 28..31
            if (isControl) controls++
        }
        if (controls * 50 > head.size) return null
        return Charsets.UTF_8
    }

    /**
     * 按内容识别并解码为文本；二进制或 base64 损坏返回 null。
     *
     * 文本会去掉开头的 UTF-8/UTF-16 BOM（解码 UTF-16 时 BOM 已被 JDK 吃掉，UTF-8 需要手动去）。
     */
    fun decodeText(base64: String): String? {
        val charset = detectCharset(base64) ?: return null
        val bytes = runCatching { Base64.getDecoder().decode(base64) }.getOrNull() ?: return null
        return String(bytes, charset).removePrefix("\uFEFF")
    }

    private fun decodeHead(base64: String): ByteArray? {
        if (base64.isEmpty()) return ByteArray(0)
        val prefix = if (base64.length > SNIFF_BASE64_CHARS) base64.substring(0, SNIFF_BASE64_CHARS) else base64
        return runCatching { Base64.getDecoder().decode(prefix) }.getOrNull()
    }
}
