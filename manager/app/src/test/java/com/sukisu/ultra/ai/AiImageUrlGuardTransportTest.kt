package com.sukisu.ultra.ai

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test

/**
 * 图片守卫的传输层行为（SSRF 收口）。
 *
 * 既有 [AiImageUrlGuardTest] 只覆盖 `validate()` 的纯逻辑放行矩阵；这里在只监听 127.0.0.1
 * 临时端口的本地 HttpServer 上验证运行时行为：
 * - 拦截器在建连前拒绝环回 / 私网 / 链路本地 / 元数据主机；
 * - 允许的本地生成图地址可以放行并读到响应体；
 * - 守卫客户端不自动跟进到内网 / 环回目标，内网响应体不会被取回；
 * - 同主机跳转在允许口径下可以跟随；
 * - DNS 复验：私网 / 环回 / 保留地址拒绝，公网地址放行；
 * - 第二跳跳到内网目标同样被守卫拒绝。
 *
 * 不发起任何外网请求：本地服务只绑 127.0.0.1，DNS 用例只解析字面量 IP，不做真实域名查询。
 */
class AiImageUrlGuardTransportTest {

    private val servers = mutableListOf<LocalServer>()

    private fun startServer(routes: Map<String, LocalServer.Route>): LocalServer {
        val server = LocalServer(routes)
        server.start()
        servers.add(server)
        return server
    }

    @After
    fun tearDown() {
        servers.forEach { it.stop() }
        servers.clear()
    }

    private fun guardedClient(
        policy: AiImageUrlGuard.Policy,
        endpoint: String?,
        allowPrivate: Boolean,
        followRedirects: Boolean,
    ): OkHttpClient = OkHttpClient.Builder()
        .dns(AiImageUrlGuard.verifyingDns(allowPrivate))
        // 与三处生产装配一致：注册为 network interceptor，每一跳（含 302 跟进后的请求）
        // 都会重新过 scheme + 主机名校验；application interceptor 看不到跟进跳，测不到这条路径。
        .addNetworkInterceptor(AiImageUrlGuard.redirectGuardInterceptor(policy, endpoint))
        .followRedirects(followRedirects)
        .build()

    // ------------------------------------------------------------ 本地服务

    private class LocalServer(private val routes: Map<String, Route>) {
        sealed class Route {
            data class Redirect(val location: String, val code: Int = 302) : Route()
            data class Body(val text: String) : Route()
        }

        private val server: HttpServer =
            HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val hits = ConcurrentHashMap<String, AtomicInteger>()

        val port: Int get() = (server.address as InetSocketAddress).port

        fun start() {
            server.createContext("/") { exchange ->
                val path = exchange.requestURI.path
                hits.computeIfAbsent(path) { AtomicInteger(0) }.incrementAndGet()
                when (val route = routes[path]) {
                    is Route.Redirect -> {
                        exchange.responseHeaders.add("Location", route.location)
                        exchange.sendResponseHeaders(route.code, -1)
                        exchange.responseBody.close()
                    }
                    is Route.Body -> {
                        val bytes = route.text.toByteArray(Charsets.UTF_8)
                        exchange.responseHeaders.add("Content-Type", "text/plain; charset=utf-8")
                        exchange.sendResponseHeaders(200, bytes.size.toLong())
                        exchange.responseBody.use { it.write(bytes) }
                    }
                    null -> {
                        exchange.sendResponseHeaders(404, -1)
                        exchange.responseBody.close()
                    }
                }
            }
            server.start()
        }

        fun stop() = server.stop(0)

        fun hitCount(path: String): Int = hits[path]?.get() ?: 0
    }

    // ------------------------------------------------------------ 拦截器：建连前拒绝

    @Test
    fun interceptorRejectsForbiddenTargetsBeforeNetwork() {
        val forbidden = listOf(
            "http://127.0.0.1/a.png",
            "http://localhost/a.png",
            "http://10.0.0.1/a.png",
            "http://172.20.1.1/a.png",
            "http://192.168.1.1/a.png",
            "http://169.254.169.254/latest/meta-data",
            "http://[::1]/a.png",
            "http://metadata.google.internal/computeMetadata/v1/",
        )
        val client = guardedClient(
            AiImageUrlGuard.Policy.PUBLIC_MARKDOWN, null,
            allowPrivate = false, followRedirects = false,
        )
        forbidden.forEach { url ->
            val request = Request.Builder().url(url).build()
            // 真实装配（verifyingDns + 网络层拦截器）下，禁止目标在建连前就被 DNS 复验拒绝
            // （UnknownHostException），或建连后、写出请求前被网络拦截器拒绝（IllegalStateException）；
            // 两者都保证不会向目标发出 HTTP 请求。
            val error = assertThrows(Exception::class.java) {
                client.newCall(request).execute().use { it.close() }
            }
            if (error is IllegalStateException) {
                assertTrue(
                    "message should mention the blocked image url, was: ${error.message}",
                    error.message?.contains("图片地址不被允许") == true,
                )
            }
        }
    }

    @Test
    fun networkInterceptorBlocksForbiddenRequestAfterConnectBeforeWrite() {
        val server = startServer(mapOf("/a.png" to LocalServer.Route.Body("MUST NOT BE REQUESTED")))
        // 放行建连（allowPrivate=true）单独验证网络层拦截器：连上后、写出 HTTP 请求前就被守卫拒绝，
        // 服务端收不到任何请求。
        val client = OkHttpClient.Builder()
            .dns(AiImageUrlGuard.verifyingDns(allowPrivate = true))
            .addNetworkInterceptor(
                AiImageUrlGuard.redirectGuardInterceptor(AiImageUrlGuard.Policy.PUBLIC_MARKDOWN, null),
            )
            .followRedirects(false)
            .build()
        val error = assertThrows(IllegalStateException::class.java) {
            client.newCall(Request.Builder().url("http://127.0.0.1:${server.port}/a.png").build())
                .execute().use { it.close() }
        }
        assertTrue(
            "message should mention the blocked image url, was: ${error.message}",
            error.message?.contains("图片地址不被允许") == true,
        )
        assertEquals(0, server.hitCount("/a.png"))
    }

    @Test
    fun generationHttpsProviderRejectsHttpAndPrivateTargets() {
        val endpoint = "https://api.example.com/v1"
        val server = startServer(mapOf("/a.png" to LocalServer.Route.Body("MUST NOT BE REQUESTED")))
        // provider 是 https 时，返回 http 图片地址不被允许：放行 DNS 建连以单独验证网络拦截器的 scheme 判定。
        val client = guardedClient(
            AiImageUrlGuard.Policy.GENERATION, endpoint,
            allowPrivate = true, followRedirects = false,
        )
        assertThrows(IllegalStateException::class.java) {
            client.newCall(Request.Builder().url("http://127.0.0.1:${server.port}/a.png").build())
                .execute().use { it.close() }
        }
        assertEquals(0, server.hitCount("/a.png"))
        // 公网 provider 不允许图片跳到内网 / 环回地址：真实装配下建连前就被 DNS 复验拒绝（或拦截器拒绝）。
        val strict = guardedClient(
            AiImageUrlGuard.Policy.GENERATION, endpoint,
            allowPrivate = false, followRedirects = false,
        )
        assertThrows(Exception::class.java) {
            strict.newCall(Request.Builder().url("http://127.0.0.1:${server.port}/a.png").build())
                .execute().use { it.close() }
        }
        assertEquals(0, server.hitCount("/a.png"))
    }

    // ------------------------------------------------------------ 本地跟随与跳转

    @Test
    fun interceptorPassesAllowedLocalGenerationTarget() {
        val two = startServer(mapOf("/two" to LocalServer.Route.Body("TWO")))
        val endpoint = "http://127.0.0.1:${two.port}/v1"
        val client = guardedClient(
            AiImageUrlGuard.Policy.GENERATION, endpoint,
            allowPrivate = true, followRedirects = false,
        )
        val request = Request.Builder().url("http://127.0.0.1:${two.port}/two").build()
        client.newCall(request).execute().use { response ->
            assertEquals(200, response.code)
            assertEquals("TWO", response.body?.string())
        }
    }

    @Test
    fun doesNotFollowRedirectToInternalSecret() {
        val secret = startServer(mapOf("/secret" to LocalServer.Route.Body("INTERNAL SECRET")))
        val start = startServer(
            mapOf(
                "/start" to LocalServer.Route.Redirect(
                    "http://127.0.0.1:${secret.port}/secret",
                ),
            ),
        )
        val endpoint = "http://127.0.0.1:${start.port}/v1"
        val client = guardedClient(
            AiImageUrlGuard.Policy.GENERATION, endpoint,
            allowPrivate = true, followRedirects = false,
        )
        val request = Request.Builder().url("http://127.0.0.1:${start.port}/start").build()
        client.newCall(request).execute().use { response ->
            assertEquals(302, response.code)
            assertEquals("http://127.0.0.1:${secret.port}/secret", response.header("Location"))
            assertFalse(
                "内网响应体不该被取回",
                response.body?.string().orEmpty().contains("INTERNAL SECRET"),
            )
        }
        // 内部目标一次都没被访问。
        assertEquals(0, secret.hitCount("/secret"))
    }

    @Test
    fun sameHostRedirectIsFollowedWhenAllowed() {
        val one = startServer(
            mapOf(
                "/one" to LocalServer.Route.Redirect("/two"),
                "/two" to LocalServer.Route.Body("TWO"),
            ),
        )
        val endpoint = "http://127.0.0.1:${one.port}/v1"
        val client = guardedClient(
            AiImageUrlGuard.Policy.GENERATION, endpoint,
            allowPrivate = true, followRedirects = true,
        )
        val request = Request.Builder().url("http://127.0.0.1:${one.port}/one").build()
        client.newCall(request).execute().use { response ->
            assertEquals(200, response.code)
            assertEquals("TWO", response.body?.string())
        }
        assertEquals(1, one.hitCount("/one"))
        assertEquals(1, one.hitCount("/two"))
    }

    @Test
    fun forbiddenRedirectHopIsRejectedByGuard() {
        val secret = startServer(mapOf("/secret" to LocalServer.Route.Body("INTERNAL SECRET")))
        // 公开策略下，环回 / 内网目标被守卫拒绝；放行 DNS 建连以验证网络拦截器在写出请求前就拒绝，
        // 内网秘密一次都不会被请求。
        val client = guardedClient(
            AiImageUrlGuard.Policy.PUBLIC_MARKDOWN, null,
            allowPrivate = true, followRedirects = false,
        )
        val hop = Request.Builder().url("http://127.0.0.1:${secret.port}/secret").build()
        val error = assertThrows(IllegalStateException::class.java) {
            client.newCall(hop).execute().use { it.close() }
        }
        assertTrue(
            "message should mention the blocked image url, was: ${error.message}",
            error.message?.contains("图片地址不被允许") == true,
        )
        assertEquals(0, secret.hitCount("/secret"))
    }

    // ------------------------------------------------------------ DNS 复验

    @Test
    fun verifyingDnsRejectsForbiddenHostnames() {
        val dns = AiImageUrlGuard.verifyingDns(allowPrivate = false)
        listOf(
            "localhost",
            "127.0.0.1",
            "metadata.google.internal",
            "metadata.goog",
        ).forEach { host ->
            assertThrows(UnknownHostException::class.java) { dns.lookup(host) }
        }
    }

    @Test
    fun verifyingDnsFiltersPrivateResolvedAddresses() {
        val dns = AiImageUrlGuard.verifyingDns(allowPrivate = false)
        listOf(
            // 私网 / 环回 / 链路本地 / CGNAT / 基准测试 / 组播
            "10.0.0.1",
            "172.20.1.1",
            "192.168.1.1",
            "169.254.169.254",
            "100.64.0.1",
            "198.18.0.1",
            "224.0.0.1",
            // IPv6 环回 / 唯一本地 / 链路本地 / 组播 / IPv4-mapped 私网
            "::1",
            "fd00::1",
            "fe80::1",
            "ff02::1",
            "::ffff:10.0.0.1",
        ).forEach { host ->
            assertThrows(UnknownHostException::class.java) { dns.lookup(host) }
        }
    }

    @Test
    fun verifyingDnsAllowsPublicResolvedAddresses() {
        val dns = AiImageUrlGuard.verifyingDns(allowPrivate = false)
        val v4 = dns.lookup("8.8.8.8")
        assertEquals(1, v4.size)
        assertEquals("8.8.8.8", v4.first().hostAddress)
        assertTrue(dns.lookup("1.1.1.1").isNotEmpty())
        assertTrue(dns.lookup("2001:4860:4860::8888").isNotEmpty())
    }

    @Test
    fun verifyingDnsAllowPrivateKeepsPrivateAddresses() {
        val dns = AiImageUrlGuard.verifyingDns(allowPrivate = true)
        assertEquals("10.0.0.1", dns.lookup("10.0.0.1").first().hostAddress)
        assertTrue(dns.lookup("fd00::1").isNotEmpty())
    }
}
