package com.sukisu.ultra.ai

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    fun displaySpeedFallsBackToWholeTurnForLegacyBatchedMessages() {
        // 正常历史：输出 1000 token / 吐字 10s = 100 tok/s，不触发兜底。
        assertEquals(100, aiDisplayTokenSpeed(1000, 10_000L, fallbackMs = 14_000L))
        // 旧版本存下的假速度（截图里的 220.7k tokens / 722 tok/s）：
        // 4734 token ÷ 6551ms = 722，超过上限 → 退回整轮总耗时 61027ms ≈ 77 tok/s。
        assertEquals(77, aiDisplayTokenSpeed(4734, 6_551L, fallbackMs = 61_027L))
        // 退回的分母也没有（脏数据）时不显示速度，而不是继续显示假速度。
        assertEquals(0, aiDisplayTokenSpeed(4734, 6_551L, fallbackMs = 0L))
    }

    @Test
    fun batchedDeliveryIsDetectedFromImplausibleImpliedSpeed() {
        // 正常流式：150 tok/s 不算攒批。
        assertFalse(aiIsBatchedDelivery(150, 1000L))
        // 只有零星 token 的极短轮次：按文本量估算不会触发（0 token 永远不算）。
        assertFalse(aiIsBatchedDelivery(0, 1000L))
        // 攒批下发：129 个 ASCII 字符（约 33 token）在 26ms 内到齐 → 约 1269 tok/s。
        assertTrue(aiIsBatchedDelivery(estimateTextTokens("a".repeat(129)), 26L))
        // 有内容却没量到时长（spanMs <= 0）也按攒批处理，不能让 0 毫秒当分母。
        assertTrue(aiIsBatchedDelivery(10, 0L))
    }

    @Test
    fun roundTimingFallsBackToWholeRoundWhenBatched() {
        // 正常流式：TTFT 800ms、吐字 5s、输出 750 token → 150 tok/s，保留测量值。
        val normal = aiResolveRoundTiming(
            streamed = true,
            startedAt = 1_000L,
            firstTokenAt = 1_800L,
            finishedAt = 6_800L,
            outputTokens = 750,
        )
        assertEquals(800L, normal.firstTokenMs)
        assertEquals(5_000L, normal.streamMs)

        // 攒批下发：88 token 在 138ms 内涌完（约 638 tok/s，超过上限）→ 改用整轮耗时 4s，
        // 速度从 638 回落到 22 tok/s，不再虚高。
        val batched = aiResolveRoundTiming(
            streamed = true,
            startedAt = 10_000L,
            firstTokenAt = 13_862L,
            finishedAt = 14_000L,
            outputTokens = 88,
        )
        assertEquals(3_862L, batched.firstTokenMs)
        assertEquals(4_000L, batched.streamMs)
        assertEquals(22, aiTokenSpeed(88, batched.streamMs))

        // 非流式：首 token 即整轮结束，生成耗时记 0（与旧行为一致）。
        val nonStream = aiResolveRoundTiming(
            streamed = false,
            startedAt = 0L,
            firstTokenAt = 0L,
            finishedAt = 1_200L,
            outputTokens = 80,
        )
        assertEquals(1_200L, nonStream.firstTokenMs)
        assertEquals(0L, nonStream.streamMs)

        // 流式但没收到任何增量（例如只回了工具调用）：拿不到首 token 时刻，不臆造生成耗时。
        val noDelta = aiResolveRoundTiming(
            streamed = true,
            startedAt = 0L,
            firstTokenAt = 0L,
            finishedAt = 900L,
            outputTokens = 0,
        )
        assertEquals(900L, noDelta.firstTokenMs)
        assertEquals(0L, noDelta.streamMs)

        // 输出量未知（outputTokens 传 0）：没有证据判断攒批，保留测量值。
        val unknownUsage = aiResolveRoundTiming(
            streamed = true,
            startedAt = 0L,
            firstTokenAt = 500L,
            finishedAt = 9_500L,
            outputTokens = 0,
        )
        assertEquals(9_000L, unknownUsage.streamMs)
    }

    @Test
    fun reasoningMsFallsBackToRequestStartWhenBatched() {
        // 正常思考：150 个汉字约 150 token，耗时 2s → 75 tok/s，保留测量值。
        assertEquals(
            2_000L,
            aiResolveReasoningMs("想".repeat(150), requestStartedAt = 1_000L, firstReasoningAt = 3_000L, reasoningEndAt = 5_000L),
        )
        // 攒批下发：881 个 ASCII 字符（约 221 token）的推理在 35ms 内到齐 → 退回
        // 「发出请求 → 推理收完」的 3035ms，思考卡不再显示「用时 0.0s」。
        assertEquals(
            3_035L,
            aiResolveReasoningMs("a".repeat(881), requestStartedAt = 1_000L, firstReasoningAt = 4_000L, reasoningEndAt = 4_035L),
        )
        // 截图里的真实一例：121 个字符的推理只量到 1ms，起点在发出请求 4.3s 后。
        assertEquals(
            4_301L,
            aiResolveReasoningMs("a".repeat(121), requestStartedAt = 1_000L, firstReasoningAt = 5_300L, reasoningEndAt = 5_301L),
        )
        // 没有思考文本、或非流式拿不到推理起点：都不编造耗时。
        assertEquals(0L, aiResolveReasoningMs("", requestStartedAt = 1_000L, firstReasoningAt = 2_000L, reasoningEndAt = 2_500L))
        assertEquals(0L, aiResolveReasoningMs("想".repeat(10), requestStartedAt = 1_000L, firstReasoningAt = 0L, reasoningEndAt = 0L))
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