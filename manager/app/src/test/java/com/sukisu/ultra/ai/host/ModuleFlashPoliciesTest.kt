package com.sukisu.ultra.ai.host

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * 模块刷入链路里纯字符串工具的测试。
 *
 * shell 引号转义决定拼进 root 命令的参数会不会被拆成另一道命令；文件名清洗决定下载下来的
 * 归档会不会带路径穿越字符；缓存键决定同一模块不同版本会不会互相串缓存。都是真机上难复现、
 * 出事故代价很大的规则。
 */
class ModuleFlashPoliciesTest {

    // ------------------------------------------------------------ shell 引号

    @Test
    fun `plain path is wrapped in single quotes`() {
        assertEquals("'simple'", ModuleFlashManager.shellQuote("simple"))
        assertEquals("''", ModuleFlashManager.shellQuote(""))
    }

    @Test
    fun `embedded single quote is escaped the shell-safe way`() {
        // 单引号在 shell 里无法被普通转义，标准做法是闭合引号 + 反斜杠转义单引号 + 重新开引号。
        assertEquals("'a'\\''b'", ModuleFlashManager.shellQuote("a'b"))
        assertEquals("''\\''x'\\'''", ModuleFlashManager.shellQuote("'x'"))
    }

    // ------------------------------------------------------------ 文件名清洗

    @Test
    fun `plain name is kept`() {
        assertEquals("module.zip", ModuleFlashManager.sanitizeFileName("module.zip"))
    }

    @Test
    fun `only the last path segment survives`() {
        assertEquals("x.zip", ModuleFlashManager.sanitizeFileName("/data/adb/modules/x.zip"))
    }

    @Test
    fun `traversal and illegal characters are replaced with underscore`() {
        // 目录穿越段里的斜杠不能跟着进文件名，非法字符一律收窄成下划线。
        assertEquals("evil", ModuleFlashManager.sanitizeFileName("../evil"))
        assertEquals("a_b_c", ModuleFlashManager.sanitizeFileName("a b!c"))
    }

    @Test
    fun `blank name falls back to module zip`() {
        assertEquals("module.zip", ModuleFlashManager.sanitizeFileName(""))
        assertEquals("module.zip", ModuleFlashManager.sanitizeFileName("   "))
    }

    @Test
    fun `name is capped at eighty characters`() {
        assertEquals(80, ModuleFlashManager.sanitizeFileName("x".repeat(100)).length)
    }

    // ------------------------------------------------------------ 仓库缓存键

    @Test
    fun `cache key trims and lowercases both parts`() {
        assertEquals("boot|1.2", ModuleFlashManager.cacheKey(" Boot ", "1.2"))
    }

    @Test
    fun `null or blank version renders as empty segment`() {
        assertEquals("boot|", ModuleFlashManager.cacheKey("boot", null))
        assertEquals("boot|", ModuleFlashManager.cacheKey("boot", ""))
    }

    @Test
    fun `different version produces a different key`() {
        assertNotEquals(
            ModuleFlashManager.cacheKey("boot", "1.2"),
            ModuleFlashManager.cacheKey("boot", "1.3"),
        )
    }

    @Test
    fun `key is case insensitive on both sides`() {
        assertEquals(
            ModuleFlashManager.cacheKey("Boot", null),
            ModuleFlashManager.cacheKey("boot", null),
        )
    }
}
