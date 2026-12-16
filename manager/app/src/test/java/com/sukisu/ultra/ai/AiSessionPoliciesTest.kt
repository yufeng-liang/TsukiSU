package com.sukisu.ultra.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 会话编排层里可纯 JVM 钉住的策略规则。
 *
 * 这些规则要么决定「这次发送到底带哪些 MCP 服务」，要么决定「落盘文件名安不安全、历史轮次怎么裁」；
 * 真机上很难逐条点出来，这里用单测把语义固定住。
 */
class AiSessionPoliciesTest {

    // ------------------------------------------------------------ 生效 MCP 交集

    @Test
    fun `null session selection means all globally enabled servers`() {
        val enabled = setOf("mcp-a", "mcp-b")
        assertEquals(enabled, effectiveSessionMcpIds(null, enabled))
    }

    @Test
    fun `session selection intersects globally enabled servers`() {
        val enabled = setOf("mcp-a", "mcp-b", "mcp-c")
        val session = setOf("mcp-a", "mcp-c", "mcp-gone")
        assertEquals(setOf("mcp-a", "mcp-c"), effectiveSessionMcpIds(session, enabled))
    }

    @Test
    fun `disabled servers picked by an old session are dropped`() {
        val enabled = setOf("mcp-a")
        // 会话里勾着一个后来被全局关掉的服务，执行时不该再带上它。
        assertEquals(emptySet<String>(), effectiveSessionMcpIds(setOf("mcp-removed"), enabled))
    }

    @Test
    fun `empty session selection yields an empty set`() {
        assertEquals(emptySet<String>(), effectiveSessionMcpIds(emptySet(), setOf("mcp-a")))
        assertTrue(effectiveSessionMcpIds(emptySet(), emptySet()).isEmpty())
    }

    // ------------------------------------------------------------ 序号命名

    @Test
    fun `next numbered name starts from one when nothing exists`() {
        assertEquals("会话 1", nextNumberedName(emptyList(), "会话 %1\$d"))
    }

    @Test
    fun `next numbered name picks the first free index`() {
        assertEquals("会话 3", nextNumberedName(listOf("会话 1", "会话 2"), "会话 %1\$d"))
    }

    @Test
    fun `next numbered name ignores surrounding whitespace when matching`() {
        assertEquals("会话 2", nextNumberedName(listOf(" 会话 1 "), "会话 %1\$d"))
    }

    // ------------------------------------------------------------ 落盘文件名

    @Test
    fun `safe id keeps the original name`() {
        assertEquals("demo-123_abc.def.json", AiSessionStore.fileNameFor("demo-123_abc.def"))
    }

    @Test
    fun `unsafe id falls back to a hash file name`() {
        for (raw in listOf("a/b", "x:1", "../etc", "a b", "会话记录", "a\\b")) {
            val expected = AiSessionStore.sha256Hex(raw) + ".json"
            assertEquals("id=$raw", expected, AiSessionStore.fileNameFor(raw))
        }
    }

    @Test
    fun `overlong safe-looking id falls back to a hash file name`() {
        val long = "x".repeat(65)
        assertEquals(AiSessionStore.sha256Hex(long) + ".json", AiSessionStore.fileNameFor(long))
    }

    // ------------------------------------------------------------ SHA-256

    @Test
    fun `sha256 hex is stable and lowercase hex`() {
        val once = AiSessionStore.sha256Hex("同样一段文本")
        val twice = AiSessionStore.sha256Hex("同样一段文本")
        assertEquals(once, twice)
        assertEquals(64, once.length)
        assertTrue(once.all { it.isDigit() || it in 'a'..'f' })
        assertFalse(once.isEmpty())
    }

    @Test
    fun `sha256 matches the known abc vector`() {
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            AiSessionStore.sha256Hex("abc"),
        )
        assertFalse(AiSessionStore.sha256Hex("abc") == AiSessionStore.sha256Hex("abd"))
    }

    // ------------------------------------------------------------ 轮次裁剪

    @Test
    fun `turns under the cap are returned unchanged`() {
        val turns = List(3) { AiTurn(role = "user", content = "t$it") }
        assertEquals(turns, AiSessionStore.capTurns(turns))
    }

    @Test
    fun `over-cap turns keep the newest tail and drop the oldest`() {
        val turns = List(501) { AiTurn(role = "user", content = "t$it") }
        val capped = AiSessionStore.capTurns(turns)
        assertEquals(500, capped.size)
        // 最旧的 t0 被丢掉，最新的 t500 必须保留。
        assertEquals("t1", capped.first().content)
        assertEquals("t500", capped.last().content)
    }

    @Test
    fun `system head turn is preserved while the rest keeps the newest`() {
        val turns = buildList {
            add(AiTurn(role = "system", content = "sys"))
            addAll(List(500) { AiTurn(role = "user", content = "t$it") })
        }
        val capped = AiSessionStore.capTurns(turns)
        assertEquals(500, capped.size)
        assertEquals("system", capped.first().role)
        // 首条 system 不动；其余 500 条只留最新的 499 条（t1 被裁掉）。
        assertEquals("t1", capped[1].content)
        assertEquals("t499", capped.last().content)
    }
}
