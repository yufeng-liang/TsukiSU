package com.sukisu.ultra.ui.screen.modulerepo

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CoolapkPostApiRenderTest {
    private fun feed(json: String): JsonObject = Json.parseToJsonElement(json) as JsonObject

    @Test
    fun rendersStructuredModelsInOrderWithEmojiCaptionAndLinkCard() {
        val rawModels = """
            [
              {"type":"text","message":"第一段[耶]，带换行\n第二行"},
              {"type":"image","url":"http://image.coolapk.com/feed/a.png","description":"▲ 图片说明一"},
              {"type":"shareUrl","title":"月虹个人分享页","subTitle":"","url":"https://yhyun.asia/","logo":""},
              {"type":"text","message":"看<a class=\"feed-link-url\" href=\"https://github.com/a/b\">查看链接</a>"},
              {"type":"image","url":"http://image.coolapk.com/feed/b.png","description":""}
            ]
        """.trimIndent()
        val feedObj = buildJsonObject {
            put("title", "测试标题")
            put("message", "旧文本")
            putJsonArray("picArr") {
                add("http://image.coolapk.com/feed/a.png")
                add("http://image.coolapk.com/feed/b.png")
            }
            put("message_raw_output", rawModels)
        }
        val fragment = CoolapkPostLoader.buildApiFragment(feedObj)
        val parsed = Jsoup.parseBodyFragment(fragment)

        assertEquals("测试标题", parsed.selectFirst(".cp-title")?.text())
        // 表情短码换成官方 v9 表情图，换行保留为 <br>
        val emoji = parsed.selectFirst("img.feed-emoji")
        assertTrue(emoji != null && emoji.attr("src") == "https://static.coolapk.com/emoticons/v9/coolapk_emotion_35_ye.png")
        assertTrue(fragment.contains("<br>"))
        // 图片按原始位置出现，并在图片容器内部带 description 图注；picArr 不重复追加
        assertEquals(2, parsed.select("img.message-image").size)
        val captions = parsed.select(".message-image-item .image-caption")
        assertEquals(1, captions.size)
        assertEquals("▲ 图片说明一", captions.first()?.text())
        assertEquals("▲ 图片说明一", extractCoolapkPostImages(fragment).first().caption)
        // shareUrl 渲染成卡片链接
        val card = parsed.selectFirst("a.cp-link-card")
        assertTrue(card != null && card.attr("href") == "https://yhyun.asia/" && card.text().contains("月虹个人分享页"))
        // 普通链接保留
        assertTrue(parsed.select("a").any { it.attr("href") == "https://github.com/a/b" })
        // 图片顺序没被挪到文末
        assertTrue(fragment.indexOf("a.png") < fragment.indexOf("yhyun.asia") && fragment.indexOf("yhyun.asia") < fragment.indexOf("b.png"))
    }

    @Test
    fun fallsBackToMessageAndPicArrWhenRawModelsMissing() {
        val feedObj = feed(
            """
            {
              "message_title":"旧帖",
              "message":"第一行[滑稽]\n\n第二行",
              "picArr":["http://image.coolapk.com/feed/old1.png","http://image.coolapk.com/feed/old2.png"]
            }
            """.trimIndent(),
        )
        val fragment = CoolapkPostLoader.buildApiFragment(feedObj)
        val parsed = Jsoup.parseBodyFragment(fragment)
        assertTrue(fragment.contains("<br>"))
        assertEquals(1, parsed.select("img.feed-emoji").size)
        assertEquals(2, parsed.select("img.message-image").size)
        assertEquals(0, parsed.select(".image-caption").size)
        assertFalse(parsed.text().contains("[滑稽]"))
        assertEquals("[滑稽]", parsed.selectFirst("img.feed-emoji")?.attr("alt"))
    }

    @Test
    fun rendersFullEmojiTableIncludingEmbeddedNiuniuAndAliases() {
        val feedObj = feed(
            """
            {
              "message_title":"表情测试",
              "message":"[耶][牛牛点赞][点赞][针不戳][yyds][滑稽][不存在的表情]"
            }
            """.trimIndent(),
        )
        val fragment = CoolapkPostLoader.buildApiFragment(feedObj)
        val parsed = Jsoup.parseBodyFragment(fragment)
        val emojis = parsed.select("img.feed-emoji")
        assertEquals(6, emojis.size)
        // 主表仍走酷安线上 v9 表情图
        assertEquals("https://static.coolapk.com/emoticons/v9/coolapk_emotion_35_ye.png", emojis.firstOrNull()?.attr("src"))
        // 补充官方表情与牛牛表情走内嵌 WebP
        assertTrue(emojis.any { it.attr("alt") == "[针不戳]" && it.attr("src").startsWith("data:image/webp;base64,") })
        assertTrue(emojis.any { it.attr("alt") == "[yyds]" && it.attr("src").startsWith("data:image/webp;base64,") })
        assertTrue(emojis.any { it.attr("alt") == "[牛牛点赞]" && it.attr("src").startsWith("data:image/webp;base64,") })
        // 本地别名「点赞」与「牛牛点赞」指向同一张图
        val niuniu = emojis.firstOrNull { it.attr("alt") == "[牛牛点赞]" }?.attr("src")
        assertEquals(niuniu, emojis.firstOrNull { it.attr("alt") == "[点赞]" }?.attr("src"))
        // 不存在的名字保持原文，不生成图片
        assertTrue(parsed.text().contains("[不存在的表情]"))
    }

    @Test
    fun rendersArticleCoverBeforeBodyAndKeepsItInGalleryOnce() {
        val feedObj = feed(
            """
            {
              "title":"图文封面测试",
              "feedType":"feedArticle",
              "message_cover":"http://image.coolapk.com/feed_cover/2026/1107/cover@1264x568.jpg",
              "picArr":[
                "http://image.coolapk.com/feed_cover/2026/1107/cover@1264x568.jpg",
                "http://image.coolapk.com/feed/body.png"
              ],
              "message_raw_output":[
                {"type":"text","message":"正文第一段"},
                {"type":"image","url":"http://image.coolapk.com/feed/body.png","description":""}
              ]
            }
            """.trimIndent(),
        )
        val fragment = CoolapkPostLoader.buildApiFragment(feedObj)
        val parsed = Jsoup.parseBodyFragment(fragment)
        val cover = parsed.selectFirst("img.message-image.cp-cover")
        assertTrue(cover != null)
        assertEquals("https://image.coolapk.com/feed_cover/2026/1107/cover@1264x568.jpg", cover?.attr("src"))
        assertTrue(fragment.indexOf("cover@1264x568.jpg") < fragment.indexOf("正文第一段"))
        // 封面与正文图片各出现一次，picArr 中的同地址封面不会被追加到末尾。
        assertEquals(2, parsed.select("img.message-image").size)
        val images = extractCoolapkPostImages(fragment)
        assertEquals(2, images.size)
        assertEquals("https://image.coolapk.com/feed_cover/2026/1107/cover@1264x568.jpg", images.first().url)
        assertEquals("https://image.coolapk.com/feed/body.png", images.last().url)
    }

    @Test
    fun usesLegacyTopModelAsCoverAndTitleFallback() {
        val feedObj = feed(
            """
            {
              "feedType":"feedArticle",
              "is_html_article":1,
              "message_raw_output":[
                {"type":"top","url":"http://image.coolapk.com/feed/legacy_cover.png","description":"旧版题图标题"},
                {"type":"text","message":"旧图文正文"},
                {"type":"image","url":"http://image.coolapk.com/feed/legacy_body.png","description":""},
                {"type":"bottom","message":"页尾占位不应出现"}
              ]
            }
            """.trimIndent(),
        )
        val fragment = CoolapkPostLoader.buildApiFragment(feedObj)
        val parsed = Jsoup.parseBodyFragment(fragment)

        assertEquals("旧版题图标题", parsed.selectFirst(".cp-title")?.text())
        val cover = parsed.selectFirst("img.message-image.cp-cover")
        assertEquals("https://image.coolapk.com/feed/legacy_cover.png", cover?.attr("src"))
        assertTrue(fragment.indexOf("legacy_cover.png") < fragment.indexOf("旧图文正文"))
        assertEquals(2, parsed.select("img.message-image").size)
        assertFalse(fragment.contains("页尾占位不应出现"))
        // top 只当封面/标题用，不再重复进正文；封面在相册里只出现一次。
        val images = extractCoolapkPostImages(fragment)
        assertEquals(listOf("https://image.coolapk.com/feed/legacy_cover.png", "https://image.coolapk.com/feed/legacy_body.png"), images.map { it.url })
    }

    @Test
    fun rejectsExternalDataImagesButKeepsEmbeddedEmoji() {
        val sanitized = CoolapkPostLoader.sanitizeArticle(
            Jsoup.parseBodyFragment(
                "<p>正文<img src=\"data:image/png;base64,AAAA\" alt=\"bad\"></p>",
                "https://www.coolapk.com/",
            ).body(),
        )
        assertFalse(sanitized.contains("data:image"))
        assertTrue(CoolapkEmoji.isEmbeddedSource(CoolapkEmoji.sourceFor("牛牛点赞")!!))
        assertFalse(CoolapkEmoji.isEmbeddedSource("data:image/png;base64,AAAA"))
        assertEquals(CoolapkEmoji.sourceFor("牛牛点赞"), CoolapkEmoji.sourceFor("点赞"))
        assertTrue(CoolapkEmoji.sourceFor("酷币1$")!!.startsWith("https://static.coolapk.com/emoticons/v9/"))
    }

    @Test
    fun keepsSubSupStrikeAndLinkCardsInsideParagraphsAfterSanitizing() {
        val sanitized = CoolapkPostLoader.sanitizeArticle(
            Jsoup.parseBodyFragment(
                "<p>公式 <sub>2</sub> 和 <sup>3</sup>，<strike>旧内容</strike>" +
                    "<a class=\"cp-link-card\" href=\"https://example.com/\"><strong>标题</strong><span>说明</span></a></p>",
                "https://www.coolapk.com/",
            ).body(),
        )
        assertTrue(sanitized.contains("<sub>2</sub>"))
        assertTrue(sanitized.contains("<sup>3</sup>"))
        assertTrue(sanitized.contains("<strike>旧内容</strike>"))
        assertTrue(sanitized.contains("class=\"cp-link-card\""))
    }
}