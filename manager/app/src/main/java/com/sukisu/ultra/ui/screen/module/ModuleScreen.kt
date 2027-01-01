package com.sukisu.ultra.ui.screen.module

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.sukisu.ultra.R
import com.sukisu.ultra.data.repository.isSoftRebootPreferred
import com.sukisu.ultra.data.script.ScriptRepository
import com.sukisu.ultra.ui.LocalUiMode
import com.sukisu.ultra.ui.UiMode
import com.sukisu.ultra.ui.component.ModuleContributionHost
import com.sukisu.ultra.ui.component.SearchStatus
import com.sukisu.ultra.ui.component.rebootlistpopup.rememberRebootAction
import com.sukisu.ultra.ui.navigation3.LocalNavigator
import com.sukisu.ultra.ui.navigation3.Route
import com.sukisu.ultra.ui.screen.flash.FlashIt
import com.sukisu.ultra.ui.screen.modulerepo.downloadFailureMessage
import com.sukisu.ultra.ui.screen.scriptrun.ScriptRunArg
import com.sukisu.ultra.ui.screen.settings.zygisknext.ZYGISK_NEXT_MODULE_ID
import com.sukisu.ultra.ui.screen.settings.zygisknext.ZygiskNextCallbacks
import com.sukisu.ultra.ui.screen.settings.zygisknext.ZygiskNextInstallDialogMaterial
import com.sukisu.ultra.ui.screen.settings.zygisknext.ZygiskNextInstallDialogMiuix
import com.sukisu.ultra.ui.util.ModuleUpdateReuse
import com.sukisu.ultra.ui.util.download
import com.sukisu.ultra.ui.util.module.Shortcut
import com.sukisu.ultra.ui.viewmodel.ModuleViewModel
import com.sukisu.ultra.ui.viewmodel.sharedZygiskNextViewModel
import com.sukisu.ultra.ui.webui.WebUIActivity

@RequiresApi(Build.VERSION_CODES.Q)
@Composable
fun ModulePager(
    bottomInnerPadding: Dp,
    isCurrentPage: Boolean = true,
) {
    val uiMode = LocalUiMode.current
    val navigator = LocalNavigator.current
    val context = LocalContext.current
    val resource = LocalResources.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val viewModel = viewModel<ModuleViewModel>()
    val scope = rememberCoroutineScope()
    val rawUiState by viewModel.uiState.collectAsStateWithLifecycle()

    // Zygisk Next 推荐栏：与 Root 与安全页共用同一 Activity 作用域 ViewModel，保证下载/安装/重启状态一致。
    val zygiskNextViewModel = sharedZygiskNextViewModel()
    val zygiskNextState by zygiskNextViewModel.uiState.collectAsStateWithLifecycle()
    val rebootAction = rememberRebootAction()
    val softReboot = isSoftRebootPreferred()
    val zygiskNextCallbacks = remember(rebootAction, softReboot, navigator) {
        ZygiskNextCallbacks(
            onDownload = zygiskNextViewModel::onDownloadClick,
            onRetryRelease = zygiskNextViewModel::retryRelease,
            onInstall = {
                // 立即安装与稍后点「安装」都进入现有模块刷入页，由它走同一套校验/刷入/重启流程。
                zygiskNextViewModel.consumeInstallUri()?.let { uri ->
                    navigator.push(
                        Route.Flash(
                            FlashIt.FlashModules(
                                uris = listOf(Uri.parse(uri)),
                                expectedModuleId = ZYGISK_NEXT_MODULE_ID,
                            ),
                        ),
                    )
                }
            },
            onDismissInstallPrompt = zygiskNextViewModel::dismissInstallPrompt,
            onReboot = { rebootAction(if (softReboot) "soft_reboot" else "") },
            onCancelDownload = zygiskNextViewModel::cancelDownload,
        )
    }

    // 当前正在下载更新的模块与进度：列表里只有这一项显示「下载中 xx%」胶囊。
    var updatingModuleId by remember { mutableStateOf<String?>(null) }
    var updateProgress by remember { mutableIntStateOf(0) }

    val webUILauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { viewModel.fetchModuleList(resort = false, silent = true) }

    // Request notification permission for download progress notifications
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { /* Download works regardless of result */ }
    val latestIsCurrentPage by rememberUpdatedState(isCurrentPage)
    val initialResumeHandled = rememberSaveable { mutableStateOf(false) }

    // 每次切到这一页都刷新一次环境与偏好，而不只是第一次进入：
    // 进程被系统杀掉重建后，原来那个「已激活」标记会把首读整段跳过，页面就一直空着。
    var notificationPermissionRequested by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(isCurrentPage, viewModel) {
        if (isCurrentPage) {
            viewModel.refreshEnvironmentState()
            viewModel.initializePreferences()
            // 重读已安装的 Zygisk 提供者/待重启目录，空态卡片的「已生效/类似模块」判断才不会停留在旧值。
            zygiskNextViewModel.refreshDeviceState()
            val state = viewModel.uiState.value
            if (!state.hasLoaded && !state.isRefreshing) {
                viewModel.fetchModuleList()
            }
            if (Build.VERSION.SDK_INT >= 33 && !notificationPermissionRequested) {
                notificationPermissionRequested = true
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        } else if (!rawUiState.searchStatus.isCollapsed()) {
            viewModel.updateSearchStatus(rawUiState.searchStatus.copy(searchText = "", current = SearchStatus.Status.COLLAPSED))
        }
    }

    LifecycleResumeEffect(Unit) {
        if (initialResumeHandled.value && latestIsCurrentPage) {
            zygiskNextViewModel.refreshDeviceState()
            val state = viewModel.uiState.value
            if (!state.isRefreshing) {
                viewModel.fetchModuleList(
                    checkUpdate = !state.hasLoaded || viewModel.isNeedRefresh,
                    resort = !state.hasLoaded || viewModel.isNeedRefresh,
                    // 已加载过列表时（例如从执行页/刷写页返回）静默刷新：
                    // 不走 PullToRefresh 的 isRefreshing 阻塞态，列表保持可滑动，也不显示顶部转圈。
                    silent = state.hasLoaded,
                )
            }
        }
        initialResumeHandled.value = true
        onPauseOrDispose {}
    }

    // ── 投稿入口 ────────────────────────────────────────────────────────────
    // 列表只负责懒查收录状态、决定是否显示投稿按钮；「安装后询问分享」改由重启回前台
    // 的底部卡片统一处理（见 ModulePostInstallShareViewModel），不在这里弹 snackbar。
    val submittingText = stringResource(R.string.module_contribution_submitting)
    val contribution = rememberModuleContributionController(
        scope = scope,
        submittingText = { submittingText },
    )
    LaunchedEffect(isCurrentPage) {
        // 回到模块页时重读一次开关：设置页刚改过的话这里要立刻生效。
        if (isCurrentPage) contribution.refreshEnabled()
    }

    val actions = ModuleActions(
        onRefresh = {
            viewModel.fetchModuleList(checkUpdate = true)
        },
        onSearchStatusChange = {
            viewModel.updateSearchStatus(it)
        },
        onSearchTextChange = { text ->
            viewModel.updateSearchText(text)
        },
        onClearSearch = {
            viewModel.updateSearchText("")
        },
        onRequestUpdateConfirmation = { module, updateInfo ->
            viewModel.requestUpdateConfirmation(module, updateInfo)
        },
        onRequestUninstallConfirmation = { module ->
            viewModel.requestUninstallConfirmation(module)
        },
        onDismissConfirmRequest = {
            viewModel.dismissConfirmRequest()
        },
        onConfirmUpdate = { request ->
            viewModel.dismissConfirmRequest()
            scope.launch {
                // 刷写失败返回后再点「更新」时，旧的更新包往往还躺在本地：先找同一目标的包，
                // 找到就直接进刷写页，不再走一遍网络下载（也就不会多出一份 `xxx (1).zip`）。
                val reusable = withContext(Dispatchers.IO) {
                    ModuleUpdateReuse.find(
                        moduleId = request.module.id,
                        fileName = request.fileName,
                        expected = request.expected,
                        targetVersion = request.targetVersion,
                        targetVersionCode = request.targetVersionCode,
                    )
                }
                if (reusable != null) {
                    viewModel.emitEffect(
                        ModuleEffect.Toast(
                            resource.getString(R.string.module_update_reusing_download, request.module.name)
                        )
                    )
                    if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                        navigator.push(Route.Flash(FlashIt.FlashModules(listOf(reusable))))
                        viewModel.markNeedRefresh()
                    }
                    return@launch
                }
                // 开始下载前先把进度复位并把「下载中」胶囊挂到目标模块上。
                updatingModuleId = request.module.id
                updateProgress = 0
                download(
                    url = request.downloadUrl,
                    fileName = request.fileName,
                    // Registry releases are size + SHA-256 checked, kept app-private and
                    // re-verified by the flash step; other updateJson sources are unchanged.
                    expected = request.expected,
                    onProgress = { progress ->
                        updateProgress = progress.coerceIn(0, 100)
                    },
                    onFailed = { failed ->
                        // 失败后收掉进度胶囊，恢复原来的「更新」按钮。
                        updatingModuleId = null
                        viewModel.emitEffect(
                            ModuleEffect.Toast(downloadFailureMessage(context, failed, request.fileName))
                        )
                    },
                    onDownloaded = { uri ->
                        // 跳转刷入前先收掉进度胶囊，避免返回列表时还停留在下载态。
                        updatingModuleId = null
                        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                            navigator.push(Route.Flash(FlashIt.FlashModules(listOf(uri))))
                            viewModel.markNeedRefresh()
                        }
                    },
                    onDownloading = {
                        viewModel.emitEffect(
                            ModuleEffect.Toast(
                                resource.getString(R.string.module_downloading).format(request.module.name)
                            )
                        )
                    },
                )
            }
        },
        onOpenRepo = { navigator.push(Route.ModuleRepo()) },
        onOpenKernelModules = { navigator.push(Route.KernelModules) },
        onToggleSortActionFirst = {
            viewModel.toggleSortActionFirst()
        },
        onToggleSortEnabledFirst = {
            viewModel.toggleSortEnabledFirst()
        },
        onToggleSortWebUiFirst = {
            viewModel.toggleSortWebUiFirst()
        },
        onToggleSortZygiskFirst = {
            viewModel.toggleSortZygiskFirst()
        },
        onToggleSortMetamoduleFirst = {
            viewModel.toggleSortMetamoduleFirst()
        },
        onSetSortNameOrder = {
            viewModel.setSortNameOrder(it)
        },
        onToggleSortManual = {
            viewModel.toggleSortManual()
        },
        onMoveModule = { from, to ->
            viewModel.moveModule(from, to)
        },
        onCommitManualOrder = {
            viewModel.commitManualOrder()
        },
        onOpenWebUi = { module ->
            webUILauncher.launch(
                Intent(context, WebUIActivity::class.java)
                    .setData(
                        Shortcut.buildShortcutUri(module.id, ShortcutType.WebUI)
                    )
            )
        },
        onToggleModule = { module ->
            viewModel.toggleModule(module)
        },
        onUninstallModule = { module ->
            viewModel.uninstallModule(module)
        },
        onUndoUninstallModule = { module ->
            viewModel.undoUninstallModule(module)
        },
        onOpenFlash = { uris ->
            if (uris.size == 1) {
                // A one-shot script ZIP is offered to be run instead (or installed anyway).
                scope.launch {
                    val script = ScriptRepository.peekOneshot(uris.first())
                    if (script != null) {
                        navigator.push(
                            Route.ScriptRun(ScriptRunArg(uris.first(), offerInstall = true, displayName = script.name))
                        )
                    } else {
                        navigator.push(Route.Flash(FlashIt.FlashModules(uris)))
                    }
                    viewModel.markNeedRefresh()
                }
            } else if (uris.isNotEmpty()) {
                navigator.push(Route.Flash(FlashIt.FlashModules(uris)))
                viewModel.markNeedRefresh()
            }
        },
        onExecuteModuleAction = { module ->
            navigator.push(Route.ExecuteModuleAction(module.id))
            viewModel.markNeedRefresh()
        },
        onOpenUpload = { navigator.push(Route.ModuleUpload) },
    )

    when (uiMode) {
        UiMode.Miuix -> ModulePagerMiuix(
            uiState = rawUiState,
            confirmDialogState = rawUiState.confirmDialogState,
            moduleEvent = viewModel.moduleEvent,
            actions = actions,
            contribution = contribution,
            bottomInnerPadding = bottomInnerPadding,
            isCurrentPage = isCurrentPage,
            updatingModuleId = updatingModuleId,
            updateProgress = updateProgress,
            zygiskNextState = zygiskNextState,
            zygiskNextCallbacks = zygiskNextCallbacks,
        )

        UiMode.Material -> ModulePagerMaterial(
            uiState = rawUiState,
            confirmDialogState = rawUiState.confirmDialogState,
            moduleEvent = viewModel.moduleEvent,
            actions = actions,
            contribution = contribution,
            bottomInnerPadding = bottomInnerPadding,
            updatingModuleId = updatingModuleId,
            updateProgress = updateProgress,
            zygiskNextState = zygiskNextState,
            zygiskNextCallbacks = zygiskNextCallbacks,
        )
    }

    // 下载完成后的「是否立即安装」确认框：与 Root 与安全页共用同一状态与回调。
    when (uiMode) {
        UiMode.Miuix -> ZygiskNextInstallDialogMiuix(
            state = zygiskNextState,
            onConfirm = zygiskNextCallbacks.onInstall,
            onDismiss = zygiskNextCallbacks.onDismissInstallPrompt,
        )

        UiMode.Material -> if (zygiskNextState.showInstallPrompt) {
            ZygiskNextInstallDialogMaterial(
                state = zygiskNextState,
                onConfirm = zygiskNextCallbacks.onInstall,
                onDismiss = zygiskNextCallbacks.onDismissInstallPrompt,
            )
        }
    }

    ModuleContributionHost(contribution.dialog)
    com.sukisu.ultra.ui.screen.upload.TurnstileDialog(contribution.turnstile)
}
