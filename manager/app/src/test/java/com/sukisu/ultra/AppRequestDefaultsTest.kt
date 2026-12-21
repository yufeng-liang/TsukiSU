package com.sukisu.ultra

import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppRequestDefaultsTest {

    @Test
    fun missingHeadersReceiveDefaults() {
        val request = Request.Builder()
            .url("https://example.com/")
            .build()
            .withDefaultHeaders("SukiSU/1234", "zh-CN")

        assertEquals("SukiSU/1234", request.header("User-Agent"))
        assertEquals("zh-CN", request.header("Accept-Language"))
    }

    @Test
    fun explicitHeadersAreNotOverridden() {
        val request = Request.Builder()
            .url("https://image.coolapk.com/feed/a.png")
            .header("user-agent", "Coolapk Mobile UA")
            .header("accept-language", "en-US")
            .build()
            .withDefaultHeaders("SukiSU/1234", "zh-CN")

        assertEquals("Coolapk Mobile UA", request.header("User-Agent"))
        assertEquals("en-US", request.header("Accept-Language"))
    }

    @Test
    fun eachHeaderIsFilledIndependently() {
        val onlyUa = Request.Builder()
            .url("https://example.com/")
            .header("User-Agent", "Custom UA")
            .build()
            .withDefaultHeaders("SukiSU/1234", "zh-CN")
        assertEquals("Custom UA", onlyUa.header("User-Agent"))
        assertEquals("zh-CN", onlyUa.header("Accept-Language"))

        val onlyLanguage = Request.Builder()
            .url("https://example.com/")
            .header("Accept-Language", "ja-JP")
            .build()
            .withDefaultHeaders("SukiSU/1234", "zh-CN")
        assertEquals("SukiSU/1234", onlyLanguage.header("User-Agent"))
        assertEquals("ja-JP", onlyLanguage.header("Accept-Language"))

        val none = Request.Builder()
            .url("https://example.com/")
            .build()
            .withDefaultHeaders("SukiSU/1234", "zh-CN")
        assertEquals("SukiSU/1234", none.header("User-Agent"))
        assertEquals("zh-CN", none.header("Accept-Language"))
        assertNull(Request.Builder().url("https://example.com/").build().header("User-Agent"))
    }
}