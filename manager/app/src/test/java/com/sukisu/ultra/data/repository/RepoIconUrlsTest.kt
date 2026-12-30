package com.sukisu.ultra.data.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RepoIconUrlsTest {

    // ── 注册表 v1 的站点根相对路径 ──────────────────────────────────────────

    @Test
    fun `registry icon path resolves against the site root`() {
        assertEquals(
            "https://modules.kernelsu.org/assets/2ed88922ec2dff12.png",
            RepoIconUrls.resolveRegistryPath("assets/2ed88922ec2dff12.png", "https://modules.kernelsu.org/"),
        )
    }

    @Test
    fun `registry icon path rejects traversal and non-relative shapes`() {
        val base = "https://modules.kernelsu.org/"
        assertNull(RepoIconUrls.resolveRegistryPath("../assets/a.png", base))
        assertNull(RepoIconUrls.resolveRegistryPath("assets/../secret.png", base))
        assertNull(RepoIconUrls.resolveRegistryPath("/assets/a.png", base))
        assertNull(RepoIconUrls.resolveRegistryPath("https://evil.example/a.png", base))
        assertNull(RepoIconUrls.resolveRegistryPath("assets/a.png", null))
        // 非 https 的注册表不给图标（同源校验要求 https）。
        assertNull(RepoIconUrls.resolveRegistryPath("assets/a.png", "http://modules.kernelsu.org/"))
    }

    // ── MMRL / 社区索引的相对与绝对地址 ───────────────────────────────────

    @Test
    fun `relative icon resolves inside the index origin`() {
        val index = "https://example.com/repo/json/modules.json"
        assertEquals(
            "https://example.com/repo/json/icons/a.png",
            RepoIconUrls.resolve("icons/a.png", index),
        )
        assertEquals(
            "https://example.com/icons/a.png",
            RepoIconUrls.resolve("/icons/a.png", index),
        )
        // 反引号包裹是索引里常见的写法，剥掉后照常解析。
        assertEquals(
            "https://example.com/repo/json/icons/a.png",
            RepoIconUrls.resolve("`icons/a.png`", index),
        )
    }

    @Test
    fun `relative icon rejects escapes and protocol relative addresses`() {
        val index = "https://example.com/repo/json/modules.json"
        assertNull(RepoIconUrls.resolve("../outside.png", index))
        assertNull(RepoIconUrls.resolve("icons/../../outside.png", index))
        assertNull(RepoIconUrls.resolve("icons/%2e%2e/%2e%2e/outside.png", index))
        assertNull(RepoIconUrls.resolve("//evil.example/a.png", index))
        assertNull(RepoIconUrls.resolve("\\\\evil\\a.png", index))
        assertNull(RepoIconUrls.resolve("a\n.png", index))
        assertNull(RepoIconUrls.resolve("a b.png", index))
        // 相对地址没有索引地址就没法判同源。
        assertNull(RepoIconUrls.resolve("icons/a.png", ""))
        // http 索引本身就不给图标。
        assertNull(RepoIconUrls.resolve("icons/a.png", "http://example.com/modules.json"))
    }

    @Test
    fun `absolute icon must be same origin or a whitelisted host`() {
        val index = "https://example.com/repo/json/modules.json"
        assertEquals(
            "https://example.com/cdn/a.png",
            RepoIconUrls.resolve("https://example.com/cdn/a.png", index),
        )
        assertEquals(
            "https://raw.githubusercontent.com/owner/repo/main/icon.png",
            RepoIconUrls.resolve("https://raw.githubusercontent.com/owner/repo/main/icon.png", index),
        )
        // 跨域且不在 GitHub 白名单：拒绝，避免把请求发给任意第三方。
        assertNull(RepoIconUrls.resolve("https://evil.example/a.png", index))
        assertNull(RepoIconUrls.resolve("http://raw.githubusercontent.com/owner/repo/icon.png", index))
        assertNull(RepoIconUrls.resolve("https://raw.githubusercontent.com/../evil.png", index))
    }

    @Test
    fun `absolute icon rejects unsafe schemes hosts and shapes`() {
        val index = "https://example.com/repo/json/modules.json"
        assertNull(RepoIconUrls.resolve("javascript:alert(1)", index))
        assertNull(RepoIconUrls.resolve("file:///etc/passwd", index))
        assertNull(RepoIconUrls.resolve("https://user@example.com/a.png", index))
        assertNull(RepoIconUrls.resolve("https://example.com:8443/a.png", index))
        assertNull(RepoIconUrls.resolve("https://127.0.0.1/a.png", index))
        assertNull(RepoIconUrls.resolve("https://192.168.1.2/a.png", index))
        assertNull(RepoIconUrls.resolve("https://localhost/a.png", index))
        assertNull(RepoIconUrls.resolve("https://example.com/a.png#frag", index))
        assertNull(RepoIconUrls.resolve("", index))
        assertNull(RepoIconUrls.resolve("a".repeat(3000), index))
    }

    // ── 请求前复核 ────────────────────────────────────────────────────────

    @Test
    fun `isAllowedIconUrl only accepts clean public https urls`() {
        assertTrue(RepoIconUrls.isAllowedIconUrl("https://modules.kernelsu.org/assets/a.svg"))
        assertTrue(RepoIconUrls.isAllowedIconUrl("https://raw.githubusercontent.com/o/r/main/a.png?v=2"))
        assertFalse(RepoIconUrls.isAllowedIconUrl("http://modules.kernelsu.org/assets/a.svg"))
        assertFalse(RepoIconUrls.isAllowedIconUrl("https://modules.kernelsu.org/assets/../a.svg"))
        assertFalse(RepoIconUrls.isAllowedIconUrl("https://modules.kernelsu.org/assets/a.svg#x"))
        assertFalse(RepoIconUrls.isAllowedIconUrl("https://modules.kernelsu.org:8443/assets/a.svg"))
        assertFalse(RepoIconUrls.isAllowedIconUrl("https://10.0.0.1/a.svg"))
        assertFalse(RepoIconUrls.isAllowedIconUrl("https://[::1]/a.svg"))
        assertFalse(RepoIconUrls.isAllowedIconUrl("mailto:a@b.c"))
        assertFalse(RepoIconUrls.isAllowedIconUrl("relative/a.svg"))
        assertFalse(RepoIconUrls.isAllowedIconUrl(""))
    }
}