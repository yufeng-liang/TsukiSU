package com.sukisu.ultra.ui.screen.install

import androidx.compose.runtime.Immutable
import com.sukisu.ultra.ui.kernelFlash.KpmPatchOption
import com.sukisu.ultra.ui.util.LkmSelection

@Immutable
internal data class InstallUiState(
    val installMethod: InstallMethod?,
    val lkmSelection: LkmSelection,
    val partitionSelectionIndex: Int,
    val displayPartitions: List<String>,
    val remotePartitionSelectionIndex: Int,
    val remoteDisplayPartitions: List<String>,
    val currentKmi: String,
    /** 当前生效槽位的后缀（如 `_a`），不受「安装到未使用槽位」的 OTA 反转影响。 */
    val currentSlotSuffix: String,
    /** 当前安装目标槽位的后缀；选择 OTA 未使用槽位时会切换为备用槽位。 */
    val slotSuffix: String,
    val isGkiDevice: Boolean,
    val isAbDevice: Boolean,
    val installMethodOptions: List<InstallMethod>,
    val otherMethodsExpanded: Boolean,
    val kpmExpanded: Boolean,
    val kpmOnlySelected: Boolean,
    val canSelectPartition: Boolean,
    val advancedOptionsShown: Boolean,
    val allowShell: Boolean,
    val enableAdb: Boolean,
    val forceBackup: Boolean,
    val canForceBackup: Boolean,
    val kpmPatchOption: KpmPatchOption,
    val kpmBootExpanded: Boolean,
    val kpmBootUri: android.net.Uri?,
    val kpmKernelModuleEnabled: Boolean,
    val kpmKernelModuleUri: android.net.Uri?,
    val kpmKernelModuleAvailable: Boolean,
    val kpmBundledModuleAvailable: Boolean,
    val canPatchKpm: Boolean,
    val rootAvailable: Boolean,
    /** root 探测是否已经返回；未返回前不按照「没有直接安装」强制展开其他方式。 */
    val rootProbeDone: Boolean,
    val blockModulesEnabled: Boolean,
    val blockModules: String,
    val blockModulesValid: Boolean,
    val spoofEnabled: Boolean = false,
    val spoofRelease: String,
    val spoofVersion: String,
) {
    val kpmEnabled: Boolean get() = kpmPatchOption.enabled
    val canInstall: Boolean
        get() = if (installMethod == null) {
            // 未选安装方式时必须明确选中「仅修改 KPM」才允许下一步，
            // 保证按钮可用性与页面上的选中态同源，不会在没选任何方式时悄悄执行 KPM 补丁。
            canPatchKpm && rootAvailable && kpmOnlySelected &&
                (kpmEnabled || (kpmKernelModuleAvailable && kpmKernelModuleEnabled))
        } else blockModulesValid
    val canSelectKpmBoot: Boolean
        get() = rootAvailable && kpmEnabled && !kpmKernelModuleEnabled &&
            installMethod !is InstallMethod.HorizonKernel
    val hasDirectInstallOption: Boolean
        get() = installMethodOptions.any { it is InstallMethod.DirectInstall }
    val otherMethodOptions: List<InstallMethod>
        get() = installMethodOptions.filterNot { it is InstallMethod.DirectInstall }
    val canSelectKpmOnly: Boolean
        get() = canPatchKpm && rootAvailable
    val otherMethodsCount: Int
        get() = otherMethodOptions.size + if (canSelectKpmOnly) 1 else 0
}

@Immutable
internal data class InstallScreenActions(
    val onBack: () -> Unit,
    val onOpenGuide: () -> Unit,
    val onToggleOtherMethods: () -> Unit,
    val onSelectKpmOnly: () -> Unit,
    val onToggleKpm: () -> Unit,
    val onDownloadFile: () -> Unit,
    val onSelectMethod: (InstallMethod) -> Unit,
    val onSelectBootImage: (InstallMethod) -> Unit,
    val onUploadLkm: () -> Unit,
    val onClearLkm: () -> Unit,
    val onSelectPartition: (Int) -> Unit,
    val onNext: () -> Unit,
    val onAdvancedOptionsClicked: () -> Unit,
    val onPatchKpmFile: () -> Unit,
    val onKpmOptionChange: (KpmPatchOption) -> Unit,
    val onToggleKpmBoot: () -> Unit,
    val onClearKpmBoot: () -> Unit,
    val onToggleKpmKernelModule: (Boolean) -> Unit,
    val onSelectKpmKernelModule: () -> Unit,
    val onClearKpmKernelModule: () -> Unit,
    val onSelectAllowShell: (Boolean) -> Unit,
    val onSelectEnableAdb: (Boolean) -> Unit,
    val onSelectForceBackup: (Boolean) -> Unit,
    val onHorizonKernelSelected: (InstallMethod.HorizonKernel) -> Unit = {},
    val onReopenSlotDialog: (InstallMethod.HorizonKernel) -> Unit = {},
    val onSelectBlockModules: (Boolean) -> Unit,
    val onBlockModulesChange: (String) -> Unit,
    val onSpoofEnabledChange: (Boolean) -> Unit,
    val onSpoofReleaseChange: (String) -> Unit,
    val onSpoofVersionChange: (String) -> Unit,
    val onTestKpmKernelModule: () -> Unit = {},
    val onRemoveKpmKernelModule: () -> Unit = {},
)
