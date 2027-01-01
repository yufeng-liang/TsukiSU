package com.sukisu.ultra.ui.screen.home

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.sukisu.ultra.R
import com.sukisu.ultra.data.column.ColumnProgressStore
import com.sukisu.ultra.magica.MagicaService
import com.sukisu.ultra.ui.LocalMainPagerState
import com.sukisu.ultra.ui.LocalUiMode
import com.sukisu.ultra.ui.UiMode
import com.sukisu.ultra.ui.component.bottombar.BottomBarDestination
import com.sukisu.ultra.ui.component.dialog.rememberConfirmDialog
import com.sukisu.ultra.ui.component.dialog.rememberLoadingDialog
import com.sukisu.ultra.ui.util.CustomTextKey
import com.sukisu.ultra.ui.util.customText
import com.sukisu.ultra.ui.navigation3.Navigator
import com.sukisu.ultra.ui.navigation3.Route
import com.sukisu.ultra.ui.util.rootAvailable
import com.sukisu.ultra.ui.viewmodel.HomeViewModel
import kotlinx.coroutines.CancellationException
import kotlin.time.Duration.Companion.milliseconds

@Composable
fun HomePager(
    navigator: Navigator,
    bottomInnerPadding: Dp,
    isCurrentPage: Boolean = true,
) {
    val viewModel = viewModel<HomeViewModel>()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current
    val loadingDialog = rememberLoadingDialog()
    val scope = rememberCoroutineScope()
    val latestIsCurrentPage by rememberUpdatedState(isCurrentPage)

    // The ViewModel starts the first probe; only later foreground resumes need another one.
    LifecycleResumeEffect(viewModel) {
        viewModel.onResume(latestIsCurrentPage)
        onPauseOrDispose { }
    }

    // Switching back to this tab must still refresh counts changed elsewhere; the ViewModel
    // already probed once on creation, so skip the selection that coincides with it.
    val skipInitialSelection = remember { mutableStateOf(isCurrentPage) }
    LaunchedEffect(isCurrentPage) {
        if (!isCurrentPage) return@LaunchedEffect
        if (skipInitialSelection.value) skipInitialSelection.value = false else viewModel.refresh()
    }

    LaunchedEffect(uiState.error, isCurrentPage) {
        if (isCurrentPage && uiState.content != null && uiState.error != null) {
            // 原始异常细节（可能含 URL/堆栈片段）只进日志，界面只展示通用失败文案。
            android.util.Log.w("HomeScreen", "home refresh failed: ${uiState.error}")
            Toast.makeText(
                context,
                context.getString(R.string.operation_failed),
                Toast.LENGTH_LONG,
            ).show()
        }
    }

    val state = uiState.content
    if (state == null) {
        HomeLoadingContent(uiState, bottomInnerPadding, viewModel::refresh)
        return
    }

    var pendingInstall by rememberSaveable { mutableStateOf(false) }
    // Android 13+ 通知权限：用于在通知栏展示下载进度（Live Update）；拒绝也不影响下载。
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val storagePermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            pendingInstall = false
            viewModel.installReleaseUpdate()
        }
    }
    val startUpdate: () -> Unit = {
        scope.launch {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            val hasRoot = withContext(Dispatchers.IO) { rootAvailable() }
            val installsBlocked = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                !context.packageManager.canRequestPackageInstalls()
            when {
                !hasRoot && installsBlocked -> {
                    Toast.makeText(context, R.string.ci_update_install_permission, Toast.LENGTH_LONG).show()
                    context.startActivity(Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        android.net.Uri.parse("package:${context.packageName}")))
                }
                Build.VERSION.SDK_INT <= Build.VERSION_CODES.P &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED -> {
                    pendingInstall = true
                    storagePermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                }
                else -> viewModel.installReleaseUpdate()
            }
        }
    }

    val mainPagerState = LocalMainPagerState.current
    // 点「内嵌 LKM 有可用更新」或「需要更新内核」横幅：直接按安装页「直接安装」默认参数开刷；
    // 条件不满足（安全模式、越狱模式、无 root、KMI/分区未知等）则提示原因并回退安装页。
    var lkmQuickUpdateInProgress by remember { mutableStateOf(false) }
    val onLkmUpdateClick: () -> Unit = {
        if (!lkmQuickUpdateInProgress) {
            lkmQuickUpdateInProgress = true
            scope.launch {
                try {
                    val result = loadingDialog.withLoading {
                        prepareLkmQuickUpdate(
                            isSafeMode = state.isSafeMode,
                            isLateLoadMode = state.isLateLoadMode,
                            lkmMode = state.lkmMode,
                            isLkmBundled = state.isLkmBundled,
                        )
                    }
                    when (result) {
                        is LkmQuickUpdateResult.Ready ->
                            navigator.push(Route.Flash(result.flashIt))
                        is LkmQuickUpdateResult.Fallback -> {
                            Toast.makeText(context, result.reason.messageRes, Toast.LENGTH_SHORT).show()
                            navigator.push(Route.Install())
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                    Toast.makeText(
                        context,
                        R.string.lkm_quick_update_fallback_probe_failed,
                        Toast.LENGTH_SHORT,
                    ).show()
                    navigator.push(Route.Install())
                } finally {
                    lkmQuickUpdateInProgress = false
                }
            }
        }
    }
    val actions = HomeActions(
        onInstallClick = { navigator.push(Route.Install()) },
        onLkmUpdateClick = onLkmUpdateClick,
        onSuperuserClick = { mainPagerState.animateToPage(BottomBarDestination.SuperUser.ordinal) },
        onModuleClick = { mainPagerState.animateToPage(BottomBarDestination.Module.ordinal) },
        onKpmClick = { navigator.push(Route.Kpm) },
        onOpenUrl = uriHandler::openUri,
        onReleaseUpdateClick = { startUpdate() },
        onReleaseUpdatePreload = { viewModel.prewarmReleaseUpdate() },
        onOpenVersionSpoof = { navigator.push(Route.VersionSpoof) },
        onOpenAi = { navigator.push(Route.AiAssistant) },
        onOpenDonate = { navigator.push(Route.Donate) },
        // 「接着进行」直接回到具体专题的下一步；没有进行中的就去看刚完成的专栏详情。
        onOpenHideEnv = {
            val running = ColumnProgressStore.latest()
            if (running != null) {
                navigator.push(Route.ColumnWizard(running.columnId, running.topicId, running.nextStepId))
            } else {
                ColumnProgressStore.recentDone()?.let { navigator.push(Route.ModuleColumn(it.columnId)) }
            }
        },
        onOpenModuleStore = { navigator.push(Route.ModuleRepo()) },
        onJailbreakClick = {
            loadingDialog.showLoading()
            context.startService(Intent(context, MagicaService::class.java))
            // Manager will be force-stopped and restarted by late-load on success.
            // If that doesn't happen within timeout, jailbreak likely failed.
            scope.launch(Dispatchers.IO) {
                delay(30_000.milliseconds)
                withContext(Dispatchers.Main) {
                    loadingDialog.hide()
                    Toast.makeText(context, R.string.jailbreak_timeout, Toast.LENGTH_LONG).show()
                }
            }
        },
    )

    val pageVisible = com.sukisu.ultra.ai.LocalAiAmbientVisible.current && isCurrentPage
    androidx.compose.runtime.CompositionLocalProvider(
        com.sukisu.ultra.ai.LocalAiAmbientVisible provides pageVisible,
    ) {
        when (LocalUiMode.current) {
            UiMode.Miuix -> HomePagerMiuix(
                state = state,
                actions = actions,
                bottomInnerPadding = bottomInnerPadding,
                isCurrentPage = isCurrentPage,
            )

            UiMode.Material -> HomePagerMaterial(
                state = state,
                actions = actions,
                bottomInnerPadding = bottomInnerPadding,
            )
        }
    }
}

@Composable
private fun HomeLoadingContent(
    state: HomeLoadState,
    bottomInnerPadding: Dp,
    onRetry: () -> Unit,
) {
    // 原始错误细节只进日志，不直接上屏（界面用通用失败文案兜底）。
    LaunchedEffect(state.error) {
        state.error?.let { android.util.Log.w("HomeScreen", "home load failed: $it") }
    }
    Column(
        modifier = Modifier.fillMaxSize().padding(bottom = bottomInnerPadding).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        when (LocalUiMode.current) {
            UiMode.Material -> if (state.isRefreshing) {
                androidx.compose.material3.LoadingIndicator()
            } else {
                androidx.compose.material3.Text(stringResource(R.string.operation_failed))
                androidx.compose.material3.TextButton(onClick = onRetry) {
                    androidx.compose.material3.Text(stringResource(R.string.network_retry))
                }
            }

            UiMode.Miuix -> if (state.isRefreshing) {
                top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator()
            } else {
                top.yukonga.miuix.kmp.basic.Text(stringResource(R.string.operation_failed))
                top.yukonga.miuix.kmp.basic.TextButton(
                    text = stringResource(R.string.network_retry),
                    onClick = onRetry,
                )
            }
        }
    }
}
