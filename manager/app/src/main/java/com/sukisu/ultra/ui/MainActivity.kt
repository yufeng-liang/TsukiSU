package com.sukisu.ultra.ui

import android.annotation.SuppressLint
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import coil.compose.AsyncImage
import coil.request.ImageRequest
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.sukisu.ultra.ui.component.splash.SplashGate
import com.sukisu.ultra.ui.component.splash.SplashScreen
import com.sukisu.ultra.ui.theme.LocalAppBackgroundBackdrop
import com.sukisu.ultra.ui.theme.LocalAppSettings
import com.sukisu.ultra.ui.theme.MaterialExpressivePalette
import com.sukisu.ultra.ui.theme.LocalBackgroundImagePath
import com.sukisu.ultra.ui.theme.LocalCardBackgroundAlpha
import com.sukisu.ultra.ui.theme.appearanceImageEffects
import com.sukisu.ultra.ui.theme.LocalDynamicWallpaperActive
import com.sukisu.ultra.ui.theme.LocalDynamicWallpaperFrameBackdrop
import java.io.File
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults.flingBehavior
import androidx.compose.foundation.pager.PagerDefaults.pageNestedScrollConnection
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.ViewCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import com.sukisu.ultra.ui.util.isSystemBarInsetsPassthrough
import com.sukisu.ultra.ui.util.stabilizeSystemBarInsets
import androidx.navigationevent.compose.rememberNavigationEventState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import com.sukisu.ultra.Natives
import com.sukisu.ultra.ui.component.bottombar.BottomBar
import com.sukisu.ultra.ui.component.bottombar.GlassNavigationRailMiuix
import com.sukisu.ultra.ui.component.bottombar.LocalRailCenterObstructionStart
import com.sukisu.ultra.ui.component.bottombar.MainPagerState
import com.sukisu.ultra.ui.component.bottombar.NavigationBadgeState
import com.sukisu.ultra.ui.component.bottombar.SideRail
import com.sukisu.ultra.ui.component.bottombar.rememberMainPagerState
import com.sukisu.ultra.ui.component.PostInstallModuleShareSheet
import com.sukisu.ultra.ui.component.bottombar.rememberGlassNavigationRailMiuixState
import com.sukisu.ultra.ui.component.bottombar.useNavigationRail
import com.sukisu.ultra.ui.component.miuix.isAppGlassEffectAvailable
import com.sukisu.ultra.ui.component.miuix.TopAppBar
import com.sukisu.ultra.ui.component.FloatingTopBarPill
import com.sukisu.ultra.ui.component.floatingTopBarPillColor
import com.sukisu.ultra.ui.kernelFlash.KernelFlashScreen
import com.sukisu.ultra.ui.navigation3.IntentDispatcher
import com.sukisu.ultra.ui.navigation3.LocalNavigator
import com.sukisu.ultra.ui.navigation3.Navigator
import com.sukisu.ultra.ui.navigation3.Route
import com.sukisu.ultra.ui.navigation3.rememberNavigator
import com.sukisu.ultra.ui.screen.about.AboutScreen
import com.sukisu.ultra.ui.screen.donate.DonateScreen
import com.sukisu.ultra.ui.screen.fastbootrescue.FastbootRescueScreen
import com.sukisu.ultra.ui.screen.safemoderescue.SafeModeRescueScreen
import com.sukisu.ultra.ui.screen.install.InstallGuideScreen
import com.sukisu.ultra.ai.AiTopBarMode
import com.sukisu.ultra.ai.AiFloatingBarBackground
import com.sukisu.ultra.ai.LocalAiFloatingBarBackground
import com.sukisu.ultra.ai.AiFloatingTopBar
import com.sukisu.ultra.ai.LocalAiFloatingTopBar
import com.sukisu.ultra.ai.LocalAiTopBarMode
import com.sukisu.ultra.ai.AiFloatingPill
import com.sukisu.ultra.ai.LocalAiFloatingPill
import com.sukisu.ultra.ai.LocalAiHostBackdrop
import com.sukisu.ultra.ai.LocalAiEnableBlur
import com.sukisu.ultra.ai.LocalAiTopBarPillFade
import com.sukisu.ultra.ai.LocalAiAmbientVisible
import com.sukisu.ultra.ai.LocalAiProgressiveBlur
import com.sukisu.ultra.ui.component.miuix.GlassBackdropHolder
import com.sukisu.ultra.ui.component.miuix.LocalGlassBackdropHolder
import com.sukisu.ultra.ui.component.miuix.LocalNavBackdropGate
import com.sukisu.ultra.ai.api.AiFeatureBridge
import com.sukisu.ultra.ai.host.ManagerAiTarget
import com.sukisu.ultra.ai.api.AiNavigationTarget
import com.sukisu.ultra.ui.screen.appicon.AppIconScreen
import com.sukisu.ultra.ui.screen.customtext.CustomTextScreen
import com.sukisu.ultra.ui.screen.account.AccountScreen
import com.sukisu.ultra.ui.screen.themestore.ThemeStoreScreen
import com.sukisu.ultra.ui.screen.themestore.ThemeStoreSourcesScreen
import com.sukisu.ultra.ui.util.LocalCustomTexts
import com.sukisu.ultra.ui.screen.appprofile.AppProfileScreen
import com.sukisu.ultra.ui.screen.backgroundcrop.BackgroundCropScreen
import com.sukisu.ultra.ui.screen.colorpalette.AdaptiveThemeBuilderScreen
import com.sukisu.ultra.ui.screen.colorpalette.ColorPaletteScreen
import com.sukisu.ultra.ui.screen.appearanceoverlay.AppearanceOverlayScreen
import com.sukisu.ultra.ui.screen.dynamicmanagers.DynamicManagersScreen
import com.sukisu.ultra.ui.screen.pkgrename.PackageRenameScreen
import com.sukisu.ultra.ui.screen.extensions.ExtensionsScreen
import com.sukisu.ultra.ui.screen.extensions.CpuSpoofScreen
import com.sukisu.ultra.ui.screen.extensions.VersionSpoofScreen
import com.sukisu.ultra.ui.screen.executemoduleaction.ExecuteModuleActionScreen
import com.sukisu.ultra.ui.screen.flash.FlashScreen
import com.sukisu.ultra.ui.screen.home.HomePager
import com.sukisu.ultra.ui.screen.home.ManagerUpdateController
import com.sukisu.ultra.ui.screen.home.UpdateProgressOverlay
import com.sukisu.ultra.ui.screen.install.InstallScreen
import com.sukisu.ultra.ui.screen.kernelmodules.KernelModuleInstallerScreen
import com.sukisu.ultra.ui.screen.kpm.KpmScreen
import com.sukisu.ultra.ui.screen.module.ModulePager
import com.sukisu.ultra.ui.screen.module.ModulePostInstallShareViewModel
import com.sukisu.ultra.ui.screen.modulerepo.ColumnWizardScreen
import com.sukisu.ultra.ui.screen.modulerepo.ModuleColumnLoading
import com.sukisu.ultra.ui.screen.modulerepo.ModuleColumnScreen
import com.sukisu.ultra.ui.screen.modulerepo.ModuleRepoDetailScreen
import com.sukisu.ultra.ui.screen.modulerepo.ModuleRepoScreen
import com.sukisu.ultra.ui.screen.modulerepo.rememberColumnById
import com.sukisu.ultra.ui.screen.scriptrun.ScriptRunScreen
import com.sukisu.ultra.ui.screen.settings.SettingPager
import com.sukisu.ultra.ui.screen.settings.ProxySettingsScreen
import com.sukisu.ultra.ui.screen.settings.MaintenanceScreen
import com.sukisu.ultra.ui.screen.settings.ModuleSettingsScreen
import com.sukisu.ultra.ui.screen.settings.RootSecurityScreen
import com.sukisu.ultra.ui.screen.settings.SettingsHighlight
import com.sukisu.ultra.ui.screen.settings.SettingsPage
import com.sukisu.ultra.ui.screen.settings.SettingsSearchScreen
import com.sukisu.ultra.ui.screen.settings.SettingsScreenActions
import com.sukisu.ultra.ui.screen.settings.SettingsSection
import com.sukisu.ultra.ui.screen.settings.settingsRouteFor
import com.sukisu.ultra.ui.component.bottombar.BottomBarDestination
import com.sukisu.ultra.ui.screen.settings.backup.BackupScreen
import com.sukisu.ultra.ui.screen.settings.tools.ToolsScreen
import com.sukisu.ultra.ui.screen.sulog.SulogScreen
import com.sukisu.ultra.ui.screen.superuser.SuperUserPager
import com.sukisu.ultra.ui.screen.susfs.SuSFSScreen
import com.sukisu.ultra.ui.screen.template.AppProfileTemplateScreen
import com.sukisu.ultra.ui.screen.templateeditor.TemplateEditorScreen
import com.sukisu.ultra.ui.screen.umountmanager.UmountManagerScreen
import com.sukisu.ultra.ui.screen.upload.CommentVerifyScreen
import com.sukisu.ultra.ui.screen.upload.ModuleUploadHistoryScreen
import com.sukisu.ultra.ui.screen.upload.ModuleUploadScreen
import com.sukisu.ultra.ui.screen.upload.ModuleUploadViewModel
import com.sukisu.ultra.ui.screen.upload.MyCommentsScreen
import com.sukisu.ultra.ui.theme.AiAssistantMaterialTheme
import com.sukisu.ultra.ui.theme.KernelSUTheme
import com.sukisu.ultra.ui.theme.isInDarkTheme
import com.sukisu.ultra.ui.theme.LocalColorMode
import com.sukisu.ultra.ui.theme.LocalEnableBlur
import com.sukisu.ultra.ui.theme.LocalEnableFloatingBottomBar
import com.sukisu.ultra.ui.theme.LocalEnableFloatingBottomBarBlur
import com.sukisu.ultra.ui.theme.LocalEnableNavigationBadge
import com.sukisu.ultra.ui.theme.LocalEnableProgressiveBlur
import com.sukisu.ultra.ui.theme.LocalModuleDescriptionMaxLines
import com.sukisu.ultra.ui.util.AospBackgroundTransition
import com.sukisu.ultra.ui.util.AospTransition
import com.sukisu.ultra.ui.util.BackgroundNavTransition
import com.sukisu.ultra.ui.util.BlurredBar
import com.sukisu.ultra.ui.util.ImageStorage
import com.sukisu.ultra.ui.util.KsuCli
import com.sukisu.ultra.ui.util.LocaleHelper
import com.sukisu.ultra.ui.util.MiuixDefaultKeepCovered
import com.sukisu.ultra.ui.util.NavTransitionStyle
import com.sukisu.ultra.ui.util.ThemeTrialManager
import com.sukisu.ultra.ui.util.getSuperuserCount
import com.sukisu.ultra.ui.util.install
import com.sukisu.ultra.ui.util.rememberBackdropWithAppBackground
import com.sukisu.ultra.ui.util.rememberContentReady
import com.sukisu.ultra.ui.viewmodel.ColumnWizardViewModel
import com.sukisu.ultra.ui.viewmodel.MainActivityViewModel
import com.sukisu.ultra.ui.viewmodel.MainPagerConfig
import com.sukisu.ultra.ui.viewmodel.ModuleViewModel
import com.sukisu.ultra.ui.viewmodel.SettingsViewModel
import com.sukisu.ultra.ui.viewmodel.SuperUserViewModel
import kotlin.math.roundToInt
import com.sukisu.ultra.ui.component.background.DynamicWallpaperBackground
import com.sukisu.ultra.ui.component.background.DynamicWallpaperFit
import com.sukisu.ultra.ui.component.background.DynamicWallpaperTransform
import com.sukisu.ultra.ui.screen.dynamicwallpaper.DynamicWallpaperScreen
import com.sukisu.ultra.ui.theme.LocalTopBarPillFade
import com.sukisu.ultra.ui.theme.LocalTopBarStyle
import com.sukisu.ultra.ui.theme.TopBarStyle
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassNavigationRailState
import top.yukonga.miuix.kmp.nav.core.NavCornerClipMode
import top.yukonga.miuix.kmp.nav.core.NavDisplay
import top.yukonga.miuix.kmp.nav.core.NavDisplayEffects
import top.yukonga.miuix.kmp.nav.core.rememberNavSystemCornerRadius
import top.yukonga.miuix.kmp.nav.transition.NavSwipeDirection
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.squircle.LocalSquircleEnabled
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.PagerNavigationSpringSpec
import androidx.core.graphics.drawable.toDrawable
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.util.stableSystemBars
import com.sukisu.ultra.ui.util.stableStatusBarsPadding
import com.sukisu.ultra.ui.util.stableSystemBarsForVisualComponents


class MainActivity : ComponentActivity() {
    private val intentChannel = Channel<Intent>(capacity = Channel.BUFFERED)

    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(LocaleHelper.wrap(newBase))
    }

    @SuppressLint("UnusedMaterial3ScaffoldPaddingParameter")
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        if (ThemeTrialManager.isActive(this)) {
            ViewModelProvider(this)[SettingsViewModel::class.java]
                .restoreThemeTrial(this, taskId)
        } else {
            ThemeTrialManager.cleanupOrphan(this)
        }

        val isManager = Natives.isManager
        if (isManager && Natives.kernelUAPIVersion == Natives.managerUAPIVersion) install()

        if (savedInstanceState == null) intent?.let { intentChannel.trySend(it) }

        // 启动页每个进程只播一次。桌面图标每次点击都会新建一个 Activity 实例（默认 standard 启动模式），
        // 新实例没有 savedInstanceState，组合里的 rememberSaveable 带不回「已播过」，于是切回前台就重播。
        // 判定放在进程级闸门里：进程内播过、或本次是带着保存状态重建（配置变更 / 后台被杀后恢复）都不再播。
        val showSplash = SplashGate.shouldShow(savedInstanceState != null)
        if (showSplash) SplashGate.markShown()

        setContent {
            // 沉浸式看图会在 Dialog 窗口里隐藏状态栏，而系统栏显隐是整块屏幕的全局状态：状态栏隐藏期间，
            // Activity 窗口收到的实时 WindowInsets 里 statusBars 会变成 0 —— 不仅页面里显式读 insets 的地方会变，
            // MIUIX TopAppBar 这种库内部写死 WindowInsets.systemBars 的组件也会跟着变矮，页面高度就跳一下。
            // 在内容视图入口把系统栏 insets 改写成「一直显示时的大小」（*IgnoringVisibility），键盘 ime 等其余类型
            // 保持实时；ViewGroup 会把改写后的 insets 继续分发给子 View（ComposeView），整棵树拿到的都稳定。
            // API 30 以下 stabilizeSystemBarInsets 原样返回（对应地，看图在低版本不隐藏状态栏）。
            val composeView = LocalView.current
            DisposableEffect(composeView) {
                val contentRoot = composeView.rootView.findViewById<View>(android.R.id.content)
                if (contentRoot != null) {
                    ViewCompat.setOnApplyWindowInsetsListener(contentRoot) { view, insets ->
                        if (isSystemBarInsetsPassthrough(view.rootView)) insets else stabilizeSystemBarInsets(insets)
                    }
                }
                onDispose {
                    contentRoot?.let { ViewCompat.setOnApplyWindowInsetsListener(it, null) }
                }
            }

            val viewModel = viewModel<MainActivityViewModel>()
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            val selectedMainPage by viewModel.selectedMainPage.collectAsStateWithLifecycle()
            val postInstallShareViewModel: ModulePostInstallShareViewModel = viewModel()
            val postInstallShareState by postInstallShareViewModel.uiState.collectAsStateWithLifecycle()
            val appSettings = uiState.appSettings
            val uiMode = uiState.uiMode
            val darkMode = appSettings.colorMode.isDark || (appSettings.colorMode.isSystem && isSystemInDarkTheme())

            // Pick up launcher wallpaper changes while the "use system wallpaper" option is on.
            LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
                viewModel.refreshSystemWallpaper()
                // Also covers a mode change that happened while the app was in the background.
                viewModel.syncAdaptiveTheme(darkMode)
                // 重启后回到 App：检查上次开机安装的模块里有没有尚未收录的，弹底部分享卡片。
                postInstallShareViewModel.checkAfterResume()
            }

            // Adaptive theme packages carry a light and a dark half; swap them with the effective
            // light/dark mode (system-following or a forced app mode).
            LaunchedEffect(darkMode) {
                viewModel.syncAdaptiveTheme(darkMode)
            }

            DisposableEffect(darkMode) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(
                        android.graphics.Color.TRANSPARENT,
                        android.graphics.Color.TRANSPARENT
                    ) { darkMode },
                    navigationBarStyle = SystemBarStyle.auto(
                        android.graphics.Color.TRANSPARENT,
                        android.graphics.Color.TRANSPARENT
                    ) { darkMode },
                )
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    window.isNavigationBarContrastEnforced = false
                }
                onDispose { }
            }

            LaunchedEffect(darkMode) {
                window.setBackgroundDrawable(
                    getColor(if (darkMode) android.R.color.background_dark else android.R.color.background_light).toDrawable()
                )
            }

            val navigator = rememberNavigator(Route.Main)
            val context = LocalContext.current
            val uriHandler = LocalUriHandler.current
            val systemDensity = LocalDensity.current
            val density = remember(systemDensity, uiState.pageScale) {
                Density(systemDensity.density * uiState.pageScale, systemDensity.fontScale)
            }
            // Bars sample the page backdrop, which is transparent wherever the page paints nothing.
            // Blurring that reads as black, so over a custom background they also need the wallpaper:
            // capture it here, where only the background image is drawn, and combine it underneath.
            val appBackgroundBackdrop = rememberLayerBackdrop()
            // 渐进模糊只是风格，必须服从「模糊」总开关；否则关掉模糊后仍会去录壁纸层。
            val progressiveBlurActive = uiState.enableBlur &&
                uiState.enableProgressiveBlur &&
                isRuntimeShaderSupported()
            // The dynamic renderer can fail (codec or GPU); fall back to the static poster
            // until the user picks another file.
            var dynamicWallpaperFailed by remember(
                uiState.dynamicWallpaperPath,
                uiState.dynamicWallpaperUpdatedAt,
            ) {
                mutableStateOf(false)
            }
            val hasDynamicWallpaper = uiState.dynamicWallpaperPath.isNotEmpty() && !dynamicWallpaperFailed
            // Capture only a still custom background for the bar blur. A live WebView must never
            // enter a Compose backdrop layer: some MIUI/HyperOS WebViews crash while their surface
            // is recorded (before the first frame), and because the background is persisted the app
            // restarts in a loop. A dynamic wallpaper is handled through frame snapshots instead
            // (see frameBackdropActive below), not through this capture.
            val captureAppBackground = uiState.customBackgroundUri.isNotEmpty() &&
                !hasDynamicWallpaper &&
                ((uiMode == UiMode.Miuix && uiState.enableBlur) || progressiveBlurActive)
            // A live dynamic WebView can never enter a backdrop layer (vendor WebViews crash
            // while their surface is recorded), so the renderer exports small frame snapshots.
            // Bars sample those from a record-only layer that paints nothing on screen.
            val frameBackdropActive = hasDynamicWallpaper &&
                ((uiMode == UiMode.Miuix && uiState.enableBlur) || progressiveBlurActive)
            val dynamicFrame = remember { mutableStateOf<ImageBitmap?>(null) }
            val hasDynamicFrame by remember {
                derivedStateOf { dynamicFrame.value != null }
            }
            val dynamicFrameScrim = when (val scrimPercent = uiState.customBackgroundScrimPercent) {
                0 -> null
                in Int.MIN_VALUE..-1 -> Color.Black.copy(alpha = -scrimPercent / 100f)
                else -> Color.White.copy(alpha = scrimPercent / 100f)
            }
            val dynamicFrameScrimState = rememberUpdatedState(dynamicFrameScrim)
            val dynamicFrameOnDraw = remember<DrawScope.() -> Unit> {
                {
                    val frame = dynamicFrame.value
                    val width = size.width.roundToInt()
                    val height = size.height.roundToInt()
                    if (frame != null && width > 0 && height > 0) {
                        // The snapshot has the renderer canvas aspect (the full window), so
                        // stretching it over the layer reproduces what sits behind the bars.
                        drawImage(
                            image = frame,
                            dstSize = IntSize(width, height),
                        )
                        dynamicFrameScrimState.value?.let { scrim -> drawRect(scrim) }
                    }
                }
            }
            val dynamicFrameBackdrop = rememberLayerBackdrop(onDrawUnderlay = dynamicFrameOnDraw)
            // A replaced wallpaper must not keep showing the previous video's frozen frame.
            LaunchedEffect(uiState.dynamicWallpaperPath, uiState.dynamicWallpaperUpdatedAt) {
                dynamicFrame.value = null
            }
            // Re-enabling the blur must not reuse a frame captured minutes ago.
            LaunchedEffect(frameBackdropActive) {
                if (!frameBackdropActive) dynamicFrame.value = null
            }
            val effectiveBackgroundPath = uiState.customBackgroundUri.ifEmpty {
                uiState.dynamicWallpaperPath
            }
            // A GPU context loss or a transient decoder failure should not disable the
            // wallpaper for the rest of the process lifetime.
            LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
                if (dynamicWallpaperFailed) dynamicWallpaperFailed = false
            }

            val themedAppSettings = remember(appSettings, uiState.keyColorOverride) {
                uiState.keyColorOverride?.let { appSettings.copy(keyColor = it) } ?: appSettings
            }
            // 悬浮档的助手页面借用 app 的胶囊悬浮栏与模糊带；ai 模块拿不到 app 的实现，这里注入。
            val aiFloatingTopBar: AiFloatingTopBar = { title, backdrop, scrollBehavior, navigationIcon, actions ->
                BlurredBar(backdrop = backdrop, scrollBehavior = scrollBehavior) {
                    TopAppBar(
                        title = title,
                        // 与 app 首页一致：有 backdrop 时栏底透明，由模糊带负责观感。
                        color = if (backdrop != null) Color.Transparent else MiuixTheme.colorScheme.surface,
                        scrollBehavior = scrollBehavior,
                        navigationIcon = navigationIcon,
                        actions = actions,
                    )
                }
            }
            // 悬浮档聊天页顶栏只要背景带：标题由 ai 侧按固定 Row 自绘，这里复用 BlurredBar 的模糊。
            val aiFloatingBarBackground: AiFloatingBarBackground = { backdrop ->
                BlurredBar(backdrop = backdrop, scrollBehavior = null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .stableStatusBarsPadding()
                            .height(64.dp),
                    )
                }
            }
            // 悬浮档的胶囊底：聊天页顶栏按钮借这份实现，跟 app 的悬浮栏同一套描边/高光。
            val aiFloatingPill: AiFloatingPill = { visibility, content ->
                FloatingTopBarPill(
                    color = floatingTopBarPillColor(MiuixTheme.colorScheme.surfaceContainerHigh),
                    shape = CircleShape,
                    borderColor = MiuixTheme.colorScheme.outline.copy(
                        alpha = if (LocalTopBarStyle.current.isGlass) 0.7f else 0.35f,
                    ),
                    visibility = visibility,
                ) {
                    content()
                }
            }
            // 页面登记的玻璃采样源：app 页面写这里，ai 页面经 LocalAiHostBackdrop 回读。
            val glassBackdropHolder = remember { GlassBackdropHolder() }
            CompositionLocalProvider(
                LocalUriHandler provides object : UriHandler {
                    override fun openUri(uri: String) {
                        try {
                            uriHandler.openUri(uri)
                        } catch (_: IllegalArgumentException) {
                            Toast.makeText(context, R.string.external_link_open_failed, Toast.LENGTH_SHORT).show()
                        }
                    }
                },
                LocalNavigator provides navigator,
                LocalDensity provides density,
                LocalColorMode provides appSettings.colorMode.value,
                LocalAppSettings provides themedAppSettings,
                LocalEnableBlur provides uiState.enableBlur,
                LocalSquircleEnabled provides uiState.smoothCorners,
                LocalEnableProgressiveBlur provides uiState.enableProgressiveBlur,
                LocalEnableFloatingBottomBar provides uiState.enableFloatingBottomBar,
                LocalEnableFloatingBottomBarBlur provides uiState.enableFloatingBottomBarBlur,
                LocalTopBarStyle provides TopBarStyle.fromValue(uiState.topBarStyle),
                // 助手页面在 ai 模块里，用等价的本地枚举同步顶栏档位；玻璃顶栏只在悬浮玻璃档启用。
                LocalAiTopBarMode provides when (TopBarStyle.fromValue(uiState.topBarStyle)) {
                    TopBarStyle.STANDARD -> AiTopBarMode.Standard
                    TopBarStyle.FLOATING -> AiTopBarMode.Floating
                    TopBarStyle.FLOATING_GLASS -> AiTopBarMode.FloatingGlass
                },
                LocalAiFloatingTopBar provides aiFloatingTopBar,
                LocalAiFloatingBarBackground provides aiFloatingBarBackground,
                LocalAiFloatingPill provides aiFloatingPill,
                LocalGlassBackdropHolder provides glassBackdropHolder,
                LocalAiHostBackdrop provides { glassBackdropHolder.backdrop },
                LocalAiProgressiveBlur provides uiState.enableProgressiveBlur,
                LocalAiEnableBlur provides uiState.enableBlur,
                LocalAiTopBarPillFade provides uiState.topBarPillFade,
                LocalTopBarPillFade provides uiState.topBarPillFade,
                LocalEnableNavigationBadge provides uiState.enableNavigationBadge,
                LocalModuleDescriptionMaxLines provides uiState.moduleDescriptionMaxLines,
                LocalBackgroundImagePath provides effectiveBackgroundPath,
                LocalDynamicWallpaperActive provides hasDynamicWallpaper,
                LocalAppBackgroundBackdrop provides appBackgroundBackdrop.takeIf { captureAppBackground },
                LocalDynamicWallpaperFrameBackdrop provides dynamicFrameBackdrop.takeIf {
                    frameBackdropActive && hasDynamicFrame
                },
                LocalCardBackgroundAlpha provides (uiState.cardBackgroundAlphaPercent / 100f),
                LocalUiMode provides uiMode,
                LocalCustomTexts provides uiState.customTexts,
            ) {
                KernelSUTheme(appSettings = themedAppSettings, uiMode = uiMode) {
                    val swipeDismiss = if (uiState.enableSwipeDismiss) {
                        if (LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl) {
                            NavSwipeDirection.RightToLeft
                        } else {
                            NavSwipeDirection.LeftToRight
                        }
                    } else {
                        NavSwipeDirection.None
                    }
                    val flashRoute = navigator.current() as? Route.Flash
                    var flashBackEnabled by remember(flashRoute) { mutableStateOf(false) }
                    val actionRoute = navigator.current() as? Route.ExecuteModuleAction
                    var actionBackEnabled by remember(actionRoute) { mutableStateOf(false) }
                    val scriptRunRoute = navigator.current() as? Route.ScriptRun
                    var scriptRunBackEnabled by remember(scriptRunRoute) { mutableStateOf(true) }
                    val kernelFlashRoute = navigator.current() as? Route.KernelFlash
                    var kernelFlashBackEnabled by remember(kernelFlashRoute) { mutableStateOf(false) }
                    // Read here, not inside the NavDisplay builder: NavDisplay only rebuilds its entries
                    // (and their swipeDismiss) when the builder lambda changes, so it must capture the value.
                    val actionSwipeDismiss = if (actionBackEnabled) swipeDismiss else NavSwipeDirection.None
                    val scriptRunSwipeDismiss = if (scriptRunBackEnabled) swipeDismiss else NavSwipeDirection.None
                    val renameRoute = navigator.current() as? Route.PackageRename
                    var renameBackEnabled by remember(renameRoute) { mutableStateOf(true) }
                    val renameSwipeDismiss = if (renameBackEnabled) swipeDismiss else NavSwipeDirection.None
                    val kernelFlashSwipeDismiss = if (kernelFlashBackEnabled) swipeDismiss else NavSwipeDirection.None
                    val mainScreenEntry = @Composable {
                        MainScreen(
                            initialPage = selectedMainPage,
                            pagerInterceptionMode = uiState.pagerInterceptionMode,
                            onPageChanged = viewModel::setSelectedMainPage,
                        )
                    }

                    // 「GitHub 下载加速」子页：设置页与它共用一个 SettingsViewModel，
                    // 所以这里直接拿 activity 作用域的实例，状态与设置页保持同源。
                    // SettingsScreenActions 其余回调子页用不到（默认空实现即可，data class 全带默认值）。
                    val proxySettingsEntry: @Composable () -> Unit = label@{
                        val activityOwner = LocalActivity.current as? ViewModelStoreOwner
                        if (activityOwner == null) {
                            // 拿不到 ViewModelStoreOwner 就什么都不渲染——这在正常流程里不会发生。
                            return@label
                        }
                        val settingsViewModel: SettingsViewModel = viewModel(viewModelStoreOwner = activityOwner)
                        val settingsUiState by settingsViewModel.uiState.collectAsStateWithLifecycle()
                        val settingsActions = SettingsScreenActions(
                            onSetProxyMode = settingsViewModel::setProxyMode,
                            onSetProxyPinnedId = settingsViewModel::setProxyPinnedId,
                            onTestProxies = { settingsViewModel.testProxies(force = true) },
                            onEnsureProxyTested = settingsViewModel::ensureProxyTested,
                        )
                        // 列表原本只在 ViewModel init 时读一次，进子页顺带重读一遍，
                        // 「重进本页刷新」的承诺在子页同样成立。
                        LaunchedEffect(Unit) { settingsViewModel.refreshProxyEntries() }
                        ProxySettingsScreen(
                            uiState = settingsUiState,
                            actions = settingsActions,
                            onBack = { navigator.pop() },
                        )
                    }

                    // 上传列表与上传记录是两条路由，却共用同一份上传状态（暂存文件、表单、/mine 与
                    // /progress）：把 ModuleUploadViewModel 提到 activity 作用域，两条路由拿到同一个实例。
                    // 离开整个上传流程（back stack 里不再有这两条路由）时显式调用 onFlowExited 清理，
                    // 因为 activity 作用域的 ViewModel 不会随路由出栈自动 onCleared。
                    val uploadActivityOwner = LocalActivity.current as? ViewModelStoreOwner
                    // 始终取 activity 作用域的那一份：出栈转场动画期间旧页面还在重组，
                    // 不能因为 back stack 里已经没有上传路由就换成新实例（会闪回身份页）。
                    val sharedUploadViewModel: ModuleUploadViewModel? = uploadActivityOwner?.let { owner ->
                        viewModel<ModuleUploadViewModel>(viewModelStoreOwner = owner)
                    }
                    // 底部分享卡片点「去分享」：进上传路由，并把勾选的模块原始包直接预填进表单。
                    val openPostInstallShare: (List<String>) -> Unit = { ids ->
                        // 上传记录路由压在列表上面时，列表页不在组合里、收不到 step=FORM 的跳转；
                        // 先退回上传列表，再按通常路径推进表单（或身份页）。
                        if (navigator.current() is Route.ModuleUploadHistory) navigator.pop()
                        // 用户重启前本来就停在上传流程里时不能再压一条 ModuleUpload：
                        // 表单路由已在栈里时，新压的列表路由会盖在表单上面，看起来像预填丢失。
                        when (navigator.current()) {
                            is Route.ModuleUpload,
                            is Route.ModuleUploadForm -> Unit
                            else -> navigator.push(Route.ModuleUpload)
                        }
                        sharedUploadViewModel?.let { vm ->
                            vm.onEnter()
                            vm.stageArchivedModules(ids) { completed ->
                                if (completed) {
                                    postInstallShareViewModel.completeShare()
                                } else {
                                    postInstallShareViewModel.releaseShareSelection()
                                }
                            }
                        } ?: postInstallShareViewModel.releaseShareSelection()
                    }

                    val navDisplay = @Composable {
                        val backgroundActive = uiState.customBackgroundUri.isNotEmpty() ||
                            uiState.dynamicWallpaperPath.isNotEmpty()
                        // 「转场风格」只有两档，默认 MIUIX；AOSP 是平台跨 Activity 的那套动效。
                        val transitionStyle = NavTransitionStyle.fromValue(uiState.navTransitionStyle)
                        val isAosp = transitionStyle == NavTransitionStyle.AOSP
                        // 自定义背景（静态图/动态壁纸）下页面本身透明，被盖住的那页必须随进度淡掉，
                        // 否则旧页会从新页下面透出来；两种风格各有一档这样的背景变体。
                        val navTransition = when (transitionStyle) {
                            // 非自定义背景时用 MiuixDefault 的等价实现，只把 opaqueDepth 抬到 1.02：
                            // 视觉逐像素相同，但被盖住的那页不会被 cull，pop 回来不用整页重组。
                            NavTransitionStyle.MIUIX ->
                                if (backgroundActive) BackgroundNavTransition else MiuixDefaultKeepCovered

                            NavTransitionStyle.AOSP ->
                                if (backgroundActive) AospBackgroundTransition else AospTransition
                        }
                        // AOSP 的预测性返回会把页面缩成卡片，露出来的地方要铺页面底色；MIUIX 档不铺。
                        // 开着自定义背景时不铺，否则卡片缩小时会把底图盖成一块纯色。
                        val navBackdropColor = if (isAosp && !backgroundActive) {
                            when (uiMode) {
                                UiMode.Miuix -> MiuixTheme.colorScheme.surface
                                UiMode.Material -> MaterialTheme.colorScheme.surface
                            }
                        } else {
                            Color.Unspecified
                        }
                        val currentConfiguration = LocalConfiguration.current
                        val inMultiWindow = currentConfiguration.screenWidthDp > 0 &&
                            LocalActivity.current?.isInMultiWindowMode == true
                        val navSystemCornerRadius = rememberNavSystemCornerRadius()
                        NavDisplay(
                            backStack = navigator.backStack,
                            transition = navTransition,
                            effects = NavDisplayEffects(
                                cornerClipRadius = if (inMultiWindow) 0.dp else navSystemCornerRadius,
                                // 卡片式转场会缩整页，四角都露在背景上；滑入式只裁住前缘。
                                cornerClipMode = if (isAosp) {
                                    NavCornerClipMode.All
                                } else {
                                    NavCornerClipMode.Leading
                                },
                                // The dim scrim sits under the top destination even when idle; an
                                // opaque page hid it, but a transparent one would stay darkened.
                                dimAmount = when {
                                    backgroundActive -> 0f
                                    // 平台跨 Activity 的蒙灰比 MIUIX 更重：暗色 0.8、亮色 0.2。
                                    isAosp -> if (isInDarkTheme()) 0.8f else 0.2f
                                    else -> 0.5f
                                },
                                backdropColor = navBackdropColor,
                            ),
                            onBack = {
                                when (val top = navigator.current()) {
                                    is Route.TemplateEditor -> {
                                        if (!top.readOnly) {
                                            navigator.setResult("template_edit", true)
                                        } else {
                                            navigator.pop()
                                        }
                                    }

                                    else -> navigator.pop()
                                }
                            }) {
                            entry<Route.Main>(
                                swipeDismiss = swipeDismiss,
                            ) {
                                CompositionLocalProvider(
                                    LocalAiAmbientVisible provides (navigator.current() is Route.Main),
                                ) {
                                    mainScreenEntry()
                                }
                            }
                            entry<Route.About>(swipeDismiss = swipeDismiss) { AboutScreen() }
                            entry<Route.Donate>(swipeDismiss = swipeDismiss) { DonateScreen() }
                            entry<Route.Sulog>(swipeDismiss = swipeDismiss) { SulogScreen() }
                            entry<Route.ColorPalette>(swipeDismiss = swipeDismiss) { key -> ColorPaletteScreen(key.section, key.importUri) }
                            entry<Route.AppearanceOverlay>(swipeDismiss = swipeDismiss) {
                                AppearanceOverlayScreen(onBack = { navigator.pop() })
                            }
                            entry<Route.CustomTexts>(swipeDismiss = swipeDismiss) { CustomTextScreen() }
                            entry<Route.ThemeStore>(swipeDismiss = swipeDismiss) { key ->
                                MaterialExpressivePalette {
                                    ThemeStoreScreen(initialThemeId = key.themeId, initialSourceBaseUrl = key.sourceBaseUrl)
                                }
                            }
                            entry<Route.ThemeStoreAdaptiveUpload>(swipeDismiss = swipeDismiss) {
                                MaterialExpressivePalette {
                                    ThemeStoreScreen(startAdaptiveUpload = true)
                                }
                            }
                            entry<Route.ThemeStoreCurrentUpload>(swipeDismiss = swipeDismiss) {
                                MaterialExpressivePalette {
                                    ThemeStoreScreen(startCurrentUpload = true)
                                }
                            }
                            entry<Route.ThemeStoreSources>(swipeDismiss = swipeDismiss) {
                                MaterialExpressivePalette { ThemeStoreSourcesScreen() }
                            }
                            entry<Route.ThemeAccount>(swipeDismiss = swipeDismiss) {
                                MaterialExpressivePalette { AccountScreen() }
                            }
                            entry<Route.AdaptiveThemeBuilder>(swipeDismiss = swipeDismiss) {
                                MaterialExpressivePalette { AdaptiveThemeBuilderScreen() }
                            }
                            entry<Route.AppIcon>(swipeDismiss = swipeDismiss) { AppIconScreen() }
                            entry<Route.BackgroundCrop>(swipeDismiss = NavSwipeDirection.None) { key ->
                                BackgroundCropScreen(key.sourcePath)
                            }
                            entry<Route.DynamicWallpaper>(swipeDismiss = NavSwipeDirection.None) { key ->
                                DynamicWallpaperScreen(card = key.card)
                            }
                            entry<Route.AppProfileTemplate>(swipeDismiss = swipeDismiss) { AppProfileTemplateScreen() }
                            entry<Route.TemplateEditor>(swipeDismiss = swipeDismiss) { key -> TemplateEditorScreen(key.template, key.readOnly) }
                            entry<Route.AppProfile>(swipeDismiss = swipeDismiss) { key -> AppProfileScreen(key.uid) }
                            entry<Route.ModuleRepo>(swipeDismiss = swipeDismiss) { key ->
                                ModuleRepoScreen(selectedSourceId = key.selectedSourceId)
                            }
                            entry<Route.ModuleRepoDetail>(swipeDismiss = swipeDismiss) { key -> ModuleRepoDetailScreen(key.module) }
                            entry<Route.ModuleColumn>(swipeDismiss = swipeDismiss) { key ->
                                ModuleColumnScreen(
                                    columnId = key.columnId,
                                    onBack = { navigator.pop() },
                                    onOpenWizard = { topic ->
                                        navigator.push(Route.ColumnWizard(key.columnId, topic.id))
                                    },
                                )
                            }
                            entry<Route.ColumnWizard>(swipeDismiss = swipeDismiss) { key ->
                                // 导航 key 只带 id；专栏与专题都从仓库列表按 id 还原，避免大对象撑爆 Binder。
                                val column = rememberColumnById(
                                    columnId = key.columnId,
                                    onMissing = { navigator.pop() },
                                )
                                val topic = column?.topics?.firstOrNull { it.id == key.topicId }
                                when {
                                    column == null -> ModuleColumnLoading(onBack = { navigator.pop() })
                                    topic == null -> {
                                        // 索引更新后专题可能已经不在了，别把用户丢在空白页上
                                        LaunchedEffect(key.topicId) {
                                            Log.w(
                                                "MainActivity",
                                                "专题 ${key.topicId} 已不在专栏 ${key.columnId} 中，返回上一页",
                                            )
                                            navigator.pop()
                                        }
                                    }
                                    else -> {
                                        val wizardViewModel = viewModel<ColumnWizardViewModel>()
                                        val wizardState by wizardViewModel.uiState.collectAsStateWithLifecycle()
                                        // 进度按「专栏 + 专题」存，start 必须同时收到两个 id。
                                        LaunchedEffect(key.columnId, topic.id) {
                                            wizardViewModel.start(key.columnId, topic)
                                        }
                                        ColumnWizardScreen(
                                            topic = topic,
                                            state = wizardState,
                                            // 主页「接着进行」带过来的下一步 id，进页面后高亮对应步骤。
                                            highlightStepId = key.highlightStepId,
                                            onRollback = wizardViewModel::rollback,
                                            onProvideKeybox = { text -> wizardViewModel.provideKeybox(text) },
                                            // 体检明细里的「更新密钥」：重新拉取 keybox 并写入 teesim / tricky_store。
                                            onUpdateKeybox = { wizardViewModel.updateKeybox() },
                                            // 升级：用户在步骤卡上明确点了「升级到 vX」，才带 force 覆盖安装
                                            onUpgradeStep = { step -> wizardViewModel.runStep(step, force = true) },
                                            // 走预检：有会覆盖已有配置的步骤时先让用户确认。
                                            onRunAll = { wizardViewModel.requestRunAll() },
                                            onCancelRunAll = { wizardViewModel.cancelRunAll() },
                                            onConfirmPreflight = { wizardViewModel.confirmPreflight() },
                                            onDismissPreflight = { wizardViewModel.dismissPreflight() },
                                            onConfirmStep = { wizardViewModel.confirmStep() },
                                            onCancelStepConfirm = { wizardViewModel.cancelStepConfirm() },
                                            onToggleOptIn = { step -> wizardViewModel.toggleOptIn(step.id) },
                                            onMarkDone = { step -> wizardViewModel.markDone(step) },
                                            // 「进入 AI 助手」：向导里跑完检测拿到红项截图后直接跳过去排查。
                                            // 向导可能是从 AI 助手打开的，栈里已有助手时 push 会被静默跳过，
                                            // 必须用 navigateTo 回到已有助手或新开一页。
                                            onOpenAi = { navigator.navigateTo(Route.AiAssistant) },
                                            // 庆祝 overlay 的「去自检」：进同一专栏的自检专题，
                                            // 那一屏本身带「进入 AI 助手」，红项可以就地发截图排查。
                                            onOpenSelfCheck = {
                                                wizardViewModel.dismissCelebration()
                                                navigator.push(Route.ColumnWizard(key.columnId, SELF_CHECK_TOPIC_ID))
                                            },
                                            onDismissCelebration = { wizardViewModel.dismissCelebration() },
                                            // 一键执行走到重启那一步会先倒计时，这里接两个出口。
                                            onRebootNow = { wizardViewModel.rebootNow() },
                                            onRebootLater = { wizardViewModel.rebootLater() },
                                            onBack = { navigator.pop() },
                                        )
                                    }
                                }
                            }
                            entry<Route.Install>(swipeDismiss = swipeDismiss) { key -> InstallScreen(preselectedKernelUri = key.preselectedKernelUri) }
                            entry<Route.InstallGuide>(swipeDismiss = swipeDismiss) {
                                InstallGuideScreen(onBack = { navigator.pop() })
                            }
                            entry<Route.Flash>(swipeDismiss = if (flashBackEnabled) swipeDismiss else NavSwipeDirection.None) { key ->
                                FlashScreen(
                                    key.flashIt,
                                    onBackEnabledChange = { enabled ->
                                        if (navigator.current() == key) flashBackEnabled = enabled
                                    },
                                )
                            }
                            entry<Route.ExecuteModuleAction>(swipeDismiss = actionSwipeDismiss) { key ->
                                ExecuteModuleActionScreen(
                                    key.moduleId,
                                    key.fromShortcut,
                                    onBackEnabledChange = { enabled ->
                                        if (navigator.current() == key) actionBackEnabled = enabled
                                    },
                                )
                            }
                            entry<Route.ScriptRun>(swipeDismiss = scriptRunSwipeDismiss) { key ->
                                ScriptRunScreen(
                                    key.arg,
                                    onBackEnabledChange = { enabled ->
                                        if (navigator.current() == key) scriptRunBackEnabled = enabled
                                    },
                                )
                            }
                            entry<Route.Home>(swipeDismiss = swipeDismiss) { mainScreenEntry() }
                            entry<Route.SuperUser>(swipeDismiss = swipeDismiss) { mainScreenEntry() }
                            entry<Route.Module>(swipeDismiss = swipeDismiss) { mainScreenEntry() }
                            entry<Route.Settings>(swipeDismiss = swipeDismiss) { mainScreenEntry() }
                            entry<Route.ProxySettings>(swipeDismiss = swipeDismiss) {
                                proxySettingsEntry()
                            }
                            entry<Route.KernelFlash>(swipeDismiss = kernelFlashSwipeDismiss)  { key ->
                                    KernelFlashScreen(
                                        key.kernelUri,
                                        key.selectedSlot,
                                        key.kpmPatchEnabled,
                                        key.kpmUndoPatch,
                                        onBackEnabledChange = { enabled ->
                                            if (navigator.current() == key) kernelFlashBackEnabled = enabled
                                        },
                                    )
                                }
                                entry<Route.Kpm>(swipeDismiss = swipeDismiss)  { KpmScreen() }
                                entry<Route.SuSFS>(swipeDismiss = swipeDismiss)  { key -> SuSFSScreen(key.tab) }
                                entry<Route.Tool>(swipeDismiss = swipeDismiss)  { ToolsScreen() }
                                entry<Route.Backup>(swipeDismiss = swipeDismiss)  { BackupScreen() }
                                entry<Route.ModuleUpload>(swipeDismiss = swipeDismiss) {
                                    ModuleUploadScreen(sharedUploadViewModel ?: viewModel())
                                }
                                entry<Route.ModuleUploadForm>(swipeDismiss = swipeDismiss) {
                                    ModuleUploadScreen(
                                        viewModel = sharedUploadViewModel ?: viewModel(),
                                        isFormRoute = true,
                                    )
                                }
                                entry<Route.ModuleUploadHistory>(swipeDismiss = swipeDismiss) {
                                    ModuleUploadHistoryScreen(sharedUploadViewModel ?: viewModel())
                                }
                                entry<Route.CommentVerify>(swipeDismiss = swipeDismiss) { CommentVerifyScreen() }
                                entry<Route.MyComments>(swipeDismiss = swipeDismiss) { MyCommentsScreen() }
                                entry<Route.UmountManager>(swipeDismiss = swipeDismiss)  { UmountManagerScreen() }
                                entry<Route.KernelModules>(swipeDismiss = swipeDismiss)  { KernelModuleInstallerScreen() }
                                entry<Route.DynamicManagers>(swipeDismiss = swipeDismiss) { DynamicManagersScreen() }
                                entry<Route.PackageRename>(swipeDismiss = renameSwipeDismiss) {
                                    PackageRenameScreen(onBackEnabledChange = { renameBackEnabled = it })
                                }
                                entry<Route.Extensions>(swipeDismiss = swipeDismiss) { ExtensionsScreen() }
                                entry<Route.ModuleSettings>(swipeDismiss = swipeDismiss) { ModuleSettingsScreen(navigator) }
                                entry<Route.RootSecurity>(swipeDismiss = swipeDismiss) { RootSecurityScreen(navigator) }
                                entry<Route.Maintenance>(swipeDismiss = swipeDismiss) { MaintenanceScreen(navigator) }
                                entry<Route.FastbootRescue>(swipeDismiss = swipeDismiss) {
                                    FastbootRescueScreen(onBack = { navigator.pop() })
                                }
                                entry<Route.SafeModeRescue>(swipeDismiss = swipeDismiss) {
                                    SafeModeRescueScreen(onBack = { navigator.pop() })
                                }
                                entry<Route.AppHelp>(swipeDismiss = swipeDismiss) { key ->
                                    CompositionLocalProvider(
                                        LocalAiAmbientVisible provides (navigator.current() == key),
                                    ) {
                                        com.sukisu.ultra.ui.screen.help.AppHelpScreen(navigator, key.entryId)
                                    }
                                }
                                entry<Route.SettingsSearch>(swipeDismiss = swipeDismiss) { SettingsSearchScreen(navigator) }
                                                                entry<Route.CpuSpoof>(swipeDismiss = swipeDismiss) { CpuSpoofScreen() }
                                entry<Route.VersionSpoof>(swipeDismiss = swipeDismiss) { VersionSpoofScreen() }
                                entry<Route.AiAssistant>(
                                    // 助手页和别的页面一样吃全局转场风格，不再单独挂容器变换。
                                    swipeDismiss = swipeDismiss,
                                ) {
                                    if (!AiFeatureBridge.isAvailable) {
                                        LaunchedEffect(Unit) { navigator.pop() }
                                    } else {
                                        // 助手页被设置页等覆盖时停掉欢迎页头像动画，返回时重新播 5 秒。
                                        CompositionLocalProvider(
                                            LocalAiAmbientVisible provides (navigator.current() is Route.AiAssistant),
                                        ) {
                                        // 按 UI 模式分发：Miuix 外壳下用 Miuix 版助手（裸调，已在 MiuixTheme 内），
                                        // Material 外壳保持 MD3 包裹。
                                        when (LocalUiMode.current) {
                                            UiMode.Miuix -> AiFeatureBridge.ChatScreen(
                                                miuix = true,
                                                onClose = {
                                                    if (navigator.current() == Route.AiAssistant) navigator.pop()
                                                },
                                                onOpenSettings = { navigator.push(Route.AiSettings) },
                                                onNavigate = { target ->
                                                    openManagerAiTarget(navigator, viewModel, target)
                                                },
                                            )
                                            UiMode.Material -> AiAssistantMaterialTheme {
                                                AiFeatureBridge.ChatScreen(
                                                onClose = {
                                                    if (navigator.current() == Route.AiAssistant) navigator.pop()
                                                },
                                                onOpenSettings = { navigator.push(Route.AiSettings) },
                                                onNavigate = { target ->
                                                    openManagerAiTarget(navigator, viewModel, target)
                                                },
                                            )
                                            }
                                        }
                                        }
                                    }
                                }
                                entry<Route.AiSettings>(swipeDismiss = swipeDismiss) {
                                    if (!AiFeatureBridge.isAvailable) {
                                        LaunchedEffect(Unit) { navigator.pop() }
                                    } else {
                                        when (LocalUiMode.current) {
                                            UiMode.Miuix -> AiFeatureBridge.SettingsScreen(
                                                miuix = true,
                                                onBack = { navigator.pop() },
                                                onOpenMcpServerDetail = { id ->
                                                    navigator.push(Route.McpServerDetail(id))
                                                },
                                            )
                                            UiMode.Material -> AiAssistantMaterialTheme {
                                                AiFeatureBridge.SettingsScreen(
                                                    onBack = { navigator.pop() },
                                                    onOpenMcpServerDetail = { id ->
                                                        navigator.push(Route.McpServerDetail(id))
                                                    },
                                                )
                                            }
                                        }
                                    }
                                }
                                // MCP 详情页已是独立路由：转场直接用 NavDisplay 的全局配置，
                                // 与「聊天页 → 助手设置页」完全一致（下层页左移 25% 并淡出）。
                                entry<Route.McpServerDetail>(swipeDismiss = swipeDismiss) { key ->
                                    if (!AiFeatureBridge.isAvailable) {
                                        LaunchedEffect(Unit) { navigator.pop() }
                                    } else {
                                        when (LocalUiMode.current) {
                                            UiMode.Miuix -> AiFeatureBridge.McpServerDetailScreen(
                                                serverId = key.serverId,
                                                onBack = { navigator.pop() },
                                                miuix = true,
                                            )
                                            UiMode.Material -> AiAssistantMaterialTheme {
                                                AiFeatureBridge.McpServerDetailScreen(
                                                    serverId = key.serverId,
                                                    onBack = { navigator.pop() },
                                                )
                                            }
                                        }
                                    }
                                }
                        }
                    }

                    var appContentReady by remember { mutableStateOf(false) }
                    // 启动页播不播由进程级闸门（SplashGate）决定；这里只管本次实例内的淡出收尾。
                    var splashDismissed by remember { mutableStateOf(false) }
                    val shareSheetState = if (showSplash && !splashDismissed) {
                        postInstallShareState.copy(visible = false)
                    } else {
                        postInstallShareState
                    }
                    val postInstallShareSheet: @Composable () -> Unit = {
                        PostInstallModuleShareSheet(
                            uiMode = uiMode,
                            state = shareSheetState,
                            onToggle = postInstallShareViewModel::toggle,
                            onShare = {
                                val ids = postInstallShareViewModel.takeSelectedForShare()
                                if (ids.isNotEmpty()) openPostInstallShare(ids)
                            },
                            onDismiss = postInstallShareViewModel::dismiss,
                        )
                    }
                    // The preview page runs its own renderer for the candidate file. Mute the app
                    // renderer while it is open so two video soundtracks never play at once.
                    val dynamicPreviewOpen = navigator.current() is Route.DynamicWallpaper

                    SideEffect {
                        if (!appContentReady) appContentReady = true
                    }

                    Box(
                        modifier = Modifier.fillMaxSize()
                    ) {
                        val hasStaticBackground = uiState.customBackgroundUri.isNotEmpty()
                        val hasCustomBackground = hasStaticBackground || hasDynamicWallpaper
                        val backgroundBlurRadius = (
                            ImageStorage.BACKGROUND_BLUR_MAX_RADIUS_DP * uiState.customBackgroundBlurPercent / 100f
                        ).dp
                        val backgroundEffects = themedAppSettings.appearance?.background
                        // A dynamic video covers the still poster; skip its full-screen blur and
                        // shader effects. They would only add GPU layers (and driver pressure)
                        // underneath a live WebView, which is exactly what vendor WebViews are
                        // fragile about. The dynamic renderer keeps its own blurPercent.
                        val staticImageEffects = !hasDynamicWallpaper
                        Box(modifier = Modifier.fillMaxSize()) {
                            // Records the latest dynamic-wallpaper frame into a layer without
                            // painting it here. Reading the frame in draw invalidates this node
                            // whenever a new snapshot arrives, so the layer re-records offscreen.
                            if (frameBackdropActive) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .drawWithContent {
                                            dynamicFrame.value
                                            dynamicFrameScrimState.value
                                            drawContent()
                                        }
                                        .layerBackdrop(dynamicFrameBackdrop)
                                )
                            }
                            // The still custom background can be recorded for the bar blur; a
                            // dynamic wallpaper WebView must stay outside every recorded layer.
                            // The scrim has to live inside this Box too: the bars sample it as the
                            // pixels behind them, so leaving it out makes the blurred edge far
                            // brighter than the darkened background it sits on.
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .then(
                                        if (captureAppBackground) {
                                            Modifier.layerBackdrop(appBackgroundBackdrop)
                                        } else {
                                            Modifier
                                        }
                                    )
                            ) {
                                Crossfade(
                                    targetState = uiState.customBackgroundUri to uiState.customBackgroundUpdatedAt,
                                    label = "global_background",
                                ) { (path, _) ->
                                    if (path.isNotEmpty()) {
                                        val context = LocalContext.current
                                        // 文件 stat 和 ImageRequest 都不便宜：只在路径变化时读取一次，
                                        // 不要每次根部重组都重做（否则任何设置变化都会在组合里做一次磁盘 IO）。
                                        val stamp = remember(path) { File(path).lastModified() }
                                        val request = remember(context, path, stamp) {
                                            ImageRequest.Builder(context)
                                                .data(File(path))
                                                .crossfade(true)
                                                .memoryCacheKey("$path@$stamp")
                                                .diskCacheKey("$path@$stamp")
                                                .build()
                                        }
                                        AsyncImage(
                                            model = request,
                                            contentDescription = null,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .then(
                                                    if (staticImageEffects && backgroundBlurRadius > 0.dp) {
                                                        Modifier.blur(backgroundBlurRadius)
                                                    } else {
                                                        Modifier
                                                    }
                                                )
                                                // Sharpen after a blur would just fight the blur, so only
                                                // apply it while the background is unblurred.
                                                .appearanceImageEffects(
                                                    if (staticImageEffects) backgroundEffects else null,
                                                    allowSharpen = staticImageEffects &&
                                                        backgroundBlurRadius <= 0.dp,
                                                )
                                        )
                                    }
                                }
                                // Delay the WebView until the splash is gone: it avoids fighting the
                                // splash for the first frame and keeps startup lighter.
                                if (hasDynamicWallpaper && splashDismissed) {
                                    key(
                                        uiState.dynamicWallpaperPath,
                                        uiState.dynamicWallpaperUpdatedAt,
                                    ) {
                                        DynamicWallpaperBackground(
                                            path = uiState.dynamicWallpaperPath,
                                            muted = uiState.dynamicWallpaperMuted || dynamicPreviewOpen,
                                            transform = DynamicWallpaperTransform(
                                                fit = DynamicWallpaperFit.fromValue(
                                                    uiState.dynamicWallpaperFit
                                                ),
                                                zoom = uiState.dynamicWallpaperZoom,
                                                offsetX = uiState.dynamicWallpaperOffsetX,
                                                offsetY = uiState.dynamicWallpaperOffsetY,
                                            ).sanitized(),
                                            fps = uiState.dynamicWallpaperFps,
                                            speed = uiState.dynamicWallpaperSpeed,
                                            blurPercent = uiState.customBackgroundBlurPercent,
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .zIndex(0f),
                                            onError = { reason ->
                                                android.util.Log.w("DynamicWallpaper", "background failed: $reason")
                                                dynamicWallpaperFailed = true
                                            },
                                            onFrameSnapshot = if (frameBackdropActive) {
                                                { frame -> dynamicFrame.value = frame.asImageBitmap() }
                                            } else {
                                                null
                                            },
                                        )
                                    }
                                }
                                val scrimPercent = uiState.customBackgroundScrimPercent
                                if (hasCustomBackground && scrimPercent != 0) {
                                    val scrimColor = if (scrimPercent < 0) {
                                        Color.Black.copy(alpha = -scrimPercent / 100f)
                                    } else {
                                        Color.White.copy(alpha = scrimPercent / 100f)
                                    }
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .zIndex(1f)
                                            .background(scrimColor)
                                    )
                                }
                            }
                        }

                        // 页面级玻璃采样层只在 NavDisplay 的最上层 entry 登记：被盖住的页面
                        // 留在组合里时也可能重新组合，不能按登记顺序压到栈顶页之上。
                        CompositionLocalProvider(LocalNavBackdropGate provides true) {
                            when (uiMode) {
                                UiMode.Material -> androidx.compose.material3.Scaffold(
                                    containerColor = if (hasCustomBackground) Color.Transparent else MaterialTheme.colorScheme.surfaceContainer
                                ) {
                                    navDisplay()
                                    IntentDispatcher(intentChannel = intentChannel)
                                    postInstallShareSheet()
                                }

                                UiMode.Miuix -> Scaffold(
                                    containerColor = if (hasCustomBackground) Color.Transparent else MiuixTheme.colorScheme.surface
                                ) {
                                    navDisplay()
                                    // 外部文件确认弹窗是 Miuix OverlayDialog，状态要登记到 Scaffold
                                    // 提供的弹窗宿主里才能渲染；放在 Scaffold 外会弹不出来。
                                    IntentDispatcher(intentChannel = intentChannel)
                                    // 安装后分享的 OverlayBottomSheet 同样依赖 Miuix Scaffold 的弹窗宿主。
                                    postInstallShareSheet()
                                }
                            }
                        }

                        // 自更新悬浮进度：固定在状态栏下方，跨首页/模块/设置页始终可见。
                        UpdateProgressOverlay(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .zIndex(10f)
                                .windowInsetsPadding(
                                    WindowInsets.stableSystemBars.only(WindowInsetsSides.Top)
                                )
                                .padding(top = 8.dp, start = 16.dp, end = 16.dp),
                        )

                        if (showSplash && !splashDismissed) {
                            SplashScreen(
                                isReady = appContentReady,
                                onDismissed = { splashDismissed = true }
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intentChannel.trySend(intent)
    }

    override fun onResume() {
        super.onResume()
        // 从系统安装器返回（无论取消还是失败）时，把“等待确认”状态收敛成可重试失败态。
        ManagerUpdateController.onAppResumed()
    }

    override fun onDestroy() {
        super.onDestroy()
        // 只有任务真的结束了（返回键退出 / 从最近任务划掉）才放行下次重播；配置变更重建、后台被杀
        // 都不重置，这样切回前台不会重播启动页。
        if (isFinishing && !isChangingConfigurations) SplashGate.reset()
    }
}

val LocalMainPagerState = staticCompositionLocalOf<MainPagerState> { error("LocalMainPagerState not provided") }

@SuppressLint("UnusedMaterial3ScaffoldPaddingParameter")
@Composable
fun MainScreen(
    initialPage: Int = 0,
    // 兼容旧设置项：0=Native，1=CrossAxis，2=IosLike（新版已移除专用拦截器）。
    pagerInterceptionMode: Int = 1,
    onPageChanged: (Int) -> Unit = {},
) {
    val navController = LocalNavigator.current
    val enableBlur = LocalEnableBlur.current
    val enableProgressiveBlur = LocalEnableProgressiveBlur.current
    val enableFloatingBottomBar = LocalEnableFloatingBottomBar.current
    val enableFloatingBottomBarBlur = LocalEnableFloatingBottomBarBlur.current
    val useNavigationRail = useNavigationRail()
    // 非完整特性的内核只有首页可用，其余页面的数据源都是空的。上游
    // 1245e23f1 的做法是把分页器也收成一页，避免手势/程序化翻页滑到空白页；
    // 这里 isFullFeatured 必须先于 pagerState 求值。
    // Natives.isFullFeatured() 里包含 rootAvailable()（读共享 root shell 的状态），
    // shell 意外死亡重建后需要重新计算，不能永久 remember 首次结果（否则底栏/分页保持降级）。
    val rootShellGeneration by KsuCli.rootShellGeneration.collectAsStateWithLifecycle()
    val isFullFeatured = remember(rootShellGeneration) { Natives.isFullFeatured() }
    val pagerState = rememberPagerState(
        initialPage = if (isFullFeatured) initialPage else 0,
        pageCount = { if (isFullFeatured) MainPagerConfig.PAGE_COUNT else 1 },
    )
    val mainPagerState = rememberMainPagerState(
        pagerState = pagerState,
        animatePageChanges = !useNavigationRail,
    )
    // The AI assistant can request a tab from outside MainScreen; follow the
    // selected page when it changes without a pager gesture.
    LaunchedEffect(initialPage, isFullFeatured) {
        if (isFullFeatured && pagerState.currentPage != initialPage) {
            mainPagerState.animateToPage(initialPage)
        }
    }
    // miuix 0.9.5-rc03 已移除旧分页拦截器；新版默认分页手势会保留子列表的跨轴滚动。
    // 保留 pagerInterceptionMode 仅用于兼容调用方和已保存的设置值，不再注入已删除的 API。
    var userScrollEnabled by remember(isFullFeatured) { mutableStateOf(isFullFeatured) }

    val enableNavigationBadge = LocalEnableNavigationBadge.current
    val badgeEnabled = enableNavigationBadge && isFullFeatured
    val moduleViewModel = viewModel<ModuleViewModel>()
    val moduleUiState by moduleViewModel.uiState.collectAsStateWithLifecycle()

    val superUserViewModel = viewModel<SuperUserViewModel>()
    val grantedUidCount by remember(superUserViewModel) {
        superUserViewModel.uiState
            .map { state -> state.groupedApps.count { it.anyAllowSu } }
            .distinctUntilChanged()
    }.collectAsStateWithLifecycle(0)

    // 每回到前台都补一次：进程被杀（系统回收）后 Activity 会被重建，原来那个 rememberSaveable
    // 的「已预热」标记会把首次加载整段跳过，列表就一直空着。改成在 resume 时按「是否真的加载过」
    // 判断，进程重建后也能自动重读（对应上游 c46b5d947）。
    LifecycleResumeEffect(isFullFeatured, moduleViewModel) {
        if (isFullFeatured) {
            val state = moduleViewModel.uiState.value
            if (!state.hasLoaded && !state.isRefreshing) {
                moduleViewModel.initializePreferences()
                moduleViewModel.fetchModuleList()
            }
        }
        onPauseOrDispose {}
    }

    // 更新信息要等第一次读取真正落地再同步，不能拿「还没读」的空列表去同步。
    LaunchedEffect(isFullFeatured, moduleViewModel) {
        if (isFullFeatured) {
            val state = moduleViewModel.uiState.first { it.hasLoaded }
            moduleViewModel.syncModuleUpdateInfo(state.modules)
        }
    }

    LaunchedEffect(isFullFeatured, superUserViewModel) {
        if (isFullFeatured) {
            val state = superUserViewModel.uiState.value
            if (!state.hasLoaded && !state.isRefreshing) {
                superUserViewModel.initializePreferences()
                superUserViewModel.loadAppList()
            }
        }
    }

    // Loading the app list just for a badge is too expensive; read the kernel allowlist instead.
    var superuserCount by remember { mutableIntStateOf(0) }
    LaunchedEffect(badgeEnabled, grantedUidCount) {
        superuserCount = if (badgeEnabled) withContext(Dispatchers.IO) { getSuperuserCount() } else 0
    }

    val navigationBadge = if (badgeEnabled) {
        NavigationBadgeState(
            superuserCount = superuserCount,
            moduleEnabledCount = moduleUiState.modules.count { it.enabled },
            moduleUpdatableCount = moduleUiState.updateInfo.count { it.value.downloadUrl.isNotBlank() },
        )
    } else {
        NavigationBadgeState()
    }
    val uiMode = LocalUiMode.current
    val hasCustomBackground = LocalBackgroundImagePath.current.isNotEmpty()
    val cardAlpha = LocalCardBackgroundAlpha.current
    val surfaceColor = when (uiMode) {
        UiMode.Material -> MaterialTheme.colorScheme.surfaceContainer // Matches the Material page background behind the glass bar
        UiMode.Miuix -> MiuixTheme.colorScheme.surface
    }
    // 底栏的采样层统一用 pager 外层这一整屏录制层（Material / Miuix 共用）。
    // 不再让底栏采样「当前 tab 页自己的录制层」：页面层只在 settledPage 时登记，而且录制节点在
    // 各页内部——切 tab 时旧页的层跟着 pager 滑出屏幕、采样坐标越界；下拉刷新时录制节点又被
    // 刷新头推着下移/变矮——两种情况采样都会落空，底栏只剩 0.4 的透明底，看起来就是「透明了」。
    // pager 外层这层固定在屏幕上、录制整个 pager 的最终画面（含转场中的两页），任何时刻采样都对得上。
    val needsBottomBarBackdrop = !useNavigationRail &&
        enableBlur &&
        (enableFloatingBottomBarBlur || enableProgressiveBlur)

    val backdrop = rememberLayerBackdrop(
        backgroundColor = if (hasCustomBackground) surfaceColor.copy(alpha = cardAlpha) else surfaceColor,
    )

    // 玻璃侧栏的采样层与展开状态只在 Miuix 宽屏导航栏模式下创建；
    // 玻璃条件不成立时继续使用原有的 SideRail + NavigationRail 布局。
    val railLayoutActive = uiMode == UiMode.Miuix && useNavigationRail
    val railBackdrop = if (railLayoutActive) {
        rememberLayerBackdrop(
            backgroundColor = if (hasCustomBackground) surfaceColor.copy(alpha = cardAlpha) else surfaceColor,
        )
    } else {
        null
    }
    // 自定义背景/动态壁纸下，侧栏录制层里的页面透明区域会采成空白；与底栏一致叠加应用背景，
    // 并等录制节点真正 attach（坐标就绪）后再交给玻璃侧栏，首帧先回退实底。
    val railSampleBackdrop = if (railLayoutActive) {
        rememberBackdropWithAppBackground(railBackdrop)
    } else {
        null
    }
    val glassRailState = if (railLayoutActive) rememberGlassNavigationRailMiuixState() else null
    // 折叠态侧栏的玻璃胶囊会压在页面左缘上：把它的末端横坐标告诉顶栏，让居中标题收窄避让
    // 而不是钻到胶囊下面（对应上游 1669b9933）。
    val railCenterObstructionStart: () -> Dp = remember(glassRailState) {
        {
            val state = glassRailState
            if (state != null && !state.expanded && state.collapsedWidth > 0.dp) {
                state.collapsedStart
            } else {
                Dp.Unspecified
            }
        }
    }
    val glassRailEnabled = if (railLayoutActive) {
        isAppGlassEffectAvailable(railBackdrop)
    } else {
        false
    }

    val settledPage = mainPagerState.pagerState.settledPage
    LaunchedEffect(settledPage) {
        onPageChanged(settledPage)
    }

    val currentPage = mainPagerState.pagerState.currentPage
    LaunchedEffect(currentPage) {
        mainPagerState.syncPage()
    }

    MainScreenBackHandler(
        mainState = mainPagerState,
        navController = navController,
        glassRailState = if (glassRailEnabled) glassRailState else null,
    )

    CompositionLocalProvider(
        LocalMainPagerState provides mainPagerState
    ) {
        val contentReady = rememberContentReady()
        val pagerContent = @Composable { bottomInnerPadding: Dp ->
            HorizontalPager(
                modifier = Modifier
                    // 底栏的采样层：录 pager 的最终画面（含转场中的两页），固定在屏幕上不随页面平移/拉伸。
                    .then(if (needsBottomBarBackdrop) Modifier.layerBackdrop(backdrop) else Modifier),
                    state = mainPagerState.pagerState,
                    // 只常驻当前页的左右邻居：四页全留（3）会把「设置」这种重页面一直挂在
                    // 组合树里，转场和滑动时都要陪跑布局与绘制，官方 demo 用 1。
                    beyondViewportPageCount = if (contentReady) 1 else 0,
                    overscrollEffect = null,
                    userScrollEnabled = userScrollEnabled,
                    pageNestedScrollConnection = pageNestedScrollConnection(
                        state = mainPagerState.pagerState,
                        orientation = androidx.compose.foundation.gestures.Orientation.Horizontal,
                    ),
                    flingBehavior = flingBehavior(
                        state = mainPagerState.pagerState,
                        snapAnimationSpec = PagerNavigationSpringSpec,
                    ),
                ) { page ->
                    val isCurrentPage = page == settledPage
                    MainPagerPage(
                        page = page,
                        pagerState = mainPagerState.pagerState,
                        railState = if (glassRailEnabled) glassRailState else null,
                    ) {
                        when (page) {
                            0 -> if (contentReady || isCurrentPage) HomePager(navController, bottomInnerPadding, isCurrentPage)
                            1 -> if (contentReady || isCurrentPage) SuperUserPager(navController, bottomInnerPadding, isCurrentPage)
                            2 -> if (contentReady || isCurrentPage) ModulePager(bottomInnerPadding, isCurrentPage)
                            3 -> if (contentReady || isCurrentPage) SettingPager(navController, bottomInnerPadding, isCurrentPage)
                        }
                    }
                }
        }

        if (useNavigationRail) {
            val startInsets = WindowInsets.stableSystemBarsForVisualComponents
                .only(WindowInsetsSides.Start)
            val navBarBottomPadding = WindowInsets.stableSystemBars.asPaddingValues().calculateBottomPadding()

            when (uiMode) {
                UiMode.Material -> androidx.compose.material3.Scaffold(
                    containerColor = if (hasCustomBackground) Color.Transparent else MaterialTheme.colorScheme.surfaceContainer
                ) {
                    Row {
                        SideRail(navigationBadge)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .consumeWindowInsets(startInsets)
                        ) {
                            pagerContent(navBarBottomPadding)
                        }
                    }
                }

                UiMode.Miuix -> Scaffold(
                    containerColor = if (hasCustomBackground) Color.Transparent else MiuixTheme.colorScheme.surface
                ) { _ ->
                    if (glassRailEnabled && railBackdrop != null && glassRailState != null) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            CompositionLocalProvider(
                                LocalRailCenterObstructionStart provides railCenterObstructionStart,
                            ) {
                                Row {
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .consumeWindowInsets(startInsets)
                                            .layerBackdrop(railBackdrop)
                                    ) {
                                        pagerContent(navBarBottomPadding)
                                    }
                                }
                                GlassNavigationRailMiuix(
                                    navigationBadge = navigationBadge,
                                    backdrop = railSampleBackdrop,
                                    state = glassRailState,
                                )
                            }
                        }
                    } else {
                        Row {
                            SideRail(navigationBadge)
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .consumeWindowInsets(startInsets)
                            ) {
                                pagerContent(navBarBottomPadding)
                            }
                        }
                    }
                }
            }
        } else {
            val bottomBar = @Composable {
                // 底栏采样 pager 外层这一整屏录制层（gradient 时与壁纸层叠加）。
                // 模糊关闭 / 宽屏 rail 模式下采样层没开，给 null，让底栏走不透明回退。
                val bottomBarBackdrop = if (uiMode == UiMode.Miuix) {
                    if (needsBottomBarBackdrop) rememberBackdropWithAppBackground(backdrop) else null
                } else {
                    backdrop
                }
                Box(
                    modifier = Modifier.fillMaxWidth()
                ) {
                    BottomBar(
                        backdrop = bottomBarBackdrop,
                        navigationBadge = navigationBadge,
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                }
            }

            when (uiMode) {
                UiMode.Material -> androidx.compose.material3.Scaffold(
                    bottomBar = bottomBar,
                    containerColor = if (hasCustomBackground) Color.Transparent else MaterialTheme.colorScheme.surfaceContainer
                ) { innerPadding ->
                    pagerContent(innerPadding.calculateBottomPadding())
                }

                UiMode.Miuix -> Scaffold(
                    bottomBar = bottomBar,
                    containerColor = if (hasCustomBackground) Color.Transparent else MiuixTheme.colorScheme.surface
                ) { innerPadding ->
                    pagerContent(innerPadding.calculateBottomPadding())
                }
            }
        }
    }
}

/**
 * 统一处理 AI 卡片/参考引用的宿主跳转。
 *
 * 设置锚点可能落在二级设置页：以前先切到设置标签并退回 [Route.Main]，再由 SettingPager 的
 * LaunchedEffect 二次 push 到二级页，用户会看到“跳两次”。这里直接解析锚点所属页面并一次
 * 跳到最终页面。
 *
 * 注意：跳到二级设置页时不要改动主页面当前选中的标签。二级页是压在 AI 助手之上的独立路由，
 * 返回键会先回到 AI 助手，再回到 AI 助手原本所在的主页标签；提前切到设置标签会让第二次
 * 返回错误地落到设置页。
 */
private fun openManagerAiTarget(
    navigator: Navigator,
    viewModel: MainActivityViewModel,
    target: AiNavigationTarget,
) {
    when (target) {
        is ManagerAiTarget.Tab -> {
            if (target.destination == BottomBarDestination.Setting && !target.section.isNullOrBlank()) {
                val anchor = SettingsSection.normalize(target.section)
                val page = SettingsSection.pageFor(anchor)
                if (page != SettingsPage.APPEARANCE) {
                    if (page == SettingsPage.ABOUT) {
                        navigator.navigateTo(Route.About)
                    } else {
                        SettingsHighlight.request(anchor)
                        navigator.navigateTo(settingsRouteFor(page))
                    }
                    return
                }
            }
            viewModel.openMainPage(target.pageIndex, target.section)
            navigator.popUntil { it is Route.Main }
        }

        is ManagerAiTarget.Push -> navigator.navigateTo(target.route)

        else -> Unit
    }
}

@Composable
private fun MainScreenBackHandler(
    mainState: MainPagerState,
    navController: Navigator,
    glassRailState: GlassNavigationRailState? = null,
) {
    val isPagerBackHandlerEnabled by remember(glassRailState) {
        derivedStateOf {
            val railExpanded = glassRailState?.expanded == true
            val onMainRoot = navController.current() is Route.Main && navController.backStackSize() == 1
            onMainRoot && (railExpanded || mainState.selectedPage != 0)
        }
    }

    val navEventState = rememberNavigationEventState(NavigationEventInfo.None)

    NavigationBackHandler(
        state = navEventState,
        isBackEnabled = isPagerBackHandlerEnabled,
        onBackCompleted = {
            if (glassRailState?.expanded == true) {
                glassRailState.expanded = false
            } else {
                mainState.animateToPage(0)
            }
        }
    )
}

/**
 * 玻璃侧栏展开时按 morph 进度给 pager 左侧让位。
 *
 * 让位放在**每一页自己身上**：容器宽度保持不变，侧栏展开/收起时 pager 不需要整页重排，
 * 只有当前页跟着改宽度；不在屏幕上的预加载页在侧栏动画期间冻结上一次的让位量，
 * 既不用每帧重新测量，也不会带着旧宽度滑进来（对应上游 b38dab521）。
 */
@Composable
private fun MainPagerPage(
    page: Int,
    pagerState: androidx.compose.foundation.pager.PagerState,
    railState: GlassNavigationRailState?,
    content: @Composable () -> Unit,
) {
    if (railState == null) {
        content()
        return
    }
    // 进度和展开态都只在真正需要布局时才读，避免侧栏动画每帧触发整页重组。
    val freeze = remember(pagerState, page, railState) {
        derivedStateOf {
            val offset = page - pagerState.currentPage - pagerState.currentPageOffsetFraction
            kotlin.math.abs(offset) >= 1f &&
                railState.progress != if (railState.expanded) 1f else 0f
        }
    }
    // lastInset 要跨重组保留：Modifier 每次重组都会重建，局部变量会被重置成 -1，
    // 导致「冻结」在最需要它的那次重组后立刻失效。
    val lastInset = remember { intArrayOf(-1) }
    Box(modifier = Modifier.glassRailPageInset(railState, lastInset) { freeze.value }) {
        content()
    }
}

private fun Modifier.glassRailPageInset(
    state: GlassNavigationRailState,
    lastInset: IntArray,
    freeze: () -> Boolean,
): Modifier {
    return layout { measurable, constraints ->
        val inset = if (freeze() && lastInset[0] >= 0) {
            lastInset[0]
        } else {
            (12.dp + 250.dp * state.progress).roundToPx().also { lastInset[0] = it }
        }
        val maxWidth = (constraints.maxWidth - inset).coerceAtLeast(0)
        val minWidth = (constraints.minWidth - inset).coerceIn(0, maxWidth)
        val placeable = measurable.measure(
            constraints.copy(minWidth = minWidth, maxWidth = maxWidth)
        )
        layout(placeable.width + inset, placeable.height) {
            placeable.placeRelative(inset, 0)
        }
    }
}

/// 自检专题的 id，与索引 json/columns.json 里 self-check 的 topicId 保持一致。
private const val SELF_CHECK_TOPIC_ID = "self-check"
