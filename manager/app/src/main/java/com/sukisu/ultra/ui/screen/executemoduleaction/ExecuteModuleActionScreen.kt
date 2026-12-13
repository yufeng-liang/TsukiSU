package com.sukisu.ultra.ui.screen.executemoduleaction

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
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.sukisu.ultra.R
import com.sukisu.ultra.data.repository.ModuleRepositoryImpl
import com.sukisu.ultra.ui.LocalUiMode
import com.sukisu.ultra.ui.UiMode
import com.sukisu.ultra.ui.component.dialog.ConfirmResult
import com.sukisu.ultra.ui.component.dialog.rememberConfirmDialog
import com.sukisu.ultra.ui.navigation3.LocalNavigator

@Composable
fun ExecuteModuleActionScreen(
    moduleId: String,
    fromShortcut: Boolean = false,
    onBackEnabledChange: (Boolean) -> Unit = {},
) {
    val navigator = LocalNavigator.current
    val context = LocalContext.current
    val activity = LocalActivity.current
    val scope = rememberCoroutineScope()
    var text by rememberSaveable { mutableStateOf("") }
    val logContent = remember { StringBuilder() }
    var isComplete by rememberSaveable { mutableStateOf(false) }
    val uiMode = LocalUiMode.current
    val snackbarHost = remember { SnackbarHostState() }
    val backEnabled = isComplete
    val exitExecute = {
        if (fromShortcut && activity != null) {
            activity.finishAndRemoveTask()
        } else {
            navigator.pop()
        }
    }

    // 动作脚本执行前确认：确认后才拉起执行效果；取消则退出页面，不执行任何脚本。
    val actionConfirmDialog = rememberConfirmDialog()
    var actionConfirmed by rememberSaveable { mutableStateOf(false) }
    var scriptName by remember { mutableStateOf("action.sh") }

    LaunchedEffect(moduleId) {
        // 已确认过（例如旋转屏幕后重组）就不再重复弹确认框。
        if (actionConfirmed) return@LaunchedEffect
        val modules = try {
            withContext(Dispatchers.IO) {
                ModuleRepositoryImpl().getModules().getOrDefault(emptyList())
            }
        } catch (_: Exception) {
            emptyList()
        }
        modules.firstOrNull { it.id == moduleId }?.name
            ?.takeIf { it.isNotBlank() }
            ?.let { scriptName = it }
        if (actionConfirmDialog.awaitConfirm(
                title = context.getString(R.string.module_action_confirm_title, scriptName),
                content = context.getString(R.string.module_action_confirm_message),
                destructive = true,
            ) == ConfirmResult.Confirmed
        ) {
            actionConfirmed = true
        } else {
            exitExecute()
        }
    }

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

    // Always auto disable from shortcuts
    LaunchedEffect(isComplete) {
        if (isComplete) {
            if (fromShortcut) {
                exitExecute()
            }
        }
    }

    if (actionConfirmed) {
        ExecuteModuleActionEffect(
            moduleId = moduleId,
            text = text,
            logContent = logContent,
            fromShortcut = fromShortcut,
            onTextUpdate = { text = it },
            onComplete = { isComplete = true },
            onExit = exitExecute
        )
    }

    val state = ExecuteModuleActionUiState(
        text = text,
        isComplete = isComplete,
    )
    val actions = ExecuteModuleActionScreenActions(
        onBack = dropUnlessResumed { if (backEnabled) exitExecute() },
        onSaveLog = saveLog(logContent, scope, fallbackText = text) { showMessage(it) },
        onClose = exitExecute,
    )

    when (uiMode) {
        UiMode.Miuix -> ExecuteModuleActionScreenMiuix(state, actions)
        UiMode.Material -> ExecuteModuleActionScreenMaterial(state, actions, snackbarHost)
    }
}
