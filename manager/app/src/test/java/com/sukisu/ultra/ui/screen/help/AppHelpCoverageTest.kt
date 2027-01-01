package com.sukisu.ultra.ui.screen.help

import com.sukisu.ultra.ai.AiCapabilityRegistry
import com.sukisu.ultra.ai.AiConfig
import com.sukisu.ultra.ai.AiTools
import com.sukisu.ultra.ai.host.AiFeatureCatalog
import com.sukisu.ultra.ui.navigation3.Route
import com.sukisu.ultra.ui.screen.settings.SettingsSearchIndex
import com.sukisu.ultra.ui.screen.settings.SettingsSection
import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「真实代码 ↔ 帮助资产」覆盖护栏。
 *
 * 为什么要有这组测试：管理器有很多特色功能，帮助条目是手写的，新增设置项/页面/助手功能时
 * 很容易只改代码忘了补帮助（或删除功能后留下虚构条目）。这里拿真实代码里的四份清单做对账：
 * 1. [SettingsSection.ALL]：每个设置锚点要么被帮助条目 `settings:<anchor>` 直达，要么在
 *    [groupedAnchors] 里明确登记由哪条帮助分组覆盖；
 * 2. [SettingsSearchIndex]：搜索索引里的每个锚点也必须被覆盖；
 * 3. Routes 反射：每个路由要么被 `route:` 直达、被父目标覆盖，要么在 [childRoutes] 登记归属；
 * 4. [AiFeatureCatalog] 的每个功能 id 都必须映射到一条真实帮助条目。
 *
 * 纯 JVM：只读资产、类元数据与目录数据，不探设备、不读偏好。
 */
class AppHelpCoverageTest {

    private val allowedCategories = setOf(
        "start", "superuser", "module", "security", "extensions",
        "appearance", "ai", "maintenance", "glossary", "faq",
    )

    /**
     * 不直接用 `settings:<anchor>` 直达、由分组/上层页面条目覆盖的锚点 → 帮助条目 id。
     * 典型原因：多个锚点其实在同一张卡/同一行，或入口本来就跳转到独立路由。
     */
    private val groupedAnchors: Map<String, String> = linkedMapOf(
        "language" to "ui_mode_language",          // 与界面风格同一张外观卡、同一行下拉
        "appearance" to "theme_overview",          // 一级页外观卡的分组锚点
        "theme_store" to "theme_store",            // 独立路由页面
        "module_settings_entry" to "module_settings_overview", // 一级页入口行，指向 ModuleSettings
        "root_security_entry" to "root_security_overview",    // 一级页入口行，指向 RootSecurity
        "maintenance_entry" to "maintenance_overview",        // 一级页入口行，指向 Maintenance
        "module_upload" to "module_upload",        // 独立路由 ModuleUpload
        "extensions" to "extensions_overview",     // 独立路由 Extensions
        "tools" to "tools",                        // 独立路由 Tool
        "security" to "root_security_overview",    // Root 与安全页分组卡片锚点
        "sulog" to "sulog",                        // 独立路由 Sulog
        "package_rename" to "package_rename",      // 独立路由 PackageRename
        "backup" to "backup",                      // 独立路由 Backup
        "about" to "about",                        // 独立路由 About
        "fastboot_rescue" to "fastboot_rescue",    // 独立路由 FastbootRescue
        "safe_mode_rescue" to "safe_mode_rescue",  // 独立路由 SafeModeRescue
        "check_update" to "about",                  // 关于页里的检查更新开关，由关于页条目覆盖
        "module_check_update" to "about",           // 关于页里的检查模块更新开关，由关于页条目覆盖
    )

    /** 由父目标覆盖的路由：路由名 → 帮助条目 target 的前缀（必须至少有一条帮助命中）。 */
    private val parentPrefixRoutes: Map<String, String> = mapOf(
        "Main" to "page:main",
        "Home" to "page:main",
        "SuperUser" to "page:superuser",
        "Module" to "page:module",
        "AiAssistant" to "page:ai",
        "Settings" to "settings:",
    )

    /** 需要运行时参数或在流程中途出现的路由 → 负责说明它的帮助条目 id。 */
    private val childRoutes: Map<String, String> = linkedMapOf(
        "AppearanceOverlay" to "theme_overview",
        "AppProfile" to "app_profile",
        "AppProfileTemplate" to "profile_templates",
        "TemplateEditor" to "profile_templates",
        "ModuleRepoDetail" to "module_repo",
        "ModuleColumn" to "module_repo",
        "ColumnWizard" to "column_wizard",
        "Flash" to "modules",
        "ExecuteModuleAction" to "modules",
        "ScriptRun" to "modules",
        "KernelFlash" to "install",
        "ThemeStoreAdaptiveUpload" to "theme_store",
        "ThemeStoreCurrentUpload" to "theme_store",
        "ThemeStoreSources" to "theme_store",
        "ThemeAccount" to "theme_store",
        "AdaptiveThemeBuilder" to "theme_store",
        "BackgroundCrop" to "background",
        "ModuleUploadHistory" to "module_upload",
        // 选完 zip 或「从 GitHub 仓库获取」ready 后进入的表单页，与列表页同属投稿流程，由 module_upload 条目覆盖。
        "ModuleUploadForm" to "module_upload",
        "CommentVerify" to "module_upload",
        "MyComments" to "module_upload",
        "McpServerDetail" to "ai_mcp",
        "AppHelp" to "app_help",
        "SettingsSearch" to "maintenance_overview",
    )

    /** 按产品要求不写入帮助资产的路由：捐赠页只支持开发者，不属于需要解释的功能。 */
    private val exemptRoutes: Set<String> = setOf("Donate")

    /** AI 功能目录 84 个 id → 解释它的帮助条目 id（同一页面的子项归入同一条分组说明）。 */
    private val featureToHelp: Map<String, String> = mapOf(
        "home" to "home_panel",
        "superuser" to "grant_root",
        "app_profile" to "app_profile",
        "modules" to "modules",
        "module_detail" to "modules",
        "module_repo" to "module_repo",
        "module_repo_detail" to "module_repo",
        "module_column" to "module_repo",
        "column_wizard" to "column_wizard",
        "install" to "install",
        "install_guide" to "install_guide",
        "flash" to "modules",
        "extensions" to "extensions_overview",
        "kpm" to "kpm",
        "cpu_spoof" to "cpu_spoof",
        "umount_manager" to "umount_manager",
        "dynamic_managers" to "dynamic_managers",
        "susfs" to "susfs",
        "susfs_basic" to "susfs",
        "susfs_features" to "susfs",
        "susfs_sus_paths" to "susfs",
        "susfs_sus_loop_paths" to "susfs",
        "susfs_sus_maps" to "susfs",
        "susfs_kstat" to "susfs",
        "susfs_priority_uid" to "susfs",
        "susfs_enabled_features" to "susfs",
        "version_spoof" to "version_spoof",
        "kernel_modules" to "kernel_modules",
        "tools" to "tools",
        "sulog" to "sulog",
        "backup" to "backup",
        "app_profile_template" to "profile_templates",
        "template_editor" to "profile_templates",
        "script_run" to "modules",
        "about" to "about",
        "settings" to "settings_overview",
        "settings_general" to "settings_overview",
        "settings_security" to "root_security_overview",
        "settings_su_compat" to "su_compat",
        "settings_kernel_umount" to "kernel_umount",
        "settings_selinux_hide" to "selinux_hide",
        "settings_avc_spoof" to "avc_spoof",
        "settings_mount_hide" to "mount_hide",
        "settings_sulog" to "sulog",
        "settings_adb_root" to "adb_root",
        "settings_shell_su_adb_only" to "shell_su_adb_only",
        "settings_soft_reboot" to "soft_reboot",
        "settings_default_umount_modules" to "default_umount_modules",
        "settings_auto_delete_module_zip" to "auto_delete_module_zip",
        "settings_auto_delete_update_apk" to "auto_delete_update_apk",
        "settings_module_upload" to "module_upload",
        "settings_module_share" to "module_share",
        "settings_zygisk_next" to "zygisk_next",
        "settings_web_debugging" to "web_debugging",
        "settings_auto_jailbreak" to "auto_jailbreak",
        "settings_temporary_root" to "temporary_root",
        "settings_module_behaviour" to "module_settings_overview",
        "settings_uninstall" to "uninstall",
        "settings_diagnostics" to "maintenance_overview",
        "app_help" to "app_help",
        "fastboot_rescue" to "fastboot_rescue",
        "safe_mode_rescue" to "safe_mode_rescue",
        "settings_profile_templates" to "profile_templates",
        "settings_extensions" to "extensions_overview",
        "settings_tools" to "tools",
        "appearance" to "theme_overview",
        "appearance_background" to "background",
        "appearance_colors" to "color_palette",
        "appearance_theme_package" to "theme_store",
        "appearance_behavior" to "theme_overview",
        "color_palette" to "color_palette",
        "custom_texts" to "custom_texts",
        "app_icon" to "app_icon",
        "background" to "background",
        "theme_store" to "theme_store",
        "theme_store_upload" to "theme_store",
        "proxy_settings" to "github_proxy",
        "module_settings" to "module_settings_overview",
        "maintenance" to "maintenance_overview",
        "package_rename" to "package_rename",
        "ai_settings_write_scope" to "ai_settings",
        "ai_assistant" to "ai_assistant",
        "ai_module_flash" to "ai_assistant",
        "ai_settings" to "ai_settings",
        "ai_settings_mcp" to "ai_mcp",
    )

    /** 不写入帮助卡片的 AI 功能 id，与 [exemptRoutes] 保持一致。 */
    private val exemptFeatures: Set<String> = setOf("donate")

    private fun entries(): List<AppHelpEntry> = AppHelpIndex.parse(assetFile().readText())

    private fun assetFile(): File {
        var dir: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
        var depth = 0
        while (dir != null && depth <= 4) {
            val candidate = File(dir, "src/main/assets/help/app-help.json")
            if (candidate.isFile) return candidate
            dir = dir.parentFile
            depth++
        }
        error("Cannot find src/main/assets/help/app-help.json from user.dir=${System.getProperty("user.dir")}")
    }

    private fun guideFile(): File {
        var dir: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
        var depth = 0
        while (dir != null && depth <= 4) {
            val candidate = File(dir, "src/main/assets/ai/assistant-guide.json")
            if (candidate.isFile) return candidate
            dir = dir.parentFile
            depth++
        }
        error("Cannot find src/main/assets/ai/assistant-guide.json from user.dir=${System.getProperty("user.dir")}")
    }

    // 按文件名在 src/main 下递归定位，不依赖 com/sukisu/ultra 目录层级：
    // main 分支的 spoofed 变体会在测试前把源码包目录名随机化（Run randomizer 步骤），
    // 写死包路径会让这一类源码对账单测在 CI 上必挂。
    private fun mainSourceFile(fileName: String): File {
        var dir: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
        var depth = 0
        while (dir != null && depth <= 4) {
            val mainDir = File(dir, "src/main")
            if (mainDir.isDirectory) {
                mainDir.walkTopDown().firstOrNull { it.isFile && it.name == fileName }
                    ?.let { return it }
            }
            dir = dir.parentFile
            depth++
        }
        error("Cannot find src/main/**/$fileName from user.dir=${System.getProperty("user.dir")}")
    }

    private fun allRouteNames(): Set<String> =
        Route::class.java.declaredClasses
            .filter { Route::class.java.isAssignableFrom(it) }
            .mapNotNull { it.simpleName }
            .toSet()

    private fun allEnabled(): AiConfig =
        AiCapabilityRegistry.entries.fold(AiConfig()) { config, spec -> spec.write(config, true) }

    // 1. 元数据完整性与删除项回归：id 唯一、双语文案齐全、分类固定、旧功能不残留。
    @Test
    fun entriesAreWellFormedAndLegacyEntriesRemoved() {
        val entries = entries()
        assertTrue("帮助条目不应为空", entries.isNotEmpty())
        val duplicateIds = entries.groupBy { it.id }.filter { it.value.size > 1 }.keys
        assertEquals("帮助条目 id 必须唯一：" + duplicateIds, emptySet<String>(), duplicateIds)

        val badMeta = entries.filter { entry ->
            entry.titleZh.isBlank() || entry.titleEn.isBlank() ||
                entry.bodyZh.isBlank() || entry.bodyEn.isBlank() ||
                entry.aliasesZh.isEmpty() || entry.aliasesEn.isEmpty() ||
                (entry.category != "glossary" && (entry.pathZh.isBlank() || entry.pathEn.isBlank()))
        }.map { it.id }
        assertEquals("这些帮助条目缺少必要双语文案/路径：" + badMeta, emptyList<String>(), badMeta)

        val unknownCategories = entries.map { it.category }.toSet() - allowedCategories
        assertEquals("帮助分类不在 UI 分类表里：" + unknownCategories, emptySet<String>(), unknownCategories)
        allowedCategories.forEach { category ->
            assertTrue("分类 $category 至少要有一条帮助", entries.any { it.category == category })
        }

        val ids = entries.map { it.id }.toSet()
        assertFalse("overview 已按需求删除", "overview" in ids)
        assertFalse("内置 Zygisk 已删除", "builtin_zygisk" in ids)
        assertFalse("内置 Zygisk 仪表板已删除", "builtin_zygisk_dashboard" in ids)
        assertFalse("捐赠帮助卡片已按要求删除", "donate" in ids)
        val unexpectedExamples = entries
            .filter { it.category != "glossary" && (it.exampleZh.isNotBlank() || it.exampleEn.isNotBlank()) }
            .map { it.id }
        assertEquals(
            "只有晦涩的术语概念条目才需要示例，普通功能卡片不要写「例：」：$unexpectedExamples",
            emptyList<String>(),
            unexpectedExamples,
        )

        val danglingRelated = entries.flatMap { entry ->
            entry.related.filter { it !in ids }.map { "${entry.id}->$it" }
        }
        assertEquals("related 引用了不存在的条目：" + danglingRelated, emptyList<String>(), danglingRelated)
        val selfRelated = entries.filter { it.id in it.related }.map { it.id }
        assertEquals("related 不应引用自身：" + selfRelated, emptyList<String>(), selfRelated)

        val zygiskGlossary = entries.first { it.id == "glossary_zygisk" }
        assertFalse(
            "glossary_zygisk 不应再声称管理器直接提供内置 Zygisk",
            zygiskGlossary.bodyZh.contains("内置 Zygisk 由管理器直接提供") ||
                zygiskGlossary.bodyZh.contains("不需要再刷第三方 Zygisk"),
        )
        assertTrue("glossary_zygisk 应指向 zygisk_next", "zygisk_next" in zygiskGlossary.related)
    }

    // 2. target 合法性：锚点/路由/页面都必须真实存在，route: 必须能通过帮助页解析器打开。
    @Test
    fun targetsAreRealAndReachable() {
        val entries = entries()
        val routeNames = allRouteNames()
        val problems = mutableListOf<String>()
        entries.forEach { entry ->
            val target = entry.target ?: return@forEach
            when {
                target.startsWith("settings:") -> {
                    val anchor = target.removePrefix("settings:")
                    if (anchor !in SettingsSection.ALL) problems += "${entry.id}: 未知设置锚点 $anchor"
                }
                target.startsWith("route:") -> {
                    val name = target.removePrefix("route:")
                    if (name !in routeNames) problems += "${entry.id}: Routes.kt 不存在路由 $name"
                    if (resolveHelpRoute(name) == null) problems += "${entry.id}: 帮助页无法解析 route:$name"
                }
                target.startsWith("page:") -> {
                    val page = target.removePrefix("page:")
                    if (page !in setOf("main", "superuser", "module", "ai")) {
                        problems += "${entry.id}: 不支持的 page:$page"
                    }
                }
                else -> problems += "${entry.id}: 不支持的 target 格式 $target"
            }
        }
        assertEquals(problems.sorted().joinToString("\n"), emptyList<String>(), problems)
    }

    // 3. 全部设置锚点覆盖：要么直接 settings:<anchor>，要么在 groupedAnchors 登记由谁覆盖。
    @Test
    fun everySettingAnchorIsCoveredExactlyOnce() {
        val entries = entries()
        val ids = entries.map { it.id }.toSet()
        val directAnchors = entries.mapNotNull { entry ->
            entry.target?.takeIf { it.startsWith("settings:") }?.removePrefix("settings:")
        }.toSet()

        val duplicateCoverage = directAnchors intersect groupedAnchors.keys
        assertEquals(
            "这些锚点已经有 settings: 直达帮助，请从 groupedAnchors 删除：" + duplicateCoverage.sorted(),
            emptySet<String>(),
            duplicateCoverage,
        )
        val uncovered = SettingsSection.ALL - directAnchors - groupedAnchors.keys
        assertEquals(
            "这些设置锚点既没有帮助条目直达，也没登记分组归属：" + uncovered.sorted(),
            emptySet<String>(),
            uncovered,
        )
        val staleAnchors = (directAnchors + groupedAnchors.keys) - SettingsSection.ALL
        assertEquals(
            "帮助引用了 SettingsSection 已删除的锚点：" + staleAnchors.sorted(),
            emptySet<String>(),
            staleAnchors,
        )
        val badGrouped = groupedAnchors.filterValues { it !in ids }
        assertEquals(
            "groupedAnchors 指向了不存在的帮助条目：$badGrouped",
            emptyMap<String, String>(),
            badGrouped,
        )
    }

    // 4. 设置搜索索引的每个落点也必须被帮助覆盖（新增搜索项不会静默漏帮助）。
    @Test
    fun everySettingsSearchEntryAnchorIsCovered() {
        val entries = entries()
        val directAnchors = entries.mapNotNull { entry ->
            entry.target?.takeIf { it.startsWith("settings:") }?.removePrefix("settings:")
        }.toSet()
        val uncovered = SettingsSearchIndex.entries
            .filter { it.anchor !in directAnchors && it.anchor !in groupedAnchors.keys }
            .map { "${it.id}:${it.anchor}" }
        assertEquals(
            "这些设置搜索项的锚点没有帮助覆盖：" + uncovered,
            emptyList<String>(),
            uncovered,
        )
    }

    // 5. 全部路由覆盖：route: 直达 / 父目标覆盖 / 子页面归属表，三者之一必须命中。
    @Test
    fun everyRouteIsCoveredByHelpOrExplicitChildMapping() {
        val entries = entries()
        val ids = entries.map { it.id }.toSet()
        val targets = entries.mapNotNull { it.target }
        val directRoutes = entries.mapNotNull { entry ->
            entry.target?.takeIf { it.startsWith("route:") }?.removePrefix("route:")
        }.toSet()
        val routeNames = allRouteNames()

        val overlap = directRoutes intersect (parentPrefixRoutes.keys + childRoutes.keys)
        assertEquals(
            "这些路由已有 route: 直达，请从父/子映射删除：" + overlap.sorted(),
            emptySet<String>(),
            overlap,
        )
        val missingParentTargets = parentPrefixRoutes.filter { (route, prefix) ->
            route !in routeNames || targets.none { it.startsWith(prefix) }
        }
        assertEquals(
            "父级覆盖映射失效（路由或目标前缀不存在）：$missingParentTargets",
            emptyMap<String, String>(),
            missingParentTargets,
        )
        val covered = directRoutes + parentPrefixRoutes.keys + childRoutes.keys + exemptRoutes
        val uncovered = routeNames - covered
        assertEquals(
            "这些路由既没有帮助条目直达，也没登记父/子归属：" + uncovered.sorted(),
            emptySet<String>(),
            uncovered,
        )
        val staleRoutes = covered - routeNames
        assertEquals(
            "帮助路由映射里有 Routes.kt 已删除的路由：" + staleRoutes.sorted(),
            emptySet<String>(),
            staleRoutes,
        )
        val staleExemptRoutes = exemptRoutes - routeNames
        assertEquals(
            "豁免表里有 Routes.kt 已删除的路由：" + staleExemptRoutes.sorted(),
            emptySet<String>(),
            staleExemptRoutes,
        )
        val badChild = childRoutes.filterValues { it !in ids }
        assertEquals("childRoutes 指向了不存在的帮助条目：$badChild", emptyMap<String, String>(), badChild)
    }

    // 6. AI 功能目录每个真实功能必须映射到存在的帮助条目；新增功能漏写帮助会红在这里。
    @Test
    fun everyAiFeatureMapsToAnExistingHelpEntry() {
        val ids = entries().map { it.id }.toSet()
        val featureIds = AiFeatureCatalog.pageEntries(allEnabled())
            .map { it.id }
            .toSet()
        val missingMapping = featureIds - featureToHelp.keys - exemptFeatures
        assertEquals(
            "这些 AI 功能没有登记对应帮助条目：" + missingMapping.sorted(),
            emptySet<String>(),
            missingMapping,
        )
        val staleExemptFeatures = exemptFeatures - featureIds
        assertEquals(
            "豁免表里有 AI 目录已删除的功能 id：" + staleExemptFeatures.sorted(),
            emptySet<String>(),
            staleExemptFeatures,
        )
        val staleFeatures = featureToHelp.keys - featureIds
        assertEquals(
            "featureToHelp 里有 AI 目录已删除的功能 id：" + staleFeatures.sorted(),
            emptySet<String>(),
            staleFeatures,
        )
        val badTargets = featureToHelp.filterValues { it !in ids }
        assertEquals(
            "featureToHelp 指向了不存在的帮助条目：$badTargets",
            emptyMap<String, String>(),
            badTargets,
        )
    }

    // 7. 帮助条目数防止意外缩水，并确认关键新功能有专门条目。
    @Test
    fun keyEntriesExist() {
        val ids = entries().map { it.id }.toSet()
        val expected = listOf(
            "settings_overview", "zygisk_next", "ai_assistant", "ai_settings", "ai_mcp",
            "module_repo", "column_wizard", "module_upload", "backup", "susfs", "kpm",
            "theme_store", "custom_texts", "app_icon", "background", "github_proxy",
            "root_security_overview", "theme_overview", "extensions_overview", "maintenance_overview",
        )
        expected.forEach { id ->
            assertNotNull("缺少关键帮助条目 $id", ids.firstOrNull { it == id })
        }
        assertEquals("帮助条目数应与真实资产一致（HelpToolGroupTest 同口径 74 条）", 74, ids.size)
    }

    // 8. 文案枚举与源码对账：内置图标清单、主题图片槽位、内核隐藏权限、MCP 网络策略
    //    必须与真实源码保持一致，防止帮助/指南文案随版本漂移而不被发现。
    @Test
    fun helpAndGuideTextMatchSourceEnums() {
        val help = entries()
        val guideRoot = Json.parseToJsonElement(guideFile().readText()).jsonObject
        val guideEntries = guideRoot["entries"]!!.jsonArray.map { it.jsonObject }
        fun guideEntry(id: String) = guideEntries.first { it["id"]?.jsonPrimitive?.content == id }

        // --- P1: 内置图标清单必须与 BuiltinAppIcons.all 一致 ---
        val iconEntry = help.first { it.id == "app_icon" }
        val iconSource = mainSourceFile("BuiltinAppIcons.kt").readText()
        // all 清单里的构造调用（data class 声明行顶格缩进，不会被计入）
        val builtinConstructorCount = Regex("^\\s+BuiltinAppIcon\\(", RegexOption.MULTILINE)
            .findAll(iconSource).count()
        assertEquals("BuiltinAppIcons.all 内置图标数量应与源码一致", 2, builtinConstructorCount)
        val builtinIds = listOf(
            Regex("DEFAULT_ID = \"(.*?)\"").find(iconSource)!!.groupValues[1],
            Regex("KERNELSU_ID = \"(.*?)\"").find(iconSource)!!.groupValues[1],
        ).toSet()
        assertEquals(setOf("default", "kernelsu"), builtinIds)
        assertTrue("app_icon 中文正文应列出 TsukiSU 默认图标", iconEntry.bodyZh.contains("TsukiSU"))
        assertTrue("app_icon 英文正文应列出 TsukiSU 默认图标", iconEntry.bodyEn.contains("TsukiSU"))
        assertTrue("app_icon 中文正文应列出 KernelSU 图标", iconEntry.bodyZh.contains("KernelSU"))
        assertTrue("app_icon 英文正文应列出 KernelSU 图标", iconEntry.bodyEn.contains("KernelSU"))
        val iconText = (iconEntry.bodyZh + " " + iconEntry.bodyEn + " " +
            iconEntry.aliasesZh.joinToString(" ") + " " + iconEntry.aliasesEn.joinToString(" "))
        listOf("标志", "线稿", "logo", "line art").forEach { token ->
            assertFalse(
                "app_icon 帮助文案/别名残留已下架图标名：$token",
                iconText.lowercase().contains(token.lowercase()),
            )
        }

        // --- P2-1: 主题图片槽位必须与 set_theme_image / edit_theme_image 的 target 枚举一致 ---
        val imageSlots = setOf("background", "home_card")
        listOf("set_theme_image", "edit_theme_image").forEach { toolName ->
            val spec = AiTools.specsFor(AiConfig()).firstOrNull { it.name == toolName }
                ?: error("缺少工具 $toolName")
            val enumSlots = spec.parameters["properties"]?.jsonObject?.get("target")?.jsonObject
                ?.get("enum")?.jsonArray?.map { it.jsonPrimitive.content }?.toSet().orEmpty()
            assertEquals("$toolName 的 target 枚举必须与源码一致", imageSlots, enumSlots)
        }
        val themeGuide = guideEntry("capabilities-theme-images")
        val themeBody = themeGuide["body"]!!.jsonObject
        val themeZh = themeBody["zh"]!!.jsonPrimitive.content
        val themeEn = themeBody["en"]!!.jsonPrimitive.content
        listOf("锁屏", "对话框").forEach {
            assertFalse("主题图片指南虚构了槽位：$it", themeZh.contains(it))
        }
        listOf("lock screen", "dialog").forEach {
            assertFalse("theme image guide mentions fictional slot: $it", themeEn.lowercase().contains(it))
        }
        assertTrue("主题图片指南中文应提到背景图", themeZh.contains("背景图"))
        assertTrue("主题图片指南中文应提到首页卡片图", themeZh.contains("首页卡片图"))
        assertTrue("theme image guide should mention the background slot", themeEn.contains("background"))
        assertTrue("theme image guide should mention the home card slot", themeEn.contains("home card"))

        // --- P2-3: 内核级隐藏指南必须声明扩展读取权限 ---
        val hidingGuide = guideEntry("capabilities-kernel-hiding")
        val configFields = AiConfig::class.java.declaredFields.map { it.name }.toSet()
        val hidingSettings = hidingGuide["covers"]!!.jsonObject["settings"]!!.jsonArray
            .map { it.jsonPrimitive.content }.toSet()
        assertTrue(
            "kernel-hiding 指南 covers.settings 必须包含 allowExtensionAccess",
            "allowExtensionAccess" in hidingSettings,
        )
        assertTrue(
            "kernel-hiding 指南 covers.settings 必须包含写操作所需的 allowExtensionWrite",
            "allowExtensionWrite" in hidingSettings,
        )
        assertTrue(
            "kernel-hiding covers.settings 列出的键必须是 AiConfig 真实字段：$hidingSettings",
            hidingSettings.all { it in configFields },
        )
        val hidingBody = hidingGuide["body"]!!.jsonObject
        assertTrue(
            "kernel-hiding 英文正文必须说明读取需要 allowExtensionAccess",
            hidingBody["en"]!!.jsonPrimitive.content.contains("allowExtensionAccess"),
        )
        assertTrue(
            "kernel-hiding 中文正文必须说明读取需要扩展读取权限（allowExtensionAccess）",
            hidingBody["zh"]!!.jsonPrimitive.content.contains("allowExtensionAccess"),
        )

        // --- P2-2: MCP 帮助条目网络策略必须与 AiMcpClient.isAllowedUrl 一致 ---
        val mcpEntry = help.first { it.id == "ai_mcp" }
        assertTrue("MCP 帮助回环地址应包含 ::1", mcpEntry.bodyZh.contains("::1") && mcpEntry.bodyEn.contains("::1"))
        assertTrue("MCP 帮助回环应列出 localhost", mcpEntry.bodyZh.contains("localhost") && mcpEntry.bodyEn.contains("localhost"))
        assertTrue("MCP 帮助回环应列出 127.0.0.1", mcpEntry.bodyZh.contains("127.0.0.1") && mcpEntry.bodyEn.contains("127.0.0.1"))
        assertTrue(
            "MCP 帮助应注明私网 http 仅调试版可用",
            mcpEntry.bodyZh.contains("调试") && mcpEntry.bodyEn.lowercase().contains("debug"),
        )
        assertTrue("MCP 帮助应说明正式包需 https", mcpEntry.bodyEn.lowercase().contains("https"))
    }
}