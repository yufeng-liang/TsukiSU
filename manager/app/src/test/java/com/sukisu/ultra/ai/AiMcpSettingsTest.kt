package com.sukisu.ultra.ai

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * MCP 服务器持久化的按地址去重并入规则（纯函数，不碰 Keystore / prefs）。
 */
class AiMcpSettingsTest {

    @Test
    fun mergeByUrl_mergesSameUrlKeepingOriginalId() {
        val existing = AiMcpServer(
            id = "mcp_old",
            name = "旧名",
            url = "https://example.com/mcp",
            headers = mapOf("X-Old" to "1"),
            tools = listOf(AiMcpToolInfo(name = "old-tool")),
            disabledTools = listOf("old-tool"),
        )
        val incoming = AiMcpServer(
            id = "mcp_new",
            name = "新名",
            url = "https://example.com/mcp",
            headers = mapOf("X-New" to "2"),
        )

        val merged = AiMcpSettings.mergeByUrl(listOf(existing), incoming)

        assertEquals(1, merged.size)
        val item = merged.first()
        // 并入已有条目：保留原 id、本地工具清单与禁用名单，只更新用户新填字段。
        assertEquals("mcp_old", item.id)
        assertEquals("新名", item.name)
        assertEquals("https://example.com/mcp", item.url)
        assertEquals(mapOf("X-New" to "2"), item.headers)
        assertEquals(1, item.tools.size)
        assertEquals(listOf("old-tool"), item.disabledTools)
    }

    @Test
    fun mergeByUrl_appendsDifferentUrl() {
        val existing = AiMcpServer(id = "a", name = "A", url = "https://a.example.com/mcp")
        val incoming = AiMcpServer(id = "b", name = "B", url = "https://b.example.com/mcp")

        val merged = AiMcpSettings.mergeByUrl(listOf(existing), incoming)

        assertEquals(2, merged.size)
    }

    @Test
    fun mergeByUrl_blankNameKeepsExistingName() {
        val existing = AiMcpServer(id = "mcp_old", name = "旧名", url = "https://example.com/mcp")
        val incoming = AiMcpServer(
            id = "mcp_new",
            name = "   ",
            url = "https://example.com/mcp",
            headers = mapOf("X-New" to "2"),
        )

        val merged = AiMcpSettings.mergeByUrl(listOf(existing), incoming)

        assertEquals(1, merged.size)
        assertEquals("mcp_old", merged.first().id)
        assertEquals("旧名", merged.first().name)
    }
}
