package com.sukisu.ultra.ui.viewmodel

import android.content.Context
import android.content.SharedPreferences
import android.os.Parcelable
import androidx.core.content.edit
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sukisu.ultra.data.repository.SettingsRepository
import com.sukisu.ultra.data.repository.SettingsRepositoryImpl
import com.sukisu.ultra.data.repository.KEY_CUSTOM_APPEARANCE
import com.sukisu.ultra.ksuApp
import com.sukisu.ultra.ui.UiMode
import com.sukisu.ultra.ui.theme.ThemeController
import com.sukisu.ultra.ui.util.AdaptiveThemeStore
import com.sukisu.ultra.ui.util.ImageStorage
import java.io.File
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.parcelize.Parcelize

class MainActivityViewModel(
    private val savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val prefs = ksuApp.getSharedPreferences(SETTINGS_PREFS, Context.MODE_PRIVATE)
    private val settingRepo: SettingsRepository = SettingsRepositoryImpl()
    private val mainPageState = MainPageState(savedStateHandle)
    @Volatile private var systemWallpaperCacheValidated = false

    /**
     * 偏好变化只在主线程发一个"需要重读"的信号，真正的 readUiState()（含几个 File.isFile
     * 与主题覆盖配置解析）放到 IO 线程做，避免 SharedPreferences 回调里直接做文件 IO。
     * 用 StateFlow 计数做合并：连续多次写入只保留最新一次重读。
     */
    private val refreshTicks = MutableStateFlow(0)

    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == null || key in observedKeys) {
            if (key == "use_system_wallpaper") {
                if (settingRepo.useSystemWallpaper) {
                    refreshSystemWallpaper()
                } else {
                    systemWallpaperCacheValidated = false
                }
            }
            refreshTicks.value += 1
        }
    }

    private val _uiState = MutableStateFlow(readUiState())
    val uiState: StateFlow<MainActivityUiState> = _uiState.asStateFlow()
    val selectedMainPage: StateFlow<Int> = mainPageState.selectedPage

    private val _pageRequest = MutableStateFlow(savedStateHandle.get<MainPageRequest>(PAGE_REQUEST_KEY))
    val pageRequest: StateFlow<MainPageRequest?> = _pageRequest.asStateFlow()
    private val requestToken = AtomicLong(System.currentTimeMillis())

    init {
        prefs.registerOnSharedPreferenceChangeListener(listener)
        viewModelScope.launch {
            refreshTicks.drop(1).collect {
                _uiState.value = withContext(Dispatchers.IO) { readUiState() }
            }
        }
    }

    override fun onCleared() {
        prefs.unregisterOnSharedPreferenceChangeListener(listener)
    }

    fun setSelectedMainPage(page: Int) {
        mainPageState.updateSelectedPage(page)
    }

    /**
     * Select a main tab and, for the Settings tab, request a section scroll.
     * The token makes repeated requests for the same page observable.
     */
    fun openMainPage(page: Int, section: String? = null) {
        mainPageState.updateSelectedPage(page)
        if (section.isNullOrBlank()) {
            _pageRequest.value = null
            savedStateHandle[PAGE_REQUEST_KEY] = null
            return
        }
        val request = MainPageRequest(
            page = MainPagerConfig.coercePage(page),
            section = section,
            token = requestToken.incrementAndGet(),
        )
        _pageRequest.value = request
        savedStateHandle[PAGE_REQUEST_KEY] = request
    }

    fun consumePageRequest(token: Long) {
        if (_pageRequest.value?.token == token) {
            _pageRequest.value = null
            savedStateHandle[PAGE_REQUEST_KEY] = null
        }
    }

    /**
     * Keeps the cached launcher wallpaper up to date while the option is enabled. The copy
     * only runs when the system wallpaper file changed, so this is cheap on every resume.
     */
    fun refreshSystemWallpaper() {
        if (!settingRepo.useSystemWallpaper) return
        viewModelScope.launch {
            val result = ImageStorage.captureSystemWallpaper(ksuApp, force = false)
            systemWallpaperCacheValidated = result.path != null
            if (result.changed) {
                settingRepo.customBackgroundUpdatedAt = System.currentTimeMillis()
                // A manually picked key color wins over the background, see SettingsViewModel.
                if (settingRepo.extractColorFromBackground && settingRepo.keyColor == 0 && result.path != null) {
                    settingRepo.keyColor = ImageStorage.extractSeedColor(File(result.path), settingRepo.keyColor)
                }
            }
            if (result.path == null) {
                settingRepo.useSystemWallpaper = false
            }
            _uiState.value = withContext(Dispatchers.IO) { readUiState() }
        }
    }

    /**
     * Applies the light or dark half of an active adaptive theme when the system mode changes.
     * The marker in AdaptiveThemeStore keeps this a no-op while the applied half is current.
     */
    fun syncAdaptiveTheme(dark: Boolean) {
        viewModelScope.launch {
            if (AdaptiveThemeStore.sync(settingRepo, dark)) {
                _uiState.value = withContext(Dispatchers.IO) { readUiState() }
            }
        }
    }

    private fun readUiState(): MainActivityUiState {
        val useSystemWallpaper = settingRepo.useSystemWallpaper
        val systemWallpaperPath = ImageStorage.systemWallpaperFile(ksuApp)
            .takeIf { it.isFile }?.absolutePath.orEmpty()
        val staticBackgroundPath = settingRepo.customBackgroundUri
            .takeIf { it.isNotEmpty() && File(it).isFile }
        // 文件被清理或换机后，偏好里可能还留着失效路径。继续把它当背景会让顶栏透明、
        // 内容从顶栏下面穿过去，但实际没有任何图片可画；这里直接清掉并按无背景处理。
        if (settingRepo.customBackgroundUri.isNotEmpty() && staticBackgroundPath == null) {
            settingRepo.customBackgroundUri = ""
            settingRepo.customBackgroundUpdatedAt = 0L
        }
        return MainActivityUiState(
            appSettings = ThemeController.getAppSettings(),
            pageScale = settingRepo.pageScale,
            enableBlur = settingRepo.enableBlur,
            enableProgressiveBlur = settingRepo.enableProgressiveBlur,
            enableFloatingBottomBar = settingRepo.enableFloatingBottomBar,
            enableFloatingBottomBarBlur = settingRepo.enableFloatingBottomBarBlur,
            topBarStyle = settingRepo.topBarStyle,
            topBarPillFade = settingRepo.topBarPillFade,
            enableNavigationBadge = settingRepo.enableNavigationBadge,
            enableSwipeDismiss = settingRepo.enableSwipeDismiss,
            navTransitionStyle = settingRepo.navTransitionStyle,
            enableOneShotTransition = settingRepo.enableOneShotTransition,
            pagerInterceptionMode = settingRepo.pagerInterceptionMode,
            moduleDescriptionMaxLines = settingRepo.moduleDescriptionMaxLines,
            // The rest of the app only needs the effective background source.
            customBackgroundUri = if (
                useSystemWallpaper && systemWallpaperCacheValidated && systemWallpaperPath.isNotEmpty()
            ) {
                systemWallpaperPath
            } else {
                staticBackgroundPath.orEmpty()
            },
            customBackgroundUpdatedAt = settingRepo.customBackgroundUpdatedAt,
            dynamicWallpaperPath = ImageStorage.dynamicWallpaperFile(ksuApp)?.absolutePath.orEmpty(),
            dynamicWallpaperUpdatedAt = settingRepo.dynamicWallpaperUpdatedAt,
            dynamicWallpaperMuted = settingRepo.dynamicWallpaperMuted,
            dynamicWallpaperFit = settingRepo.dynamicWallpaperFit,
            dynamicWallpaperZoom = settingRepo.dynamicWallpaperZoom,
            dynamicWallpaperOffsetX = settingRepo.dynamicWallpaperOffsetX,
            dynamicWallpaperOffsetY = settingRepo.dynamicWallpaperOffsetY,
            dynamicWallpaperFps = settingRepo.dynamicWallpaperFps,
            dynamicWallpaperSpeed = settingRepo.dynamicWallpaperSpeed,
            cardBackgroundAlphaPercent = settingRepo.cardBackgroundAlphaPercent,
            customBackgroundBlurPercent = settingRepo.customBackgroundBlurPercent,
            customBackgroundScrimPercent = settingRepo.customBackgroundScrimPercent,
            // While the settings screen is scoring a background seed it parks the previous color
            // here, so the palette can stay put instead of re-deriving an intermediate one.
            keyColorOverride = prefs.getInt(KEY_COLOR_PENDING, NO_PENDING_SEED)
                .takeIf { it != NO_PENDING_SEED },
            uiMode = UiMode.fromValue(settingRepo.uiMode),
            customTexts = settingRepo.customTexts,
        )
    }

    companion object {
        const val SETTINGS_PREFS = "settings"

        
        const val KEY_COLOR_PENDING = "key_color_pending"

        private const val NO_PENDING_SEED = Int.MIN_VALUE

        private val observedKeys = setOf(
            "color_mode",
            "miuix_monet",
            "key_color",
            "color_style",
            "color_spec",
            "page_scale",
            "module_description_max_lines",
            "enable_blur",
            "enable_progressive_blur",
            "enable_floating_bottom_bar",
            "enable_floating_bottom_bar_blur",
            "top_bar_style",
            "top_bar_pill_fade",
            "enable_navigation_badge",
            "enable_swipe_dismiss",
            "nav_transition_style",
            "enable_one_shot_transition",
            "pager_interception_mode",
            "custom_bg_uri",
            "custom_bg_updated_at",
            "dynamic_wallpaper_path",
            "dynamic_wallpaper_updated_at",
            "dynamic_wallpaper_muted",
            "dynamic_wallpaper_fit",
            "dynamic_wallpaper_zoom",
            "dynamic_wallpaper_offset_x",
            "dynamic_wallpaper_offset_y",
            "dynamic_wallpaper_fps",
            "dynamic_wallpaper_speed",
            "use_system_wallpaper",
            "card_bg_alpha_percent",
            "custom_bg_blur_percent",
            "custom_bg_scrim_percent",
            KEY_COLOR_PENDING,
            "ui_mode",
            "custom_texts",
            KEY_CUSTOM_APPEARANCE,
            // 注意：这里只放真正会改变 MainActivityUiState 的 key。
            // adaptive_theme / adaptive_applied_mode / home_card_* / hide_home_card_* 不在
            // MainActivityUiState 里，写它们时不需要重读整份状态（也避免主线程白跑文件校验）。
            // use_system_wallpaper 需要保留：上面有专门的分支处理缓存失效与刷新。
        )
    }
}

@Parcelize
data class MainPageRequest(
    val page: Int,
    val section: String,
    val token: Long,
) : Parcelable

private const val SELECTED_MAIN_PAGE_KEY = "selected_main_page"
private const val PAGE_REQUEST_KEY = "main_page_request"

private class MainPageState(
    private val savedStateHandle: SavedStateHandle,
) {
    val selectedPage: StateFlow<Int> = savedStateHandle.getStateFlow(SELECTED_MAIN_PAGE_KEY, 0)

    fun updateSelectedPage(page: Int) {
        savedStateHandle[SELECTED_MAIN_PAGE_KEY] = MainPagerConfig.coercePage(page)
    }
}

object MainPagerConfig {
    const val PAGE_COUNT = 4
    const val LAST_PAGE_INDEX = PAGE_COUNT - 1

    fun coercePage(page: Int): Int = page.coerceIn(0, LAST_PAGE_INDEX)
}
