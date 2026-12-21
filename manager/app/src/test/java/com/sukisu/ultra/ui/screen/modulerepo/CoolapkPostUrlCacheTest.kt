package com.sukisu.ultra.ui.screen.modulerepo

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** 来源链接解析：只认酷安主域/子域上的帖子地址，伪造域名、非数字 id 一律返回 null。 */
class CoolapkPostUrlTest {

    @Test
    fun parsesCoolapkFeedIds() {
        assertEquals("12345", coolapkFeedIdFromSource("https://www.coolapk.com/feed/12345"))
        assertEquals("678", coolapkFeedIdFromSource("https://coolapk.com/m/feed/678"))
        assertEquals("999", coolapkFeedIdFromSource("https://www.coolapk.com/feed/detail?id=999"))
        // host 大小写不敏感
        assertEquals("321", coolapkFeedIdFromSource("https://WWW.COOLAPK.COM/feed/321"))
        // 路径后面带查询串不影响提取帖子 id
        assertEquals("12345", coolapkFeedIdFromSource("https://www.coolapk.com/feed/12345?shareKey=xxx&s=yyy"))
    }

    @Test
    fun rejectsForgedOrInvalidUrls() {
        val invalid = listOf(
            "https://evilcoolapk.com/feed/123",
            "https://coolapk.com.evil.com/feed/123",
            "https://coolapk.com.evil.com/feed/detail?id=123",
            "https://evil.com/feed/123",
            "https://www.coolapk.com/feed/abc",
            "https://www.coolapk.com/feed/detail?id=abc",
            "",
            "hello world",
        )
        for (url in invalid) {
            assertNull("应拒绝: $url", coolapkFeedIdFromSource(url))
        }
    }
}

/** 6 小时磁盘缓存：读写回环、旧格式兼容、新鲜度边界、key 稳定性。 */
class CoolapkPostCacheTest {

    private lateinit var dir: File

    @Before
    fun setUp() {
        dir = Files.createTempDirectory("coolapk-post-cache").toFile()
    }

    @After
    fun tearDown() {
        dir.deleteRecursively()
    }

    @Test
    fun writeAndReadRoundtrip() {
        val now = 1_700_000_000_000L
        val html = "<p>正文片段\n第二行</p>"
        val key = CoolapkPostCache.keyFor("mod-1", "https://www.coolapk.com/feed/12345")
        val written = CoolapkPostCache.writeToDir(dir, key, html, now)
        assertEquals(now, written)

        val cached = requireNotNull(CoolapkPostCache.readFromDir(dir, key))
        val (readHtml, savedAt) = cached
        assertEquals(html, readHtml)
        assertEquals(now, savedAt)
    }

    @Test
    fun readsLegacyHtmlOnlyFile() {
        // 旧格式：整篇文件就是 html，没有时间戳行；读回时时间戳退回文件修改时间。
        val html = "<p>旧格式缓存正文，没有时间戳行</p>"
        val key = CoolapkPostCache.keyFor("mod-2", "https://coolapk.com/feed/678")
        File(dir, "$key.html").writeText(html, Charsets.UTF_8)

        val cached = requireNotNull(CoolapkPostCache.readFromDir(dir, key))
        val (readHtml, savedAt) = cached
        assertEquals(html, readHtml)
        assertTrue(savedAt > 0L)
    }

    @Test
    fun freshWithinSixHoursBoundary() {
        val now = 1_700_000_000_000L
        val ttl = 6L * 60L * 60L * 1000L
        // 0 小时：刚写入仍算新鲜
        assertTrue(CoolapkPostCache.isFresh(now, now))
        // 6 小时差 1 毫秒：仍新鲜
        assertTrue(CoolapkPostCache.isFresh(now - (ttl - 1), now))
        // 正好 6 小时：过期
        assertFalse(CoolapkPostCache.isFresh(now - ttl, now))
        // 没有时间戳（未抓到内容）：不新鲜
        assertFalse(CoolapkPostCache.isFresh(0L, now))
        assertFalse(CoolapkPostCache.isFresh(-1L, now))
    }

    @Test
    fun stableAndDistinctKey() {
        val k1 = CoolapkPostCache.keyFor("mod-1", "https://www.coolapk.com/feed/1")
        val k2 = CoolapkPostCache.keyFor("mod-1", "https://www.coolapk.com/feed/1")
        val k3 = CoolapkPostCache.keyFor("mod-2", "https://www.coolapk.com/feed/1")
        val k4 = CoolapkPostCache.keyFor("mod-1", "https://www.coolapk.com/feed/2")

        assertEquals(k1, k2)
        assertTrue(k1 != k3)
        assertTrue(k1 != k4)
        assertEquals(32, k1.length)
    }
}
