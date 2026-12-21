package com.sukisu.ultra.ui.screen.modulerepo

import com.sukisu.ultra.ai.local.CoolapkCaptchaVerifyResult
import com.sukisu.ultra.ai.local.CoolapkException
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/** 帖子错误分类：底层异常 -> 页面错误码；API 强语义优先于网页路线记录的原因。 */
class CoolapkPostErrorReasonTest {

    @Test
    fun errorOfClassifiesKnownLoadExceptionIoAndOther() {
        assertEquals(
            CoolapkPostError.CAPTCHA,
            CoolapkPostLoader.errorOf(CoolapkPostLoadException(CoolapkPostError.CAPTCHA)),
        )
        assertEquals(CoolapkPostError.RISK, CoolapkPostLoader.errorOf(CoolapkPostLoadException(CoolapkPostError.RISK)))
        assertEquals(CoolapkPostError.NETWORK, CoolapkPostLoader.errorOf(IOException()))
        assertEquals(CoolapkPostError.UNAVAILABLE, CoolapkPostLoader.errorOf(RuntimeException("boom")))
    }

    @Test
    fun exceptionToReasonMapsKindToPostError() {
        val cases = mapOf(
            CoolapkException.KIND_CAPTCHA to CoolapkPostError.CAPTCHA,
            CoolapkException.KIND_RISK to CoolapkPostError.RISK,
            CoolapkException.KIND_AUTH_EXPIRED to CoolapkPostError.AUTH,
            CoolapkException.KIND_NETWORK to CoolapkPostError.NETWORK,
            CoolapkException.KIND_TRANSIENT to CoolapkPostError.NETWORK,
            CoolapkException.KIND_CONFIG to CoolapkPostError.UNAVAILABLE,
        )
        for ((kind, expected) in cases) {
            val e = CoolapkException("message", kind)
            assertEquals("kind=$kind", expected, CoolapkPostLoader.exceptionToReason(e))
        }
    }

    @Test
    fun mergeApiReasonPrefersStrongApiReasonOtherwiseFallsBackToWeb() {
        val strong = listOf(
            CoolapkPostError.CAPTCHA,
            CoolapkPostError.RISK,
            CoolapkPostError.AUTH,
            CoolapkPostError.REMOVED,
        )
        for (api in strong) {
            assertEquals(api, CoolapkPostLoader.mergeApiReason(api, CoolapkPostError.RISK))
            assertEquals(api, CoolapkPostLoader.mergeApiReason(api, CoolapkPostError.NETWORK))
        }
        // API 只是网络故障时，保留网页路线记录的更强原因（风控）
        assertEquals(CoolapkPostError.RISK, CoolapkPostLoader.mergeApiReason(CoolapkPostError.NETWORK, CoolapkPostError.RISK))
        // 网页路线没有记录原因时，退回 API 自身原因
        assertEquals(CoolapkPostError.NETWORK, CoolapkPostLoader.mergeApiReason(CoolapkPostError.NETWORK, null))
        assertEquals(CoolapkPostError.UNAVAILABLE, CoolapkPostLoader.mergeApiReason(CoolapkPostError.UNAVAILABLE, null))
    }

    @Test
    fun webErrorReasonClassifiesWebFetchFailure() {
        assertEquals(CoolapkPostError.RISK, CoolapkPostLoader.webErrorReason(CoolapkPostLoadException(CoolapkPostError.RISK)))
        assertEquals(CoolapkPostError.NETWORK, CoolapkPostLoader.webErrorReason(IOException()))
        assertEquals(CoolapkPostError.UNAVAILABLE, CoolapkPostLoader.webErrorReason(IllegalStateException("x")))
    }

    @Test
    fun mapVerifyFailureMapsVerifiedToNullAndOtherStatesByName() {
        assertNull(mapVerifyFailure(CoolapkCaptchaVerifyResult.VERIFIED))
        assertEquals(CoolapkPostVerifyFailure.NO_CHALLENGE, mapVerifyFailure(CoolapkCaptchaVerifyResult.NO_CHALLENGE))
        assertEquals(CoolapkPostVerifyFailure.NO_UI, mapVerifyFailure(CoolapkCaptchaVerifyResult.NO_UI))
        assertEquals(CoolapkPostVerifyFailure.DEVICE_UNAVAILABLE, mapVerifyFailure(CoolapkCaptchaVerifyResult.DEVICE_UNAVAILABLE))
        assertEquals(CoolapkPostVerifyFailure.CANCELLED, mapVerifyFailure(CoolapkCaptchaVerifyResult.CANCELLED))
    }
}

/** 正文白名单清洗：危险标签/内联事件/外部图片被移除，酷安图床图片保留并规范化地址。 */
class CoolapkPostSanitizeTest {

    private fun sanitize(html: String): String =
        CoolapkPostLoader.sanitizeArticle(
            Jsoup.parseBodyFragment(html, "https://www.coolapk.com/").body(),
        )

    @Test
    fun dropsDangerousTagsAndInlineHandlers() {
        val html = """
            <p>正文<script>alert(1)</script></p>
            <iframe src="https://evil.com/x.html"></iframe>
            <style>.x{color:red}</style>
            <form onsubmit="x()"><input></form>
            <svg><circle></circle></svg>
            <a href="javascript:alert(1)" onclick="x()">点这里</a>
        """.trimIndent()
        val out = sanitize(html)

        assertFalse(out.contains("<script", ignoreCase = true))
        assertFalse(out.contains("alert(1)"))
        assertFalse(out.contains("<iframe", ignoreCase = true))
        assertFalse(out.contains("<style", ignoreCase = true))
        assertFalse(out.contains("<form", ignoreCase = true))
        assertFalse(out.contains("<svg", ignoreCase = true))
        assertFalse(out.contains("onclick", ignoreCase = true))
        assertFalse(out.contains("onsubmit", ignoreCase = true))
        assertFalse(out.contains("javascript:"))
        // 文字内容保留，只是脚本/链接被拆掉
        assertTrue(out.contains("正文"))
        assertTrue(out.contains("点这里"))
    }

    @Test
    fun removesExternalImagesAndKeepsCoolapkImages() {
        val html = """
            <p>
              <img src="https://evil.com/x.png" onerror="x()">
              <img src="https://image.coolapk.com/a.png" onerror="x()" class="foo">
              <img src="http://image.coolapk.com/b.png">
              <img src="//image.coolapk.com/c.png">
            </p>
        """.trimIndent()
        val out = sanitize(html)
        val parsed = Jsoup.parseBodyFragment(out)

        assertFalse(out.contains("evil.com"))
        assertFalse(out.contains("onerror", ignoreCase = true))
        assertFalse(out.contains("foo"))

        val imgs = parsed.select("img.message-image")
        assertEquals(3, imgs.size)
        val keptA = imgs.firstOrNull { it.attr("src") == "https://image.coolapk.com/a.png" }
        assertTrue(keptA != null && keptA.attr("class") == "message-image")
        assertTrue(imgs.any { it.attr("src") == "https://image.coolapk.com/b.png" })
        assertTrue(imgs.any { it.attr("src") == "https://image.coolapk.com/c.png" })
        // http 与协议相对地址都被规范化成 https
        imgs.forEach { assertTrue(it.attr("src").startsWith("https://")) }
    }

    @Test
    fun keepsExternalHttpLinkWithNoopenerRel() {
        val out = sanitize("<p><a href=\"https://example.com/a\">example</a></p>")
        val link = Jsoup.parseBodyFragment(out).selectFirst("a")
        assertTrue(link != null && link.attr("href") == "https://example.com/a")
        assertTrue(link!!.attr("rel").contains("noopener"))
    }
}

/** API 片段拼装：未知短码转义不注入标签，超长段落截断，末尾配图有数量上限。 */
class CoolapkPostFragmentLimitTest {

    @Test
    fun unknownShortcodeIsEscapedWithoutInjection() {
        val feedObj = buildJsonObject {
            put("message", "前缀 [a&b\"c] 后缀")
        }
        val fragment = CoolapkPostLoader.buildApiFragment(feedObj)
        val parsed = Jsoup.parseBodyFragment(fragment)

        // 短码原样作为文字保留（实体被 Jsoup 解码回来）
        assertTrue(parsed.text().contains("[a&b\"c]"))
        assertFalse(fragment.contains("onerror", ignoreCase = true))
        assertFalse(fragment.contains("javascript:"))
        // & 与引号被转义，没有被当成标签/属性注入
        assertFalse(fragment.contains("<b"))
        assertFalse(fragment.contains("class=\"a&b"))
    }

    @Test
    fun oversizedMessageIsTruncatedToCharLimit() {
        val long = "字".repeat(150_000)
        val feedObj = buildJsonObject { put("message", long) }
        val fragment = CoolapkPostLoader.buildApiFragment(feedObj)
        val parsed = Jsoup.parseBodyFragment(fragment)

        assertTrue(fragment.length < 150_000)
        assertTrue(parsed.body().text().length <= 100_000)
    }

    @Test
    fun extraImagesAreCappedAtOneHundred() {
        val feedObj = buildJsonObject {
            putJsonArray("picArr") {
                repeat(101) { i -> add("https://image.coolapk.com/feed/$i.png") }
            }
        }
        val fragment = CoolapkPostLoader.buildApiFragment(feedObj)
        val parsed = Jsoup.parseBodyFragment(fragment)
        assertEquals(100, parsed.select("img.message-image").size)
    }
}
