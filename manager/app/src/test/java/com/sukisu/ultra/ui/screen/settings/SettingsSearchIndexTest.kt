package com.sukisu.ultra.ui.screen.settings

import com.sukisu.ultra.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 设置搜索页只列二级设置：一级页上直接能看到的项不收录，剩下的二级项必须覆盖完整，
 * 且每行左侧的分组名必须是它真正所在页面的标题。
 */
class SettingsSearchIndexTest {

    private val pageTitleRes: Map<SettingsPage, Int> = mapOf(
        SettingsPage.MODULE to R.string.settings_group_module,
        SettingsPage.ROOT_SECURITY to R.string.settings_group_root_security,
        SettingsPage.MAINTENANCE to R.string.settings_group_maintenance,
        SettingsPage.ABOUT to R.string.about,
    )

    @Test
    fun searchIndexOnlyContainsSecondarySettings() {
        val entries = SettingsSearchIndex.entries
        val firstLevel = entries.filter { it.page == SettingsPage.APPEARANCE }.map { "${it.id}:${it.anchor}" }
        assertEquals("一级页上能直接看到的设置不应出现在搜索索引里：" + firstLevel, emptyList<String>(), firstLevel)

        for (entry in entries) {
            assertEquals(
                "${entry.id} 的 page 与 SettingsSection.pageFor 不一致",
                SettingsSection.pageFor(entry.anchor),
                entry.page,
            )
            assertEquals(
                "${entry.id} 的分组名不是 ${entry.page} 页面的真实标题",
                pageTitleRes.getValue(entry.page),
                entry.groupRes,
            )
        }
        assertEquals("不应有重复的搜索项锚点", entries.size, entries.map { it.anchor }.toSet().size)
    }

    private fun resolved(
        id: String,
        title: String,
        group: String,
        aliases: List<String> = emptyList(),
        titleEn: String = "",
        summary: String? = null,
    ): ResolvedEntry {
        val entry = SettingsSearchEntry(
            id = id,
            titleRes = 0,
            groupRes = 0,
            page = SettingsPage.MODULE,
            anchor = SettingsSection.MODULE_SHARE,
            summaryRes = null,
            aliases = aliases,
            titleEn = titleEn,
        )
        return ResolvedEntry(entry, title, group, summary)
    }

    private fun matchIds(resolved: List<ResolvedEntry>, query: String): List<String> =
        matchResolved(resolved, query).map { it.id }

    @Test
    fun groupOnlyMatchDoesNotPullWholeGroup() {
        val resolved = listOf(
            resolved("zygisk", "Zygisk Next", "Root security", aliases = listOf("zygisk"), titleEn = "Zygisk Next"),
            resolved("su_compat", "SU compatibility", "Root security", aliases = listOf("su compat"), titleEn = "Classic SU command"),
        )
        // 只命中分组名 “security”，条目自身标题/别名/英文/摘要都不命中：不应把整组带出。
        assertTrue(matchIds(resolved, "security").isEmpty())
    }

    @Test
    fun queryIsTrimmedLowercasedAndWhitespaceNormalized() {
        val resolved = listOf(
            resolved("zygisk", "Zygisk Next", "Root security", titleEn = "Zygisk Next"),
        )
        assertEquals(listOf("zygisk"), matchIds(resolved, "  ZYGISK  "))
    }

    @Test
    fun subsequenceFallbackStillMatchesLightTypo() {
        val resolved = listOf(
            resolved("zygisk", "Zygisk Next", "Root security", titleEn = "Zygisk Next"),
        )
        // 少一个字母的子序列兜底命中，低权重但仍能搜到。
        assertEquals(listOf("zygisk"), matchIds(resolved, "zygik"))
    }

    @Test
    fun tiedMatchesKeepOriginalOrder() {
        val resolved = listOf(
            resolved("module_share", "Module share", "Module"),
            resolved("module_update", "Module update", "About"),
        )
        // 两个条目都只被标题包含 “module” 命中，同分时保持索引原始顺序。
        assertEquals(listOf("module_share", "module_update"), matchIds(resolved, "module"))
    }

    @Test
    fun searchIndexCoversRemainingSecondarySettings() {
        val expected = setOf(
            // 模块与扩展
            SettingsSection.MODULE_SHARE,
            SettingsSection.PROFILE_TEMPLATES,
            SettingsSection.EXTENSIONS,
            SettingsSection.TOOLS,
            SettingsSection.DEFAULT_UMOUNT_MODULES,
            SettingsSection.AUTO_DELETE_MODULE_ZIP,
            // Root 与安全（security 只是整张安全卡片的滚动容器锚点，不是单独设置项）
            SettingsSection.TEMPORARY_ROOT,
            SettingsSection.SU_COMPAT,
            SettingsSection.KERNEL_UMOUNT,
            SettingsSection.SELINUX_HIDE,
            SettingsSection.AVC_SPOOF,
            SettingsSection.MOUNT_HIDE,
            SettingsSection.SULOG,
            SettingsSection.ADB_ROOT,
            SettingsSection.SHELL_SU_ADB_ONLY,
            SettingsSection.SOFT_REBOOT,
            SettingsSection.ZYGISK_NEXT,
            SettingsSection.PACKAGE_RENAME,
            SettingsSection.AUTO_JAILBREAK,
            // 诊断与帮助
            SettingsSection.GITHUB_PROXY,
            SettingsSection.HELP,
            SettingsSection.FASTBOOT_RESCUE,
            SettingsSection.SAFE_MODE_RESCUE,
            SettingsSection.SEND_LOG,
            SettingsSection.WEB_DEBUGGING,
            SettingsSection.UNINSTALL,
            // 关于
            SettingsSection.CHECK_UPDATE,
            SettingsSection.MODULE_CHECK_UPDATE,
            SettingsSection.AUTO_DELETE_UPDATE_APK,
        )
        val actual = SettingsSearchIndex.entries.map { it.anchor }.toSet()
        assertTrue("这些二级设置没有出现在搜索索引里：" + (expected - actual).sorted(), actual.containsAll(expected))
        assertTrue("搜索索引引用了预期之外的锚点：" + (actual - expected).sorted(), expected.containsAll(actual))
    }
}