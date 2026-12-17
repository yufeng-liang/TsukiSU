package com.sukisu.ultra.ui.kernelFlash

import android.net.Uri
import android.os.Environment
import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.LocalUiMode
import com.sukisu.ultra.ui.UiMode
import com.sukisu.ultra.ui.component.dialog.ConfirmResult
import com.sukisu.ultra.ui.component.dialog.rememberConfirmDialog
import com.sukisu.ultra.ui.kernelFlash.state.HorizonKernelState
import com.sukisu.ultra.ui.kernelFlash.state.HorizonKernelWorker
import com.sukisu.ultra.ui.navigation3.LocalNavigator
import com.sukisu.ultra.ui.util.reboot
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun KernelFlashScreen(
    kernelUri: Uri,
    selectedSlot: String? = null,
    kpmPatchEnabled: Boolean = false,
    kpmUndoPatch: Boolean = false,
    onBackEnabledChange: (Boolean) -> Unit = {},
) {
    val navigator = LocalNavigator.current
    val context = LocalContext.current
    val activity = LocalActivity.current
    val scope = rememberCoroutineScope()

    val horizonKernelState = remember(kernelUri, selectedSlot, kpmPatchEnabled, kpmUndoPatch) {
        val existing = KernelFlashStateHolder.currentState
        if (existing != null &&
            KernelFlashStateHolder.currentUri == kernelUri &&
            KernelFlashStateHolder.currentSlot == selectedSlot &&
            KernelFlashStateHolder.currentKpmPatchEnabled == kpmPatchEnabled &&
            KernelFlashStateHolder.currentKpmUndoPatch == kpmUndoPatch
        ) {
            existing
        } else {
            HorizonKernelState().also {
                KernelFlashStateHolder.currentState = it
                KernelFlashStateHolder.currentUri = kernelUri
                KernelFlashStateHolder.currentSlot = selectedSlot
                KernelFlashStateHolder.currentKpmPatchEnabled = kpmPatchEnabled
                KernelFlashStateHolder.currentKpmUndoPatch = kpmUndoPatch
            }
        }
    }

    val flashState by horizonKernelState.state.collectAsStateWithLifecycle()
    val backEnabled = !flashState.isFlashing

    SideEffect { onBackEnabledChange(backEnabled) }
    NavigationBackHandler(
        state = rememberNavigationEventState(NavigationEventInfo.None),
        isBackEnabled = !backEnabled,
        onBackCompleted = {},
    )
    DisposableEffect(horizonKernelState) {
        onDispose {
            if (activity?.isChangingConfigurations != true) {
                val current = horizonKernelState.state.value
                if (current.isCompleted || current.isCanceled || current.error.isNotEmpty()) {
                    KernelFlashStateHolder.clear()
                }
            }
        }
    }

    // 上次刷写没走到结束路径（进程被杀 / 崩溃）：进页先读持久化标记，双主题各自展示醒目提示。
    val interrupted = remember(context) {
        runCatching {
            KernelFlashSessionStore.isInterrupted(context.applicationContext)
        }.getOrDefault(false)
    }

    val flashComplete = stringResource(R.string.horizon_flash_complete)
    // 取消结果页复用通用取消文案；协程里不直接调 stringResource，组合期取好后捕获。
    val canceledText = stringResource(R.string.cancel)

    val logText = remember(
        flashState.logs,
        flashState.error,
        flashState.isCompleted,
        flashState.isCanceled,
        flashComplete,
        canceledText,
    ) {
        buildString {
            append(flashState.logs.joinToString("\n"))
            if (flashState.error.isNotEmpty()) {
                append("\n${flashState.error}\n")
            } else if (flashState.isCompleted) {
                append("\n$flashComplete\n")
            } else if (flashState.isCanceled) {
                append("\n$canceledText\n")
            }
        }
    }

    // 刷写前的破坏性风险确认：只有 Confirmed 才启动刷写；取消则不启动、不导航。
    val flashConfirmDialog = rememberConfirmDialog()
    val confirmTitle = stringResource(R.string.kernel_flash_confirm_title)
    val confirmMessage = stringResource(R.string.kernel_flash_confirm_message)

    LaunchedEffect(horizonKernelState) {
        // 旋转屏幕 / 重进页面时任务可能已经在跑，或已经出结果：不要重复弹确认框。
        val snapshot = horizonKernelState.state.value
        if (snapshot.isFlashing || snapshot.isCompleted || snapshot.isCanceled ||
            snapshot.error.isNotEmpty()
        ) {
            return@LaunchedEffect
        }
        // 先确认再占位：确认框还开着时不会留下"进行中但没人跑"的假状态。
        val confirmed = flashConfirmDialog.awaitConfirm(
            title = confirmTitle,
            content = confirmMessage,
            destructive = true,
        )
        if (confirmed != ConfirmResult.Confirmed) return@LaunchedEffect
        // 进程级单飞锁：已有另一个刷写会话在跑时，拒绝再发起第二个并发刷写。
        if (!KernelFlashGlobalLock.tryAcquire(horizonKernelState)) {
            horizonKernelState.setError(context.getString(R.string.kernel_flash_already_running))
            return@LaunchedEffect
        }
        if (!horizonKernelState.tryStartFlashing()) {
            KernelFlashGlobalLock.release(horizonKernelState)
            return@LaunchedEffect
        }
        try {
            HorizonKernelWorker(
                context = context.applicationContext,
                state = horizonKernelState,
                uri = kernelUri,
                slot = selectedSlot,
                kpmPatchEnabled = kpmPatchEnabled,
                kpmUndoPatch = kpmUndoPatch,
            ).also { horizonKernelState.attach(it) }.start()
        } catch (e: Exception) {
            KernelFlashGlobalLock.release(horizonKernelState)
            horizonKernelState.setError(e.message ?: context.getString(R.string.horizon_unknown_error))
        }
    }

    val actions = KernelFlashActions(
        onBack = {
            if (!horizonKernelState.state.value.isFlashing) {
                if (flashState.isCompleted || flashState.isCanceled || flashState.error.isNotEmpty()) {
                    KernelFlashStateHolder.clear()
                }
                navigator.pop()
            }
        },
        onSaveLog = { logContentValue ->
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        val format = SimpleDateFormat("yyyy-MM-dd-HH-mm-ss", Locale.getDefault())
                        val date = format.format(Date())
                        val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                        dir.mkdirs()
                        val file = File(dir, "SukiSU_kernel_flash_log_${date}.log")
                        file.writeText(logContentValue)
                        file.absolutePath
                    }
                }
                val message = result.fold(
                    onSuccess = { path ->
                        context.getString(R.string.mo_dl_log_saved_to, path)
                    },
                    onFailure = { e ->
                        context.getString(
                            R.string.mo_dl_log_save_failed,
                            e.message ?: e.javaClass.simpleName,
                        )
                    }
                )
                Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            }
        },
        onReboot = {
            scope.launch {
                withContext(Dispatchers.IO) {
                    reboot()
                }
            }
        }
    )

    when (LocalUiMode.current) {
        UiMode.Miuix -> KernelFlashMiuix(
            state = flashState,
            actions = actions,
            logText = logText,
            kpmPatchEnabled = kpmPatchEnabled,
            kpmUndoPatch = kpmUndoPatch,
            interrupted = interrupted,
            onCancel = { horizonKernelState.cancel() },
        )

        UiMode.Material -> KernelFlashMaterial(
            state = flashState,
            actions = actions,
            logText = logText,
            kpmPatchEnabled = kpmPatchEnabled,
            kpmUndoPatch = kpmUndoPatch,
            interrupted = interrupted,
            onCancel = { horizonKernelState.cancel() },
        )
    }
}
