package com.sukisu.ultra.ui.screen.home

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.util.module.LatestVersionInfo
import java.util.Locale

/**
 * 首页更新链路统一卡片高度：发现新版、下载、校验、安装都占同一高度，
 * 切换阶段时不会让下面的卡片跳动。
 */
internal val HomeUpdateCardHeight = 88.dp

/** 进度卡片右侧操作区宽度：两个 40dp 图标按钮 + 2dp 间距，百分比按该宽度居中。 */
internal val UpdateCardActionSlotWidth = 82.dp

/**
 * 卡片首行标题与右侧百分比共用同一行高对齐策略：
 * 不同字号/字体行高存在额外上下留白时，都贴行盒顶部对齐，不靠手调 dp 偏移。
 */
internal val UpdateCardTopAlignedLineHeight = LineHeightStyle(
    alignment = LineHeightStyle.Alignment.Top,
    trim = LineHeightStyle.Trim.None,
)

/** 「发现新版」卡片第二行：可增量时优先显示增量包大小，否则显示完整包大小；再接发布日期。 */
internal fun Context.updateFoundDetailText(info: LatestVersionInfo): String {
    val parts = ArrayList<String>(2)
    val patchSize = info.incrementalPatch?.patchSizeBytes?.takeIf { it > 0L }
    if (patchSize != null) {
        parts += getString(R.string.update_card_incremental_size, formatBytes(patchSize))
    } else if (info.assetSizeBytes > 0L) {
        parts += formatBytes(info.assetSizeBytes)
    }
    formatReleaseDate(info.publishedAt)?.let { parts += it }
    return parts.joinToString(" · ")
}

/** 取 GitHub `published_at` 的日期部分，例如 `2026-12-30T09:30:00Z` -> `2026-12-30`。 */
internal fun formatReleaseDate(publishedAt: String): String? {
    val date = publishedAt.trim().take(10)
    if (date.length != 10 || date[4] != '-' || date[7] != '-') return null
    if (date.filter { it != '-' }.any { !it.isDigit() }) return null
    return date
}

/** 更新进度卡标题：下载中带目标版本号；暂停态也保留版本号。 */
fun Context.updateProgressTitleText(progress: UpdateProgress): String = when (progress.stage) {
    UpdateStage.DOWNLOADING, UpdateStage.PAUSED -> {
        val version = progress.targetVersionCode
        val hasVersion = version > 0L
        val incremental = progress.isIncremental
        when {
            progress.stage == UpdateStage.PAUSED && incremental && hasVersion ->
                getString(R.string.update_progress_paused_patch, version)

            progress.stage == UpdateStage.PAUSED && incremental ->
                getString(R.string.update_progress_paused_patch_unknown)

            progress.stage == UpdateStage.PAUSED && hasVersion ->
                getString(R.string.update_progress_paused, version)

            progress.stage == UpdateStage.PAUSED ->
                getString(R.string.update_progress_paused_unknown)

            incremental && hasVersion ->
                getString(R.string.update_progress_downloading_manager_patch, version)

            incremental -> getString(R.string.update_progress_downloading_manager_patch_unknown)

            hasVersion -> getString(R.string.update_progress_downloading_manager, version)
            else -> getString(R.string.update_progress_downloading_manager_unknown)
        }
    }

    UpdateStage.VERIFYING -> if (progress.isIncremental) {
        getString(R.string.update_progress_verifying_patch)
    } else {
        getString(R.string.update_progress_verifying)
    }
    UpdateStage.INSTALLING -> getString(R.string.update_progress_installing)
    UpdateStage.COMPLETED -> getString(R.string.update_progress_completed)
    UpdateStage.AWAITING_USER -> getString(R.string.update_progress_awaiting_user)
    UpdateStage.FAILED -> getString(R.string.update_progress_failed)
}

/** 下载中给出「已下载 / 总量 · 速度」；暂停态给「已下载 / 总量 · 已暂停」；失败时退回错误文案。 */
fun Context.updateProgressDetailText(progress: UpdateProgress): String? = when (progress.stage) {
    UpdateStage.DOWNLOADING -> {
        val downloaded = formatBytes(progress.downloadedBytes)
        val speed = formatBytes(progress.bytesPerSecond)
        if (progress.percent != null && progress.totalBytes > 0L) {
            getString(
                R.string.update_progress_detail,
                downloaded,
                formatBytes(progress.totalBytes),
                speed,
            )
        } else {
            getString(R.string.update_progress_detail_unknown, downloaded, speed)
        }
    }

    UpdateStage.PAUSED -> {
        val downloaded = formatBytes(progress.downloadedBytes)
        if (progress.totalBytes > 0L) {
            getString(
                R.string.update_progress_paused_detail,
                downloaded,
                formatBytes(progress.totalBytes),
            )
        } else {
            downloaded
        }
    }

    UpdateStage.FAILED -> progress.error
    else -> null
}

/** 第二行副文案：下载/暂停时显示当前线路和自动切换次数。 */
fun Context.updateProgressChannelText(progress: UpdateProgress): String? {
    val label = progress.channelLabel.takeIf { it.isNotBlank() } ?: return null
    if (progress.stage != UpdateStage.DOWNLOADING && progress.stage != UpdateStage.PAUSED) return null
    return when {
        progress.isIncremental && progress.autoSwitched > 0 ->
            getString(R.string.update_progress_channel_patch_switched, label, progress.autoSwitched)

        progress.isIncremental -> getString(R.string.update_progress_channel_patch, label)
        progress.autoSwitched > 0 ->
            getString(R.string.update_progress_channel_switched, label, progress.autoSwitched)

        else -> getString(R.string.update_progress_channel, label)
    }
}

@Composable
fun updateProgressTitle(progress: UpdateProgress): String =
    LocalContext.current.updateProgressTitleText(progress)

@Composable
fun updateProgressDetail(progress: UpdateProgress): String? =
    LocalContext.current.updateProgressDetailText(progress)

@Composable
fun updateProgressChannelLine(progress: UpdateProgress): String? =
    LocalContext.current.updateProgressChannelText(progress)

fun formatBytes(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.ROOT, "%.0f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format(Locale.ROOT, "%.1f MB", mb)
    return String.format(Locale.ROOT, "%.2f GB", mb / 1024.0)
}