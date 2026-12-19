package com.sukisu.ultra.ai.local

import com.sukisu.ultra.ai.local.tools.CoolapkFormat
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method

/**
 * 酷安 HTTP 客户端的跳转白名单与脱敏口径。
 *
 * 纯 JVM 单测只覆盖不依赖 Android 上下文 / 真实网络的部分：
 * - API 跳转主机白名单（apex 与子域放行，仿冒域名拒绝）；
 * - 图片域名白名单与协议校验；
 * - http / 协议相对路径升级到 https 的口径；
 * - 入口拒绝绝对 URL / 协议相对路径；
 * - `maskSecret` 对空串、短串、长串与首尾空白的脱敏行为。
 *
 * 说明（未覆盖、原因见任务汇总）：跨主机跳转时 Cookie / X-App-Token 的实际剥离、同主机跳转
 * 保留请求头、API 3 跳 / 图片 4 跳上限与循环终止，都在 private `execute()` / `downloadImage()`
 * 的手写循环里；私有 `sharedClient` 不可注入、`BASE_URL` 固定、凭据与设备码依赖 Android 上下文，
 * 纯 JVM 单测无法起本地服务驱动这段循环，留给真机 / 集成验证。私有纯函数通过反射调用，与本仓库
 * 其它测试（ModuleContributionTest）的既有做法一致。
 */
class CoolapkHttpRedirectTest {

    private val client = CoolapkHttpClient()

    private fun privateMethod(name: String, vararg params: Class<*>): Method =
        CoolapkHttpClient::class.java.getDeclaredMethod(name, *params).apply { isAccessible = true }

    private fun invokePrivate(method: Method, vararg args: Any?): Any? = try {
        method.invoke(client, *args)
    } catch (e: InvocationTargetException) {
        throw e.targetException ?: e
    }

    // ------------------------------------------------------------ 脱敏

    @Test
    fun maskSecretBlankAndShortValues() {
        // 既有 CoolapkFormatFieldTest 覆盖空串、5 位、12 位；这里补空白、1 位与 6 位边界。
        assertEquals("空", CoolapkFormat.maskSecret(""))
        assertEquals("空", CoolapkFormat.maskSecret("   "))
        assertEquals("x***", CoolapkFormat.maskSecret("x"))
        assertEquals("a***", CoolapkFormat.maskSecret("ab"))
        // 长度 6 仍落在短串分支：只留首字符。
        assertEquals("1***", CoolapkFormat.maskSecret("123456"))
    }

    @Test
    fun maskSecretLongValuesKeepHeadAndTail() {
        // 长度 7 进入长串分支：留前 2 与末 2。
        assertEquals("12***67", CoolapkFormat.maskSecret("1234567"))
        assertEquals("ab***gh", CoolapkFormat.maskSecret("abcdefgh"))
        assertEquals("ab***yz", CoolapkFormat.maskSecret("abcdefghijklmnopqrstuvwxyz"))
    }

    @Test
    fun maskSecretTrimsSurroundingWhitespace() {
        // "secret" 长度 6 → 短串分支，只留首字符。
        assertEquals("s***", CoolapkFormat.maskSecret("  secret  "))
        // 7 字符去空白后进入长串分支。
        assertEquals("ab***fg", CoolapkFormat.maskSecret("  abcdefg  "))
    }

    // ------------------------------------------------------------ API 跳转主机白名单

    @Test
    fun apiHostWhitelistAcceptsApexAndSubdomains() {
        val method = privateMethod("isAllowedApiHost", String::class.java)
        listOf(
            "coolapk.com",
            "api.coolapk.com",
            "image.coolapk.com",
            "www.coolapk.com",
            // 大小写混排与首尾空白：归一化口径与图片域名白名单一致，都应放行。
            "COOLAPK.COM",
            "API.Coolapk.COM",
            "  api.coolapk.com  ",
        ).forEach { host ->
            assertTrue(host, invokePrivate(method, host) as Boolean)
        }
    }

    @Test
    fun apiHostWhitelistRejectsForeignAndLookalikeHosts() {
        val method = privateMethod("isAllowedApiHost", String::class.java)
        listOf(
            "evil.com",
            "coolapk.com.evil.com",
            "notcoolapk.com",
            "coolapk",
            "127.0.0.1",
        ).forEach { host ->
            assertFalse(host, invokePrivate(method, host) as Boolean)
        }
    }

    // ------------------------------------------------------------ scheme 升级

    @Test
    fun upgradeToHttpsNormalizesScheme() {
        val method = privateMethod("upgradeToHttps", String::class.java)
        assertEquals("https://example.com/a", invokePrivate(method, "http://example.com/a"))
        assertEquals("https://example.com/a", invokePrivate(method, "//example.com/a"))
        assertEquals("https://example.com/a", invokePrivate(method, "https://example.com/a"))
    }

    // ------------------------------------------------------------ 图片域名白名单

    @Test
    fun imageUrlWhitelistRejectsForeignHostsAndScheme() {
        val method = privateMethod("requireAllowedImageUrl", String::class.java)
        listOf(
            "https://evil.com/a.png",
            "https://127.0.0.1/a.png",
            "http://image.coolapk.com/a.png",
            "https://image.coolapk.com.evil.com/a.png",
            "not-a-url",
        ).forEach { url ->
            val error = assertThrows(CoolapkException::class.java) {
                invokePrivate(method, url)
            }
            assertEquals(CoolapkException.KIND_HTTP, error.kind)
        }
    }

    @Test
    fun imageUrlWhitelistAllowsListedHosts() {
        val method = privateMethod("requireAllowedImageUrl", String::class.java)
        listOf(
            "https://image.coolapk.com/a.png",
            "https://avatar.coolapk.com/b.jpg",
            "https://static.coolapk.com/c.webp",
            // 大写主机名同样按归一化后的白名单判定。
            "https://IMAGE.COOLAPK.COM/a.png",
        ).forEach { url -> invokePrivate(method, url) }
    }

    // ------------------------------------------------------------ 入口守卫（不发网络请求）

    @Test
    fun requestRejectsAbsoluteAndProtocolRelativePaths() = runBlocking {
        val absolute = assertThrows(CoolapkException::class.java) {
            runBlocking { client.request("GET", "http://127.0.0.1:8080/v6/feed") }
        }
        assertEquals(CoolapkException.KIND_CONFIG, absolute.kind)

        val protocolRelative = assertThrows(CoolapkException::class.java) {
            runBlocking { client.request("GET", "//api.coolapk.com/v6/feed") }
        }
        assertEquals(CoolapkException.KIND_CONFIG, protocolRelative.kind)
    }

    @Test
    fun downloadImageRejectsNonWhitelistHostBeforeNetwork() = runBlocking {
        val error = assertThrows(CoolapkException::class.java) {
            runBlocking { client.downloadImage("https://evil.com/a.png") }
        }
        assertEquals(CoolapkException.KIND_HTTP, error.kind)
    }
}
