package com.sukisu.ultra.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 发给模型的历史窗口：轮数/字符预算、工具记录摘要。
 *
 * 这些规则决定了「恢复一条旧会话接着聊，AI 到底还记得多少」：
 * 预算内要尽量多带最近的轮次，工具执行过什么也要以紧凑形式带给模型，
 * 同时单条大输出不能把整个预算吃光。
 */
class AiHistoryWindowTest {

    @Test
    fun `keeps the newest dialogue turns and drops the oldest`() {
        val turns = listOf(
            AiTurn("user", "u1"),
            AiTurn("assistant", "a1"),
            AiTurn("user", "u2"),
            AiTurn("assistant", "a2"),
        )

        val built = AiHistoryWindow.build(turns, maxTurns = 2, maxChars = 1000)

        assertEquals(listOf("user" to "u2", "assistant" to "a2"), built.map { it.role to it.content })
    }

    @Test
    fun `char budget stops before an oversized turn`() {
        val turns = listOf(
            AiTurn("user", "a".repeat(10)),
            AiTurn("assistant", "b".repeat(10)),
            AiTurn("user", "c".repeat(10)),
        )

        val built = AiHistoryWindow.build(turns, maxTurns = 10, maxChars = 25)

        // 从最新往回累加：c(10) + b(10) 放得下，a 会让总数变 30 超过 25，整段丢弃。
        assertEquals(listOf("assistant" to "b".repeat(10), "user" to "c".repeat(10)), built.map { it.role to it.content })
    }

    @Test
    fun `zero budget disables history entirely`() {
        val turns = listOf(AiTurn("user", "hi"))

        assertTrue(AiHistoryWindow.build(turns, maxTurns = 0, maxChars = 1000).isEmpty())
        assertTrue(AiHistoryWindow.build(turns, maxTurns = 10, maxChars = 0).isEmpty())
    }

    @Test
    fun `tool turns are kept as labeled user digests instead of being dropped`() {
        val turns = listOf(
            AiTurn("user", "看看模块列表"),
            AiTurn("tool", "module_a\nmodule_b", toolName = "list_modules", toolArguments = "{\"limit\":10}"),
            AiTurn("assistant", "装了两个模块。"),
        )

        val built = AiHistoryWindow.build(turns, maxTurns = 10, maxChars = 10_000)

        assertEquals(listOf("user", "user", "assistant"), built.map { it.role })
        val digest = built[1].content
        assertTrue(digest.startsWith(AiHistoryWindow.TOOL_DIGEST_PREFIX))
        assertTrue(digest.contains("list_modules"))
        assertTrue(digest.contains("{\"limit\":10}"))
        assertTrue(digest.contains("module_a\nmodule_b"))
    }

    @Test
    fun `tool turns do not consume the dialogue turn budget`() {
        val turns = listOf(
            AiTurn("user", "u1"),
            AiTurn("tool", "result", toolName = "t"),
            AiTurn("assistant", "a1"),
        )

        val built = AiHistoryWindow.build(turns, maxTurns = 2, maxChars = 10_000)

        // 两条对话轮次都在名额内，中间的工具记录也一并保留。
        assertEquals(3, built.size)
    }

    @Test
    fun `a huge tool output is truncated so it cannot eat the whole budget`() {
        val huge = "x".repeat(AiHistoryWindow.MAX_TOOL_RESULT_CHARS * 3)
        val turns = listOf(
            AiTurn("user", "u1"),
            AiTurn("tool", huge, toolName = "t"),
            AiTurn("assistant", "a1"),
        )

        val built = AiHistoryWindow.build(turns, maxTurns = 10, maxChars = 10_000)

        assertEquals(3, built.size)
        val digest = built[1].content
        assertTrue(digest.length < huge.length)
        assertTrue(digest.contains("已截断"))
    }

    @Test
    fun `an oversized tool digest is skipped rather than cutting off older dialogue`() {
        val turns = listOf(
            AiTurn("user", "u1"),
            AiTurn("tool", "r".repeat(AiHistoryWindow.MAX_TOOL_RESULT_CHARS), toolName = "t"),
            AiTurn("assistant", "a1"),
        )

        val built = AiHistoryWindow.build(turns, maxTurns = 10, maxChars = 500)

        // a1 留；工具摘要在 500 预算里装不下 → 只跳过这一条；更早的 u1 仍能装下。
        assertEquals(listOf("user" to "u1", "assistant" to "a1"), built.map { it.role to it.content })
    }

    @Test
    fun `blank tool results are skipped`() {
        val turns = listOf(
            AiTurn("user", "u1"),
            AiTurn("tool", "   ", toolName = "t"),
        )

        val built = AiHistoryWindow.build(turns, maxTurns = 10, maxChars = 1000)

        assertEquals(listOf("user" to "u1"), built.map { it.role to it.content })
    }
}