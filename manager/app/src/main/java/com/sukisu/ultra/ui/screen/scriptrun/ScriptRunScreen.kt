package com.sukisu.ultra.ui.screen.scriptrun

import android.content.Context
import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.dropUnlessResumed
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import kotlinx.coroutines.launch
import com.sukisu.ultra.R
import com.sukisu.ultra.data.script.ParamError
import com.sukisu.ultra.data.script.ScriptOutcome
import com.sukisu.ultra.data.script.ScriptParam
import com.sukisu.ultra.data.script.ScriptRunRecord
import com.sukisu.ultra.ui.LocalUiMode
import com.sukisu.ultra.ui.UiMode
import com.sukisu.ultra.ui.component.dialog.ConfirmResult
import com.sukisu.ultra.ui.component.dialog.rememberConfirmDialog
import com.sukisu.ultra.ui.navigation3.LocalNavigator
import com.sukisu.ultra.ui.navigation3.Route
import com.sukisu.ultra.ui.screen.executemoduleaction.ActionResultKind
import com.sukisu.ultra.ui.screen.executemoduleaction.ActionResultNotice
import com.sukisu.ultra.ui.screen.executemoduleaction.ExecuteModuleActionScreenActions
import com.sukisu.ultra.ui.screen.executemoduleaction.ExecuteModuleActionScreenMaterial
import com.sukisu.ultra.ui.screen.executemoduleaction.ExecuteModuleActionScreenMiuix
import com.sukisu.ultra.ui.screen.executemoduleaction.ExecuteModuleActionUiState
import com.sukisu.ultra.ui.screen.executemoduleaction.saveLog
import com.sukisu.ultra.ui.screen.flash.FlashIt
import com.sukisu.ultra.ui.viewmodel.ScriptRunViewModel
import com.sukisu.ultra.ui.navigation3.deleteExternalZipCache
import java.text.DateFormat
import java.util.Date
import java.util.UUID

/**
 * Run page of a one-shot script: verify + extract, parameter form and source, then the
 * output (shared with module actions) once it runs.
 */
@Composable
fun ScriptRunScreen(arg: ScriptRunArg, onBackEnabledChange: (Boolean) -> Unit) {
    val navigator = LocalNavigator.current
    val context = LocalContext.current
    val uiMode = LocalUiMode.current
    val scope = rememberCoroutineScope()
    val viewModel = viewModel<ScriptRunViewModel>(key = "script-run-${arg.uri}-${arg.registryId}")
    val state by viewModel.state.collectAsStateWithLifecycle()

    val visit = rememberSaveable { UUID.randomUUID().toString() }
    LaunchedEffect(arg, visit) { viewModel.load(arg, visit) }
    // 运行期间手势返回被锁住：不能误退导致页面重建；要退出走顶栏的「取消」入口，取消后协程收尾到终态即可返回。
    val running = state.phase == ScriptRunPhase.RUNNING
    SideEffect { onBackEnabledChange(!running) }
    NavigationBackHandler(
        state = rememberNavigationEventState(NavigationEventInfo.None),
        isBackEnabled = running,
        onBackCompleted = {},
    )
    // ViewModels here live as long as the activity: free the extraction when the page goes away.
    val activity = LocalActivity.current
    var handedOffToFlash by remember { mutableStateOf(false) }
    DisposableEffect(viewModel) {
        onDispose {
            if (activity?.isChangingConfigurations != true) {
                viewModel.leave()
                if (!handedOffToFlash) {
                    deleteExternalZipCache(context, arg.uri)
                }
            }
        }
    }

    if (state.phase == ScriptRunPhase.RUNNING || state.phase == ScriptRunPhase.FINISHED) {
        val snackbarHost = remember { SnackbarHostState() }
        val showMessage: (String) -> Unit = { message ->
            scope.launch {
                if (uiMode == UiMode.Material) {
                    snackbarHost.showSnackbar(message)
                } else {
                    Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                }
            }
        }
        val finished = state.phase == ScriptRunPhase.FINISHED
        val exitCode = state.exitCode
        val notice = when {
            // 超时/取消先于退出码判定：这两类不是脚本自身返回的失败码。
            finished && state.timedOut -> ActionResultNotice(
                ActionResultKind.FAILURE,
                stringResource(R.string.script_result_timeout)
            )

            finished && state.canceled -> ActionResultNotice(
                ActionResultKind.FAILURE,
                stringResource(R.string.script_result_canceled)
            )

            finished && exitCode != null -> when (ScriptOutcome.of(exitCode)) {
                ScriptOutcome.SUCCESS -> ActionResultNotice(ActionResultKind.SUCCESS, stringResource(R.string.script_result_success))
                ScriptOutcome.NOT_APPLICABLE -> ActionResultNotice(
                    ActionResultKind.NOT_APPLICABLE,
                    stringResource(R.string.script_result_not_applicable)
                )

                ScriptOutcome.FAILURE -> ActionResultNotice(
                    ActionResultKind.FAILURE,
                    stringResource(R.string.script_result_failed, exitCode)
                )
            }

            else -> null
        }
        val outputState = ExecuteModuleActionUiState(
            text = state.output,
            isComplete = finished,
            title = state.prepared?.manifest?.name ?: stringResource(R.string.script_run_title),
            resultNotice = notice,
        )
        val outputActions = ExecuteModuleActionScreenActions(
            // 脚本执行期间不可安全中断 root shell，取消入口已移除；运行中通过返回拦截留在页面。
            onBack = dropUnlessResumed { if (finished) navigator.pop() },
            onSaveLog = saveLog(viewModel.logContent, scope, "KernelSU_script_log") { showMessage(it) },
            onClose = { navigator.pop() },
        )
        when (uiMode) {
            UiMode.Miuix -> ExecuteModuleActionScreenMiuix(outputState, outputActions)
            UiMode.Material -> ExecuteModuleActionScreenMaterial(outputState, outputActions, snackbarHost)
        }
        return
    }

    val confirmDialog = rememberConfirmDialog()
    val actions = ScriptRunActions(
        onBack = dropUnlessResumed { navigator.pop() },
        onValueChange = viewModel::setValue,
        onRun = {
            if (state.canRun) {
                scope.launch {
                    val scriptName = state.prepared?.manifest?.name
                        ?.takeIf { it.isNotBlank() } ?: "action.sh"
                    if (confirmDialog.awaitConfirm(
                            title = context.getString(R.string.module_action_confirm_title, scriptName),
                            content = context.getString(R.string.module_action_confirm_message),
                            destructive = true,
                        ) == ConfirmResult.Confirmed
                    ) {
                        viewModel.run()
                    }
                }
            }
        },
        onInstallAsModule = {
            if (arg.offerInstall) {
                handedOffToFlash = true
                navigator.replace(Route.Flash(FlashIt.FlashModules(listOf(arg.uri))))
            }
        },
    )

    when (uiMode) {
        UiMode.Miuix -> ScriptRunScreenMiuix(state, actions)
        UiMode.Material -> ScriptRunScreenMaterial(state, actions)
    }
}

@Composable
internal fun paramErrorText(param: ScriptParam, error: ParamError): String = when (error) {
    ParamError.REQUIRED -> stringResource(R.string.script_param_required)
    ParamError.TOO_LONG -> stringResource(R.string.script_param_too_long, (param as? ScriptParam.Text)?.maxLength ?: 0)
    ParamError.INVALID_CHARACTERS -> stringResource(R.string.script_param_invalid_characters)
    ParamError.NOT_AN_INTEGER -> stringResource(R.string.script_param_not_integer)
    ParamError.BELOW_MIN -> stringResource(R.string.script_param_below_min, (param as? ScriptParam.Integer)?.min ?: 0)
    ParamError.ABOVE_MAX -> stringResource(R.string.script_param_above_max, (param as? ScriptParam.Integer)?.max ?: 0)
    ParamError.INVALID_OPTION, ParamError.INVALID_BOOLEAN -> stringResource(R.string.script_param_invalid)
}

internal fun lastRunText(context: Context, record: ScriptRunRecord?): String {
    if (record == null) return context.getString(R.string.script_never_run)
    val time = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(record.time))
    return if (record.versionCode != null) {
        context.getString(R.string.script_last_run_version, time, record.versionCode, record.exitCode)
    } else {
        context.getString(R.string.script_last_run, time, record.exitCode)
    }
}


internal fun scriptSubtitle(context: Context, id: String, version: String, versionCode: Int?): String =
    when {
        versionCode != null -> context.getString(R.string.script_subtitle_full, id, version, versionCode)
        version.isNotBlank() -> context.getString(R.string.script_subtitle_version, id, version)
        else -> context.getString(R.string.script_subtitle_id_only, id)
    }


internal fun integerKeyboardType(param: ScriptParam.Integer): KeyboardType =
    if ((param.min ?: Int.MIN_VALUE) < 0) KeyboardType.Ascii else KeyboardType.Number
