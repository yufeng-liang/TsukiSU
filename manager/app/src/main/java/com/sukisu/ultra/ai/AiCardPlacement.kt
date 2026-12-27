package com.sukisu.ultra.ai

import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * 工具卡片相对回复正文的展示位置。
 *
 * 模型在调用任意内置工具时可通过可选的 `placement` 参数指定：
 * - [AFTER_TEXT]（默认，`after_text`）：卡片排在整轮回复正文之后（回复底部），
 *   适合「入口按钮 / 操作结果卡」——先读完回答，再看下一步入口；
 * - [BEFORE_TEXT]（`before_text`）：卡片保留在工具步骤所在位置，也就是正文之前，
 *   适合需要先展示卡片再解释的场景。
 *
 * 没传、大小写不一致或传了未知值时一律回落到默认 [AFTER_TEXT]（宽容解析，不因参数拼写
 * 错误让工具调用失败）；解析逻辑抽成纯函数方便单测覆盖。
 */
enum class AiCardPlacement(val wireValue: String) {
    BEFORE_TEXT("before_text"),
    AFTER_TEXT("after_text");

    companion object {
        val DEFAULT: AiCardPlacement = AFTER_TEXT

        val ALLOWED_VALUES: List<String> = entries.map { it.wireValue }

        /** 解析单个参数值；空值/未知值回落默认 [AFTER_TEXT]。 */
        fun parse(raw: String?): AiCardPlacement {
            val normalized = raw?.trim()?.lowercase().orEmpty()
            if (normalized.isEmpty()) return DEFAULT
            return entries.firstOrNull { it.wireValue == normalized } ?: DEFAULT
        }
    }
}

/**
 * 从工具调用的原始参数 JSON 里读 `placement`。
 *
 * 参数 JSON 本身可能不是合法对象（模型偶尔吐坏参数），这里静默回落默认值，
 * 让工具自己的参数校验去报真正的问题，不因为读取展示位置抛异常。
 */
internal fun parseAiCardPlacement(argumentsJson: String): AiCardPlacement = runCatching {
    val element = parseToolArguments(argumentsJson)["placement"] as? JsonPrimitive
    AiCardPlacement.parse(element?.contentOrNull)
}.getOrDefault(AiCardPlacement.DEFAULT)