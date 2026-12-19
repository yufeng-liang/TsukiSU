package com.sukisu.ultra.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 图片下载守卫的 scheme / 内网主机放行矩阵（纯逻辑，不发起真实网络请求）。 */
class AiImageUrlGuardTest {

    @Test
    fun allowsPublicHttpsAndHttpForMarkdown() {
        assertNotNull(
            AiImageUrlGuard.validate("https://example.com/a.png", AiImageUrlGuard.Policy.PUBLIC_MARKDOWN),
        )
        assertNotNull(
            AiImageUrlGuard.validate("http://example.com/a.png", AiImageUrlGuard.Policy.PUBLIC_MARKDOWN),
        )
    }

    @Test
    fun rejectsDangerousSchemes() {
        listOf(
            "javascript:alert(1)",
            "data:image/png;base64,AAAA",
            "file:///sdcard/a.png",
            "ftp://example.com/a.png",
            "content://media/external/a.png",
        ).forEach { url ->
            assertNull(AiImageUrlGuard.validate(url, AiImageUrlGuard.Policy.PUBLIC_MARKDOWN))
        }
    }

    @Test
    fun rejectsPrivateLoopbackAndMetadataHosts() {
        listOf(
            "http://127.0.0.1/a.png",
            "http://localhost/a.png",
            "http://10.0.0.1/a.png",
            "http://172.20.1.1/a.png",
            "http://192.168.1.1/a.png",
            "http://169.254.169.254/latest/meta-data",
            "http://[::1]/a.png",
            "http://metadata.google.internal/computeMetadata/v1/",
        ).forEach { url ->
            assertNull(AiImageUrlGuard.validate(url, AiImageUrlGuard.Policy.PUBLIC_MARKDOWN))
        }
    }

    @Test
    fun generationPolicyFollowsProviderEndpointScheme() {
        val httpsEndpoint = "https://api.example.com/v1"
        assertNotNull(
            AiImageUrlGuard.validate(
                "https://cdn.example.com/a.png",
                AiImageUrlGuard.Policy.GENERATION,
                httpsEndpoint,
            ),
        )
        // provider 是 https 时不允许返回 http 图片地址。
        assertNull(
            AiImageUrlGuard.validate(
                "http://cdn.example.com/a.png",
                AiImageUrlGuard.Policy.GENERATION,
                httpsEndpoint,
            ),
        )
        // 公网 provider 不允许图片跳到内网 / 环回地址。
        assertNull(
            AiImageUrlGuard.validate(
                "http://127.0.0.1/a.png",
                AiImageUrlGuard.Policy.GENERATION,
                httpsEndpoint,
            ),
        )

        // provider 本身是明文 http 的内网地址时，允许其返回 http 内网图片地址（自建 LAN 场景）。
        val httpLanEndpoint = "http://192.168.1.20:8080/v1"
        assertNotNull(
            AiImageUrlGuard.validate(
                "http://192.168.1.20:8080/a.png",
                AiImageUrlGuard.Policy.GENERATION,
                httpLanEndpoint,
            ),
        )
    }

    @Test
    fun providerAllowsPrivateDetectsLanEndpoints() {
        assertTrue(AiImageUrlGuard.providerAllowsPrivate("http://192.168.1.20:8080"))
        assertTrue(AiImageUrlGuard.providerAllowsPrivate("http://127.0.0.1:8080"))
        assertFalse(AiImageUrlGuard.providerAllowsPrivate("https://api.example.com/v1"))
        assertFalse(AiImageUrlGuard.providerAllowsPrivate(null))
    }

    @Test
    fun mailtoIsAllowedByMarkdownLinkWhitelist() {
        assertTrue(isAllowedMarkdownLink("mailto:a@b.com"))
        assertTrue(isAllowedMarkdownLink("https://example.com/x"))
        assertFalse(isAllowedMarkdownLink("javascript:alert(1)"))
        assertFalse(isAllowedMarkdownLink("data:text/html,xx"))
        assertFalse(isAllowedMarkdownLink("file:///etc/passwd"))
        assertFalse(isAllowedMarkdownLink(""))
    }

    @Test
    fun base64DecodeLimitEstimatesBytes() {
        assertEquals(0, estimatedBase64ByteCount(""))
        assertEquals(3, estimatedBase64ByteCount("AAAA"))
        assertTrue(base64WithinDecodeLimit("AAAA"))
        val oversized = "A".repeat((MAX_BASE64_DECODED_BYTES * 4 / 3).toInt() + 10)
        assertFalse(base64WithinDecodeLimit(oversized))
    }
}
