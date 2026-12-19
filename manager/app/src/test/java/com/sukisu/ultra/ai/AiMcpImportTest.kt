package com.sukisu.ultra.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * MCP 配置粘贴导入的解析规则：两套外壳共用这一份。
 */
class AiMcpImportTest {

    @Test
    fun readsTheMcpServersWrapperWithHeaders() {
        val raw = """
            {
              "mcpServers": {
                "github": {
                  "type": "streamable_http",
                  "url": "https://api.example.com/mcp",
                  "headers": { "Authorization": "Bearer abc", "X-Trace": "1" }
                },
                "local": { "url": "http://127.0.0.1:3000/mcp" }
              }
            }
        """.trimIndent()
        val result = importMcpServers(raw)!!
        assertEquals(2, result.servers.size)
        assertEquals(listOf("github", "local"), result.servers.map { it.name })
        assertEquals("Bearer abc", result.servers[0].headers["Authorization"])
        assertEquals("http://127.0.0.1:3000/mcp", result.servers[1].url)
        assertTrue(result.skipped.isEmpty())
        assertTrue(result.servers[0].enabled)
    }

    @Test
    fun readsASingleServerObjectAndKeepsItsName() {
        val raw = """{"name":"DeepWiki","serverUrl":"https://mcp.deepwiki.com/mcp"}"""
        val result = importMcpServers(raw)!!
        assertEquals(1, result.servers.size)
        assertEquals("DeepWiki", result.servers[0].name)
        assertEquals("https://mcp.deepwiki.com/mcp", result.servers[0].url)
    }

    @Test
    fun skipsStdioEntriesButKeepsTheHttpOnes() {
        val raw = """
            {
              "mcpServers": {
                "fs": { "command": "npx", "args": ["-y", "server-filesystem"] },
                "remote": { "url": "https://example.com/mcp" }
              }
            }
        """.trimIndent()
        val result = importMcpServers(raw)!!
        assertEquals(listOf("remote"), result.servers.map { it.name })
        // stdio 条目进 skipped 时要带明确原因，不能只列名字。
        assertEquals(1, result.skipped.size)
        assertTrue(result.skipped[0].startsWith("fs："))
        assertTrue(result.skipped[0].contains("stdio", ignoreCase = true) || result.skipped[0].contains("命令行"))
    }

    @Test
    fun skipsEntryWithInvalidHeader() {
        val raw = """
            {
              "mcpServers": {
                "bad": { "url": "https://example.com/mcp", "headers": { "Bad Header!": "x" } }
              }
            }
        """.trimIndent()
        val result = importMcpServers(raw)
        // 非法请求头整条条目拒绝，不产生可落库服务器。
        assertNull(result)
    }

    @Test
    fun returnsNullWhenNothingUsable() {
        assertNull(importMcpServers(""))
        assertNull(importMcpServers("not json at all"))
        assertNull(importMcpServers("""{"mcpServers":{"fs":{"command":"npx"}}}"""))
    }

    @Test
    fun importedIdIsStableSha256Hex() {
        val first = importMcpServers("""{"url":"https://example.com/mcp"}""")!!
        val second = importMcpServers("""{"url":"https://example.com/mcp"}""")!!
        assertEquals(first.servers[0].id, second.servers[0].id)
        // 新口径：SHA-256 前 8 字节 = 16 位十六进制，不再是 32 位 hashCode。
        val id = first.servers[0].id.removePrefix("mcp_import_")
        assertEquals(16, id.length)
        assertTrue(id.all { it in '0'..'9' || it in 'a'..'f' })
    }

    @Test
    fun headerPredicates_rejectInvalidNamesAndValues() {
        assertTrue(isValidHeaderName("X-Trace"))
        assertTrue(isValidHeaderName("X-API-Key"))
        assertFalse(isValidHeaderName("Bad Header!"))
        assertFalse(isValidHeaderName(""))
        assertFalse(isValidHeaderName("X".repeat(65)))

        assertTrue(isValidHeaderValue("Bearer abc"))
        assertFalse(isValidHeaderValue("line1\nline2"))
        assertFalse(isValidHeaderValue("line1\rline2"))
        assertFalse(isValidHeaderValue("x".repeat(4097)))
    }

    @Test
    fun parseHeaders_filtersInvalidNamesAndValues() {
        val raw = "X-Trace: 1\nBad Header!: x\nAuthorization: Bearer abc\nNoColon\nX-Empty: "
        val headers = parseHeaders(raw)
        assertEquals(mapOf("X-Trace" to "1", "Authorization" to "Bearer abc"), headers)
    }
}
