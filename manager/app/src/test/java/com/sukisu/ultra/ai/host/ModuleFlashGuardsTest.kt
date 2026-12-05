package com.sukisu.ultra.ai.host

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 刷入链路纯逻辑的测试。
 *
 * 这些判定每一条都挡着一类真实事故：放行内网地址等于给模型一个打局域网的探测口、
 * 不验 zip 魔数会把 HTML 错误页当模块装进系统、模块 id 不校验就能把 ../ 拼进 rm -rf。
 */
class ModuleFlashGuardsTest {

    @Test
    fun onlyHttpAndHttpsAreAllowed() {
        assertTrue(ModuleFlashGuards.schemeAllowed("http"))
        assertTrue(ModuleFlashGuards.schemeAllowed("HTTPS"))
        for (scheme in listOf("file", "content", "ftp", "data", "", null)) {
            assertFalse("不该放行 $scheme", ModuleFlashGuards.schemeAllowed(scheme))
        }
    }

    @Test
    fun loopbackAndPrivateAddressesAreRejected() {
        val blocked = listOf(
            "localhost", "app.localhost", "printer.local",
            "127.0.0.1", "0.0.0.0", "10.1.2.3", "192.168.1.1", "172.16.0.1", "172.31.255.255",
            "169.254.169.254", "100.64.0.1", "100.127.255.255",
            "::1", "::", "fd00::1", "fe80::1", "[::1]", "",
        )
        for (host in blocked) assertTrue("该拦 $host", ModuleFlashGuards.privateHost(host))
        val allowed = listOf("8.8.8.8", "1.1.1.1", "example.com", "172.32.0.1", "100.63.0.1", "100.128.0.1")
        for (host in allowed) assertFalse("不该拦 $host", ModuleFlashGuards.privateHost(host))
    }

    @Test
    fun contentTypeMustProveItIsAZip() {
        assertTrue(ModuleFlashGuards.contentTypeAllowed("application/zip"))
        assertTrue(ModuleFlashGuards.contentTypeAllowed("application/zip; charset=binary"))
        assertTrue(ModuleFlashGuards.contentTypeAllowed("application/octet-stream"))
        // 缺失类型也算不通过：没有类型就没法证明它是模块包。
        for (type in listOf("text/html", "application/json", "", null)) {
            assertFalse("不该放行 $type", ModuleFlashGuards.contentTypeAllowed(type))
        }
    }

    @Test
    fun sizeLimitIsInclusiveOfOneAndExcludesUnknown() {
        // 未知体积一律判不通过：服务端不报 Content-Length 时以前是放行的，等于绕过了上限。
        assertFalse(ModuleFlashGuards.sizeAllowed(null))
        assertTrue(ModuleFlashGuards.sizeAllowed(1))
        assertTrue(ModuleFlashGuards.sizeAllowed(ModuleFlashGuards.MAX_MODULE_BYTES))
        assertFalse(ModuleFlashGuards.sizeAllowed(0))
        assertFalse(ModuleFlashGuards.sizeAllowed(-1))
        assertFalse(ModuleFlashGuards.sizeAllowed(ModuleFlashGuards.MAX_MODULE_BYTES + 1))
    }

    @Test
    fun zipMagicIsRequired() {
        assertTrue(ModuleFlashGuards.looksLikeZip(byteArrayOf(0x50, 0x4B, 0x03, 0x04)))
        assertTrue(ModuleFlashGuards.looksLikeZip(byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x14, 0x00)))
        // 空包（PK\u0005\u0006）放行：让它走到后面的结构检查，由「没有安装脚本」给出更准确的报错。
        assertTrue(ModuleFlashGuards.looksLikeZip(byteArrayOf(0x50, 0x4B, 0x05, 0x06)))
        // 纯 HTML、太短的响应都不是模块。
        assertFalse(ModuleFlashGuards.looksLikeZip("<html>".toByteArray()))
        assertFalse(ModuleFlashGuards.looksLikeZip(byteArrayOf(0x50, 0x4B)))
        assertFalse(ModuleFlashGuards.looksLikeZip(ByteArray(0)))
    }

    @Test
    fun moduleIdMustBeSafeForShellPaths() {
        for (id in listOf("demo", "ai_flash_test", "a.b-c_1", "A1")) {
            assertTrue("该放行 $id", ModuleFlashGuards.moduleIdSafe(id))
        }
        for (id in listOf("", "../etc", "a/b", "a b", "-lead", ".hidden", "x".repeat(65))) {
            assertFalse("该拦 $id", ModuleFlashGuards.moduleIdSafe(id))
        }
    }

    @Test
    fun cappedLogKeepsTheNewestLines() {
        val log = CappedLog(40)
        for (index in 1..20) log.append("line $index")
        val tail = log.tail()
        assertTrue(tail.endsWith("line 20"))
        assertTrue(tail.length <= 40)
        assertFalse(tail.contains("line 1\n"))
    }

    @Test
    fun cappedLogTrimsASingleHugeLine() {
        val log = CappedLog(10)
        log.append("x".repeat(100))
        assertEquals(10, log.tail().length)
    }
}
