package com.sukisu.ultra.ui.screen.help

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 纯 JVM 单测：直接验证 [AppHelpIndex.search] 的模糊匹配、排序与降噪。
 * 同时使用合成条目（覆盖边界）和真实 app-help.json 资产（确保帮助页与 AI 工具真实受益）。
 */
class AppHelpIndexTest {

    private val fixture = listOf(
        entry(
            id = "unmount_modules",
            zh = "卸载模块（按应用）",
            en = "Unmount modules (per app)",
            aliasesZh = listOf("卸载模块", "还原模块文件"),
            aliasesEn = listOf("unmount", "restore module files"),
            bodyZh = "控制应用是否不挂载模块，从而还原系统文件。",
            bodyEn = "Controls whether modules are unmounted when this app starts.",
            pathZh = "超级用户 → 应用配置 → 自定义",
            pathEn = "Superuser → App profiles → Custom",
        ),
        entry(
            id = "uninstall",
            zh = "卸载内核",
            en = "Uninstall kernel",
            aliasesZh = listOf("卸载内核", "卸载"),
            aliasesEn = listOf("uninstall"),
            bodyZh = "移除内核里的 Root 组件并恢复原状态。",
            bodyEn = "Remove root components from the kernel.",
            pathZh = "设置 → 卸载",
            pathEn = "Settings → Uninstall",
        ),
        entry(
            id = "settings",
            zh = "设置",
            en = "Settings",
            aliasesZh = listOf("偏好设置"),
            aliasesEn = listOf("preferences", "configuration"),
            bodyZh = "管理主题与界面等选项。",
            bodyEn = "Manage theme and interface options.",
            pathZh = "设置",
            pathEn = "Settings",
        ),
        entry(
            id = "permissions",
            zh = "权限",
            en = "Permissions",
            aliasesZh = listOf("授权"),
            aliasesEn = listOf("grant", "permission"),
            bodyZh = "管理应用 Root 授权。",
            bodyEn = "Manage root access.",
            pathZh = "超级用户",
            pathEn = "Superuser",
        ),
        entry(
            id = "body_only",
            zh = "其他说明",
            en = "Other notes",
            bodyZh = "这里提到权限设置和重启。",
            bodyEn = "This mentions permission settings and reboot.",
            pathZh = "说明",
            pathEn = "Notes",
        ),
        entry(
            id = "body_only_latin",
            zh = "日志",
            en = "Logs",
            bodyZh = "正文里出现字母 a，但标题没有。",
            bodyEn = "The letter a appears only in the body, never in the heading.",
            pathZh = "诊断",
            pathEn = "Diagnostics",
        ),
        entry(
            id = "alpha_bravo",
            zh = "兼容说明",
            en = "Compat notes",
            bodyZh = "正文不含标识词。",
            bodyEn = "The body does not contain the id token.",
            pathZh = "说明",
            pathEn = "Notes",
        ),
        entry(
            id = "profile_templates",
            zh = "应用配置模板",
            en = "Profile templates",
            aliasesZh = listOf("配置模板"),
            bodyZh = "保存与复用应用配置模板。",
            bodyEn = "Save and reuse app profile templates.",
            pathZh = "超级用户 → 应用配置",
            pathEn = "Superuser → App profiles",
        ),
    )

    private fun entry(
        id: String,
        zh: String,
        en: String,
        aliasesZh: List<String> = emptyList(),
        aliasesEn: List<String> = emptyList(),
        bodyZh: String = "",
        bodyEn: String = "",
        pathZh: String = "",
        pathEn: String = "",
    ) = AppHelpEntry(
        id = id,
        category = "settings",
        titleZh = zh,
        titleEn = en,
        aliasesZh = aliasesZh,
        aliasesEn = aliasesEn,
        bodyZh = bodyZh,
        bodyEn = bodyEn,
        exampleZh = "",
        exampleEn = "",
        pathZh = pathZh,
        pathEn = pathEn,
        target = null,
        related = emptyList(),
    )

    private fun ids(query: String, limit: Int = 6): List<String> =
        AppHelpIndex.search(fixture, query, limit).map { it.id }

    @Test
    fun emptyOrPunctuationQueryReturnsEmpty() {
        assertTrue(AppHelpIndex.search(fixture, "").isEmpty())
        assertTrue(AppHelpIndex.search(fixture, "   \t\n").isEmpty())
        assertTrue(AppHelpIndex.search(fixture, "，。！？ ").isEmpty())
    }

    @Test
    fun exactAndPartialRankingPrefersTitleAliasOverBody() {
        val exact = ids("卸载模块")
        assertEquals("unmount_modules", exact.first())

        val titleExact = ids("设置")
        assertEquals("settings", titleExact.first())
        assertTrue("body-only entry still matches low-weight body", "body_only" in titleExact)
        assertTrue(
            "title exact must rank above body-only hit",
            titleExact.indexOf("settings") < titleExact.indexOf("body_only"),
        )

        val permission = ids("权限")
        assertEquals("permissions", permission.first())
        assertTrue(permission.indexOf("permissions") < permission.indexOf("body_only"))

        assertEquals(listOf("settings"), ids("设置", limit = 1))
    }

    @Test
    fun chineseSubsequenceAndTyposMatch() {
        // 字符子序列：卸 + 模 跨越「卸载模块」中间的字。
        assertEquals("unmount_modules", ids("卸模").first())
        // 带空格的多关键词。
        assertEquals("unmount_modules", ids("卸载 模组").first())
        // 错别字（同音/形近）和少字。
        assertEquals("unmount_modules", ids("卸载模组").first())
        assertEquals("unmount_modules", ids("卸栽模块").first())
        // 两字词错别字也要能命中标题/别名（不只依赖「卸载」前缀）。
        assertEquals("unmount_modules", ids("模组").first())
        // 自然语言问句剥掉疑问词后仍能命中。
        // 注意：本合成 fixture 没有「已安装模块管理」条目，所以这里仍首选 unmount_modules；
        // 真实资产中「怎么卸载模块」首选 modules 且同时保留 unmount_modules（见 realHelpAssetBenefitsFromFuzzySearch）。
        assertEquals("unmount_modules", ids("怎么卸载模块").first())
        assertEquals("settings", ids("设置在哪里").first())
    }

    @Test
    fun englishPrefixSubstringSubsequenceAndTyposMatch() {
        assertEquals("settings", ids("set").first())
        assertEquals("settings", ids("settings").first())
        assertEquals("settings", ids("seting").first())
        assertEquals("permissions", ids("permision").first())
        assertEquals("unmount_modules", ids("modlue").first())
        assertEquals("uninstall", ids("uninstal").first())
        // 英文子序列：sting 命中 settings。
        assertTrue("settings" in ids("sting"))
    }

    @Test
    fun multiKeywordUsesWeightedAnyMatch() {
        // 两个词都命中标题/别名的条目排在只命中一个词的条目前。
        val both = ids("卸载 模组")
        assertEquals("unmount_modules", both.first())
        assertTrue("uninstall" in both)
        assertTrue(both.indexOf("unmount_modules") < both.indexOf("uninstall"))

        // 缺一个词不直接过滤掉，仍返回已命中的相关条目。
        val partial = ids("卸载 zzzznonexistent")
        assertTrue(partial.isNotEmpty())
        assertTrue(partial.first() == "unmount_modules" || partial.first() == "uninstall")
    }

    @Test
    fun unrelatedQueriesReturnEmpty() {
        assertTrue(ids("zzzzqqqq").isEmpty())
        assertTrue(ids("量子隐形纠缠").isEmpty())
    }

    @Test
    fun singleCharacterQueriesDoNotFloodBodyOnlyHits() {
        val latin = ids("a")
        assertFalse("body-only latin hit must be ignored", "body_only_latin" in latin)

        val chinese = ids("重")
        assertFalse("single Chinese char must not match body-only entry", "body_only" in chinese)

        // 单字符仍可命中标题/别名。
        assertEquals("permissions", ids("权").first())
    }

    @Test
    fun blankAndLimitAreRespected() {
        assertTrue(AppHelpIndex.search(fixture, "   ", limit = 3).isEmpty())
        assertEquals(listOf("settings"), ids("设置", limit = 1))
    }

    @Test
    fun nonPositiveLimitReturnsEmpty() {
        assertTrue(AppHelpIndex.search(fixture, "设置", limit = 0).isEmpty())
        assertTrue(AppHelpIndex.search(fixture, "设置", limit = -3).isEmpty())
    }

    @Test
    fun idMatchIsScored() {
        // 标识词只出现在条目 id 上：id 精确命中应能把该条目排在首位。
        val result = ids("alpha_bravo")
        assertEquals("alpha_bravo", result.first())
    }

    @Test
    fun multiWordPhraseGetsPhraseBonus() {
        // 两个词按顺序组成标题短语的条目，排在只命中单个词的条目之前。
        val result = ids("profile templates")
        assertEquals("profile_templates", result.first())
        // 短语命中不应产生重复条目。
        assertEquals(result, result.distinct())
    }

    @Test
    fun titleHitRanksAboveBodyHitAndResultsAreUnique() {
        val result = ids("设置")
        assertTrue("settings" in result)
        assertTrue("body_only" in result)
        assertTrue("标题命中必须排在正文命中之前", result.indexOf("settings") < result.indexOf("body_only"))
        assertEquals("结果不应有重复条目", result, result.distinct())
    }

    @Test
    fun pureQuestionWordsReturnNoNoise() {
        // 剥完疑问词/停用词后没有实义词：不应回退原词拉出正文弱噪声命中。
        assertTrue(ids("是什么").isEmpty())
        assertTrue(ids("怎么呢").isEmpty())
        assertTrue(ids("吗").isEmpty())
    }

    @Test
    fun twoCharTypoWeakerThanCleanMatchAndNoWeakNoise() {
        // 两字错字仍能命中目标条目……
        val result = ids("模组")
        assertEquals("unmount_modules", result.first())
        // ……但仅单字对齐的弱匹配不应把无关条目拉进结果，也不干扰精确命中排序。
        assertFalse("permissions" in result)
        assertEquals(result, result.distinct())
    }

    @Test
    fun realHelpAssetBenefitsFromFuzzySearch() {
        val entries = AppHelpIndex.parse(assetFile().readText())
        assertTrue(entries.isNotEmpty())

        val fuzzy = AppHelpIndex.search(entries, "卸载模组")
        assertEquals("unmount_modules", fuzzy.first().id)

        val spacedSubsequence = AppHelpIndex.search(entries, "卸载 模组")
        assertEquals("unmount_modules", spacedSubsequence.first().id)

        val question = AppHelpIndex.search(entries, "怎么卸载模块")
        // 真实资产里「怎么卸载模块」更常指移除已安装模块：模块管理排第一；
        // 按应用卸载模块的解释也必须保留在前几条，避免把两种含义混为一谈。
        assertEquals("modules", question.first().id)
        assertTrue("按应用卸载模块应同时可查", question.any { it.id == "unmount_modules" })

        val selinux = AppHelpIndex.search(entries, "selinux是什么")
        assertTrue(selinux.isNotEmpty())
        assertTrue(selinux.any { it.id.contains("selinux", ignoreCase = true) || (it.titleZh + it.titleEn).contains("selinux", ignoreCase = true) })

        assertTrue(AppHelpIndex.search(entries, "zzzzqqqq").isEmpty())
    }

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
}