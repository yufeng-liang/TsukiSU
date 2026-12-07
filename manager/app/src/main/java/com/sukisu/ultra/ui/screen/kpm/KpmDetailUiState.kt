package com.sukisu.ultra.ui.screen.kpm

import androidx.compose.runtime.Immutable
import com.sukisu.ultra.data.model.KpmModule

internal val KPM_BOOT_STAGES = listOf("post-fs-data", "service", "late-load")
internal const val KPM_CONFIG_LIMIT = 64 * 1024

@Immutable
data class KpmDetailUiState(
    val moduleId: String = "",
    val module: KpmModule? = null,
    val configText: String = "",
    val originalConfig: String = "",
    val configExists: Boolean = false,
    val configSupported: Boolean = false,
    val isLoading: Boolean = true,
    val isBusy: Boolean = false,
    val error: String? = null,
    val errorRes: Int? = null,
    val configReadFailed: Boolean = false,
    val messageRes: Int? = null,
    val finished: Boolean = false,
) {
    val configSize: Int get() = configText.toByteArray().size
    val configDirty: Boolean get() = configText != originalConfig
}