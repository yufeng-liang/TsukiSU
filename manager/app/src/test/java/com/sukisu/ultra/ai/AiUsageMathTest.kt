package com.sukisu.ultra.ai

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Token 用量纯计算回归测试：速度、上下文百分比、上下文构成估算。 */
class AiUsageMathTest {

    @Test
    fun speedIsZeroWhenStreamTimeOrOutputIsMissing() {
        assertEquals(0, aiTokenSpeed(269, 0))
        assertEquals(0, aiTokenSpeed(269, -5))
        assertEquals(0, aiTokenSpeed(0, 5200))
    }

    @Test
    fun speedUsesWholeMillisecondsWithoutOverflow() {
        // 269 / 5.2s = 51.7 -> 51 tok/s（与截图口径一致）
        assertEquals(51, aiTokenSpeed(269, 5200L))
        // 多轮累计输出 1000 token、累计吐字 10s -> 100 tok/s
        assertEquals(100, aiTokenSpeed(1000, 10_000L))
        // 非流式若误传 1ms 也会得到大数，调用方必须先用 streamed 把 streamMs 置 0；
        // 这里只验证公式本身不会因 Int 乘法溢出。
        assertTrue(aiTokenSpeed(Int.MAX_VALUE, 1000L) > 0)
    }

    @Test
    fun contextPercentRoundsToNearestInsteadOfTruncating() {
        // 26.6k / 1.0M = 2.66%：旧实现截断成 2%，四舍五入应为 3%。
        assertEquals(3, aiContextPercent(26_600, 1_000_000))
        assertEquals(3, aiContextPercent(26_600, 1_048_576))
        assertEquals(25, aiContextPercent(250, 1000))
        assertEquals(0, aiContextPercent(100, 0))
        assertEquals(0, aiContextPercent(0, 1000))
        assertEquals(999, aiContextPercent(10_000_000, 1_000_000))
    }

    @Test
    fun cacheHitPercentRoundsAndClamps() {
        assertEquals(0, aiCacheHitPercent(0, 1000))
        assertEquals(0, aiCacheHitPercent(100, 0))
        // 995 / 1000 = 99.5% -> 四舍五入成 100（旧实现截断成 99）
        assertEquals(100, aiCacheHitPercent(995, 1000))
        assertEquals(33, aiCacheHitPercent(1, 3))
        // 脏数据：缓存数大于输入数也夹在 100% 以内
        assertEquals(100, aiCacheHitPercent(200, 100))
        assertEquals(0, aiCacheHitPercent(-5, 100))
    }

    @Test
    fun contextPartsSumMatchesActualInput() {
        val messages = listOf(
            AiApiMessage("system", "你是助手。".repeat(20)),
            AiApiMessage("user", "历史问题"),
            AiApiMessage("assistant", "历史回答"),
            AiApiMessage("user", "当前请求"),
        )
        val tools = listOf(
            AiToolSpec(
                name = "get_environment",
                description = "Read the environment snapshot",
                parameters = Json.parseToJsonElement(
                    "{\"type\":\"object\",\"properties\":{}}",
                ) as JsonObject,
            ),
        )
        val parts = estimateContextParts(messages, tools, 12_345)
        assertEquals(12_345, parts.total)
        assertTrue(parts.system > 0 && parts.tools > 0 && parts.history > 0 && parts.user > 0)
        assertEquals(0, parts.toolResults)
    }

    @Test
    fun contextPartsWeightChineseHigherThanUniformCharCount() {
        // 系统提示 100 个汉字（400 单位），工具定义约 127+80 单位。
        // 旧口径按 chars/4 会把中文压成 25 token，系统提示反而小于工具定义；
        // CJK 加权后系统提示应明显大于工具定义。
        val messages = listOf(
            AiApiMessage("system", "中".repeat(100)),
            AiApiMessage("user", "你好"),
        )
        val tools = listOf(
            AiToolSpec(
                name = "t",
                description = "a".repeat(100),
                parameters = JsonObject(emptyMap<String, JsonElement>()),
            ),
        )
        val parts = estimateContextParts(messages, tools, 615)
        assertEquals(400, parts.system)
        assertEquals(207, parts.tools)
        assertEquals(8, parts.user)
        assertTrue(parts.system > parts.tools)
    }

    @Test
    fun contextPartsCountsToolResultsAndImagesInUserRequest() {
        val messages = listOf(
            AiApiMessage("system", "sys"),
            AiApiMessage("user", "do it"),
            AiApiMessage("tool", "x".repeat(40), toolCallId = "c1", toolName = "t"),
            AiApiMessage("user", "看这张图", images = listOf(AiImage("image/png", "AAAA"))),
        )
        val parts = estimateContextParts(messages, emptyList(), 1000)
        assertEquals(1000, parts.total)
        assertTrue(parts.toolResults > 0)
        assertTrue(parts.user > 0)
    }
}