package com.sukisu.ultra.ai.local.tools

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// 参数解析单测：核心是显式 null 不能被读成字符串 "null"（JsonNull 也是 JsonPrimitive）
class CoolapkArgsTest {

    private fun args(vararg pairs: Pair<String, JsonElement>): JsonObject = JsonObject(pairs.toMap())

    @Test
    fun explicitNullFallsBackToDefault() {
        val o = args(
            "page" to JsonNull,
            "keyword" to JsonNull,
            "strict" to JsonNull,
        )
        assertEquals(1, CoolapkArgs.int(o, "page", 1))
        assertEquals("默认词", CoolapkArgs.str(o, "keyword", "默认词"))
        assertTrue(CoolapkArgs.bool(o, "strict", true))
    }

    @Test
    fun missingKeyFallsBackToDefault() {
        val o = args()
        assertEquals(7, CoolapkArgs.int(o, "page", 7))
        assertEquals("", CoolapkArgs.str(o, "keyword", ""))
        assertFalse(CoolapkArgs.bool(o, "strict", false))
    }

    @Test
    fun nullIsNotParsedAsNullString() {
        val o = args("keyword" to JsonNull)
        // 旧实现会返回字符串 "null"，这里确保不再出现
        assertEquals("", CoolapkArgs.str(o, "keyword", ""))
    }

    @Test
    fun stringEncodedNumbersAreAccepted() {
        val o = args("page" to JsonPrimitive("3"), "ratio" to JsonPrimitive("2.9"))
        assertEquals(3, CoolapkArgs.int(o, "page", 1))
        assertEquals(2, CoolapkArgs.int(o, "ratio", 1))
    }

    @Test
    fun hugeAndInvalidNumbersFallBackInsteadOfSaturating() {
        // 1e20 旧实现 toInt() 饱和成 Int.MAX_VALUE，翻页 page+1 直接溢出成负数
        assertEquals(1, CoolapkArgs.int(args("page" to JsonPrimitive("1e20")), "page", 1))
        assertEquals(1, CoolapkArgs.int(args("page" to JsonPrimitive("99999999999")), "page", 1))
        assertEquals(1, CoolapkArgs.int(args("page" to JsonPrimitive("NaN")), "page", 1))
        assertEquals(1, CoolapkArgs.int(args("page" to JsonPrimitive("abc")), "page", 1))
        assertEquals(1, CoolapkArgs.int(args("page" to JsonPrimitive("")), "page", 1))
    }

    @Test
    fun negativeNumberIsKeptForCallerToClamp() {
        assertEquals(-3, CoolapkArgs.int(args("page" to JsonPrimitive(-3)), "page", 1))
    }

    @Test
    fun boolAcceptsCommonSpellings() {
        assertEquals(true, CoolapkArgs.bool(args("b" to JsonPrimitive("1")), "b", false))
        assertEquals(true, CoolapkArgs.bool(args("b" to JsonPrimitive("TRUE")), "b", false))
        assertEquals(false, CoolapkArgs.bool(args("b" to JsonPrimitive("0")), "b", true))
        assertEquals(true, CoolapkArgs.bool(args("b" to JsonPrimitive("未知")), "b", true))
    }

    @Test
    fun nonPrimitiveValuesFallBackToDefault() {
        val o = args(
            "keyword" to JsonObject(mapOf("a" to JsonPrimitive(1))),
            "strict" to JsonArray(emptyList()),
        )
        assertEquals("", CoolapkArgs.str(o, "keyword", ""))
        assertTrue(CoolapkArgs.bool(o, "strict", true))
    }
}