package com.sukisu.ultra.ai.api

/**
 * 设置页的落点：助手跳过去时滚到对应分组并亮一下。
 *
 * 新增分组（例如 MCP 服务器）时，这里加一项、`AiSettingsScreen` 的工具函数加一条映射、
 * 页面侧接一个 `BringIntoViewRequester`，否则 `open_page(ai_settings, section=…)` 只能回到页顶。
 */
enum class AiSettingsTarget { Model, Search, Mcp, ReadScope, WriteScope, Behavior }

/** 一次性信使：聊天页与助手工具写，设置页读一次就清空。 */
object AiSettingsFocus {
    private var pending: AiSettingsTarget? = null
    fun request(target: AiSettingsTarget) { pending = target }
    fun consume(): AiSettingsTarget? = pending.also { pending = null }
    fun clear() { pending = null }
}
