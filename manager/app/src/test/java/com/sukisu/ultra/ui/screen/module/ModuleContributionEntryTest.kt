package com.sukisu.ultra.ui.screen.module

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 投稿入口那些"看不见但错了会出事"的边界。
 *
 * 这里测的全是纯 JVM 能跑的推导：[ModuleContributionEntry] 里 versionCode 的窄化、
 * zip 文件名的压平，以及收录状态缓存的键。真正要 root / 联网的部分留给真机。
 */
class ModuleContributionEntryTest {

    // ── versionCode 的范围（不再窄化成 Int）──────────────────────────────────

    @Test
    fun `a version code inside the contract range is kept as is`() {
        assertEquals(0L, ModuleContributionEntry.checkableVersionCode(0L))
        assertEquals(1L, ModuleContributionEntry.checkableVersionCode(1L))
        assertEquals(Int.MAX_VALUE.toLong(), ModuleContributionEntry.checkableVersionCode(Int.MAX_VALUE.toLong()))
        // 超过 Int.MAX_VALUE 的合法版本号也必须原样保留：contract 上界是 12 位。
        assertEquals(3_000_000_000L, ModuleContributionEntry.checkableVersionCode(3_000_000_000L))
        assertEquals(999_999_999_999L, ModuleContributionEntry.checkableVersionCode(999_999_999_999L))
    }

    @Test
    fun `an out of contract version code is never truncated`() {
        // 负数与超过 12 位的值不是合法 versionCode：当作查不了（静默），绝不截断。
        assertNull(ModuleContributionEntry.checkableVersionCode(-1L))
        assertNull(ModuleContributionEntry.checkableVersionCode(Int.MIN_VALUE.toLong()))
        assertNull(ModuleContributionEntry.checkableVersionCode(1_000_000_000_000L))
        assertNull(ModuleContributionEntry.checkableVersionCode(Long.MAX_VALUE))
    }

    @Test
    fun `two neighbouring huge version codes never collide`() {
        val a = ModuleContributionEntry.checkableVersionCode(Int.MAX_VALUE.toLong() + 1)
        val b = ModuleContributionEntry.checkableVersionCode(Int.MAX_VALUE.toLong() + 2)
        assertEquals(2_147_483_648L, a)
        assertEquals(2_147_483_649L, b)
        // 若改回 Int 窄化，a 与 b 会被截成两个错的 Int（或同一个），所以必须按 Long 保留。
        assertTrue(a != b)
    }

    // ── zip 文件名 ──────────────────────────────────────────────────────────

    @Test
    fun `a plain module id makes a readable zip name`() {
        assertEquals("my_module-12.zip", ModuleContributionEntry.zipNameFor("my_module", 12L))
    }

    @Test
    fun `a module id with a path separator is flattened`() {
        // id 里出现 `/` 会让 renameTo 静默失败，打出来的 zip 投稿不上去。
        val name = ModuleContributionEntry.zipNameFor("../../evil", 3L)
        assertFalse("压平后的名字不能含 '/': $name", name.contains("/"))
        assertTrue(name.endsWith("-3.zip"))
    }

    @Test
    fun `a blank module id still yields a usable name`() {
        // 空 id 必须有兜底名；`///` 这种压平成 `___` 后仍是可用的文件名，不强求兜底。
        assertTrue(ModuleContributionEntry.zipNameFor("", 1L).startsWith("module"))
        val slashes = ModuleContributionEntry.zipNameFor("///", 1L)
        assertTrue(slashes, slashes.isNotBlank())
        assertFalse("压平后的名字不能含 '/': $slashes", slashes.contains("/"))
    }
}
