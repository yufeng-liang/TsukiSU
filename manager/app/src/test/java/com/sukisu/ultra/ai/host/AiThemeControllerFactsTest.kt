package com.sukisu.ultra.ai.host

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 主题外观键白名单的事实契约：optionsJson 清单、报错允许键与实际 set 接受分支共用同一份
 * [THEME_WRITEABLE_KEYS]。这里钉住「漏列的 9 个键」和「只读键不在可写清单里」两条回归。
 *
 * 纯 JVM：optionsJson 只拼 JSON，不读 SharedPreferences。
 */
class AiThemeControllerFactsTest {

    private val reportedMissingKeys = listOf(
        "top_bar_style", "top_bar_pill_fade", "home_layout", "home_status_alignment",
        "home_status_scale", "home_pill_scale", "home_status_width",
        "home_card_image_style", "home_card_image_without_background",
    )

    @Test
    fun writeableKeysIncludeTheNineReportedMissingOnes() {
        reportedMissingKeys.forEach { key ->
            assertTrue("白名单应包含 $key", THEME_WRITEABLE_KEYS.contains(key))
        }
    }

    @Test
    fun readOnlyHomeCardKeyIsNotWritable() {
        assertFalse("show_ai_home_card 是只读键，不应出现在可写清单",
            THEME_WRITEABLE_KEYS.contains("show_ai_home_card"))
    }

    @Test
    fun optionsJsonKeysMatchTheWriteableList() {
        val root = Json.parseToJsonElement(AiThemeController.optionsJson()) as JsonObject
        val keys = (root["keys"] as JsonArray).map { it.jsonPrimitive.content }
        assertEquals("optionsJson 的 keys 必须与白名单逐条一致", THEME_WRITEABLE_KEYS, keys)
    }

    @Test
    fun optionsJsonDoesNotExposeReadOnlyKey() {
        val root = Json.parseToJsonElement(AiThemeController.optionsJson()) as JsonObject
        val keys = (root["keys"] as JsonArray).map { it.jsonPrimitive.content }
        assertFalse(keys.contains("show_ai_home_card"))
    }
}
