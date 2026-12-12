package com.sukisu.ultra.ui.screen.settings.backup

import com.sukisu.ultra.R
import com.sukisu.ultra.data.backup.BackupKind
import com.sukisu.ultra.ui.util.ReasonText

/**
 * 点「恢复」之后要过哪几道闸。
 *
 * 以前这段判断写在 Composable 的点击 lambda 里：`Context`、`stringResource`、协程全都在同一个
 * 作用域里，能看不能测。把「哪几道闸」抽成纯函数之后，只勾分区 / 分区+模块混选 / 只勾设置类 /
 * 空选择这四种组合可以在 JVM 单测里钉住——这几条正是「弹错框」或「该弹没弹」的来源。
 */
internal enum class RestoreGate {
    /** 什么都没勾：直接返回，不弹任何东西。 */
    NOTHING,

    /** 只有分区快照：分区确认（含 KMI）一道就够，分区不参与恢复方式。 */
    PARTITION_ONLY,

    /** 只有非分区内容：只需选恢复方式。 */
    MODE_ONLY,

    /** 混选：先确认分区，再选恢复方式。 */
    PARTITION_THEN_MODE,
    ;

    /** 要不要弹分区确认（含 KMI 提醒）。 */
    val needsPartitionConfirm: Boolean
        get() = this == PARTITION_ONLY || this == PARTITION_THEN_MODE

    /** 要不要弹兼容/覆盖选择：任何非分区项都要问一次。 */
    val needsModeChoice: Boolean
        get() = this == MODE_ONLY || this == PARTITION_THEN_MODE
}

/** 按**已经去重**的勾选算该过哪几道闸。 */
internal fun restoreGateFor(chosen: List<BackupRow>): RestoreGate = when {
    chosen.isEmpty() -> RestoreGate.NOTHING
    chosen.none { it.kind != BackupKind.PARTITION } -> RestoreGate.PARTITION_ONLY
    chosen.none { it.kind == BackupKind.PARTITION } -> RestoreGate.MODE_ONLY
    else -> RestoreGate.PARTITION_THEN_MODE
}

/**
 * 「已恢复 X 项」后面那几句：跳过、删除（按类别）、丢弃、类型不符。
 *
 * 拆成纯函数是为了能断言「哪种组合该出哪一句」：这里出错的后果是**报数说谎**——用户看着
 * 「已恢复 1 项」却不知道本机最旧的一批聊天已经被删了。
 *
 * [removedByKind] 按类别分开是为了让用户分辨删了什么：一个把「仓库源 3 条 + 会话 2 条」加成的
 * 「删了 5 项」没人能判断要不要紧。[kindLabel] 由调用方注入——纯函数拿不到 `Context`，
 * 但测试里可以塞一个假标签。
 */
internal fun restoreCountLines(
    restored: Int,
    failed: Int,
    skipped: Int,
    removedByKind: List<Pair<BackupKind, Int>>,
    dropped: Int,
    typeMismatch: Int,
    kindLabel: (BackupKind) -> String,
): List<ReasonText> {
    // 基础句：先回答「这一趟到底成了几项」。
    // 「0 项恢复、N 项失败、还有几项跳过」单独一句：说成「0 项已恢复 · N 项失败」会让人以为
    // 跳过的那几项也失败了。
    val base = when {
        failed > 0 && restored == 0 && skipped > 0 ->
            ReasonText(R.string.backup_restore_partial_skipped, listOf(failed, skipped))
        failed > 0 && restored == 0 ->
            ReasonText(R.string.backup_restore_all_failed, listOf(failed))
        failed > 0 -> ReasonText(R.string.backup_restore_partial, listOf(restored, failed))
        // 一项都没成、也没有失败：说「已恢复 0 项」既绕口又像是出错了，
        // 直接说「没有改动任何东西」，后面再补「哪几项跳过了」。
        restored == 0 && (skipped > 0 || dropped > 0 || typeMismatch > 0) ->
            ReasonText(R.string.backup_restore_nothing_changed)
        else -> ReasonText(R.string.backup_restore_done, listOf(restored))
    }
    // 基础句已经说过「跳过」时不再重复：一种是被跳过本身触发的，另一种是「全失败 + 有跳过」那句
    // 已经带了跳过数。
    val skippedAlreadySaid = restored == 0 && skipped > 0
    val extra = buildList {
        if (skipped > 0 && !skippedAlreadySaid) {
            add(ReasonText(R.string.backup_restore_skipped, listOf(skipped)))
        }
        removedByKind.filter { it.second > 0 }.forEach { (kind, count) ->
            add(ReasonText(R.string.backup_restore_removed, listOf(count, kindLabel(kind))))
        }
        if (dropped > 0) add(ReasonText(R.string.backup_restore_dropped, listOf(dropped)))
        if (typeMismatch > 0) {
            add(ReasonText(R.string.backup_restore_type_mismatch, listOf(typeMismatch)))
        }
    }
    return listOf(base) + extra
}
