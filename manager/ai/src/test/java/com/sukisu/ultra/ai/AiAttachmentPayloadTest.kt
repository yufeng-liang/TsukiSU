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

    private fun complete(format: AiProviderFormat, message: AiApiMessage) = runBlocking {
        AiApiClient.complete(config(format), listOf(message), onDelta = {})
    }

    private fun b64(text: String): String =
        Base64.getEncoder().encodeToString(text.toByteArray(Charsets.UTF_8))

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
    fun openAiTextAttachmentIsTruncatedToBudget() {
        val longText = "A".repeat(9000) + "TAIL_MARKER"
        complete(
            AiProviderFormat.OPENAI,
            AiApiMessage(
                role = "user",
                content = "check",
                files = listOf(AiFileAttachment("long.txt", "text/plain", b64(longText), b64(longText).length.toLong())),
            ),
        )
        assertTrue(lastBody.contains("[truncated]"))
        assertFalse(lastBody.contains("TAIL_MARKER"))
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
                    AiFileAttachment("blob.zip", "application/zip", b64("zip"), 3),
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