package com.sukisu.ultra.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiContextCompressionTest {
    private fun turns(vararg specs: Pair<String, String>): List<AiTurn> =
        specs.mapIndexed { index, (role, content) ->
            AiTurn(role = role, content = content, turnId = "t$index")
        }

    @Test
    fun finishAllowsSummaryRejectsTruncatedOrFilteredResponses() {
        assertTrue(AiContextCompression.finishAllowsSummary(true, null))
        assertTrue(AiContextCompression.finishAllowsSummary(true, ""))
        assertTrue(AiContextCompression.finishAllowsSummary(true, "stop"))
        assertTrue(AiContextCompression.finishAllowsSummary(true, "STOP"))
        assertTrue(AiContextCompression.finishAllowsSummary(true, "end_turn"))
        assertTrue(AiContextCompression.finishAllowsSummary(true, "stop_sequence"))
        assertTrue(AiContextCompression.finishAllowsSummary(true, "completed"))
        assertTrue(AiContextCompression.finishAllowsSummary(true, "done"))

        assertFalse(AiContextCompression.finishAllowsSummary(false, "stop"))
        assertFalse(AiContextCompression.finishAllowsSummary(false, null))
        assertFalse(AiContextCompression.finishAllowsSummary(true, "length"))
        assertFalse(AiContextCompression.finishAllowsSummary(true, "max_tokens"))
        assertFalse(AiContextCompression.finishAllowsSummary(true, "content_filter"))
        assertFalse(AiContextCompression.finishAllowsSummary(true, "refusal"))
        assertFalse(AiContextCompression.finishAllowsSummary(true, "model_context_window_exceeded"))
    }

    @Test
    fun fingerprintDependsOnlyOnPrefixAndInvalidatesOnEdit() {
        val base = turns("user" to "hi", "assistant" to "hello", "user" to "later")
        val fp2 = AiContextCompression.fingerprint(base, 2)
        assertEquals(fp2, AiContextCompression.fingerprint(base.take(2), 2))
        assertEquals(fp2, AiContextCompression.fingerprint(base, 2))
        assertNotEquals(fp2, AiContextCompression.fingerprint(base, 3))

        val edited = base.toMutableList()
        edited[1] = edited[1].copy(content = "changed")
        assertNotEquals(fp2, AiContextCompression.fingerprint(edited, 2))

        val appended = base + AiTurn(role = "assistant", content = "more", turnId = "t9")
        assertEquals(fp2, AiContextCompression.fingerprint(appended, 2))
    }

    @Test
    fun effectiveSummaryValidatesRangeAndFingerprint() {
        val list = turns("user" to "u1", "assistant" to "a1", "user" to "u2")
        val fp = AiContextCompression.fingerprint(list, 2)
        val valid = AiSession(
            id = "s1",
            turns = list,
            contextSummary = "旧摘要",
            contextSummaryTurns = 2,
            contextSummaryFingerprint = fp,
        )
        assertEquals(AiContextCompression.EffectiveSummary("旧摘要", 2), AiContextCompression.effectiveSummary(valid))

        assertEquals(AiContextCompression.EffectiveSummary(), AiContextCompression.effectiveSummary(null))
        assertEquals(
            AiContextCompression.EffectiveSummary(),
            AiContextCompression.effectiveSummary(valid.copy(contextSummary = "   ")),
        )
        assertEquals(
            AiContextCompression.EffectiveSummary(),
            AiContextCompression.effectiveSummary(valid.copy(contextSummaryTurns = 4)),
        )
        assertEquals(
            AiContextCompression.EffectiveSummary(),
            AiContextCompression.effectiveSummary(valid.copy(contextSummaryFingerprint = "bad")),
        )
        val edited = list.toMutableList().also { it[0] = it[0].copy(content = "edited") }
        assertEquals(
            AiContextCompression.EffectiveSummary(),
            AiContextCompression.effectiveSummary(valid.copy(turns = edited)),
        )
    }

    @Test
    fun nextBatchStopsAtTurnAndCharBudgets() {
        val many = (0 until 45).map { AiTurn(role = "user", content = "m$it", turnId = "t$it") }
        assertEquals(AiContextCompression.MAX_BATCH_TURNS, AiContextCompression.nextBatch(many, 0, 45).size)
        assertTrue(AiContextCompression.nextBatch(many, 50, 10).isEmpty())
        assertTrue(AiContextCompression.nextBatch(many, -1, 10).isEmpty())
        assertTrue(AiContextCompression.nextBatch(many, 0, 0).isEmpty())

        val heavy = (0 until 40).map {
            AiTurn(role = "assistant", content = "a".repeat(2_000), turnId = "h$it")
        }
        val batch = AiContextCompression.nextBatch(heavy, 0, 40)
        assertTrue(batch.isNotEmpty())
        assertTrue(batch.size < AiContextCompression.MAX_BATCH_TURNS)
        val transcript = AiContextCompression.transcript(batch)
        // 每条约 2000 + 截断标记 + 前缀，总量不能明显超过预算。
        assertTrue(transcript.length <= AiContextCompression.MAX_TRANSCRIPT_CHARS)

        val blanks = listOf(AiTurn(role = "user", content = "  "), AiTurn(role = "assistant", content = ""))
        assertTrue(AiContextCompression.nextBatch(blanks, 0, 2).isEmpty())
    }

    @Test
    fun formatTurnAndTranscriptShape() {
        val tool = AiTurn(
            role = "tool",
            content = "out".repeat(1_000),
            turnId = "t",
            toolName = "shell",
            toolArguments = "cmd=\"ls\"",
        )
        val formatted = AiContextCompression.formatTurn(tool)
        assertTrue(formatted.startsWith("工具 shell(cmd=\"ls\"): "))
        assertTrue(formatted.endsWith("…（已截断）"))
        assertTrue(formatted.contains("outout"))

        assertEquals("", AiContextCompression.formatTurn(AiTurn(role = "user", content = "   ", turnId = "b")))
        assertEquals(
            "用户: hi\n助手: hello",
            AiContextCompression.transcript(turns("user" to "hi", "assistant" to "hello", "user" to " ")),
        )
        val longUser = AiContextCompression.formatTurn(AiTurn(role = "user", content = "x".repeat(2_500), turnId = "l"))
        assertTrue(longUser.endsWith("…（已截断）"))
        assertTrue(longUser.length < 2_500)
    }

    @Test
    fun promptAndSummarySanitize() {
        val prompt = AiContextCompression.userPrompt("", "用户: hi")
        assertTrue(prompt.contains("（无）"))
        assertTrue(prompt.contains("用户: hi"))
        val withPrev = AiContextCompression.userPrompt("旧摘要", "新内容")
        assertTrue(withPrev.contains("旧摘要"))

        // 附加压缩要求：正常内容会附在记录之后并去掉首尾空白；太长的部分按上限截断。
        val withExtra = AiContextCompression.userPrompt("旧摘要", "新内容", "  保留所有路径  ")
        assertTrue(withExtra.contains("用户的额外压缩要求"))
        assertTrue(withExtra.contains("保留所有路径"))
        assertTrue(!withExtra.contains("  保留所有路径  "))
        val blankExtra = AiContextCompression.userPrompt("旧摘要", "新内容", "   \n ")
        assertTrue(!blankExtra.contains("用户的额外压缩要求"))
        val hugeExtra = AiContextCompression.userPrompt(
            "",
            "新内容",
            "x".repeat(AiContextCompression.MAX_ADDITIONAL_PROMPT_CHARS + 200),
        )
        assertTrue(hugeExtra.contains("x".repeat(AiContextCompression.MAX_ADDITIONAL_PROMPT_CHARS)))
        assertFalse(hugeExtra.contains("x".repeat(AiContextCompression.MAX_ADDITIONAL_PROMPT_CHARS + 1)))

        assertEquals(
            "正文",
            AiContextCompression.sanitizeSummary("```markdown\n正文\n```"),
        )
        val huge = AiContextCompression.sanitizeSummary("a".repeat(AiContextCompression.MAX_SUMMARY_CHARS + 100))
        assertEquals(AiContextCompression.MAX_SUMMARY_CHARS, huge.length)

        assertTrue(AiContextCompression.summaryPrefix("  ").isEmpty())
        val prefix = AiContextCompression.summaryPrefix("摘要")
        assertEquals(1, prefix.size)
        assertEquals("user", prefix.first().role)
        assertTrue(prefix.first().content.startsWith(AiContextCompression.SUMMARY_USER_PREFIX))
    }

    @Test
    fun historyWindowPlanReportsDroppedPrefix() {
        val list = turns("user" to "u1", "assistant" to "a1", "user" to "u2", "assistant" to "a2")
        val allFit = AiHistoryWindow.plan(list, maxTurns = 10, maxChars = 10_000)
        assertEquals(0, allFit.droppedPrefixTurns)
        assertEquals(4, allFit.messages.size)

        val trimmed = AiHistoryWindow.plan(list, maxTurns = 2, maxChars = 10_000)
        assertEquals(2, trimmed.droppedPrefixTurns)
        assertEquals(listOf("u2", "a2"), trimmed.messages.map { it.content })

        val disabled = AiHistoryWindow.plan(list, maxTurns = 0, maxChars = 10_000)
        assertEquals(0, disabled.droppedPrefixTurns)
        assertTrue(disabled.messages.isEmpty())

        // plan 的消息与旧的 build 输出保持一致。
        assertEquals(
            AiHistoryWindow.build(list, maxTurns = 2, maxChars = 10_000),
            trimmed.messages,
        )
    }

    @Test
    fun timelineSummaryCarriesCoveredTurns() {
        val messages = listOf(
            AiChatMessage(id = "m1", role = AiMessageRole.USER, content = "u1", turnId = "t1"),
            AiChatMessage(id = "m2", role = AiMessageRole.ASSISTANT, content = "a1", turnId = "t1"),
            AiChatMessage(id = "m3", role = AiMessageRole.USER, content = "u2", turnId = "t2"),
        )
        assertTrue(buildAiChatTimeline(messages).none { it is AiTimelineEntry.Summary })
        val timeline = buildAiChatTimeline(messages, "摘要正文", contextSummaryTurns = 2)
        val summary = timeline.firstOrNull() as AiTimelineEntry.Summary
        assertEquals("摘要正文", summary.text)
        assertEquals(2, summary.coveredTurns)
        // 摘要卡片只插入在最前面，不拆散消息自身的分组。
        assertEquals(1 + buildAiTimeline(messages).size, timeline.size)
    }

    @Test
    fun persistedTurnCountMatchesPersistedHistory() {
        val messages = listOf(
            AiChatMessage(id = "m1", role = AiMessageRole.USER, content = "u1"),
            AiChatMessage(id = "m2", role = AiMessageRole.ASSISTANT, content = "a1"),
            AiChatMessage(id = "m3", role = AiMessageRole.USER, content = "   "),
            AiChatMessage(id = "m4", role = AiMessageRole.TOOL, content = "tool out", toolName = "shell"),
            AiChatMessage(id = "m5", role = AiMessageRole.ERROR, content = "error"),
        )
        assertEquals(buildPersistedHistory(messages).size, countPersistedTurns(messages))
        assertEquals(3, countPersistedTurns(messages))
    }

    @Test
    fun compressionSettingsDefaultAndNormalize() {
        val defaults = AiConfig().contextCompressionSettings()
        assertEquals(true, defaults.enabled)
        assertEquals(0.8f, defaults.threshold)

        assertEquals(0.5f, AiContextCompressionSettings.normalizeThreshold(0.1f))
        assertEquals(0.95f, AiContextCompressionSettings.normalizeThreshold(2f))
        assertEquals(0.85f, AiContextCompressionSettings.normalizeThreshold(0.83f))
        assertEquals(0.8f, AiContextCompressionSettings.normalizeThreshold(Float.NaN))

        // 即使专家模式关闭，也读写同一份 expert JSON 字段并保留其它专家配置。
        val config = AiConfig(
            advancedMode = true,
            advancedOptionsJson = """{"maxToolRounds":7,"autoCompressContext":false,"autoCompressThreshold":0.62}""",
        )
        val loaded = config.contextCompressionSettings()
        assertEquals(false, loaded.enabled)
        assertEquals(0.6f, loaded.threshold)

        val updated = config.withContextCompressionSettings(
            AiContextCompressionSettings(enabled = true, threshold = 0.93f),
        )
        val reparsed = updated.contextCompressionSettings()
        assertEquals(true, reparsed.enabled)
        assertEquals(0.95f, reparsed.threshold)
        assertTrue(updated.advancedOptionsJson.contains("\"maxToolRounds\""))
        assertEquals(7, updated.advancedOptions().maxToolRounds)
        // 专家 JSON 里的阈值同样吸附到 5% 档位。
        val snapped = updated.withContextCompressionSettings(
            AiContextCompressionSettings(enabled = true, threshold = 0.83f),
        )
        assertEquals(0.85f, snapped.advancedOptions().autoCompressThreshold)
    }

    @Test
    fun contextUsagePrefersLastRequestAndSheetStateDerivesPercent() {
        val parts = AiContextParts(system = 10, tools = 5, history = 20, toolResults = 5, user = 60)
        val usage = AiUsage(
            inputTokens = 900,
            outputTokens = 50,
            contextInputTokens = 500,
            contextParts = parts,
        )
        val context = usage.toContextUsage()!!
        assertEquals(500, context.promptTokens)
        assertEquals(50, context.outputTokens)
        assertEquals(550, context.totalTokens)
        assertEquals(parts, context.parts)
        // 没有 contextInputTokens 的旧记录退回累计 inputTokens。
        assertEquals(900, AiUsage(inputTokens = 900, outputTokens = 50).toContextUsage()!!.promptTokens)
        assertEquals(null, AiUsage().toContextUsage())

        val round = AiUsage(inputTokens = 100, outputTokens = 20, contextInputTokens = 100)
        val assistant = AiChatMessage(
            id = "a",
            role = AiMessageRole.ASSISTANT,
            content = "ok",
            usage = AiUsage(inputTokens = 900, outputTokens = 300),
            roundUsage = round,
        )
        val messages = listOf(
            AiChatMessage(id = "u", role = AiMessageRole.USER, content = "hi"),
            assistant,
        )
        assertEquals(120, latestContextUsage(messages)!!.totalTokens)
        // 末尾回复没有有效 input token 时，继续往前找最近一条有效用量，而不是直接返回空。
        val noPrompt = assistant.copy(
            id = "a0",
            usage = AiUsage(inputTokens = 0, outputTokens = 30),
            roundUsage = null,
        )
        assertEquals(120, latestContextUsage(messages + noPrompt)!!.totalTokens)

        // 摘要覆盖掉的前缀轮次即使带有旧 usage，也不能算作当前上下文占用。
        val secondAssistant = assistant.copy(
            id = "a2",
            usage = AiUsage(inputTokens = 300, outputTokens = 50),
            roundUsage = null,
        )
        val twoTurns = listOf(
            AiChatMessage(id = "u1", role = AiMessageRole.USER, content = "first"),
            assistant,
            AiChatMessage(id = "u2", role = AiMessageRole.USER, content = "second"),
            secondAssistant,
        )
        assertEquals(350, contextUsageAfterCovered(twoTurns, 2)!!.totalTokens)
        assertEquals(350, contextUsageAfterCovered(twoTurns, 0)!!.totalTokens)
        assertNull(contextUsageAfterCovered(twoTurns, 4))

        val state = AiContextSheetState(
            usage = context,
            contextWindow = 1000,
            totalTurns = 12,
            summary = "摘要",
            summaryTurns = 5,
        )
        assertEquals(55, state.percent)
        assertEquals(0.55f, state.fraction)
        assertEquals(450, state.remainingTokens)
        assertEquals(7, state.availableTurns)
        assertNull(AiContextSheetState().percent)
        assertEquals(null, AiContextSheetState(usage = context, contextWindow = 0).percent)
        assertEquals(0f, AiContextSheetState(usage = context, contextWindow = 0).fraction)

        // 圆环档位阈值：<70 正常，>=70 偏高，>=90 接近上限。
        assertEquals(0, aiContextLevel(null))
        assertEquals(1, aiContextLevel(69))
        assertEquals(2, aiContextLevel(70))
        assertEquals(2, aiContextLevel(89))
        assertEquals(3, aiContextLevel(90))
    }

    @Test
    fun estimateTextTokensCountsCjkAndAscii() {
        assertEquals(0, estimateTextTokens(""))
        assertEquals(1, estimateTextTokens("a"))
        assertEquals(1, estimateTextTokens("abcd"))
        assertEquals(2, estimateTextTokens("abcde"))
        assertEquals(4, estimateTextTokens("你好世界"))
        assertEquals(5, estimateTextTokens("你好世界a"))
    }

    @Test
    fun longCodeLineDisplayTruncationKeepsShortCodeIntact() {
        val short = "fun main() {\n    println(1)\n}"
        assertEquals(short, truncateLongCodeLinesForDisplay(short))

        val longLine = "a".repeat(1_500)
        val code = "header\n$longLine\nfooter"
        val shown = truncateLongCodeLinesForDisplay(code, maxChars = 1_000)
        assertTrue(shown.contains("header"))
        assertTrue(shown.contains("footer"))
        assertFalse(shown.contains(longLine))
        assertTrue(shown.contains("… (+500)"))
    }
}
