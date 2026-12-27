package com.sukisu.ultra.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

/** 粘贴 / 附件策略纯单测：不依赖 Android 框架。 */
class AiAttachmentPolicyTest {

    @Test
    fun blankPasteBecomesEmptyPlainText() {
        val decision = AiAttachmentPolicy.preparePastedText("   \n\t ", existingFileCount = 0, maxFiles = 5)
        assertTrue(decision is PasteTextDecision.PlainText)
        assertEquals("", (decision as PasteTextDecision.PlainText).text)
    }

    @Test
    fun shortPasteStaysPlainText() {
        val text = "晚上吃火锅"
        val decision = AiAttachmentPolicy.preparePastedText(text, existingFileCount = 0, maxFiles = 5)
        assertTrue(decision is PasteTextDecision.PlainText)
        assertEquals(text, (decision as PasteTextDecision.PlainText).text)
    }

    @Test
    fun longPasteBecomesAttachmentWhenSlotFree() {
        val longText = "长文".repeat(7_000)
        val decision = AiAttachmentPolicy.preparePastedText(
            raw = longText,
            existingFileCount = 1,
            maxFiles = 5,
            nowMillis = 1700000000123L,
        )

        assertTrue(decision is PasteTextDecision.AsAttachment)
        val attachment = decision as PasteTextDecision.AsAttachment
        assertEquals("粘贴文本-20231114-221320.txt", attachment.name)
        assertEquals("text/plain", attachment.mimeType)
        val bytes = longText.toByteArray(Charsets.UTF_8)
        assertEquals(bytes.size.toLong(), attachment.sizeBytes)
        // base64 可解回原文，UTF-8 口径一致。
        assertEquals(longText, String(Base64.getDecoder().decode(attachment.base64), Charsets.UTF_8))
    }

    @Test
    fun longPasteIsTruncatedWhenFileSlotsFull() {
        val longText = "A".repeat(AiAttachmentPolicy.MAX_PASTE_TEXT_CHARS + 500)
        val decision = AiAttachmentPolicy.preparePastedText(
            raw = longText,
            existingFileCount = 5,
            maxFiles = 5,
        )

        assertTrue(decision is PasteTextDecision.Truncated)
        val truncated = decision as PasteTextDecision.Truncated
        assertEquals(AiAttachmentPolicy.MAX_PASTE_TEXT_CHARS, truncated.text.length)
        assertEquals(longText.length, truncated.originalChars)
        assertEquals(longText.take(AiAttachmentPolicy.MAX_PASTE_TEXT_CHARS), truncated.text)
    }

    @Test
    fun classifyByMimeTypeAndExtension() {
        assertEquals(AttachmentMediaKind.IMAGE, AiAttachmentPolicy.classifyAttachment("a.png", "image/png"))
        assertEquals(AttachmentMediaKind.AUDIO, AiAttachmentPolicy.classifyAttachment("a.mp3", "audio/mpeg"))
        assertEquals(AttachmentMediaKind.VIDEO, AiAttachmentPolicy.classifyAttachment("a.mp4", "video/mp4"))
        assertEquals(AttachmentMediaKind.DOCUMENT, AiAttachmentPolicy.classifyAttachment("a.pdf", "application/octet-stream"))
        assertEquals(AttachmentMediaKind.DOCUMENT, AiAttachmentPolicy.classifyAttachment("a.txt", null))
        assertEquals(AttachmentMediaKind.ARCHIVE, AiAttachmentPolicy.classifyAttachment("a.zip", "application/zip"))
        assertEquals(AttachmentMediaKind.ARCHIVE, AiAttachmentPolicy.classifyAttachment("a.apk", null))
        assertEquals(AttachmentMediaKind.OTHER, AiAttachmentPolicy.classifyAttachment("a.xyz", "application/octet-stream"))
    }

    @Test
    fun mediaAttachmentDetection() {
        assertTrue(AiAttachmentPolicy.isSupportedMediaAttachment("a.jpg", "image/jpeg"))
        assertTrue(AiAttachmentPolicy.isSupportedMediaAttachment("a.wav", "audio/wav"))
        assertTrue(AiAttachmentPolicy.isSupportedMediaAttachment("a.mkv", "video/x-matroska"))
        assertFalse(AiAttachmentPolicy.isSupportedMediaAttachment("a.pdf", "application/pdf"))
        assertFalse(AiAttachmentPolicy.isSupportedMediaAttachment("a.zip", "application/zip"))
        assertFalse(AiAttachmentPolicy.isSupportedMediaAttachment("a.bin", "application/octet-stream"))
    }

    @Test
    fun safeFileNameStripsPathAndIllegalChars() {
        assertEquals(
            "a_b_.txt",
            AiAttachmentPolicy.safeAttachmentFileName("a:b?.txt"),
        )
        // 路径前缀与目录分隔符被去掉，只保留最后一段文件名（不把 ../ 带进路径）。
        assertEquals(
            "report.docx",
            AiAttachmentPolicy.safeAttachmentFileName("/sdcard/../docs/report.docx"),
        )
        assertEquals(
            "report.docx",
            AiAttachmentPolicy.safeAttachmentFileName("C:\\Users\\me\\report.docx"),
        )
        assertEquals("attachment", AiAttachmentPolicy.safeAttachmentFileName("   "))
        assertEquals("attachment", AiAttachmentPolicy.safeAttachmentFileName("..."))
    }

    @Test
    fun safeFileNameIsCappedAt120Chars() {
        val raw = "文件".repeat(100) + ".zip"
        val cleaned = AiAttachmentPolicy.safeAttachmentFileName(raw)
        assertTrue(cleaned.length <= 120)
        assertTrue(cleaned.endsWith(".zip"))
    }
}
