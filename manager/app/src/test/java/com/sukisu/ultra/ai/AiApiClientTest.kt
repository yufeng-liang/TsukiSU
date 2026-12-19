package com.sukisu.ultra.ai

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiApiClientTest {

    private var server: HttpServer? = null
    private val lastBody = AtomicReference("")

    @After
    fun tearDown() {
        server?.stop(0)
        server = null
    }

    private fun startServer(contentType: String, body: String): Int {
        val http = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        http.createContext("/") { exchange ->
            val bytes = body.toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", contentType)
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        http.start()
        server = http
        return http.address.port
    }

    private fun startCapturingServer(contentType: String, reply: String): Int {
        val http = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        http.createContext("/") { exchange ->
            lastBody.set(exchange.requestBody.readBytes().toString(Charsets.UTF_8))
            val bytes = reply.toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", contentType)
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        http.start()
        server = http
        return http.address.port
    }

    private fun sentPayload(): JsonObject = Json.parseToJsonElement(lastBody.get()).jsonObject

    private fun config(port: Int, format: AiProviderFormat) = AiConfig(
        endpoint = "http://127.0.0.1:$port",
        model = "test-model",
        format = format,
        streaming = true,
    )

    @Test
    fun openAiNonStreamingParsesTextAndToolCalls() = runBlocking {
        val port = startServer(
            "application/json",
            """
            {"choices":[{"message":{"content":"hello","tool_calls":[{"id":"call_1",
            "function":{"name":"get_environment","arguments":"{\"a\":1}"}}]},"finish_reason":"tool_calls"}]}
            """.trimIndent(),
        )
        val delta = StringBuilder()
        val result = AiApiClient.complete(
            config = config(port, AiProviderFormat.OPENAI).copy(streaming = false),
            messages = listOf(AiApiMessage("user", "hi")),
            onDelta = { delta.append(it) },
        )
        assertEquals("hello", result.text)
        assertEquals("hello", delta.toString())
        assertEquals(1, result.toolCalls.size)
        assertEquals("get_environment", result.toolCalls.first().name)
        assertEquals("call_1", result.toolCalls.first().id)
    }

    @Test
    fun openAiStreamingParsesSseDeltas() = runBlocking {
        val port = startServer(
            "text/event-stream",
            """
            data: {"choices":[{"delta":{"content":"Hel"}}]}

            data: {"choices":[{"delta":{"content":"lo"}}]}

            data: {"choices":[{"delta":{"tool_calls":[{"index":0,"id":"call_1","function":{"name":"get_environment","arguments":"{\"x\""}}]}}]}

            data: {"choices":[{"delta":{"tool_calls":[{"index":0,"function":{"arguments":":1}"}}]},"finish_reason":"tool_calls"}]}

            data: [DONE]

            """.trimIndent(),
        )
        val delta = StringBuilder()
        val result = AiApiClient.complete(
            config = config(port, AiProviderFormat.OPENAI),
            messages = listOf(AiApiMessage("user", "hi")),
            onDelta = { delta.append(it) },
        )
        assertEquals("Hello", result.text)
        assertEquals("Hello", delta.toString())
        assertEquals(1, result.toolCalls.size)
        assertEquals("get_environment", result.toolCalls.first().name)
        assertEquals("{\"x\":1}", result.toolCalls.first().arguments)
    }

    @Test
    fun ollamaNdjsonParsesTextAndToolCalls() = runBlocking {
        val port = startServer(
            "application/x-ndjson",
            """
            {"message":{"content":"Hi "},"done":false}
            {"message":{"content":"there","tool_calls":[{"function":{"name":"get_environment","arguments":{"a":1}}}]},"done":false}
            {"done":true}
            """.trimIndent(),
        )
        val result = AiApiClient.complete(
            config = config(port, AiProviderFormat.OLLAMA),
            messages = listOf(AiApiMessage("user", "hi")),
        )
        assertEquals("Hi there", result.text)
        assertEquals(1, result.toolCalls.size)
        assertEquals("get_environment", result.toolCalls.first().name)
        assertTrue(result.toolCalls.first().arguments.contains("\"a\""))
    }

    @Test
    fun anthropicBodyParsesTextAndToolUse() = runBlocking {
        val port = startServer(
            "application/json",
            """
            {"content":[{"type":"text","text":"Hi"},{"type":"tool_use","id":"toolu_1",
            "name":"get_environment","input":{"a":1}}],"stop_reason":"tool_use"}
            """.trimIndent(),
        )
        val result = AiApiClient.complete(
            config = config(port, AiProviderFormat.ANTHROPIC).copy(streaming = false),
            messages = listOf(AiApiMessage("user", "hi")),
        )
        assertEquals("Hi", result.text)
        assertEquals(1, result.toolCalls.size)
        assertEquals("toolu_1", result.toolCalls.first().id)
        assertEquals("get_environment", result.toolCalls.first().name)
        assertTrue(result.toolCalls.first().arguments.contains("\"a\""))
    }

    @Test
    fun anthropicStreamingParsesTextAndPartialToolInput() = runBlocking {
        val port = startServer(
            "text/event-stream",
            """
            event: content_block_start
            data: {"type":"content_block_start","index":0,"content_block":{"type":"text","text":""}}

            event: content_block_delta
            data: {"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":"Hi"}}

            event: content_block_start
            data: {"type":"content_block_start","index":1,"content_block":{"type":"tool_use","id":"toolu_1","name":"get_environment","input":{}}}

            event: content_block_delta
            data: {"type":"content_block_delta","index":1,"delta":{"type":"input_json_delta","partial_json":"{\"a\":"}}

            event: content_block_delta
            data: {"type":"content_block_delta","index":1,"delta":{"type":"input_json_delta","partial_json":"1}"}}

            event: message_stop
            data: {"type":"message_stop"}

            """.trimIndent(),
        )
        val result = AiApiClient.complete(
            config = config(port, AiProviderFormat.ANTHROPIC),
            messages = listOf(AiApiMessage("user", "hi")),
        )
        assertEquals("Hi", result.text)
        assertEquals(1, result.toolCalls.size)
        assertEquals("get_environment", result.toolCalls.first().name)
        assertEquals("{\"a\":1}", result.toolCalls.first().arguments)
    }

    @Test
    fun oSeriesModelUsesMaxCompletionTokens() = runBlocking {
        val port = startCapturingServer(
            "application/json",
            """{"choices":[{"message":{"content":"ok"},"finish_reason":"stop"}]}""",
        )
        AiApiClient.complete(
            config = config(port, AiProviderFormat.OPENAI).copy(streaming = false, model = "o3-mini"),
            messages = listOf(AiApiMessage("user", "hi")),
        )
        val payload = sentPayload()
        assertEquals(4096, (payload["max_completion_tokens"] as? JsonPrimitive)?.intOrNull)
        assertNull(payload["max_tokens"])
    }

    @Test
    fun regularModelKeepsMaxTokens() = runBlocking {
        val port = startCapturingServer(
            "application/json",
            """{"choices":[{"message":{"content":"ok"},"finish_reason":"stop"}]}""",
        )
        AiApiClient.complete(
            config = config(port, AiProviderFormat.OPENAI).copy(streaming = false),
            messages = listOf(AiApiMessage("user", "hi")),
        )
        val payload = sentPayload()
        assertTrue((payload["max_tokens"] as? JsonPrimitive)?.intOrNull != null)
        assertNull(payload["max_completion_tokens"])
    }

    @Test
    fun ollamaStreamAccumulatesSplitToolArguments() = runBlocking {
        val port = startCapturingServer(
            "application/x-ndjson",
            """
            {"message":{"content":"Hi","tool_calls":[{"index":0,"function":{"name":"get_environment","arguments":"{\"a\":"}}]}}
            {"message":{"content":"","tool_calls":[{"index":0,"function":{"arguments":"1}"}}]}}
            {"done":true}
            """.trimIndent(),
        )
        val result = AiApiClient.complete(
            config = config(port, AiProviderFormat.OLLAMA),
            messages = listOf(AiApiMessage("user", "hi")),
        )
        assertEquals("Hi", result.text)
        assertEquals(1, result.toolCalls.size)
        assertEquals("get_environment", result.toolCalls.first().name)
        assertEquals("{\"a\":1}", result.toolCalls.first().arguments)
    }

    @Test
    fun sseAccumulatorJoinsMultipleDataLinesAndIgnoresOtherFields() {
        val events = mutableListOf<String>()
        val accumulator = AiApiClient.SseAccumulator()
        accumulator.feed("event: content_block_delta", events::add)
        accumulator.feed("id: 1", events::add)
        accumulator.feed("data: first", events::add)
        accumulator.feed("data: second", events::add)
        accumulator.feed("", events::add)
        assertEquals(listOf("first\nsecond"), events)
    }

    @Test
    fun sseFaultsRecordsBadFrameCount() {
        val faults = AiApiClient.SseFaults()
        faults.record("not-json")
        faults.record("also-not-json")
        assertEquals(2, faults.count)
    }

    @Test
    fun anthropicAutoUsesAdaptiveThinkingForNewModels() = runBlocking {
        val port = startCapturingServer(
            "application/json",
            """{"content":[{"type":"text","text":"ok"}]}""",
        )
        AiApiClient.complete(
            config = config(port, AiProviderFormat.ANTHROPIC).copy(
                streaming = false,
                model = "claude-sonnet-4-6",
                thinkingMode = AiThinkingMode.AUTO,
            ),
            messages = listOf(AiApiMessage("user", "hi")),
        )
        val payload = sentPayload()
        val thinking = payload["thinking"]?.jsonObject
        assertEquals("adaptive", (thinking?.get("type") as? JsonPrimitive)?.content)
        assertEquals("summarized", (thinking?.get("display") as? JsonPrimitive)?.content)
        assertNull(payload["output_config"])
    }

    @Test
    fun anthropicExplicitLevelsUseAdaptiveEffortForNewModels() = runBlocking {
        val port = startCapturingServer(
            "application/json",
            """{"content":[{"type":"text","text":"ok"}]}""",
        )
        AiApiClient.complete(
            config = config(port, AiProviderFormat.ANTHROPIC).copy(
                streaming = false,
                model = "claude-opus-4-7",
                thinkingMode = AiThinkingMode.LOW,
            ),
            messages = listOf(AiApiMessage("user", "hi")),
        )
        val payload = sentPayload()
        val thinking = payload["thinking"]?.jsonObject
        assertEquals("adaptive", (thinking?.get("type") as? JsonPrimitive)?.content)
        assertNull(thinking?.get("budget_tokens"))
        assertEquals(
            "low",
            (payload["output_config"]?.jsonObject?.get("effort") as? JsonPrimitive)?.content,
        )
    }

    @Test
    fun anthropicLegacyModelKeepsBudgetTokensAndAutoStaysDefault() = runBlocking {
        val port = startCapturingServer(
            "application/json",
            """{"content":[{"type":"text","text":"ok"}]}""",
        )
        AiApiClient.complete(
            config = config(port, AiProviderFormat.ANTHROPIC).copy(
                streaming = false,
                model = "claude-sonnet-4-5-20250929",
                thinkingMode = AiThinkingMode.MEDIUM,
            ),
            messages = listOf(AiApiMessage("user", "hi")),
        )
        val mediumPayload = sentPayload()
        val thinking = mediumPayload["thinking"]?.jsonObject
        assertEquals("enabled", (thinking?.get("type") as? JsonPrimitive)?.content)
        assertEquals("2048", (thinking?.get("budget_tokens") as? JsonPrimitive)?.content)
        assertNull(mediumPayload["output_config"])

        AiApiClient.complete(
            config = config(port, AiProviderFormat.ANTHROPIC).copy(
                streaming = false,
                model = "claude-sonnet-4-5-20250929",
                thinkingMode = AiThinkingMode.AUTO,
            ),
            messages = listOf(AiApiMessage("user", "hi")),
        )
        assertNull(sentPayload()["thinking"])
    }

    @Test
    fun openAiAutoReasoningPatchMatchesProviderQuirks() {
        val openRouter = AiApiClient.openAiAutoReasoningPatch("openrouter.ai")
        assertEquals(true, (openRouter?.get("reasoning")?.jsonObject?.get("enabled") as? JsonPrimitive)?.content?.toBoolean())
        val deepSeek = AiApiClient.openAiAutoReasoningPatch("api.deepseek.com")
        assertEquals("enabled", (deepSeek?.get("thinking")?.jsonObject?.get("type") as? JsonPrimitive)?.content)
        val volcano = AiApiClient.openAiAutoReasoningPatch("ark.cn-beijing.volces.com")
        assertEquals("enabled", (volcano?.get("thinking")?.jsonObject?.get("type") as? JsonPrimitive)?.content)
        val silicon = AiApiClient.openAiAutoReasoningPatch("api.siliconflow.cn")
        assertEquals(true, (silicon?.get("enable_thinking") as? JsonPrimitive)?.content?.toBoolean())
        // 默认与 DashScope、Mistral 一样不额外发送字段，走模型默认。
        assertNull(AiApiClient.openAiAutoReasoningPatch("api.openai.com"))
        assertNull(AiApiClient.openAiAutoReasoningPatch("dashscope.aliyuncs.com"))
        assertNull(AiApiClient.openAiAutoReasoningPatch("api.mistral.ai"))
    }

    @Test
    fun malformedSseFrameIsSkippedWithoutDroppingLaterChunks() = runBlocking {
        val port = startServer(
            "text/event-stream",
            """
            data: not-json-at-all

            data: {"choices":[{"delta":{"content":" kept"}}]}

            data: [DONE]
            """.trimIndent(),
        )
        val result = AiApiClient.complete(
            config = config(port, AiProviderFormat.OPENAI),
            messages = listOf(AiApiMessage("user", "hi")),
        )
        assertEquals(" kept", result.text)
    }
}
