package com.sukisu.ultra.ui.screen.flash

import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.dropUnlessResumed
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.sukisu.ultra.Natives
import com.sukisu.ultra.R
import com.sukisu.ultra.data.repository.isSoftRebootPreferred
import com.sukisu.ultra.ui.LocalUiMode
import com.sukisu.ultra.ui.UiMode
import com.sukisu.ultra.ui.component.dialog.rememberConfirmDialog
import com.sukisu.ultra.ui.navigation3.LocalNavigator
import com.sukisu.ultra.ui.util.reboot
import com.sukisu.ultra.ui.viewmodel.ModuleRepoViewModel
import com.sukisu.ultra.ui.viewmodel.ModuleViewModel
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.milliseconds

@Composable
fun FlashScreen(flashIt: FlashIt, onBackEnabledChange: (Boolean) -> Unit) {
    val navigator = LocalNavigator.current
    val context = LocalContext.current
    val activity = LocalActivity.current
    val scope = rememberCoroutineScope()
    var text by rememberSaveable { mutableStateOf("") }
    val logContent = remember { StringBuilder() }
    var showRebootAction by rememberSaveable { mutableStateOf(false) }
    var flashingStatus by rememberSaveable { mutableStateOf(FlashingStatus.FLASHING) }
    var actionInProgress by rememberSaveable { mutableStateOf(false) }
    var autoCloseCancelled by rememberSaveable { mutableStateOf(false) }
    var hasStartedFlashing by rememberSaveable { mutableStateOf(false) }
    val needJailbreakWarning = flashIt is FlashIt.FlashBoot && Natives.isLateLoadMode
    // Soft reboot keeps the jailbreak and still applies modules
    val softReboot = flashIt is FlashIt.FlashModules && isSoftRebootPreferred()
    var flashingEnabled by rememberSaveable { mutableStateOf(!needJailbreakWarning) }
    val uiMode = LocalUiMode.current
    val snackbarHost = remember { SnackbarHostState() }
    val moduleViewModel: ModuleViewModel = viewModel()
    val moduleRepoViewModel: ModuleRepoViewModel = viewModel()
    val backEnabled = flashingStatus != FlashingStatus.FLASHING

    SideEffect { onBackEnabledChange(backEnabled) }
    NavigationBackHandler(
        state = rememberNavigationEventState(NavigationEventInfo.None),
        isBackEnabled = !backEnabled,
        onBackCompleted = {},
    )

    fun showMessage(message: String) {
        scope.launch {
            if (uiMode == UiMode.Material) {
                snackbarHost.showSnackbar(message)
            } else {
                Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            }
        }
    }

    FlashEffect(
        flashIt = flashIt,
        text = text,
        logContent = logContent,
        onTextUpdate = { text = it },
        onShowRebootChange = { showRebootAction = it },
        onFlashingStatusChange = { flashingStatus = it },
        enabled = flashingEnabled,
        hasStarted = hasStartedFlashing,
        onFlashStarted = { hasStartedFlashing = true },
    )

    LaunchedEffect(flashingStatus, flashIt, autoCloseCancelled) {
        if (
            flashingStatus == FlashingStatus.SUCCESS &&
            !autoCloseCancelled &&
            flashIt is FlashIt.FlashModules &&
            flashIt.uris.size > 1
        ) {
            delay(2500.milliseconds)
            if (!autoCloseCancelled && !actionInProgress) {
                if (flashIt.fromExternalIntent) {
                    activity?.finish()
                } else {
                    navigator.pop()
                }
            }
        }
    }

    // 模块刷写成功后主动刷新本机模块列表与商店已装/可更新集合：
    // 不等到退回模块页才重新拉取，避免商店详情角标滞后、重复安装。
    LaunchedEffect(flashingStatus, flashIt) {
        if (flashingStatus == FlashingStatus.SUCCESS && flashIt is FlashIt.FlashModules) {
            moduleViewModel.fetchModuleList(checkUpdate = true, resort = false, silent = true)
            moduleRepoViewModel.reloadInstalledModules()
        }
    }

    val onRebootAction: () -> Unit = {
        autoCloseCancelled = true
        actionInProgress = true
        scope.launch {
            withContext(Dispatchers.IO) {
                reboot(if (softReboot) "soft_reboot" else "")
            }
        }
    }

    // 一键 LKM 更新：刷写成功后主动弹窗询问是否立即重启，避免新手停在完成页不知道还要重启才生效。
    val rebootPromptDialog = rememberConfirmDialog(onConfirm = { onRebootAction() })
    var rebootPromptShown by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(flashingStatus, showRebootAction, rebootPromptShown) {
        val isOneClickLkmUpdate = (flashIt as? FlashIt.FlashBoot)?.oneClickLkmUpdate == true
        if (flashingStatus == FlashingStatus.SUCCESS &&
            showRebootAction &&
            isOneClickLkmUpdate &&
            !rebootPromptShown
        ) {
            rebootPromptShown = true
            rebootPromptDialog.showConfirm(
                title = context.getString(R.string.lkm_update_completed_title),
                content = context.getString(R.string.lkm_update_completed_message),
                confirm = context.getString(R.string.reboot_now),
                dismiss = context.getString(R.string.later),
            )
        }
    }

    val state = FlashUiState(
        text = text,
        showRebootAction = showRebootAction,
        flashingStatus = flashingStatus,
        showJailbreakWarning = needJailbreakWarning && !flashingEnabled,
        rebootLabelRes = if (softReboot) R.string.reboot_soft else R.string.reboot,
        actionInProgress = actionInProgress,
    )
    val saveLogAction = saveLog(logContent, context, scope, fallbackText = text) { showMessage(it) }
    val actions = FlashScreenActions(
        onBack = dropUnlessResumed { if (backEnabled) navigator.pop() },
        onSaveLog = {
            if (flashingStatus == FlashingStatus.SUCCESS) {
                autoCloseCancelled = true
            }
            saveLogAction()
        },
        onReboot = onRebootAction,
        onClose = dropUnlessResumed { navigator.pop() },
        onConfirmJailbreakWarning = { flashingEnabled = true },
        onDismissJailbreakWarning = dropUnlessResumed { navigator.pop() },
        onUserInteraction = {
            if (flashingStatus == FlashingStatus.SUCCESS) {
                autoCloseCancelled = true
            }
        },
    )

    when (LocalUiMode.current) {
        UiMode.Miuix -> FlashScreenMiuix(state, actions)
        UiMode.Material -> FlashScreenMaterial(state, actions, snackbarHost)
    }
}
