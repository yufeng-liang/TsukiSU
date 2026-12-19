package com.sukisu.ultra.ai

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

/** AiMcpClient 的协议层测试：用 JDK 自带 HttpServer 模拟 Streamable HTTP MCP 服务。 */
class AiMcpClientTest {

    private data class RecordedRequest(
        val headers: Map<String, String>,
        val body: String,
    )

    private data class MockResponse(
        val status: Int,
        val body: String,
        val contentType: String = "application/json",
        val sessionId: String? = null,
    )

    private lateinit var server: HttpServer
    private val requests = mutableListOf<RecordedRequest>()
    private var handler: (RecordedRequest) -> MockResponse = { MockResponse(500, "{}") }
    private var port: Int = 0

    @Before
    fun setUp() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/mcp") { exchange: HttpExchange ->
            val body = exchange.requestBody.bufferedReader().readText()
            val recorded = RecordedRequest(
                headers = exchange.requestHeaders.entries.associate { it.key.lowercase() to it.value.joinToString(",") },
                body = body,
            )
            requests += recorded
            val response = handler(recorded)
            response.sessionId?.let { exchange.responseHeaders.add("Mcp-Session-Id", it) }
            exchange.responseHeaders.add("Content-Type", response.contentType)
            if (response.body.isEmpty()) {
                exchange.sendResponseHeaders(response.status, -1)
            } else {
                val bytes = response.body.toByteArray(Charsets.UTF_8)
                exchange.sendResponseHeaders(response.status, bytes.size.toLong())
                exchange.responseBody.use { it.write(bytes) }
            }
            exchange.close()
        }
        server.start()
        port = server.address.port
    }

    @After
    fun tearDown() {
        server.stop(0)
    }

    private fun serverConfig(id: String) = AiMcpServer(
        id = id,
        name = "Mock",
        url = "http://127.0.0.1:$port/mcp",
    )

    private fun rpc(id: Int, result: String): String =
        """{"jsonrpc":"2.0","id":$id,"result":$result}"""

    @Test
    fun callToolRich_collectsTextAndImageBlocks() = runBlocking {
        handler = { request ->
            when (methodOf(request.body)) {
                "initialize" -> MockResponse(200, rpc(1, """{"protocolVersion":"2025-03-26","capabilities":{}}"""), sessionId = "image-session")
                "notifications/initialized" -> MockResponse(202, "")
                "tools/call" -> MockResponse(
                    status = 200,
                    body = rpc(
                        3,
                        """{"content":[{"type":"text","text":"图1"},{"type":"image","data":"aGVsbG8=","mimeType":"image/jpeg"},{"type":"image","data":"data:image/webp;base64,d29ybGQ="}]}""",
                    ),
                )
                else -> MockResponse(500, "unexpected method")
            }
        }

        val rich = AiMcpClient.callToolRich(serverConfig("image-${System.nanoTime()}"), "read_image", "{}")

        assertEquals("图1", rich.text)
        assertEquals(2, rich.images.size)
        assertEquals("image/jpeg", rich.images[0].mimeType)
        assertEquals("aGVsbG8=", rich.images[0].base64)
        // 带 data: 前缀时前缀要被剥掉，并从前缀里补出 mimeType。
        assertEquals("image/webp", rich.images[1].mimeType)
        assertEquals("d29ybGQ=", rich.images[1].base64)
    }

    @Test
    fun callToolRich_skipsMalformedImageData() = runBlocking {
        handler = { request ->
            when (methodOf(request.body)) {
                "initialize" -> MockResponse(200, rpc(1, """{"protocolVersion":"2025-03-26","capabilities":{}}"""))
                "notifications/initialized" -> MockResponse(202, "")
                "tools/call" -> MockResponse(
                    status = 200,
                    body = rpc(
                        3,
                        """{"content":[{"type":"image","data":"","mimeType":"image/png"},{"type":"image","data":"not base64!!"},{"type":"text","text":"ok"}]}""",
                    ),
                )
                else -> MockResponse(500, "unexpected method")
            }
        }

        val rich = AiMcpClient.callToolRich(serverConfig("bad-image-${System.nanoTime()}"), "read_image", "{}")

        // 坏图只跳过，不影响文本结果。
        assertEquals("ok", rich.text)
        assertTrue(rich.images.isEmpty())
    }
    private fun methodOf(body: String): String =
        Json.parseToJsonElement(body).jsonObject["method"]?.jsonPrimitive?.contentOrNull.orEmpty()

    @Test
    fun listTools_initializesAndFollowsPagination() = runBlocking {
        handler = { request ->
            when (methodOf(request.body)) {
                "initialize" -> MockResponse(
                    status = 200,
                    body = rpc(1, """{"protocolVersion":"2025-03-26","capabilities":{},"serverInfo":{"name":"mock","version":"1"}}"""),
                    sessionId = "session-1",
                )
                "notifications/initialized" -> MockResponse(202, "")
                "tools/list" -> {
                    val body = Json.parseToJsonElement(request.body).jsonObject
                    val cursor = body["params"]?.jsonObject?.get("cursor")?.jsonPrimitive?.contentOrNull
                    val id = body["id"]?.jsonPrimitive?.int ?: 0
                    if (cursor == null) {
                        MockResponse(200, rpc(id, """{"tools":[{"name":"alpha","description":"A","inputSchema":{"type":"object"}}],"nextCursor":"page-2"}"""))
                    } else {
                        MockResponse(200, rpc(id, """{"tools":[{"name":"beta","description":"B"}]}"""))
                    }
                }
                else -> MockResponse(500, "unexpected method")
            }
        }

        val tools = AiMcpClient.listTools(serverConfig("pagination-${System.nanoTime()}"))

        assertEquals(listOf("alpha", "beta"), tools.map { it.name })
        assertEquals("""{"type":"object"}""", tools[0].inputSchemaJson)
        assertEquals(2, requests.count { methodOf(it.body) == "tools/list" })
        assertTrue(requests.filter { methodOf(it.body) == "tools/list" }.all { it.headers["mcp-session-id"] == "session-1" })
    }

    @Test
    fun listTools_parsesSseResponse() = runBlocking {
        handler = { request ->
            when (methodOf(request.body)) {
                "initialize" -> MockResponse(200, rpc(1, """{"protocolVersion":"2025-03-26","capabilities":{}}"""), sessionId = "sse-session")
                "notifications/initialized" -> MockResponse(202, "")
                "tools/list" -> MockResponse(
                    status = 200,
                    body = "event: message\ndata: " + rpc(2, """{"tools":[{"name":"sse-tool"}]}""") + "\n\n",
                    contentType = "text/event-stream",
                )
                else -> MockResponse(500, "unexpected method")
            }
        }

        val tools = AiMcpClient.listTools(serverConfig("sse-${System.nanoTime()}"))

        assertEquals(listOf("sse-tool"), tools.map { it.name })
    }

    @Test
    fun callTool_sendsJsonArgumentsAndReturnsText() = runBlocking {
        handler = { request ->
            when (methodOf(request.body)) {
                "initialize" -> MockResponse(200, rpc(1, """{"protocolVersion":"2025-03-26","capabilities":{}}"""), sessionId = "call-session")
                "notifications/initialized" -> MockResponse(202, "")
                "tools/call" -> MockResponse(200, rpc(3, """{"content":[{"type":"text","text":"echo: hello"}]}"""))
                else -> MockResponse(500, "unexpected method")
            }
        }

        val result = AiMcpClient.callTool(
            server = serverConfig("call-${System.nanoTime()}"),
            toolName = "echo",
            argumentsJson = """{"text":"hello"}""",
        )

        assertEquals("echo: hello", result)
        val call = requests.first { methodOf(it.body) == "tools/call" }
        assertTrue(call.body.contains("\"arguments\":{\"text\":\"hello\"}"))
    }

    @Test
    fun callTool_throwsOnToolError() = runBlocking {
        handler = { request ->
            when (methodOf(request.body)) {
                "initialize" -> MockResponse(200, rpc(1, """{"protocolVersion":"2025-03-26","capabilities":{}}"""))
                "notifications/initialized" -> MockResponse(202, "")
                "tools/call" -> MockResponse(200, rpc(3, """{"content":[{"type":"text","text":"boom"}],"isError":true}"""))
                else -> MockResponse(500, "unexpected method")
            }
        }

        try {
            AiMcpClient.callTool(serverConfig("error-${System.nanoTime()}"), "echo", "{}")
            fail("expected IllegalStateException")
        } catch (expected: IllegalStateException) {
            assertEquals("boom", expected.message)
        }
    }

    @Test
    fun listTools_reinitializesAfterSessionExpiry() = runBlocking {
        var initializeCount = 0
        var listCount = 0
        handler = { request ->
            when (methodOf(request.body)) {
                "initialize" -> {
                    initializeCount++
                    MockResponse(200, rpc(1, """{"protocolVersion":"2025-03-26","capabilities":{}}"""), sessionId = "session-$initializeCount")
                }
                "notifications/initialized" -> MockResponse(202, "")
                "tools/list" -> {
                    listCount++
                    if (listCount == 1) {
                        MockResponse(404, """{"error":"session expired"}""")
                    } else {
                        MockResponse(200, rpc(2 + listCount, """{"tools":[{"name":"recovered"}]}"""))
                    }
                }
                else -> MockResponse(500, "unexpected method")
            }
        }

        val tools = AiMcpClient.listTools(serverConfig("expiry-${System.nanoTime()}"))

        assertEquals(listOf("recovered"), tools.map { it.name })
        assertEquals(2, initializeCount)
        assertEquals(2, listCount)
    }

    @Test
    fun isAllowedUrl_acceptsHttpsAndLoopbackHttp() {
        assertTrue(AiMcpClient.isAllowedUrl("https://api.example.com/mcp"))
        assertTrue(AiMcpClient.isAllowedUrl("http://127.0.0.1:9000/mcp"))
        assertTrue(AiMcpClient.isAllowedUrl("http://localhost:3000/mcp"))
        assertTrue(AiMcpClient.isAllowedUrl("http://[::1]:9000/mcp"))
    }

    @Test
    fun isAllowedUrl_rejectsPublicHttpAndPrivateLanInRelease() {
        // 公网明文 http 一律拒绝。
        assertFalse(AiMcpClient.isAllowedUrl("http://public.example.com/mcp"))
        // 纯 JVM 测试环境拿不到 debuggable 标记（按正式包处理），私网 http 同样不放行。
        assertFalse(AiMcpClient.isAllowedUrl("http://192.168.1.10/mcp"))
        assertFalse(AiMcpClient.isAllowedUrl("http://10.0.0.5/mcp"))
        assertFalse(AiMcpClient.isAllowedUrl("http://172.16.3.4/mcp"))
    }

    @Test
    fun isAllowedUrl_rejectsInvalidSchemeAndGarbage() {
        assertFalse(AiMcpClient.isAllowedUrl("ftp://example.com/mcp"))
        assertFalse(AiMcpClient.isAllowedUrl("httpx://example.com/mcp"))
        assertFalse(AiMcpClient.isAllowedUrl("not a url"))
        assertFalse(AiMcpClient.isAllowedUrl(""))
        assertFalse(AiMcpClient.isAllowedUrl("http://"))
    }

    @Test
    fun validUrl_throwsOnInvalidAndParsesValid() {
        assertThrows(AiMcpClient.McpException::class.java) {
            AiMcpClient.validUrl("http://public.example.com/mcp")
        }
        val url = AiMcpClient.validUrl("https://example.com/mcp")
        assertEquals("example.com", url.host)
    }
}
