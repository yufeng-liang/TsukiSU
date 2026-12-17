package com.sukisu.ultra.ui.screen.modulerepo

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 横幅私网门禁：IPv6 私网只按字面量判断，避免公网域名被前缀误拦。 */
class RepoUrlGateTest {

    @Test
    fun publicDomainsAreNotMistakenForIpv6PrivateLiterals() {
        assertFalse(isPrivateOrLoopbackHost("example.com"))
        assertFalse("fc2.com 不是 fc00::/7 字面量", isPrivateOrLoopbackHost("fc2.com"))
        assertFalse("fdic.gov 不是 fc00::/7 字面量", isPrivateOrLoopbackHost("fdic.gov"))
        assertFalse("fe80.example.com 不是 fe80::/10 字面量", isPrivateOrLoopbackHost("fe80.example.com"))
    }

    @Test
    fun loopbackAndPrivateLiteralsAreBlocked() {
        assertTrue(isPrivateOrLoopbackHost("127.0.0.1"))
        assertTrue(isPrivateOrLoopbackHost("192.168.1.2"))
        assertTrue(isPrivateOrLoopbackHost("[fd00::1]"))
        assertTrue(isPrivateOrLoopbackHost("[fe80::1]"))
        assertTrue(isPrivateOrLoopbackHost("fd00::1"))
        assertTrue(isPrivateOrLoopbackHost("fe80::1"))
        assertFalse(isPrivateOrLoopbackHost("2001:db8::1"))
    }
}