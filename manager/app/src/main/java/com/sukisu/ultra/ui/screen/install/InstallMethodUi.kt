package com.sukisu.ultra.ui.screen.install

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.component.dialog.rememberConfirmDialog

/** 安装方式卡片标题：统一的短标题（与详情说明页保持一致），不复用选择文件等其它行的文案。 */
@StringRes
internal fun installMethodTitleRes(method: InstallMethod): Int = when (method) {
    is InstallMethod.SelectFile -> R.string.install_method_select_file_title
    is InstallMethod.DownloadFile -> R.string.install_method_download_file_title
    is InstallMethod.DirectInstall -> R.string.direct_install
    is InstallMethod.DirectInstallToInactiveSlot -> R.string.install_inactive_slot
    is InstallMethod.HorizonKernel -> R.string.install_method_horizon_kernel_title
}

/** 安装方式点击的统一分发（含 OTA 后未使用槽位的确认弹窗），双主题共用。 */
@Composable
internal fun rememberInstallMethodClickHandler(
    onSelected: (InstallMethod) -> Unit,
    onDownloadFile: () -> Unit,
    onSelectBootImage: (InstallMethod) -> Unit,
): (InstallMethod) -> Unit {
    val confirmDialog = rememberConfirmDialog(
        onConfirm = {
            onSelected(InstallMethod.DirectInstallToInactiveSlot())
        }
    )
    val dialogTitle = stringResource(id = android.R.string.dialog_alert_title)
    val dialogContent = stringResource(id = R.string.install_inactive_slot_warning)
    return { option ->
        when (option) {
            is InstallMethod.SelectFile -> onSelectBootImage(option)
            is InstallMethod.HorizonKernel -> onSelectBootImage(option)
            is InstallMethod.DownloadFile -> onDownloadFile()
            is InstallMethod.DirectInstall -> onSelected(option)
            is InstallMethod.DirectInstallToInactiveSlot ->
                confirmDialog.showConfirm(dialogTitle, dialogContent)
        }
    }
}
