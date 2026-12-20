package com.sukisu.ultra.ai

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Token 用量解析回归测试：各供应商的 usage 字段与流式标记。 */
class AiUsageParseTest {

    private var server: HttpServer? = null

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

    private fun config(port: Int, format: AiProviderFormat) = AiConfig(
        endpoint = "http://127.0.0.1:$port",
        model = "test-model",
        format = format,
        streaming = true,
    )

    @Test
    fun openAiSseReadsDeepSeekTopLevelCacheHitTokens() = runBlocking {
        val port = startServer(
            "text/event-stream",
            """
            data: {"choices":[{"delta":{"content":"hi"}}]}

            data: {"choices":[],"usage":{"prompt_tokens":100,"completion_tokens":5,"total_tokens":105,"prompt_cache_hit_tokens":80,"prompt_cache_miss_tokens":20}}

            data: [DONE]

            """.trimIndent(),
        )
        val result = AiApiClient.complete(
            config = config(port, AiProviderFormat.OPENAI),
            messages = listOf(AiApiMessage("user", "hi")),
        )
        val usage = result.usage
        assertEquals(100, usage?.inputTokens)
        assertEquals(5, usage?.outputTokens)
        assertEquals(105, usage?.totalTokens)
        assertEquals(80, usage?.cachedTokens)
        assertTrue(result.streamed)
    }

    @Test
    fun openAiSseReadsTopLevelCachedTokensAndClampsToPrompt() = runBlocking {
        val port = startServer(
            "text/event-stream",
            """
            data: {"choices":[{"delta":{"content":"hi"}}]}

            data: {"choices":[],"usage":{"prompt_tokens":50,"completion_tokens":2,"total_tokens":52,"cached_tokens":200}}

            data: [DONE]

            """.trimIndent(),
        )
        val result = AiApiClient.complete(
            config = config(port, AiProviderFormat.OPENAI),
            messages = listOf(AiApiMessage("user", "hi")),
        )
        assertEquals(50, result.usage?.cachedTokens)
        assertTrue(result.streamed)
    }

    @Test
    fun openAiSsePrefersPromptTokensDetailsCachedTokens() = runBlocking {
        val port = startServer(
            "text/event-stream",
            """
            data: {"choices":[{"delta":{"content":"hi"}}]}

            data: {"choices":[],"usage":{"prompt_tokens":100,"completion_tokens":5,"total_tokens":105,"prompt_tokens_details":{"cached_tokens":64},"prompt_cache_hit_tokens":10}}

            data: [DONE]

            """.trimIndent(),
        )
        val result = AiApiClient.complete(
            config = config(port, AiProviderFormat.OPENAI),
            messages = listOf(AiApiMessage("user", "hi")),
        )
        assertEquals(64, result.usage?.cachedTokens)
    }

    @Test
    fun openAiNonStreamingIsNotMarkedStreamed() = runBlocking {
        val port = startServer(
            "application/json",
            """
            {"choices":[{"message":{"content":"hello"}}],"usage":{"prompt_tokens":10,"completion_tokens":2,"total_tokens":12}}
            """.trimIndent(),
        )
        val result = AiApiClient.complete(
            config = config(port, AiProviderFormat.OPENAI).copy(streaming = false),
            messages = listOf(AiApiMessage("user", "hi")),
        )
        assertEquals(10, result.usage?.inputTokens)
        assertFalse(result.streamed)
    }

    @Test
    fun openAiSseTakesMaxWhenGatewaySendsZeroDetailsAndRealTopLevelHit() = runBlocking {
        val port = startServer(
            "text/event-stream",
            """
            data: {"choices":[{"delta":{"content":"hi"}}]}

            data: {"choices":[],"usage":{"prompt_tokens":100,"completion_tokens":5,"total_tokens":105,"prompt_tokens_details":{"cached_tokens":0},"prompt_cache_hit_tokens":80}}

            data: [DONE]

            """.trimIndent(),
        )
        val result = AiApiClient.complete(
            config = config(port, AiProviderFormat.OPENAI),
            messages = listOf(AiApiMessage("user", "hi")),
        )
        assertEquals(80, result.usage?.cachedTokens)
    }

    @Test
    fun openAiSseToolCallOnlyRoundSignalsFirstToken() = runBlocking {
        val port = startServer(
            "text/event-stream",
            """
            data: {"choices":[{"delta":{"role":"assistant","tool_calls":[{"index":0,"id":"call_1","type":"function","function":{"name":"get_env","arguments":""}}]}}]}

            data: {"choices":[{"delta":{"tool_calls":[{"index":0,"function":{"arguments":"{}"}}]}}]}

            data: {"choices":[{"delta":{},"finish_reason":"tool_calls"}],"usage":{"prompt_tokens":20,"completion_tokens":4,"total_tokens":24}}

            data: [DONE]

            """.trimIndent(),
        )
        var toolDeltaAt = 0
        var contentDeltaAt = 0
        val result = AiApiClient.complete(
            config = config(port, AiProviderFormat.OPENAI),
            messages = listOf(AiApiMessage("user", "hi")),
            onDelta = { contentDeltaAt++ },
            onToolCallDelta = { toolDeltaAt++ },
        )
        assertTrue(result.streamed)
        assertEquals(1, result.toolCalls.size)
        assertTrue(toolDeltaAt >= 1)
        assertEquals(0, contentDeltaAt)
    }

    @Test
    fun anthropicBufferedSseBodyIsNotMarkedStreamed() = runBlocking {
        val port = startServer(
            "text/plain",
            """
            event: message_start
            data: {"type":"message_start","message":{"usage":{"input_tokens":10,"output_tokens":1}}}

            event: content_block_delta
            data: {"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":"hi"}}

            event: message_delta
            data: {"type":"message_delta","delta":{"stop_reason":"end_turn"},"usage":{"output_tokens":3}}

            event: message_stop
            data: {"type":"message_stop"}

            """.trimIndent(),
        )
        val result = AiApiClient.complete(
            config = config(port, AiProviderFormat.ANTHROPIC),
            messages = listOf(AiApiMessage("user", "hi")),
        )
        assertEquals("hi", result.text)
        assertFalse(result.streamed)
    }

    @Test
    fun openAiSseWithoutAnyCacheFieldIsMarkedUnreported() = runBlocking {
        // 经 MagPie 转发的 mclaw 渠道就是这种返回：只有 prompt/completion/total，
        // 不能当成「命中率 0%」，要标记成未上报。
        val port = startServer(
            "text/event-stream",
            """
            data: {"choices":[{"delta":{"content":"hi"}}]}

            data: {"choices":[],"usage":{"prompt_tokens":100,"completion_tokens":25,"total_tokens":125}}

            data: [DONE]

            """.trimIndent(),
        )
        val result = AiApiClient.complete(
            config = config(port, AiProviderFormat.OPENAI),
            messages = listOf(AiApiMessage("user", "hi")),
        )
        val usage = result.usage ?: error("missing usage")
        assertEquals(0, usage.cachedTokens)
        assertFalse(usage.cacheReported == true)
        assertFalse(usage.cacheHitKnown)
    }

    @Test
    fun openAiSseExplicitZeroCachedTokensCountsAsReported() = runBlocking {
        val port = startServer(
            "text/event-stream",
            """
            data: {"choices":[{"delta":{"content":"hi"}}]}

            data: {"choices":[],"usage":{"prompt_tokens":100,"completion_tokens":5,"total_tokens":105,"prompt_tokens_details":{"cached_tokens":0}}}

            data: [DONE]

            """.trimIndent(),
        )
        val result = AiApiClient.complete(
            config = config(port, AiProviderFormat.OPENAI),
            messages = listOf(AiApiMessage("user", "hi")),
        )
        val usage = result.usage ?: error("missing usage")
        assertEquals(0, usage.cachedTokens)
        assertEquals(true, usage.cacheReported)
        assertTrue(usage.cacheHitKnown)
    }

    @Test
    fun anthropicUsageWithoutCacheFieldsIsMarkedUnreported() = runBlocking {
        val port = startServer(
            "text/event-stream",
            """
            event: message_start
            data: {"type":"message_start","message":{"usage":{"input_tokens":10,"output_tokens":1}}}

            event: content_block_delta
            data: {"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":"hi"}}

            event: message_delta
            data: {"type":"message_delta","delta":{"stop_reason":"end_turn"},"usage":{"output_tokens":3}}

            event: message_stop
            data: {"type":"message_stop"}

            """.trimIndent(),
        )
        val result = AiApiClient.complete(
            config = config(port, AiProviderFormat.ANTHROPIC),
            messages = listOf(AiApiMessage("user", "hi")),
        )
        val usage = result.usage ?: error("missing usage")
        assertEquals(0, usage.cachedTokens)
        assertFalse(usage.cacheHitKnown)
    }

    @Test
    fun legacyUsageWithoutCacheReportedFallsBackToCachedTokens() {
        // 旧历史记录没有 cacheReported 字段：命中数大于 0 仍视为已知，为 0 则无法区分是否上报过。
        assertTrue(AiUsage(inputTokens = 100, cachedTokens = 60).cacheHitKnown)
        assertFalse(AiUsage(inputTokens = 100, cachedTokens = 0).cacheHitKnown)
    }

    @Test
    fun anthropicStreamMergesCacheReadAndOutputAcrossEvents() = runBlocking {
        val port = startServer(
            "text/event-stream",
            """
            event: message_start
            data: {"type":"message_start","message":{"usage":{"input_tokens":10,"cache_read_input_tokens":90,"cache_creation_input_tokens":0,"output_tokens":1}}}

            event: content_block_delta
            data: {"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":"hi"}}

            event: message_delta
            data: {"type":"message_delta","delta":{"stop_reason":"end_turn"},"usage":{"output_tokens":7}}

            event: message_stop
            data: {"type":"message_stop"}

            """.trimIndent(),
        )
        val result = AiApiClient.complete(
            config = config(port, AiProviderFormat.ANTHROPIC),
            messages = listOf(AiApiMessage("user", "hi")),
        )
        val usage = result.usage
        assertEquals(100, usage?.inputTokens)
        assertEquals(90, usage?.cachedTokens)
        assertEquals(7, usage?.outputTokens)
        assertEquals(107, usage?.totalTokens)
        assertTrue(result.streamed)
    }
}