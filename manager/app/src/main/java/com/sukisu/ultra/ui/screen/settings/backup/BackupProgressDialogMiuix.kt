package com.sukisu.ultra.ui.screen.settings.backup

import com.sukisu.ultra.ui.component.miuix.MiuixAnimatedOverlayDialog

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.theme.miuixSuccessColor
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.Info
import top.yukonga.miuix.kmp.icon.symbol.Ok
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme
import com.sukisu.ultra.ui.component.miuix.LocalGlassBackdrop
import top.yukonga.miuix.kmp.glass.glassDialogSurface
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import com.sukisu.ultra.ui.component.miuix.GlassDialogButtonOrFallback
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import com.sukisu.ultra.ui.component.miuix.miuixGlassDialogSurface
import com.sukisu.ultra.ui.component.miuix.miuixGlassDialogMotion

/**
 * 备份进度与结果。
 *
 * 云端上传 boot 是几十秒到几分钟的事：只有一个不动的按钮，用户没法判断是在传还是卡住了。
 * 跑完之后结果也留在这里，而不是几秒就消失的 snackbar——哪一份失败、为什么，值得看清。
 */
@Composable
fun BackupProgressDialogMiuix(
    state: BackupUiState,
    onDismiss: () -> Unit,
    onCancel: () -> Unit,
) {
    var lastRun by remember { mutableStateOf(state.backupRun) }
    if (state.backupRun != null) lastRun = state.backupRun
    val run = lastRun ?: return
    MiuixAnimatedOverlayDialog(
        surface = miuixGlassDialogSurface(),
        motion = miuixGlassDialogMotion(),
        show = state.backupRun != null,
        // 还在跑的时候返回键不该把它关掉：关掉就再也看不到这次备份的进度和结果了。
        onDismissRequest = { if (run.done) onDismiss() },
        dismissEnabled = run.done,
        content = { dismiss, dismissAfter ->
            if (!run.done) {
                val navEventState = rememberNavigationEventState(NavigationEventInfo.None)
                NavigationBackHandler(
                    state = navEventState,
                    isBackEnabled = true,
                    onBackCompleted = { },
                )
            }
            Column(modifier = Modifier.fillMaxWidth()) {
                if (run.done) {
                    ResultBodyMiuix(run)
                } else {
                    ProgressBodyMiuix(run)
                }
                // 还在跑的时候给一条出路：窗口关不掉也停不下来，云端上传卡住时原来只能杀进程。
                // 跑着的时候【完成】是灰的，所以同色的两个按钮不会同时可点。
                if (!run.done) {
                    GlassDialogButtonOrFallback(
                        text = stringResource(R.string.cancel),
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                        onClick = onCancel,
                        role = GlassDialogButtonRole.Normal,
                    )
                }
                GlassDialogButtonOrFallback(
                    text = stringResource(R.string.backup_done),
                    enabled = run.done,
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    onClick = dismiss,
                    role = GlassDialogButtonRole.Primary,
                )
            }
        },
    )
}

@Composable
private fun ProgressBodyMiuix(run: BackupRunState) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.backup_progress_title),
            fontSize = 18.sp,
            fontWeight = FontWeight.Medium,
        )
        Text(
            text = stringResource(
                R.string.backup_progress_target,
                run.current,
                run.total,
                stringResource(BackupLabels.kind(run.kind)),
            ),
            style = MiuixTheme.textStyles.body2,
            modifier = Modifier.padding(top = 8.dp),
        )
        LinearProgressIndicator(
            // 打包阶段没有字节可报：null = 不确定进度，条会自己走，不会杵在 0 上
            // 加一句"0 B / 0 B"那样看着像卡死。
            progress = if (run.packing) null else run.fraction,
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
        )
        // 条只画得了当前这一步，所以两个阶段都列出来：哪一步在走、一共几步、这一步
        // 走了多少，一行说清。没到的那一步淡着，扫一眼就知道现在在哪。
        stageLines(run).forEach { stage ->
            Text(
                text = stage.text,
                style = MiuixTheme.textStyles.footnote1,
                color = if (stage.active) colorScheme.onSurface else colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

/**
 * 跑完之后的整块结果：状态头 + 按来源分组的卡片 + 失败卡片 + 释义。
 *
 * 以前这里只有「标题 + 一张贴边的表 + 平均速度」：一眼看过去是一堆同色小字，得逐行读到末尾
 * 才知道这一次到底成了几项、错在哪儿。现在把结论提到最上面（图标 + 一句话计数），
 * 明细按"本机 / 云端"各成一张卡，失败单独用误差色的卡，扫一眼就能分清主次。
 */
@Composable
private fun ResultBodyMiuix(run: BackupRunState) {
    val table = run.resultTable
    Column(modifier = Modifier.fillMaxWidth()) {
        ResultHeaderMiuix(run, table)
        // 明细可能很长（15 个模块 + 分区 + 各项设置 + 失败清单）：给它一个可滚动的上限，
        // 否则内容会把对话框顶出屏幕，底部的【完成】也跟着够不着。
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 380.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            if (table != null) {
                ResultCardsMiuix(table)
                table.note?.let { note ->
                    Text(
                        text = note,
                        style = MiuixTheme.textStyles.footnote1,
                        color = colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(top = 10.dp),
                    )
                }
            } else {
                // 取消时没有结果表，只剩引擎写的那句话；照样给它一个能读的层级。
                Text(
                    text = run.result.orEmpty(),
                    style = MiuixTheme.textStyles.body2,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
            // 跑完之后瞬时速度就没意义了，用户想知道的是"这一份到底传了多久、平均多快"。
            averageLine(run)?.let { average ->
                Text(
                    text = average,
                    style = MiuixTheme.textStyles.footnote1,
                    color = colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
    }
}

/** 顶部状态头：一枚带底色的状态图标 + 结论标题 + 一行计数。 */
@Composable
private fun ResultHeaderMiuix(run: BackupRunState, table: BackupResult?) {
    val failedRows = table?.rows?.count { it.tone == BackupRowTone.FAILED } ?: 0
    val orphanFailures = if (table != null && table.rows.isEmpty()) table.failures.size else 0
    val failed = failedRows + orphanFailures
    val cancelled = run.cancelled
    val success = !cancelled && failed == 0
    val accent = when {
        cancelled -> colorScheme.onSurfaceVariantSummary
        success -> miuixSuccessColor()
        else -> colorScheme.error
    }
    val title = when {
        cancelled -> stringResource(R.string.backup_result_title_cancelled)
        failed > 0 -> stringResource(R.string.backup_result_title_partial)
        else -> stringResource(R.string.backup_result_title)
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .background(accent.copy(alpha = 0.12f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = rememberSymbolPainter(
                    when {
                        cancelled -> MiuixIcons.Symbol.Info
                        success -> MiuixIcons.Symbol.Ok
                        else -> MiuixIcons.Symbol.Close1
                    },
                ),
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(22.dp),
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MiuixTheme.textStyles.title4,
                fontWeight = FontWeight.Medium,
            )
            // 取消时没有结果表，也就没有计数可写：这一行直接不占位。
            val summary = resultSummaryText(table)
            if (summary.isNotEmpty()) {
                Text(
                    text = summary,
                    style = MiuixTheme.textStyles.footnote1,
                    color = colorScheme.onSurfaceVariantSummary,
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
private fun ResultCardsMiuix(table: BackupResult) {
    val groups = resultGroups(table.rows)
    groups.forEachIndexed { index, rows ->
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = if (index == 0) 16.dp else 10.dp),
            cornerRadius = 16.dp,
            insideMargin = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
            colors = CardDefaults.defaultColors(color = colorScheme.surfaceContainer),
        ) {
            // 来源名居中、不带色点：原来那个点是主题色的绿，和下面的成功绿不是同一档。
            // 现在整张卡的绿只有一种——成功色；全是最新时退回次要色，有失败时用误差色。
            Text(
                text = stringResource(BackupLabels.origin(rows.first().origin)),
                style = MiuixTheme.textStyles.footnote1,
                fontWeight = FontWeight.Medium,
                color = groupToneColorMiuix(rows),
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            rows.forEachIndexed { rowIndex, row ->
                val toneColor = toneColorMiuix(row.tone)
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
                            style = MiuixTheme.textStyles.body2,
                        )
                        Text(
                            text = row.outcome,
                            style = MiuixTheme.textStyles.footnote1,
                            color = if (row.tone == BackupRowTone.UNCHANGED) colorScheme.onSurfaceVariantSummary else toneColor,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }
            }
        }
    }
    if (table.failures.isNotEmpty()) {
        FailureCardMiuix(table.failures)
    }
}

/** 一张来源卡的整卡成色：有失败用误差色，全是最新用次要色，其余都归到统一成功绿。 */
@Composable
private fun groupToneColorMiuix(rows: List<BackupResultRow>) = when {
    rows.any { it.tone == BackupRowTone.FAILED } -> colorScheme.error
    rows.all { it.tone == BackupRowTone.UNCHANGED } -> colorScheme.onSurfaceVariantSummary
    else -> miuixSuccessColor()
}

/**
 * 失败清单。
 *
 * 原因（HTTP 状态码、文件路径）比"结果"那一列宽得多，塞进表里会把列宽撑歪，
 * 所以整行宽度单独成卡，用误差色，和上面那几张"成了"的卡分开。
 */
@Composable
private fun FailureCardMiuix(failures: List<String>) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
        cornerRadius = 16.dp,
        insideMargin = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        colors = CardDefaults.defaultColors(
            color = colorScheme.errorContainer,
            contentColor = colorScheme.onErrorContainer,
        ),
    ) {
        Text(
            text = stringResource(R.string.backup_result_failed),
            style = MiuixTheme.textStyles.footnote1,
            fontWeight = FontWeight.Medium,
        )
        failures.forEach { line ->
            Text(
                text = line,
                style = MiuixTheme.textStyles.footnote1,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

@Composable
private fun toneColorMiuix(tone: BackupRowTone) = when (tone) {
    BackupRowTone.WRITTEN -> miuixSuccessColor()
    BackupRowTone.UNCHANGED -> colorScheme.onSurfaceVariantSummary
    BackupRowTone.FAILED -> colorScheme.error
}
