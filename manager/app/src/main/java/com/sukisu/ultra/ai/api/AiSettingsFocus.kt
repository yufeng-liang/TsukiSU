package com.sukisu.ultra.ai.api

import android.os.SystemClock

/**
 * 设置页的落点：助手跳过去时滚到对应分组并亮一下。
 *
 * 新增分组（例如 MCP 服务器）时，这里加一项、`AiSettingsScreen` 的工具函数加一条映射、
 * 页面侧接一个 `BringIntoViewRequester`，否则 `open_page(ai_settings, section=…)` 只能回到页顶。
 */
enum class AiSettingsTarget { Model, Search, Mcp, ReadScope, WriteScope, Behavior }

/**
 * 一次性信使：聊天页与助手工具写，设置页读一次就清空。
 *
 * 单槽全局变量：并发读写走 `synchronized`；请求时记录时间戳，消费时若落点已超过
 * [EXPIRY_MS] 未被取走（用户先点了别处或返回了），视为陈旧残留直接丢弃并清空，
 * 避免下一次从任意入口打开设置页被带到上一次残留的分组。正常导航是请求后立刻进入
 * 设置页，窗口取 10 秒，远大于一次页面跳转的耗时，不会吃掉正常落点。
 */
object AiSettingsFocus {

    /** 落点有效期：导航跳转的合理窗口，保守取值。 */
    internal const val EXPIRY_MS = 10_000L

    /** 测试可替换的时钟；默认走 [SystemClock.elapsedRealtime]。 */
    internal var clock: () -> Long = { SystemClock.elapsedRealtime() }

    @Volatile
    private var pending: AiSettingsTarget? = null

    @Volatile
    private var requestedAt: Long = 0L

    fun request(target: AiSettingsTarget) {
        synchronized(this) {
            pending = target
            requestedAt = clock()
        }
    }

    fun consume(): AiSettingsTarget? = synchronized(this) {
        val target = pending ?: return null
        val age = clock() - requestedAt
        pending = null
        requestedAt = 0L
        if (age > EXPIRY_MS) return null
        target
    }

    fun clear() {
        synchronized(this) {
            pending = null
            requestedAt = 0L
        }
    }
}
