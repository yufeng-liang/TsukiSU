@file:Suppress("SpellCheckingInspection")

package com.sukisu.ultra.data.repository

import android.content.ComponentName
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.util.Log
import androidx.core.content.edit
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamiccolor.ColorSpec
import com.topjohnwu.superuser.ShellUtils
import com.sukisu.ultra.Natives
import com.sukisu.ultra.data.backup.BackupDefaults
import com.sukisu.ultra.data.backup.CredentialCipher
import com.sukisu.ultra.data.backup.KeystoreKeyProvider
import com.sukisu.ultra.data.backup.RetentionLimit
import com.sukisu.ultra.ksuApp
import com.sukisu.ultra.magica.BootCompletedReceiver
import com.sukisu.ultra.ui.UiMode
import com.sukisu.ultra.ui.screen.module.ModuleNameSort
import com.sukisu.ultra.ui.screen.modulerepo.RepoSort
import com.sukisu.ultra.ui.util.ImageStorage
import com.sukisu.ultra.ui.util.HomeCardSticker
import com.sukisu.ultra.ui.util.HomeStatusStyle
import com.sukisu.ultra.ui.util.BuiltinAppIcons
import com.sukisu.ultra.ui.util.execKsud
import com.sukisu.ultra.ui.util.getFeaturePersistValue
import com.sukisu.ultra.ui.util.getFeatureValue
import com.sukisu.ultra.ui.util.getFeatureStatus
import com.sukisu.ultra.ui.util.LocaleHelper
import java.security.SecureRandom
import kotlinx.serialization.json.Json
import kotlinx.serialization.encodeToString

private const val SETTINGS_PREFS = "settings"
private const val KEY_USE_SOFT_REBOOT = "soft_reboot"
private const val KEY_AUTO_DELETE_MODULE_ZIP = "auto_delete_module_zip"
private const val KEY_KEEP_MODULE_ZIP = "keep_module_zip"
private const val KEY_AUTO_DELETE_UPDATE_APK = "auto_delete_update_apk"
private const val KEY_UPDATE_SOURCES = "update_sources"
private const val KEY_PINNED_UPDATE_SOURCE = "pinned_update_source_id"

/** Stored pin value meaning "explicitly automatic", as opposed to "never configured". */
private const val PIN_AUTO = "auto"
internal const val KEY_CUSTOM_HOME_TITLE = "custom_home_title"
internal const val KEY_CUSTOM_TEXTS = "custom_texts"
internal const val KEY_HOME_CARD_IMAGE_PATH = "home_card_image_path"
internal const val KEY_DYNAMIC_WALLPAPER_FPS = "dynamic_wallpaper_fps"
internal const val KEY_DYNAMIC_WALLPAPER_SPEED = "dynamic_wallpaper_speed"
internal const val KEY_DYNAMIC_HOME_CARD_PATH = "dynamic_home_card_path"
internal const val KEY_DYNAMIC_HOME_CARD_UPDATED_AT = "dynamic_home_card_updated_at"
internal const val KEY_DYNAMIC_HOME_CARD_FIT = "dynamic_home_card_fit"
internal const val KEY_DYNAMIC_HOME_CARD_ZOOM = "dynamic_home_card_zoom"
internal const val KEY_DYNAMIC_HOME_CARD_OFFSET_X = "dynamic_home_card_offset_x"
internal const val KEY_DYNAMIC_HOME_CARD_OFFSET_Y = "dynamic_home_card_offset_y"
internal const val KEY_HIDE_HOME_CARD_STATUS_TEXT = "hide_home_card_status_text"
internal const val KEY_HIDE_HOME_CARD_DECORATION = "hide_home_card_decoration"
internal const val KEY_HOME_CARD_STICKERS = "home_card_stickers"
internal const val KEY_BOTTOM_BAR_ICONS = "bottom_bar_icons"
internal const val KEY_HOME_LAYOUT = "home_layout"
internal const val KEY_HOME_STATUS_ALIGNMENT = "home_status_alignment"
internal const val KEY_HOME_STATUS_SCALE = "home_status_scale"
internal const val KEY_HOME_PILL_SCALE = "home_pill_scale"
internal const val KEY_HOME_STATUS_WIDTH_FRACTION = "home_status_width_fraction"
internal const val KEY_HOME_CARD_IMAGE_STYLE = "home_card_image_style"
internal const val KEY_SHOW_HOME_CARD_IMAGE_WITHOUT_BACKGROUND = "home_card_image_without_background"
internal const val KEY_ADAPTIVE_THEME = "adaptive_theme"
internal const val KEY_ADAPTIVE_APPLIED_MODE = "adaptive_applied_mode"
internal const val KEY_ADAPTIVE_DRAFT = "adaptive_theme_draft"
internal const val KEY_CUSTOM_APPEARANCE = "custom_appearance_json"

/** Prefer soft reboot: always in jailbreak mode, or when the setting is enabled. */
fun isSoftRebootPreferred(): Boolean =
    Natives.isLateLoadMode || ksuApp.getSharedPreferences(SETTINGS_PREFS, Context.MODE_PRIVATE)
        .getBoolean(KEY_USE_SOFT_REBOOT, false)

/**
 * 投稿开关的存储约定。
 *
 * 这两条是纯数据，单独放出来是为了让单测能在 JVM 上直接锁住（[SettingsRepositoryImpl]
 * 要 Android 的 SharedPreferences 才能跑）：key 一旦改名，老用户的选择会静默回到默认值；
 * 默认值一旦翻面，没表过态的用户会在一次升级里集体失去或得到投稿入口。
 */
object ModuleContributionPrefs {
    const val KEY = "module_contribution_enabled"

    /**
     * 投稿功能的总体闸门：为 true 时模块页入口、安装后提示、设置页开关一起隐藏，
     * 开关无论存成什么都不生效。2026-10-25 起放开（真机 Turnstile、v2 口令三处对齐、
     * 一次真实投稿均已验证通过）；再出问题改回 true 即可整体下线，存储约定保持不动。
     */
    const val SUSPENDED = false

    /** 默认关：投稿入口只给主动打开过的人，不默认打扰所有用户。 */
    const val DEFAULT = false

    /**
     * 默认值翻面那版发布的 UTC 时间。首次运行新版时查 [android.content.pm.PackageInfo.firstInstallTime]：
     * 在这之前装过 App 的是存量用户，保留默认开；之后才装的按新默认关。
     * 存量用户的结论会立刻落盘成 key，之后每次都直接读 key，迁移只发生一次。
     */
    const val UPGRADE_CUTOFF_MILLIS = 1791763200000L  // 2026-10-12T00:00:00Z

    /** prefs 里已有 key：用户的显式选择永远赢。 */
    fun resolve(contains: Boolean, stored: Boolean = DEFAULT): Boolean =
        if (contains) stored else DEFAULT

    /**
     * prefs 里没有 key 时的迁移判定（纯函数，单测锁住）。
     * firstInstallTime 为 0（查询失败）按存量处理、fail-open 保留入口——新装一定查得到，
     * 查不到的几乎只能是装了很久的设备；宁多显示一个入口，不静音真实用户。
     */
    fun resolveUpgrade(firstInstallTime: Long, cutoff: Long = UPGRADE_CUTOFF_MILLIS): Boolean =
        firstInstallTime < cutoff
}

/**
 * 模块仓库页免责说明的存储约定。
 *
 * 和 [ModuleContributionPrefs] 一样把 key 与默认值单独放出来，好让单测在 JVM 上锁住：
 * 判据只有一句"没勾过就弹"，但它决定了每次进入模块仓库页要不要打断用户，改错一次就是
 * 全体用户每次都被弹（或反过来，该弹的再没人看见）。
 */
object ModuleRepoDisclaimerPrefs {
    const val KEY = "module_repo_disclaimer_accepted"

    /** 默认没接受：免责说明至少要完整出现过一次。 */
    const val DEFAULT = false

    /** 只有明确勾选"不再提示"才不再弹；其余情况（含从未打开过）一律每次进入都弹。 */
    fun shouldShow(accepted: Boolean = DEFAULT): Boolean = !accepted
}

/** Delete module ZIPs downloaded by the manager once they have been installed successfully. */
fun isAutoDeleteModuleZipEnabled(): Boolean =
    ksuApp.getSharedPreferences(SETTINGS_PREFS, Context.MODE_PRIVATE)
        .getBoolean(KEY_AUTO_DELETE_MODULE_ZIP, false)

/**
 * 装完模块是否把原始 zip 留一份（见 [com.sukisu.ultra.data.modulezip.ModuleZipArchive]）。
 *
 * 默认 true：这个开关存在的意义就是省掉「去文件管理器里翻包」，默认关掉等于没做。
 * 与 [isAutoDeleteModuleZipEnabled] 是两件事：那个删的是用户自己挑的源文件，
 * 这个留的是 app 私有目录里的一份副本，两者互不影响。
 */
fun isKeepModuleZipEnabled(): Boolean =
    ksuApp.getSharedPreferences(SETTINGS_PREFS, Context.MODE_PRIVATE)
        .getBoolean(KEY_KEEP_MODULE_ZIP, true)

class SettingsRepositoryImpl internal constructor(
    private val prefsProvider: () -> SharedPreferences,
    private val themeAccessPrefsProvider: () -> SharedPreferences,
    private val themeTokenEncryptor: (String) -> String?,
    private val themeTokenDecryptor: (String) -> String?,
) : SettingsRepository {

    constructor() : this(
        prefsProvider = { ksuApp.getSharedPreferences(SETTINGS_PREFS, Context.MODE_PRIVATE) },
        themeAccessPrefsProvider = { ksuApp.getSharedPreferences("theme_device_access", Context.MODE_PRIVATE) },
        themeTokenEncryptor = { plain ->
            runCatching {
                CredentialCipher.encrypt(KeystoreKeyProvider.key(THEME_TOKEN_KEY_ALIAS), plain)
            }.getOrNull()
        },
        themeTokenDecryptor = { envelope ->
            runCatching {
                CredentialCipher.decrypt(KeystoreKeyProvider.key(THEME_TOKEN_KEY_ALIAS), envelope)
            }.getOrNull()
        },
    )

    private companion object {
        private const val INTENT_TOKEN_KEY = "intent_token"
        private const val THEME_TOKEN_KEY = "theme_store_token"
        /** 主题商店令牌的 Keystore 别名，与 WebDAV / 账号令牌各自独立，互不连坐。 */
        private const val THEME_TOKEN_KEY_ALIAS = "tsukisu_theme_token"
        private const val ENVELOPE_PREFIX = "v1:"
        private val secureRandom = SecureRandom()
    }

    private val prefs by lazy { prefsProvider() }

    // Imported credentials may contain refresh secrets. Keep their original
    // settings alongside generated credentials, outside Android backup/transfer.
    private val themeAccessPrefs by lazy { themeAccessPrefsProvider() }

    private fun themeAccessSetting(key: String): String? = synchronized(themeAccessPrefs) {
        if (prefs.contains(key)) {
            if (!themeAccessPrefs.contains(key)) {
                val original = prefs.getString(key, null)
                // 非阻塞写入：apply() 先更内存、磁盘异步落盘；异常（少见）记日志可见，不再用同步 commit 卡线程。
                runCatching { themeAccessPrefs.edit().putString(key, original).apply() }
                    .onFailure { Log.w("Settings", "failed to migrate access setting $key", it) }
            }
            runCatching { prefs.edit().remove(key).apply() }
                .onFailure { Log.w("Settings", "failed to remove plaintext access setting $key", it) }
        }
        themeAccessPrefs.getString(key, null)
    }

    private fun saveThemeAccessSetting(key: String, value: String) = synchronized(themeAccessPrefs) {
        runCatching { themeAccessPrefs.edit().putString(key, value).apply() }
            .onFailure { Log.w("Settings", "failed to save access setting $key", it) }
        if (prefs.contains(key)) {
            runCatching { prefs.edit().remove(key).apply() }
                .onFailure { Log.w("Settings", "failed to remove plaintext access setting $key", it) }
        }
    }

    /**
     * 读主题商店令牌：信封走 Keystore 解密；读到升级前的旧版明文时先用它（不逼用户重登），
     * 并在成功后 best-effort 迁移成密文。解密失败按空串处理（失败关闭），不把裸令牌带出来。
     */
    private fun readThemeToken(): String {
        val raw = themeAccessPrefs.getString(THEME_TOKEN_KEY, null)
            ?: prefs.getString(THEME_TOKEN_KEY, null)
            ?: return ""
        if (!raw.startsWith(ENVELOPE_PREFIX)) {
            migratePlaintextThemeToken(raw)
            return raw
        }
        return themeTokenDecryptor(raw) ?: ""
    }

    /** 旧明文一次性迁移成密文；Keystore 不可用时保留明文，等下次恢复再迁，不在这里崩。 */
    private fun migratePlaintextThemeToken(plain: String) {
        val envelope = themeTokenEncryptor(plain) ?: return
        themeAccessPrefs.edit { putString(THEME_TOKEN_KEY, envelope) }
        removeLegacyPlaintextThemeToken()
    }

    private fun removeLegacyPlaintextThemeToken() {
        try {
            prefs.edit { remove(THEME_TOKEN_KEY) }
        } catch (_: Throwable) {
            // 旧明文清理失败不影响主流程；读路径下次会重试迁移/清理。
        }
    }

    /**
     * 写令牌：有 Keystore 就落密文；加密失败（系统密钥库不可用）失败关闭——撤掉旧令牌、
     * 绝不写明文，读回即为空，与"没配令牌"一致。空值直接清掉令牌。
     */
    private fun saveThemeToken(value: String) {
        if (value.isBlank()) {
            themeAccessPrefs.edit { remove(THEME_TOKEN_KEY) }
            removeLegacyPlaintextThemeToken()
            return
        }
        val envelope = themeTokenEncryptor(value)
        themeAccessPrefs.edit {
            if (envelope == null) remove(THEME_TOKEN_KEY) else putString(THEME_TOKEN_KEY, envelope)
        }
        removeLegacyPlaintextThemeToken()
    }

    override var customBackgroundUri: String
        get() = prefs.getString("custom_bg_uri", "") ?: ""
        set(value) = prefs.edit { putString("custom_bg_uri", value) }

    override var customBackgroundUpdatedAt: Long
        get() = prefs.getLong("custom_bg_updated_at", 0L)
        set(value) = prefs.edit { putLong("custom_bg_updated_at", value) }

    override var dynamicWallpaperPath: String
        get() = prefs.getString("dynamic_wallpaper_path", "") ?: ""
        set(value) = prefs.edit { putString("dynamic_wallpaper_path", value) }

    override var dynamicWallpaperUpdatedAt: Long
        get() = prefs.getLong("dynamic_wallpaper_updated_at", 0L)
        set(value) = prefs.edit { putLong("dynamic_wallpaper_updated_at", value) }

    override var dynamicWallpaperMuted: Boolean
        get() = prefs.getBoolean("dynamic_wallpaper_muted", true)
        set(value) = prefs.edit { putBoolean("dynamic_wallpaper_muted", value) }

    override var dynamicWallpaperFit: Int
        get() = prefs.getInt("dynamic_wallpaper_fit", 1)
        set(value) = prefs.edit { putInt("dynamic_wallpaper_fit", value) }

    override var dynamicWallpaperZoom: Float
        get() = prefs.getFloat("dynamic_wallpaper_zoom", 1f)
        set(value) = prefs.edit { putFloat("dynamic_wallpaper_zoom", value) }

    override var dynamicWallpaperOffsetX: Float
        get() = prefs.getFloat("dynamic_wallpaper_offset_x", 0f)
        set(value) = prefs.edit { putFloat("dynamic_wallpaper_offset_x", value) }

    override var dynamicWallpaperOffsetY: Float
        get() = prefs.getFloat("dynamic_wallpaper_offset_y", 0f)
        set(value) = prefs.edit { putFloat("dynamic_wallpaper_offset_y", value) }

    override var dynamicWallpaperFps: Int
        get() = prefs.getInt("dynamic_wallpaper_fps", 0)
        set(value) = prefs.edit { putInt("dynamic_wallpaper_fps", value) }

    override var dynamicWallpaperSpeed: Float
        get() = prefs.getFloat("dynamic_wallpaper_speed", 1f)
        set(value) = prefs.edit { putFloat("dynamic_wallpaper_speed", value) }

    override var dynamicHomeCardPath: String
        get() = prefs.getString(KEY_DYNAMIC_HOME_CARD_PATH, "") ?: ""
        set(value) = prefs.edit { putString(KEY_DYNAMIC_HOME_CARD_PATH, value) }

    override var dynamicHomeCardUpdatedAt: Long
        get() = prefs.getLong(KEY_DYNAMIC_HOME_CARD_UPDATED_AT, 0L)
        set(value) = prefs.edit { putLong(KEY_DYNAMIC_HOME_CARD_UPDATED_AT, value) }

    override var dynamicHomeCardFit: Int
        get() = prefs.getInt("dynamic_home_card_fit", 1)
        set(value) = prefs.edit { putInt("dynamic_home_card_fit", value) }

    override var dynamicHomeCardZoom: Float
        get() = prefs.getFloat("dynamic_home_card_zoom", 1f)
        set(value) = prefs.edit { putFloat("dynamic_home_card_zoom", value) }

    override var dynamicHomeCardOffsetX: Float
        get() = prefs.getFloat("dynamic_home_card_offset_x", 0f)
        set(value) = prefs.edit { putFloat("dynamic_home_card_offset_x", value) }

    override var dynamicHomeCardOffsetY: Float
        get() = prefs.getFloat("dynamic_home_card_offset_y", 0f)
        set(value) = prefs.edit { putFloat("dynamic_home_card_offset_y", value) }

    override var useSystemWallpaper: Boolean
        get() = prefs.getBoolean("use_system_wallpaper", false)
        set(value) = prefs.edit { putBoolean("use_system_wallpaper", value) }

    override var extractColorFromBackground: Boolean
        get() = prefs.getBoolean("extract_color_from_background", false)
        set(value) = prefs.edit { putBoolean("extract_color_from_background", value) }

    override var cardBackgroundAlphaPercent: Int
        get() = prefs.getInt("card_bg_alpha_percent", 60)
        set(value) = prefs.edit { putInt("card_bg_alpha_percent", value) }

    override var customBackgroundBlurPercent: Int
        get() = prefs.getInt(
            "custom_bg_blur_percent",
            ImageStorage.defaultBackgroundBlurPercent(ksuApp),
        )
        set(value) = prefs.edit {
            putInt(
                "custom_bg_blur_percent",
                value.coerceIn(ImageStorage.BACKGROUND_BLUR_PERCENT_MIN, ImageStorage.BACKGROUND_BLUR_PERCENT_MAX),
            )
        }

    override var customBackgroundScrimPercent: Int
        get() = prefs.getInt("custom_bg_scrim_percent", ImageStorage.DEFAULT_BACKGROUND_SCRIM)
        set(value) = prefs.edit {
            putInt(
                "custom_bg_scrim_percent",
                value.coerceIn(ImageStorage.BACKGROUND_SCRIM_MIN, ImageStorage.BACKGROUND_SCRIM_MAX),
            )
        }

    override var backgroundAppearanceExpanded: Boolean
        get() = prefs.getBoolean("background_appearance_expanded", true)
        set(value) = prefs.edit { putBoolean("background_appearance_expanded", value) }

    override var backgroundSectionExpanded: Boolean
        get() = prefs.getBoolean("background_section_expanded", true)
        set(value) = prefs.edit { putBoolean("background_section_expanded", value) }

    override var themePackageSectionExpanded: Boolean
        get() = prefs.getBoolean("theme_package_section_expanded", true)
        set(value) = prefs.edit { putBoolean("theme_package_section_expanded", value) }

    override var appearanceSectionExpanded: Boolean
        get() = prefs.getBoolean("appearance_section_expanded", true)
        set(value) = prefs.edit { putBoolean("appearance_section_expanded", value) }

    override var homeCardSectionExpanded: Boolean
        get() = prefs.getBoolean("home_card_section_expanded", true)
        set(value) = prefs.edit { putBoolean("home_card_section_expanded", value) }

    override var colorsSectionExpanded: Boolean
        get() = prefs.getBoolean("colors_section_expanded", true)
        set(value) = prefs.edit { putBoolean("colors_section_expanded", value) }

    override var bottomBarSectionExpanded: Boolean
        get() = prefs.getBoolean("bottom_bar_section_expanded", true)
        set(value) = prefs.edit { putBoolean("bottom_bar_section_expanded", value) }

    override var topBarSectionExpanded: Boolean
        get() = prefs.getBoolean("top_bar_section_expanded", true)
        set(value) = prefs.edit { putBoolean("top_bar_section_expanded", value) }

    override var interactionSectionExpanded: Boolean
        get() = prefs.getBoolean("interaction_section_expanded", true)
        set(value) = prefs.edit { putBoolean("interaction_section_expanded", value) }

    override var detailsSectionExpanded: Boolean
        get() = prefs.getBoolean("details_section_expanded", true)
        set(value) = prefs.edit { putBoolean("details_section_expanded", value) }

    override var customHomeTitle: String
        get() = prefs.getString(KEY_CUSTOM_HOME_TITLE, "") ?: ""
        set(value) = prefs.edit { putString(KEY_CUSTOM_HOME_TITLE, value.trim()) }

    override var customTexts: Map<String, String>
        get() {
            val jsonStr = prefs.getString(KEY_CUSTOM_TEXTS, null) ?: return emptyMap()
            return runCatching {
                Json.decodeFromString<Map<String, String>>(jsonStr)
            }.getOrDefault(emptyMap())
        }
        set(value) {
            val filtered = value.filterValues { it.isNotBlank() }
            val jsonStr = Json.encodeToString(filtered)
            prefs.edit { putString(KEY_CUSTOM_TEXTS, jsonStr) }
        }

    override var themeStoreBaseUrl: String
        get() = prefs.getString("theme_store_base_url", "") ?: ""
        set(value) = prefs.edit { putString("theme_store_base_url", value.trim()) }

    override var themeStoreToken: String
        get() = readThemeToken()
        set(value) = saveThemeToken(value.trim())

    override var themeStoreAuthorId: String
        get() = prefs.getString("theme_store_author_id", "") ?: ""
        set(value) = prefs.edit { putString("theme_store_author_id", value.trim()) }

    override var themeStoreAuthorName: String
        get() = prefs.getString("theme_store_author_name", "") ?: ""
        set(value) = prefs.edit { putString("theme_store_author_name", value.trim()) }

    override var themeStoreAdminUrl: String
        get() = prefs.getString("theme_store_admin_url", "") ?: ""
        set(value) = prefs.edit { putString("theme_store_admin_url", value.trim()) }

    override var themeStoreExtraSources: List<com.sukisu.ultra.data.model.ThemeStoreSourceConfig>
        get() {
            val raw = themeAccessSetting("theme_store_extra_sources") ?: return emptyList()
            return runCatching {
                Json.decodeFromString<List<com.sukisu.ultra.data.model.ThemeStoreSourceConfig>>(raw)
            }.getOrDefault(emptyList())
        }
        set(value) {
            saveThemeAccessSetting("theme_store_extra_sources", Json.encodeToString(value))
        }

    override var themeStoreUploadSource: String
        get() = prefs.getString("theme_store_upload_source", "") ?: ""
        set(value) = prefs.edit { putString("theme_store_upload_source", value.trim()) }

    override var themeStoreGridLayout: Boolean
        get() = prefs.getBoolean("theme_store_grid_layout", true)
        set(value) = prefs.edit { putBoolean("theme_store_grid_layout", value) }

    override var homeCardImagePath: String
        get() = prefs.getString(KEY_HOME_CARD_IMAGE_PATH, "") ?: ""
        set(value) = prefs.edit { putString(KEY_HOME_CARD_IMAGE_PATH, value) }

    override var hideHomeCardStatusText: Boolean
        get() = prefs.getBoolean(KEY_HIDE_HOME_CARD_STATUS_TEXT, false)
        set(value) = prefs.edit { putBoolean(KEY_HIDE_HOME_CARD_STATUS_TEXT, value) }

    override var hideHomeCardDecoration: Boolean
        get() = prefs.getBoolean(KEY_HIDE_HOME_CARD_DECORATION, false)
        set(value) = prefs.edit { putBoolean(KEY_HIDE_HOME_CARD_DECORATION, value) }

    override var homeLayout: String
        get() = prefs.getString(KEY_HOME_LAYOUT, "classic") ?: "classic"
        set(value) = prefs.edit { putString(KEY_HOME_LAYOUT, value) }

    override var homeStatusAlignment: String
        get() = prefs.getString(KEY_HOME_STATUS_ALIGNMENT, "start") ?: "start"
        set(value) = prefs.edit { putString(KEY_HOME_STATUS_ALIGNMENT, value) }

    override var homeStatusScale: Float
        get() = HomeStatusStyle.coerceScale(
            prefs.getFloat(KEY_HOME_STATUS_SCALE, HomeStatusStyle.SCALE_DEFAULT)
        )
        set(value) = prefs.edit { putFloat(KEY_HOME_STATUS_SCALE, HomeStatusStyle.coerceScale(value)) }

    override var homePillScale: Float
        get() = HomeStatusStyle.coercePillScale(
            prefs.getFloat(KEY_HOME_PILL_SCALE, HomeStatusStyle.PILL_SCALE_DEFAULT)
        )
        set(value) = prefs.edit {
            putFloat(KEY_HOME_PILL_SCALE, HomeStatusStyle.coercePillScale(value))
        }

    override var homeStatusWidthFraction: Float
        get() = HomeStatusStyle.coerceWidth(
            prefs.getFloat(KEY_HOME_STATUS_WIDTH_FRACTION, HomeStatusStyle.WIDTH_DEFAULT)
        )
        set(value) = prefs.edit {
            putFloat(KEY_HOME_STATUS_WIDTH_FRACTION, HomeStatusStyle.coerceWidth(value))
        }

    override var homeCardImageStyle: String
        get() = prefs.getString(KEY_HOME_CARD_IMAGE_STYLE, "banner") ?: "banner"
        set(value) = prefs.edit { putString(KEY_HOME_CARD_IMAGE_STYLE, value) }

    override var showHomeCardImageWithoutBackground: Boolean
        get() = prefs.getBoolean(KEY_SHOW_HOME_CARD_IMAGE_WITHOUT_BACKGROUND, false)
        set(value) = prefs.edit { putBoolean(KEY_SHOW_HOME_CARD_IMAGE_WITHOUT_BACKGROUND, value) }

    override var homeCardStickers: List<HomeCardSticker>
        get() {
            val jsonStr = prefs.getString(KEY_HOME_CARD_STICKERS, null) ?: return emptyList()
            return runCatching {
                Json.decodeFromString<List<HomeCardSticker>>(jsonStr)
            }.getOrDefault(emptyList()).take(HomeCardSticker.MAX_COUNT)
        }
        set(value) {
            val jsonStr = Json.encodeToString(value.take(HomeCardSticker.MAX_COUNT))
            prefs.edit { putString(KEY_HOME_CARD_STICKERS, jsonStr) }
        }

    override var bottomBarIcons: Map<String, String>
        get() {
            val jsonStr = prefs.getString(KEY_BOTTOM_BAR_ICONS, null) ?: return emptyMap()
            return runCatching {
                Json.decodeFromString<Map<String, String>>(jsonStr)
            }.getOrDefault(emptyMap()).filterValues { it.isNotBlank() }
        }
        set(value) {
            val filtered = value.filterValues { it.isNotBlank() }
            prefs.edit { putString(KEY_BOTTOM_BAR_ICONS, Json.encodeToString(filtered)) }
        }

    override var adaptiveThemeJson: String
        get() = prefs.getString(KEY_ADAPTIVE_THEME, "") ?: ""
        set(value) = prefs.edit { putString(KEY_ADAPTIVE_THEME, value) }

    override var adaptiveAppliedMode: Int
        get() = prefs.getInt(KEY_ADAPTIVE_APPLIED_MODE, -1)
        set(value) = prefs.edit { putInt(KEY_ADAPTIVE_APPLIED_MODE, value) }

    override var adaptiveDraftJson: String
        get() = prefs.getString(KEY_ADAPTIVE_DRAFT, "") ?: ""
        set(value) = prefs.edit { putString(KEY_ADAPTIVE_DRAFT, value) }

    override var customAppearanceJson: String
        get() = prefs.getString(KEY_CUSTOM_APPEARANCE, "") ?: ""
        set(value) = prefs.edit { putString(KEY_CUSTOM_APPEARANCE, value) }

    override var uiMode: String
        get() = prefs.getString("ui_mode", null) ?: initialUiMode().also { mode ->
            prefs.edit { putString("ui_mode", mode) }
        }
        set(value) = prefs.edit { putString("ui_mode", value) }

    // 新安装和升级后没选过风格的都默认 Miuix（UiMode.DEFAULT_VALUE 已改为 miuix）；
    // 老用户之前手动选过的 ui_mode 在 SharedPreferences 里已有值，不受影响。
    private fun initialUiMode(): String = UiMode.DEFAULT_VALUE

    override var appLanguage: String
        get() = LocaleHelper.getCurrentLanguage(ksuApp)
        set(value) = LocaleHelper.setLanguage(ksuApp, value)

    override var checkUpdate: Boolean
        get() = prefs.getBoolean("check_update", true)
        set(value) = prefs.edit { putBoolean("check_update", value) }

    override var checkModuleUpdate: Boolean
        get() = prefs.getBoolean("module_check_update", true)
        set(value) = prefs.edit { putBoolean("module_check_update", value) }

    override var autoDeleteModuleZip: Boolean
        get() = prefs.getBoolean(KEY_AUTO_DELETE_MODULE_ZIP, false)
        set(value) = prefs.edit { putBoolean(KEY_AUTO_DELETE_MODULE_ZIP, value) }

    override var keepModuleZip: Boolean
        get() = prefs.getBoolean(KEY_KEEP_MODULE_ZIP, true)
        set(value) = prefs.edit { putBoolean(KEY_KEEP_MODULE_ZIP, value) }

    override var autoDeleteUpdateApk: Boolean
        get() = prefs.getBoolean(KEY_AUTO_DELETE_UPDATE_APK, true)
        set(value) = prefs.edit { putBoolean(KEY_AUTO_DELETE_UPDATE_APK, value) }

    override var appIconId: String
        get() {
            val stored = prefs.getString("app_icon_id", null)
                ?: if (prefs.getBoolean("use_alt_icon", false)) {
                    BuiltinAppIcons.KERNELSU_ID
                } else {
                    BuiltinAppIcons.DEFAULT_ID
                }
            // 下架图标（TsukiSU 标志 / 线稿）残留在偏好里时回落到默认图标
            return if (BuiltinAppIcons.all.any { it.id == stored }) stored else BuiltinAppIcons.DEFAULT_ID
        }
        // Commit synchronously: changing components can restart the process before an async write lands.
        set(value) = prefs.edit(commit = true) {
            putString("app_icon_id", value)
            // Keep the legacy flag in sync so downgrading still restores the KernelSU icon.
            putBoolean("use_alt_icon", value == BuiltinAppIcons.KERNELSU_ID)
        }

    override var appIconDynamicColor: Boolean
        get() = prefs.getBoolean("app_icon_dynamic_color", false)
        // 这个开关本身不切换组件、不会触发进程重启，走非阻塞 apply 即可；内存值同步更新，
        // 紧接着的图标读取能拿到新值。
        set(value) = prefs.edit { putBoolean("app_icon_dynamic_color", value) }

    override var themeMode: Int
        get() = prefs.getInt("color_mode", 0)
        set(value) = prefs.edit { putInt("color_mode", value) }

    override var miuixMonet: Boolean
        get() = prefs.getBoolean("miuix_monet", false)
        set(value) = prefs.edit { putBoolean("miuix_monet", value) }

    override var keyColor: Int
        get() = prefs.getInt("key_color", 0)
        set(value) = prefs.edit { putInt("key_color", value) }

    override var colorStyle: String
        get() = prefs.getString("color_style", PaletteStyle.TonalSpot.name) ?: PaletteStyle.TonalSpot.name
        set(value) = prefs.edit { putString("color_style", value) }

    override var colorSpec: String
        get() = prefs.getString("color_spec", ColorSpec.SpecVersion.SPEC_2025.name) ?: ColorSpec.SpecVersion.SPEC_2025.name
        set(value) = prefs.edit { putString("color_spec", value) }

    override var enablePredictiveBack: Boolean
        // 默认开启：现在的页面都走 Navigation 3 + 预测性返回，关掉反而拿不到系统边缘手势的预览。
        get() = prefs.getBoolean("enable_predictive_back", true)
        set(value) = prefs.edit { putBoolean("enable_predictive_back", value) }

    // 默认关闭：横滑返回会和列表里的横滑操作抢手势，用户没主动开就不该接管。
    override var enableSwipeDismiss: Boolean
        get() = prefs.getBoolean("enable_swipe_dismiss", false)
        set(value) = prefs.edit { putBoolean("enable_swipe_dismiss", value) }

    // 一镜到底已并入转场风格（ONE_SHOT），首次读取时执行一次性迁移；
    // 旧 key/旧默认值见 NavTransitionPrefs。默认一镜到底，与旧版「AOSP + 一镜到底默认开」一致。
    override var navTransitionStyle: Int
        get() {
            ensureNavTransitionStyleMigrated()
            return NavTransitionPrefs.normalize(
                prefs.getInt(NavTransitionPrefs.KEY_STYLE, NavTransitionPrefs.DEFAULT_STYLE),
            )
        }
        set(value) = synchronized(prefs) {
            // 与一次性迁移共用 prefs 监视器：避免迁移 commit 与用户刚改的选择交错时互相覆盖。
            prefs.edit {
                putInt(NavTransitionPrefs.KEY_STYLE, NavTransitionPrefs.normalize(value))
                putBoolean(NavTransitionPrefs.KEY_MIGRATED, true)
                remove(NavTransitionPrefs.KEY_LEGACY_ONE_SHOT)
            }
        }

    private fun ensureNavTransitionStyleMigrated() {
        if (prefs.getBoolean(NavTransitionPrefs.KEY_MIGRATED, false)) return
        // 锁在 SharedPreferences 对象上而不是 this：SettingsRepositoryImpl 在项目里有多处实例，
        // 锁 this 只能防同一实例重入；锁 prefs 才能让多实例共享同一份迁移临界区。
        synchronized(prefs) {
            if (prefs.getBoolean(NavTransitionPrefs.KEY_MIGRATED, false)) return
            val storedStyle = if (prefs.contains(NavTransitionPrefs.KEY_STYLE)) {
                prefs.getInt(NavTransitionPrefs.KEY_STYLE, NavTransitionPrefs.LEGACY_DEFAULT_STYLE)
            } else {
                null
            }
            val legacyOneShot = if (prefs.contains(NavTransitionPrefs.KEY_LEGACY_ONE_SHOT)) {
                prefs.getBoolean(
                    NavTransitionPrefs.KEY_LEGACY_ONE_SHOT,
                    NavTransitionPrefs.LEGACY_DEFAULT_ONE_SHOT,
                )
            } else {
                null
            }
            val migratedStyle = NavTransitionPrefs.resolve(
                storedStyle = storedStyle,
                legacyOneShot = legacyOneShot,
                alreadyMigrated = false,
            )
            // 迁移结果必须同步落盘：旧开关/旧风格只允许被改写一次；异步 apply 在进程被立刻
            // 杀掉时可能重跑迁移，把用户在此期间刚选的新风格又折回旧默认。
            // 注意：commit 失败时不要回滚内存里的 marker/旧 key——只回滚 marker 会让下一次
            // 读取按“旧开关缺失=默认开”重新解析，可能把用户明确保留的 MIUIX 误折成 ONE_SHOT。
            // 保持内存已迁移状态直到进程结束，冷启动再从磁盘旧值重跑一次迁移是安全的。
            val committed = prefs.edit().apply {
                putInt(NavTransitionPrefs.KEY_STYLE, migratedStyle)
                putBoolean(NavTransitionPrefs.KEY_MIGRATED, true)
                remove(NavTransitionPrefs.KEY_LEGACY_ONE_SHOT)
            }.commit()
            if (!committed) {
                Log.w("Settings", "failed to persist nav transition migration; will retry on next cold start")
            }
        }
    }

    override var pagerInterceptionMode: Int
        get() = prefs.getInt("pager_interception_mode", 1)
        set(value) = prefs.edit { putInt("pager_interception_mode", value.coerceIn(0, 2)) }

    override var enableBlur: Boolean
        // 默认开启：顶栏/底栏模糊是这套 UI 的默认观感；用户显式关过仍保留 false。
        get() = prefs.getBoolean("enable_blur", true)
        set(value) = prefs.edit { putBoolean("enable_blur", value) }

    override var smoothCorners: Boolean
        // 默认开启：平滑圆角是 Miuix rc07 的默认观感；用户显式关过仍保留 false。
        get() = prefs.getBoolean("smooth_corners", true)
        set(value) = prefs.edit { putBoolean("smooth_corners", value) }

    override var enableProgressiveBlur: Boolean
        // 默认开启：顶栏/底栏的渐进模糊是这套 UI 的默认观感。
        get() = prefs.getBoolean("enable_progressive_blur", true)
        set(value) = prefs.edit { putBoolean("enable_progressive_blur", value) }

    override var enableFloatingBottomBar: Boolean
        // 默认开启：与 MIUIX 的悬浮玻璃底栏保持一致；用户显式关过仍保留 false。
        get() = prefs.getBoolean("enable_floating_bottom_bar", true)
        set(value) = prefs.edit { putBoolean("enable_floating_bottom_bar", value) }

    override var enableFloatingBottomBarBlur: Boolean
        get() = prefs.getBoolean("enable_floating_bottom_bar_blur", false)
        set(value) = prefs.edit { putBoolean("enable_floating_bottom_bar_blur", value) }

    override var topBarStyle: Int
        get() = prefs.getInt("top_bar_style", 2).coerceIn(0, 2)
        set(value) = prefs.edit { putInt("top_bar_style", value.coerceIn(0, 2)) }

    override var topBarPillFade: Boolean
        get() = prefs.getBoolean("top_bar_pill_fade", true)
        set(value) = prefs.edit { putBoolean("top_bar_pill_fade", value) }

    override var enableNavigationBadge: Boolean
        get() = prefs.getBoolean("enable_navigation_badge", true)
        set(value) = prefs.edit { putBoolean("enable_navigation_badge", value) }

    override var navigationRailExpanded: Boolean
        get() = prefs.getBoolean("nav_rail_expanded", false)
        set(value) = prefs.edit { putBoolean("nav_rail_expanded", value) }

    override var pageScale: Float
        get() = prefs.getFloat("page_scale", 1.0f)
        set(value) = prefs.edit { putFloat("page_scale", value) }

    override var moduleDescriptionMaxLines: Int
        get() = prefs.getInt("module_description_max_lines", 4)
        set(value) = prefs.edit { putInt("module_description_max_lines", value) }

    override var enableWebDebugging: Boolean
        get() = prefs.getBoolean("enable_web_debugging", false)
        set(value) = prefs.edit { putBoolean("enable_web_debugging", value) }

    override var moduleSortEnabledFirst: Boolean
        get() = prefs.getBoolean("module_sort_enabled_first", false)
        set(value) = prefs.edit { putBoolean("module_sort_enabled_first", value) }

    override var moduleSortActionFirst: Boolean
        get() = prefs.getBoolean("module_sort_action_first", false)
        set(value) = prefs.edit { putBoolean("module_sort_action_first", value) }

    override var moduleSortWebUiFirst: Boolean
        get() = prefs.getBoolean("module_sort_webui_first", false)
        set(value) = prefs.edit { putBoolean("module_sort_webui_first", value) }

    override var moduleSortZygiskFirst: Boolean
        get() = prefs.getBoolean("module_sort_zygisk_first", false)
        set(value) = prefs.edit { putBoolean("module_sort_zygisk_first", value) }

    override var moduleSortMetamoduleFirst: Boolean
        get() = prefs.getBoolean("module_sort_metamodule_first", false)
        set(value) = prefs.edit { putBoolean("module_sort_metamodule_first", value) }

    override var moduleSortNameOrder: String
        get() = ModuleNameSort.fromStored(prefs.getString("module_sort_name_order", null)).name
        set(value) = prefs.edit { putString("module_sort_name_order", value) }

    override var moduleSortManual: Boolean
        get() = prefs.getBoolean("module_sort_manual", false)
        set(value) = prefs.edit { putBoolean("module_sort_manual", value) }

    override var moduleManualOrder: String
        get() = prefs.getString("module_manual_order", "") ?: ""
        set(value) = prefs.edit { putString("module_manual_order", value) }

    override var moduleRepoSortOrder: Int
        get() = prefs.getInt("module_repo_sort_order", RepoSort.UPDATED.ordinal)
        set(value) = prefs.edit { putInt("module_repo_sort_order", value) }

    override var moduleRepoDisclaimerAccepted: Boolean
        get() = prefs.getBoolean(ModuleRepoDisclaimerPrefs.KEY, ModuleRepoDisclaimerPrefs.DEFAULT)
        set(value) = prefs.edit { putBoolean(ModuleRepoDisclaimerPrefs.KEY, value) }

    override var superuserShowSystemApps: Boolean
        get() = prefs.getBoolean("show_system_apps", false)
        set(value) = prefs.edit { putBoolean("show_system_apps", value) }

    override var superuserShowOnlyPrimaryUserApps: Boolean
        get() = prefs.getBoolean("show_only_primary_user_apps", false)
        set(value) = prefs.edit { putBoolean("show_only_primary_user_apps", value) }

    override var superuserSortOption: Int
        get() = prefs.getInt("superuser_sort_option", 0)
        set(value) = prefs.edit { putInt("superuser_sort_option", value) }

    override var suLogFilters: Set<String>?
        get() = prefs.getStringSet("sulog_filters", null)?.toSet()
        set(filters) = prefs.edit { putStringSet("sulog_filters", filters) }

    override var showFullStatus: Boolean
        get() = prefs.getBoolean("show_fingerprint", true)
        set(value) = prefs.edit { putBoolean("show_fingerprint", value) }

    override var hideHomeWarnings: Boolean
        get() = prefs.getBoolean("hide_home_warnings", false)
        set(value) = prefs.edit { putBoolean("hide_home_warnings", value) }

    override var showAiHomeCard: Boolean
        get() = prefs.getBoolean("show_ai_home_card", true)
        set(value) = prefs.edit { putBoolean("show_ai_home_card", value) }

    override var autoJailbreak: Boolean
        get() = prefs.getBoolean("auto_jailbreak", false)
        set(value) {
            runCatching {
                ksuApp.packageManager.setComponentEnabledSetting(
                    ComponentName(ksuApp, BootCompletedReceiver::class.java),
                    if (value) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP
                )
            }.onFailure {
                Log.e("Settings", "failed to change boot receiver state to $value", it)
            }
            prefs.edit {
                putBoolean("auto_jailbreak", value)
            }
        }

    override var useSoftReboot: Boolean
        get() = prefs.getBoolean(KEY_USE_SOFT_REBOOT, false)
        set(value) = prefs.edit { putBoolean(KEY_USE_SOFT_REBOOT, value) }

    override var webDavUrl: String
        get() = prefs.getString("backup_webdav_url", "") ?: ""
        set(value) = prefs.edit { putString("backup_webdav_url", value) }

    override var webDavUser: String
        get() = prefs.getString("backup_webdav_user", "") ?: ""
        set(value) = prefs.edit { putString("backup_webdav_user", value) }

    /** 落盘的是密文；解密失败（如 Keystore 密钥被系统清掉）当作空串，避免整页崩。 */
    override var webDavPassword: String
        get() = prefs.getString("backup_webdav_password", "")?.takeIf { it.isNotBlank() }
            ?.let { runCatching { CredentialCipher.decrypt(KeystoreKeyProvider.key(), it) }.getOrDefault("") } ?: ""
        set(value) {
            // 加密同样可能失败（系统密钥库不可用），而这是一次属性赋值：让它抛出去就是点"保存"
            // 直接崩，密码还只留在内存里。存不进去就当没配密码——撤掉旧密文，让读回来的值和实际
            // 能用的凭据一致，屏幕上的那句"密码没能存进去"才说得通。明文绝不落进 prefs。
            val ciphertext = runCatching { CredentialCipher.encrypt(KeystoreKeyProvider.key(), value) }.getOrNull()
            prefs.edit {
                if (value.isBlank() || ciphertext == null) remove("backup_webdav_password")
                else putString("backup_webdav_password", ciphertext)
            }
        }

    override var backupCloudEnabled: Boolean
        get() = prefs.getBoolean("backup_cloud_enabled", false)
        set(value) = prefs.edit { putBoolean("backup_cloud_enabled", value) }

    override var backupCloudProfiles: String
        get() = prefs.getString("backup_cloud_profiles", "") ?: ""
        set(value) = prefs.edit {
            if (value.isBlank()) remove("backup_cloud_profiles") else putString("backup_cloud_profiles", value)
        }

    override var backupAutoAfterInstall: Boolean
        get() = prefs.getBoolean("backup_auto_after_install", true)
        set(value) = prefs.edit { putBoolean("backup_auto_after_install", value) }

    override var backupAutoLocal: Boolean
        get() = prefs.getBoolean("backup_auto_local", true)
        set(value) = prefs.edit { putBoolean("backup_auto_local", value) }

    override var backupAutoCloud: Boolean
        get() = prefs.getBoolean("backup_auto_cloud", true)
        set(value) = prefs.edit { putBoolean("backup_auto_cloud", value) }

    override var backupRetention: Int
        get() = RetentionLimit.clampModule(prefs.getInt("backup_retention", BackupDefaults.RETENTION))
        set(value) = prefs.edit { putInt("backup_retention", RetentionLimit.clampModule(value)) }

    override var backupPartitionRetention: Int
        get() = RetentionLimit.clampPartition(
            prefs.getInt("backup_partition_retention", BackupDefaults.PARTITION_RETENTION),
        )
        set(value) = prefs.edit {
            putInt("backup_partition_retention", RetentionLimit.clampPartition(value))
        }

    override var backupPartitionCompressed: Boolean
        get() = prefs.getBoolean("backup_partition_compressed", BackupDefaults.PARTITION_COMPRESSED)
        set(value) = prefs.edit { putBoolean("backup_partition_compressed", value) }

    override var backupAutoLastRecord: String
        get() = prefs.getString("backup_auto_last_record", "") ?: ""
        set(value) = prefs.edit {
            if (value.isBlank()) remove("backup_auto_last_record") else putString("backup_auto_last_record", value)
        }

    override val intentToken: String
        get() {
        val existing = prefs.getString(INTENT_TOKEN_KEY, null)
        if (!existing.isNullOrBlank()) return existing
        val token = ByteArray(32).also(secureRandom::nextBytes)
            .joinToString(separator = "") { "%02x".format(it) }
        prefs.edit { putString(INTENT_TOKEN_KEY, token) }
        return token
    }

    override suspend fun getSuCompatStatus(): String = getFeatureStatus("su_compat")

    override suspend fun getSuCompatPersistValue(): Long? = getFeaturePersistValue("su_compat")

    override fun isSuEnabled(): Boolean = Natives.isSuEnabled()

    override fun setSuEnabled(enabled: Boolean): Boolean = Natives.setSuEnabled(enabled)

    override fun setSuCompatModePref(mode: Int) = prefs.edit { putInt("su_compat_mode", mode) }

    override fun getSuCompatModePref(): Int = prefs.getInt("su_compat_mode", 0)

    override suspend fun getKernelUmountStatus(): String = getFeatureStatus("kernel_umount")

    override fun isKernelUmountEnabled(): Boolean = Natives.isKernelUmountEnabled()

    override fun setKernelUmountEnabled(enabled: Boolean): Boolean = Natives.setKernelUmountEnabled(enabled)

    override suspend fun getSelinuxHideStatus(): String = getFeatureStatus("selinux_hide")

    override fun isSelinuxHideEnabled(): Boolean = Natives.isSelinuxHideEnabled()

    override fun setSelinuxHideEnabled(enabled: Boolean): Int = Natives.setSelinuxHideEnabled(enabled)

    override suspend fun getAvcSpoofStatus(): String = getFeatureStatus("avc_spoof")
    override fun isAvcSpoofEnabled(): Boolean = Natives.isAvcSpoofEnabled()
    override fun setAvcSpoofEnabled(enabled: Boolean): Boolean = Natives.setAvcSpoofEnabled(enabled)

    override suspend fun getMountHideStatus(): String = getFeatureStatus("mount_hide")

    override fun isMountHideEnabled(): Boolean = Natives.isMountHideEnabled()

    override fun setMountHideEnabled(enabled: Boolean): Int = Natives.setMountHideEnabled(enabled)

    override suspend fun getSulogStatus(): String = getFeatureStatus("sulog")

    override suspend fun getSulogPersistValue(): Long? = getFeaturePersistValue("sulog")

    override suspend fun getSulogValue(): Long? = getFeatureValue("sulog")

    override fun setSulogEnabled(enabled: Boolean): Boolean = execKsud("feature set sulog ${if (enabled) 1 else 0}", true)

    override suspend fun getAdbRootStatus(): String = getFeatureStatus("adb_root")

    override suspend fun getAdbRootPersistValue(): Long? = getFeaturePersistValue("adb_root")

    override suspend fun getAdbRootValue(): Long? = getFeatureValue("adb_root")

    override fun setAdbRootEnabled(enabled: Boolean): Boolean =
        if (execKsud("feature set adb_root ${if (enabled) 1 else 0}", true)) {
            ShellUtils.fastCmd("setprop ctl.restart adbd")
            true
        } else {
            false
        }

    override suspend fun getShellSuAdbOnlyStatus(): String = getFeatureStatus("shell_su_adb_only")

    override suspend fun getShellSuAdbOnlyValue(): Long? = getFeatureValue("shell_su_adb_only")

    override suspend fun getShellSuAdbOnlyPersistValue(): Long? = getFeaturePersistValue("shell_su_adb_only")

    override fun setShellSuAdbOnlyEnabled(enabled: Boolean): Boolean =
        execKsud("feature set shell_su_adb_only ${if (enabled) 1 else 0}", true)

    override fun isDefaultUmountModules(): Boolean = Natives.isDefaultUmountModules()

    override fun setDefaultUmountModules(enabled: Boolean): Boolean = Natives.setDefaultUmountModules(enabled)

    override fun isModuleContributionEnabled(): Boolean {
        if (prefs.contains(ModuleContributionPrefs.KEY)) {
            return prefs.getBoolean(ModuleContributionPrefs.KEY, ModuleContributionPrefs.DEFAULT)
        }
        // 没有 key：先按安装时间做一次升级迁移再落盘，之后永远走上面的分支。
        // 存量用户（翻面前就装过）保留默认开；查不到安装时间也按存量 fail-open。
        val enabled = ModuleContributionPrefs.resolveUpgrade(firstInstallTime())
        prefs.edit { putBoolean(ModuleContributionPrefs.KEY, enabled) }
        return enabled
    }

    private fun firstInstallTime(): Long = runCatching {
        ksuApp.packageManager.getPackageInfo(ksuApp.packageName, 0).firstInstallTime
    }.getOrDefault(0L)

    override fun setModuleContributionEnabled(enabled: Boolean) {
        prefs.edit { putBoolean(ModuleContributionPrefs.KEY, enabled) }
    }

    override fun isLkmMode(): Boolean = Natives.isLkmMode

    override fun execKsudFeatureSave() {
        execKsud("feature save", true)
    }
}
