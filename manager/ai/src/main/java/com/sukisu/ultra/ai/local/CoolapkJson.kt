package com.sukisu.ultra.ai.local

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

/**
 * 酷安响应的 JSON 容错助手。
 *
 * 酷安接口有三类坑：数字经常以字符串返回；data 可能是 null 或整体缺失；
 * 风控响应形如 status 非 0 且 data 为 null，也可能整页是 HTML。
 * 因此取值全部走容错路径，不在解析层抛未捕获异常。
 */
internal object CoolapkJson {

    private val lenient = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    /** 解析 JSON；失败抛 CoolapkException(kind=parse)，由上层统一转成工具错误 */
    fun parse(text: String): JsonElement {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) {
            throw CoolapkException("响应解析失败：响应体为空", CoolapkException.KIND_PARSE)
        }
        return try {
            lenient.parseToJsonElement(trimmed)
        } catch (e: Exception) {
            throw CoolapkException("响应解析失败（" + e.javaClass.simpleName + "）", CoolapkException.KIND_PARSE)
        }
    }

    /**
     * 把响应文本当数组理解：顶层本身是数组时直接用；
     * 外层是对象时取 data 数组；其余情况返回空数组，绝不抛异常。
     */
    fun arrayOf(text: String): JsonArray {
        val root = runCatching { parse(text) }.getOrNull() ?: return JsonArray(emptyList())
        return asArray(root)
    }

    /** 任意元素转数组：数组原样返回，对象取 data 数组，其它返回空数组 */
    fun asArray(element: JsonElement?): JsonArray = when (element) {
        is JsonArray -> element
        is JsonObject -> element["data"] as? JsonArray ?: JsonArray(emptyList())
        else -> JsonArray(emptyList())
    }

    /** 取对象；不是 JsonObject 一律 null */
    fun obj(element: JsonElement?): JsonObject? = element as? JsonObject

    /** 取对象字段；字段缺失、JsonNull 或非标量时返回 null */
    fun str(o: JsonObject?, key: String): String? = text(o?.get(key))

    /** 取 Int；兼容 12 与 12.0 两种数字形态，也兼容数字字符串 */
    fun int(o: JsonObject?, key: String): Int? {
        val raw = text(o?.get(key)) ?: return null
        return raw.toIntOrNull() ?: raw.toDoubleOrNull()?.toInt()
    }

    fun long(o: JsonObject?, key: String): Long? {
        val raw = text(o?.get(key)) ?: return null
        return raw.toLongOrNull() ?: raw.toDoubleOrNull()?.toLong()
    }

    fun bool(o: JsonObject?, key: String): Boolean? {
        val primitive = o?.get(key) as? JsonPrimitive ?: return null
        if (primitive is JsonNull) return null
        return primitive.booleanOrNull
    }

    /** 取字段并当数组理解（data 里既有对象也有数组时都能吃下） */
    fun array(o: JsonObject?, key: String): JsonArray = asArray(o?.get(key))

    /** 取对象数组，非对象元素直接丢弃 */
    fun objArray(o: JsonObject?, key: String): List<JsonObject> =
        array(o, key).mapNotNull { it as? JsonObject }

    /** 标量统一成字符串：数字、布尔、字符串都返回内容；JsonNull 与容器返回 null */
    fun text(element: JsonElement?): String? {
        val primitive = element as? JsonPrimitive ?: return null
        if (primitive is JsonNull) return null
        return primitive.content
    }
}
