package com.sukisu.ultra.ai.host

import com.sukisu.ultra.ai.AiCapabilityRegistry
import com.sukisu.ultra.ai.AiConfig
import com.sukisu.ultra.ai.api.AiSettingsTarget
import com.sukisu.ultra.ui.screen.settings.SettingsSection
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 设置页锚点与助手目录的完整性契约。
 *
 * 为什么要有这条测试：路由完整性测试只保证「有页面就没漏 Push」，但设置页的入口是
 * [SettingsSection] 锚点，不走路由。新增一个设置项（例如「更新后不保留安装包」）忘了登记
 * 目录时，open_page(settings, section) 照样能滚过去，用户却从 app_features 里看不到它，
 * 助手被问「哪里改 X」只能瞎猜。这里把每个锚点要么要求出现在目录的 Tab 落点里，
 * 要么在下面的折叠表里写明它由哪个条目代表。
 *
 * 同一份护栏也覆盖 AI 助手设置页的分节：枚举落了点却没有锚点（或反之）都会红。
 *
 * 纯 JVM：只读类元数据与目录数据，不探设备、不读 SharedPreferences。
 */
class AiFeatureCatalogSettingsAnchorCoverageTest {

    /**
     * 不单独占一个目录条目的锚点：锚点 → 由谁代表 + 原因。
     * 每条原因必须能独立看懂，否则下一个人不敢删。
     */
    private val foldedAnchors: Map<String, String> = linkedMapOf(
        // —— 一级页同一张卡片：目录里一条 settings_general 覆盖整张卡 ——
        "ui_mode" to "外观与语言卡片的行，settings_general 条目覆盖整张卡片",
        "language" to "外观与语言卡片的行，settings_general 条目覆盖整张卡片",
        "theme" to "外观与语言卡片的行，settings_general 条目覆盖整张卡片",
        "theme_store" to "外观与语言卡片的行，settings_general 条目覆盖整张卡片",
        "appearance" to "外观与语言卡片的行，settings_general 条目覆盖整张卡片",
        // —— 入口行本身只是跳转，行级项各有条目 ——
        "root_security_entry" to "一级页的入口行，指向的 root 安全项由 settings_security 及其行级条目覆盖",
        // —— 由独立路由条目覆盖，不需要分节锚点 ——
        "help" to "由 app_help 条目 Push(AppHelp) 覆盖",
        "fastboot_rescue" to "由 fastboot_rescue 条目 Push(FastbootRescue) 覆盖",
        "safe_mode_rescue" to "由 safe_mode_rescue 条目 Push(SafeModeRescue) 覆盖",
        "profile_templates" to "由 settings_profile_templates 条目 Push(AppProfileTemplate) 覆盖",
        "extensions" to "由 settings_extensions 条目 Push(Extensions) 覆盖",
        "tools" to "由 settings_tools 条目 Push(Tool) 覆盖",
        "backup" to "由 backup 条目 Push(Backup) 覆盖",
        "about" to "由 about 条目 Push(About) 覆盖",
        "check_update" to "关于页里的检查更新开关，由 about 条目 Push(About) 覆盖",
        "module_check_update" to "关于页里的检查模块更新开关，由 about 条目 Push(About) 覆盖",
    )

    /** 全部开关打开的配置：按登记表的写入函数逐项打开，避免手写字段清单。 */
    private fun allEnabled(): AiConfig =
        AiCapabilityRegistry.entries.fold(AiConfig()) { config, spec -> spec.write(config, true) }

    /** 目录里出现过的设置页锚点：必须用全开配置构建条目，能力关闭时写权限条目拿不到 target。 */
    private fun cataloguedAnchors(): Set<String> =
        AiFeatureCatalog.referencedSettingAnchors(AiFeatureCatalog.pageEntries(allEnabled()))

    // 1. 每个设置锚点要么有目录条目，要么在折叠表里写明由谁代表；新增设置项漏登记会红在这里。
    @Test
    fun everySettingAnchorIsEitherCataloguedOrFolded() {
        val uncovered = SettingsSection.ALL - cataloguedAnchors() - foldedAnchors.keys
        assertEquals(
            "这些设置锚点既没进 AI 助手目录，也没登记折叠原因：" + uncovered.sorted(),
            emptySet<String>(),
            uncovered,
        )
    }

    // 2. 目录里出现的锚点必须是 SettingsSection 认识的，否则 open_page 会把它静默降级成 general。
    @Test
    fun cataloguedAnchorsAreRealSettingsAnchors() {
        val unknown = cataloguedAnchors() - SettingsSection.ALL
        assertEquals(
            "目录用了 SettingsSection 不存在的锚点（会被降级成 general）：" + unknown.sorted(),
            emptySet<String>(),
            unknown,
        )
    }

    // 3. 折叠项一旦有了独立条目就要从折叠表里删掉，否则表会变成「不敢删的垃圾堆」。
    @Test
    fun foldedAnchorsAreNotAlsoCatalogued() {
        val nowCatalogued = foldedAnchors.keys intersect cataloguedAnchors()
        assertEquals(
            "这些锚点已经有独立条目，请从折叠表删除：" + nowCatalogued.sorted(),
            emptySet<String>(),
            nowCatalogued,
        )
    }

    // 4. 折叠表不许留下 SettingsSection 已删除的锚点名。
    @Test
    fun foldedAnchorsStillExist() {
        val stale = foldedAnchors.keys - SettingsSection.ALL
        assertEquals(
            "折叠表里有 SettingsSection 已不存在的锚点：" + stale.sorted(),
            emptySet<String>(),
            stale,
        )
    }

    // 5. 每条折叠都必须写原因，防止有人为了过测试往表里塞名字。
    @Test
    fun everyFoldHasAReason() {
        val reasonless = foldedAnchors.filterValues { it.isBlank() }.keys
        assertEquals("折叠表缺少原因：" + reasonless.sorted(), emptySet<String>(), reasonless)
    }

    // 6. AI 助手设置页的每个落点都要有锚点能跳过去，否则新增分节（例如 MCP 服务器）会被漏掉。
    @Test
    fun everyAssistantSettingsTargetHasAnAnchor() {
        val reachable = AiFeatureCatalog.AI_SETTINGS_ANCHORS
            .mapNotNull { AiFeatureCatalog.aiSettingsTargetFor(it) }
            .toSet()
        val missing = AiSettingsTarget.entries.toSet() - reachable
        assertEquals(
            "这些助手设置落点没有任何 open_page 锚点能跳过去：" + missing.map { it.name }.sorted(),
            emptySet<AiSettingsTarget>(),
            missing,
        )
    }

    // 7. 反方向：锚点清单里的每个值都必须能解析到落点（别名写错会静默失效）。
    @Test
    fun everyAssistantSettingsAnchorResolves() {
        val dangling = AiFeatureCatalog.AI_SETTINGS_ANCHORS
            .filter { AiFeatureCatalog.aiSettingsTargetFor(it) == null }
            .toSet()
        assertEquals(
            "这些锚点在 aiSettingsTargetFor 里没有对应落点：" + dangling.sorted(),
            emptySet<String>(),
            dangling,
        )
    }

    // 8. 目录里「助手设置」条目必须真的指向某个落点，避免 ai_settings 系列条目退化成只开页面。
    @Test
    fun assistantSettingsSectionEntriesCarryATarget() {
        val entries = AiFeatureCatalog.pageEntries(allEnabled())
            .filter { it.id.startsWith("ai_settings") }
        val withoutTarget = entries.filter { entry ->
            when (val target = entry.target) {
                is ManagerAiTarget.Push -> target.route::class.simpleName == "AiSettings"
                else -> false
            }.not()
        }.map { it.id }
        assertEquals(
            "这些助手设置条目没指向 AiSettings 路由：" + withoutTarget.sorted(),
            emptyList<String>(),
            withoutTarget,
        )
    }
}