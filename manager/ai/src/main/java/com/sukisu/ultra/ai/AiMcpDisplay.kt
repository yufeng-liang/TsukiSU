package com.sukisu.ultra.ai

/**
 * MCP 服务器的界面展示过滤。
 *
 * echo 与 local_status 是本机服务的协议自检工具：配置、tools/list、调用链都真实存在，
 * 但列在设置页里只会让人困惑，因此只在展示层滤掉。
 */

/** 只在界面里隐藏的自检工具名。 */
internal val McpHiddenTools = setOf("echo", "local_status")

/** 界面展示用：滤掉自检工具；配置与调用层不动，其它工具照常显示。 */
internal fun mcpDisplayTools(tools: List<AiMcpToolInfo>): List<AiMcpToolInfo> =
    tools.filter { it.name !in McpHiddenTools }
