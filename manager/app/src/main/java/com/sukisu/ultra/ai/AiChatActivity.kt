package com.sukisu.ultra.ai

import java.util.concurrent.atomic.AtomicInteger

/**
 * 是否有一轮对话正在生成。
 *
 * 备份恢复要整表替换会话，而正在生成的那一轮会在结束时把快照写回存储——两边同时写，
 * 后写的赢，恢复出来的会话就被半截覆盖。这个计数必须是**跨页面**的（聊天页和备份页是
 * 两个 ViewModel、甚至可能不在同一个返回栈层），所以放在单例里而不是 VM 字段里。
 *
 * 用计数而不是布尔：用户点停止后立刻发下一条时，旧任务的 finally 可能晚于新任务的开头，
 * 布尔会被旧任务错误地清成 false。
 */
object AiChatActivity {
    private val running = AtomicInteger(0)

    val isGenerating: Boolean get() = running.get() > 0

    fun begin() {
        running.incrementAndGet()
    }

    fun end() {
        while (true) {
            val current = running.get()
            if (current <= 0) return
            if (running.compareAndSet(current, current - 1)) return
        }
    }
}
