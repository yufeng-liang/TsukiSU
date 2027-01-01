package com.sukisu.ultra.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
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
