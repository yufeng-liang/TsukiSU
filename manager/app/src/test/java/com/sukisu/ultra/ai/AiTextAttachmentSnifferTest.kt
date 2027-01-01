package com.sukisu.ultra.ai

import java.nio.charset.Charset
import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AiTextAttachmentSnifferTest {
    private fun b64(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)

    @Test
    fun utf8ChineseTextIsRecognized() {
        val text = "日志内容：启动成功\nline 2\ttab"
        assertEquals(text, AiTextAttachmentSniffer.decodeText(b64(text.toByteArray(Charsets.UTF_8))))
        assertEquals(Charsets.UTF_8, AiTextAttachmentSniffer.detectCharset(text.toByteArray(Charsets.UTF_8)))
    }

    @Test
    fun utf8BomIsStripped() {
        val bytes = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + "abc".toByteArray()
        assertEquals("abc", AiTextAttachmentSniffer.decodeText(b64(bytes)))
    }

    @Test
    fun utf16BomsAreDecoded() {
        val le = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + "你好".toByteArray(Charsets.UTF_16LE)
        val be = byteArrayOf(0xFE.toByte(), 0xFF.toByte()) + "你好".toByteArray(Charsets.UTF_16BE)
        assertEquals(Charset.forName("UTF-16"), AiTextAttachmentSniffer.detectCharset(le))
        assertEquals("你好", AiTextAttachmentSniffer.decodeText(b64(le)))
        assertEquals("你好", AiTextAttachmentSniffer.decodeText(b64(be)))
    }

    @Test
    fun nulByteAndPngHeaderAreBinary() {
        assertNull(AiTextAttachmentSniffer.detectCharset(byteArrayOf(0x41, 0x00, 0x42)))
        val png = byteArrayOf(
            0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00, 0x00, 0x00, 0x0D,
        )
        assertNull(AiTextAttachmentSniffer.decodeText(b64(png)))
    }

    @Test
    fun controlCharRatioBoundaryIsTwoPercent() {
        // 100 字节里 2 个控制字符（2%）仍算文本，3 个（3%）判为二进制。
        val twoControls = ByteArray(100) { 0x61 }.also {
            it[0] = 0x01
            it[1] = 0x02
        }
        val threeControls = twoControls.copyOf().also { it[2] = 0x03 }
        assertEquals(Charsets.UTF_8, AiTextAttachmentSniffer.detectCharset(twoControls))
        assertNull(AiTextAttachmentSniffer.detectCharset(threeControls))
    }

    @Test
    fun newlineTabAndEscapeAreAllowedTextChars() {
        val bytes = ByteArray(100) { 0x61 }.also {
            it[0] = '\n'.code.toByte()
            it[1] = '\r'.code.toByte()
            it[2] = '\t'.code.toByte()
            it[3] = 0x1B
        }
        assertEquals(Charsets.UTF_8, AiTextAttachmentSniffer.detectCharset(bytes))
    }

    @Test
    fun blankAndInvalidBase64Handled() {
        assertEquals(Charsets.UTF_8, AiTextAttachmentSniffer.detectCharset(ByteArray(0)))
        assertEquals("", AiTextAttachmentSniffer.decodeText(""))
        assertNull(AiTextAttachmentSniffer.decodeText("!!!not-base64!!!"))
    }
}
