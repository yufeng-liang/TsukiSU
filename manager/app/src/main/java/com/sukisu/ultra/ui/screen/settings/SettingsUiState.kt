package com.sukisu.ultra.ui.screen.settings

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.saveable.listSaver
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamiccolor.ColorSpec
import com.sukisu.ultra.data.proxy.ProxyEntry
import com.sukisu.ultra.data.proxy.ProxyHealth
import com.sukisu.ultra.data.proxy.ProxyMode
import com.sukisu.ultra.ui.UiMode
import com.sukisu.ultra.ui.util.BuiltinAppIcons
import com.sukisu.ultra.ui.util.CustomTextGroup
import com.sukisu.ultra.ui.util.HomeCardImageStyle
import com.sukisu.ultra.ui.util.HomeCardSticker
import com.sukisu.ultra.ui.util.HomeLayout
import com.sukisu.ultra.ui.util.HomeStatusAlignment

@Immutable
data class SettingsUiState(
    val uiMode: String = UiMode.DEFAULT_VALUE,
    val appLanguage: String = "",
    val checkUpdate: Boolean = true,
    val checkModuleUpdate: Boolean = true,
    val autoDeleteModuleZip: Boolean = false,
    val autoDeleteUpdateApk: Boolean = true,
    val appIconId: String = BuiltinAppIcons.DEFAULT_ID,
    val appIconDynamicColor: Boolean = false,
    val themeMode: Int = 0,
    val miuixMonet: Boolean = false,
    val keyColor: Int = 0,
    val colorStyle: String = PaletteStyle.TonalSpot.name,
    val colorSpec: String = ColorSpec.SpecVersion.SPEC_2025.name,
    val enablePredictiveBack: Boolean = true,
    // 初始值与仓库默认值（enable_swipe_dismiss=false）保持一致：sync 读仓库前的那一帧
    // 不能先闪成反向状态；仓库读回后若有已存偏好再覆盖，不在这里猜一个开关方向。
    val enableSwipeDismiss: Boolean = false,
    /** 页面转场风格，存 [com.sukisu.ultra.ui.util.NavTransitionStyle] 的 value。 */
    val navTransitionStyle: Int = 1,
    /** 一镜到底：在基础转场之上为适合的卡片→页面切换叠加共享元素展开转场。默认与仓库一致为开启。 */
    val enableOneShotTransition: Boolean = true,
    val pagerInterceptionMode: Int = 1,
    val enableBlur: Boolean = true,
    val enableProgressiveBlur: Boolean = true,
    val enableFloatingBottomBar: Boolean = true,
    val enableFloatingBottomBarBlur: Boolean = false,
    // 初始值与仓库默认值（top_bar_style=2，FLOATING_GLASS）保持一致：sync 读仓库前的那一帧
    // 不能先闪成别的档位；仓库读回后若有已存偏好再覆盖，不在这里猜一个档位。
    val topBarStyle: Int = 2,
    val topBarPillFade: Boolean = true,
    val enableNavigationBadge: Boolean = true,
    val pageScale: Float = 1.0f,
    val moduleDescriptionMaxLines: Int = 4,
    val enableWebDebugging: Boolean = false,
    val showFullStatus: Boolean = true,
    val hideHomeWarnings: Boolean = false,
    val showAiHomeCard: Boolean = true,

    // Su Compat
    val suCompatStatus: String = "",
    val suCompatMode: Int = 0, // 0: enable default, 1: disable until reboot, 2: disable always
    val isSuEnabled: Boolean = false,

    // Kernel Umount
    val kernelUmountStatus: String = "",
    val isKernelUmountEnabled: Boolean = false,

    // SELinux Hide
    val selinuxHideStatus: String = "",
    val isSelinuxHideEnabled: Boolean = false,

    // AVC log spoofing
    val avcSpoofStatus: String = "",
    val isAvcSpoofEnabled: Boolean = false,

    // Mount Hide
    val mountHideStatus: String = "",
    val isMountHideEnabled: Boolean = false,

    // SU Log
    val sulogStatus: String = "",
    val isSulogEnabled: Boolean = false,

    // Umount Modules
    val isDefaultUmountModules: Boolean = false,

    // ADB Root
    val adbRootStatus: String = "",
    val isAdbRootEnabled: Boolean = false,

    // Shell SU ADB Only
    val shellSuAdbOnlyStatus: String = "",
    val isShellSuAdbOnlyEnabled: Boolean = false,

    val isLkmMode: Boolean = false,
    val isLateLoadMode: Boolean = false,

    // Auto Jailbreak
    val autoJailbreak: Boolean = false,

    /**
     * 投稿功能的全局开关，默认关（存量升级用户由迁移逻辑保留为开）。
     *
     * 关掉后两处入口一起消失：安装本地模块时不再提示分享，模块列表也不再显示投稿按钮。
     */
    val moduleContributionEnabled: Boolean = false,

    // Soft Reboot
    // 内置 Zygisk（读写 ksud 状态）
    val builtinZygisk: Boolean = false,
    /** null，或仍需软重启的原因（pending）。 */
    val builtinZygiskProblem: String? = null,
    val useSoftReboot: Boolean = false,

    val customBackgroundUri: String = "",
    val customBackgroundUpdatedAt: Long = 0L,
    val dynamicWallpaperPath: String = "",
    val dynamicWallpaperUpdatedAt: Long = 0L,
    val dynamicWallpaperMuted: Boolean = true,
    val dynamicWallpaperFit: Int = 1,
    val dynamicWallpaperZoom: Float = 1f,
    val dynamicWallpaperOffsetX: Float = 0f,
    val dynamicWallpaperOffsetY: Float = 0f,
    val dynamicWallpaperFps: Int = 0,
    val dynamicWallpaperSpeed: Float = 1f,
    val dynamicHomeCardPath: String = "",
    val dynamicHomeCardUpdatedAt: Long = 0L,
    val dynamicHomeCardFit: Int = 1,
    val dynamicHomeCardZoom: Float = 1f,
    val dynamicHomeCardOffsetX: Float = 0f,
    val dynamicHomeCardOffsetY: Float = 0f,
    val useSystemWallpaper: Boolean = false,
    /** Cached launcher wallpaper used when [useSystemWallpaper] is on and the file exists. */
    val systemWallpaperPath: String = "",
    val isSystemWallpaperBusy: Boolean = false,
    val extractColorFromBackground: Boolean = false,
    val cardBackgroundAlphaPercent: Int = 60,
    val customBackgroundBlurPercent: Int = 50,
    val customBackgroundScrimPercent: Int = -35,
    val backgroundAppearanceExpanded: Boolean = true,
    val backgroundSectionExpanded: Boolean = true,
    val themePackageSectionExpanded: Boolean = true,
    val appearanceSectionExpanded: Boolean = true,
    val homeCardSectionExpanded: Boolean = true,
    val colorsSectionExpanded: Boolean = true,
    val bottomBarSectionExpanded: Boolean = true,
    val topBarSectionExpanded: Boolean = true,
    val interactionSectionExpanded: Boolean = true,
    val detailsSectionExpanded: Boolean = true,
    val customHomeTitle: String = "",
    val customTexts: Map<String, String> = emptyMap(),
    val themeStoreBaseUrl: String = "",
    val themeStoreToken: String = "",
    val themeStoreAuthorId: String = "",
    val themeStoreAuthorName: String = "",
    val themeStoreAdminUrl: String = "",
    val themeStoreExtraSources: List<com.sukisu.ultra.data.model.ThemeStoreSourceConfig> = emptyList(),
    val homeCardImagePath: String = "",
    val hideHomeCardStatusText: Boolean = false,
    val hideHomeCardDecoration: Boolean = false,
    val homeCardStickers: List<HomeCardSticker> = emptyList(),
    /** Custom bottom bar icon images keyed by [com.sukisu.ultra.ui.util.BottomBarIconSlot.key]. */
    val bottomBarIcons: Map<String, String> = emptyMap(),
    val homeLayout: HomeLayout = HomeLayout.CLASSIC,
    val homeStatusAlignment: HomeStatusAlignment = HomeStatusAlignment.START,
    val homeStatusScale: Float = 1f,
    val homePillScale: Float = 1f,
    val homeStatusWidthFraction: Float = 1f,
    val homeCardImageStyle: HomeCardImageStyle = HomeCardImageStyle.BANNER,
    val showHomeCardImageWithoutBackground: Boolean = false,

    val pendingImportTheme: com.sukisu.ultra.ui.util.ImportedTheme? = null,
    val showThemeImportDialog: Boolean = false,

    val adaptiveThemeActive: Boolean = false,
    val adaptiveDraftLightCaptured: Boolean = false,
    val adaptiveDraftDarkCaptured: Boolean = false,
    val adaptiveDraftComplete: Boolean = false,
    /** A complete draft carries its own shared dynamic media snapshot. */
    val adaptiveDraftDynamicWallpaper: Boolean = false,
    val adaptiveDraftDynamicHomeCard: Boolean = false,
    
    val adaptiveDraftRevision: Int = 0,

    /** Canonical JSON of the static colour / image-effect overlay, empty when disabled. */
    val customAppearanceJson: String = "",
    val customColorsPresent: Boolean = false,
    val imageEffectsPresent: Boolean = false,
    val appearance: com.sukisu.ultra.ui.util.ResolvedAppearance? = null,
    val appearanceData: com.sukisu.ultra.ui.util.AppearanceOverlayData? = null,

    // GitHub 下载加速
    // 下载链接改写是纯客户端配置，和 root 状态无关，所以放在通用设置的独立卡片里。
    val proxyMode: String = ProxyMode.AUTO.value,
    val proxyPinnedId: String = "",
    val proxyEntries: List<ProxyEntry> = emptyList(),
    val proxyHealth: List<ProxyHealth> = emptyList(),
    val proxyTesting: Boolean = false,
    /** 最近一次测速完成的时间戳；0 表示本次进程内还没测过。 */
    val proxyTestedAt: Long = 0L,
    /** 测速时的网络指纹：换网后缓存作废，延迟名次不可复用。 */
    val proxyTestedNetwork: String? = null,
)

/**
 * What a theme package import or export covers. The groups mirror the appearance page's
 * collapsible sections, and the sub-options let users pick individual parts of a group.
 */
@Immutable
data class ThemePackageOptions(
    val colors: Boolean = true,
    val backgroundImage: Boolean = true,
    val backgroundAppearance: Boolean = true,
    val homeCardImage: Boolean = true,
    val stickers: Boolean = true,
    val homeCardDisplay: Boolean = true,
    val appIcon: Boolean = true,
    val customTexts: Boolean = true,
    val customTextGroups: Set<CustomTextGroup> = CustomTextGroup.entries.toSet(),
    val interfaceMode: Boolean = true,
    val interfaceSwitches: Boolean = true,
    val interactionBehavior: Boolean = true,
    val moduleDisplay: Boolean = true,
    val customColors: Boolean = true,
    val imageEffects: Boolean = true,
    val bottomBarIcons: Boolean = true,
    /** The full-screen dynamic wallpaper (MP4/animated WebP). */
    val dynamicWallpaper: Boolean = true,
    /** The dynamic file behind the home status card. */
    val dynamicHomeCard: Boolean = true,
)

val ThemePackageOptionsSaver = listSaver<ThemePackageOptions, Boolean>(
    save = {
        listOf(
            it.colors,
            it.backgroundImage,
            it.backgroundAppearance,
            it.homeCardImage,
            it.stickers,
            it.homeCardDisplay,
            it.appIcon,
            it.customTexts,
            it.customTextGroups.contains(CustomTextGroup.HOME),
            it.customTextGroups.contains(CustomTextGroup.PAGE_MAIN),
            it.customTextGroups.contains(CustomTextGroup.PAGE_FEATURE),
            it.customTextGroups.contains(CustomTextGroup.SETTINGS),
            it.interfaceMode,
            it.interfaceSwitches,
            it.interactionBehavior,
            it.moduleDisplay,
            it.customColors,
            it.imageEffects,
            it.bottomBarIcons,
            it.dynamicWallpaper,
            it.dynamicHomeCard,
        )
    },
    restore = {
        ThemePackageOptions(
            colors = it[0],
            backgroundImage = it[1],
            backgroundAppearance = it[2],
            homeCardImage = it[3],
            stickers = it[4],
            homeCardDisplay = it[5],
            appIcon = it[6],
            customTexts = it[7],
            customTextGroups = buildSet {
                if (it.getOrElse(8) { true }) add(CustomTextGroup.HOME)
                if (it.getOrElse(9) { true }) add(CustomTextGroup.PAGE_MAIN)
                if (it.getOrElse(10) { true }) add(CustomTextGroup.PAGE_FEATURE)
                if (it.getOrElse(11) { true }) add(CustomTextGroup.SETTINGS)
            },
            interfaceMode = it.getOrElse(12) { true },
            interfaceSwitches = it.getOrElse(13) { true },
            interactionBehavior = it.getOrElse(14) { true },
            moduleDisplay = it.getOrElse(15) { true },
            customColors = it.getOrElse(16) { true },
            imageEffects = it.getOrElse(17) { true },
            bottomBarIcons = it.getOrElse(18) { true },
            dynamicWallpaper = it.getOrElse(19) { true },
            dynamicHomeCard = it.getOrElse(20) { true },
        )
    },
)

@Immutable
data class SettingsScreenActions(
    val onSetCheckUpdate: (Boolean) -> Unit = {},
    val onSetCheckModuleUpdate: (Boolean) -> Unit = {},
    val onSetAutoDeleteModuleZip: (Boolean) -> Unit = {},
    val onSetAutoDeleteUpdateApk: (Boolean) -> Unit = {},
    val onOpenTheme: () -> Unit = {},
    val onOpenThemeStore: () -> Unit = {},
    val onSetUiModeIndex: (Int) -> Unit = {},
    val onOpenProfileTemplate: () -> Unit = {},
    val onSetLanguage: (String) -> Unit = {},
    val onSetSuCompatMode: (Int) -> Unit = {},
    val onSetKernelUmountEnabled: (Boolean) -> Unit = {},
    val onSetSelinuxHideEnabled: (Boolean) -> Unit = {},
    val onSetAvcSpoofEnabled: (Boolean) -> Unit = {},
    val onSetMountHideEnabled: (Boolean) -> Unit = {},
    val onSetSulogEnabled: (Boolean) -> Unit = {},
    val onSetAdbRootEnabled: (Boolean) -> Unit = {},
    val onSetShellSuAdbOnlyEnabled: (Boolean) -> Unit = {},
    val onSetDefaultUmountModules: (Boolean) -> Unit = {},
    val onSetEnableWebDebugging: (Boolean) -> Unit = {},
    val onSetAutoJailbreak: (Boolean) -> Unit = {},
    val onSetModuleContributionEnabled: (Boolean) -> Unit = {},
    val onSetUseSoftReboot: (Boolean) -> Unit = {},
    val onSetBuiltinZygisk: (Boolean) -> Unit = {},
    val onDismissBuiltinZygiskFailure: () -> Unit = {},
    val onOpenModuleUpload: () -> Unit = {},
    val onOpenAbout: () -> Unit = {},
    val onOpenTools: () -> Unit = {},
    val onOpenSusfsConfig: () -> Unit = {},
    val onOpenBackup: () -> Unit = {},
    val onOpenPackageRename: () -> Unit = {},
    val onOpenExtensions: () -> Unit = {},
    val onOpenBuiltinZygisk: () -> Unit = {},
    val onSetProxyMode: (String) -> Unit = {},
    val onSetProxyPinnedId: (String) -> Unit = {},
    val onTestProxies: () -> Unit = {},
    /** 进入页面时自动测速；内部带 3 分钟缓存，不会重复请求。 */
    val onEnsureProxyTested: () -> Unit = {},
    val onOpenProxySettings: () -> Unit = {},
    /** 一级页「模块与扩展」分组的入口。 */
    val onOpenModuleSettings: () -> Unit = {},
    /** 一级页「Root 与安全」分组的入口。 */
    val onOpenRootSecurity: () -> Unit = {},
    /** 一级页「诊断与维护」分组的入口。 */
    val onOpenMaintenance: () -> Unit = {},
    /** 顶栏放大镜：进入设置搜索页。 */
    val onOpenSearch: () -> Unit = {},
)
