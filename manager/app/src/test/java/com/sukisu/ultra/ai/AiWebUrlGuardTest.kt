package com.sukisu.ultra.ai

import java.net.InetAddress
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** 网页抓取 SSRF 防护的回归测试。 */
class AiWebUrlGuardTest {

    @Test
    fun rejectsNonHttpSchemes() {
        listOf("file:///etc/passwd", "ftp://example.com/a", "httpx://example.com/mcp").forEach { url ->
            assertThrows(IllegalArgumentException::class.java) {
                AiWebUrlGuard.requireSafeUrl(url)
            }
        }
    }

    @Test
    fun rejectsLoopbackAndPrivateTargets() {
        listOf(
            "http://localhost/mcp",
            "http://127.0.0.1/mcp",
            "http://[::1]/mcp",
            "http://10.0.0.1/mcp",
            "http://172.20.1.1/mcp",
            "http://192.168.1.1/mcp",
            "http://169.254.169.254/latest/meta-data",
            // 云元数据主机名按字面拦截，不依赖 DNS 解析结果。
            "http://metadata.google.internal/computeMetadata/v1/",
        ).forEach { url ->
            assertThrows(IllegalArgumentException::class.java) {
                AiWebUrlGuard.requireSafeUrl(url)
            }
        }
    }

    @Test
    fun rejectsNonDottedIpLiteralForms() {
        // 十进制 / 八进制 / 十六进制多写法的回环、私网地址同样要识别拦截（P3-4）。
        listOf(
            "http://2130706433/",            // 127.0.0.1 十进制
            "http://0x7f000001/",            // 127.0.0.1 十六进制
            "http://0177.0.0.1/",            // 127.0.0.1 八进制
            "http://167772160/",             // 10.0.0.1 十进制（单段）
            "http://2852039166/",            // 169.254.169.254 十进制（单段）
        ).forEach { url ->
            assertThrows(IllegalArgumentException::class.java) {
                AiWebUrlGuard.requireSafeUrl(url)
            }
        }
    }

    @Test
    fun classifiesPrivateAddresses() {
        assertTrue(AiWebUrlGuard.isForbiddenAddress(InetAddress.getByName("192.168.1.10")))
        assertTrue(AiWebUrlGuard.isForbiddenAddress(InetAddress.getByName("127.0.0.1")))
        assertTrue(AiWebUrlGuard.isForbiddenAddress(InetAddress.getByName("10.1.2.3")))
        assertTrue(AiWebUrlGuard.isForbiddenAddress(InetAddress.getByName("172.31.0.1")))
    }
}
