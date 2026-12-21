package com.sukisu.ultra.ai.host

import android.net.Uri
import com.sukisu.ultra.ai.api.AiSettingsService
import com.sukisu.ultra.ui.viewmodel.AppSortConfig
import com.sukisu.ultra.data.repository.SettingsRepository
import com.sukisu.ultra.data.repository.SettingsRepositoryImpl
import com.sukisu.ultra.ksuApp
import com.sukisu.ultra.ui.screen.module.ModuleNameSort
import com.sukisu.ultra.ui.screen.modulerepo.RepoSort
import com.sukisu.ultra.ui.util.ImageStorage
import com.sukisu.ultra.ui.util.LocaleHelper
import com.sukisu.ultra.ui.util.setBuiltinZygiskEnabled
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 管理器设置域的 AI 侧入口。
 *
 * 外观那批键归 [com.sukisu.ultra.ai.host.AiThemeController]（theme_set 的领域），这里只管
 * 「外观之外」的开关：语言、更新检查、模块行为、排序、备份额度、软重启、动态壁纸。
 *
 * 三件事在这一层集中处理：
 * 1. **白名单**：只有 [entries] 里的键能读能写。凭据（webDav*）、主题商店令牌（themeStore*）、
 *    intentToken、外观键和 show_ai_home_card（AI 不能关掉自己）一律不在表里。
 * 2. **类型解析与钳制**：布尔接受 true/false/on/off/1/0；整数解析失败直接报错；
 *    backupRetention/backupPartitionRetention 照抄数据层的 RetentionLimit 钳制，
 *    pagerInterceptionMode 与 topBarStyle 照抄 coerceIn(0, 2)。
 * 3. **回读**：所有写入都返回写完之后重新读出来的真实值，而不是模型给的那个值。
 *    SharedPreferences 的写入没有回执，只有回读能证明它真的落盘了。
 *
 * 异常口径与其它 controller 一致：CancellationException 原样抛，其余折成 "Error: ..." 英文串，
 * 因为这段文字会被模型读进去再转述给用户。
 */
object AiSettingsController : AiSettingsService {

    /** 动态壁纸允许的帧率档位，与设置页那个选择器一致。 */
    private val FPS_CHOICES = intArrayOf(0, 24, 30, 60)

    private const val SPEED_MIN = 0.25f
    private const val SPEED_MAX = 2f

    /** 白名单里的一项：键名、一句话说明、读函数、写函数。 */
    private class SettingEntry(
        val key: String,
        val description: String,
        val read: (SettingsRepository) -> String,
        val write: (SettingsRepository, String) -> Unit,
    )

    // ---------- 接口实现：每个方法都包在 IO 调度器里，异常折成一句话 ----------

    override suspend fun keys(): String = withContext(Dispatchers.IO) {
        try {
            renderKeys()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            failure(error)
        }
    }

    override suspend fun read(keys: List<String>): String = withContext(Dispatchers.IO) {
        try {
            renderRead(keys)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            failure(error)
        }
    }

    override suspend fun write(key: String, value: String): String = withContext(Dispatchers.IO) {
        try {
            renderWrite(key, value)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            failure(error)
        }
    }

    override suspend fun isWritable(key: String): Boolean = withContext(Dispatchers.IO) {
        entries.containsKey(normalizeKey(key))
    }

    override suspend fun setDynamicWallpaper(uri: Uri, fps: Int, speed: Float): String =
        withContext(Dispatchers.IO) {
            try {
                renderSetDynamicWallpaper(uri, fps, speed)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                failure(error)
            }
        }

    override suspend fun clearDynamicWallpaper(): String = withContext(Dispatchers.IO) {
        try {
            renderClearDynamicWallpaper()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            failure(error)
        }
    }

    // ---------- 读 ----------

    private fun renderKeys(): String = entries.values.joinToString("\n") { renderLine(it) }

    private fun renderRead(requested: List<String>): String {
        val settings = settings()
        val keys = if (requested.isEmpty()) {
            entries.keys.toList()
        } else {
            requested.map { normalizeKey(it) }.filter { it.isNotEmpty() }
        }
        if (keys.isEmpty()) return renderKeys()
        return keys.joinToString("\n") { key ->
            val entry = entries[key]
            if (entry == null) {
                key + " | n/a | not a writable setting; call settings_keys to list the writable keys"
            } else {
                renderLine(entry, settings)
            }
        }
    }

    private fun renderLine(entry: SettingEntry, settings: SettingsRepository = settings()): String =
        entry.key + " | " + entry.read(settings) + " | " + entry.description

    // ---------- 写 ----------

    private fun renderWrite(rawKey: String, rawValue: String): String {
        val key = normalizeKey(rawKey)
        val entry = entries[key]
            ?: return "Error: unknown setting key '" + rawKey +
                "'. Call settings_keys to list the writable keys."
        val settings = settings()
        val before = entry.read(settings)
        entry.write(settings, rawValue)
        // 回读：写进去的可能是被钳制过的值，报出去的一律是真实生效值。
        val after = entry.read(settings)
        // 三种情况要分开说：值真的变了 / 用户本来给的就是这个值 / 数据层把越界值钳回了原值。
        // 第三种以前也报 "unchanged (already X)"，读起来像「什么都没发生」，会误导模型以为写入没生效。
        return when {
            after != before -> key + ": " + before + " -> " + after
            rawValue.trim().equals(after, ignoreCase = true) -> key + ": unchanged (already " + after + ")"
            else -> key + ": rejected the value '" + rawValue.trim() + "' and kept " + after +
                " (the setting clamps out-of-range values)"
        }
    }

    // ---------- 动态壁纸 ----------

    private suspend fun renderSetDynamicWallpaper(uri: Uri, fps: Int, speed: Float): String {
        if (fps !in FPS_CHOICES) {
            throw IllegalArgumentException("fps must be one of 0, 24, 30 or 60")
        }
        val appliedSpeed = speed.coerceIn(SPEED_MIN, SPEED_MAX)
        val settings = settings()
        val staged = ImageStorage.stageDynamicWallpaper(ksuApp, uri)
        if (staged !is ImageStorage.DynamicWallpaperResult.Ready) {
            return describeWallpaperFailure(staged)
        }
        val committed = ImageStorage.commitStagedDynamicWallpaper(ksuApp, staged.path)
        if (committed !is ImageStorage.DynamicWallpaperResult.Ready) {
            return describeWallpaperFailure(committed)
        }
        settings.dynamicWallpaperPath = committed.path
        settings.dynamicWallpaperUpdatedAt = System.currentTimeMillis()
        settings.dynamicWallpaperFps = fps
        settings.dynamicWallpaperSpeed = appliedSpeed
        // 只回文件名，不回绝对路径：模型用不上沙盒内的私有目录，回过去只会被原样念给用户。
        return "Dynamic wallpaper set: " + committed.displayName +
            " (" + committed.kind.extension + ", " + formatBytes(committed.sizeBytes) + "), fps " + fps +
            ", speed " + appliedSpeed + "x."
    }

    private suspend fun renderClearDynamicWallpaper(): String {
        val settings = settings()
        val previous = settings.dynamicWallpaperPath
        ImageStorage.clearDynamicWallpaper(ksuApp)
        settings.dynamicWallpaperPath = ""
        settings.dynamicWallpaperUpdatedAt = 0L
        return if (previous.isBlank()) {
            "There was no dynamic wallpaper; the manager keeps the static background."
        } else {
            "Dynamic wallpaper cleared and its file deleted; the manager falls back to the static background."
        }
    }

    /** 每种失败分支都要有明确文案：模型只能照这句话转述，不能自己猜原因。 */
    private fun describeWallpaperFailure(result: ImageStorage.DynamicWallpaperResult): String =
        when (result) {
            is ImageStorage.DynamicWallpaperResult.Ready ->
                "Error: unexpected result while handling the wallpaper."

            ImageStorage.DynamicWallpaperResult.TooLarge ->
                "Error: the file is larger than " +
                    formatBytes(ImageStorage.DYNAMIC_WALLPAPER_MAX_BYTES) +
                    "; pick a smaller MP4 or WebP."

            ImageStorage.DynamicWallpaperResult.UnsupportedFormat ->
                "Error: the file is not an MP4 or WebP the wallpaper renderer can play."

            ImageStorage.DynamicWallpaperResult.Failed ->
                "Error: copying the file into app storage failed; the current wallpaper is unchanged."
        }

    private fun formatBytes(bytes: Long): String =
        String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))

    // ---------- 工具方法 ----------

    /** 每次现取：ksuApp 是 lateinit，对象初始化时不一定已经赋值。 */
    private fun settings(): SettingsRepository = SettingsRepositoryImpl()

    private fun normalizeKey(key: String): String = key.trim().lowercase().replace('-', '_')

    private fun failure(error: Exception): String =
        "Error: " + (error.message ?: error.javaClass.simpleName)

    private fun parseBoolean(key: String, raw: String): Boolean = when (raw.trim().lowercase()) {
        "true", "1", "yes", "on", "enabled" -> true
        "false", "0", "no", "off", "disabled" -> false
        else -> throw IllegalArgumentException(key + " must be true or false, got '" + raw + "'")
    }

    private fun parseInt(key: String, raw: String): Int =
        raw.trim().toIntOrNull()
            ?: throw IllegalArgumentException(key + " must be an integer, got '" + raw + "'")

    // ---------- 白名单项构造辅助 ----------

    private fun booleanSetting(
        key: String,
        description: String,
        getter: (SettingsRepository) -> Boolean,
        setter: (SettingsRepository, Boolean) -> Unit,
    ): SettingEntry = SettingEntry(
        key = key,
        description = description,
        read = { repo -> if (getter(repo)) "true" else "false" },
        write = { repo, raw -> setter(repo, parseBoolean(key, raw)) },
    )

    private fun integerSetting(
        key: String,
        description: String,
        getter: (SettingsRepository) -> Int,
        setter: (SettingsRepository, Int) -> Unit,
        min: Int? = null,
        max: Int? = null,
    ): SettingEntry = SettingEntry(
        key = key,
        description = description,
        read = { repo -> getter(repo).toString() },
        write = { repo, raw ->
            val value = parseInt(key, raw)
            if (min != null) require(value >= min) { "$key must be between $min and $max, got $value" }
            if (max != null) require(value <= max) { "$key must be between $min and $max, got $value" }
            setter(repo, value)
        },
    )

    // ---------- 白名单表 ----------
    // 顺序即 settings_keys 的输出顺序：通用、root、备份、超级用户、模块排序、界面交互。
    // 每项都只读一次、写一次；写入后由 renderWrite 统一回读，这里不重复读。

    private val entries: Map<String, SettingEntry> = listOf(
        stringSetting(
            key = "app_language",
            description = "manager UI language tag; an empty string follows the system language",
            getter = { repo -> repo.appLanguage },
            setter = { repo, raw ->
                val tag = LocaleHelper.SUPPORTED_TAGS.firstOrNull { it.equals(raw, ignoreCase = true) }
                when {
                    tag != null -> repo.appLanguage = tag
                    raw.isEmpty() -> repo.appLanguage = LocaleHelper.SYSTEM
                    else -> throw IllegalArgumentException(
                        "app_language must be an empty string or one of " +
                            LocaleHelper.SUPPORTED_TAGS.joinToString(", ") + ", got '" + raw + "'"
                    )
                }
            },
        ),
        booleanSetting(
            key = "check_update",
            description = "check for manager updates when the app starts",
            getter = { repo -> repo.checkUpdate },
            setter = { repo, value -> repo.checkUpdate = value },
        ),
        booleanSetting(
            key = "check_module_update",
            description = "check the installed modules for updates",
            getter = { repo -> repo.checkModuleUpdate },
            setter = { repo, value -> repo.checkModuleUpdate = value },
        ),
        booleanSetting(
            key = "auto_delete_module_zip",
            description = "delete the module zip after a successful install",
            getter = { repo -> repo.autoDeleteModuleZip },
            setter = { repo, value -> repo.autoDeleteModuleZip = value },
        ),
        booleanSetting(
            key = "auto_delete_update_apk",
            description = "delete the downloaded manager apk after installing the update",
            getter = { repo -> repo.autoDeleteUpdateApk },
            setter = { repo, value -> repo.autoDeleteUpdateApk = value },
        ),
        booleanSetting(
            key = "keep_module_zip",
            description = "keep a copy of every installed module zip",
            getter = { repo -> repo.keepModuleZip },
            setter = { repo, value -> repo.keepModuleZip = value },
        ),
        booleanSetting(
            key = "enable_web_debugging",
            description = "expose the manager WebUI debugging port; takes effect after a restart",
            getter = { repo -> repo.enableWebDebugging },
            setter = { repo, value -> repo.enableWebDebugging = value },
        ),
        booleanSetting(
            key = "show_full_status",
            description = "show the full kernel and device status block on the home page",
            getter = { repo -> repo.showFullStatus },
            setter = { repo, value -> repo.showFullStatus = value },
        ),
        booleanSetting(
            key = "hide_home_warnings",
            description = "hide the warning banners on the home page",
            getter = { repo -> repo.hideHomeWarnings },
            setter = { repo, value -> repo.hideHomeWarnings = value },
        ),
        booleanSetting(
            key = "use_soft_reboot",
            description = "reboot with soft reboot instead of a full system restart",
            getter = { repo -> repo.useSoftReboot },
            setter = { repo, value -> repo.useSoftReboot = value },
        ),
        booleanSetting(
            key = "auto_jailbreak",
            description = "run the jailbreak routine on boot; also toggles the boot receiver component",
            getter = { repo -> repo.autoJailbreak },
            setter = { repo, value -> repo.autoJailbreak = value },
        ),
        booleanSetting(
            key = "module_repo_disclaimer_accepted",
            description = "the module repository disclaimer has been accepted; false shows it again",
            getter = { repo -> repo.moduleRepoDisclaimerAccepted },
            setter = { repo, value -> repo.moduleRepoDisclaimerAccepted = value },
        ),
        integerSetting(
            key = "pager_interception_mode",
            description = "swipe between pages: 0 off, 1 screen edges only, 2 everywhere (clamped to 0-2)",
            getter = { repo -> repo.pagerInterceptionMode },
            setter = { repo, value -> repo.pagerInterceptionMode = value },
            min = 0,
            max = 2,
        ),
        integerSetting(
            key = "top_bar_style",
            description = "top bar style index, clamped to 0-2",
            getter = { repo -> repo.topBarStyle },
            setter = { repo, value -> repo.topBarStyle = value },
            min = 0,
            max = 2,
        ),
        // builtin_zygisk 不落 SharedPreferences，直接走 ksud；写失败要如实报出来，不能装作成功。
        SettingEntry(
            key = "builtin_zygisk",
            description = "built-in Zygisk switch; applied through ksud and needs root",
            // 读的是 ksud 的运行态，拿不到状态时不能默认成 false：那会把「读不到」报成「已关闭」。
            read = { repo ->
                when (runCatching { repo.builtinZygisk }.getOrNull()) {
                    true -> "true"
                    false -> "false"
                    null -> "unknown (ksud did not report the state; root may be missing)"
                }
            },
            write = { _, raw ->
                val enabled = parseBoolean("builtin_zygisk", raw)
                if (!setBuiltinZygiskEnabled(enabled)) {
                    throw IllegalStateException(
                        "ksud refused to set builtin_zygisk=" + enabled + "; check root access and try again"
                    )
                }
            },
        ),
        integerSetting(
            key = "backup_retention",
            description = "how many module backups to keep, clamped to 1-20",
            getter = { repo -> repo.backupRetention },
            setter = { repo, value -> repo.backupRetention = value },
        ),
        integerSetting(
            key = "backup_partition_retention",
            description = "how many partition backups to keep, clamped to 1-10",
            getter = { repo -> repo.backupPartitionRetention },
            setter = { repo, value -> repo.backupPartitionRetention = value },
        ),
        booleanSetting(
            key = "backup_partition_compressed",
            description = "compress partition backups",
            getter = { repo -> repo.backupPartitionCompressed },
            setter = { repo, value -> repo.backupPartitionCompressed = value },
        ),
        booleanSetting(
            key = "backup_auto_after_install",
            description = "start a backup automatically after installing a module",
            getter = { repo -> repo.backupAutoAfterInstall },
            setter = { repo, value -> repo.backupAutoAfterInstall = value },
        ),
        booleanSetting(
            key = "backup_auto_local",
            description = "auto backup writes to local storage",
            getter = { repo -> repo.backupAutoLocal },
            setter = { repo, value -> repo.backupAutoLocal = value },
        ),
        booleanSetting(
            key = "backup_auto_cloud",
            description = "auto backup uploads to the configured WebDAV server",
            getter = { repo -> repo.backupAutoCloud },
            setter = { repo, value -> repo.backupAutoCloud = value },
        ),
        booleanSetting(
            key = "superuser_show_system_apps",
            description = "list system apps in the superuser screen",
            getter = { repo -> repo.superuserShowSystemApps },
            setter = { repo, value -> repo.superuserShowSystemApps = value },
        ),
        booleanSetting(
            key = "superuser_show_only_primary_user_apps",
            description = "list only the apps of the primary user",
            getter = { repo -> repo.superuserShowOnlyPrimaryUserApps },
            setter = { repo, value -> repo.superuserShowOnlyPrimaryUserApps = value },
        ),
        // superuser_sort_option 存的是 AppSortConfig.toInt()：类型 ordinal * 2 + 是否倒序。
        SettingEntry(
            key = "superuser_sort_option",
            description = "superuser list sort, encoded as AppSortType ordinal * 2 + reversed flag (0-7)",
            read = { repo -> repo.superuserSortOption.toString() },
            write = { repo, raw ->
                val encoded = parseInt("superuser_sort_option", raw)
                if (encoded !in 0..7) {
                    throw IllegalArgumentException(
                        "superuser_sort_option must be 0-7 (type ordinal * 2 + reversed flag), got " + encoded
                    )
                }
                repo.superuserSortOption = AppSortConfig.fromInt(encoded).toInt()
            },
        ),
        booleanSetting(
            key = "module_sort_enabled_first",
            description = "sort enabled modules before disabled ones",
            getter = { repo -> repo.moduleSortEnabledFirst },
            setter = { repo, value -> repo.moduleSortEnabledFirst = value },
        ),
        booleanSetting(
            key = "module_sort_action_first",
            description = "sort modules with pending actions first",
            getter = { repo -> repo.moduleSortActionFirst },
            setter = { repo, value -> repo.moduleSortActionFirst = value },
        ),
        booleanSetting(
            key = "module_sort_webui_first",
            description = "sort modules that ship a WebUI first",
            getter = { repo -> repo.moduleSortWebUiFirst },
            setter = { repo, value -> repo.moduleSortWebUiFirst = value },
        ),
        booleanSetting(
            key = "module_sort_zygisk_first",
            description = "sort modules that ship Zygisk parts first",
            getter = { repo -> repo.moduleSortZygiskFirst },
            setter = { repo, value -> repo.moduleSortZygiskFirst = value },
        ),
        booleanSetting(
            key = "module_sort_metamodule_first",
            description = "sort metamodules first",
            getter = { repo -> repo.moduleSortMetamoduleFirst },
            setter = { repo, value -> repo.moduleSortMetamoduleFirst = value },
        ),
        // module_sort_name_order 存枚举名，读回时由 ModuleNameSort.fromStored 兜底成 DEFAULT。
        SettingEntry(
            key = "module_sort_name_order",
            description = "module name sort direction: DEFAULT, ASCENDING or DESCENDING",
            read = { repo -> repo.moduleSortNameOrder },
            write = { repo, raw ->
                val name = raw.trim().uppercase()
                if (ModuleNameSort.entries.none { it.name == name }) {
                    throw IllegalArgumentException(
                        "module_sort_name_order must be DEFAULT, ASCENDING or DESCENDING, got '" + raw + "'"
                    )
                }
                repo.moduleSortNameOrder = name
            },
        ),
        booleanSetting(
            key = "module_sort_manual",
            description = "use the manual module order instead of the sort rules",
            getter = { repo -> repo.moduleSortManual },
            setter = { repo, value -> repo.moduleSortManual = value },
        ),
        // module_repo_sort_order 存 RepoSort 的 ordinal：0 UPDATED、1 CREATED、2 NAME、3 STARS。
        SettingEntry(
            key = "module_repo_sort_order",
            description = "module repository sort: 0 updated, 1 created, 2 name, 3 stars",
            read = { repo -> repo.moduleRepoSortOrder.toString() },
            write = { repo, raw ->
                val ordinal = parseInt("module_repo_sort_order", raw)
                if (ordinal !in RepoSort.entries.indices) {
                    throw IllegalArgumentException(
                        "module_repo_sort_order must be 0-" + (RepoSort.entries.size - 1) + ", got " + ordinal
                    )
                }
                repo.moduleRepoSortOrder = ordinal
            },
        ),
        booleanSetting(
            key = "enable_navigation_badge",
            description = "show the badge on the navigation bar",
            getter = { repo -> repo.enableNavigationBadge },
            setter = { repo, value -> repo.enableNavigationBadge = value },
        ),
        booleanSetting(
            key = "navigation_rail_expanded",
            description = "expand the navigation rail on wide screens",
            getter = { repo -> repo.navigationRailExpanded },
            setter = { repo, value -> repo.navigationRailExpanded = value },
        ),
        SettingEntry(
            key = "module_description_max_lines",
            description = "how many lines of the module description to show, 1-5",
            read = { repo -> repo.moduleDescriptionMaxLines.toString() },
            write = { repo, raw ->
                val lines = parseInt("module_description_max_lines", raw)
                if (lines !in 1..5) {
                    throw IllegalArgumentException(
                        "module_description_max_lines must be between 1 and 5, got " + lines
                    )
                }
                repo.moduleDescriptionMaxLines = lines
            },
        ),
        booleanSetting(
            key = "enable_predictive_back",
            description = "use the predictive back gesture on Android 14 and newer",
            getter = { repo -> repo.enablePredictiveBack },
            setter = { repo, value -> repo.enablePredictiveBack = value },
        ),
        booleanSetting(
            key = "enable_swipe_dismiss",
            description = "dismiss screens by swiping",
            getter = { repo -> repo.enableSwipeDismiss },
            setter = { repo, value -> repo.enableSwipeDismiss = value },
        ),
        integerSetting(
            key = "nav_transition_style",
            description = "page transition style: 0 MIUIX, 1 AOSP (clamped to 0-1)",
            getter = { repo -> repo.navTransitionStyle },
            setter = { repo, value -> repo.navTransitionStyle = value },
            min = 0,
            max = 1,
        ),
        booleanSetting(
            key = "enable_one_shot_transition",
            description = "expand suitable cards and rows into pages with a one-shot shared-element transition on top of the selected transition style",
            getter = { repo -> repo.enableOneShotTransition },
            setter = { repo, value -> repo.enableOneShotTransition = value },
        ),
    ).associateBy { it.key }

    private fun stringSetting(
        key: String,
        description: String,
        getter: (SettingsRepository) -> String,
        setter: (SettingsRepository, String) -> Unit,
    ): SettingEntry = SettingEntry(
        key = key,
        description = description,
        read = { repo -> getter(repo) },
        write = { repo, raw -> setter(repo, raw.trim()) },
    )
}