package com.sukisu.ultra.ai

import com.sukisu.ultra.ai.local.LocalMcpRegistry
import com.sukisu.ultra.ai.local.LocalMcpServer

/**
 * 助手接入配置（MCP 服务器）的只读元数据工具。
 *
 * 为什么不并进 mcp_list：mcp_list 会真的逐个连服务器拉 tools/list，属于联网行为、受
 * allowWebAccess 控制，服务器连不上时连「我配了哪些服务」都答不出来。这里只读设置页已经
 * 缓存的元数据（[AiMcpSettings.list] 与内置本地注册表），一个网络请求都不发，所以不挂联网
 * 能力，也不弹确认卡——用户关掉联网后照样能问「有哪些服务、哪些被关掉、各有多少工具」。
 *
 * 只读边界：不新增/修改/删除服务器、不改开关、不打印认证头与完整地址（认证头就是密钥，
 * 地址也可能带 query token）。写操作只能由用户在设置页自己完成，助手只负责指路。
 */
internal object McpToolGroup : AiToolGroup {

    const val TOOL_NAME = "mcp_servers"

    override val tools: List<AiToolSpec> = listOf(
        AiToolSpec(
            name = TOOL_NAME,
            description = "List the MCP servers configured in the assistant settings without touching the " +
                "network: id, display name, whether the server is enabled, its transport, how many tools " +
                "are cached and how many are switched off, plus the tools the built-in local MCP server " +
                "exposes. Read-only and shows no confirmation card; it never prints auth headers or full " +
                "server addresses and cannot add, enable, disable or remove anything. Works with the web " +
                "access switch off. Use mcp_list when you need live tool schemas from a reachable server.",
            parameters = AiTools.objectSchema(
                "include_tools" to AiTools.boolSchema(
                    "Also list the cached tool names of every server, not just their counts. Defaults to false.",
                ),
            ),
        ),
    )

    override suspend fun run(context: AiToolContext): String = when (context.name) {
        TOOL_NAME -> listServers(context)
        else -> error("McpToolGroup does not handle the tool " + context.name)
    }

    // 纯本地元数据，不读写任何系统设置、不需要 root，所以既不 requireCapability 也不
    // requireRoot()：与 app_features 一样，这类「告诉模型有哪些东西」的清单不该被开关挡住。
    private fun listServers(context: AiToolContext): String = renderMcpServers(
        servers = AiMcpSettings.list(),
        builtinTools = builtinToolNames(),
        includeTools = context.args.boolean("include_tools") == true,
        undecryptable = AiMcpSettings.isUndecryptable(),
        builtinLoadError = LocalMcpRegistry.coolapkLoadError(),
    )

    /** 内置本地服务对外暴露的工具名；构造失败时注册表会退回自检工具，这里再兜一层异常。 */
    private fun builtinToolNames(): List<String> = runCatching {
        LocalMcpRegistry.exposed().map { it.name }
    }.getOrElse { emptyList() }
}

/**
 * 纯函数渲染，单测直接喂 [AiMcpServer] 断言输出：不碰 SharedPreferences、不连服务器。
 *
 * 每行一个服务：`id | 名称 | 启用状态 | 传输方式 | 工具数`，可选追加「关掉几个工具」、
 * 「内置本地服务」与「还没拉取过工具清单」。认证头与地址一律不出现。
 */
internal fun renderMcpServers(
    servers: List<AiMcpServer>,
    builtinTools: List<String>,
    includeTools: Boolean,
    undecryptable: Boolean = false,
    builtinLoadError: String? = null,
): String {
    val lines = mutableListOf<String>()
    if (undecryptable) {
        lines += "Warning: the stored MCP server list cannot be decrypted on this device (usually a " +
            "restored backup without its Keystore key). The list below may be incomplete; fixing it is " +
            "the user's job in the assistant settings."
    }
    if (servers.isEmpty()) {
        lines += "No MCP server is configured. The user adds, enables and disables them in the assistant " +
            "settings; the built-in local MCP server is always there for other MCP clients."
    } else {
        lines += "MCP servers (" + servers.size + "):"
        servers.forEach { server ->
            lines += "- " + serverLine(server)
            if (includeTools && server.tools.isNotEmpty()) {
                lines += "    cached tools: " + server.tools.joinToString(", ") { it.name }
            }
        }
    }
    if (builtinTools.isNotEmpty()) {
        lines += "The built-in local MCP server exposes " + builtinTools.size + " tool(s): " +
            builtinTools.joinToString(", ") + "."
    }
    if (builtinLoadError != null) {
        lines += "The Coolapk toolset failed to load: " + builtinLoadError +
            "; only the self-check tools are exposed right now."
    }
    return lines.joinToString("\n")
}

private fun serverLine(server: AiMcpServer): String = buildString {
    append(server.id)
    append(" | ")
    append(server.name)
    append(" | ")
    append(if (server.enabled) "enabled" else "disabled")
    append(" | ")
    append(server.transport)
    append(" | ")
    append(server.tools.size)
    append(" tools")
    if (server.disabledTools.isNotEmpty()) {
        append(" (")
        append(server.disabledTools.size)
        append(" switched off)")
    }
    if (server.id == LocalMcpServer.BUILTIN_SERVER_ID) append(" | built-in local server")
    // 启用但还没拉过工具清单：设置页点进去刷新一次就有了，模型别把它当成「没有工具」。
    if (server.enabled && server.tools.isEmpty()) {
        append(" | tool list not fetched yet, refresh it in the server detail")
    }
}
