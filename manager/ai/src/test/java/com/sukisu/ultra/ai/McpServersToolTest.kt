package com.sukisu.ultra.ai

import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 只读 mcp_servers 工具的回归：注册关系、参数面、渲染输出。
 *
 * 纯 JVM：[renderMcpServers] 是纯函数，喂 [AiMcpServer] 就能断言，不碰 SharedPreferences，
 * 也不建 HTTP 客户端；[LocalMcpRegistry] 只在真机路径里被调用。
 */
class McpServersToolTest {

    private val specs = AiTools.specsFor(AiConfig())
    private val spec = specs.first { it.name == McpToolGroup.TOOL_NAME }

    private fun server(
        id: String,
        name: String = id,
        enabled: Boolean = true,
        tools: List<String> = emptyList(),
        disabledTools: List<String> = emptyList(),
        headers: Map<String, String> = emptyMap(),
        url: String = "https://example.test/mcp",
    ): AiMcpServer = AiMcpServer(
        id = id,
        name = name,
        url = url,
        enabled = enabled,
        headers = headers,
        tools = tools.map { AiMcpToolInfo(name = it) },
        disabledTools = disabledTools,
    )

    // 1. 注册关系：名字唯一、由 McpToolGroup 拥有、出现在对模型的工具表里。
    @Test
    fun toolIsRegisteredAndAdvertisedOnce() {
        assertEquals("mcp_servers", McpToolGroup.TOOL_NAME)
        assertSame(McpToolGroup, AiToolGroups.groupOf(McpToolGroup.TOOL_NAME))
        assertEquals(1, specs.count { it.name == McpToolGroup.TOOL_NAME })
        assertTrue(spec.description.contains("Read-only"))
        assertTrue(spec.description.contains("without touching the network"))
    }

    // 2. 参数面只有一个可选布尔：没有服务器 id、没有开关、没有任何写入入口。
    @Test
    fun parametersExposeNoWriteSurface() {
        val parameters = spec.parameters
        assertEquals("object", parameters["type"]?.jsonPrimitive?.content)
        val properties = parameters["properties"]!!.jsonObject
        assertEquals(setOf("include_tools"), properties.keys)
        assertEquals("boolean", properties["include_tools"]!!.jsonObject["type"]?.jsonPrimitive?.content)
        assertFalse("include_tools must stay optional", "required" in parameters.keys)
    }

    // 3. 主输出：一行一个服务，状态、传输方式、工具数齐全。
    @Test
    fun renderReportsStateTransportAndCounts() {
        val text = renderMcpServers(
            servers = listOf(
                server("work-notes", name = "Work notes", tools = listOf("search", "create")),
                server("old-remote", enabled = false),
            ),
            builtinTools = emptyList(),
            includeTools = false,
        )
        val lines = text.lines()
        assertEquals("MCP servers (2):", lines.first())
        assertEquals("- work-notes | Work notes | enabled | STREAMABLE_HTTP | 2 tools", lines[1])
        assertEquals("- old-remote | old-remote | disabled | STREAMABLE_HTTP | 0 tools", lines[2])
    }

    // 4. 工具名只在 include_tools 打开时出现；关掉的工具只报数量、不报名字。
    @Test
    fun toolNamesAppearOnlyWhenAskedAndDisabledToolsAreCounted() {
        val server = server(
            "work-notes",
            tools = listOf("search", "create"),
            disabledTools = listOf("delete"),
        )
        val quiet = renderMcpServers(listOf(server), emptyList(), includeTools = false)
        assertFalse(quiet, quiet.contains("cached tools"))
        assertTrue(quiet, quiet.contains("(1 switched off)"))
        assertFalse(quiet, quiet.contains("delete"))

        val verbose = renderMcpServers(listOf(server), emptyList(), includeTools = true)
        assertTrue(verbose, verbose.contains("    cached tools: search, create"))
    }

    // 5. 内置本地服务与「还没拉过工具清单」两种状态都要标出来。
    @Test
    fun builtinAndPendingStatesAreMarked() {
        val text = renderMcpServers(
            servers = listOf(
                server("builtin-coolapk", name = "Coolapk", tools = listOf("coolapk_search")),
                server("fresh", enabled = true),
            ),
            builtinTools = listOf("echo", "local_status"),
            includeTools = false,
        )
        assertTrue(text, text.contains("| built-in local server"))
        assertTrue(text, text.contains("tool list not fetched yet"))
        assertTrue(text, text.contains("exposes 2 tool(s): echo, local_status."))
    }

    // 6. 空清单：告诉模型没有服务，但仍然说明内置服务存在，避免它以为 MCP 完全不可用。
    @Test
    fun emptyListStillExplainsTheBuiltinServer() {
        val text = renderMcpServers(emptyList(), listOf("echo", "local_status"), includeTools = false)
        assertTrue(text, text.startsWith("No MCP server is configured."))
        assertTrue(text, text.contains("built-in local MCP server"))
        assertTrue(text, text.contains("echo, local_status"))
    }

    // 7. 只读边界里最要紧的一条：认证头与完整地址绝不进模型上下文。
    @Test
    fun headersAndAddressesNeverLeak() {
        val text = renderMcpServers(
            servers = listOf(
                server(
                    "work-notes",
                    headers = mapOf("Authorization" to "Bearer SECRET-TOKEN"),
                    url = "https://user:pass@example.test/mcp?token=SECRET-TOKEN",
                ),
            ),
            builtinTools = emptyList(),
            includeTools = true,
        )
        assertFalse(text, text.contains("SECRET-TOKEN"))
        assertFalse(text, text.contains("Authorization"))
        assertFalse(text, text.contains("example.test"))
    }

    // 8. 两份异常提示：清单解不开、酷安工具集加载失败。
    @Test
    fun warningsArePrefixedAndSuffixed() {
        val text = renderMcpServers(
            servers = emptyList(),
            builtinTools = listOf("local_status"),
            includeTools = false,
            undecryptable = true,
            builtinLoadError = "HTTP 403",
        )
        assertTrue(text, text.startsWith("Warning: the stored MCP server list cannot be decrypted"))
        assertTrue(text, text.contains("The Coolapk toolset failed to load: HTTP 403"))
        assertTrue(text, text.contains("only the self-check tools are exposed right now."))
    }
}
