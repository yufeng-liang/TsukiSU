package com.sukisu.ultra.ai.local

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 协议层的行为约束。
 *
 * 这几条都是曾经真出过问题的地方：模型把 arguments 传成字符串导致工具按默认参数执行、
 * 通知收到 error 让客户端以为服务端坏了、参数类型错了却静默跑下去。
 */
class LocalMcpProtocolTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `字符串化的 arguments 会被解析成对象`() {
        val body = objectBody(
            """{"jsonrpc":"2.0","id":1,"method":"tools/call","params":{"name":"echo","arguments":"{\"message\":\"hi\"}"}}""".trimIndent()
        )
        val result = LocalMcpProtocol.handle(body, "test-session")
        assertEquals(200, result.status)
        val payload = json.parseToJsonElement(result.body!!).jsonObject
        // 解析成功时 echo 会原样回显 message，而不是「未提供 message 参数」
        val text = payload["result"]!!.jsonObject["content"]!!.jsonArray[0].jsonObject["text"]!!.jsonPrimitive.content
        assertTrue(text, text.contains("hi"))
        assertTrue(text, !text.contains("未提供 message 参数"))
    }

    @Test
    fun `arguments 不是对象时报参数错误`() {
        val body = objectBody(
            """{"jsonrpc":"2.0","id":2,"method":"tools/call","params":{"name":"echo","arguments":"not-json"}}""".trimIndent()
        )
        val result = LocalMcpProtocol.handle(body, "test-session")
        val payload = json.parseToJsonElement(result.body!!).jsonObject
        assertEquals(-32602, payload["error"]!!.jsonObject["code"]!!.jsonPrimitive.content.toInt())
    }

    @Test
    fun `通知不回响应体`() {
        val body = objectBody(
            """{"jsonrpc":"2.0","method":"notifications/whatever","params":{}}""".trimIndent()
        )
        val result = LocalMcpProtocol.handle(body, "test-session")
        assertEquals(202, result.status)
        assertNull(result.body)
    }

    @Test
    fun `未知方法回 method not found`() {
        val body = objectBody("""{"jsonrpc":"2.0","id":3,"method":"resources/list"}""".trimIndent())
        val result = LocalMcpProtocol.handle(body, "test-session")
        val payload = json.parseToJsonElement(result.body!!).jsonObject
        assertEquals(-32601, payload["error"]!!.jsonObject["code"]!!.jsonPrimitive.content.toInt())
        assertNotNull(payload["id"])
    }

    @Test
    fun `tools list 不为空`() {
        val body = objectBody("""{"jsonrpc":"2.0","id":4,"method":"tools/list"}""".trimIndent())
        val result = LocalMcpProtocol.handle(body, "test-session")
        val tools = json.parseToJsonElement(result.body!!).jsonObject["result"]!!.jsonObject["tools"]!!.jsonArray
        // 酷安工具懒加载成功与否都要至少有工具下发，否则模型会以为服务器是空的
        assertTrue("tools/list 为空", tools.isNotEmpty())
    }

    @Test
    fun `对象或数组类型的 id 判非法请求`() {
        listOf(
            """{"jsonrpc":"2.0","id":{"uid":1},"method":"ping"}""",
            """{"jsonrpc":"2.0","id":[1,2],"method":"ping"}""",
        ).forEach { body ->
            val result = LocalMcpProtocol.handle(body, "test-session")
            val payload = json.parseToJsonElement(result.body!!).jsonObject
            assertEquals(-32600, payload["error"]!!.jsonObject["code"]!!.jsonPrimitive.content.toInt())
            // 非法 id 不再原样回显，响应里回 null
            assertEquals(JsonNull, payload["id"])
        }
    }

    @Test
    fun `字符串与数字 id 原样回显`() {
        val stringId = LocalMcpProtocol.handle(
            """{"jsonrpc":"2.0","id":"abc-1","method":"ping"}""",
            "test-session",
        )
        assertEquals("abc-1", json.parseToJsonElement(stringId.body!!).jsonObject["id"]!!.jsonPrimitive.content)

        val numberId = LocalMcpProtocol.handle(
            """{"jsonrpc":"2.0","id":42,"method":"ping"}""",
            "test-session",
        )
        assertEquals(42, json.parseToJsonElement(numberId.body!!).jsonObject["id"]!!.jsonPrimitive.content.toInt())
    }

    private fun objectBody(raw: String): String = raw
}