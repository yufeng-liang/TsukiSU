package com.sukisu.ultra.ui.screen.modulerepo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CoolapkImageHeadersTest {

    @Test
    fun coolapkImageHostsReceiveWebWorkerStyleHeaders() {
        listOf(
            "https://image.coolapk.com/feed/a.png",
            "http://static.coolapk.com/emoticons/a.png",
            "https://coolapk.com/a.jpg",
            "https://avatar.coolapk.com/data/a.jpg?t=1",
        ).forEach { url ->
            val headers = coolapkImageHeadersFor(url)
            assertTrue("$url 应带移动端 UA", headers["User-Agent"].orEmpty().contains("Mobile"))
            assertEquals("*/*", headers["Accept"])
            assertFalse("$url 不应带 Referer，避免 WAF 返回 567", headers.containsKey("Referer"))
        }
    }

    @Test
    fun thirdPartyOrMalformedUrlsGetNoCoolapkHeaders() {
        assertTrue(coolapkImageHeadersFor("https://example.com/a.png").isEmpty())
        assertTrue(coolapkImageHeadersFor("https://coolapk.com.evil.com/a.png").isEmpty())
        assertTrue(coolapkImageHeadersFor("not a url").isEmpty())
    }
}