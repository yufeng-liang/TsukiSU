package com.sukisu.ultra.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 裸地址补协议的判定表。
 *
 * 这条分支直接决定 API Key 会不会以明文发出去，不能只靠人眼复查：
 * 「本机/局域网补 http、其余一律 https」的每一类都要有钉子。
 */
class AiSettingsEndpointTest {

    private fun assertHttp(vararg hosts: String) {
        hosts.forEach { host ->
            assertEquals("期望 $host 补 http", "http", AiSettings.defaultSchemeFor(host))
        }
    }

    private fun assertHttps(vararg hosts: String) {
        hosts.forEach { host ->
            assertEquals("期望 $host 补 https", "https", AiSettings.defaultSchemeFor(host))
        }
    }

    @Test
    fun loopbackAndShortHostnamesGetHttp() {
        assertHttp(
            "localhost",
            "localhost:11434",
            "127.0.0.1",
            "127.0.0.1:11434",
            "127.1.2.3",
            // 无点的短主机名：本地 Ollama / NAS 常见写法
            "ollama",
            "ollama:11434",
            "nas",
            "host",
        )
    }

    @Test
    fun privateAndLinkLocalRangesGetHttp() {
        assertHttp(
            "10.0.0.5:1234",
            "10.255.255.254",
            "172.16.0.1",
            "172.31.255.254:8080",
            "192.168.1.20:11434",
            "169.254.10.2",
        )
    }

    @Test
    fun cgnatRangeGetsHttp() {
        // RFC 6598 100.64.0.0/10：家庭/机房网络里常见的“内网”段
        assertHttp(
            "100.64.0.1",
            "100.64.0.10:11434",
            "100.127.255.254",
        )
        // 边界两侧都不在内网段里
        assertHttps(
            "100.63.255.255",
            "100.128.0.1",
        )
    }

    @Test
    fun internalSuffixesGetHttp() {
        assertHttp(
            "box.local",
            "NAS.local:5000",
            "router.lan",
            "home.home.arpa",
            "myhost.home.arpa:8080",
            "svc.internal",
            "intranet.intranet",
            "host.docker.internal",
            "gateway.docker.internal",
        )
    }

    @Test
    fun ipv6LocalPrefixesGetHttp() {
        assertHttp(
            "fe80::1",
            "[fe80::1]:11434",
            "fd12:3456:789a::1",
            "[fd12:3456:789a::1]:8080",
            "[::1]:11434",
            // IPv4-mapped 地址要按里面的 IPv4 判，不能因为带冒号就一律当公网
            "[::ffff:192.168.1.5]:11434",
        )
    }

    @Test
    fun shorthandIpv4AddressesAreRecognizedAsPrivateOrPublic() {
        // inet_aton 简写：32 位十进制 / 十六进制 / 八进制写法都要按解析出的地址判内网。
        assertHttp(
            "2130706433", // 127.0.0.1
            "0x7f000001", // 127.0.0.1
            "0177.0.0.1", // 127.0.0.1
        )
        // 32 位十进制公网写法（8.8.8.8）仍按公网走 https。
        assertHttps("134744072")
    }

    @Test
    fun publicEndpointsStayHttps() {
        assertHttps(
            "api.openai.com",
            "ollama.example.com:11434",
            "8.8.8.8",
            "1.1.1.1:443",
            // 172.32 / 100.63 / 100.128 都不在私有段内
            "172.32.0.1",
            // 公网 IPv6：带括号与不带括号都不能被当成“无点的短主机名”
            "2001:4860:4860::8888",
            "[2001:4860:4860::8888]:443",
        )
    }

    @Test
    fun explicitSchemeIsLeftAloneByHostParsing() {
        // hostOf 只关心主机；带协议的地址照样能判出内网/公网
        assertEquals("http", AiSettings.defaultSchemeFor("192.168.1.20"))
        assertEquals("https", AiSettings.defaultSchemeFor("api.deepseek.com"))
    }

    @Test
    fun httpAndHttpsEndpointsAreBothAllowed() {
        // 提供商 API 地址已放开 HTTP 限制：公网明文 http 也允许保存。
        assertTrue(AiSettings.isEndpointUrlAllowed("http://api.openai.com/v1"))
        assertTrue(AiSettings.isEndpointUrlAllowed("http://8.8.8.8/v1"))
        assertTrue(AiSettings.isEndpointUrlAllowed("https://api.openai.com/v1"))
        assertTrue(AiSettings.isEndpointUrlAllowed("http://127.0.0.1:11434"))
        assertTrue(AiSettings.isEndpointUrlAllowed("http://192.168.1.20:11434"))
        // 非 http(s) scheme 与无法解析的串同样非法。
        assertFalse(AiSettings.isEndpointUrlAllowed("ftp://example.com"))
        assertFalse(AiSettings.isEndpointUrlAllowed("not-a-url"))
    }

    @Test
    fun blankEndpointIsNotAllowed() {
        // 弹窗保存按钮要求 endpoint 非空且合法：空白 / 纯空白都不能落成一个空壳提供商。
        assertFalse(AiSettings.isEndpointUrlAllowed(""))
        assertFalse(AiSettings.isEndpointUrlAllowed("   "))
        assertFalse(AiSettings.isEndpointUrlAllowed("\t"))
    }
}