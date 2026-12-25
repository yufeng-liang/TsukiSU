package com.sukisu.ultra.ui.screen.settings

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sukisu.ultra.data.repository.isSoftRebootPreferred
import com.sukisu.ultra.ui.LocalUiMode
import com.sukisu.ultra.ui.UiMode
import com.sukisu.ultra.ui.component.rebootlistpopup.rememberRebootAction
import com.sukisu.ultra.ui.navigation3.Navigator
import com.sukisu.ultra.ui.navigation3.Route
import com.sukisu.ultra.ui.screen.flash.FlashIt
import com.sukisu.ultra.ui.screen.settings.zygisknext.ZYGISK_NEXT_MODULE_ID
import com.sukisu.ultra.ui.screen.settings.zygisknext.ZygiskNextCallbacks
import com.sukisu.ultra.ui.viewmodel.sharedSettingsViewModel
import com.sukisu.ultra.ui.viewmodel.sharedZygiskNextViewModel

/**
 * 「Root 与安全」二级页：临时 Root、SU 兼容、内核级卸载、四种伪装、SU 日志、ADB Root、Shell 限制、软重启、Zygisk Next 推荐下载栏、更换包名、自动越狱。
 */
@Composable
fun RootSecurityScreen(navigator: Navigator) {
    val viewModel = sharedSettingsViewModel()
    // 本页展示内核 feature 相关开关，进来时补一次刷新（VM 内部按 1.5s 窗口合并重复请求）。
    LaunchedEffect(Unit) { viewModel.refresh() }
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val actions = rememberSettingsScreenActions(navigator)
    // 从设置搜索或 AI 助手带锚点进来/切回本页时自动接收新请求；高亮结束后清掉，避免残留。
    val (highlightAnchor, onHighlightConsumed) = rememberSettingsHighlight(SettingsPage.ROOT_SECURITY)

    val zygiskNextViewModel = sharedZygiskNextViewModel()
    val zygiskNextState by zygiskNextViewModel.uiState.collectAsStateWithLifecycle()
    // 从刷入页返回、应用回前台时重读模块列表与待重启目录，保证「已刷入未重启 / 已生效」及时切换。
    LifecycleResumeEffect(Unit) {
        zygiskNextViewModel.refreshDeviceState()
        onPauseOrDispose { }
    }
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

    SettingsAnchorRegistry {
        when (LocalUiMode.current) {
            UiMode.Miuix -> RootSecurityMiuix(
                uiState = uiState,
                actions = actions,
                zygiskNextState = zygiskNextState,
                zygiskNextCallbacks = zygiskNextCallbacks,
                onBack = { navigator.pop() },
                highlightAnchor = highlightAnchor,
                onHighlightConsumed = onHighlightConsumed,
            )
            UiMode.Material -> RootSecurityMaterial(
                uiState = uiState,
                actions = actions,
                zygiskNextState = zygiskNextState,
                zygiskNextCallbacks = zygiskNextCallbacks,
                onBack = { navigator.pop() },
                highlightAnchor = highlightAnchor,
                onHighlightConsumed = onHighlightConsumed,
            )
        }
    }
}