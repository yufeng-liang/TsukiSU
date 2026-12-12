package com.sukisu.ultra.ui.screen.settings.backup

import com.sukisu.ultra.R
import com.sukisu.ultra.data.backup.BackupKind
import com.sukisu.ultra.data.backup.BackupOrigin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 恢复前那两道闸的判定，以及「已恢复 N 项」后面那几句。
 *
 * 这两段以前都写在 Composable 的点击 lambda 里，1335 个通过的用例一个都没覆盖到它们：
 * 说错话（报「删了 0 条」而磁盘上少了会话）或该弹没弹，测试都不会红。
 */
class RestoreGateTest {

    // ---------------------------------------------------------------- 闸门

    @Test
    fun `an empty selection asks nothing`() {
        assertEquals(RestoreGate.NOTHING, restoreGateFor(emptyList()))
    }

    @Test
    fun `partitions only need the partition confirmation`() {
        val gate = restoreGateFor(listOf(row("boot_a.zip", BackupKind.PARTITION)))

        assertEquals(RestoreGate.PARTITION_ONLY, gate)
        assertTrue(gate.needsPartitionConfirm)
        // 分区不参与兼容/覆盖：两种模式对它没有区别，多问一次只会让人以为有的选。
        assertFalse(gate.needsModeChoice)
    }

    @Test
    fun `settings and chats only need the mode choice`() {
        val gate = restoreGateFor(
            listOf(
                row("manager.json", BackupKind.APP_SETTINGS),
                row("ai_chat.json.gz", BackupKind.AI_CHAT),
            ),
        )

        assertEquals(RestoreGate.MODE_ONLY, gate)
        assertFalse(gate.needsPartitionConfirm)
        assertTrue(gate.needsModeChoice)
    }

    @Test
    fun `a mixed selection asks for both, partition first`() {
        val gate = restoreGateFor(
            listOf(
                row("boot_a.zip", BackupKind.PARTITION),
                row("module.zip", BackupKind.MODULE),
            ),
        )

        assertEquals(RestoreGate.PARTITION_THEN_MODE, gate)
        assertTrue(gate.needsPartitionConfirm)
        assertTrue(gate.needsModeChoice)
    }

    // ------------------------------------------------------------ 结果文案

    @Test
    fun `all skipped says nothing was changed, not zero restored`() {
        val lines = countLines(restored = 0, skipped = 2)

        // 一句说完：「没有改动任何东西」。再来一句「2 项跳过」是重复。
        assertEquals(listOf(R.string.backup_restore_nothing_changed), lines.map { it.resId })
    }

    @Test
    fun `a partial restore reports both numbers`() {
        val lines = countLines(restored = 3, failed = 2)

        assertEquals(R.string.backup_restore_partial, lines.first().resId)
        assertEquals(listOf<Any>(3, 2), lines.first().args)
    }

    @Test
    fun `nothing restored but something skipped is not "all failed"`() {
        // 「0 项已恢复 · 2 项失败」会被读成「跳过的两件也失败了」。
        val lines = countLines(restored = 0, failed = 2, skipped = 2)

        assertEquals(R.string.backup_restore_partial_skipped, lines.first().resId)
        assertEquals(listOf<Any>(2, 2), lines.first().args)
        // 跳过已经在第一句里说过了，不再单独来一句。
        assertEquals(1, lines.size)
    }

    @Test
    fun `all failed says none of them could be restored`() {
        val lines = countLines(restored = 0, failed = 3)

        assertEquals(R.string.backup_restore_all_failed, lines.first().resId)
        assertEquals(listOf<Any>(3), lines.first().args)
    }

    @Test
    fun `removed items are reported per kind so the user can tell what went away`() {
        // 「删了 5 项」看不出删的是仓库源还是聊天记录，而后者找不回来。
        val lines = restoreCountLines(
            restored = 1,
            failed = 0,
            skipped = 0,
            removedByKind = listOf(BackupKind.AI_CHAT to 2, BackupKind.REPO_CONFIG to 3),
            dropped = 0,
            typeMismatch = 0,
            kindLabel = { kind -> "label-${kind.name}" },
        )

        assertEquals(listOf(R.string.backup_restore_done, R.string.backup_restore_removed, R.string.backup_restore_removed), lines.map { it.resId })
        assertEquals(listOf<Any>(2, "label-AI_CHAT"), lines[1].args)
        assertEquals(listOf<Any>(3, "label-REPO_CONFIG"), lines[2].args)
    }

    @Test
    fun `dropped and type mismatches each get their own line`() {
        val lines = countLines(restored = 1, dropped = 4, typeMismatch = 5)

        assertEquals(
            listOf(
                R.string.backup_restore_done,
                R.string.backup_restore_dropped,
                R.string.backup_restore_type_mismatch,
            ),
            lines.map { it.resId },
        )
        assertEquals(listOf<Any>(4), lines[1].args)
        assertEquals(listOf<Any>(5), lines[2].args)
    }

    @Test
    fun `zero counts never add an extra sentence`() {
        val lines = countLines(restored = 2)

        assertEquals(1, lines.size)
        assertEquals(R.string.backup_restore_done, lines.first().resId)
    }

    // ----------------------------------------------------------------- 工具

    private fun countLines(
        restored: Int,
        failed: Int = 0,
        skipped: Int = 0,
        dropped: Int = 0,
        typeMismatch: Int = 0,
    ) = restoreCountLines(
        restored = restored,
        failed = failed,
        skipped = skipped,
        removedByKind = emptyList(),
        dropped = dropped,
        typeMismatch = typeMismatch,
        kindLabel = { kind -> kind.wireName },
    )

    private fun row(fileName: String, kind: BackupKind) = BackupRow(
        id = "$kind/$fileName",
        title = fileName,
        subtitle = "",
        fileName = fileName,
        origin = BackupOrigin.LOCAL,
        originLabel = "local",
        kind = kind,
        createdAt = "2026-01-01T00:00:00Z",
    )
}
