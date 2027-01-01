package com.sukisu.ultra.ai

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AiJsonRequestBodyTest {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val mediaType = "application/json; charset=utf-8".toMediaType()

    private fun RequestBody.bytes(): ByteArray {
        val buffer = Buffer()
        writeTo(buffer)
        return buffer.readByteArray()
    }

    @Test
    fun encodedBytesMatchLegacyToStringOutput() {
        val payload = buildJsonObject {
            put("model", "gpt-4o")
            put("stream", true)
            putJsonArray("messages") {
                add(buildJsonObject {
                    put("role", "user")
                    put("content", "中文 / emoji 😀 \"quoted\"\nline2\ttab\\slash")
                })
            }
            putJsonObject("extra") {
                put("nested", buildJsonArray {
                    add(buildJsonObject { put("k", "v") })
                    add(JsonPrimitive(1))
                    add(JsonPrimitive(1.5))
                })
                put("empty", "")
                put("slash", "</script>")
                put("base64", "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M/wHwAF/AJ5ZKq8WQAAAABJRU5ErkJggg==")
            }
        }
        val expected = payload.toString().toByteArray(Charsets.UTF_8)
        val body = payload.toJsonRequestBody(json, mediaType)
        val actual = body.bytes()
        assertTrue(expected.contentEquals(actual))
        assertEquals("application/json; charset=utf-8", body.contentType().toString())
    }

    @Test
    fun bodyCanBeReplayedForRetries() {
        val payload = buildJsonObject {
            putJsonArray("messages") {
                add(buildJsonObject {
                    put("role", "user")
                    put("content", "hello")
                })
            }
        }
        val body = payload.toJsonRequestBody(json, mediaType)
        val first = body.bytes()
        val second = body.bytes()
        assertEquals(payload.toString(), String(first, Charsets.UTF_8))
        assertTrue(first.contentEquals(second))
    }
}
