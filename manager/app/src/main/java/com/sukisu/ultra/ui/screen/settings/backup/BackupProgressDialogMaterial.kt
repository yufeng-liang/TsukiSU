package com.sukisu.ultra.ui.screen.settings.backup

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.unit.dp
import com.sukisu.ultra.R
import com.sukisu.ultra.ai.api.UiSemanticColors
import com.sukisu.ultra.ui.util.BackupText

/**
 * 备份进度与结果。
 *
 * 云端上传 boot 是几十秒到几分钟的事：只有一个不动的按钮，用户没法判断是在传还是卡住了。
 * 跑完之后结果也留在这里，而不是几秒就消失的 snackbar——哪一份失败、为什么，值得看清。
 */
@Composable
fun BackupProgressDialogMaterial(
    state: BackupUiState,
    onDismiss: () -> Unit,
    onCancel: () -> Unit,
) {
    val run = state.backupRun ?: return
    AlertDialog(
        // 还在跑的时候点外面/返回键不该把它关掉：关掉就再也看不到这次备份的进度和结果了。
        onDismissRequest = { if (run.done) onDismiss() },
        properties = DialogProperties(
            dismissOnBackPress = run.done,
            dismissOnClickOutside = run.done,
        ),
        // 跑完之后标题由结果头自己承担（图标 + 结论 + 计数），再叠一个"备份结果"就成了两行标题。
        title = if (run.done) {
            null
        } else {
            { Text(stringResource(R.string.backup_progress_title)) }
        },
        text = {
            if (run.done) {
                ResultBodyMaterial(run)
            } else {
                ProgressBodyMaterial(run)
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, enabled = run.done) {
                Text(stringResource(R.string.backup_done))
            }
        },
        // 还在跑的时候给一条出路：窗口关不掉也停不下来，云端上传卡住时原来只能杀进程。
        dismissButton = if (run.done) {
            null
        } else {
            {
                TextButton(onClick = onCancel) {
                    Text(stringResource(R.string.cancel))
                }
            }
        },
    )
}

@Composable
private fun ProgressBodyMaterial(run: BackupRunState) {
    Column {
        Text(
            text = stringResource(
                R.string.backup_progress_target,
                run.current,
                run.total,
                stringResource(BackupLabels.kind(run.kind)),
            ),
            style = MaterialTheme.typography.bodyMedium,
        )
        // 打包阶段（源在打 zip / 读镜像）没有字节可报：画不确定进度。停在一个 0 的条
        // 上加一句"0 B / 0 B"就是用户看到的"点下去几秒没反应"。
        if (run.packing) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(top = 12.dp))
        } else {
            LinearProgressIndicator(
                progress = { run.fraction },
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            )
        }
        // 条只画得了当前这一步，所以两个阶段都列出来：哪一步在走、一共几步、这一步
        // 走了多少，一行说清。没到的那一步淡着，扫一眼就知道现在在哪。
        stageLines(run).forEach { stage ->
            Text(
                text = stage.text,
                style = MaterialTheme.typography.bodySmall,
                color = if (stage.active) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

/**
 * 跑完之后的整块结果：状态头 + 按来源分组的卡片 + 失败卡片 + 释义。
 *
 * 以前这里只有一张贴边的表，一眼看过去全是同色小字，得读到末尾才知道成了几项、错在哪儿。
 * 现在结论在最上面，明细各成一张卡，失败单独用误差色的卡。
 */
@Composable
private fun ResultBodyMaterial(run: BackupRunState) {
    val table = run.resultTable
    Column {
        ResultHeaderMaterial(run, table)
        // 明细可能很长（15 个模块 + 分区 + 各项设置 + 失败清单）：给它一个可滚动的上限，
        // 否则内容会把对话框顶出屏幕，底部的【完成】也跟着够不着。
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 340.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            if (table != null) {
                ResultCardsMaterial(table)
                table.note?.let { note ->
                    Text(
                        text = note,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 10.dp),
                    )
                }
            } else {
                Text(
                    text = run.result.orEmpty(),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
            // 跑完之后瞬时速度就没意义了，用户想知道的是"这一份到底传了多久、平均多快"。
            averageLine(run)?.let { average ->
                Text(
                    text = average,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
    }
}

/** 顶部状态头：一枚带底色的状态图标 + 结论标题 + 一行计数。 */
@Composable
private fun ResultHeaderMaterial(run: BackupRunState, table: BackupResult?) {
    val failedRows = table?.rows?.count { it.tone == BackupRowTone.FAILED } ?: 0
    val orphanFailures = if (table != null && table.rows.isEmpty()) table.failures.size else 0
    val failed = failedRows + orphanFailures
    val cancelled = run.cancelled
    val success = !cancelled && failed == 0
    val accent = when {
        cancelled -> MaterialTheme.colorScheme.onSurfaceVariant
        success -> materialSuccessColor()
        else -> MaterialTheme.colorScheme.error
    }
    val title = when {
        cancelled -> stringResource(R.string.backup_result_title_cancelled)
        failed > 0 -> stringResource(R.string.backup_result_title_partial)
        else -> stringResource(R.string.backup_result_title)
    }
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .background(accent.copy(alpha = 0.12f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = when {
                    cancelled -> Icons.Rounded.Info
                    success -> Icons.Rounded.CheckCircle
                    else -> Icons.Rounded.Close
                },
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(22.dp),
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Medium,
            )
            // 取消时没有结果表，也就没有计数可写：这一行直接不占位。
            val summary = resultSummaryText(table)
            if (summary.isNotEmpty()) {
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
    }
}

/**
 * 明细卡：一张卡一个来源（本机 / 云端），里面一行一个内容。
 *
 * 左侧小圆点表示这一行的成色：绿=写进去了、灰=已是最新、红=失败。右列仍然是结果短句，
 * 但跟着成色上色，纵向扫下来先看到红的那几行。
 */
@Composable
private fun ResultCardsMaterial(table: BackupResult) {
    val groups = resultGroups(table.rows)
    groups.forEachIndexed { index, rows ->
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = if (index == 0) 16.dp else 10.dp),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                // 来源名居中、不带色点：原来那个点是"主题色"的绿，和下面的成功绿不是同一档。
                // 现在整张卡的绿只有一种——成功色；全是最新时退回次要色，有失败时用误差色。
                Text(
                    text = stringResource(BackupLabels.origin(rows.first().origin)),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium,
                    color = groupToneColorMaterial(rows),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                rows.forEachIndexed { rowIndex, row ->
                    val toneColor = toneColorMaterial(row.tone)
                    // 一行一条竖向排：内容与结果各占一行。两列并排时"模块商店源配置"会被挤成
                    // "模块商店源配 / 置"，长一点的结果也会从中间断开，读起来像排错了版。
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = if (rowIndex == 0) 10.dp else 10.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Box(
                            modifier = Modifier
                                .padding(top = 6.dp)
                                .size(6.dp)
                                .background(toneColor, CircleShape),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(BackupLabels.kind(row.kind)),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Text(
                                text = row.outcome,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (row.tone == BackupRowTone.UNCHANGED) {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                } else {
                                    toneColor
                                },
                                modifier = Modifier.padding(top = 2.dp),
                            )
                        }
                    }
                }
            }
        }
    }
    if (table.failures.isNotEmpty()) {
        FailureCardMaterial(table.failures)
    }
}

/** 一张来源卡的整卡成色：有失败用误差色，全是最新用次要色，其余都归到统一成功绿。 */
@Composable
private fun groupToneColorMaterial(rows: List<BackupResultRow>): Color = when {
    rows.any { it.tone == BackupRowTone.FAILED } -> MaterialTheme.colorScheme.error
    rows.all { it.tone == BackupRowTone.UNCHANGED } -> MaterialTheme.colorScheme.onSurfaceVariant
    else -> materialSuccessColor()
}

/** 失败清单：整行宽度单独成卡，误差色，和上面那几张"成了"的卡分开。 */
@Composable
private fun FailureCardMaterial(failures: List<String>) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Text(
                text = stringResource(R.string.backup_result_failed),
                style = MaterialTheme.typography.labelLarge,
            )
            failures.forEach { line ->
                Text(
                    text = line,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
    }
}

/** Material 侧的成功色：和 Miuix 的 `miuixSuccessColor()` 同一对标量色，按当前底色明暗取。 */
@Composable
private fun materialSuccessColor(): Color =
    if (MaterialTheme.colorScheme.surface.luminance() < 0.5f) {
        UiSemanticColors.SuccessDark
    } else {
        UiSemanticColors.SuccessLight
    }

@Composable
private fun toneColorMaterial(tone: BackupRowTone): Color = when (tone) {
    BackupRowTone.WRITTEN -> materialSuccessColor()
    BackupRowTone.UNCHANGED -> MaterialTheme.colorScheme.onSurfaceVariant
    BackupRowTone.FAILED -> MaterialTheme.colorScheme.error
}

/**
 * 结果头下面那行计数：「已写入 2 项 · 无需重复 1 项」。
 *
 * 每一段只在计数大于 0 时出现：一次全是"已是最新"的备份不该写着"已写入 0 项"。
 * 表里一行都没有（异常兜底那种）时，按失败条数报——那是这一次唯一发生过的事。
 */
@Composable
internal fun resultSummaryText(table: BackupResult?): String {
    if (table == null) return ""
    if (table.rows.isEmpty()) {
        return if (table.failures.isEmpty()) {
            stringResource(R.string.backup_result_nothing)
        } else {
            stringResource(R.string.backup_result_count_failed, table.failures.size)
        }
    }
    val written = table.rows.count { it.tone == BackupRowTone.WRITTEN }
    val unchanged = table.rows.count { it.tone == BackupRowTone.UNCHANGED }
    val failed = table.rows.count { it.tone == BackupRowTone.FAILED }
    val parts = buildList {
        if (written > 0) add(stringResource(R.string.backup_result_count_written, written))
        if (unchanged > 0) add(stringResource(R.string.backup_result_count_unchanged, unchanged))
        if (failed > 0) add(stringResource(R.string.backup_result_count_failed, failed))
    }
    return parts.joinToString(BackupListFormatter.SEPARATOR)
}

/**
 * 一个目标要走的阶段数：打包（产出归档）→ 传输（写到目标）。
 *
 * 和引擎里能报出来的两段一一对应（[BackupSource.export] 的 `onPacking` 与存储写入的
 * `onProgress`）。引擎要是多出一段，这个数也要跟着改，否则"阶段 2/2"会说谎。
 */
private const val PROGRESS_STAGES = 2

/** 阶段表里的一行：[text] 形如"阶段 1/2 · 正在打包 3/10"，[active] 是正在走的那一步。 */
data class StageLine(val text: String, val active: Boolean)

/**
 * 两个阶段的当前状态。
 *
 * 进度条只能画一个阶段：上传到 45% 时用户看到的只是一根条，分不清这是在打包还是在传，
 * 更不知道后面还有几步。两行都写出来，当前那一行用正文色、没到的那一行用次要色。
 *
 * 传输阶段没有字节可报时（源里没有可备的东西，这次没东西可传）只写"正在传输"，
 * 不写"0 B / 0 B"——那是这一整轮改动要消掉的那句"看着像卡死"。
 */
@Composable
internal fun stageLines(run: BackupRunState): List<StageLine> {
    val separator = BackupListFormatter.SEPARATOR
    val packingState = if (run.packing) packingLine(run) else stringResource(R.string.backup_stage_done)
    val transferState = when {
        run.packing -> stringResource(R.string.backup_stage_waiting)
        run.totalBytes <= 0L -> stringResource(R.string.backup_stage_transferring)
        else -> stringResource(R.string.backup_stage_transferring) + separator + transferLine(run)
    }
    return listOf(
        StageLine(
            text = stringResource(R.string.backup_progress_stage_line, 1, PROGRESS_STAGES, packingState),
            active = run.packing,
        ),
        StageLine(
            text = stringResource(R.string.backup_progress_stage_line, 2, PROGRESS_STAGES, transferState),
            active = !run.packing,
        ),
    )
}

/**
 * 「写到哪一处 · 第几个文件 · 已传 / 总共 · 速度」。
 *
 * 开头那一处是**当前正在写**的来源：一次备份依次写本机和云端，字节数是跨来源累计的、不回头，
 * 所以位置得单独报出来——否则用户看不出本机已经写完、正在传云端（见 [TransferProgress.storage]）。
 *
 * 文件数那一段回答的是"还有几个模块没传"：一次备份 11 个模块，进度里只写"第 1/1 个目标"会让人
 * 以为那 1/1 说的是模块（就是被问到的那个）。还不知道文件数、或还没采到速度采样时，
 * 对应那段直接不写——"0 B/s"看着像卡住了。
 */
@Composable
internal fun transferLine(run: BackupRunState): String {
    val parts = buildList {
        // 后端 id 认不出来（旧记录、引擎侧的失败）时这段直接不写，不编一个位置出来。
        BackupText.storageLabelRes(run.storage)?.let { add(stringResource(it)) }
        if (run.fileCount > 0 && run.fileIndex > 0) {
            add(stringResource(R.string.backup_progress_files, run.fileIndex, run.fileCount))
        }
        add(BackupListFormatter.humanSize(run.sentBytes) + " / " + BackupListFormatter.humanSize(run.totalBytes))
        if (run.speedBytesPerSecond > 0L) {
            add(BackupListFormatter.humanSize(run.speedBytesPerSecond) + "/s")
        }
    }
    return parts.joinToString(BackupListFormatter.SEPARATOR)
}

/**
 * 打包阶段那一行。
 *
 * 这一段没有字节数可报（归档还在生成，总字节要到打包完才知道），所以报"第几个 / 共几个"。
 * 连条目数都还没有时（源刚被叫起来）说"正在准备"——总比"0 B / 0 B"强：后者看着像已经卡住了。
 */
@Composable
internal fun packingLine(run: BackupRunState): String =
    if (run.packedCount > 0) {
        stringResource(R.string.backup_progress_packing, run.packedIndex, run.packedCount)
    } else {
        stringResource(R.string.backup_progress_preparing)
    }

/**
 * 跑完之后那行平均速度（总字节 ÷ 这次目标的耗时）。
 *
 * 没推过东西时返回 null：一次全跳过的备份算出 0 B/s 只是噪音，而"没有可备份的镜像"那种情况
 * 连耗时都不代表传输。取消的那次也不报：只传了一半，除出来的数字是对的，读起来却像成绩。
 */
@Composable
internal fun averageLine(run: BackupRunState): String? =
    if (run.cancelled || run.averageBytesPerSecond <= 0L) {
        null
    } else {
        stringResource(
            R.string.backup_result_average_speed,
            BackupListFormatter.humanSize(run.averageBytesPerSecond),
        )
    }
