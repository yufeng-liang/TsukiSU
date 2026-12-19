package com.sukisu.ultra.ai

import java.net.InetAddress
import java.net.UnknownHostException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 网页抓取 / 搜索链路的 SSRF 守卫与错误脱敏回归测试。
 *
 * 纯 JVM、不发起真实外网请求：守卫在发起请求前就拦截 loopback / 私网 / 链路本地 /
 * 云元数据地址；错误信息对模型 / 用户屏蔽 API Key、查询串与内网细节。
 */
class AiWebSearchScrapeGuardTest {

    // ------------------------------------------------------------------ 守卫分类器

    @Test
    fun forbiddenHostnamesAreRejected() {
        val forbidden = listOf(
            "localhost",
            "service.localhost",
            "metadata.google.internal",
            "metadata.goog",
            "redis.internal",
            "printer.lan",
            "nas.home",
            "127.0.0.1",
            "10.0.0.1",
            "192.168.1.1",
            "172.20.0.1",
            "169.254.169.254",
            "::1",
        )
        forbidden.forEach { host ->
            assertTrue("expected forbidden: $host", AiWebUrlGuard.isForbiddenHostname(host))
        }
    }

    @Test
    fun publicHostnameAndPublicIpAreNotForbidden() {
        assertFalse(AiWebUrlGuard.isForbiddenHostname("example.com"))
        // 公网字面量 IP，不经过 DNS 即可判定。
        assertFalse(
            AiWebUrlGuard.isForbiddenAddress(InetAddress.getByName("93.184.216.34")),
        )
    }

    @Test
    fun forbiddenAddressesAreClassified() {
        val forbidden = listOf(
            "100.64.0.1",   // CGNAT 100.64.0.0/10
            "198.18.0.1",   // 基准测试网段 198.18.0.0/15
            "224.0.0.1",    // 组播
            "0.0.0.0",      // 0.0.0.0/8
            "169.254.169.254", // 链路本地 / 元数据地址
            "::1",
            "fc00::1",      // IPv6 唯一本地
            "fe80::1",      // IPv6 链路本地
        )
        forbidden.forEach { raw ->
            assertTrue(
                "expected forbidden address: $raw",
                AiWebUrlGuard.isForbiddenAddress(InetAddress.getByName(raw)),
            )
        }
    }

    // ---------------------------------------------------------- 入口 URL 校验（离线可达）

    @Test
    fun requireSafeUrlRejectsNonHttpSchemesAndMissingHost() {
        listOf(
            "file:///etc/passwd",
            "ftp://example.com/a",
            "javascript:alert(1)",
            "https:///path-without-host",
        ).forEach { url ->
            assertThrows(IllegalArgumentException::class.java) {
                AiWebUrlGuard.requireSafeUrl(url)
            }
        }
    }

    @Test
    fun requireSafeUrlRejectsLoopbackPrivateAndMetadataTargets() {
        listOf(
            "http://127.0.0.1:8080/admin",
            "http://10.0.0.5/internal",
            "http://192.168.1.1/",
            "http://169.254.169.254/latest/meta-data",
            "http://metadata.google.internal/computeMetadata/v1/",
            "http://[::1]/",
        ).forEach { url ->
            assertThrows(IllegalArgumentException::class.java) {
                AiWebUrlGuard.requireSafeUrl(url)
            }
        }
    }

    @Test
    fun resolveRedirectRejectsForbiddenTarget() {
        assertThrows(IllegalArgumentException::class.java) {
            AiWebUrlGuard.resolveRedirect("https://example.com/page", "http://127.0.0.1/")
        }
    }

    // --------------------------------------------------- 各服务商抓取前均被守卫拦截

    /** 实际存在的全部服务商：Firecrawl / AnySearch / Tavily / 元宝搜索。 */
    private val providers = AiSearchProvider.values()

    @Test
    fun everyProviderRejectsForbiddenScrapeTargetBeforeThirdPartyCall() = runBlocking {
        val forbiddenUrls = listOf(
            "http://127.0.0.1:8080/admin",
            "http://10.0.0.5/internal",
            "http://192.168.1.1/",
            "http://169.254.169.254/latest/meta-data",
            "http://metadata.google.internal/computeMetadata/v1/",
            "http://[::1]/",
        )
        providers.forEach { provider ->
            forbiddenUrls.forEach { url ->
                val outcome = AiWebSearch.fetchPage(url, provider, "", 1_000L)
                assertTrue(
                    "expected failure for ${provider.name} $url",
                    outcome is PageOutcome.Failure,
                )
                val message = (outcome as PageOutcome.Failure).message
                assertTrue(
                    "message should be an intranet/metadata rejection, was: $message",
                    message.startsWith("拒绝访问内网地址"),
                )
            }
        }
    }

    // --------------------------------------------------- 建连侧 Dns 复验（离线可达）

    @Test
    fun verifyingDnsRejectsForbiddenHostnames() {
        assertThrows(UnknownHostException::class.java) {
            AiWebVerifyingDns.lookup("localhost")
        }
        assertThrows(UnknownHostException::class.java) {
            AiWebVerifyingDns.lookup("metadata.google.internal")
        }
    }

    // --------------------------------------------------- 错误信息脱敏

    @Test
    fun genericErrorHidesApiKeyAndQueryString() {
        val withKey = Exception("request failed: apikey sk-abcd1234xyz").readableSearchError()
        assertEquals("网络请求失败", withKey)
        assertFalse(withKey.contains("sk-abcd1234xyz"))
        assertFalse(withKey.contains("apikey"))

        val withQuery = Exception("GET https://api.example.com/search?q=secret&token=xyz").readableSearchError()
        assertEquals("网络请求失败", withQuery)
        assertFalse(withQuery.contains("q=secret"))
        assertFalse(withQuery.contains("token=xyz"))
    }

    @Test
    fun ssrfGuardMessageIsPreservedForUser() {
        // 守卫抛出的地址提示是面向用户的安全文案，不被脱敏成通用失败。
        val message = IllegalArgumentException("拒绝访问内网地址：127.0.0.1").readableSearchError()
        assertEquals("拒绝访问内网地址：127.0.0.1", message)
    }

    // --------------------------------------------------- 本地入参校验（不触网）

    @Test
    fun emptyQueryIsRejectedWithoutNetwork() = runBlocking {
        val outcome = AiWebSearch.searchProvider("", AiSearchProvider.FIRECRAWL, "")
        assertTrue(outcome is ProviderOutcome.Failure)
        assertEquals("搜索关键词为空", (outcome as ProviderOutcome.Failure).message)
    }

    @Test
    fun providersRequiringKeyReportMissingKeyWithoutNetwork() = runBlocking {
        val tavily = AiWebSearch.searchProvider("test", AiSearchProvider.TAVILY, "")
        assertTrue(tavily is ProviderOutcome.Failure)
        assertEquals("Tavily 需要 API Key", (tavily as ProviderOutcome.Failure).message)

        val yuanbao = AiWebSearch.searchProvider("test", AiSearchProvider.YUANBAO, "")
        assertTrue(yuanbao is ProviderOutcome.Failure)
        assertEquals("元宝搜索 需要 API Key", (yuanbao as ProviderOutcome.Failure).message)
    }
}
