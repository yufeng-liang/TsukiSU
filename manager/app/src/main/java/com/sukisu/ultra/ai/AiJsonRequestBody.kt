package com.sukisu.ultra.ai

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.encodeToStream
import okhttp3.MediaType
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.Buffer

/**
 * 把 JSON 请求体直接流式写入 okio 分段缓冲，再交给 OkHttp 发送。
 *
 * 以前先 `payload.toString()` 得到完整字符串、再 `toRequestBody()` 拷成字节数组：
 * 长对话里带图片 base64 时，字符串、UTF-8 字节数组和 OkHttp 内部缓冲会同时存在，
 * 一次请求就是两三份完整拷贝，容易 OOM。这里用 `encodeToStream` 直接写 Buffer，
 * 不再生成中间字符串，分段缓冲也避免一次性申请大块连续内存。
 *
 * 对齐 rikkahub 的同名优化（提交 7b028a4）。输出的 JSON 字节与原先的
 * `JsonElement.toString()` 保持一致（见 AiJsonRequestBodyTest）。
 */
@OptIn(ExperimentalSerializationApi::class)
internal fun JsonElement.toJsonRequestBody(json: Json, mediaType: MediaType): RequestBody {
    val buffer = Buffer()
    buffer.outputStream().use { out ->
        json.encodeToStream(JsonElement.serializer(), this, out)
    }
    // snapshot() 不拷贝字节，只冻结当前内容；toRequestBody() 生成的 RequestBody 可重放。
    return buffer.snapshot().toRequestBody(mediaType)
}
