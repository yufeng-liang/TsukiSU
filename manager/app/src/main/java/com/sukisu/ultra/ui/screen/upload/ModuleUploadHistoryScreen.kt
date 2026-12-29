package com.sukisu.ultra.ui.screen.upload

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.sukisu.ultra.R
import com.sukisu.ultra.data.repository.COOLAPK_COMMUNITY_SOURCE_ID
import com.sukisu.ultra.ui.LocalUiMode
import com.sukisu.ultra.ui.UiMode
import com.sukisu.ultra.ui.component.dialog.ConfirmResult
import com.sukisu.ultra.ui.component.dialog.rememberConfirmDialog
import com.sukisu.ultra.ui.navigation3.LocalNavigator
import com.sukisu.ultra.ui.navigation3.Route
import com.sukisu.ultra.ui.util.MineModule
import kotlinx.coroutines.launch

/**
 * 「上传记录」独立路由（`Route.ModuleUploadHistory`）的入口。
 *
 * 与 [ModuleUploadScreen] 共用宿主传入的同一个 [ModuleUploadViewModel]（activity 作用域）：
 * 列表页头像点进来只是往 back stack 压入一个普通 NavKey，所以转场由 NavDisplay 统一接管，
 * 跟随用户的「AOSP / MIUIX 导航风格」设置，也天然支持系统**预测性返回**（侧滑跟手露出列表页）。
 */
@Composable
fun ModuleUploadHistoryScreen(viewModel: ModuleUploadViewModel = viewModel()) {
    val navigator = LocalNavigator.current
    val context = LocalContext.current
    val uiMode = LocalUiMode.current

    val step by viewModel.step.collectAsStateWithLifecycle()
    val listState by viewModel.listState.collectAsStateWithLifecycle()
    val formState by viewModel.formState.collectAsStateWithLifecycle()
    val mineState by viewModel.mineState.collectAsStateWithLifecycle()
    val uploadNotice by viewModel.notice.collectAsStateWithLifecycle()

    var entered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        // 进程重建后可能直接恢复到这条路由：onEnter 幂等，补做初始化再拉记录页数据。
        viewModel.onEnter()
        viewModel.onEnterHistory()
        entered = true
    }
    // 离开记录页（返回 / 预测性返回 / 去商店）时把进度弹层与轮询收掉。
    DisposableEffect(Unit) {
        onDispose {
            viewModel.onHistoryLeft()
            // 整个上传流程都出栈时，记录页通常是最后销毁的那一页：同样在销毁后再清理。
            if (navigator.backStack.none { it is Route.ModuleUpload || it is Route.ModuleUploadHistory }) {
                viewModel.onFlowExited()
            }
        }
    }
    // 从记录页挑新版：stage 成功后 ViewModel 把 step 推到 FORM，回到下面的上传路由显示表单；
    // 退出验证后 step 回到 IDENTITY，同样退回上传路由显示身份页。
    LaunchedEffect(step, entered) {
        if (step == UploadStep.FORM || (entered && step == UploadStep.IDENTITY)) navigator.pop()
    }

    LaunchedEffect(listState.message) {
        val message = listState.message ?: return@LaunchedEffect
        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        viewModel.consumeMessage()
    }
    LaunchedEffect(mineState.message) {
        val message = mineState.message ?: return@LaunchedEffect
        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        viewModel.consumeMineMessage()
    }
    LaunchedEffect(formState.notice) {
        val notice = formState.notice ?: return@LaunchedEffect
        Toast.makeText(context, notice, Toast.LENGTH_LONG).show()
        viewModel.consumeNotice()
    }

    var pendingRowId by rememberSaveable { mutableStateOf<String?>(null) }
    val singleLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        val expectedId = pendingRowId
        pendingRowId = null
        if (uri != null) viewModel.stageForRow(context, uri, expectedId)
    }
    val pickForMine: (MineModule) -> Unit = { module ->
        pendingRowId = module.id
        singleLauncher.launch(arrayOf(ZIP_MIME))
    }
    val signOut = rememberUploadSignOut(viewModel)

    when (uiMode) {
        UiMode.Miuix -> ModuleUploadHistoryMiuix(
            state = listState,
            mine = mineState,
            onBack = { navigator.pop() },
            onRefresh = { viewModel.refreshMine(force = true) },
            onPickForMine = pickForMine,
            onSignOut = signOut,
            progress = listState.progress,
            progressLoading = listState.progressLoading,
            progressError = listState.progressError,
            progressDialogIds = listState.progressDialogIds,
            onOpenProgress = { id -> viewModel.openProgress(listOf(id)) },
            onCloseProgress = viewModel::closeProgress,
            onRefreshProgress = viewModel::refreshProgress,
            onOpenStore = { navigator.push(Route.ModuleRepo(COOLAPK_COMMUNITY_SOURCE_ID)) },
        )

        UiMode.Material -> ModuleUploadHistoryMaterial(
            state = listState,
            mine = mineState,
            onBack = { navigator.pop() },
            onRefresh = { viewModel.refreshMine(force = true) },
            onPickForMine = pickForMine,
            onSignOut = signOut,
            progress = listState.progress,
            progressLoading = listState.progressLoading,
            progressError = listState.progressError,
            progressDialogIds = listState.progressDialogIds,
            onOpenProgress = { id -> viewModel.openProgress(listOf(id)) },
            onCloseProgress = viewModel::closeProgress,
            onRefreshProgress = viewModel::refreshProgress,
            onOpenStore = { navigator.push(Route.ModuleRepo(COOLAPK_COMMUNITY_SOURCE_ID)) },
        )
    }

    ModuleUploadNoticeDialog(
        show = uploadNotice != null,
        notice = uploadNotice,
        onDismiss = viewModel::dismissNotice,
    )
}

/**
 * 「退出验证」确认：登出会清掉本机已验证的身份，下次上传要重新走一遍酷安签名验证；
 * 误触代价不小，所以先弹一次确认。上传页与上传记录页共用这一份。
 */
@Composable
internal fun rememberUploadSignOut(viewModel: ModuleUploadViewModel): () -> Unit {
    val context = LocalContext.current
    val confirmDialog = rememberConfirmDialog()
    val scope = rememberCoroutineScope()
    val signingOut = remember { mutableStateOf(false) }
    return {
        if (!signingOut.value) {
            signingOut.value = true
            scope.launch {
                try {
                    val result = confirmDialog.awaitConfirm(
                        title = context.getString(R.string.module_upload_signout_confirm_title),
                        content = context.getString(R.string.module_upload_signout_confirm_body),
                        confirm = context.getString(R.string.module_upload_signout_confirm_title),
                        destructive = true,
                        dismiss = context.getString(R.string.cancel),
                    )
                    if (result == ConfirmResult.Confirmed) viewModel.signOut()
                } finally {
                    signingOut.value = false
                }
            }
        }
    }
}

/** SAF 的 MIME 过滤。与契约一致，只收 `application/zip`。 */
private const val ZIP_MIME = "application/zip"