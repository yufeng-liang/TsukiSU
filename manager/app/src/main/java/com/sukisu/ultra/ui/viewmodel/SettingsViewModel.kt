@file:Suppress("RETURN_VALUE_NOT_USED", "RETURN_VALUE_NOT_USED_COERCION")

package com.sukisu.ultra.ui.viewmodel

import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.sukisu.ultra.ui.util.SELF_UPDATE_REPO
import androidx.core.content.edit
import android.net.Uri
import android.system.OsConstants
import android.widget.Toast
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamiccolor.ColorSpec
import com.sukisu.ultra.Natives
import com.sukisu.ultra.R
import com.sukisu.ultra.data.proxy.ProxyEntry
import com.sukisu.ultra.data.proxy.ProxyHealth
import com.sukisu.ultra.data.proxy.ProxyMode
import com.sukisu.ultra.data.proxy.ProxyRuntime
import com.sukisu.ultra.data.repository.SettingsRepository
import com.sukisu.ultra.data.repository.SettingsRepositoryImpl
import com.sukisu.ultra.ksuApp
import com.sukisu.ultra.ui.screen.colorpalette.ColorPaletteUiState
import com.sukisu.ultra.ui.screen.settings.SettingsUiState
import com.sukisu.ultra.ui.screen.settings.ThemePackageOptions
import com.sukisu.ultra.ui.theme.ColorMode
import com.sukisu.ultra.ui.theme.ThemeController
import com.sukisu.ultra.ui.util.CustomTextGroup
import com.sukisu.ultra.ui.util.CustomTextKey
import com.sukisu.ultra.ui.util.AdaptiveThemeDraft
import com.sukisu.ultra.ui.util.AdaptiveThemeState
import com.sukisu.ultra.ui.util.AdaptiveThemeStore
import com.sukisu.ultra.ui.util.AdaptiveThemeVariantState
import com.sukisu.ultra.ui.util.AppearanceOverlayData
import com.sukisu.ultra.ui.util.AppearanceOverlayStore
import com.sukisu.ultra.ui.component.background.DynamicWallpaperTarget
import com.sukisu.ultra.ui.component.background.DynamicWallpaperTransform
import com.sukisu.ultra.ui.util.ImageStorage
import com.sukisu.ultra.ui.util.loadFeatureStates
import com.sukisu.ultra.ui.util.ImportedThemeVariant
import com.sukisu.ultra.ui.util.ThemePackageAdaptiveExport
import com.sukisu.ultra.ui.util.ThemePackageVariantExport
import com.sukisu.ultra.ui.util.ThemeVariantData
import com.sukisu.ultra.ui.util.customTextsInGroups
import com.sukisu.ultra.ui.screen.module.ModuleNameSort
import com.sukisu.ultra.ui.util.BuiltinAppIcon
import com.sukisu.ultra.ui.util.BuiltinAppIcons
import com.sukisu.ultra.ui.util.BottomBarIconSlot
import com.sukisu.ultra.ui.util.HomeCardSticker
import com.sukisu.ultra.ui.util.HomeCardStickerTransform
import com.sukisu.ultra.ui.util.HomeCardImageStyle
import com.sukisu.ultra.ui.util.HomeLayout
import com.sukisu.ultra.ui.util.NavTransitionStyle
import com.sukisu.ultra.ui.util.HomeStatusAlignment
import com.sukisu.ultra.ui.util.HomeStatusStyle
import com.sukisu.ultra.ui.util.ImportedTheme
import com.sukisu.ultra.ui.util.ThemePackageData
import com.sukisu.ultra.ui.util.ThemePackageStorage
import com.sukisu.ultra.ui.util.ThemeTrialManager
import com.sukisu.ultra.ui.util.findActivity
import java.io.File

/** 进入加速页时复用上次测速结果的窗口；超过这个时间才重新探测。 */
private const val PROXY_TEST_CACHE_MS = 3 * 60 * 1000L

/**
 * 测速样本：本 fork 的 latest release 页。
 *
 * 以前 sampleUrl 传 null，探测的是代理根路径——那只能证明「这台机器活着」，很多代理根路径
 * 直接回 200 或 403，和真实下载毫无关系，设置页的延迟排序因此系统性偏悲观。用 release 页
 * （真实下载的重定向起点）更接近用户点「更新」时走的路径。
 */
private val PROXY_TEST_SAMPLE_URL = "https://github.com/$SELF_UPDATE_REPO/releases/latest"

/**
 * 按测速延迟升序排列代理；不可达/未测统一排在最后。
 *
 * [sortedWith] 是稳定排序，所以同延迟、以及都排在最后的条目会保持原有相对顺序。
 */
private fun sortProxyEntriesByLatency(
    entries: List<ProxyEntry>,
    health: Map<String, ProxyHealth>,
): List<ProxyEntry> = entries.sortedWith(
    compareBy<ProxyEntry> { entry ->
        val item = health[entry.id]
        if (item == null || !item.reachable) Long.MAX_VALUE else item.latencyMs
    },
)

private data class CurrentThemePayload(
    val data: ThemePackageData,
    val backgroundFile: File?,
    val cardBackgroundFile: File?,
    val stickerFiles: List<File>,
    val bottomBarIconFiles: Map<String, File> = emptyMap(),
    val adaptive: ThemePackageAdaptiveExport? = null,
)

/** 设置页要展示状态的内核 feature，取值为 ksud feature_id 里的 snake_case 名。 */
private object FeatureIds {
    const val SU_COMPAT = "su_compat"
    const val KERNEL_UMOUNT = "kernel_umount"
    const val SULOG = "sulog"
    const val ADB_ROOT = "adb_root"
    const val SELINUX_HIDE = "selinux_hide"
    const val SHELL_SU_ADB_ONLY = "shell_su_adb_only"
    const val MOUNT_HIDE = "mount_hide"
    const val AVC_SPOOF = "avc_spoof"
    val ALL = listOf(
        SU_COMPAT, KERNEL_UMOUNT, SULOG, ADB_ROOT,
        SELINUX_HIDE, SHELL_SU_ADB_ONLY, MOUNT_HIDE, AVC_SPOOF,
    )
}

/**
 * 只用同步数据源（SharedPreferences、Natives ioctl、本地文件）拼出设置页状态。
 *
 * 依赖内核 feature 的 12 个字段不在这里算，留给 refreshFeatureStates 异步回填；其余字段都只花几毫秒，
 * 同步算完可以让设置页第一帧就显示真实值（旧实现整页等十几条 root shell 查询，首帧只能画默认值）。
 */
private fun syncSettingsState(repo: SettingsRepository, base: SettingsUiState): SettingsUiState {
    val appearanceData = AppearanceOverlayStore.data(repo)
    val systemWallpaperPath = ImageStorage.systemWallpaperFile(ksuApp)
        .takeIf { it.isFile }?.absolutePath.orEmpty()
    return base.copy(
        uiMode = repo.uiMode,
        appLanguage = repo.appLanguage,
        checkUpdate = repo.checkUpdate,
        checkModuleUpdate = repo.checkModuleUpdate,
        appIconId = repo.appIconId,
        appIconDynamicColor = repo.appIconDynamicColor,
        backgroundAppearanceExpanded = repo.backgroundAppearanceExpanded,
        backgroundSectionExpanded = repo.backgroundSectionExpanded,
        themePackageSectionExpanded = repo.themePackageSectionExpanded,
        appearanceSectionExpanded = repo.appearanceSectionExpanded,
        homeCardSectionExpanded = repo.homeCardSectionExpanded,
        colorsSectionExpanded = repo.colorsSectionExpanded,
        bottomBarSectionExpanded = repo.bottomBarSectionExpanded,
        interactionSectionExpanded = repo.interactionSectionExpanded,
        detailsSectionExpanded = repo.detailsSectionExpanded,
        customHomeTitle = repo.customHomeTitle,
        customTexts = repo.customTexts,
        adaptiveThemeActive = AdaptiveThemeStore.isActive(repo),
        adaptiveDraftLightCaptured = AdaptiveThemeStore.loadDraft(repo)?.light != null,
        adaptiveDraftDarkCaptured = AdaptiveThemeStore.loadDraft(repo)?.dark != null,
        adaptiveDraftComplete = AdaptiveThemeStore.loadDraft(repo)?.complete == true,
        homeCardImagePath = repo.homeCardImagePath,
        hideHomeCardStatusText = repo.hideHomeCardStatusText,
        hideHomeCardDecoration = repo.hideHomeCardDecoration,
        homeCardStickers = repo.homeCardStickers,
        bottomBarIcons = repo.bottomBarIcons,
        homeLayout = HomeLayout.fromValue(repo.homeLayout),
        homeStatusAlignment = HomeStatusAlignment.fromValue(repo.homeStatusAlignment),
        homeStatusScale = HomeStatusStyle.coerceScale(repo.homeStatusScale),
        homePillScale = HomeStatusStyle.coercePillScale(repo.homePillScale),
        homeStatusWidthFraction = HomeStatusStyle.coerceWidth(repo.homeStatusWidthFraction),
        homeCardImageStyle = HomeCardImageStyle.fromValue(repo.homeCardImageStyle),
        showHomeCardImageWithoutBackground = repo.showHomeCardImageWithoutBackground,
        customAppearanceJson = repo.customAppearanceJson,
        customColorsPresent = appearanceData?.colors != null,
        imageEffectsPresent = appearanceData?.image != null,
        appearance = AppearanceOverlayStore.load(repo),
        appearanceData = appearanceData,
        themeMode = repo.themeMode,
        miuixMonet = repo.miuixMonet,
        keyColor = repo.keyColor,
        enablePredictiveBack = repo.enablePredictiveBack,
        enableSwipeDismiss = repo.enableSwipeDismiss,
        navTransitionStyle = repo.navTransitionStyle,
        pagerInterceptionMode = repo.pagerInterceptionMode,
        enableBlur = repo.enableBlur,
        enableProgressiveBlur = repo.enableProgressiveBlur,
        enableFloatingBottomBar = repo.enableFloatingBottomBar,
        enableFloatingBottomBarBlur = repo.enableFloatingBottomBarBlur,
        enableNavigationBadge = repo.enableNavigationBadge,
        pageScale = repo.pageScale,
        moduleDescriptionMaxLines = repo.moduleDescriptionMaxLines,
        enableWebDebugging = repo.enableWebDebugging,
        autoDeleteModuleZip = repo.autoDeleteModuleZip,
        autoDeleteUpdateApk = repo.autoDeleteUpdateApk,
        showFullStatus = repo.showFullStatus,
        hideHomeWarnings = repo.hideHomeWarnings,
        showAiHomeCard = repo.showAiHomeCard,
        colorStyle = repo.colorStyle,
        colorSpec = repo.colorSpec,
        // su_compat 的首帧近似值：内核开关 + 本地偏好，异步拿到被强制状态后再校正
        suCompatMode = when {
            !Natives.isSuEnabled() -> 1
            repo.getSuCompatModePref() == 0 -> 2
            else -> 0
        },
        isSuEnabled = Natives.isSuEnabled(),
        isKernelUmountEnabled = Natives.isKernelUmountEnabled(),
        isSelinuxHideEnabled = Natives.isSelinuxHideEnabled(),
        isAvcSpoofEnabled = Natives.isAvcSpoofEnabled(),
        isMountHideEnabled = Natives.isMountHideEnabled(),
        isDefaultUmountModules = repo.isDefaultUmountModules(),
        isLkmMode = repo.isLkmMode(),
        autoJailbreak = repo.autoJailbreak,
        moduleContributionEnabled = repo.isModuleContributionEnabled(),
        useSoftReboot = repo.useSoftReboot,
        builtinZygisk = repo.builtinZygisk,
        isLateLoadMode = Natives.isLateLoadMode,
        customBackgroundUri = repo.customBackgroundUri,
        customBackgroundUpdatedAt = repo.customBackgroundUpdatedAt,
        useSystemWallpaper = repo.useSystemWallpaper && systemWallpaperPath.isNotEmpty(),
        systemWallpaperPath = systemWallpaperPath,
        // 与类内私有扩展 derivesKeyColorFromBackground 同义：开启「跟随背景取色」且颜色还没算出时才算待取色
        extractColorFromBackground = repo.extractColorFromBackground && repo.keyColor == 0,
        cardBackgroundAlphaPercent = repo.cardBackgroundAlphaPercent,
        customBackgroundBlurPercent = repo.customBackgroundBlurPercent,
        customBackgroundScrimPercent = repo.customBackgroundScrimPercent,
    )
}

class SettingsViewModel(
    private val repo: SettingsRepository = SettingsRepositoryImpl()
) : ViewModel() {

    private val _uiState = MutableStateFlow(SettingsUiState())

    /** feature 状态在这个窗口内只向内核取一次，避免同一页面连续 refresh 反复起 shell（一次约 200ms）。 */
    private val featureRefreshTtlMs = 1_500L
    private var featureRefreshStartedAt = 0L
    private var featureRefreshJob: Job? = null
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    /**
     * The appearance page's own state. It is derived from [uiState] only when a setting actually
     * changes, so enum/string parsing and the preview inputs never run per recomposition.
     */
    val colorPaletteState: StateFlow<ColorPaletteUiState> = _uiState
        .map { it.toColorPaletteUiState() }
        .distinctUntilChanged()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = _uiState.value.toColorPaletteUiState(),
        )

    /**
     * Incremented whenever the background seed is about to be recomputed or replaced. A scoring
     * run only commits its result while its generation is still current, so a slower run started
     * by an earlier tap cannot overwrite a newer choice.
     */
    private var seedGeneration = 0

    
    private var wallpaperGeneration = 0

    init {
        // 构造时先把便宜状态同步上屏，Activity 新建后设置页第一帧就是真实值，
        // 而不是默认值等异步结果回来再改写（以前表现为开关「先关后开」）。
        _uiState.update { syncSettingsState(repo, it) }
        // 内核 feature 状态留给真正展示它的页面（设置页与三个二级页）触发：
        // 任何页面都不进设置时，启动过程不再多起两条 root shell。
        // 代理配置不在 SettingsRepository 里，启动时单独读一次再填进 UI 状态，
        // 否则设置页会先闪一下默认的「自动选优」。
        viewModelScope.launch {
            try {
                val (mode, pinnedId) = withContext(Dispatchers.IO) {
                    ProxyRuntime.prefs.mode() to ProxyRuntime.prefs.pinnedId().orEmpty()
                }
                _uiState.update { it.copy(proxyMode = mode.value, proxyPinnedId = pinnedId) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // 读不到就保持默认值（自动选优），设置页照常可用
            }
            refreshProxyEntries()
        }
    }

    fun refresh() {
        // prefs + Natives ioctl + 本地文件都能同步读完，先一步上屏，页面不必等 shell 返回才正确。
        _uiState.update { syncSettingsState(repo, it) }
        refreshFeatureStatesSoon()
    }

    /**
     * 调度一次内核 feature 回填：正在跑就复用同一次，刚跑过（TTL 窗口内）就直接跳过。
     *
     * 设置页切回、二级页进出、Activity 恢复都会调 [refresh]，没有这层保护会重复起 shell。
     */
    private fun refreshFeatureStatesSoon() {
        if (featureRefreshJob?.isActive == true) return
        val now = SystemClock.elapsedRealtime()
        if (featureRefreshStartedAt != 0L && now - featureRefreshStartedAt < featureRefreshTtlMs) return
        featureRefreshStartedAt = now
        featureRefreshJob = viewModelScope.launch {
            try {
                refreshFeatureStates()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // 取不到内核 feature 就保持同步算出的值，设置页照常可用
            }
        }
    }

    /**
     * 异步回填 12 个依赖内核 feature 的字段。
     *
     * 整批只花两条 shell 命令（feature list + 一个批量 config 读取），结果一次 copy 上屏，
     * 避免出现「逐个开关陆续跳变」的观感。
     */
    private suspend fun refreshFeatureStates() {
        val states = loadFeatureStates(FeatureIds.ALL)
        if (states.isEmpty()) return
        fun statusOf(id: String) = states[id]?.status.orEmpty()
        fun kernelOf(id: String) = states[id]?.kernelValue
        fun configOf(id: String) = states[id]?.configValue
        val isSuEnabled = Natives.isSuEnabled()
        val suCompatStatus = statusOf(FeatureIds.SU_COMPAT)
        val sulogStatus = statusOf(FeatureIds.SULOG)
        val adbRootStatus = statusOf(FeatureIds.ADB_ROOT)
        val shellSuAdbOnlyStatus = statusOf(FeatureIds.SHELL_SU_ADB_ONLY)
        _uiState.update {
            it.copy(
                suCompatStatus = suCompatStatus,
                // forced 时以生效值为准，持久化值被内核忽略
                suCompatMode = when {
                    suCompatStatus == "forced" -> if (isSuEnabled) 0 else 2
                    configOf(FeatureIds.SU_COMPAT) == 0L -> 2
                    !isSuEnabled -> 1
                    else -> 0
                },
                isSuEnabled = isSuEnabled,
                kernelUmountStatus = statusOf(FeatureIds.KERNEL_UMOUNT),
                isKernelUmountEnabled = Natives.isKernelUmountEnabled(),
                selinuxHideStatus = statusOf(FeatureIds.SELINUX_HIDE),
                isSelinuxHideEnabled = Natives.isSelinuxHideEnabled(),
                avcSpoofStatus = statusOf(FeatureIds.AVC_SPOOF),
                isAvcSpoofEnabled = Natives.isAvcSpoofEnabled(),
                mountHideStatus = statusOf(FeatureIds.MOUNT_HIDE),
                isMountHideEnabled = Natives.isMountHideEnabled(),
                sulogStatus = sulogStatus,
                isSulogEnabled = if (sulogStatus == "forced") {
                    kernelOf(FeatureIds.SULOG) == 1L
                } else {
                    configOf(FeatureIds.SULOG) == 1L
                },
                adbRootStatus = adbRootStatus,
                isAdbRootEnabled = if (adbRootStatus == "forced") {
                    kernelOf(FeatureIds.ADB_ROOT) == 1L
                } else {
                    configOf(FeatureIds.ADB_ROOT) == 1L
                },
                shellSuAdbOnlyStatus = shellSuAdbOnlyStatus,
                isShellSuAdbOnlyEnabled = if (shellSuAdbOnlyStatus == "forced") {
                    kernelOf(FeatureIds.SHELL_SU_ADB_ONLY) == 1L
                } else {
                    configOf(FeatureIds.SHELL_SU_ADB_ONLY) == 1L
                },
            )
        }
    }

    fun stagePickedBackground(context: Context, uri: Uri, onReady: (String?) -> Unit) {
        viewModelScope.launch {
            val path = ImageStorage.stageUri(context, uri)
            if (path == null) {
                Toast.makeText(
                    ksuApp,
                    R.string.background_crop_prepare_failed,
                    Toast.LENGTH_SHORT,
                ).show()
            }
            onReady(path)
        }
    }

    fun stageCurrentBackground(context: Context, onReady: (String?) -> Unit) {
        viewModelScope.launch {
            val current = repo.customBackgroundUri
            val path = if (current.isNotEmpty()) {
                ImageStorage.stageFile(context, File(current))
            } else {
                null
            }
            if (path == null) {
                Toast.makeText(
                    ksuApp,
                    R.string.background_crop_prepare_failed,
                    Toast.LENGTH_SHORT,
                ).show()
            }
            onReady(path)
        }
    }

    suspend fun finishBackgroundCrop(
        context: Context,
        output: File,
        sourcePath: String?,
    ): Boolean = withContext(Dispatchers.IO) {
        val savedPath = ImageStorage.replace(context, output) ?: return@withContext false
        deactivateAdaptiveTheme()
        runCatching { if (output.isFile) output.delete() }
        ImageStorage.discardStaged(sourcePath)
        val seed = if (repo.derivesKeyColorFromBackground()) {
            ImageStorage.extractSeedColor(File(savedPath), repo.keyColor)
        } else {
            repo.keyColor
        }
        repo.customBackgroundUri = savedPath
        repo.customBackgroundUpdatedAt = System.currentTimeMillis()
        repo.keyColor = seed
        _uiState.update {
            it.copy(
                customBackgroundUri = savedPath,
                customBackgroundUpdatedAt = repo.customBackgroundUpdatedAt,
                keyColor = seed,
            )
        }
        true
    }

    suspend fun applyOriginalBackground(context: Context, sourcePath: String): Boolean =
        withContext(Dispatchers.IO) {
            val source = File(sourcePath)
            if (!source.isFile) return@withContext false
            finishBackgroundCrop(context, source, null)
        }

    fun refreshBackgroundAppearance() {
        if (repo.useSystemWallpaper) {
            viewModelScope.launch {
                refreshSystemWallpaperCache()
                updateBackgroundAppearanceState()
            }
        } else {
            updateBackgroundAppearanceState()
        }
    }

    private suspend fun refreshSystemWallpaperCache() {
        val generation = wallpaperGeneration
        val derivesKeyColor = repo.derivesKeyColorFromBackground()
        val result = ImageStorage.captureSystemWallpaper(ksuApp, force = false)
        if (generation != wallpaperGeneration) return
        if (result.changed) {
            repo.customBackgroundUpdatedAt = System.currentTimeMillis()
            if (derivesKeyColor && result.path != null) {
                repo.keyColor = ImageStorage.extractSeedColor(File(result.path), repo.keyColor)
            }
        }
        if (result.path == null) {
            // The cache cannot be decoded or rebuilt; fall back to the picked image.
            repo.useSystemWallpaper = false
        }
    }

    private fun updateBackgroundAppearanceState() {
        val useSystemWallpaper = repo.useSystemWallpaper
        val systemWallpaperPath = ImageStorage.systemWallpaperFile(ksuApp)
            .takeIf { it.isFile }?.absolutePath.orEmpty()
        _uiState.update {
            it.copy(
                customBackgroundUri = repo.customBackgroundUri,
                customBackgroundUpdatedAt = repo.customBackgroundUpdatedAt,
                cardBackgroundAlphaPercent = repo.cardBackgroundAlphaPercent,
                customBackgroundBlurPercent = repo.customBackgroundBlurPercent,
                customBackgroundScrimPercent = repo.customBackgroundScrimPercent,
                keyColor = repo.keyColor,
                useSystemWallpaper = useSystemWallpaper && systemWallpaperPath.isNotEmpty(),
                systemWallpaperPath = systemWallpaperPath,
                extractColorFromBackground = repo.derivesKeyColorFromBackground(),
            )
        }
    }

    fun setUseSystemWallpaper(context: Context, enabled: Boolean) {
        if (!enabled) {
            wallpaperGeneration++
            repo.useSystemWallpaper = false
            _uiState.update {
                it.copy(
                    useSystemWallpaper = false,
                    systemWallpaperPath = "",
                    isSystemWallpaperBusy = false,
                )
            }
            return
        }
        if (_uiState.value.isSystemWallpaperBusy) return
        val generation = ++wallpaperGeneration
        _uiState.update { it.copy(isSystemWallpaperBusy = true) }
        viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    ImageStorage.captureSystemWallpaper(context, force = true)
                }
                if (generation != wallpaperGeneration) return@launch
                if (result.path == null) {
                    Toast.makeText(
                        ksuApp,
                        R.string.settings_system_wallpaper_failed,
                        Toast.LENGTH_SHORT,
                    ).show()
                    return@launch
                }

                val keyColor = if (repo.derivesKeyColorFromBackground()) {
                    withContext(Dispatchers.IO) {
                        ImageStorage.extractSeedColor(File(result.path), repo.keyColor)
                    }
                } else {
                    repo.keyColor
                }
                val updatedAt = System.currentTimeMillis()
                deactivateAdaptiveTheme()
                repo.useSystemWallpaper = true
                repo.customBackgroundUpdatedAt = updatedAt
                if (repo.derivesKeyColorFromBackground()) repo.keyColor = keyColor
                _uiState.update {
                    it.copy(
                        useSystemWallpaper = true,
                        systemWallpaperPath = result.path,
                        customBackgroundUpdatedAt = updatedAt,
                        keyColor = keyColor,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                Toast.makeText(
                    ksuApp,
                    R.string.settings_system_wallpaper_failed,
                    Toast.LENGTH_SHORT,
                ).show()
            } finally {
                _uiState.update { it.copy(isSystemWallpaperBusy = false) }
            }
        }
    }

    fun setExtractColorFromBackground(enabled: Boolean) {
        val generation = ++seedGeneration
        repo.extractColorFromBackground = enabled
        if (!enabled) {
            // 关闭取色时清掉挂起的种子，避免 MainActivity 一直用旧颜色覆盖手动选择。
            clearPendingSeed()
            _uiState.update { it.copy(extractColorFromBackground = false) }
            return
        }
        // The palette keeps the current color until the background has been scored, so there is
        // no flash through the system default; the pending color is published to the activity.
        val previousKeyColor = repo.keyColor
        // Commit the flip first so the switch responds immediately; the seed lands when the
        // background has been scored (decoding it can take a while on large wallpapers).
        _uiState.update { it.copy(extractColorFromBackground = true) }

        val background = repo.activeBackgroundFile() ?: return

        viewModelScope.launch {
            publishPendingSeed(previousKeyColor)
            val seed = ImageStorage.extractSeedColor(background, previousKeyColor)
            // Skip the write if another tap or color pick started a newer run in the meantime.
            if (generation != seedGeneration) return@launch
            clearPendingSeed()
            repo.keyColor = seed
            _uiState.update { it.copy(keyColor = seed) }
        }
    }

    fun clearCustomBackground(context: Context) {
        deactivateAdaptiveTheme()
        seedGeneration++
        clearPendingSeed()
        viewModelScope.launch(Dispatchers.IO) {
            ImageStorage.clear(context)
            repo.customBackgroundUri = ""
            repo.customBackgroundUpdatedAt = System.currentTimeMillis()
            _uiState.update {
                it.copy(
                    customBackgroundUri = "",
                    customBackgroundUpdatedAt = repo.customBackgroundUpdatedAt,
                )
            }
        }
    }

    fun stageDynamicWallpaper(
        context: Context,
        uri: Uri,
        onResult: (ImageStorage.DynamicWallpaperResult) -> Unit,
    ) {
        viewModelScope.launch {
            val result = try {
                ImageStorage.stageDynamicWallpaper(context, uri)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                ImageStorage.DynamicWallpaperResult.Failed
            }
            onResult(result)
        }
    }

    fun commitDynamicWallpaper(
        context: Context,
        stagedPath: String,
        target: DynamicWallpaperTarget = DynamicWallpaperTarget.APP,
        onResult: (Boolean) -> Unit,
    ) {
        viewModelScope.launch {
            val result = try {
                when (target) {
                    DynamicWallpaperTarget.APP ->
                        ImageStorage.commitStagedDynamicWallpaper(context, stagedPath)

                    DynamicWallpaperTarget.CARD ->
                        ImageStorage.commitStagedDynamicHomeCard(context, stagedPath)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
            if (result is ImageStorage.DynamicWallpaperResult.Ready) {
                ImageStorage.discardStagedDynamicWallpaper(stagedPath)
                val updatedAt = System.currentTimeMillis()
                when (target) {
                    DynamicWallpaperTarget.APP -> {
                        repo.dynamicWallpaperPath = result.path
                        repo.dynamicWallpaperUpdatedAt = updatedAt
                        _uiState.update {
                            it.copy(
                                dynamicWallpaperPath = result.path,
                                dynamicWallpaperUpdatedAt = updatedAt,
                            )
                        }
                    }

                    DynamicWallpaperTarget.CARD -> {
                        repo.dynamicHomeCardPath = result.path
                        repo.dynamicHomeCardUpdatedAt = updatedAt
                        _uiState.update {
                            it.copy(
                                dynamicHomeCardPath = result.path,
                                dynamicHomeCardUpdatedAt = updatedAt,
                            )
                        }
                    }
                }
                onResult(true)
            } else {
                onResult(false)
            }
        }
    }

    fun clearDynamicWallpaper(
        context: Context,
        target: DynamicWallpaperTarget = DynamicWallpaperTarget.APP,
        onDone: () -> Unit = {},
    ) {
        viewModelScope.launch {
            try {
                when (target) {
                    DynamicWallpaperTarget.APP -> ImageStorage.clearDynamicWallpaper(context)
                    DynamicWallpaperTarget.CARD -> ImageStorage.clearDynamicHomeCard(context)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // 文件删不掉也要继续清空设置，否则界面会一直显示旧壁纸。
            }
            val updatedAt = System.currentTimeMillis()
            when (target) {
                DynamicWallpaperTarget.APP -> {
                    repo.dynamicWallpaperPath = ""
                    repo.dynamicWallpaperUpdatedAt = updatedAt
                    _uiState.update {
                        it.copy(
                            dynamicWallpaperPath = "",
                            dynamicWallpaperUpdatedAt = updatedAt,
                        )
                    }
                }

                DynamicWallpaperTarget.CARD -> {
                    repo.dynamicHomeCardPath = ""
                    repo.dynamicHomeCardUpdatedAt = updatedAt
                    _uiState.update {
                        it.copy(
                            dynamicHomeCardPath = "",
                            dynamicHomeCardUpdatedAt = updatedAt,
                        )
                    }
                }
            }
            onDone()
        }
    }

    fun setDynamicWallpaperTransform(
        target: DynamicWallpaperTarget,
        transform: DynamicWallpaperTransform,
    ) {
        val sanitized = transform.sanitized()
        when (target) {
            DynamicWallpaperTarget.APP -> {
                repo.dynamicWallpaperFit = sanitized.fit.value
                repo.dynamicWallpaperZoom = sanitized.zoom
                repo.dynamicWallpaperOffsetX = sanitized.offsetX
                repo.dynamicWallpaperOffsetY = sanitized.offsetY
                _uiState.update {
                    it.copy(
                        dynamicWallpaperFit = sanitized.fit.value,
                        dynamicWallpaperZoom = sanitized.zoom,
                        dynamicWallpaperOffsetX = sanitized.offsetX,
                        dynamicWallpaperOffsetY = sanitized.offsetY,
                    )
                }
            }

            DynamicWallpaperTarget.CARD -> {
                repo.dynamicHomeCardFit = sanitized.fit.value
                repo.dynamicHomeCardZoom = sanitized.zoom
                repo.dynamicHomeCardOffsetX = sanitized.offsetX
                repo.dynamicHomeCardOffsetY = sanitized.offsetY
                _uiState.update {
                    it.copy(
                        dynamicHomeCardFit = sanitized.fit.value,
                        dynamicHomeCardZoom = sanitized.zoom,
                        dynamicHomeCardOffsetX = sanitized.offsetX,
                        dynamicHomeCardOffsetY = sanitized.offsetY,
                    )
                }
            }
        }
    }

    fun setDynamicWallpaperMuted(muted: Boolean) {
        repo.dynamicWallpaperMuted = muted
        _uiState.update { it.copy(dynamicWallpaperMuted = muted) }
    }

    fun setDynamicWallpaperFps(fps: Int) {
        val coerced = if (fps in intArrayOf(0, 24, 30, 60)) fps else 0
        repo.dynamicWallpaperFps = coerced
        _uiState.update { it.copy(dynamicWallpaperFps = coerced) }
    }

    fun setDynamicWallpaperSpeed(speed: Float) {
        val coerced = speed.coerceIn(0.25f, 2f)
        repo.dynamicWallpaperSpeed = coerced
        _uiState.update { it.copy(dynamicWallpaperSpeed = coerced) }
    }

    fun setTopBarSectionExpanded(expanded: Boolean) {
        repo.topBarSectionExpanded = expanded
        _uiState.update { it.copy(topBarSectionExpanded = expanded) }
    }

    fun setTopBarStyle(style: Int) {
        val coerced = style.coerceIn(0, 2)
        repo.topBarStyle = coerced
        _uiState.update { it.copy(topBarStyle = coerced) }
    }

    fun setTopBarPillFade(enabled: Boolean) {
        repo.topBarPillFade = enabled
        _uiState.update { it.copy(topBarPillFade = enabled) }
    }

    fun setCardBackgroundAlphaPercent(percent: Int) {
        repo.cardBackgroundAlphaPercent = percent
        _uiState.update { it.copy(cardBackgroundAlphaPercent = percent) }
    }

    fun setCustomBackgroundBlurPercent(percent: Int) {
        repo.customBackgroundBlurPercent = percent
        _uiState.update { it.copy(customBackgroundBlurPercent = percent) }
    }

    fun setCustomBackgroundScrimPercent(percent: Int) {
        repo.customBackgroundScrimPercent = percent
        _uiState.update { it.copy(customBackgroundScrimPercent = percent) }
    }

    fun pickBottomBarIcon(context: Context, slot: BottomBarIconSlot, uri: Uri) {
        viewModelScope.launch {
            val path = ImageStorage.saveBottomBarIcon(context, slot, uri)
            if (path != null) {
                val updated = _uiState.value.bottomBarIcons + (slot.key to path)
                repo.bottomBarIcons = updated
                _uiState.update { it.copy(bottomBarIcons = updated) }
            } else {
                Toast.makeText(context, R.string.bottom_bar_icon_failed, Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun clearBottomBarIcon(context: Context, slot: BottomBarIconSlot) {
        viewModelScope.launch {
            ImageStorage.clearBottomBarIcon(context, slot)
            val updated = _uiState.value.bottomBarIcons - slot.key
            repo.bottomBarIcons = updated
            _uiState.update { it.copy(bottomBarIcons = updated) }
        }
    }

    fun clearAllBottomBarIcons(context: Context) {
        viewModelScope.launch {
            ImageStorage.clearBottomBarIcons(context)
            repo.bottomBarIcons = emptyMap()
            _uiState.update { it.copy(bottomBarIcons = emptyMap()) }
        }
    }

    fun pickHomeCardImage(context: Context, uri: Uri) {
        viewModelScope.launch {
            val path = ImageStorage.saveHomeCardImage(context, uri)
            if (path != null) {
                deactivateAdaptiveTheme()
                repo.homeCardImagePath = path
                _uiState.update { it.copy(homeCardImagePath = path) }
            } else {
                Toast.makeText(context, R.string.home_card_image_failed, Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun clearHomeCardImage() {
        deactivateAdaptiveTheme()
        viewModelScope.launch {
            ImageStorage.clearHomeCardImage(ksuApp)
            repo.homeCardImagePath = ""
            repo.hideHomeCardStatusText = false
            repo.hideHomeCardDecoration = false
            _uiState.update {
                it.copy(
                    homeCardImagePath = "",
                    hideHomeCardStatusText = false,
                    hideHomeCardDecoration = false,
                )
            }
        }
    }

    fun setHideHomeCardStatusText(hidden: Boolean) {
        repo.hideHomeCardStatusText = hidden
        _uiState.update { it.copy(hideHomeCardStatusText = hidden) }
    }

    fun setHideHomeCardDecoration(hidden: Boolean) {
        repo.hideHomeCardDecoration = hidden
        _uiState.update { it.copy(hideHomeCardDecoration = hidden) }
    }

    fun setHomeLayout(layout: HomeLayout) {
        repo.homeLayout = layout.value
        _uiState.update { it.copy(homeLayout = layout) }
    }

    fun setHomeStatusAlignment(alignment: HomeStatusAlignment) {
        repo.homeStatusAlignment = alignment.value
        _uiState.update { it.copy(homeStatusAlignment = alignment) }
    }

    fun setHomeStatusScale(scale: Float) {
        val coerced = HomeStatusStyle.coerceScale(scale)
        repo.homeStatusScale = coerced
        _uiState.update { it.copy(homeStatusScale = coerced) }
    }

    fun setHomePillScale(scale: Float) {
        val coerced = HomeStatusStyle.coercePillScale(scale)
        repo.homePillScale = coerced
        _uiState.update { it.copy(homePillScale = coerced) }
    }

    fun setHomeStatusWidthFraction(fraction: Float) {
        val coerced = HomeStatusStyle.coerceWidth(fraction)
        repo.homeStatusWidthFraction = coerced
        _uiState.update { it.copy(homeStatusWidthFraction = coerced) }
    }

    fun setHomeCardImageStyle(style: HomeCardImageStyle) {
        repo.homeCardImageStyle = style.value
        _uiState.update { it.copy(homeCardImageStyle = style) }
    }

    fun setShowHomeCardImageWithoutBackground(show: Boolean) {
        repo.showHomeCardImageWithoutBackground = show
        _uiState.update { it.copy(showHomeCardImageWithoutBackground = show) }
    }

    fun addHomeCardSticker(context: Context, uri: Uri) {
        viewModelScope.launch {
            if (_uiState.value.homeCardStickers.size >= HomeCardSticker.MAX_COUNT) {
                Toast.makeText(context, R.string.settings_home_card_sticker_limit, Toast.LENGTH_SHORT).show()
                return@launch
            }
            val path = ImageStorage.saveHomeCardSticker(context, uri)
            if (path == null) {
                Toast.makeText(context, R.string.home_card_image_failed, Toast.LENGTH_SHORT).show()
                return@launch
            }
            // Re-read after the save: another add/remove may have completed while it ran.
            val updated = _uiState.value.homeCardStickers + HomeCardSticker(path)
            if (updated.size > HomeCardSticker.MAX_COUNT) {
                ImageStorage.deleteHomeCardSticker(ksuApp, path)
                Toast.makeText(context, R.string.settings_home_card_sticker_limit, Toast.LENGTH_SHORT).show()
                return@launch
            }
            repo.homeCardStickers = updated
            _uiState.update { it.copy(homeCardStickers = updated) }
        }
    }

    fun removeHomeCardSticker(index: Int) {
        val sticker = _uiState.value.homeCardStickers.getOrNull(index) ?: return
        viewModelScope.launch {
            ImageStorage.deleteHomeCardSticker(ksuApp, sticker.path)
            // Re-read after the delete and remove by path so concurrent edits cannot resurrect it.
            val current = _uiState.value.homeCardStickers
            val updated = current.filterNot { it.path == sticker.path }
            if (updated.size == current.size) return@launch
            repo.homeCardStickers = updated
            _uiState.update { it.copy(homeCardStickers = updated) }
        }
    }

    fun updateHomeCardStickerTransform(index: Int, transform: HomeCardStickerTransform) {
        val current = _uiState.value.homeCardStickers
        if (index !in current.indices) return
        val updated = current.toMutableList().apply {
            this[index] = this[index].copy(transform = transform.coerced())
        }
        repo.homeCardStickers = updated
        _uiState.update { it.copy(homeCardStickers = updated) }
    }

    fun exportImages(context: Context, uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val state = _uiState.value
            val backgroundFile = if (!state.useSystemWallpaper && state.customBackgroundUri.isNotEmpty()) {
                File(state.customBackgroundUri).takeIf { it.isFile }
            } else null
            val cardBackgroundFile = state.homeCardImagePath
                .takeIf { it.isNotEmpty() }
                ?.let { File(it).takeIf { f -> f.isFile } }
            val stickerFiles = state.homeCardStickers
                .map { File(it.path) }
                .filter { it.isFile }
            if (backgroundFile == null && cardBackgroundFile == null && stickerFiles.isEmpty()) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(ksuApp, R.string.theme_export_failed, Toast.LENGTH_SHORT).show()
                }
                return@launch
            }
            ImageStorage.exportImages(context, uri, backgroundFile, cardBackgroundFile, stickerFiles)
                .onSuccess {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(ksuApp, R.string.theme_export_success, Toast.LENGTH_SHORT).show()
                    }
                }
                .onFailure {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(ksuApp, R.string.theme_export_failed, Toast.LENGTH_SHORT).show()
                    }
                }
        }
    }

    fun exportCustomBackground(context: Context, uri: Uri) = exportImages(context, uri)

    /** Applies a validated static overlay. Parsing happens in the editor/package boundary. */
    fun applyCustomAppearance(data: AppearanceOverlayData) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { AppearanceOverlayStore.save(repo, data) }
            val saved = AppearanceOverlayStore.data(repo)
            _uiState.update {
                it.copy(
                    customAppearanceJson = repo.customAppearanceJson,
                    customColorsPresent = saved?.colors != null,
                    imageEffectsPresent = saved?.image != null,
                    appearance = AppearanceOverlayStore.load(repo),
                    appearanceData = saved,
                )
            }
        }
    }

    fun resetCustomAppearance() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { AppearanceOverlayStore.clear(repo) }
            _uiState.update {
                it.copy(
                    customAppearanceJson = "",
                    customColorsPresent = false,
                    imageEffectsPresent = false,
                    appearance = null,
                    appearanceData = null,
                )
            }
        }
    }

    /** Re-reads the overlay after it may have changed outside this screen (AI, packages, ...). */
    fun refreshCustomAppearance() {
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) { AppearanceOverlayStore.data(repo) }
            _uiState.update {
                it.copy(
                    customAppearanceJson = repo.customAppearanceJson,
                    customColorsPresent = saved?.colors != null,
                    imageEffectsPresent = saved?.image != null,
                    appearance = AppearanceOverlayStore.load(repo),
                    appearanceData = saved,
                )
            }
        }
    }

    fun exportTheme(context: Context, uri: Uri, options: ThemePackageOptions) {
        viewModelScope.launch {
            val payload = currentThemePayload(options)
            ThemePackageStorage.export(
                context = context,
                uri = uri,
                data = payload.data,
                backgroundFile = payload.backgroundFile,
                cardBackgroundFile = payload.cardBackgroundFile,
                cardStickerFiles = payload.stickerFiles,
                bottomBarIconFiles = payload.bottomBarIconFiles,
                adaptive = payload.adaptive,
            )
                .onSuccess {
                    Toast.makeText(ksuApp, R.string.theme_export_success, Toast.LENGTH_SHORT).show()
                }
                .onFailure {
                    Toast.makeText(ksuApp, R.string.theme_export_failed, Toast.LENGTH_SHORT).show()
                }
        }
    }

    /** Options picked in the export dialog, reused when the upload form builds a preset package. */
    private var pendingThemeUploadOptions: ThemePackageOptions? = null

    fun prepareThemeUpload(options: ThemePackageOptions) {
        pendingThemeUploadOptions = options
    }

    fun clearPendingThemeUploadOptions() {
        pendingThemeUploadOptions = null
    }

    suspend fun createCurrentThemePackage(context: Context): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val options = pendingThemeUploadOptions ?: ThemePackageOptions()
            val payload = currentThemePayload(options, preferDraft = false)
            val file = File(context.cacheDir, "theme_upload_preset.sukisu")
            ThemePackageStorage.exportToFile(
                file = file,
                data = payload.data,
                backgroundFile = payload.backgroundFile,
                cardBackgroundFile = payload.cardBackgroundFile,
                cardStickerFiles = payload.stickerFiles,
                bottomBarIconFiles = payload.bottomBarIconFiles,
                adaptive = payload.adaptive,
            ).getOrThrow()
            file
        }
    }

    private fun currentThemePayload(
        options: ThemePackageOptions,
        preferDraft: Boolean = true,
    ): CurrentThemePayload {
        val draft = if (preferDraft) {
            AdaptiveThemeStore.loadDraft(repo)?.takeIf { it.complete }
        } else {
            null
        }
        val activeAdaptive = AdaptiveThemeStore.load(repo)
        val adaptive = when {
            draft != null -> ThemePackageAdaptiveExport(
                light = buildVariantExport(requireNotNull(draft.light), options),
                dark = buildVariantExport(requireNotNull(draft.dark), options),
            )

            activeAdaptive != null -> buildAdaptiveExport(activeAdaptive, options)
            else -> null
        }
        val backgroundFile = if (options.backgroundImage) {
            if (repo.useSystemWallpaper) {
                ImageStorage.systemWallpaperFile(ksuApp).takeIf { it.isFile }
            } else {
                repo.customBackgroundUri
                    .takeIf { it.isNotEmpty() }
                    ?.let { path -> File(path).takeIf { it.isFile } }
            }
        } else null
        val cardBackgroundFile = if (options.homeCardImage) {
            repo.homeCardImagePath
                .takeIf { it.isNotEmpty() }
                ?.let { path -> File(path).takeIf { it.isFile } }
        } else null
        val stickerEntries = if (options.stickers) {
            repo.homeCardStickers.filter { File(it.path).isFile }
        } else {
            emptyList()
        }
        val cardStickerFiles = stickerEntries.map { File(it.path) }
        val bottomBarIconFiles = if (options.bottomBarIcons) {
            repo.bottomBarIcons.mapNotNull { (slot, path) ->
                if (BottomBarIconSlot.fromKey(slot) == null) return@mapNotNull null
                File(path).takeIf { it.isFile }?.let { slot to it }
            }.toMap()
        } else {
            emptyMap()
        }
        val builtinIconIds = setOf(
            BuiltinAppIcons.DEFAULT_ID,
            BuiltinAppIcons.KERNELSU_ID,
            BuiltinAppIcons.LOGO_ID,
            BuiltinAppIcons.ZAKO_ID,
        )
        val exportedIconId = if (repo.appIconId in builtinIconIds) {
            repo.appIconId
        } else {
            BuiltinAppIcons.DEFAULT_ID
        }
        val data = ThemePackageData(
            version = if (adaptive != null) {
                ThemePackageStorage.ADAPTIVE_VERSION
            } else {
                ThemePackageStorage.BASE_VERSION
            },
            themeMode = repo.themeMode.takeIf { options.colors },
            miuixMonet = repo.miuixMonet.takeIf { options.colors },
            keyColor = repo.keyColor.takeIf { options.colors },
            colorStyle = repo.colorStyle.takeIf { options.colors },
            colorSpec = repo.colorSpec.takeIf { options.colors },
            cardBackgroundAlphaPercent = repo.cardBackgroundAlphaPercent.takeIf { options.backgroundAppearance },
            customBackgroundBlurPercent = repo.customBackgroundBlurPercent.takeIf { options.backgroundAppearance },
            customBackgroundScrimPercent = repo.customBackgroundScrimPercent.takeIf { options.backgroundAppearance },
            hasBackground = if (options.backgroundImage) backgroundFile != null else null,
            hasCardBackground = if (options.homeCardImage) cardBackgroundFile != null else null,
            hideHomeCardStatusText = repo.hideHomeCardStatusText.takeIf { options.homeCardDisplay },
            hideHomeCardDecoration = repo.hideHomeCardDecoration.takeIf { options.homeCardDisplay },
            homeLayout = HomeLayout.fromValue(repo.homeLayout).value.takeIf { options.homeCardDisplay },
homeStatusAlignment = HomeStatusAlignment.fromValue(repo.homeStatusAlignment).value
                .takeIf { options.homeCardDisplay },
            homeStatusScale = HomeStatusStyle.coerceScale(repo.homeStatusScale)
                .takeIf { options.homeCardDisplay },
            homePillScale = HomeStatusStyle.coercePillScale(repo.homePillScale)
                .takeIf { options.homeCardDisplay },
            homeStatusWidthFraction = HomeStatusStyle.coerceWidth(repo.homeStatusWidthFraction)
                .takeIf { options.homeCardDisplay },
            homeCardImageStyle = HomeCardImageStyle.fromValue(repo.homeCardImageStyle).value
                .takeIf { options.homeCardDisplay },
            showHomeCardImageWithoutBackground = repo.showHomeCardImageWithoutBackground
                .takeIf { options.homeCardDisplay },
            homeCardStickerTransforms = if (options.stickers) {
                stickerEntries.map { it.transform }
            } else {
                null
            },
            uiMode = repo.uiMode.takeIf { options.interfaceMode },
            appIconId = exportedIconId.takeIf { options.appIcon },
            enableBlur = repo.enableBlur.takeIf { options.interfaceSwitches },
            enableProgressiveBlur = repo.enableProgressiveBlur.takeIf { options.interfaceSwitches },
            enableFloatingBottomBar = repo.enableFloatingBottomBar.takeIf { options.interfaceSwitches },
            enableFloatingBottomBarBlur = repo.enableFloatingBottomBarBlur.takeIf { options.interfaceSwitches },
            enableNavigationBadge = repo.enableNavigationBadge.takeIf { options.interfaceSwitches },
            enablePredictiveBack = repo.enablePredictiveBack.takeIf { options.interactionBehavior },
            enableSwipeDismiss = repo.enableSwipeDismiss.takeIf { options.interactionBehavior },
            pagerInterceptionMode = repo.pagerInterceptionMode.takeIf { options.interactionBehavior },
            pageScale = repo.pageScale.takeIf { options.interactionBehavior },
            moduleSortEnabledFirst = repo.moduleSortEnabledFirst.takeIf { options.moduleDisplay },
            moduleSortActionFirst = repo.moduleSortActionFirst.takeIf { options.moduleDisplay },
            moduleSortWebUiFirst = repo.moduleSortWebUiFirst.takeIf { options.moduleDisplay },
            moduleSortZygiskFirst = repo.moduleSortZygiskFirst.takeIf { options.moduleDisplay },
            moduleSortMetamoduleFirst = repo.moduleSortMetamoduleFirst.takeIf { options.moduleDisplay },
            moduleSortNameOrder = repo.moduleSortNameOrder.takeIf { options.moduleDisplay },
            moduleSortManual = repo.moduleSortManual.takeIf { options.moduleDisplay },
            moduleDescriptionMaxLines = repo.moduleDescriptionMaxLines.takeIf { options.moduleDisplay },
            customHomeTitle = if (options.customTexts && CustomTextGroup.HOME in options.customTextGroups) {
                repo.customHomeTitle.takeIf { it.isNotBlank() }
            } else {
                null
            },
            customTexts = if (options.customTexts) {
                customTextsInGroups(repo.customTexts, options.customTextGroups)
                    .takeIf { it.isNotEmpty() }
            } else {
                null
            },
            bottomBarIcons = bottomBarIconFiles.keys.toList().takeIf {
                options.bottomBarIcons
            },
            appearance = currentAppearanceForExport(options),
        )
        return CurrentThemePayload(
            data,
            backgroundFile,
            cardBackgroundFile,
            cardStickerFiles,
            bottomBarIconFiles,
            adaptive,
        )
    }

    private fun currentAppearanceForExport(options: ThemePackageOptions): AppearanceOverlayData? {
        val data = AppearanceOverlayStore.data(repo) ?: return null
        val colors = data.colors.takeIf { options.customColors }
        val image = data.image.takeIf { options.imageEffects }
        if (colors == null && image == null) return null
        return AppearanceOverlayData(colors = colors, image = image)
    }

    private fun buildAdaptiveExport(
        state: AdaptiveThemeState,
        options: ThemePackageOptions,
    ): ThemePackageAdaptiveExport = ThemePackageAdaptiveExport(
        light = buildVariantExport(state.light, options),
        dark = buildVariantExport(state.dark, options),
    )

    private fun buildVariantExport(
        variant: AdaptiveThemeVariantState,
        options: ThemePackageOptions,
    ): ThemePackageVariantExport {
        val source = variant.data
        val background = if (options.backgroundImage && source.hasBackground == true) {
            File(variant.backgroundPath).takeIf { it.isFile }
        } else {
            null
        }
        val card = if (options.homeCardImage && source.hasCardBackground == true) {
            File(variant.cardBackgroundPath).takeIf { it.isFile }
        } else {
            null
        }
        val stickers = if (options.stickers) {
            variant.stickers.map { File(it.path) }.filter { it.isFile }
        } else {
            emptyList()
        }
        val backgroundFlag = when {
            !options.backgroundImage -> null
            source.hasBackground == false -> false
            source.hasBackground == true && background != null -> true
            // A missing file must not produce a package that claims to contain it.
            else -> null
        }
        val cardFlag = when {
            !options.homeCardImage -> null
            source.hasCardBackground == false -> false
            source.hasCardBackground == true && card != null -> true
            else -> null
        }
        val stickerTransforms = when {
            !options.stickers -> null
            source.homeCardStickerTransforms == null -> null
            source.homeCardStickerTransforms.isEmpty() -> source.homeCardStickerTransforms
            stickers.isEmpty() -> null
            else -> source.homeCardStickerTransforms
        }
        val data = source.copy(
            themeMode = if (options.colors) source.themeMode else null,
            miuixMonet = if (options.colors) source.miuixMonet else null,
            keyColor = if (options.colors) source.keyColor else null,
            colorStyle = if (options.colors) source.colorStyle else null,
            colorSpec = if (options.colors) source.colorSpec else null,
            cardBackgroundAlphaPercent = if (options.backgroundAppearance) {
                source.cardBackgroundAlphaPercent
            } else {
                null
            },
            customBackgroundBlurPercent = if (options.backgroundAppearance) {
                source.customBackgroundBlurPercent
            } else {
                null
            },
            customBackgroundScrimPercent = if (options.backgroundAppearance) {
                source.customBackgroundScrimPercent
            } else {
                null
            },
            hasBackground = backgroundFlag,
            hasCardBackground = cardFlag,
            hideHomeCardStatusText = if (options.homeCardDisplay) {
                source.hideHomeCardStatusText
            } else {
                null
            },
            hideHomeCardDecoration = if (options.homeCardDisplay) {
                source.hideHomeCardDecoration
            } else {
                null
            },
            homeLayout = if (options.homeCardDisplay) source.homeLayout else null,
homeStatusAlignment = if (options.homeCardDisplay) source.homeStatusAlignment else null,
            homeStatusScale = if (options.homeCardDisplay) source.homeStatusScale else null,
homePillScale = if (options.homeCardDisplay) source.homePillScale else null,
            homeStatusWidthFraction = if (options.homeCardDisplay) {
                source.homeStatusWidthFraction
            } else {
                null
            },
            homeCardImageStyle = if (options.homeCardDisplay) source.homeCardImageStyle else null,
            showHomeCardImageWithoutBackground = if (options.homeCardDisplay) {
                source.showHomeCardImageWithoutBackground
            } else {
                null
            },
            homeCardStickerTransforms = stickerTransforms,
            uiMode = if (options.interfaceMode) repo.uiMode else null,
            // The chrome and behavior switches are global settings, not per light/dark appearance,
            // so both halves always carry the live values instead of what the state captured.
            enableBlur = if (options.interfaceSwitches) repo.enableBlur else null,
            enableProgressiveBlur = if (options.interfaceSwitches) {
                repo.enableProgressiveBlur
            } else {
                null
            },
            enableFloatingBottomBar = if (options.interfaceSwitches) {
                repo.enableFloatingBottomBar
            } else {
                null
            },
            enableFloatingBottomBarBlur = if (options.interfaceSwitches) {
                repo.enableFloatingBottomBarBlur
            } else {
                null
            },
            enableNavigationBadge = if (options.interfaceSwitches) {
                repo.enableNavigationBadge
            } else {
                null
            },
            enablePredictiveBack = if (options.interactionBehavior) {
                repo.enablePredictiveBack
            } else {
                null
            },
            enableSwipeDismiss = if (options.interactionBehavior) {
                repo.enableSwipeDismiss
            } else {
                null
            },
            pagerInterceptionMode = if (options.interactionBehavior) repo.pagerInterceptionMode else null,
            pageScale = if (options.interactionBehavior) repo.pageScale else null,
            moduleDescriptionMaxLines = if (options.moduleDisplay) repo.moduleDescriptionMaxLines else null,
        )
        return ThemePackageVariantExport(
            data = data,
            backgroundFile = background,
            cardBackgroundFile = card,
            cardStickerFiles = stickers,
        )
    }

    fun importTheme(context: Context, uri: Uri) {
        viewModelScope.launch {
            ThemePackageStorage.import(context, uri)
                .onSuccess { imported ->
                    _uiState.update {
                        it.copy(
                            pendingImportTheme = imported,
                            showThemeImportDialog = true,
                        )
                    }
                }
                .onFailure {
                    Toast.makeText(ksuApp, R.string.theme_import_failed, Toast.LENGTH_SHORT).show()
                }
        }
    }

    
    fun importThemeFile(context: Context, file: File) {
        viewModelScope.launch {
            ThemePackageStorage.import(context, Uri.fromFile(file))
                .onSuccess { imported ->
                    _uiState.update {
                        it.copy(
                            pendingImportTheme = imported,
                            showThemeImportDialog = true,
                        )
                    }
                }
                .onFailure {
                    Toast.makeText(ksuApp, R.string.theme_import_failed, Toast.LENGTH_SHORT).show()
                }
            runCatching { file.delete() }
        }
    }

    fun dismissImportThemeDialog() {
        val pending = _uiState.value.pendingImportTheme
        pending?.temporaryFiles()?.forEach { path ->
            runCatching { File(path).delete() }
        }
        _uiState.update {
            it.copy(
                pendingImportTheme = null,
                showThemeImportDialog = false,
            )
        }
    }

    fun confirmImportTheme(context: Context, options: ThemePackageOptions) {
        val pending = _uiState.value.pendingImportTheme ?: return
        viewModelScope.launch {
            val rollbackPackage = runCatching {
                withContext(Dispatchers.IO) { createCurrentThemePackage(context).getOrThrow() }
            }.getOrNull()
            // Applying copies every extracted image and rewrites the appearance settings.
            // Keeping it off the main thread avoids an ANR while a large package is promoted.
            val applied = runCatching {
                withContext(Dispatchers.IO) { applyImportedTheme(context, pending, options, clearFirst = true) }
            }
            if (applied.isFailure) {
                AdaptiveThemeStore.clear(repo)
                if (pending.isAdaptive) {
                    withContext(Dispatchers.IO) {
                        runCatching { ImageStorage.clearAdaptiveImages(context) }
                    }
                }
                pending.temporaryFiles().forEach { path ->
                    runCatching { File(path).delete() }
                }
                _uiState.update {
                    it.copy(
                        pendingImportTheme = null,
                        showThemeImportDialog = false,
                        adaptiveThemeActive = false,
                    )
                }
                val rolledBack = rollbackPackage != null && runCatching {
                    withContext(NonCancellable + Dispatchers.IO) {
                        val restored = ThemePackageStorage.import(context, Uri.fromFile(rollbackPackage))
                            .getOrNull() ?: return@withContext false
                        applyImportedTheme(context, restored, ThemePackageOptions())
                    }
                }.isSuccess
                rollbackPackage?.let { file -> runCatching { file.delete() } }
                Toast.makeText(
                    ksuApp,
                    if (rolledBack) R.string.theme_import_failed_restored else R.string.theme_import_failed,
                    Toast.LENGTH_LONG,
                ).show()
                return@launch
            }
            rollbackPackage?.let { file -> runCatching { file.delete() } }
            // A normal import is a permanent choice; it supersedes any running trial.
            ThemeTrialManager.clear(context)
            _uiState.update {
                it.copy(
                    pendingImportTheme = null,
                    showThemeImportDialog = false,
                )
            }
            Toast.makeText(ksuApp, R.string.theme_import_success, Toast.LENGTH_SHORT).show()
        }
    }

    fun startThemeTrial(context: Context, packageFile: File) {
        val appContext = context.applicationContext
        val taskId = context.findActivity()?.taskId
        viewModelScope.launch {
            val result = beginThemeTrial(appContext, packageFile, taskId)
            Toast.makeText(
                ksuApp,
                if (result.isSuccess) R.string.theme_store_trial_started
                else R.string.theme_store_trial_failed,
                Toast.LENGTH_LONG,
            ).show()
        }
    }

    private suspend fun beginThemeTrial(
        context: Context,
        packageFile: File,
        taskId: Int?,
    ): Result<Unit> =
        withContext(NonCancellable + Dispatchers.IO) {
            runCatching {
                if (ThemeTrialManager.activeBackup(context) == null) {
                    val backup = createCurrentThemePackage(context).getOrThrow()
                    val target = ThemeTrialManager.backupFile(context)
                    target.parentFile?.mkdirs()
                    backup.copyTo(target, overwrite = true)
                    backup.delete()
                    ThemeTrialManager.markActive(context, target, taskId)
                }
                try {
                    val imported = ThemePackageStorage.import(context, Uri.fromFile(packageFile)).getOrThrow()
                    // Do not switch launcher aliases for a temporary trial; it also avoids
                    // disabling the alias that is currently hosting the task on restore.
                    applyImportedTheme(
                        context,
                        imported,
                        ThemePackageOptions(appIcon = false),
                        clearFirst = true,
                    )
                } catch (error: Exception) {
                    restoreTrialBackup(context)
                    throw error
                }
            }.also {
                runCatching { packageFile.delete() }
            }
        }

    fun restoreThemeTrial(context: Context, taskId: Int? = null) {
        if (!ThemeTrialManager.shouldRestore(context, taskId)) return
        val appContext = context.applicationContext
        viewModelScope.launch {
            withContext(NonCancellable + Dispatchers.IO) {
                restoreTrialBackup(appContext)
            }
        }
    }

    private suspend fun restoreTrialBackup(context: Context): Boolean {
        val backup = ThemeTrialManager.activeBackup(context) ?: return false
        val imported = ThemePackageStorage.import(context, Uri.fromFile(backup)).getOrNull()
        if (imported == null) {
            // 备份包读不出来：清掉试用标记，避免下次启动一直被判为「试用仍在进行」反复回滚；
            // 失败走既有 Toast 错误通道提示。
            ThemeTrialManager.clear(context)
            Toast.makeText(ksuApp, R.string.backup_restore_failed, Toast.LENGTH_LONG).show()
            return false
        }
        val applied = runCatching {
            applyImportedTheme(context, imported, ThemePackageOptions())
        }.isSuccess
        if (applied) {
            ThemeTrialManager.clear(context)
        } else {
            // 恢复失败同样清标记（备份已损坏时留着也救不回来），并在既有错误通道上提示。
            ThemeTrialManager.clear(context)
            Toast.makeText(ksuApp, R.string.backup_restore_failed, Toast.LENGTH_LONG).show()
        }
        return applied
    }

    private suspend fun resetAppearanceForImport(
        context: Context,
        state: SettingsUiState,
        options: ThemePackageOptions,
        imported: ImportedTheme,
    ): SettingsUiState {
        var updated = state
        if (options.colors) {
            seedGeneration++
            clearPendingSeed()
            deactivateAdaptiveTheme()
            repo.themeMode = 0
            repo.miuixMonet = false
            repo.keyColor = 0
            repo.extractColorFromBackground = false
            repo.colorStyle = PaletteStyle.TonalSpot.name
            repo.colorSpec = ColorSpec.SpecVersion.SPEC_2025.name
            updated = updated.copy(
                themeMode = 0,
                miuixMonet = false,
                keyColor = 0,
                extractColorFromBackground = false,
                colorStyle = PaletteStyle.TonalSpot.name,
                colorSpec = ColorSpec.SpecVersion.SPEC_2025.name,
                adaptiveThemeActive = false,
            )
        }
        // Packages that carry no background data hide the dialog option, so the previous
        // wallpaper is cleared along with the rest of the old preset; a package with a
        // background only keeps the current one when the user unticked the option.
        val backgroundImageOptionAvailable =
            imported.backgroundPath != null ||
                imported.light?.backgroundPath != null ||
                imported.dark?.backgroundPath != null ||
                (!imported.isAdaptive && imported.data.hasBackground == false)
        if (options.backgroundImage || !backgroundImageOptionAvailable) {
            wallpaperGeneration++
            ImageStorage.clear(context)
            runCatching { ImageStorage.systemWallpaperFile(context).delete() }
            repo.customBackgroundUri = ""
            repo.customBackgroundUpdatedAt = 0L
            repo.useSystemWallpaper = false
            updated = updated.copy(
                customBackgroundUri = "",
                customBackgroundUpdatedAt = 0L,
                useSystemWallpaper = false,
                systemWallpaperPath = "",
                isSystemWallpaperBusy = false,
            )
        }
        if (options.backgroundAppearance) {
            val defaultBlur = ImageStorage.defaultBackgroundBlurPercent(context)
            repo.cardBackgroundAlphaPercent = ImageStorage.DEFAULT_CARD_ALPHA
            repo.customBackgroundBlurPercent = defaultBlur
            repo.customBackgroundScrimPercent = ImageStorage.DEFAULT_BACKGROUND_SCRIM
            updated = updated.copy(
                cardBackgroundAlphaPercent = ImageStorage.DEFAULT_CARD_ALPHA,
                customBackgroundBlurPercent = defaultBlur,
                customBackgroundScrimPercent = ImageStorage.DEFAULT_BACKGROUND_SCRIM,
            )
        }
        // Packages without card image data leave the import dialog without the option, so the
        // previous image is cleared instead of being carried over the new theme. Keeping it is
        // only possible when the package declares the group and the user unticked it.
        val homeCardImageOptionAvailable =
            imported.cardBackgroundPath != null ||
                imported.light?.cardBackgroundPath != null ||
                imported.dark?.cardBackgroundPath != null ||
                (!imported.isAdaptive && imported.data.hasCardBackground == false)
        if (options.homeCardImage || !homeCardImageOptionAvailable) {
            ImageStorage.clearHomeCardImage(context)
            repo.homeCardImagePath = ""
            updated = updated.copy(homeCardImagePath = "")
        }
        // Same rule as the card image: a package without sticker data clears the previous
        // stickers; the package stickers are imported afterwards when it has them.
        val stickersOptionAvailable =
            imported.stickerPaths.isNotEmpty() ||
                imported.light?.stickerPaths?.isNotEmpty() == true ||
                imported.dark?.stickerPaths?.isNotEmpty() == true ||
                (!imported.isAdaptive && imported.data.homeCardStickerTransforms != null)
        if (options.stickers || !stickersOptionAvailable) {
            ImageStorage.clearHomeCardSticker(context)
            repo.homeCardStickers = emptyList()
            updated = updated.copy(homeCardStickers = emptyList())
        }
        if (options.homeCardDisplay) {
            repo.hideHomeCardStatusText = false
            repo.hideHomeCardDecoration = false
            repo.homeLayout = HomeLayout.CLASSIC.value
            repo.homeStatusAlignment = HomeStatusAlignment.START.value
            repo.homeStatusScale = HomeStatusStyle.SCALE_DEFAULT
            repo.homePillScale = HomeStatusStyle.PILL_SCALE_DEFAULT
            repo.homeStatusWidthFraction = HomeStatusStyle.WIDTH_DEFAULT
            repo.homeCardImageStyle = HomeCardImageStyle.BANNER.value
            repo.showHomeCardImageWithoutBackground = false
            updated = updated.copy(
                hideHomeCardStatusText = false,
                hideHomeCardDecoration = false,
                homeLayout = HomeLayout.CLASSIC,
                homeStatusAlignment = HomeStatusAlignment.START,
                homeStatusScale = HomeStatusStyle.SCALE_DEFAULT,
                homePillScale = HomeStatusStyle.PILL_SCALE_DEFAULT,
                homeStatusWidthFraction = HomeStatusStyle.WIDTH_DEFAULT,
                homeCardImageStyle = HomeCardImageStyle.BANNER,
                showHomeCardImageWithoutBackground = false,
            )
        }
        if (options.appIcon && updated.appIconId != BuiltinAppIcons.DEFAULT_ID) {
            repo.appIconId = BuiltinAppIcons.DEFAULT_ID
            BuiltinAppIcons.apply(
                context = context,
                icon = BuiltinAppIcons.find(BuiltinAppIcons.DEFAULT_ID),
                dynamicColor = repo.appIconDynamicColor,
            )
            updated = updated.copy(appIconId = BuiltinAppIcons.DEFAULT_ID)
        }
        if (options.interfaceSwitches) {
            // The import replaces the interface-switch group as a whole: switches the package
            // does not carry fall back to the app defaults instead of surviving from the old
            // preset, and the apply step below restores the package values that are present.
            repo.enableBlur = false
            repo.enableProgressiveBlur = true
            repo.enableFloatingBottomBar = true
            repo.enableFloatingBottomBarBlur = false
            repo.enableNavigationBadge = true
            updated = updated.copy(
                enableBlur = false,
                enableProgressiveBlur = true,
                enableFloatingBottomBar = true,
                enableFloatingBottomBarBlur = false,
                enableNavigationBadge = true,
            )
        }
        // The icon group has no always-on switch in the import dialog, so treat a package that
        // carries no icon data as "no icons": clear the previous custom icons either way, and
        // let the apply step import the package icons when it has them.
        val packageHasBottomBarIcons =
            imported.data.bottomBarIcons != null || imported.bottomBarIconPaths.isNotEmpty()
        if (options.bottomBarIcons || !packageHasBottomBarIcons) {
            ImageStorage.clearBottomBarIcons(context)
            repo.bottomBarIcons = emptyMap()
            updated = updated.copy(bottomBarIcons = emptyMap())
        }
        if (updated != state) {
            // Push only the fields the final apply update below does not republish.
            _uiState.update {
                it.copy(
                    extractColorFromBackground = updated.extractColorFromBackground,
                    isSystemWallpaperBusy = updated.isSystemWallpaperBusy,
                )
            }
        }
        return updated
    }

    private suspend fun applyImportedTheme(
        context: Context,
        imported: ImportedTheme,
        options: ThemePackageOptions,
        clearFirst: Boolean = false,
    ) {
        val current = if (clearFirst) {
            resetAppearanceForImport(context, _uiState.value, options, imported)
        } else {
            _uiState.value
        }
        val adaptiveState = if (imported.isAdaptive) {
            withContext(Dispatchers.IO) { buildAdaptiveState(context, imported, options) }
        } else {
            null
        }
        if (adaptiveState != null) {
            AdaptiveThemeStore.save(repo, adaptiveState)
        } else {
            AdaptiveThemeStore.clear(repo)
        }
        // Adaptive packages keep their appearance on the two variants; the legacy sections below
        // are masked so they cannot overwrite what AdaptiveThemeStore applies.
        val data = if (imported.isAdaptive) {
            imported.data.copy(
                themeMode = null,
                miuixMonet = null,
                keyColor = null,
                colorStyle = null,
                colorSpec = null,
                cardBackgroundAlphaPercent = null,
                customBackgroundBlurPercent = null,
                customBackgroundScrimPercent = null,
                hasBackground = null,
                hasCardBackground = null,
                hideHomeCardStatusText = null,
                hideHomeCardDecoration = null,
                homeCardStickerTransforms = null,
                homeLayout = null,
                homeStatusAlignment = null,
                homeStatusScale = null,
                homePillScale = null,
                homeStatusWidthFraction = null,
                homeCardImageStyle = null,
                showHomeCardImageWithoutBackground = null,
                uiMode = null,
                enableFloatingBottomBar = null,
                enableFloatingBottomBarBlur = null,
                enableNavigationBadge = null,
                enablePredictiveBack = null,
                enableSwipeDismiss = null,
                enableBlur = null,
                enableProgressiveBlur = null,
                pagerInterceptionMode = null,
                pageScale = null,
                moduleDescriptionMaxLines = null,
                moduleSortEnabledFirst = null,
                moduleSortActionFirst = null,
                moduleSortWebUiFirst = null,
                moduleSortZygiskFirst = null,
                moduleSortMetamoduleFirst = null,
                moduleSortNameOrder = null,
                moduleSortManual = null,
            )
        } else {
            imported.data
        }

        var themeMode = current.themeMode
        var miuixMonet = current.miuixMonet
        var keyColor = current.keyColor
        var colorStyle = current.colorStyle
        var colorSpec = current.colorSpec
        var cardAlpha = current.cardBackgroundAlphaPercent
        var blurPercent = current.customBackgroundBlurPercent
        var scrimPercent = current.customBackgroundScrimPercent
        var targetUiMode = current.uiMode
        var hideHomeCardDecoration = current.hideHomeCardDecoration
        var hideHomeCardStatusText = current.hideHomeCardStatusText
        var homeCardStickers = current.homeCardStickers
        var bottomBarIcons = current.bottomBarIcons
        var enableBlur = current.enableBlur
        var enableProgressiveBlur = current.enableProgressiveBlur
        var pagerMode = current.pagerInterceptionMode
        var pageScale = current.pageScale
        var moduleMaxLines = current.moduleDescriptionMaxLines

        if (options.colors) {
            themeMode = data.themeMode?.takeIf { it in 0..6 } ?: current.themeMode
            miuixMonet = data.miuixMonet ?: current.miuixMonet
            keyColor = data.keyColor ?: current.keyColor
            colorStyle = data.colorStyle
                ?.takeIf { name -> runCatching { PaletteStyle.valueOf(name) }.isSuccess }
                ?: current.colorStyle
            colorSpec = data.colorSpec
                ?.takeIf { name -> runCatching { ColorSpec.SpecVersion.valueOf(name) }.isSuccess }
                ?: current.colorSpec

            repo.themeMode = themeMode
            repo.miuixMonet = miuixMonet
            repo.keyColor = keyColor
            repo.colorStyle = colorStyle
            repo.colorSpec = colorSpec
        }

        if (options.backgroundAppearance) {
            cardAlpha = (data.cardBackgroundAlphaPercent ?: current.cardBackgroundAlphaPercent)
                .coerceIn(ImageStorage.CARD_ALPHA_MIN, ImageStorage.CARD_ALPHA_MAX)
            blurPercent = (data.customBackgroundBlurPercent ?: current.customBackgroundBlurPercent)
                .coerceIn(ImageStorage.BACKGROUND_BLUR_PERCENT_MIN, ImageStorage.BACKGROUND_BLUR_PERCENT_MAX)
            scrimPercent = (data.customBackgroundScrimPercent ?: current.customBackgroundScrimPercent)
                .coerceIn(ImageStorage.BACKGROUND_SCRIM_MIN, ImageStorage.BACKGROUND_SCRIM_MAX)

            repo.cardBackgroundAlphaPercent = cardAlpha
            repo.customBackgroundBlurPercent = blurPercent
            repo.customBackgroundScrimPercent = scrimPercent
        }

        if (options.homeCardDisplay) {
            data.hideHomeCardDecoration?.let {
                repo.hideHomeCardDecoration = it
                hideHomeCardDecoration = it
            }
            data.hideHomeCardStatusText?.let {
                repo.hideHomeCardStatusText = it
                hideHomeCardStatusText = it
            }
            data.homeLayout?.let { repo.homeLayout = HomeLayout.fromValue(it).value }
            data.homeStatusAlignment?.let {
                repo.homeStatusAlignment = HomeStatusAlignment.fromValue(it).value
            }
            data.homeStatusScale?.let {
                repo.homeStatusScale = HomeStatusStyle.coerceScale(it)
            }
            data.homePillScale?.let {
                repo.homePillScale = HomeStatusStyle.coercePillScale(it)
            }
            data.homeStatusWidthFraction?.let {
                repo.homeStatusWidthFraction = HomeStatusStyle.coerceWidth(it)
            }
            data.homeCardImageStyle?.let {
                repo.homeCardImageStyle = HomeCardImageStyle.fromValue(it).value
            }
            data.showHomeCardImageWithoutBackground?.let {
                repo.showHomeCardImageWithoutBackground = it
            }
        }

        var floatingBottomBar = current.enableFloatingBottomBar
        var floatingBottomBarBlur = current.enableFloatingBottomBarBlur
        var navigationBadge = current.enableNavigationBadge
        var predictiveBack = repo.enablePredictiveBack
        var swipeDismiss = repo.enableSwipeDismiss

        if (options.interfaceMode) {
            targetUiMode = data.uiMode?.takeIf { it == "miuix" || it == "material" } ?: current.uiMode
            repo.uiMode = targetUiMode
        }

        if (options.interfaceSwitches) {
            data.enableBlur?.let {
                repo.enableBlur = it
                enableBlur = it
            }
            data.enableProgressiveBlur?.let {
                repo.enableProgressiveBlur = it
                enableProgressiveBlur = it
            }
            floatingBottomBar = data.enableFloatingBottomBar ?: current.enableFloatingBottomBar
            floatingBottomBarBlur = data.enableFloatingBottomBarBlur ?: current.enableFloatingBottomBarBlur
            navigationBadge = data.enableNavigationBadge ?: current.enableNavigationBadge
            repo.enableFloatingBottomBar = floatingBottomBar
            repo.enableFloatingBottomBarBlur = floatingBottomBarBlur
            repo.enableNavigationBadge = navigationBadge
        }

        if (options.interactionBehavior) {
            predictiveBack = data.enablePredictiveBack ?: repo.enablePredictiveBack
            swipeDismiss = data.enableSwipeDismiss ?: repo.enableSwipeDismiss
            repo.enablePredictiveBack = predictiveBack
            repo.enableSwipeDismiss = swipeDismiss

            data.pagerInterceptionMode?.let { mode ->
                val coerced = mode.coerceIn(0, 2)
                repo.pagerInterceptionMode = coerced
                pagerMode = coerced
            }
            data.pageScale?.let { scale ->
                val coerced = scale.coerceIn(0.8f, 1.1f)
                repo.pageScale = coerced
                pageScale = coerced
            }
        }

        if (options.moduleDisplay) {
            data.moduleSortEnabledFirst?.let { repo.moduleSortEnabledFirst = it }
            data.moduleSortActionFirst?.let { repo.moduleSortActionFirst = it }
            data.moduleSortWebUiFirst?.let { repo.moduleSortWebUiFirst = it }
            data.moduleSortZygiskFirst?.let { repo.moduleSortZygiskFirst = it }
            data.moduleSortMetamoduleFirst?.let { repo.moduleSortMetamoduleFirst = it }
            data.moduleSortNameOrder?.let { order ->
                if (runCatching { ModuleNameSort.valueOf(order) }.isSuccess) {
                    repo.moduleSortNameOrder = order
                }
            }
            data.moduleSortManual?.let { repo.moduleSortManual = it }
            data.moduleDescriptionMaxLines?.let { lines ->
                val coerced = lines.coerceIn(1, 5)
                repo.moduleDescriptionMaxLines = coerced
                moduleMaxLines = coerced
            }
        }

        var backgroundUri = current.customBackgroundUri
        var homeCardImagePath = current.homeCardImagePath
        if (options.backgroundImage) {
            if (imported.backgroundPath != null) {
                backgroundUri = ImageStorage.replace(context, File(imported.backgroundPath)) ?: ""
                repo.customBackgroundUri = backgroundUri
                repo.useSystemWallpaper = false
                repo.customBackgroundUpdatedAt = System.currentTimeMillis()
            } else if (data.hasBackground == false) {
                // The package explicitly has no background, so restore the absence too.
                ImageStorage.clear(context)
                backgroundUri = ""
                repo.customBackgroundUri = ""
                repo.useSystemWallpaper = false
                repo.customBackgroundUpdatedAt = System.currentTimeMillis()
            }
        } else if (imported.backgroundPath != null) {
            runCatching { File(imported.backgroundPath).delete() }
        }

        if (options.homeCardImage) {
            if (imported.cardBackgroundPath != null) {
                val cardPath = ImageStorage.replaceHomeCardImage(context, File(imported.cardBackgroundPath)) ?: ""
                repo.homeCardImagePath = cardPath
                homeCardImagePath = cardPath
            } else if (data.hasCardBackground == false) {
                ImageStorage.clearHomeCardImage(context)
                repo.homeCardImagePath = ""
                homeCardImagePath = ""
            }
        } else if (imported.cardBackgroundPath != null) {
            runCatching { File(imported.cardBackgroundPath).delete() }
        }

        if (options.stickers) {
            if (imported.stickerPaths.isNotEmpty()) {
                val transforms = data.homeCardStickerTransforms.orEmpty()
                val importedStickers = imported.stickerPaths.mapIndexedNotNull { index, path ->
                    val saved = ImageStorage.importHomeCardSticker(context, File(path))
                        ?: return@mapIndexedNotNull null
                    HomeCardSticker(
                        path = saved,
                        transform = transforms.getOrNull(index)?.coerced() ?: HomeCardStickerTransform(),
                    )
                }.take(HomeCardSticker.MAX_COUNT)
                if (importedStickers.isNotEmpty()) {
                    current.homeCardStickers.forEach { ImageStorage.deleteHomeCardSticker(ksuApp, it.path) }
                    repo.homeCardStickers = importedStickers
                    homeCardStickers = importedStickers
                }
            } else if (data.homeCardStickerTransforms != null) {
                // A v2 package with an empty list explicitly clears the existing stickers.
                current.homeCardStickers.forEach { ImageStorage.deleteHomeCardSticker(ksuApp, it.path) }
                repo.homeCardStickers = emptyList()
                homeCardStickers = emptyList()
            }
        } else {
            imported.stickerPaths.forEach { runCatching { File(it).delete() } }
        }

        if (options.bottomBarIcons) {
            // The field doubles as the "this package owns the icons" marker: an empty list
            // explicitly clears the current icons, a missing field leaves them untouched.
            if (data.bottomBarIcons != null) {
                ImageStorage.clearBottomBarIcons(context)
                bottomBarIcons = imported.bottomBarIconPaths.mapNotNull { (slotKey, path) ->
                    val slot = BottomBarIconSlot.fromKey(slotKey) ?: return@mapNotNull null
                    ImageStorage.importBottomBarIcon(context, slot, File(path))
                        ?.let { slotKey to it }
                }.toMap()
                repo.bottomBarIcons = bottomBarIcons
            }
        } else {
            imported.bottomBarIconPaths.values.forEach { runCatching { File(it).delete() } }
        }

        var effectiveIconId = current.appIconId
        if (options.appIcon) {
            val builtinIconIds = setOf(
                BuiltinAppIcons.DEFAULT_ID,
                BuiltinAppIcons.KERNELSU_ID,
                BuiltinAppIcons.LOGO_ID,
                BuiltinAppIcons.ZAKO_ID,
            )
            val targetIconId = data.appIconId?.takeIf { it in builtinIconIds }
            if (targetIconId != null) {
                repo.appIconId = targetIconId
                val icon = BuiltinAppIcons.find(targetIconId)
                BuiltinAppIcons.apply(
                    context = context,
                    icon = icon,
                    dynamicColor = repo.appIconDynamicColor,
                )
                effectiveIconId = targetIconId
            }
        }

        var effectiveHomeTitle = current.customHomeTitle
        var effectiveCustomTexts = current.customTexts
        if (options.customTexts) {
            val selectedGroups = options.customTextGroups
            // Only the selected categories are replaced; the others keep their current text.
            val textsMap = current.customTexts.toMutableMap()
            textsMap.keys.toList().forEach { key ->
                val group = CustomTextKey.fromKey(key)?.group
                if (group != null && group in selectedGroups) textsMap.remove(key)
            }
            (data.customTexts ?: emptyMap()).forEach { (key, value) ->
                val group = CustomTextKey.fromKey(key)?.group
                if (group != null && group in selectedGroups && value.isNotBlank()) {
                    textsMap[key] = value
                }
            }
            if (CustomTextGroup.HOME in selectedGroups) {
                val homeTitle = data.customHomeTitle
                    ?: textsMap[CustomTextKey.HOME_TITLE.key]
                if (!homeTitle.isNullOrBlank()) {
                    textsMap[CustomTextKey.HOME_TITLE.key] = homeTitle
                    repo.customHomeTitle = homeTitle
                    effectiveHomeTitle = homeTitle
                } else {
                    repo.customHomeTitle = ""
                    effectiveHomeTitle = ""
                }
            }
            repo.customTexts = textsMap
            effectiveCustomTexts = textsMap
        }

        if (options.customColors || options.imageEffects) {
            // Selected sections are replaced as a whole; unselected sections keep the user's
            // current overlay. A package without the selected section clears it, matching the
            // "clear first, then overwrite" behaviour of the other groups.
            val merged = AppearanceOverlayStore.merge(
                current = AppearanceOverlayStore.data(repo),
                incoming = data.appearance,
                applyColors = options.customColors,
                applyImageEffects = options.imageEffects,
            )
            if (merged == null) {
                AppearanceOverlayStore.clear(repo)
            } else {
                AppearanceOverlayStore.save(repo, merged)
            }
        }
        val savedAppearance = AppearanceOverlayStore.data(repo)

        if (adaptiveState != null) {
            val dark = isEffectiveDarkMode(context)
            AdaptiveThemeStore.apply(repo, adaptiveState.variant(dark))
            repo.adaptiveAppliedMode = if (dark) 1 else 0
            // The legacy sections above only touched non-appearance fields; mirror the applied
            // variant back into the local state so the final update cannot publish stale values.
            themeMode = repo.themeMode
            miuixMonet = repo.miuixMonet
            keyColor = repo.keyColor
            colorStyle = repo.colorStyle
            colorSpec = repo.colorSpec
            cardAlpha = repo.cardBackgroundAlphaPercent
            blurPercent = repo.customBackgroundBlurPercent
            scrimPercent = repo.customBackgroundScrimPercent
            targetUiMode = repo.uiMode
            hideHomeCardDecoration = repo.hideHomeCardDecoration
            hideHomeCardStatusText = repo.hideHomeCardStatusText
            homeCardStickers = repo.homeCardStickers
            bottomBarIcons = repo.bottomBarIcons
            backgroundUri = repo.customBackgroundUri
            homeCardImagePath = repo.homeCardImagePath
            floatingBottomBar = repo.enableFloatingBottomBar
            floatingBottomBarBlur = repo.enableFloatingBottomBarBlur
            navigationBadge = repo.enableNavigationBadge
            predictiveBack = repo.enablePredictiveBack
            swipeDismiss = repo.enableSwipeDismiss
            enableBlur = repo.enableBlur
            enableProgressiveBlur = repo.enableProgressiveBlur
            pagerMode = repo.pagerInterceptionMode
            pageScale = repo.pageScale
            moduleMaxLines = repo.moduleDescriptionMaxLines
        }

        // Any extracted file that was not promoted above is no longer needed.
        imported.temporaryFiles().forEach { path ->
            runCatching { File(path).delete() }
        }

        _uiState.update {
            it.copy(
                uiMode = targetUiMode,
                appIconId = effectiveIconId,
                customHomeTitle = effectiveHomeTitle,
                customTexts = effectiveCustomTexts,
                themeMode = themeMode,
                miuixMonet = miuixMonet,
                keyColor = keyColor,
                colorStyle = colorStyle,
                colorSpec = colorSpec,
                cardBackgroundAlphaPercent = cardAlpha,
                customBackgroundBlurPercent = blurPercent,
                customBackgroundScrimPercent = scrimPercent,
                customBackgroundUri = backgroundUri,
                customBackgroundUpdatedAt = repo.customBackgroundUpdatedAt,
                homeCardImagePath = homeCardImagePath,
                hideHomeCardStatusText = hideHomeCardStatusText,
                hideHomeCardDecoration = hideHomeCardDecoration,
                homeCardStickers = homeCardStickers,
                bottomBarIcons = bottomBarIcons,
                homeLayout = HomeLayout.fromValue(repo.homeLayout),
homeStatusAlignment = HomeStatusAlignment.fromValue(repo.homeStatusAlignment),
                homeStatusScale = HomeStatusStyle.coerceScale(repo.homeStatusScale),
homePillScale = HomeStatusStyle.coercePillScale(repo.homePillScale),
                homeStatusWidthFraction = HomeStatusStyle.coerceWidth(repo.homeStatusWidthFraction),
                homeCardImageStyle = HomeCardImageStyle.fromValue(repo.homeCardImageStyle),
                showHomeCardImageWithoutBackground = repo.showHomeCardImageWithoutBackground,
                customAppearanceJson = repo.customAppearanceJson,
                customColorsPresent = savedAppearance?.colors != null,
                imageEffectsPresent = savedAppearance?.image != null,
                appearance = AppearanceOverlayStore.load(repo),
                appearanceData = savedAppearance,
                adaptiveThemeActive = adaptiveState != null,
                useSystemWallpaper = if (
                    options.backgroundImage &&
                    (imported.backgroundPath != null ||
                        data.hasBackground == false ||
                        (adaptiveState != null && adaptiveState.light.data.hasBackground != null))
                ) {
                    false
                } else {
                    // The clear-first reset may already have turned the system wallpaper off
                    // for a package without background data; keep that result, not the old state.
                    current.useSystemWallpaper
                },
                systemWallpaperPath = if (
                    options.backgroundImage &&
                    (imported.backgroundPath != null ||
                        data.hasBackground == false ||
                        (adaptiveState != null && adaptiveState.light.data.hasBackground != null))
                ) {
                    ""
                } else {
                    current.systemWallpaperPath
                },
                enableFloatingBottomBar = floatingBottomBar,
                enableFloatingBottomBarBlur = floatingBottomBarBlur,
                enableNavigationBadge = navigationBadge,
                enablePredictiveBack = predictiveBack,
                enableSwipeDismiss = swipeDismiss,
                enableBlur = enableBlur,
                enableProgressiveBlur = enableProgressiveBlur,
                pagerInterceptionMode = pagerMode,
                pageScale = pageScale,
                moduleDescriptionMaxLines = moduleMaxLines,
            )
        }
    }

    
    private suspend fun buildAdaptiveState(
        context: Context,
        imported: ImportedTheme,
        options: ThemePackageOptions,
    ): AdaptiveThemeState {
        val light = imported.light ?: error("Light variant is missing")
        val dark = imported.dark ?: error("Dark variant is missing")
        return AdaptiveThemeState(
            light = buildVariantState(context, light, dark = false, options = options),
            dark = buildVariantState(context, dark, dark = true, options = options),
        )
    }

    private suspend fun buildVariantState(
        context: Context,
        variant: ImportedThemeVariant,
        dark: Boolean,
        options: ThemePackageOptions,
    ): AdaptiveThemeVariantState {
        val backgroundPath = if (options.backgroundImage) {
            if (variant.backgroundPath != null) {
                requireNotNull(
                    ImageStorage.replaceAdaptiveBackground(
                        context,
                        File(variant.backgroundPath),
                        dark,
                    ),
                ) { "Failed to save adaptive background" }
            } else {
                ImageStorage.clearAdaptiveBackground(context, dark)
                ""
            }
        } else {
            ""
        }
        val cardBackgroundPath = if (options.homeCardImage) {
            if (variant.cardBackgroundPath != null) {
                requireNotNull(
                    ImageStorage.replaceAdaptiveHomeCardImage(
                        context,
                        File(variant.cardBackgroundPath),
                        dark,
                    ),
                ) { "Failed to save adaptive card background" }
            } else {
                ImageStorage.clearAdaptiveHomeCardImage(context, dark)
                ""
            }
        } else {
            ""
        }

        val stickerTransforms = variant.data.homeCardStickerTransforms
        val stickers = if (options.stickers) {
            ImageStorage.clearAdaptiveHomeCardStickers(context, dark)
            if (variant.stickerPaths.isEmpty()) {
                emptyList()
            } else {
                variant.stickerPaths.mapIndexedNotNull { index, path ->
                    val saved = ImageStorage.importAdaptiveHomeCardSticker(
                        context,
                        File(path),
                        dark,
                        index,
                    ) ?: return@mapIndexedNotNull null
                    HomeCardSticker(
                        path = saved,
                        transform = stickerTransforms?.getOrNull(index)?.coerced()
                            ?: HomeCardStickerTransform(),
                    )
                }.take(HomeCardSticker.MAX_COUNT)
            }
        } else {
            emptyList()
        }

        val stickerData = when {
            !options.stickers -> null
            stickerTransforms != null || variant.stickerPaths.isNotEmpty() -> stickers.map { it.transform }
            else -> null
        }

        return AdaptiveThemeVariantState(
            data = variant.data.copy(
                // A missing mode still binds to the system switch; only the monet flavour is kept.
                themeMode = if (options.colors) variant.data.themeMode ?: 0 else null,
                miuixMonet = if (options.colors) variant.data.miuixMonet else null,
                keyColor = if (options.colors) variant.data.keyColor else null,
                colorStyle = if (options.colors) variant.data.colorStyle else null,
                colorSpec = if (options.colors) variant.data.colorSpec else null,
                cardBackgroundAlphaPercent = if (options.backgroundAppearance) {
                    variant.data.cardBackgroundAlphaPercent
                } else {
                    null
                },
                customBackgroundBlurPercent = if (options.backgroundAppearance) {
                    variant.data.customBackgroundBlurPercent
                } else {
                    null
                },
                customBackgroundScrimPercent = if (options.backgroundAppearance) {
                    variant.data.customBackgroundScrimPercent
                } else {
                    null
                },
                hasBackground = if (options.backgroundImage) variant.data.hasBackground else null,
                hasCardBackground = if (options.homeCardImage) {
                    variant.data.hasCardBackground
                } else {
                    null
                },
                hideHomeCardStatusText = if (options.homeCardDisplay) {
                    variant.data.hideHomeCardStatusText
                } else {
                    null
                },
                hideHomeCardDecoration = if (options.homeCardDisplay) {
                    variant.data.hideHomeCardDecoration
                } else {
                    null
                },
                homeLayout = if (options.homeCardDisplay) variant.data.homeLayout else null,
homeStatusAlignment = if (options.homeCardDisplay) {
                variant.data.homeStatusAlignment
            } else {
                null
            },
                homeStatusScale = if (options.homeCardDisplay) variant.data.homeStatusScale else null,
homePillScale = if (options.homeCardDisplay) variant.data.homePillScale else null,
                homeStatusWidthFraction = if (options.homeCardDisplay) {
                    variant.data.homeStatusWidthFraction
                } else {
                    null
                },
                homeCardImageStyle = if (options.homeCardDisplay) {
                    variant.data.homeCardImageStyle
                } else {
                    null
                },
                showHomeCardImageWithoutBackground = if (options.homeCardDisplay) {
                    variant.data.showHomeCardImageWithoutBackground
                } else {
                    null
                },
                homeCardStickerTransforms = stickerData,
                uiMode = if (options.interfaceMode) variant.data.uiMode else null,
                enableBlur = if (options.interfaceSwitches) variant.data.enableBlur else null,
                enableProgressiveBlur = if (options.interfaceSwitches) {
                    variant.data.enableProgressiveBlur
                } else {
                    null
                },
                enableFloatingBottomBar = if (options.interfaceSwitches) {
                    variant.data.enableFloatingBottomBar
                } else {
                    null
                },
                enableFloatingBottomBarBlur = if (options.interfaceSwitches) {
                    variant.data.enableFloatingBottomBarBlur
                } else {
                    null
                },
                enableNavigationBadge = if (options.interfaceSwitches) {
                    variant.data.enableNavigationBadge
                } else {
                    null
                },
                enablePredictiveBack = if (options.interactionBehavior) {
                    variant.data.enablePredictiveBack
                } else {
                    null
                },
                enableSwipeDismiss = if (options.interactionBehavior) {
                    variant.data.enableSwipeDismiss
                } else {
                    null
                },
                pagerInterceptionMode = if (options.interactionBehavior) {
                    variant.data.pagerInterceptionMode
                } else {
                    null
                },
                pageScale = if (options.interactionBehavior) variant.data.pageScale else null,
                moduleDescriptionMaxLines = if (options.moduleDisplay) {
                    variant.data.moduleDescriptionMaxLines
                } else {
                    null
                },
            ),
            backgroundPath = backgroundPath,
            cardBackgroundPath = cardBackgroundPath,
            stickers = stickers,
        )
    }

    private fun isSystemDarkMode(context: Context): Boolean =
        context.resources.configuration.uiMode and
            android.content.res.Configuration.UI_MODE_NIGHT_MASK ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES

    private fun isEffectiveDarkMode(context: Context): Boolean {
        val mode = ColorMode.fromValue(repo.themeMode)
        return mode.isDark || (mode.isSystem && isSystemDarkMode(context))
    }

    private fun deactivateAdaptiveTheme() {
        if (!AdaptiveThemeStore.isActive(repo)) return
        AdaptiveThemeStore.clear(repo)
        _uiState.update { it.copy(adaptiveThemeActive = false) }
    }

    fun refreshAdaptiveAppearance() {
        viewModelScope.launch {
            AdaptiveThemeStore.sync(repo, isEffectiveDarkMode(ksuApp))
            val systemWallpaperPath = ImageStorage.systemWallpaperFile(ksuApp)
                .takeIf { it.isFile }?.absolutePath.orEmpty()
            _uiState.update {
                it.copy(
                    themeMode = repo.themeMode,
                    miuixMonet = repo.miuixMonet,
                    keyColor = repo.keyColor,
                    colorStyle = repo.colorStyle,
                    colorSpec = repo.colorSpec,
                    customBackgroundUri = repo.customBackgroundUri,
                    customBackgroundUpdatedAt = repo.customBackgroundUpdatedAt,
                    useSystemWallpaper = repo.useSystemWallpaper && systemWallpaperPath.isNotEmpty(),
                    systemWallpaperPath = systemWallpaperPath,
                    cardBackgroundAlphaPercent = repo.cardBackgroundAlphaPercent,
                    customBackgroundBlurPercent = repo.customBackgroundBlurPercent,
                    customBackgroundScrimPercent = repo.customBackgroundScrimPercent,
                    homeCardImagePath = repo.homeCardImagePath,
                    hideHomeCardStatusText = repo.hideHomeCardStatusText,
                    hideHomeCardDecoration = repo.hideHomeCardDecoration,
                    homeCardStickers = repo.homeCardStickers,
                    enableFloatingBottomBar = repo.enableFloatingBottomBar,
                    enableFloatingBottomBarBlur = repo.enableFloatingBottomBarBlur,
                    enableNavigationBadge = repo.enableNavigationBadge,
                    enablePredictiveBack = repo.enablePredictiveBack,
                    enableSwipeDismiss = repo.enableSwipeDismiss,
                    uiMode = repo.uiMode,
                    adaptiveThemeActive = AdaptiveThemeStore.isActive(repo),
                    adaptiveDraftLightCaptured = AdaptiveThemeStore.loadDraft(repo)?.light != null,
                    adaptiveDraftDarkCaptured = AdaptiveThemeStore.loadDraft(repo)?.dark != null,
                    adaptiveDraftComplete = AdaptiveThemeStore.loadDraft(repo)?.complete == true,
                    adaptiveDraftRevision = it.adaptiveDraftRevision + 1,
                )
            }
        }
    }

    fun captureAdaptiveDraft(context: Context, dark: Boolean) {
        viewModelScope.launch {
            val variant = withContext(Dispatchers.IO) { buildDraftVariant(context, dark) }
            if (variant == null) {
                Toast.makeText(ksuApp, R.string.theme_adaptive_capture_failed, Toast.LENGTH_SHORT).show()
                return@launch
            }
            val current = AdaptiveThemeStore.loadDraft(repo) ?: AdaptiveThemeDraft()
            val updated = if (dark) current.copy(dark = variant) else current.copy(light = variant)
            AdaptiveThemeStore.saveDraft(repo, updated)
            // The previously archived package no longer matches the edited draft.
            publishDraftFlags(updated)
            Toast.makeText(
                ksuApp,
                ksuApp.getString(
                    R.string.theme_adaptive_capture_success,
                    ksuApp.getString(
                        if (dark) R.string.theme_adaptive_draft_dark
                        else R.string.theme_adaptive_draft_light,
                    ),
                ),
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    fun clearAdaptiveDraft(context: Context) {
        viewModelScope.launch {
            AdaptiveThemeStore.clearDraft(repo)
            withContext(Dispatchers.IO) {
                ImageStorage.clearAdaptiveBackground(context, dark = false, draft = true)
                ImageStorage.clearAdaptiveBackground(context, dark = true, draft = true)
                ImageStorage.clearAdaptiveHomeCardImage(context, dark = false, draft = true)
                ImageStorage.clearAdaptiveHomeCardImage(context, dark = true, draft = true)
                ImageStorage.clearAdaptiveHomeCardStickers(context, dark = false, draft = true)
                ImageStorage.clearAdaptiveHomeCardStickers(context, dark = true, draft = true)
            }
            publishDraftFlags(null)
            Toast.makeText(ksuApp, R.string.theme_adaptive_draft_cleared, Toast.LENGTH_SHORT).show()
        }
    }

    fun applyAdaptiveDraft(context: Context) {
        viewModelScope.launch {
            val draft = AdaptiveThemeStore.loadDraft(repo)
            if (draft?.complete != true) {
                Toast.makeText(ksuApp, R.string.theme_adaptive_draft_incomplete, Toast.LENGTH_SHORT).show()
                return@launch
            }
            val light = withContext(Dispatchers.IO) {
                promoteDraftVariant(context, draft.light, dark = false)
            }
            val darkVariant = withContext(Dispatchers.IO) {
                promoteDraftVariant(context, draft.dark, dark = true)
            }
            if (light == null || darkVariant == null) {
                Toast.makeText(ksuApp, R.string.theme_adaptive_capture_failed, Toast.LENGTH_SHORT).show()
                return@launch
            }
            val state = AdaptiveThemeState(light = light, dark = darkVariant)
            AdaptiveThemeStore.save(repo, state)
            val dark = isEffectiveDarkMode(context)
            AdaptiveThemeStore.apply(repo, state.variant(dark))
            repo.adaptiveAppliedMode = if (dark) 1 else 0
            refreshAdaptiveAppearance()
            Toast.makeText(ksuApp, R.string.theme_adaptive_applied, Toast.LENGTH_SHORT).show()
        }
    }

    private suspend fun promoteDraftVariant(
        context: Context,
        variant: AdaptiveThemeVariantState?,
        dark: Boolean,
    ): AdaptiveThemeVariantState? = withContext(Dispatchers.IO) {
        if (variant == null) return@withContext null
        runCatching {
            val backgroundSource = variant.backgroundPath
                .takeIf { it.isNotBlank() }
                ?.let { File(it).takeIf { file -> file.isFile } }
            check(variant.data.hasBackground != true || backgroundSource != null) {
                "Draft background is missing"
            }
            val backgroundPath = backgroundSource
                ?.let { ImageStorage.stageFile(context, it) }
                ?.let { staged -> ImageStorage.replaceAdaptiveBackground(context, File(staged), dark) }
                ?: run {
                    ImageStorage.clearAdaptiveBackground(context, dark)
                    ""
                }
            val cardSource = variant.cardBackgroundPath
                .takeIf { it.isNotBlank() }
                ?.let { File(it).takeIf { file -> file.isFile } }
            check(variant.data.hasCardBackground != true || cardSource != null) {
                "Draft card background is missing"
            }
            val cardPath = cardSource
                ?.let { ImageStorage.stageFile(context, it) }
                ?.let { staged -> ImageStorage.replaceAdaptiveHomeCardImage(context, File(staged), dark) }
                ?: run {
                    ImageStorage.clearAdaptiveHomeCardImage(context, dark)
                    ""
                }
            ImageStorage.clearAdaptiveHomeCardStickers(context, dark)
            val stickers = variant.stickers.mapIndexedNotNull { index, sticker ->
                val staged = ImageStorage.stageFile(context, File(sticker.path))
                    ?: return@mapIndexedNotNull null
                ImageStorage.importAdaptiveHomeCardSticker(
                    context,
                    File(staged),
                    dark,
                    index,
                )?.let { path -> HomeCardSticker(path = path, transform = sticker.transform) }
            }
            AdaptiveThemeVariantState(
                data = variant.data.copy(
                    hasBackground = backgroundPath.isNotEmpty(),
                    hasCardBackground = cardPath.isNotEmpty(),
                    homeCardStickerTransforms = stickers.map { it.transform },
                ),
                backgroundPath = backgroundPath,
                cardBackgroundPath = cardPath,
                stickers = stickers,
            )
        }.getOrNull()
    }

    fun hasAdaptiveThemeForUpload(): Boolean =
        AdaptiveThemeStore.loadDraft(repo)?.complete == true ||
            AdaptiveThemeStore.isActive(repo)

    fun loadAdaptiveDraft(): AdaptiveThemeDraft? = AdaptiveThemeStore.loadDraft(repo)

    suspend fun createAdaptiveThemePackage(context: Context): Result<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                val payload = currentThemePayload(ThemePackageOptions(), preferDraft = true)
                requireNotNull(payload.adaptive) { "No adaptive theme available" }
                val file = File(
                    context.cacheDir,
                    "theme_upload_adaptive_${System.currentTimeMillis()}.sukisu",
                )
                ThemePackageStorage.exportToFile(
                    file = file,
                    data = payload.data,
                    backgroundFile = payload.backgroundFile,
                    cardBackgroundFile = payload.cardBackgroundFile,
                    cardStickerFiles = payload.stickerFiles,
                    bottomBarIconFiles = payload.bottomBarIconFiles,
                    adaptive = payload.adaptive,
                ).getOrThrow()
                file
            }
        }

    private fun publishDraftFlags(draft: AdaptiveThemeDraft?) {
        _uiState.update {
            it.copy(
                adaptiveDraftLightCaptured = draft?.light != null,
                adaptiveDraftDarkCaptured = draft?.dark != null,
                adaptiveDraftComplete = draft?.complete == true,
                adaptiveDraftRevision = it.adaptiveDraftRevision + 1,
            )
        }
    }

    private suspend fun buildDraftVariant(
        context: Context,
        dark: Boolean,
    ): AdaptiveThemeVariantState? = withContext(Dispatchers.IO) {
        runCatching {
            // Read from the repository rather than the UI projection: the builder can be opened
            // and used before the appearance state has finished loading.
            val backgroundSource = when {
                repo.useSystemWallpaper ->
                    ImageStorage.systemWallpaperFile(context).takeIf { it.isFile }

                repo.customBackgroundUri.isNotBlank() ->
                    File(repo.customBackgroundUri).takeIf { it.isFile }

                else -> null
            }
            val backgroundPath = if (backgroundSource != null) {
                val staged = ImageStorage.stageFile(context, backgroundSource)
                    ?: error("Could not stage the background")
                ImageStorage.replaceAdaptiveBackground(
                    context,
                    File(staged),
                    dark,
                    draft = true,
                ) ?: error("Could not save the background")
            } else {
                ImageStorage.clearAdaptiveBackground(context, dark, draft = true)
                ""
            }

            val cardSource = repo.homeCardImagePath
                .takeIf { it.isNotBlank() }
                ?.let { File(it).takeIf { file -> file.isFile } }
            val cardPath = if (cardSource != null) {
                val staged = ImageStorage.stageFile(context, cardSource)
                    ?: error("Could not stage the card image")
                ImageStorage.replaceAdaptiveHomeCardImage(
                    context,
                    File(staged),
                    dark,
                    draft = true,
                ) ?: error("Could not save the card image")
            } else {
                ImageStorage.clearAdaptiveHomeCardImage(context, dark, draft = true)
                ""
            }

            ImageStorage.clearAdaptiveHomeCardStickers(context, dark, draft = true)
            val stickers = repo.homeCardStickers.mapIndexedNotNull { index, sticker ->
                val source = File(sticker.path).takeIf { it.isFile }
                    ?: return@mapIndexedNotNull null
                val staged = ImageStorage.stageFile(context, source)
                    ?: return@mapIndexedNotNull null
                ImageStorage.importAdaptiveHomeCardSticker(
                    context,
                    File(staged),
                    dark,
                    index,
                    draft = true,
                )?.let { path ->
                    HomeCardSticker(path = path, transform = sticker.transform.coerced())
                }
            }.take(HomeCardSticker.MAX_COUNT)

            AdaptiveThemeVariantState(
                data = ThemeVariantData(
                    themeMode = repo.themeMode,
                    miuixMonet = repo.miuixMonet,
                    keyColor = repo.keyColor,
                    colorStyle = repo.colorStyle,
                    colorSpec = repo.colorSpec,
                    cardBackgroundAlphaPercent = repo.cardBackgroundAlphaPercent,
                    customBackgroundBlurPercent = repo.customBackgroundBlurPercent,
                    customBackgroundScrimPercent = repo.customBackgroundScrimPercent,
                    hasBackground = backgroundPath.isNotEmpty(),
                    hasCardBackground = cardPath.isNotEmpty(),
                    hideHomeCardStatusText = repo.hideHomeCardStatusText,
                    hideHomeCardDecoration = repo.hideHomeCardDecoration,
                    homeCardStickerTransforms = stickers.map { it.transform },
                    homeLayout = repo.homeLayout,
homeStatusAlignment = repo.homeStatusAlignment,
                    homeStatusScale = repo.homeStatusScale,
homePillScale = repo.homePillScale,
                    homeStatusWidthFraction = repo.homeStatusWidthFraction,
                    homeCardImageStyle = repo.homeCardImageStyle,
                    showHomeCardImageWithoutBackground = repo.showHomeCardImageWithoutBackground,
                    uiMode = repo.uiMode,
                    enableFloatingBottomBar = repo.enableFloatingBottomBar,
                    enableFloatingBottomBarBlur = repo.enableFloatingBottomBarBlur,
                    enableNavigationBadge = repo.enableNavigationBadge,
                    enablePredictiveBack = repo.enablePredictiveBack,
                    enableSwipeDismiss = repo.enableSwipeDismiss,
                ),
                backgroundPath = backgroundPath,
                cardBackgroundPath = cardPath,
                stickers = stickers,
            )
        }.getOrNull()
    }

    fun resetBackgroundAppearance() {
        ThemeTrialManager.clear(ksuApp)
        viewModelScope.launch {
            val defaultBlur = ImageStorage.defaultBackgroundBlurPercent(ksuApp)
            repo.cardBackgroundAlphaPercent = ImageStorage.DEFAULT_CARD_ALPHA
            repo.customBackgroundBlurPercent = defaultBlur
            repo.customBackgroundScrimPercent = ImageStorage.DEFAULT_BACKGROUND_SCRIM
            repo.hideHomeCardStatusText = false
            repo.hideHomeCardDecoration = false

            // Theme colors, dynamic color and the custom background image are user choices.
            _uiState.update {
                it.copy(
                    cardBackgroundAlphaPercent = ImageStorage.DEFAULT_CARD_ALPHA,
                    customBackgroundBlurPercent = defaultBlur,
                    customBackgroundScrimPercent = ImageStorage.DEFAULT_BACKGROUND_SCRIM,
                    hideHomeCardStatusText = false,
                    hideHomeCardDecoration = false,
                )
            }

            Toast.makeText(ksuApp, R.string.theme_reset_done, Toast.LENGTH_SHORT).show()
        }
    }

    fun clearAllAppearance() {
        ThemeTrialManager.clear(ksuApp)
        deactivateAdaptiveTheme()
        seedGeneration++
        wallpaperGeneration++
        clearPendingSeed()
        viewModelScope.launch {
            val defaultBlur = ImageStorage.defaultBackgroundBlurPercent(ksuApp)
            ImageStorage.clear(ksuApp)
            ImageStorage.clearHomeCardImage(ksuApp)
            ImageStorage.clearHomeCardSticker(ksuApp)
            ImageStorage.clearBottomBarIcons(ksuApp)
            ImageStorage.clearAdaptiveImages(ksuApp)
            AdaptiveThemeStore.clearDraft(repo)
            runCatching { ImageStorage.systemWallpaperFile(ksuApp).delete() }

            repo.customBackgroundUri = ""
            repo.customBackgroundUpdatedAt = 0L
            repo.useSystemWallpaper = false
            repo.homeCardImagePath = ""
            repo.homeCardStickers = emptyList()
            repo.bottomBarIcons = emptyMap()
            repo.cardBackgroundAlphaPercent = ImageStorage.DEFAULT_CARD_ALPHA
            repo.customBackgroundBlurPercent = defaultBlur
            repo.customBackgroundScrimPercent = ImageStorage.DEFAULT_BACKGROUND_SCRIM
            repo.hideHomeCardStatusText = false
            repo.hideHomeCardDecoration = false
            repo.homeLayout = HomeLayout.CLASSIC.value
            repo.homeStatusAlignment = HomeStatusAlignment.START.value
            repo.homeStatusScale = HomeStatusStyle.SCALE_DEFAULT
            repo.homePillScale = HomeStatusStyle.PILL_SCALE_DEFAULT
            repo.homeStatusWidthFraction = HomeStatusStyle.WIDTH_DEFAULT
            repo.homeCardImageStyle = HomeCardImageStyle.BANNER.value
            repo.showHomeCardImageWithoutBackground = false
            repo.themeMode = 0
            repo.miuixMonet = false
            repo.keyColor = 0
            repo.extractColorFromBackground = false
            repo.colorStyle = PaletteStyle.TonalSpot.name
            repo.colorSpec = ColorSpec.SpecVersion.SPEC_2025.name
            repo.customTexts = emptyMap()
            repo.customHomeTitle = ""
            repo.appIconId = BuiltinAppIcons.DEFAULT_ID
            BuiltinAppIcons.apply(
                context = ksuApp,
                icon = BuiltinAppIcons.find(BuiltinAppIcons.DEFAULT_ID),
                dynamicColor = repo.appIconDynamicColor,
            )

            _uiState.update {
                it.copy(
                    customBackgroundUri = "",
                    customBackgroundUpdatedAt = 0L,
                    useSystemWallpaper = false,
                    systemWallpaperPath = "",
                    isSystemWallpaperBusy = false,
                    homeCardImagePath = "",
                    homeCardStickers = emptyList(),
                    bottomBarIcons = emptyMap(),
                    cardBackgroundAlphaPercent = ImageStorage.DEFAULT_CARD_ALPHA,
                    customBackgroundBlurPercent = defaultBlur,
                    customBackgroundScrimPercent = ImageStorage.DEFAULT_BACKGROUND_SCRIM,
                    hideHomeCardStatusText = false,
                    hideHomeCardDecoration = false,
                    homeLayout = HomeLayout.CLASSIC,
                homeStatusAlignment = HomeStatusAlignment.START,
                    homeStatusScale = HomeStatusStyle.SCALE_DEFAULT,
                homePillScale = HomeStatusStyle.PILL_SCALE_DEFAULT,
                    homeCardImageStyle = HomeCardImageStyle.BANNER,
                    showHomeCardImageWithoutBackground = false,
                    themeMode = 0,
                    miuixMonet = false,
                    keyColor = 0,
                    extractColorFromBackground = false,
                    colorStyle = PaletteStyle.TonalSpot.name,
                    colorSpec = ColorSpec.SpecVersion.SPEC_2025.name,
                    customTexts = emptyMap(),
                    customHomeTitle = "",
                    appIconId = BuiltinAppIcons.DEFAULT_ID,
                    adaptiveThemeActive = false,
                    adaptiveDraftLightCaptured = false,
                    adaptiveDraftDarkCaptured = false,
                    adaptiveDraftComplete = false,
                )
            }

            Toast.makeText(ksuApp, R.string.theme_clear_all_done, Toast.LENGTH_SHORT).show()
        }
    }

    fun setCheckUpdate(enabled: Boolean) {
        repo.checkUpdate = enabled
        _uiState.update { it.copy(checkUpdate = enabled) }
    }

    // ---- GitHub 下载加速 ----

    /**
     * 切换代理模式。写失败就保持旧值，避免 UI 显示的模式和实际下载行为对不上。
     */
    fun setProxyMode(mode: String) {
        val resolved = ProxyMode.from(mode)
        val previous = ProxyMode.from(_uiState.value.proxyMode)
        try {
            ProxyRuntime.prefs.setMode(resolved)
            _uiState.update { it.copy(proxyMode = resolved.value) }
        } catch (_: Exception) {
            // 保持旧值
            return
        }
        // 切到「自动选优」必须有一个能打勾的最优项：
        // 从「指定代理」过来时用户刚盯着某一条代理看，上一轮结果可能已经过时，必须重测一遍；
        // 从「官方直连」过来时进页面那轮测速通常还有效，直接复用，没有结果才补测一次。
        if (resolved == ProxyMode.AUTO && previous != ProxyMode.AUTO) {
            val needsFreshTest = previous == ProxyMode.PINNED || _uiState.value.proxyHealth.isEmpty()
            testProxies(force = needsFreshTest)
        }
    }

    /**
     * 指定代理。传空串表示「还没选」，落库时按 null 处理，读回来仍是空。
     */
    fun setProxyPinnedId(id: String) {
        try {
            ProxyRuntime.prefs.setPinnedId(id.ifBlank { null })
            _uiState.update { it.copy(proxyPinnedId = id) }
        } catch (_: Exception) {
            // 保持旧值
        }
    }

    /**
     * 重新读一遍代理列表（内置项 + 远程下发项）。失败静默：卡片会退回「暂无代理」。
     */
    fun refreshProxyEntries() {
        viewModelScope.launch {
            try {
                val entries = withContext(Dispatchers.IO) { ProxyRuntime.list.load() }
                // 列表刷新不能打乱刚测出来的展示顺序：缓存还在有效期内时按现有健康结果重排。
                val health = _uiState.value.proxyHealth.associateBy { it.id }
                _uiState.update { it.copy(proxyEntries = sortProxyEntriesByLatency(entries, health)) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // 列表读不到就保持现状，不打扰用户
            }
        }
    }

    /**
     * 进入加速页时尝试自动测速：命中 [PROXY_TEST_CACHE_MS] 缓存则直接复用上次结果。
     */
    fun ensureProxyTested() {
        testProxies(force = false)
    }

    /**
     * 测速官方直连与全部代理。结果只用于展示；下载选路仍由 [ProxyMode.AUTO] 的排序决定。
     *
     * @param force true 表示用户手动点「测试全部」，跳过 3 分钟缓存强制重测。
     */
    fun testProxies(force: Boolean = false) {
        // 守卫和置位放在同一线程的同一临界区：先置 proxyTesting 再 launch，
        // 这样两次点击即便都发生在协程真正开始前，第二次也能被上面的守卫挡掉。
        val snapshot = _uiState.value
        if (snapshot.proxyTesting) return
        val now = System.currentTimeMillis()
        // 缓存要同时看「多久以前」和「换没换网」：蜂窝网测出来的名次，切到 WiFi 后毫无意义。
        val network = ProxyRuntime.prefs.networkKey()
        if (!force && snapshot.proxyTestedAt > 0L &&
            now - snapshot.proxyTestedAt < PROXY_TEST_CACHE_MS &&
            snapshot.proxyTestedNetwork == network
        ) {
            return
        }
        _uiState.update { it.copy(proxyTesting = true) }
        viewModelScope.launch {
            try {
                val entries = _uiState.value.proxyEntries.ifEmpty {
                    withContext(Dispatchers.IO) { ProxyRuntime.list.load() }
                }
                // 开测前先清空旧结果：否则上一轮的延迟会和新结果混在一起，看不出谁还在测。
                _uiState.update { it.copy(proxyHealth = emptyList()) }
                val health = withContext(Dispatchers.IO) {
                    // 逐条回填：谁先测完谁先上屏，界面不必等最慢的那条（可能打满 8 秒超时）。
                    // 回调在采集协程里串行执行，partial 只在这一次回调线程里读写，无需额外加锁。
                    val partial = LinkedHashMap<String, ProxyHealth>()
                    ProxyRuntime.prober.probeAll(
                        entries,
                        sampleUrl = PROXY_TEST_SAMPLE_URL,
                        includeDirect = true,
                        onResult = { single ->
                            partial[single.id] = single
                            _uiState.update { state ->
                                state.copy(
                                    proxyEntries = sortProxyEntriesByLatency(entries, partial),
                                    proxyHealth = partial.values.toList(),
                                )
                            }
                        },
                    )
                }
                // 测完按延迟升序展示；不可达/未测排在最后（稳定排序保留原顺序）。
                val sortedEntries = sortProxyEntriesByLatency(entries, health.associateBy { it.id })
                _uiState.update {
                    it.copy(
                        proxyEntries = sortedEntries,
                        proxyHealth = health,
                        proxyTestedAt = System.currentTimeMillis(),
                        proxyTestedNetwork = ProxyRuntime.prefs.networkKey(),
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // 测速失败保留上一次结果
            } finally {
                // 无论成功、失败还是取消，进度都必须复位，否则按钮会一直卡在「正在测速」
                _uiState.update { it.copy(proxyTesting = false) }
            }
        }
    }

    fun setUiMode(mode: String) {
        val oldMode = repo.uiMode
        val currentThemeMode = repo.themeMode

        val newThemeMode = when (oldMode) {
            "material" if mode == "miuix" -> {
                val colorMode = ColorMode.fromValue(currentThemeMode)
                val baseMode = if (colorMode == ColorMode.DARK_AMOLED) 2 else currentThemeMode
                if (repo.miuixMonet && !colorMode.isMonet) {
                    ColorMode.fromValue(baseMode).toMonetMode()
                } else if (!repo.miuixMonet && colorMode.isMonet) {
                    ColorMode.fromValue(baseMode).toNonMonetMode()
                } else baseMode
            }

            "miuix" if mode == "material" -> {
                val colorMode = ColorMode.fromValue(currentThemeMode)
                if (colorMode.isMonet) {
                    colorMode.toNonMonetMode()
                } else currentThemeMode
            }

            else -> currentThemeMode
        }

        repo.uiMode = mode
        repo.themeMode = newThemeMode
        _uiState.update { it.copy(uiMode = mode, themeMode = newThemeMode) }
    }

    fun setLanguage(context: Context, tag: String) {
        if (repo.appLanguage == tag) return
        repo.appLanguage = tag
        _uiState.update { it.copy(appLanguage = tag) }
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.TIRAMISU) {
            context.findActivity()?.recreate()
        }
    }

    fun setCheckModuleUpdate(enabled: Boolean) {
        repo.checkModuleUpdate = enabled
        _uiState.update { it.copy(checkModuleUpdate = enabled) }
    }

    fun setAutoDeleteModuleZip(enabled: Boolean) {
        repo.autoDeleteModuleZip = enabled
        _uiState.update { it.copy(autoDeleteModuleZip = enabled) }
    }

    fun setAutoDeleteUpdateApk(enabled: Boolean) {
        repo.autoDeleteUpdateApk = enabled
        _uiState.update { it.copy(autoDeleteUpdateApk = enabled) }
    }
    fun setAppIcon(context: Context, iconId: String) {
        val icon = BuiltinAppIcons.find(iconId)
        repo.appIconId = icon.id
        _uiState.update { it.copy(appIconId = icon.id) }
        applyAppIconSettings(context, icon)
    }

    fun setAppIconDynamicColor(context: Context, enabled: Boolean) {
        repo.appIconDynamicColor = enabled
        _uiState.update { it.copy(appIconDynamicColor = enabled) }
        applyAppIconSettings(context)
    }

    fun setBackgroundAppearanceExpanded(expanded: Boolean) {
        repo.backgroundAppearanceExpanded = expanded
        _uiState.update { it.copy(backgroundAppearanceExpanded = expanded) }
    }

    fun setBackgroundSectionExpanded(expanded: Boolean) {
        repo.backgroundSectionExpanded = expanded
        _uiState.update { it.copy(backgroundSectionExpanded = expanded) }
    }

    fun setThemePackageSectionExpanded(expanded: Boolean) {
        repo.themePackageSectionExpanded = expanded
        _uiState.update { it.copy(themePackageSectionExpanded = expanded) }
    }

    fun setAppearanceSectionExpanded(expanded: Boolean) {
        repo.appearanceSectionExpanded = expanded
        _uiState.update { it.copy(appearanceSectionExpanded = expanded) }
    }

    fun setHomeCardSectionExpanded(expanded: Boolean) {
        repo.homeCardSectionExpanded = expanded
        _uiState.update { it.copy(homeCardSectionExpanded = expanded) }
    }

    fun setColorsSectionExpanded(expanded: Boolean) {
        repo.colorsSectionExpanded = expanded
        _uiState.update { it.copy(colorsSectionExpanded = expanded) }
    }

    fun setBottomBarSectionExpanded(expanded: Boolean) {
        repo.bottomBarSectionExpanded = expanded
        _uiState.update { it.copy(bottomBarSectionExpanded = expanded) }
    }

    fun setInteractionSectionExpanded(expanded: Boolean) {
        repo.interactionSectionExpanded = expanded
        _uiState.update { it.copy(interactionSectionExpanded = expanded) }
    }

    fun setDetailsSectionExpanded(expanded: Boolean) {
        repo.detailsSectionExpanded = expanded
        _uiState.update { it.copy(detailsSectionExpanded = expanded) }
    }

    fun setCustomHomeTitle(title: String) {
        val normalizedTitle = title.trim()
        repo.customHomeTitle = normalizedTitle
        val updatedTexts = repo.customTexts.toMutableMap()
        if (normalizedTitle.isEmpty()) {
            updatedTexts.remove("home.title")
        } else {
            updatedTexts["home.title"] = normalizedTitle
        }
        repo.customTexts = updatedTexts
        _uiState.update {
            it.copy(
                customHomeTitle = normalizedTitle,
                customTexts = updatedTexts,
            )
        }
    }

    fun setCustomText(key: String, value: String) {
        val trimmed = value.trim()
        val current = repo.customTexts.toMutableMap()
        if (trimmed.isEmpty()) {
            current.remove(key)
        } else {
            current[key] = trimmed
        }
        repo.customTexts = current
        if (key == "home.title") {
            repo.customHomeTitle = trimmed
        }
        _uiState.update {
            it.copy(
                customTexts = current,
                customHomeTitle = if (key == "home.title") trimmed else it.customHomeTitle,
            )
        }
    }

    fun setThemeStoreBaseUrl(url: String) {
        val trimmed = url.trim()
        repo.themeStoreBaseUrl = trimmed
        _uiState.update { it.copy(themeStoreBaseUrl = trimmed) }
    }

    fun setThemeStoreToken(token: String) {
        val trimmed = token.trim()
        repo.themeStoreToken = trimmed
        _uiState.update { it.copy(themeStoreToken = trimmed) }
    }

    fun setThemeStoreAuthorId(id: String) {
        val trimmed = id.trim()
        repo.themeStoreAuthorId = trimmed
        _uiState.update { it.copy(themeStoreAuthorId = trimmed) }
    }

    fun setThemeStoreAuthorName(name: String) {
        val trimmed = name.trim()
        repo.themeStoreAuthorName = trimmed
        _uiState.update { it.copy(themeStoreAuthorName = trimmed) }
    }

    fun setThemeStoreAdminUrl(url: String) {
        val trimmed = url.trim()
        repo.themeStoreAdminUrl = trimmed
        _uiState.update { it.copy(themeStoreAdminUrl = trimmed) }
    }

    fun setThemeStoreExtraSources(sources: List<com.sukisu.ultra.data.model.ThemeStoreSourceConfig>) {
        repo.themeStoreExtraSources = sources
        _uiState.update { it.copy(themeStoreExtraSources = sources) }
    }

    fun resetAllCustomTexts() {
        repo.customTexts = emptyMap()
        repo.customHomeTitle = ""
        _uiState.update {
            it.copy(
                customTexts = emptyMap(),
                customHomeTitle = "",
            )
        }
    }

    private fun applyAppIconSettings(
        context: Context,
        icon: BuiltinAppIcon = BuiltinAppIcons.find(repo.appIconId),
    ) {
        BuiltinAppIcons.apply(
            context = context,
            icon = icon,
            dynamicColor = repo.appIconDynamicColor,
        )
    }

    fun setThemeMode(mode: Int) {
        val currentUiMode = repo.uiMode
        val effectiveMode = if (currentUiMode == "miuix" && _uiState.value.miuixMonet) {
            mode + 3
        } else {
            mode
        }
        repo.themeMode = effectiveMode
        _uiState.update { it.copy(themeMode = effectiveMode) }
    }

    fun setColorMode(mode: ColorMode) {
        repo.themeMode = mode.value
        _uiState.update { it.copy(themeMode = mode.value) }
    }

    fun setMiuixMonet(enabled: Boolean) {
        val currentThemeMode = repo.themeMode
        val colorMode = ColorMode.fromValue(currentThemeMode)
        val newThemeMode = if (enabled) {
            if (!colorMode.isMonet) colorMode.toMonetMode() else currentThemeMode
        } else {
            if (colorMode.isMonet) colorMode.toNonMonetMode() else currentThemeMode
        }
        repo.miuixMonet = enabled
        repo.themeMode = newThemeMode
        _uiState.update { it.copy(miuixMonet = enabled, themeMode = newThemeMode) }
    }

    /**
     * Picks a theme seed by hand. A non-zero color replaces any key color derived from the
     * background. The default pick only keeps an already enabled background extraction alive;
     * it must not switch extraction back on after the user turned it off.
     */
    fun setKeyColor(color: Int) {
        val generation = ++seedGeneration
        // 手动选色立即生效，清掉可能残留的挂起种子。
        clearPendingSeed()
        repo.keyColor = color
        val extract = color == 0 && repo.extractColorFromBackground && repo.hasActiveBackground()
        repo.extractColorFromBackground = extract
        _uiState.update { it.copy(keyColor = color, extractColorFromBackground = extract) }
        if (!extract) return

        val background = repo.activeBackgroundFile() ?: return
        viewModelScope.launch {
            publishPendingSeed(color)
            val seed = ImageStorage.extractSeedColor(background, color)
            // Skip the write if another color pick or the toggle started a newer run.
            if (generation != seedGeneration) return@launch
            clearPendingSeed()
            repo.keyColor = seed
            _uiState.update { it.copy(keyColor = seed) }
        }
    }

    fun setColorStyle(style: String) {
        repo.colorStyle = style
        _uiState.update { it.copy(colorStyle = style) }
    }

    fun setColorSpec(spec: String) {
        repo.colorSpec = spec
        _uiState.update { it.copy(colorSpec = spec) }
    }

    fun setEnablePredictiveBack(enabled: Boolean) {
        repo.enablePredictiveBack = enabled
        _uiState.update { it.copy(enablePredictiveBack = enabled) }
    }

    fun setEnableSwipeDismiss(enabled: Boolean) {
        repo.enableSwipeDismiss = enabled
        _uiState.update { it.copy(enableSwipeDismiss = enabled) }
    }

    fun setNavTransitionStyle(style: Int) {
        val coerced = NavTransitionStyle.fromValue(style).value
        repo.navTransitionStyle = coerced
        _uiState.update { it.copy(navTransitionStyle = coerced) }
    }

    fun setPagerInterceptionMode(mode: Int) {
        repo.pagerInterceptionMode = mode
        _uiState.update { it.copy(pagerInterceptionMode = mode.coerceIn(0, 2)) }
    }

    fun setEnableBlur(enabled: Boolean) {
        repo.enableBlur = enabled
        _uiState.update { it.copy(enableBlur = enabled) }
    }

    fun setEnableProgressiveBlur(enabled: Boolean) {
        repo.enableProgressiveBlur = enabled
        _uiState.update { it.copy(enableProgressiveBlur = enabled) }
    }

    fun setEnableFloatingBottomBar(enabled: Boolean) {
        repo.enableFloatingBottomBar = enabled
        _uiState.update { it.copy(enableFloatingBottomBar = enabled) }
    }

    fun setEnableFloatingBottomBarBlur(enabled: Boolean) {
        repo.enableFloatingBottomBarBlur = enabled
        _uiState.update { it.copy(enableFloatingBottomBarBlur = enabled) }
    }

    fun setEnableNavigationBadge(enabled: Boolean) {
        repo.enableNavigationBadge = enabled
        _uiState.update { it.copy(enableNavigationBadge = enabled) }
    }

    fun setPageScale(scale: Float) {
        repo.pageScale = scale
        _uiState.update { it.copy(pageScale = scale) }
    }

    fun setModuleDescriptionMaxLines(lines: Int) {
        repo.moduleDescriptionMaxLines = lines
        _uiState.update { it.copy(moduleDescriptionMaxLines = lines) }
    }

    fun setEnableWebDebugging(enabled: Boolean) {
        repo.enableWebDebugging = enabled
        _uiState.update { it.copy(enableWebDebugging = enabled) }
    }

    fun setShowFullStatus(enabled: Boolean) {
        repo.showFullStatus = enabled
        _uiState.update { it.copy(showFullStatus = enabled) }
    }

    fun setHideHomeWarnings(enabled: Boolean) {
        repo.hideHomeWarnings = enabled
        _uiState.update { it.copy(hideHomeWarnings = enabled) }
    }

    fun setShowAiHomeCard(enabled: Boolean) {
        repo.showAiHomeCard = enabled
        _uiState.update { it.copy(showAiHomeCard = enabled) }
    }

    /**
     * 统一的 root/系统开关写入入口，避免每个开关各写一遍「写入 + 回滚 + 提示」。
     *
     * 流程：IO 线程执行仓库写入 → 成功则按需持久化 feature 并把新值写回 UI；
     * 失败或抛异常时不翻动 UI 状态（保持写入前的旧值，不会出现「开关显示已开、内核其实没生效」），
     * 并弹一条带开关名与原因的提示。
     *
     * @param labelRes 开关显示名，用于失败提示文案
     * @param desired 用户拨动后的目标值
     * @param saveFeature 成功后是否调用 ksud feature 持久化；个别开关由自身写入链路落盘，传 false
     * @param apply 仓库写入动作，返回 true 表示内核/系统已接受
     * @param onSuccess 写入成功后把新值同步到 UI 状态
     */
    private fun persistRootSwitch(
        labelRes: Int,
        desired: Boolean,
        saveFeature: Boolean = true,
        apply: (Boolean) -> Boolean,
        onSuccess: (Boolean) -> Unit,
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val writeResult = runCatching { apply(desired) }
            if (writeResult.getOrDefault(false)) {
                if (saveFeature) repo.execKsudFeatureSave()
                onSuccess(desired)
            } else {
                reportSwitchWriteFailure(labelRes, writeResult.exceptionOrNull(), null, null)
            }
        }
    }

    /**
     * 开关写入失败的统一提示：文案含开关名；原因优先用异常信息，没有则用错误码文案，再兜底未知错误。
     * 异常原始细节同时写日志便于排查。Toast 必须在主线程弹。
     */
    private fun reportSwitchWriteFailure(
        labelRes: Int,
        exception: Throwable?,
        failureCode: Int?,
        codeFormatRes: Int?,
    ) {
        val reason = exception?.message?.takeIf { it.isNotBlank() }
            ?: failureCode?.let { code ->
                if (codeFormatRes != null) ksuApp.getString(codeFormatRes, code) else null
            }
            ?: ksuApp.getString(R.string.horizon_unknown_error)
        Log.w(
            "SettingsViewModel",
            "switch write failed: ${ksuApp.getString(labelRes)} code=$failureCode: ${exception?.message}",
        )
        viewModelScope.launch(Dispatchers.Main) {
            Toast.makeText(
                ksuApp,
                ksuApp.getString(R.string.settings_switch_write_failed, ksuApp.getString(labelRes), reason),
                Toast.LENGTH_LONG,
            ).show()
        }
    }

    fun setSuCompatMode(mode: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            when (mode) {
                0 -> {
                    val writeResult = runCatching { repo.setSuEnabled(true) }
                    if (writeResult.getOrDefault(false)) {
                        repo.execKsudFeatureSave()
                        repo.setSuCompatModePref(0)
                        _uiState.update { it.copy(suCompatMode = 0, isSuEnabled = true) }
                    } else {
                        reportSwitchWriteFailure(R.string.settings_sucompat, writeResult.exceptionOrNull(), null, null)
                    }
                }

                1 -> {
                    val first = runCatching { repo.setSuEnabled(true) }
                    if (first.getOrDefault(false)) {
                        repo.execKsudFeatureSave()
                        val second = runCatching { repo.setSuEnabled(false) }
                        if (second.getOrDefault(false)) {
                            // "Disable until reboot" implies it should be enabled on next boot.
                            // We set the preference to 0 (Enabled) to match the persistent state.
                            repo.setSuCompatModePref(0)
                            _uiState.update { it.copy(suCompatMode = 1, isSuEnabled = false) }
                        } else {
                            reportSwitchWriteFailure(R.string.settings_sucompat, second.exceptionOrNull(), null, null)
                        }
                    } else {
                        reportSwitchWriteFailure(R.string.settings_sucompat, first.exceptionOrNull(), null, null)
                    }
                }

                2 -> {
                    val writeResult = runCatching { repo.setSuEnabled(false) }
                    if (writeResult.getOrDefault(false)) {
                        repo.execKsudFeatureSave()
                        repo.setSuCompatModePref(2)
                        _uiState.update { it.copy(suCompatMode = 2, isSuEnabled = false) }
                    } else {
                        reportSwitchWriteFailure(R.string.settings_sucompat, writeResult.exceptionOrNull(), null, null)
                    }
                }
            }
        }
    }

    fun setKernelUmountEnabled(enabled: Boolean) = persistRootSwitch(
        labelRes = R.string.settings_kernel_umount,
        desired = enabled,
        apply = { repo.setKernelUmountEnabled(it) },
        onSuccess = { value -> _uiState.update { it.copy(isKernelUmountEnabled = value) } },
    )

    fun setSelinuxHideEnabled(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            val result = runCatching { repo.setSelinuxHideEnabled(enabled) }
            val status = result.getOrDefault(Int.MIN_VALUE)
            when {
                status == 0 -> {
                    repo.execKsudFeatureSave()
                    _uiState.update { it.copy(isSelinuxHideEnabled = enabled) }
                }
                status == -OsConstants.EAGAIN -> {
                    // 已写入但要重启才生效：UI 跟随目标值，提示重启
                    repo.execKsudFeatureSave()
                    _uiState.update { it.copy(isSelinuxHideEnabled = enabled) }
                    withContext(Dispatchers.Main) {
                        Toast.makeText(ksuApp, R.string.settings_selinux_hide_reboot_required,
                            Toast.LENGTH_LONG).show()
                    }
                }
                else -> reportSwitchWriteFailure(
                    R.string.settings_selinux_hide,
                    result.exceptionOrNull(),
                    status,
                    R.string.settings_selinux_hide_failed,
                )
            }
        }
    }

    fun setMountHideEnabled(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            val result = runCatching { repo.setMountHideEnabled(enabled) }
            val status = result.getOrDefault(Int.MIN_VALUE)
            when {
                status == 0 -> {
                    repo.execKsudFeatureSave()
                    _uiState.update { it.copy(isMountHideEnabled = enabled) }
                }
                status == -OsConstants.EAGAIN -> {
                    repo.execKsudFeatureSave()
                    _uiState.update { it.copy(isMountHideEnabled = enabled) }
                    withContext(Dispatchers.Main) {
                        Toast.makeText(ksuApp, R.string.settings_mount_hide_reboot_required,
                            Toast.LENGTH_LONG).show()
                    }
                }
                else -> reportSwitchWriteFailure(
                    R.string.settings_mount_hide,
                    result.exceptionOrNull(),
                    status,
                    R.string.settings_mount_hide_failed,
                )
            }
        }
    }

    fun setAutoJailbreak(enabled: Boolean) {
        repo.autoJailbreak = enabled
        _uiState.update { it.copy(autoJailbreak = enabled) }
    }

    fun setModuleContributionEnabled(enabled: Boolean) {
        repo.setModuleContributionEnabled(enabled)
        _uiState.update { it.copy(moduleContributionEnabled = enabled) }
    }

    fun setBuiltinZygisk(enabled: Boolean) {
        // 先翻开关，让 ksud 在后台完成交接：在这里等 zygote 只会卡住设置页，
        // 而且结果本来就要软重启才生效。
        _uiState.update {
            it.copy(builtinZygisk = enabled, builtinZygiskProblem = "pending")
        }
        viewModelScope.launch(Dispatchers.IO) {
            val writeResult = runCatching { repo.builtinZygisk = enabled }
            val applied = runCatching { repo.builtinZygisk }.getOrDefault(enabled)
            if (writeResult.isSuccess && applied == enabled) {
                _uiState.update { it.copy(builtinZygisk = applied) }
            } else {
                // 写入没被接受：UI 回滚到读回的实际值，结束 pending，并给出提示
                _uiState.update { it.copy(builtinZygisk = applied, builtinZygiskProblem = null) }
                reportSwitchWriteFailure(R.string.settings_builtin_zygisk, writeResult.exceptionOrNull(), null, null)
            }
        }
    }

    fun dismissBuiltinZygiskFailure() {
        _uiState.update { it.copy(builtinZygiskProblem = null) }
    }

    fun setUseSoftReboot(enabled: Boolean) {
        repo.useSoftReboot = enabled
        _uiState.update { it.copy(useSoftReboot = enabled) }
    }

    fun setSulogEnabled(enabled: Boolean) = persistRootSwitch(
        labelRes = R.string.settings_sulog,
        desired = enabled,
        apply = { repo.setSulogEnabled(it) },
        onSuccess = { value -> _uiState.update { it.copy(isSulogEnabled = value) } },
    )

    fun setShellSuAdbOnlyEnabled(enabled: Boolean) = persistRootSwitch(
        labelRes = R.string.settings_shell_su_adb_only,
        desired = enabled,
        apply = { repo.setShellSuAdbOnlyEnabled(it) },
        onSuccess = { value -> _uiState.update { it.copy(isShellSuAdbOnlyEnabled = value) } },
    )

    fun setAdbRootEnabled(enabled: Boolean) = persistRootSwitch(
        labelRes = R.string.settings_adb_root,
        desired = enabled,
        apply = { repo.setAdbRootEnabled(it) },
        onSuccess = { value -> _uiState.update { it.copy(isAdbRootEnabled = value) } },
    )

    fun setDefaultUmountModules(enabled: Boolean) = persistRootSwitch(
        labelRes = R.string.settings_umount_modules_default,
        desired = enabled,
        saveFeature = false,
        apply = { repo.setDefaultUmountModules(it) },
        onSuccess = { value -> _uiState.update { it.copy(isDefaultUmountModules = value) } },
    )

    fun setAvcSpoofEnabled(enabled: Boolean) = persistRootSwitch(
        labelRes = R.string.settings_avc_spoof,
        desired = enabled,
        apply = { repo.setAvcSpoofEnabled(it) },
        onSuccess = { _ -> _uiState.update { it.copy(isAvcSpoofEnabled = repo.isAvcSpoofEnabled()) } },
    )

    private fun publishPendingSeed(keyColor: Int) {
        ksuApp.getSharedPreferences(MainActivityViewModel.SETTINGS_PREFS, Context.MODE_PRIVATE)
            .edit() { putInt(MainActivityViewModel.KEY_COLOR_PENDING, keyColor) }
    }

    private fun clearPendingSeed() {
        ksuApp.getSharedPreferences(MainActivityViewModel.SETTINGS_PREFS, Context.MODE_PRIVATE)
            .edit() { remove(MainActivityViewModel.KEY_COLOR_PENDING) }
    }

    private fun SettingsRepository.derivesKeyColorFromBackground(): Boolean =
        extractColorFromBackground && keyColor == 0

    private fun SettingsRepository.activeBackgroundFile(): File? {
        val path = if (useSystemWallpaper) {
            ImageStorage.systemWallpaperFile(ksuApp).takeIf { it.isFile }?.absolutePath
        } else {
            customBackgroundUri.takeIf { it.isNotEmpty() }
        } ?: return null
        return File(path).takeIf { it.isFile }
    }

    private fun SettingsRepository.hasActiveBackground(): Boolean = activeBackgroundFile() != null

    private fun SettingsUiState.toColorPaletteUiState(): ColorPaletteUiState {
        val colorMode = ColorMode.fromValue(themeMode)
        val resolvedStyle = parsePaletteStyle(colorStyle)
        val resolvedSpec = parseColorSpec(colorSpec)
        return ColorPaletteUiState(
            loading = false,
            keyColor = keyColor,
            miuixMonet = miuixMonet,
            currentColorMode = colorMode,
            currentPaletteStyle = resolvedStyle ?: PaletteStyle.TonalSpot,
            currentColorSpec = resolvedSpec ?: ColorSpec.SpecVersion.SPEC_2025,
            backgroundPath = if (useSystemWallpaper) systemWallpaperPath else customBackgroundUri,
            backgroundUpdatedAt = customBackgroundUpdatedAt,
            useSystemWallpaper = useSystemWallpaper,
            isSystemWallpaperBusy = isSystemWallpaperBusy,
            customBackgroundUri = customBackgroundUri,
            cardBackgroundAlphaPercent = cardBackgroundAlphaPercent,
            customBackgroundBlurPercent = customBackgroundBlurPercent,
            customBackgroundScrimPercent = customBackgroundScrimPercent,
            enableProgressiveBlur = enableProgressiveBlur,
            enableFloatingBottomBar = enableFloatingBottomBar,
            enableFloatingBottomBarBlur = enableFloatingBottomBarBlur,
            enableNavigationBadge = enableNavigationBadge,
            pageScale = pageScale,
            customHomeTitle = customHomeTitle,
            homeCardImagePath = homeCardImagePath,
            hideHomeCardStatusText = hideHomeCardStatusText,
            hideHomeCardDecoration = hideHomeCardDecoration,
            homeCardStickers = homeCardStickers,
            homeLayout = homeLayout,
homeStatusAlignment = homeStatusAlignment,
            homeStatusScale = homeStatusScale,
homePillScale = homePillScale,
            homeStatusWidthFraction = homeStatusWidthFraction,
            homeCardImageStyle = homeCardImageStyle,
            showHomeCardImageWithoutBackground = showHomeCardImageWithoutBackground,
            adaptiveThemeActive = adaptiveThemeActive,
            adaptiveDraftLightCaptured = adaptiveDraftLightCaptured,
            adaptiveDraftDarkCaptured = adaptiveDraftDarkCaptured,
            adaptiveDraftComplete = adaptiveDraftComplete,
            themeMode = themeMode,
            colorStyle = colorStyle,
            colorSpec = colorSpec,
            extractColorFromBackground = extractColorFromBackground,
            backgroundAppearanceExpanded = backgroundAppearanceExpanded,
            backgroundSectionExpanded = backgroundSectionExpanded,
            themePackageSectionExpanded = themePackageSectionExpanded,
            appearanceSectionExpanded = appearanceSectionExpanded,
            homeCardSectionExpanded = homeCardSectionExpanded,
            colorsSectionExpanded = colorsSectionExpanded,
            bottomBarSectionExpanded = bottomBarSectionExpanded,
            topBarStyle = topBarStyle,
            topBarPillFade = topBarPillFade,
            topBarSectionExpanded = topBarSectionExpanded,
            dynamicWallpaperPath = dynamicWallpaperPath,
            dynamicHomeCardPath = dynamicHomeCardPath,
            adaptiveDraftDynamicWallpaper = adaptiveDraftDynamicWallpaper,
            adaptiveDraftDynamicHomeCard = adaptiveDraftDynamicHomeCard,
            interactionSectionExpanded = interactionSectionExpanded,
            detailsSectionExpanded = detailsSectionExpanded,
            showFullStatus = showFullStatus,
            hideHomeWarnings = hideHomeWarnings,
            showAiHomeCard = showAiHomeCard,
            moduleDescriptionMaxLines = moduleDescriptionMaxLines,
            appearance = appearance,
            customAppearanceJson = customAppearanceJson,
            customColorsPresent = customColorsPresent,
            imageEffectsPresent = imageEffectsPresent,
        )
    }

    private fun parsePaletteStyle(value: String): PaletteStyle? =
        runCatching { PaletteStyle.valueOf(value) }.getOrNull()

    private fun parseColorSpec(value: String): ColorSpec.SpecVersion? =
        runCatching { ColorSpec.SpecVersion.valueOf(value) }.getOrNull()
}
