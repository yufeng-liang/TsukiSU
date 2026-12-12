package com.sukisu.ultra.ai.local

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** 连通性自检工具：把 message 原样回显，用于真机验证链路是否打通 */
internal class EchoTool : LocalMcpTool {
    override val name: String = "echo"

    override val internalOnly: Boolean = true

    override val description: String =
        "连通性自检：把 message 原样返回。手机端内置 MCP 服务首次接入时用它确认链路是否打通。"

    override val inputSchemaJson: String = """
        {
          "type": "object",
          "properties": {
            "message": {
              "type": "string",
              "description": "要回显的文本内容"
            }
          },
          "required": ["message"],
          "additionalProperties": false
        }
    """.trimIndent()

    override suspend fun call(arguments: JsonObject): LocalMcpToolResult {
        val message = (arguments["message"] as? JsonPrimitive)?.content
        return LocalMcpToolResult.of(message ?: "（未提供 message 参数）收到的原始参数：$arguments")
    }
}

/** 服务状态自检工具：返回版本、端口、工具数量、是否已写入 MCP 设置 */
internal class LocalStatusTool : LocalMcpTool {
    override val name: String = "local_status"

    override val internalOnly: Boolean = true

    override val description: String =
        "查询手机内置 MCP 服务的运行状态：服务版本、监听端口、已注册工具数量，以及是否已写入 MCP 服务器设置。"

    override val inputSchemaJson: String = """
        {
          "type": "object",
          "properties": {},
          "additionalProperties": false
        }
    """.trimIndent()

    override suspend fun call(arguments: JsonObject): LocalMcpToolResult {
        val loadError = LocalMcpRegistry.coolapkLoadError()
        val text = buildString {
            append("本机 MCP 服务状态\n")
            append("版本 ").append(LocalMcpServer.SERVER_VERSION)
            append("（协议 ").append(LocalMcpProtocol.PROTOCOL_VERSION).append("）\n")
            if (LocalMcpServer.isRunning) {
                append("运行中：").append(LocalMcpServer.currentEndpoint()).append('\n')
            } else {
                append("未运行：服务尚未启动\n")
            }
            append("工具 ").append(LocalMcpRegistry.exposed().size).append(" 个（另有两个不下发给模型的自检工具 echo、local_status）\n")
            append(if (LocalMcpServer.isRegisteredInSettings()) "已写入 MCP 服务器设置" else "未写入 MCP 服务器设置")
            if (loadError != null) append("\n酷安工具加载失败：").append(loadError)
        }
        // 子项失败不该把整条自检升级成 isError：真正没结果的只有「服务没跑」，
        // 酷安工具加载失败写进正文即可，模型仍能看到版本与端口。
        return LocalMcpToolResult(text = text, isError = !LocalMcpServer.isRunning)
    }
}
