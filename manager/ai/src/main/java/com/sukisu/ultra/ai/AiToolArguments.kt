package com.sukisu.ultra.ai

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * 工具参数的读取与校验。
 *
 * 以前这些扩展函数藏在 [AiTools] 内部，工具一拆成独立文件就用不了；
 * 现在提到包级 internal，[AiTools] 与各工具组共用同一套解析口径（尤其是
 * 「数字/布尔/数组都接受字符串形态」这些宽容规则，不要各写一份）。
 */
internal val aiToolJson = Json { ignoreUnknownKeys = true; isLenient = true }

/** 用户拒绝后回给模型的标准话术：工具组与 [AiTools] 的旧分支共用一份，避免两处文案漂移。 */
internal const val AI_DENIED_MESSAGE = "User denied the operation. Do not retry unless the user asks."

internal fun parseToolArguments(raw: String): JsonObject =
    runCatching { aiToolJson.parseToJsonElement(raw.ifBlank { "{}" }) as JsonObject }
        .getOrElse { throw IllegalArgumentException("Tool arguments must be a JSON object") }

internal fun JsonObject.string(key: String): String? =
    (this[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }

/** 与 [string] 相同，但保留显式传入的空串（例如 set_args 的空参数表示清空）。 */
internal fun JsonObject.rawString(key: String): String? =
    (this[key] as? JsonPrimitive)?.contentOrNull

/**
 * 读取对象参数：既接受 JSON 对象，也接受 JSON 对象字符串。
 *
 * 模型有时会把 arguments 序列化成字符串，旧实现只认字符串、对象会被静默当成 {}；
 * 现在两种都接受，真正非法时抛错让模型改正。
 */
internal fun JsonObject.jsonObject(key: String): JsonObject? {
    val element = this[key] ?: return null
    return when (element) {
        is JsonObject -> element
        is JsonPrimitive -> {
            val text = element.content.trim()
            if (text.isEmpty()) {
                JsonObject(emptyMap())
            } else {
                runCatching { aiToolJson.parseToJsonElement(text) as? JsonObject }.getOrNull()
                    ?: throw IllegalArgumentException("$key must be a JSON object or a JSON object string")
            }
        }
        else -> throw IllegalArgumentException("$key must be a JSON object or a JSON object string")
    }
}

internal fun JsonObject.int(key: String): Int? =
    (this[key] as? JsonPrimitive)?.contentOrNull?.toIntOrNull()

internal fun JsonObject.boolean(key: String): Boolean? {
    val value = string(key)?.lowercase() ?: return null
    return when (value) {
        "true", "1", "yes", "on" -> true
        "false", "0", "no", "off" -> false
        else -> null
    }
}

internal fun JsonObject.requiredString(key: String): String =
    string(key) ?: throw IllegalArgumentException("$key is required")

internal fun JsonObject.requiredBoolean(key: String): Boolean = boolean(key)
    ?: throw IllegalArgumentException(
        "$key must be true or false (accepted: true, false, 1, 0, yes, no, on, off)",
    )

internal fun JsonObject.requiredInt(key: String): Int = int(key)
    ?: throw IllegalArgumentException("$key is required and must be an integer")

/**
 * 读取字符串数组。
 *
 * 数组里的元素要么是字符串，要么是带 label/text/value 之一的对象。以前认不出的元素
 * 被 [mapNotNull] 静默丢掉，模型传错结构时会「什么都没做但返回成功」；现在直接抛错。
 */
internal fun JsonObject.stringList(key: String): List<String>? {
    val array = this[key] as? JsonArray ?: return null
    return array.map { element ->
        when (element) {
            is JsonPrimitive -> element.contentOrNull
            is JsonObject -> listOf("label", "text", "value")
                .firstNotNullOfOrNull { field ->
                    (element[field] as? JsonPrimitive)?.contentOrNull
                }
            else -> null
        } ?: throw IllegalArgumentException(
            "$key must be an array of strings, or of objects with a label, text or value field",
        )
    }
}
