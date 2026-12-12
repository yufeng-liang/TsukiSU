package com.sukisu.ultra.ai
import com.sukisu.ultra.R

import androidx.annotation.StringRes

/**
 * 能力登记表：AI 助手所有可授权能力的**单一真值源**。
 *
 * 以前加一个新能力要同步改六处 when（[AiCapability.labelRes]、[AiConfig.capabilityEnabled]、
 * [AiCapability.riskKind]、[AiChatViewModel.setCapability]、两份主页卡的 AiToggleRow 列表、
 * [AiTools.SETTING_TOGGLES]），漏一处就会出现「开关能开但工具不认」或「工具能用但界面没入口」。
 * 现在这些地方全部从本表派生，新增一个能力只需要四步：
 * 1. 在 [AiCapability] 加枚举项；
 * 2. 在 [AiConfig] 加布尔字段，并在 AiSettings 的 load/save 里接上偏好键；
 * 3. 在 [AiCapabilityRegistry.entries] 加一条 [AiCapabilitySpec]；
 * 4. 补齐 label / summary / 风险正文三条字符串资源。
 * 契约测试 AiCapabilityContractTest 会强制这四步都做到。
 */
data class AiCapabilitySpec(
    /** 对应 [AiCapability] 枚举项。 */
    val capability: AiCapability,
    /** [AiConfig] 里的字段名，同时也是 suggest_setting 用的模型键名（如 allowBackupWrite）。 */
    val configKey: String,
    /** SharedPreferences 里的键名，必须与 AiSettings 实际读写的键一致。 */
    val prefKey: String,
    /** 设置页开关标题。 */
    @StringRes val labelRes: Int,
    /** 设置页开关副标题。 */
    @StringRes val summaryRes: Int,
    /** 开启前的风险确认正文；null 表示低风险，直接生效。 */
    val risk: AiRiskKind? = null,
    /** 出厂默认值，必须与 [AiConfig] 字段默认值一致。 */
    val default: Boolean = false,
    /**
     * 系统提示「Capabilities enabled by the user」里这一行的名字。
     *
     * 故意不给默认值：新增能力时必须显式写一行提示名，否则编译不过。系统提示靠这段
     * 循环生成（见 AiTools.buildSystemPrompt），漏写就等于模型不知道这个能力存在——
     * 刷入功能当初就是因为提示里没有它，模型以为被禁用而拒绝调用。
     */
    val promptLabel: String,
    /** 是否允许 suggest_setting 代用户修改（只放低风险、可一键撤回的开关）。 */
    val inSuggestWhitelist: Boolean = false,
    /** 主页卡与设置页的分节归属。 */
    val section: AiCapabilitySection = AiCapabilitySection.SCOPE,
    /** 开启后是否还要选特性子集（主题写入、扩展写入各有一组 chips）。 */
    val featureChips: Boolean = false,
    /** 读当前值。 */
    val read: (AiConfig) -> Boolean,
    /** 写入后的配置。开启时允许顺带级联依赖项（例如开启常驻 root 控制同时打开超级用户数据）。 */
    val write: (AiConfig, Boolean) -> AiConfig,
) {
    /** 开启时是否还有额外的特性子集选择；由登记项自己声明，不在代码里硬编码枚举。 */
    val hasFeatureChips: Boolean get() = featureChips
}

/**
 * 设置页分节。渲染顺序即枚举顺序。
 *
 * 每个分节都必须被某个渲染点消费（主页卡的两份实现），否则登记在这里的开关会在界面上
 * 静默消失 —— 契约测试 sectionsPartitionTheRegistryWithoutGaps 会挡住「加了分节没人渲染」。
 */
enum class AiCapabilitySection {
    SCOPE,
    SUPERUSER,
    WRITE,
}

/**
 * 登记表本体。**只增不改顺序**：主页卡与设置页按此顺序渲染，调整顺序会改变用户界面布局。
 */
object AiCapabilityRegistry {

    private val specs: List<AiCapabilitySpec> = listOf(
        AiCapabilitySpec(
            capability = AiCapability.ROOT,
            promptLabel = "Root access",
            configKey = "allowRootAccess",
            prefKey = AiSettings.PREF_ALLOW_ROOT,
            labelRes = R.string.ai_allow_root,
            summaryRes = R.string.ai_allow_root_summary,
            risk = AiRiskKind.ROOT,
            section = AiCapabilitySection.SCOPE,
            read = { it.allowRootAccess },
            write = { config, enabled -> config.copy(allowRootAccess = enabled) },
        ),
        AiCapabilitySpec(
            capability = AiCapability.SUPERUSER,
            promptLabel = "Superuser data",
            configKey = "allowSuperuserAccess",
            prefKey = AiSettings.PREF_ALLOW_SUPERUSER,
            labelRes = R.string.ai_allow_superuser,
            summaryRes = R.string.ai_allow_superuser_summary,
            section = AiCapabilitySection.SCOPE,
            read = { it.allowSuperuserAccess },
            write = { config, enabled -> config.copy(allowSuperuserAccess = enabled) },
        ),
        AiCapabilitySpec(
            capability = AiCapability.MODULE_DATA,
            promptLabel = "Module data/search",
            configKey = "allowModuleAccess",
            prefKey = AiSettings.PREF_ALLOW_MODULE,
            labelRes = R.string.ai_allow_module_data,
            summaryRes = R.string.ai_allow_module_data_summary,
            inSuggestWhitelist = true,
            section = AiCapabilitySection.SCOPE,
            read = { it.allowModuleAccess },
            write = { config, enabled -> config.copy(allowModuleAccess = enabled) },
        ),
        AiCapabilitySpec(
            capability = AiCapability.EXTENSION_DATA,
            promptLabel = "Extension data",
            configKey = "allowExtensionAccess",
            prefKey = AiSettings.PREF_ALLOW_EXTENSION,
            labelRes = R.string.ai_allow_extension_data,
            summaryRes = R.string.ai_allow_extension_data_summary,
            inSuggestWhitelist = true,
            section = AiCapabilitySection.SCOPE,
            read = { it.allowExtensionAccess },
            write = { config, enabled -> config.copy(allowExtensionAccess = enabled) },
        ),
        AiCapabilitySpec(
            capability = AiCapability.THEME_READ,
            promptLabel = "Theme data",
            configKey = "allowThemeRead",
            prefKey = AiSettings.PREF_ALLOW_THEME_READ,
            labelRes = R.string.ai_allow_theme_read,
            summaryRes = R.string.ai_allow_theme_read_summary,
            default = true,
            inSuggestWhitelist = true,
            section = AiCapabilitySection.SCOPE,
            read = { it.allowThemeRead },
            write = { config, enabled -> config.copy(allowThemeRead = enabled) },
        ),
        AiCapabilitySpec(
            capability = AiCapability.WEB,
            promptLabel = "Web/GitHub search",
            configKey = "allowWebAccess",
            prefKey = AiSettings.PREF_ALLOW_WEB,
            labelRes = R.string.ai_allow_web,
            summaryRes = R.string.ai_allow_web_summary,
            default = true,
            inSuggestWhitelist = true,
            section = AiCapabilitySection.SCOPE,
            read = { it.allowWebAccess },
            write = { config, enabled -> config.copy(allowWebAccess = enabled) },
        ),
        AiCapabilitySpec(
            capability = AiCapability.SUPERUSER_ROOT,
            promptLabel = "Permanent app root control",
            configKey = "allowSuperuserRootControl",
            prefKey = AiSettings.PREF_ALLOW_SUPERUSER_ROOT,
            labelRes = R.string.ai_allow_superuser_root,
            summaryRes = R.string.ai_allow_superuser_root_summary,
            risk = AiRiskKind.PERMANENT_ROOT,
            section = AiCapabilitySection.SUPERUSER,
            read = { it.allowSuperuserRootControl },
            write = { config, enabled ->
                config.copy(
                    allowSuperuserRootControl = enabled,
                    allowSuperuserAccess = enabled || config.allowSuperuserAccess,
                    allowRootAccess = enabled || config.allowRootAccess,
                )
            },
        ),
        AiCapabilitySpec(
            capability = AiCapability.SUPERUSER_TEMP_ROOT,
            promptLabel = "Temporary app root control",
            configKey = "allowSuperuserTemporaryRoot",
            prefKey = AiSettings.PREF_ALLOW_SUPERUSER_TEMP_ROOT,
            labelRes = R.string.ai_allow_superuser_temp_root,
            summaryRes = R.string.ai_allow_superuser_temp_root_summary,
            risk = AiRiskKind.TEMPORARY_ROOT,
            section = AiCapabilitySection.SUPERUSER,
            read = { it.allowSuperuserTemporaryRoot },
            write = { config, enabled ->
                config.copy(
                    allowSuperuserTemporaryRoot = enabled,
                    allowSuperuserAccess = enabled || config.allowSuperuserAccess,
                    allowRootAccess = enabled || config.allowRootAccess,
                )
            },
        ),
        AiCapabilitySpec(
            capability = AiCapability.SUPERUSER_SWITCH,
            promptLabel = "Global su switch",
            configKey = "allowSuperuserSwitch",
            prefKey = AiSettings.PREF_ALLOW_SUPERUSER_SWITCH,
            labelRes = R.string.ai_allow_superuser_switch,
            summaryRes = R.string.ai_allow_superuser_switch_summary,
            risk = AiRiskKind.GLOBAL_SU,
            section = AiCapabilitySection.SUPERUSER,
            read = { it.allowSuperuserSwitch },
            write = { config, enabled ->
                config.copy(
                    allowSuperuserSwitch = enabled,
                    allowSuperuserAccess = enabled || config.allowSuperuserAccess,
                    allowRootAccess = enabled || config.allowRootAccess,
                )
            },
        ),
        AiCapabilitySpec(
            capability = AiCapability.THEME,
            promptLabel = "Theme write features",
            configKey = "allowThemeWrite",
            prefKey = AiSettings.PREF_ALLOW_THEME_WRITE,
            labelRes = R.string.ai_allow_theme,
            summaryRes = R.string.ai_allow_theme_summary,
            risk = AiRiskKind.THEME_WRITE,
            section = AiCapabilitySection.WRITE,
            featureChips = true,
            read = { it.allowThemeWrite },
            write = { config, enabled ->
                config.copy(
                    allowThemeWrite = enabled,
                    allowThemeRead = enabled || config.allowThemeRead,
                    themeWriteFeatures = if (enabled) AiThemeFeature.ALL_IDS else config.themeWriteFeatures,
                )
            },
        ),
        AiCapabilitySpec(
            capability = AiCapability.EXTENSIONS,
            promptLabel = "Extension write features",
            configKey = "allowExtensionWrite",
            prefKey = AiSettings.PREF_ALLOW_EXTENSION_WRITE,
            labelRes = R.string.ai_allow_extensions,
            summaryRes = R.string.ai_allow_extensions_summary,
            risk = AiRiskKind.EXTENSION_WRITE,
            section = AiCapabilitySection.WRITE,
            featureChips = true,
            read = { it.allowExtensionWrite },
            write = { config, enabled ->
                config.copy(
                    allowExtensionWrite = enabled,
                    allowExtensionAccess = enabled || config.allowExtensionAccess,
                    extensionWriteFeatures = if (enabled) AiExtensionFeature.ALL_IDS else config.extensionWriteFeatures,
                )
            },
        ),
        AiCapabilitySpec(
            capability = AiCapability.MODULES,
            promptLabel = "Module download/install",
            configKey = "allowModuleInstall",
            prefKey = AiSettings.PREF_ALLOW_MODULE_INSTALL,
            labelRes = R.string.ai_allow_modules,
            summaryRes = R.string.ai_allow_modules_summary,
            risk = AiRiskKind.MODULE_INSTALL,
            section = AiCapabilitySection.WRITE,
            read = { it.allowModuleInstall },
            write = { config, enabled ->
                config.copy(
                    allowModuleInstall = enabled,
                    allowModuleAccess = enabled || config.allowModuleAccess,
                )
            },
        ),
        AiCapabilitySpec(
            capability = AiCapability.BACKUP,
            promptLabel = "Backup and restore",
            configKey = "allowBackupWrite",
            prefKey = AiSettings.PREF_ALLOW_BACKUP_WRITE,
            labelRes = R.string.ai_allow_backup,
            summaryRes = R.string.ai_allow_backup_summary,
            risk = AiRiskKind.BACKUP,
            section = AiCapabilitySection.WRITE,
            read = { it.allowBackupWrite },
            write = { config, enabled -> config.copy(allowBackupWrite = enabled) },
        ),
        AiCapabilitySpec(
            capability = AiCapability.THEME_STORE_READ,
            promptLabel = "Theme store browsing",
            configKey = "allowThemeStoreRead",
            prefKey = AiSettings.PREF_ALLOW_THEME_STORE_READ,
            labelRes = R.string.ai_allow_theme_store_read,
            summaryRes = R.string.ai_allow_theme_store_read_summary,
            default = true,
            section = AiCapabilitySection.SCOPE,
            read = { it.allowThemeStoreRead },
            write = { config, enabled -> config.copy(allowThemeStoreRead = enabled) },
        ),
        AiCapabilitySpec(
            capability = AiCapability.THEME_STORE_WRITE,
            promptLabel = "Theme store actions",
            configKey = "allowThemeStoreWrite",
            prefKey = AiSettings.PREF_ALLOW_THEME_STORE_WRITE,
            labelRes = R.string.ai_allow_theme_store_write,
            summaryRes = R.string.ai_allow_theme_store_write_summary,
            risk = AiRiskKind.THEME_STORE_WRITE,
            section = AiCapabilitySection.WRITE,
            read = { it.allowThemeStoreWrite },
            write = { config, enabled ->
                config.copy(
                    allowThemeStoreWrite = enabled,
                    allowThemeStoreRead = enabled || config.allowThemeStoreRead,
                )
            },
        ),
        AiCapabilitySpec(
            capability = AiCapability.PROXY,
            promptLabel = "GitHub proxy",
            configKey = "allowProxyWrite",
            prefKey = AiSettings.PREF_ALLOW_PROXY_WRITE,
            labelRes = R.string.ai_allow_proxy,
            summaryRes = R.string.ai_allow_proxy_summary,
            risk = AiRiskKind.PROXY_WRITE,
            section = AiCapabilitySection.WRITE,
            read = { it.allowProxyWrite },
            write = { config, enabled -> config.copy(allowProxyWrite = enabled) },
        ),
        AiCapabilitySpec(
            capability = AiCapability.MODULE_OPS,
            promptLabel = "Module actions",
            configKey = "allowModuleOps",
            prefKey = AiSettings.PREF_ALLOW_MODULE_OPS,
            labelRes = R.string.ai_allow_module_ops,
            summaryRes = R.string.ai_allow_module_ops_summary,
            risk = AiRiskKind.MODULE_OPS,
            section = AiCapabilitySection.WRITE,
            read = { it.allowModuleOps },
            write = { config, enabled -> config.copy(allowModuleOps = enabled) },
        ),
        AiCapabilitySpec(
            capability = AiCapability.SETTINGS,
            promptLabel = "Manager settings",
            configKey = "allowSettingsWrite",
            prefKey = AiSettings.PREF_ALLOW_SETTINGS_WRITE,
            labelRes = R.string.ai_allow_settings_write,
            summaryRes = R.string.ai_allow_settings_write_summary,
            risk = AiRiskKind.SETTINGS_WRITE,
            section = AiCapabilitySection.WRITE,
            read = { it.allowSettingsWrite },
            write = { config, enabled -> config.copy(allowSettingsWrite = enabled) },
        ),
        AiCapabilitySpec(
            capability = AiCapability.MAINTENANCE,
            promptLabel = "Maintenance",
            configKey = "allowMaintenanceWrite",
            prefKey = AiSettings.PREF_ALLOW_MAINTENANCE_WRITE,
            labelRes = R.string.ai_allow_maintenance,
            summaryRes = R.string.ai_allow_maintenance_summary,
            risk = AiRiskKind.MAINTENANCE_WRITE,
            section = AiCapabilitySection.WRITE,
            read = { it.allowMaintenanceWrite },
            write = { config, enabled -> config.copy(allowMaintenanceWrite = enabled) },
        ),
        AiCapabilitySpec(
            capability = AiCapability.PACKAGE_RENAME,
            promptLabel = "Package rename",
            configKey = "allowPackageRename",
            prefKey = AiSettings.PREF_ALLOW_PACKAGE_RENAME,
            labelRes = R.string.ai_allow_package_rename,
            summaryRes = R.string.ai_allow_package_rename_summary,
            risk = AiRiskKind.PACKAGE_RENAME,
            section = AiCapabilitySection.WRITE,
            read = { it.allowPackageRename },
            write = { config, enabled -> config.copy(allowPackageRename = enabled) },
        ),
        AiCapabilitySpec(
            capability = AiCapability.MODULE_FLASH,
            promptLabel = "Module flashing",
            configKey = "allowModuleFlash",
            prefKey = AiSettings.PREF_ALLOW_MODULE_FLASH,
            labelRes = R.string.ai_allow_module_flash,
            summaryRes = R.string.ai_allow_module_flash_summary,
            risk = AiRiskKind.MODULE_FLASH,
            section = AiCapabilitySection.WRITE,
            read = { it.allowModuleFlash },
            write = { config, enabled -> config.copy(allowModuleFlash = enabled) },
        ),
    )

    /** 按枚举顺序的全部能力。 */
    val entries: List<AiCapabilitySpec> = specs

    private val byCapability: Map<AiCapability, AiCapabilitySpec> = specs.associateBy { it.capability }

    private val byConfigKey: Map<String, AiCapabilitySpec> = specs.associateBy { it.configKey }

    /** 取某个能力的登记项；[AiCapability] 与登记表必须一一对应，缺失属于编码错误。 */
    fun of(capability: AiCapability): AiCapabilitySpec =
        byCapability[capability]
            ?: error("AiCapability." + capability.name + " is missing from AiCapabilityRegistry")

    fun byConfigKey(key: String): AiCapabilitySpec? = byConfigKey[key]

    /** 某个分节下的开关，顺序即渲染顺序。 */
    fun section(section: AiCapabilitySection): List<AiCapabilitySpec> =
        specs.filter { it.section == section }

    /**
     * 对话里权限卡片展示的能力名，比设置页开关标题更短（例如 "root access" 而不是
     * "Allow root access"）。只在这里写一份，[AiCapability.labelRes] 直接转发。
     */
    @StringRes
    fun capabilityLabelRes(capability: AiCapability): Int = when (capability) {
        AiCapability.ROOT -> R.string.ai_capability_root
        AiCapability.SUPERUSER -> R.string.ai_capability_superuser
        AiCapability.SUPERUSER_ROOT -> R.string.ai_capability_superuser_root
        AiCapability.SUPERUSER_TEMP_ROOT -> R.string.ai_capability_superuser_temp_root
        AiCapability.SUPERUSER_SWITCH -> R.string.ai_capability_superuser_switch
        AiCapability.MODULE_DATA -> R.string.ai_capability_module_data
        AiCapability.EXTENSION_DATA -> R.string.ai_capability_extension_data
        AiCapability.WEB -> R.string.ai_capability_web
        AiCapability.THEME_READ -> R.string.ai_capability_theme_read
        AiCapability.THEME -> R.string.ai_capability_theme
        AiCapability.EXTENSIONS -> R.string.ai_capability_extensions
        AiCapability.MODULES -> R.string.ai_capability_modules
        AiCapability.BACKUP -> R.string.ai_capability_backup
        AiCapability.THEME_STORE_READ -> R.string.ai_capability_theme_store
        AiCapability.THEME_STORE_WRITE -> R.string.ai_capability_theme_store_write
        AiCapability.PROXY -> R.string.ai_capability_proxy
        AiCapability.MODULE_OPS -> R.string.ai_capability_module_ops
        AiCapability.SETTINGS -> R.string.ai_capability_settings
        AiCapability.MAINTENANCE -> R.string.ai_capability_maintenance
        AiCapability.PACKAGE_RENAME -> R.string.ai_capability_package_rename
        AiCapability.MODULE_FLASH -> R.string.ai_capability_module_flash
    }

    /** suggest_setting 允许代改的键（低风险、可一键撤回）。 */
    val suggestWhitelist: List<AiCapabilitySpec> = specs.filter { it.inSuggestWhitelist }

    /** 需要风险确认的能力。 */
    val risky: List<AiCapabilitySpec> = specs.filter { it.risk != null }
}
