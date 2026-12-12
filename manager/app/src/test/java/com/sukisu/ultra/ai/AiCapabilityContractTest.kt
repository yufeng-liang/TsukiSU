package com.sukisu.ultra.ai
import com.sukisu.ultra.R

import java.lang.reflect.Modifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 能力登记表的契约测试。
 *
 * 这里断言的是「加一个新能力时不可能漏改」这件事本身：登记表与枚举一一对应、
 * 配置字段与偏好键真实存在、默认值三处一致、风险等级只在登记表里定义一次、
 * suggest_setting 白名单只收低风险项、级联写入幂等且可撤回。
 *
 * 任何一条红了，说明新增能力时有一步没做完，而不是测试需要放宽。
 */
class AiCapabilityContractTest {

    private val entries = AiCapabilityRegistry.entries

    // ------------------------------------------------------------ 覆盖性

    @Test
    fun everyCapabilityIsRegisteredExactlyOnce() {
        val registered = entries.map { it.capability }
        assertEquals("登记表里有重复能力", registered.size, registered.toSet().size)
        assertEquals("有 AiCapability 没登记", AiCapability.entries.toSet(), registered.toSet())
    }

    @Test
    fun configKeysAndPrefKeysAreUnique() {
        assertEquals(entries.size, entries.map { it.configKey }.toSet().size)
        assertEquals(entries.size, entries.map { it.prefKey }.toSet().size)
    }

    // ------------------------------------------------------------ 配置字段

    @Test
    fun everyConfigKeyIsARealBooleanConfigField() {
        val booleans = AiConfig::class.java.declaredFields
            .filter { it.type == Boolean::class.javaPrimitiveType && !Modifier.isStatic(it.modifiers) }
            .map { it.name }
            .toSet()
        entries.forEach { spec ->
            assertTrue(
                spec.capability.name + " 的 configKey " + spec.configKey + " 不是 AiConfig 的布尔字段",
                spec.configKey in booleans,
            )
        }
    }

    @Test
    fun prefKeysAreDistinctAndMatchTheSettingsModule() {
        // 偏好键是 SharedPreferences 里的真实键名；改名等于让老用户的开关失效，所以钉住当前值。
        assertEquals("allow_root_access", AiSettings.PREF_ALLOW_ROOT)
        assertEquals("allow_superuser_access", AiSettings.PREF_ALLOW_SUPERUSER)
        assertEquals("allow_module_access", AiSettings.PREF_ALLOW_MODULE)
        assertEquals("allow_extension_access", AiSettings.PREF_ALLOW_EXTENSION)
        assertEquals("allow_web_access", AiSettings.PREF_ALLOW_WEB)
        assertEquals("allow_theme_read", AiSettings.PREF_ALLOW_THEME_READ)
        assertEquals("allow_theme_write", AiSettings.PREF_ALLOW_THEME_WRITE)
        assertEquals("allow_extension_write", AiSettings.PREF_ALLOW_EXTENSION_WRITE)
        assertEquals("allow_superuser_root_control", AiSettings.PREF_ALLOW_SUPERUSER_ROOT)
        assertEquals("allow_superuser_temp_root", AiSettings.PREF_ALLOW_SUPERUSER_TEMP_ROOT)
        assertEquals("allow_superuser_switch", AiSettings.PREF_ALLOW_SUPERUSER_SWITCH)
        assertEquals("allow_module_install", AiSettings.PREF_ALLOW_MODULE_INSTALL)
        assertEquals("allow_backup_write", AiSettings.PREF_ALLOW_BACKUP_WRITE)
        assertEquals("allow_theme_store_read", AiSettings.PREF_ALLOW_THEME_STORE_READ)
        assertEquals("allow_theme_store_write", AiSettings.PREF_ALLOW_THEME_STORE_WRITE)
        assertEquals("allow_proxy_write", AiSettings.PREF_ALLOW_PROXY_WRITE)
        assertEquals("allow_module_ops", AiSettings.PREF_ALLOW_MODULE_OPS)
        assertEquals("allow_settings_write", AiSettings.PREF_ALLOW_SETTINGS_WRITE)
        assertEquals("allow_maintenance_write", AiSettings.PREF_ALLOW_MAINTENANCE_WRITE)
        assertEquals("allow_package_rename", AiSettings.PREF_ALLOW_PACKAGE_RENAME)
        assertEquals("allow_module_flash", AiSettings.PREF_ALLOW_MODULE_FLASH)
        // 登记表里的 prefKey 必须就是这些常量，不能各写一份字面量。
        entries.forEach { spec ->
            assertTrue(
                spec.capability.name + " 的 prefKey " + spec.prefKey + " 不在上面钉住的常量里",
                spec.prefKey in PINNED_PREF_KEYS,
            )
        }
    }

    // ------------------------------------------------------------ 默认值

    @Test
    fun registeredDefaultMatchesTheConfigDefault() {
        val fresh = AiConfig()
        entries.forEach { spec ->
            assertEquals(
                spec.capability.name + " 的登记默认值与 AiConfig() 不一致",
                spec.default,
                spec.read(fresh),
            )
        }
    }

    @Test
    fun everyCapabilityIsOffByDefaultExceptTheReadOnlyOnes() {
        // 只有「读」类能力默认开启；任何写能力默认必须是关的。
        // 三个只读能力默认开启：主题读取、联网访问、主题商店读取。
        val readOnly = setOf(AiCapability.THEME_READ, AiCapability.WEB, AiCapability.THEME_STORE_READ)
        entries.filter { it.capability !in readOnly }.forEach { spec ->
            assertFalse(spec.capability.name + " 属于写能力却默认开启", spec.default)
        }
        readOnly.forEach { assertTrue(it.name + " 应默认开启", AiCapabilityRegistry.of(it).default) }
    }

    // ------------------------------------------------------------ 读写一致

    @Test
    fun writeThenReadReflectsTheNewValue() {
        val fresh = AiConfig()
        entries.forEach { spec ->
            val on = spec.write(fresh, true)
            assertTrue(spec.capability.name + " 写入 true 后读不到", spec.read(on))
            val off = spec.write(on, false)
            assertFalse(spec.capability.name + " 写入 false 后读不到", spec.read(off))
        }
    }

    @Test
    fun writeIsIdempotentAndDisablingIntroducesNoNewChanges() {
        val fresh = AiConfig()
        entries.forEach { spec ->
            val once = spec.write(fresh, true)
            assertEquals(spec.capability.name + " 重复写入不是幂等的", once, spec.write(once, true))

            val off = spec.write(once, false)
            assertFalse(spec.capability.name + " 关闭后自身仍是开启的", spec.read(off))

            // 关闭路径只允许收权：任何字段都不许从关变成开。级联只发生在开启方向
            // （打开常驻 root 会顺手打开超级用户数据，关掉时不会反向收回）。
            entries.forEach { other ->
                assertFalse(
                    spec.capability.name + " 关闭时把 " + other.configKey + " 从关改成了开",
                    !other.read(once) && other.read(off),
                )
            }
        }
    }


    // ------------------------------------------------------------ 风险与白名单

    @Test
    fun riskIsDeclaredOnceAndMatchesTheCapabilityHelper() {
        // 不能拿 riskKind() 和登记表互相比 —— riskKind() 本身就是转发登记表的，那样比是同义反复。
        // 这里改成钉住「哪些能力必须弹风险卡」的字面事实：新增写能力却忘了配风险正文会红。
        val mustHaveRisk = setOf(
            AiCapability.ROOT,
            AiCapability.SUPERUSER_ROOT,
            AiCapability.SUPERUSER_TEMP_ROOT,
            AiCapability.SUPERUSER_SWITCH,
            AiCapability.THEME,
            AiCapability.EXTENSIONS,
            AiCapability.MODULES,
            AiCapability.BACKUP,
            AiCapability.THEME_STORE_WRITE,
            AiCapability.PROXY,
            AiCapability.MODULE_OPS,
            AiCapability.SETTINGS,
            AiCapability.MAINTENANCE,
            AiCapability.PACKAGE_RENAME,
            AiCapability.MODULE_FLASH,
        )
        assertEquals(
            "会改设备状态的能力必须各有一条风险正文",
            mustHaveRisk,
            entries.filter { it.risk != null }.map { it.capability }.toSet(),
        )
        mustHaveRisk.forEach { capability ->
            assertNotNull(capability.name + " 缺少风险正文", AiCapabilityRegistry.of(capability).risk)
        }
        // 只读能力不该弹风险卡。
        setOf(AiCapability.THEME_READ, AiCapability.WEB, AiCapability.THEME_STORE_READ).forEach {
            assertNull(it.name + " 是只读能力，不该有风险正文", AiCapabilityRegistry.of(it).risk)
        }
    }

    @Test
    fun suggestWhitelistOnlyHoldsLowRiskSwitches() {
        val whitelisted = AiCapabilityRegistry.suggestWhitelist
        assertTrue("白名单不应为空", whitelisted.isNotEmpty())
        whitelisted.forEach { spec ->
            assertNull(spec.capability.name + " 有风险正文，不该允许助手代改", spec.risk)
            assertFalse(
                spec.capability.name + " 是写能力，不该允许助手代改",
                spec.section == AiCapabilitySection.WRITE || spec.risk != null,
            )
        }
        // 白名单只有四个低风险开关：这是给模型代改设置的安全边界，钉住字面值。
        assertEquals(
            "suggest_setting 只应放开这四个低风险开关",
            setOf("allowWebAccess", "allowThemeRead", "allowModuleAccess", "allowExtensionAccess"),
            whitelisted.map { it.configKey }.toSet(),
        )
        assertEquals(
            "suggest_setting 的白名单与 AiSettings 的布尔键表必须是同一份",
            whitelisted.map { it.configKey }.toSet(),
            AiTools.supportedSettingKeys(),
        )
    }

    // ------------------------------------------------------------ 分节渲染

    @Test
    fun sectionsPartitionTheRegistryWithoutGaps() {
        // 每个分节都必须被主页卡渲染，否则登记在这里的开关会在界面上静默消失。
        AiCapabilitySection.entries.forEach { section ->
            assertTrue(
                section.name + " 分节是空的：没有渲染点会消费它",
                AiCapabilityRegistry.section(section).isNotEmpty(),
            )
        }
        val bySection = AiCapabilitySection.entries.flatMap { AiCapabilityRegistry.section(it) }
        assertEquals("分节渲染必须覆盖全部登记项且不重复", entries.toSet(), bySection.toSet())
        assertEquals(entries.size, bySection.size)
    }

    @Test
    fun featureChipCapabilitiesAreTheOnesWithSubsets() {
        val withChips = entries.filter { it.hasFeatureChips }.map { it.capability }.toSet()
        assertEquals(setOf(AiCapability.THEME, AiCapability.EXTENSIONS), withChips)
    }

    @Test
    fun capabilityLabelsAreStablePerCapability() {
        AiCapability.entries.forEach { capability ->
            assertNotNull(
                capability.name + " 缺少对话里展示的能力名",
                AiCapabilityRegistry.capabilityLabelRes(capability),
            )
            // 钉住每个能力在对话里展示的资源名，改文案或错配会红。
            assertEquals(
                capability.name + " 的对话内标签漂移了",
                PINNED_LABEL_RES[capability],
                capability.labelRes(),
            )
        }
        assertEquals(
            "新增能力必须同时登记标签资源，否则这里会漏",
            entries.map { it.capability }.toSet(),
            PINNED_LABEL_RES.keys,
        )
    }

    // ------------------------------------------------------------ 工具组注册

    @Test
    fun toolGroupNamesAreUniqueAndDoNotShadowOtherTools() {
        // 工具组的转发发生在 AiTools.execute 的 when 之前：一旦某个组登记了手写工具的
        // 名字，旧实现会被静默遮蔽且没有任何报错。所以在 spec 层面断言名字唯一。
        val groupNames = AiToolGroups.all.flatMap { group -> group.tools.map { it.name } }
        assertEquals("工具组之间有重名工具", groupNames.size, groupNames.toSet().size)

        val specNames = AiTools.specsFor(AiConfig()).map { it.name }
        assertEquals(
            "specsFor 里出现了重名工具，说明某个工具组的名字遮蔽了已有实现",
            specNames.size,
            specNames.toSet().size,
        )

        // 组内每个名字都必须能被 groupOf 反查到自己的组，否则 execute 会走错分发。
        AiToolGroups.all.forEach { group ->
            group.tools.forEach { spec ->
                assertTrue(
                    spec.name + " 没有被登记到 " + group.javaClass.simpleName,
                    AiToolGroups.groupOf(spec.name) === group,
                )
            }
        }
    }

    private companion object {
        /** 每个能力在对话里展示的能力名资源；文案漂移或错配都会红。 */
        val PINNED_LABEL_RES = mapOf(
            AiCapability.ROOT to R.string.ai_capability_root,
            AiCapability.SUPERUSER to R.string.ai_capability_superuser,
            AiCapability.MODULE_DATA to R.string.ai_capability_module_data,
            AiCapability.EXTENSION_DATA to R.string.ai_capability_extension_data,
            AiCapability.WEB to R.string.ai_capability_web,
            AiCapability.THEME_READ to R.string.ai_capability_theme_read,
            AiCapability.SUPERUSER_ROOT to R.string.ai_capability_superuser_root,
            AiCapability.SUPERUSER_TEMP_ROOT to R.string.ai_capability_superuser_temp_root,
            AiCapability.SUPERUSER_SWITCH to R.string.ai_capability_superuser_switch,
            AiCapability.THEME to R.string.ai_capability_theme,
            AiCapability.EXTENSIONS to R.string.ai_capability_extensions,
            AiCapability.MODULES to R.string.ai_capability_modules,
            AiCapability.BACKUP to R.string.ai_capability_backup,
            AiCapability.THEME_STORE_READ to R.string.ai_capability_theme_store,
            AiCapability.THEME_STORE_WRITE to R.string.ai_capability_theme_store_write,
            AiCapability.PROXY to R.string.ai_capability_proxy,
            AiCapability.MODULE_OPS to R.string.ai_capability_module_ops,
            AiCapability.SETTINGS to R.string.ai_capability_settings,
            AiCapability.MAINTENANCE to R.string.ai_capability_maintenance,
            AiCapability.PACKAGE_RENAME to R.string.ai_capability_package_rename,
            AiCapability.MODULE_FLASH to R.string.ai_capability_module_flash,
        )

        /** 全部偏好键的字面值；改键名等于让老用户的开关失效，所以钉在这里。 */
        val PINNED_PREF_KEYS = setOf(
            "allow_root_access",
            "allow_superuser_access",
            "allow_module_access",
            "allow_extension_access",
            "allow_web_access",
            "allow_theme_read",
            "allow_theme_write",
            "allow_extension_write",
            "allow_superuser_root_control",
            "allow_superuser_temp_root",
            "allow_superuser_switch",
            "allow_module_install",
            "allow_backup_write",
            "allow_theme_store_read",
            "allow_theme_store_write",
            "allow_proxy_write",
            "allow_module_ops",
            "allow_settings_write",
            "allow_maintenance_write",
            "allow_package_rename",
            "allow_module_flash",
        )
    }
}
