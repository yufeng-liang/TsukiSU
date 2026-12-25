package com.sukisu.ultra.ui.screen.settings.zygisknext

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.sukisu.ultra.R
import java.util.Locale

fun zygiskVersionLabel(version: String?): String? {
    val value = version?.trim().orEmpty()
    if (value.isEmpty()) return null
    return if (value.startsWith("v", ignoreCase = true)) value else "v$value"
}

@Composable
fun zygiskNextStatusSummary(state: com.sukisu.ultra.ui.viewmodel.ZygiskNextUiState): String {
    return when (state.stage) {
        ZygiskNextStage.Recommended -> {
            val release = state.release
            when {
                state.releaseLoading && release == null -> stringResource(R.string.zygisk_next_loading_release)
                state.downloadError -> stringResource(R.string.zygisk_next_download_failed)
                state.releaseError != null && release == null -> zygiskNextReleaseErrorText(state.releaseError)
                release != null -> {
                    val version = zygiskVersionLabel(release.version) ?: release.tag
                    val size = release.size?.takeIf { it > 0L }?.let { bytes ->
                        stringResource(
                            R.string.zygisk_next_size_mb,
                            String.format(Locale.ROOT, "%.1f", bytes / 1024.0 / 1024.0),
                        )
                    }
                    if (size != null) {
                        stringResource(R.string.zygisk_next_latest_version, version, size)
                    } else {
                        stringResource(R.string.zygisk_next_latest_version_no_size, version)
                    }
                }
                else -> stringResource(R.string.zygisk_next_recommend_summary)
            }
        }

        ZygiskNextStage.Downloading -> {
            val version = zygiskVersionLabel(state.downloadedVersion ?: state.release?.version)
            if (version != null) {
                stringResource(R.string.zygisk_next_downloading, version)
            } else {
                stringResource(R.string.zygisk_next_downloading_generic)
            }
        }

        ZygiskNextStage.Downloaded -> {
            val version = zygiskVersionLabel(state.downloadedVersion ?: state.release?.version)
            if (version != null) {
                stringResource(R.string.zygisk_next_downloaded, version)
            } else {
                stringResource(R.string.zygisk_next_downloaded_no_version)
            }
        }

        ZygiskNextStage.PendingRestart -> {
            val version = zygiskVersionLabel(state.downloadedVersion ?: state.release?.version)
            if (version != null) {
                stringResource(R.string.zygisk_next_pending_restart, version)
            } else {
                stringResource(R.string.zygisk_next_pending_restart_generic)
            }
        }

        ZygiskNextStage.Active -> stringResource(R.string.zygisk_next_active_summary)
        ZygiskNextStage.SimilarInstalled -> stringResource(R.string.zygisk_next_similar_installed)
    }
}

@Composable
fun zygiskNextReleaseErrorText(error: ZygiskNextReleaseError?): String = when (error) {
    ZygiskNextReleaseError.RATE_LIMITED -> stringResource(R.string.zygisk_next_release_rate_limited)
    ZygiskNextReleaseError.INVALID -> stringResource(R.string.zygisk_next_release_invalid)
    else -> stringResource(R.string.zygisk_next_release_network_error)
}

/** 已安装提供者列表：「Zygisk Next 1.5.2 · 运行中；ReZygisk ...」。 */
@Composable
fun zygiskNextProviderDetails(providers: List<ZygiskProviderInfo>): String {
    if (providers.isEmpty()) return ""
    val entries = providers.map { provider ->
        val name = listOf(provider.name, provider.version.takeIf { it.isNotBlank() && it != "Unknown" }.orEmpty())
            .filter { it.isNotBlank() }
            .joinToString(" ")
        val status = when {
            provider.remove -> stringResource(R.string.zygisk_next_provider_removing)
            provider.pendingUpdate || (provider.enabled && !provider.running) ->
                stringResource(R.string.zygisk_next_provider_pending)
            !provider.enabled -> stringResource(R.string.zygisk_next_provider_disabled)
            provider.running -> stringResource(R.string.zygisk_next_provider_running)
            else -> stringResource(R.string.zygisk_next_provider_not_running)
        }
        stringResource(R.string.zygisk_next_provider_entry, name, status)
    }
    return entries.joinToString("；")
}