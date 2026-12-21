package com.sukisu.ultra.ui.screen.modulerepo

import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CoolapkPostCaptionTest {
    @Test
    fun convertsGrayCenteredParagraphBelowImageIntoCaption() {
        val html = """
            <div class="feed-article-message">
              <p style="font-size: 16px;color: #212121;margin: 10px 0;">正文第一段</p>
              <div class="message-image-item" style="width: 100%;margin: 10px 0;">
                <img class="message-image" src="//image.coolapk.com/feed/a.png.m.jpg" alt="">
              </div>
              <p style="color: #BDBDBD;font-size: 14px;text-align: center;margin-top: -12px;">▲ 真跑出来的：一句说明</p>
              <p style="color: #BDBDBD;font-size: 12px;line-height: 150%;">2026-11-01 10:20</p>
              <p style="font-size: 14px;color: #0f9d58;text-align: center;">绿色页脚</p>
            </div>
        """.trimIndent()
        val doc = Jsoup.parseBodyFragment(html, "https://www.coolapk.com/")
        val fragment = CoolapkPostLoader.sanitizeArticle(doc.body())

        assertTrue(fragment.contains("class=\"image-caption\""))
        assertTrue(fragment.contains("▲ 真跑出来的：一句说明"))
        // 图注应放在图片容器内部，和 alt 图注共用同一套样式与图集读取逻辑。
        val parsed = Jsoup.parseBodyFragment(fragment)
        val container = parsed.selectFirst(".message-image-item")!!
        assertEquals("▲ 真跑出来的：一句说明", container.selectFirst(".image-caption")?.text())
        // 日期段落和绿色居中页脚不能被误判成图注。
        val captions = parsed.select(".image-caption")
        assertEquals(1, captions.size)
        assertTrue(parsed.select("p").any { it.text() == "2026-11-01 10:20" })
        assertTrue(parsed.select("p").any { it.text() == "绿色页脚" })
        assertFalse(parsed.select("p").any { it.text().startsWith("▲") })

        val images = extractCoolapkPostImages(fragment)
        assertEquals(1, images.size)
        assertEquals("▲ 真跑出来的：一句说明", images.single().caption)
    }

    @Test
    fun apiStyleCaptionInsideImageContainerIsAlsoSupported() {
        val html = """
            <div class="feed-article-message">
              <div class="message-image-item">
                <img class="message-image" src="https://image.coolapk.com/feed/b.png.m.jpg" alt="">
                <p class="image-caption">▲ 说明</p>
              </div>
            </div>
        """.trimIndent()
        val doc = Jsoup.parseBodyFragment(html, "https://www.coolapk.com/")
        val fragment = CoolapkPostLoader.sanitizeArticle(doc.body())
        val parsed = Jsoup.parseBodyFragment(fragment)
        assertEquals(1, parsed.select(".message-image-item .image-caption").size)
        assertEquals("▲ 说明", parsed.selectFirst(".image-caption")?.text())
    }
}