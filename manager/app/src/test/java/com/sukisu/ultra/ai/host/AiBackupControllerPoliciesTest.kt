package com.sukisu.ultra.ai.host

import com.sukisu.ultra.data.backup.BackupKind
import com.sukisu.ultra.data.backup.BackupOrigin
import com.sukisu.ultra.data.backup.RestoreMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 备份控制器里纯解析与格式化小工具的测试。
 *
 * 这些函数把模型传来的自由文本折成枚举、把不可信正文压成可控长度；解析落空时必须走保守默认，
 * 不能抛异常或返回一个中间态。真机上靠点按钮覆盖不到这些边界输入，这里逐条钉住。
 */
class AiBackupControllerPoliciesTest {

    // ------------------------------------------------------------ 恢复模式

    @Test
    fun `parseMode recognises both wire names case insensitively`() {
        assertEquals(RestoreMode.MERGE, AiBackupController.parseMode("merge"))
        assertEquals(RestoreMode.OVERWRITE, AiBackupController.parseMode("overwrite"))
        assertEquals(RestoreMode.OVERWRITE, AiBackupController.parseMode(" OVERWRITE "))
    }

    @Test
    fun `parseMode falls back to merge on unknown or blank input`() {
        // 认不出模式时走兼容口径：不会误删本机独有的内容。
        assertEquals(RestoreMode.MERGE, AiBackupController.parseMode(""))
        assertEquals(RestoreMode.MERGE, AiBackupController.parseMode("nonsense"))
    }

    // ------------------------------------------------------------ 来源解析

    @Test
    fun `parseOrigin accepts both names and aliases`() {
        assertEquals(BackupOrigin.LOCAL, AiBackupController.parseOrigin("local"))
        assertEquals(BackupOrigin.LOCAL, AiBackupController.parseOrigin("local-side"))
        assertEquals(BackupOrigin.LOCAL, AiBackupController.parseOrigin(" LOCAL "))
        assertEquals(BackupOrigin.CLOUD, AiBackupController.parseOrigin("cloud"))
        assertEquals(BackupOrigin.CLOUD, AiBackupController.parseOrigin("cloud-side"))
    }

    @Test
    fun `parseOrigin returns null for unknown or blank input`() {
        assertNull(AiBackupController.parseOrigin("elsewhere"))
        assertNull(AiBackupController.parseOrigin(""))
    }

    // ------------------------------------------------------------ 类别解析

    @Test
    fun `parseKind accepts English aliases`() {
        assertEquals(BackupKind.MODULE, AiBackupController.parseKind("module"))
        assertEquals(BackupKind.MODULE, AiBackupController.parseKind("module-archive"))
        assertEquals(BackupKind.PARTITION, AiBackupController.parseKind("partition"))
        assertEquals(BackupKind.REPO_CONFIG, AiBackupController.parseKind("repo"))
        assertEquals(BackupKind.REPO_CONFIG, AiBackupController.parseKind("repo-config"))
        assertEquals(BackupKind.REPO_CONFIG, AiBackupController.parseKind("repository-config"))
        assertEquals(BackupKind.APP_SETTINGS, AiBackupController.parseKind("settings"))
        assertEquals(BackupKind.APP_SETTINGS, AiBackupController.parseKind("app-settings"))
        assertEquals(BackupKind.APP_SETTINGS, AiBackupController.parseKind("manager-settings"))
        assertEquals(BackupKind.AI_SETTINGS, AiBackupController.parseKind("ai-settings"))
        assertEquals(BackupKind.AI_SETTINGS, AiBackupController.parseKind("ai_settings"))
        assertEquals(BackupKind.AI_SETTINGS, AiBackupController.parseKind("assistant-settings"))
        assertEquals(BackupKind.AI_CHAT, AiBackupController.parseKind("ai-chat"))
        assertEquals(BackupKind.AI_CHAT, AiBackupController.parseKind("ai_chat"))
        assertEquals(BackupKind.AI_CHAT, AiBackupController.parseKind("chat-history"))
    }

    @Test
    fun `parseKind falls back to wireName and rejects retired or unknown kinds`() {
        assertEquals(BackupKind.MODULE, AiBackupController.parseKind("MODULE"))
        // 退役的 boot 不在 LIVE_KINDS 里，不能被解析成可用类别。
        assertNull(AiBackupController.parseKind("boot"))
        assertNull(AiBackupController.parseKind(""))
        assertNull(AiBackupController.parseKind("nope"))
    }

    // ------------------------------------------------------------ 分区名归一

    @Test
    fun `basePartition strips the a b slot suffix`() {
        assertEquals("boot", AiBackupController.basePartition("boot_a"))
        assertEquals("boot", AiBackupController.basePartition("boot_b"))
        assertEquals("init_boot", AiBackupController.basePartition("init_boot_b"))
    }

    @Test
    fun `basePartition leaves plain names and two-char names alone`() {
        assertEquals("system", AiBackupController.basePartition("system"))
        // 长度不超过 2 时即便带后缀也不剥：避免把极小的正常名字误裁。
        assertEquals("_a", AiBackupController.basePartition("_a"))
        assertEquals("x", AiBackupController.basePartition("x_a"))
    }

    // ------------------------------------------------------------ 摘要与截断

    @Test
    fun `shortHash keeps the fixed prefix`() {
        val full = "a".repeat(64)
        assertEquals("a".repeat(12), AiBackupController.shortHash(full))
        assertEquals("", AiBackupController.shortHash(""))
    }

    @Test
    fun `clamp keeps short text verbatim`() {
        assertEquals("abc", AiBackupController.clamp("abc", 80))
    }

    @Test
    fun `clamp flattens control characters and collapses whitespace`() {
        assertEquals("a b c", AiBackupController.clamp("a\tb\nc", 80))
        assertEquals("a b", AiBackupController.clamp("a   b", 80))
    }

    @Test
    fun `clamp truncates long text with an ellipsis`() {
        val text = AiBackupController.clamp("x".repeat(100), 10)
        assertEquals(10 + 3, text.length)
        assertEquals("xxxxxxxxxx...", text)
    }

    @Test
    fun `clamp returns blank text as empty`() {
        assertEquals("", AiBackupController.clamp("   ", 80))
    }

    // ------------------------------------------------------------ 开关与时间

    @Test
    fun `onOff renders the boolean as a word`() {
        assertEquals("on", AiBackupController.onOff(true))
        assertEquals("off", AiBackupController.onOff(false))
    }

    @Test
    fun `formatEpoch reports unknown for non-positive timestamps`() {
        assertEquals("time unknown", AiBackupController.formatEpoch(0L))
        assertEquals("time unknown", AiBackupController.formatEpoch(-1L))
    }

    @Test
    fun `formatEpoch renders a positive timestamp instead of 1970`() {
        val text = AiBackupController.formatEpoch(1_700_000_000_000L)
        assertFalse("positive epoch 不该落到未知分支", text == "time unknown")
        // 具体年月日依赖运行时区与本地化，这里不钉死，只要求产出可读片段。
        assertFalse(text.isBlank())
    }
}
