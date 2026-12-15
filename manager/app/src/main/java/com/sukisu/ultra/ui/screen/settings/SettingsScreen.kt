package com.sukisu.ultra.ui.screen.settings

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sukisu.ultra.ui.viewmodel.sharedSettingsViewModel
import com.sukisu.ultra.ui.LocalUiMode
import com.sukisu.ultra.ui.UiMode
import com.sukisu.ultra.ui.navigation3.Navigator
import com.sukisu.ultra.ui.navigation3.Route
import com.sukisu.ultra.ui.viewmodel.MainActivityViewModel
import com.sukisu.ultra.ui.viewmodel.MainPagerConfig
import com.sukisu.ultra.ui.viewmodel.SettingsViewModel
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.component.miuix.miuixGlassDialogMotion
import com.sukisu.ultra.ui.component.miuix.miuixGlassDialogSurface
import top.yukonga.miuix.kmp.basic.Button as MiuixButton
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.basic.TextButton as MiuixTextButton
import top.yukonga.miuix.kmp.overlay.OverlayDialog

private const val NYAZYGISK_GITHUB_URL = "https://github.com/HSSkyBoy/NyaZygisk"
private const val NYAZYGISK_TELEGRAM_URL = "https://t.me/nyazygisk"

/**
 * 锚点所在的页面 → 对应的路由。一级页（外观与语言）不换页，其余各自 push 到二级页。
 */
internal fun settingsRouteFor(page: SettingsPage): Route = when (page) {
    SettingsPage.APPEARANCE -> Route.Settings
    SettingsPage.MODULE -> Route.ModuleSettings
    SettingsPage.ROOT_SECURITY -> Route.RootSecurity
    SettingsPage.MAINTENANCE -> Route.Maintenance
    SettingsPage.ABOUT -> Route.About
}

/**
 * 设置项的所有回调。一级页与三个二级页共用这一份，避免每个页面各拼一遍。
 */
@Composable
fun rememberSettingsScreenActions(navigator: Navigator): SettingsScreenActions {
    val context = LocalContext.current
    val viewModel = sharedSettingsViewModel()
    var showBuiltinZygiskRecommendDialog by rememberSaveable { mutableStateOf(false) }
    val actions = SettingsScreenActions(
        onSetCheckUpdate = viewModel::setCheckUpdate,
        onSetCheckModuleUpdate = viewModel::setCheckModuleUpdate,
        onSetAutoDeleteModuleZip = viewModel::setAutoDeleteModuleZip,
        onSetAutoDeleteUpdateApk = viewModel::setAutoDeleteUpdateApk,
        onOpenTheme = { navigator.push(Route.ColorPalette()) },
        onOpenThemeStore = { navigator.push(Route.ThemeStore()) },
        onSetUiModeIndex = { index ->
            viewModel.setUiMode(if (index == 0) UiMode.Miuix.value else UiMode.Material.value)
        },
        onOpenProfileTemplate = { navigator.push(Route.AppProfileTemplate) },
        onSetLanguage = { tag -> viewModel.setLanguage(context, tag) },
        onSetSuCompatMode = viewModel::setSuCompatMode,
        onSetKernelUmountEnabled = viewModel::setKernelUmountEnabled,
        onSetSelinuxHideEnabled = viewModel::setSelinuxHideEnabled,
        onSetAvcSpoofEnabled = viewModel::setAvcSpoofEnabled,
        onSetMountHideEnabled = viewModel::setMountHideEnabled,
        onSetSulogEnabled = viewModel::setSulogEnabled,
        onSetAdbRootEnabled = viewModel::setAdbRootEnabled,
        onSetShellSuAdbOnlyEnabled = viewModel::setShellSuAdbOnlyEnabled,
        onSetDefaultUmountModules = viewModel::setDefaultUmountModules,
        onSetEnableWebDebugging = viewModel::setEnableWebDebugging,
        onSetAutoJailbreak = viewModel::setAutoJailbreak,
        onSetModuleContributionEnabled = viewModel::setModuleContributionEnabled,
        onSetUseSoftReboot = viewModel::setUseSoftReboot,
        onSetBuiltinZygisk = { enabled ->
            if (enabled) {
                showBuiltinZygiskRecommendDialog = true
            } else {
                viewModel.setBuiltinZygisk(false)
            }
        },
        onDismissBuiltinZygiskFailure = viewModel::dismissBuiltinZygiskFailure,
        onOpenModuleUpload = { navigator.push(Route.ModuleUpload) },
        onOpenAbout = { navigator.push(Route.About) },
        onOpenTools = { navigator.push(Route.Tool) },
        onOpenSusfsConfig = { navigator.push(Route.SuSFS()) },
        onOpenBackup = { navigator.push(Route.Backup) },
        onOpenPackageRename = { navigator.push(Route.PackageRename) },
        onOpenExtensions = { navigator.push(Route.Extensions) },
        onOpenBuiltinZygisk = { navigator.push(Route.BuiltinZygisk) },
        onSetProxyMode = viewModel::setProxyMode,
        onSetProxyPinnedId = viewModel::setProxyPinnedId,
        onTestProxies = { viewModel.testProxies(force = true) },
        onEnsureProxyTested = viewModel::ensureProxyTested,
        onOpenProxySettings = { navigator.push(Route.ProxySettings) },
        onOpenModuleSettings = { navigator.push(Route.ModuleSettings) },
        onOpenRootSecurity = { navigator.push(Route.RootSecurity) },
        onOpenMaintenance = { navigator.push(Route.Maintenance) },
        onOpenSearch = { navigator.push(Route.SettingsSearch) },
    )

    if (showBuiltinZygiskRecommendDialog) {
        BuiltinZygiskRecommendDialog(
            onDismiss = { showBuiltinZygiskRecommendDialog = false },
            onConfirm = {
                showBuiltinZygiskRecommendDialog = false
                viewModel.setBuiltinZygisk(true)
            },
        )
    }

    return actions
}

@Composable
private fun BuiltinZygiskRecommendDialog(
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val uriHandler = LocalUriHandler.current
    val title = stringResource(R.string.builtin_zygisk_recommend_title)
    val message = stringResource(R.string.builtin_zygisk_recommend_message)
    val githubLabel = stringResource(R.string.builtin_zygisk_recommend_github)
    val telegramLabel = stringResource(R.string.builtin_zygisk_recommend_telegram)
    val continueLabel = stringResource(R.string.builtin_zygisk_recommend_continue)
    val cancelLabel = stringResource(R.string.cancel)

    when (LocalUiMode.current) {
        UiMode.Miuix -> OverlayDialog(
            show = true,
            title = title,
            surface = miuixGlassDialogSurface(),
            motion = miuixGlassDialogMotion(),
            onDismissRequest = onDismiss,
            content = {
                // 左右留白交给 OverlayDialog 自己的 insideMargin（24dp），这里再补 24dp
                // 会变成 48dp，比其他弹窗明显更窄——上一版就是多加了这一层。
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    MiuixText(message)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        // 上排两个链接按钮与下排两个操作按钮同高，整块按钮区才像一张网格。
                        MiuixTextButton(
                            text = githubLabel,
                            onClick = { uriHandler.openUri(NYAZYGISK_GITHUB_URL) },
                            modifier = Modifier.weight(1f),
                            minHeight = 48.dp,
                            insideMargin = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                        )
                        MiuixTextButton(
                            text = telegramLabel,
                            onClick = { uriHandler.openUri(NYAZYGISK_TELEGRAM_URL) },
                            modifier = Modifier.weight(1f),
                            minHeight = 48.dp,
                            insideMargin = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                        )
                    }
                    // 取消与继续做成等宽并排的两个大按钮（与 AI 助手「选择模型」弹窗同一套排法）：
                    // 之前 SpaceBetween 把两个按钮推到两端、宽度还随文字长短变化，看着一高一矮不对称。
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        MiuixTextButton(
                            text = cancelLabel,
                            onClick = onDismiss,
                            modifier = Modifier.weight(1f),
                            // 两个按钮统一 48dp 高、同样的内边距，左右才真正等高（默认内边距下
                            // 灰色按钮 46dp、蓝色按钮 50dp，并排会差一两个像素）。
                            minHeight = 48.dp,
                            insideMargin = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                        )
                        MiuixButton(
                            onClick = onConfirm,
                            modifier = Modifier.weight(1f),
                            minHeight = 48.dp,
                            insideMargin = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                            colors = ButtonDefaults.buttonColorsPrimary(),
                        ) {
                            MiuixText(
                                text = continueLabel,
                                style = MiuixTheme.textStyles.button,
                            )
                        }
                    }
                }
            },
        )

        UiMode.Material -> AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(title) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(message)
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        TextButton(onClick = { uriHandler.openUri(NYAZYGISK_GITHUB_URL) }) { Text(githubLabel) }
                        TextButton(onClick = { uriHandler.openUri(NYAZYGISK_TELEGRAM_URL) }) { Text(telegramLabel) }
                    }
                }
            },
            // Material 的 AlertDialog 自带左右两个按钮槽位，这里只把确认按钮从
            // 色调较弱的 FilledTonalButton 换成主色 Button，和 Miuix 版保持一致。
            confirmButton = { Button(onClick = onConfirm) { Text(continueLabel) } },
            dismissButton = { TextButton(onClick = onDismiss) { Text(cancelLabel) } },
        )
    }
}

@Composable
fun SettingPager(
    navigator: Navigator,
    bottomInnerPadding: Dp,
    isCurrentPage: Boolean = true,
) {
    val viewModel = sharedSettingsViewModel()
    val activityOwner = LocalActivity.current as? ViewModelStoreOwner
    val mainViewModel: MainActivityViewModel = if (activityOwner != null) {
        viewModel(viewModelStoreOwner = activityOwner)
    } else {
        viewModel()
    }
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val pageRequest by mainViewModel.pageRequest.collectAsStateWithLifecycle()
    val rawRequest = pageRequest?.takeIf {
        it.page == MainPagerConfig.LAST_PAGE_INDEX && isCurrentPage
    }
    val latestIsCurrentPage by rememberUpdatedState(isCurrentPage)
    val initialResumeHandled = rememberSaveable { mutableStateOf(false) }

    // 锚点可能指向二级页。这里先解析，命中二级页就直接跳过去并把锚点交给它，
    // 否则请求会挂在设置页永远消费不到（push 之后 isCurrentPage 已是 false）。
    LaunchedEffect(rawRequest?.token) {
        val request = rawRequest ?: return@LaunchedEffect
        val anchor = SettingsSection.normalize(request.section)
        when (val target = SettingsSection.pageFor(anchor)) {
            SettingsPage.APPEARANCE -> Unit
            // 「关于」页没有滚动高亮机制，只需要跳过去
            SettingsPage.ABOUT -> {
                mainViewModel.consumePageRequest(request.token)
                navigator.push(Route.About)
            }
            else -> {
                SettingsHighlight.request(anchor)
                mainViewModel.consumePageRequest(request.token)
                navigator.push(settingsRouteFor(target))
            }
        }
    }

    // 只有落在一级页的锚点才继续往下传，二级页的已经在上面的 effect 里消化掉。
    val sectionRequest = rawRequest?.takeIf {
        SettingsSection.pageFor(SettingsSection.normalize(it.section)) == SettingsPage.APPEARANCE
    }

    LaunchedEffect(isCurrentPage) {
        if (isCurrentPage) {
            viewModel.refresh()
            // 代理列表原本只在 ViewModel init 时读一次，远程下发项变了就得杀进程才能刷新；
            // 每次切回设置页顺带重读一遍，空态文案里的「重进本页」才真的成立。
            viewModel.refreshProxyEntries()
        }
    }

    LifecycleResumeEffect(Unit) {
        if (initialResumeHandled.value && latestIsCurrentPage) {
            viewModel.refresh()
        }
        initialResumeHandled.value = true
        onPauseOrDispose { }
    }

    val actions = rememberSettingsScreenActions(navigator)

    when (LocalUiMode.current) {
        UiMode.Miuix -> SettingPagerMiuix(
            uiState = uiState,
            actions = actions,
            bottomInnerPadding = bottomInnerPadding,
            isCurrentPage = isCurrentPage,
            sectionRequest = sectionRequest,
            onSectionConsumed = { token -> mainViewModel.consumePageRequest(token) },
        )
        UiMode.Material -> SettingPagerMaterial(
            uiState = uiState,
            actions = actions,
            bottomInnerPadding = bottomInnerPadding,
            sectionRequest = sectionRequest,
            onSectionConsumed = { token -> mainViewModel.consumePageRequest(token) },
        )
    }
}
