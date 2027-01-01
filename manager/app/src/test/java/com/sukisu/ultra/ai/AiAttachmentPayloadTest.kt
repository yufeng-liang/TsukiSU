package com.sukisu.ultra.ai

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.util.Base64
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** 附件请求体测试：直接看发给模型的 JSON，避免把 10MB/分流规则散在 UI 里。 */
class AiAttachmentPayloadTest {

    private var server: HttpServer? = null
    private var lastBody: String = ""

    @Before
    fun setUp() {
        val http = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        http.createContext("/") { exchange ->
            lastBody = exchange.requestBody.readBytes().toString(Charsets.UTF_8)
            val response = (
                "{\"choices\":[{\"message\":{\"content\":\"ok\"}}]," +
                    "\"content\":[{\"type\":\"text\",\"text\":\"ok\"}]," +
                    "\"stop_reason\":\"end_turn\"}"
            ).toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, response.size.toLong())
            exchange.responseBody.use { it.write(response) }
        }
        http.start()
        server = http
    }

    @After
    fun tearDown() {
        server?.stop(0)
        server = null
    }

    private fun config(format: AiProviderFormat) = AiConfig(
        endpoint = "http://127.0.0.1:${server!!.address.port}",
        model = "test-model",
        format = format,
        streaming = false,
    )

    private fun complete(
        format: AiProviderFormat,
        message: AiApiMessage,
        tools: List<AiToolSpec> = emptyList(),
    ) = runBlocking {
        AiApiClient.complete(
            config(format),
            listOf(message),
            tools = tools,
            useTools = tools.isNotEmpty(),
            onDelta = {},
        )
    }

    private fun b64(text: String): String =
        Base64.getEncoder().encodeToString(text.toByteArray(Charsets.UTF_8))

    private fun b64OfBytes(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)

    @Test
    fun fileAtExactlyTenMegabytesIsKept() {
        complete(
            AiProviderFormat.OPENAI,
            AiApiMessage(
                role = "user",
                content = "check",
                files = listOf(
                    AiFileAttachment("ok.txt", "text/plain", b64("hello"), 10L * 1024 * 1024),
                ),
            ),
        )
        assertTrue(lastBody.contains("ok.txt"))
        assertTrue(lastBody.contains("hello"))
    }

    @Test
    fun fileOverTenMegabytesIsDropped() {
        complete(
            AiProviderFormat.OPENAI,
            AiApiMessage(
                role = "user",
                content = "check",
                files = listOf(
                    AiFileAttachment("too-large.txt", "text/plain", b64("hello"), 10L * 1024 * 1024 + 1),
                ),
            ),
        )
        assertFalse(lastBody.contains("too-large.txt"))
        assertTrue(lastBody.contains("check"))
    }

    @Test
    fun openAiShortTextAttachmentIsInlinedCompletely() {
        val longText = "A".repeat(9000) + "TAIL_MARKER"
        complete(
            AiProviderFormat.OPENAI,
            AiApiMessage(
                role = "user",
                content = "check",
                files = listOf(AiFileAttachment("long.txt", "text/plain", b64(longText), b64(longText).length.toLong())),
            ),
        )
        assertTrue(lastBody.contains("TAIL_MARKER"))
        assertFalse(lastBody.contains("[truncated]"))
        assertFalse(lastBody.contains("<UploadFile"))
    }

    @Test
    fun openAiLongTextAttachmentBecomesPreviewAndToolMarker() {
        val longText = "A".repeat(AiAttachmentReader.MAX_INLINE_TEXT_CHARS) + "TAIL_MARKER"
        complete(
            AiProviderFormat.OPENAI,
            AiApiMessage(
                role = "user",
                content = "check",
                files = listOf(AiFileAttachment("long.txt", "text/plain", b64(longText), b64(longText).length.toLong())),
            ),
            tools = listOf(AiAttachmentReader.toolSpec()),
        )
        assertTrue(lastBody.contains("<UploadFile id="))
        assertTrue(lastBody.contains("read_attachment"))
        assertTrue(lastBody.contains("A".repeat(200)))
        assertFalse(lastBody.contains("TAIL_MARKER"))
    }

    @Test
    fun openAiLongTextWithoutAttachmentToolUsesLegacyTruncation() {
        val longText = "A".repeat(AiAttachmentReader.MAX_INLINE_TEXT_CHARS) + "TAIL_MARKER"
        complete(
            AiProviderFormat.OPENAI,
            AiApiMessage(
                role = "user",
                content = "check",
                files = listOf(AiFileAttachment("long.txt", "text/plain", b64(longText), b64(longText).length.toLong())),
            ),
        )
        assertTrue(lastBody.contains("[truncated]"))
        assertFalse(lastBody.contains("<UploadFile"))
        assertFalse(lastBody.contains("read_attachment"))
        assertFalse(lastBody.contains("TAIL_MARKER"))
        assertTrue(lastBody.contains("A".repeat(8192)))
    }

    @Test
    fun anthropicLongTextAttachmentRespectsAttachmentToolAvailability() {
        val longText = "A".repeat(AiAttachmentReader.MAX_INLINE_TEXT_CHARS) + "TAIL_MARKER"
        val message = AiApiMessage(
            role = "user",
            content = "check",
            files = listOf(AiFileAttachment("long.txt", "text/plain", b64(longText), b64(longText).length.toLong())),
        )
        complete(AiProviderFormat.ANTHROPIC, message, tools = listOf(AiAttachmentReader.toolSpec()))
        assertTrue(lastBody.contains("<UploadFile id="))
        assertFalse(lastBody.contains("TAIL_MARKER"))

        complete(AiProviderFormat.ANTHROPIC, message)
        assertTrue(lastBody.contains("[truncated]"))
        assertFalse(lastBody.contains("<UploadFile"))
        assertFalse(lastBody.contains("TAIL_MARKER"))
    }

    @Test
    fun anthropicShortUtf16TextAttachmentIsSentAsUtf8Document() {
        val utf16 = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + "你好".toByteArray(Charsets.UTF_16LE)
        complete(
            AiProviderFormat.ANTHROPIC,
            AiApiMessage(
                role = "user",
                content = "check",
                files = listOf(
                    AiFileAttachment("note.log", "application/octet-stream", b64OfBytes(utf16), utf16.size.toLong()),
                ),
            ),
        )
        assertTrue(lastBody.contains("\"media_type\":\"text/plain\""))
        assertTrue(lastBody.contains(b64("你好")))
        assertFalse(lastBody.contains(b64OfBytes(utf16)))
    }

    @Test
    fun anthropicRoutesAttachmentBlocksByMime() {
        complete(
            AiProviderFormat.ANTHROPIC,
            AiApiMessage(
                role = "user",
                content = "check",
                files = listOf(
                    AiFileAttachment("pic.png", "image/png", b64("image"), 5),
                    AiFileAttachment("note.txt", "text/plain", b64("hello"), 5),
                    AiFileAttachment(
                        "blob.zip",
                        "application/zip",
                        b64OfBytes(byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x00, 0x01, 0x02)),
                        7,
                    ),
                ),
            ),
        )
        assertTrue(lastBody.contains("\"type\":\"image\""))
        assertTrue(lastBody.contains("\"type\":\"document\""))
        assertTrue(lastBody.contains("note.txt"))
        assertTrue(lastBody.contains("Binary preview omitted"))
        assertFalse(lastBody.contains("emlw"))
    }

    @Test
    fun staleSessionMcpIdsAreFilteredOut() {
        val enabled = setOf("a", "b")
        val effective = effectiveSessionMcpIds(setOf("a", "gone"), enabled)
        assertTrue(effective == setOf("a"))
    }
}