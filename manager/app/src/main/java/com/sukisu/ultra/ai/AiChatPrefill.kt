package com.sukisu.ultra.ai

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** One-shot draft passed from App help into the assistant input box (never auto-sent). */
object AiChatPrefill {
    data class Request(
        val prompt: String,
        /** True when the caller needs a clean conversation rather than the previous chat. */
        val freshSession: Boolean = false,
    )

    // 用 Compose 状态而不是普通变量：帮助页可能是压在已有助手页之上打开的，此时助手页
    // 不会重新进入组合，只靠 LaunchedEffect(model) 一次消费会漏掉新预填；状态变化能让
    // 仍留在组合树里的助手页立刻收到并消费。
    var current: Request? by mutableStateOf(null)
        private set

    fun set(prompt: String, freshSession: Boolean = false) {
        current = Request(prompt, freshSession)
    }

    fun consume(): Request? {
        val value = current
        current = null
        return value
    }
}