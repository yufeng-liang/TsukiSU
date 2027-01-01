package com.sukisu.ultra.ui.screen.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.res.stringResource
import com.sukisu.ultra.R
import java.util.Locale

/**
 * 设置搜索索引里的一行。
 *
 * 索引只描述「有哪些设置项、在哪一页、跳到哪个锚点」，不持有任何界面状态，
 * 所以整张表在编译期就是不可变的，搜索页直接按关键字过滤即可。
 *
 * 可搜文本分三层，命中权重不同（标题 > 别名/英文 > 摘要）：
 *  - [titleRes]：当前语言下的标题，权重最高；
 *  - [aliases] / [titleEn]：中文俗名、俗称与英文标题，用于跨语言、俗称命中，权重次之；
 *  - [summaryRes]：该项一句话说明，权重最低，只做兜底命中。
 *
 * @param id       稳定标识，只用于列表 key 与埋点，别和 [anchor] 混用
 * @param titleRes 行标题，复用设置页上真正展示的字符串，避免索引与界面对不上
 * @param groupRes 所属二级设置页的标题，搜索结果按它分组
 * @param page     点击后进入哪张二级页，取值与 [SettingsSection.pageFor] 保持一致
 * @param anchor   交给目标页滚动并高亮的锚点，取值来自 [SettingsSection]
 * @param summaryRes 一句话说明（可被搜索）；null 表示该项不提供摘要命中
 * @param aliases  中文俗名 / 俗称，以及常见英文叫法，用于别名命中
 * @param titleEn  英文标题，跨语言兜底命中
 */
@Immutable
data class SettingsSearchEntry(
    val id: String,
    val titleRes: Int,
    val groupRes: Int,
    val page: SettingsPage,
    val anchor: String,
    val summaryRes: Int? = null,
    val aliases: List<String> = emptyList(),
    val titleEn: String = "",
)

/** 各字段基础权重：标题最高，别名/英文次之，摘要最低；分组只作排序加权，不单独决定命中。 */
private const val TITLE_WEIGHT = 3
private const val ALIAS_WEIGHT = 2
private const val EN_WEIGHT = 2
private const val SUMMARY_WEIGHT = 1
private const val GROUP_WEIGHT = 1

/** 已解析成纯文本的索引条目：Composable 负责把资源 ID 转成字符串，打分逻辑保持纯 Kotlin 便于单测。 */
internal data class ResolvedEntry(
    val entry: SettingsSearchEntry,
    val title: String,
    val group: String,
    val summary: String?,
)

/** 内部打分结果：分数高的排前，同分保持索引原始顺序。 */
private data class ScoredEntry(val entry: SettingsSearchEntry, val score: Int)

private fun normalizeQuery(raw: String): String =
    raw.trim().lowercase(Locale.ROOT).filter { it.isLetterOrDigit() }

private fun normalizeField(raw: String): String =
    raw.lowercase(Locale.ROOT).filter { it.isLetterOrDigit() }

/** 命中层级：3 精确，2 包含，1 子序列兜底（低权重容错），0 未命中。 */
private fun matchTier(field: String, q: String): Int {
    if (field.isEmpty() || q.isEmpty()) return 0
    if (field == q) return 3
    if (field.contains(q)) return 2
    if (isSubsequence(q, field)) return 1
    return 0
}

/** 单个字段按命中层级折算基础权重：子序列只给一半分，避免弱容错挤掉精确/包含命中。 */
private fun scoreField(field: String, q: String, base: Int): Int = when (matchTier(normalizeField(field), q)) {
    3 -> base + 1
    2 -> base
    1 -> (base * 0.5f).toInt().coerceAtLeast(1)
    else -> 0
}

private fun scoreResolved(re: ResolvedEntry, q: String): Int {
    var own = scoreField(re.title, q, TITLE_WEIGHT)
    for (alias in re.entry.aliases) own += scoreField(alias, q, ALIAS_WEIGHT)
    own += scoreField(re.entry.titleEn, q, EN_WEIGHT)
    if (re.summary != null) own += scoreField(re.summary, q, SUMMARY_WEIGHT)
    // 分组标题命中不单独纳入结果：条目自身标题/别名/英文/摘要都没命中时，分组再像也不保留。
    if (own == 0) return 0
    val groupBonus = if (matchTier(normalizeField(re.group), q) > 0) GROUP_WEIGHT else 0
    return own + groupBonus
}

private fun isSubsequence(needle: String, haystack: String): Boolean {
    if (needle.isEmpty()) return true
    var matched = 0
    for (ch in haystack) {
        if (matched < needle.length && needle[matched] == ch) matched++
        if (matched == needle.length) return true
    }
    return false
}

/** 纯打分/排序入口，供 Composable 与 JVM 单测共用。 */
internal fun matchResolved(resolved: List<ResolvedEntry>, query: String): List<SettingsSearchEntry> {
    val q = normalizeQuery(query)
    if (q.isEmpty()) return resolved.map { it.entry }
    val originalOrder = resolved.withIndex().associate { it.value.entry.id to it.index }
    val scored = resolved.map { re -> ScoredEntry(re.entry, scoreResolved(re, q)) }
        .filter { it.score > 0 }
    return scored
        .sortedWith(
            compareByDescending<ScoredEntry> { it.score }
                .thenBy { originalOrder[it.entry.id] ?: Int.MAX_VALUE },
        )
        .map { it.entry }
}

/**
 * 全量二级设置项索引，按页面顺序排列：模块与扩展 → Root 与安全 → 诊断与帮助 → 关于。
 *
 * 设置一级页上的项（界面风格、语言、主题、备份、模块上传、关于入口）在一级页一眼就能看到，
 * 不再收录；这里只列必须进二级页才能找到的设置。
 *
 * 两个硬约束，改索引时必须同时满足：
 * 1. [SettingsSearchEntry.anchor] 必须出现在 [SettingsSection.ALL] 里，否则 AI 助手拿它跳转时
 *    会被 [SettingsSection.normalize] 静默降级成 general；
 * 2. [SettingsSearchEntry.page] 必须和 [SettingsSection.pageFor] 对该锚点的结论一致，
 *    否则搜索页会把用户送到错误的二级页。
 */
object SettingsSearchIndex {

    val entries: List<SettingsSearchEntry> = listOf(
        // ── 模块与扩展 ──────────────────────────────────────────────────────────
        SettingsSearchEntry(
            id = "module_share",
            titleRes = R.string.module_upload_after_install_title,
            groupRes = R.string.settings_group_module,
            page = SettingsPage.MODULE,
            anchor = SettingsSection.MODULE_SHARE,
            summaryRes = R.string.module_upload_after_install_summary,
            aliases = listOf("安装后上传", "install upload", "share module"),
            titleEn = "Prompt to upload after install",
        ),
        SettingsSearchEntry(
            id = "profile_templates",
            titleRes = R.string.settings_profile_template,
            groupRes = R.string.settings_group_module,
            page = SettingsPage.MODULE,
            anchor = SettingsSection.PROFILE_TEMPLATES,
            summaryRes = R.string.settings_profile_template_summary,
            aliases = listOf("应用配置", "模板", "profile template", "app profile"),
            titleEn = "App Profile template",
        ),
        SettingsSearchEntry(
            id = "extensions",
            titleRes = R.string.extension_section_title,
            groupRes = R.string.settings_group_module,
            page = SettingsPage.MODULE,
            anchor = SettingsSection.EXTENSIONS,
            summaryRes = R.string.extension_section_summary,
            aliases = listOf("扩展", "插件", "extension", "plugin", "module features"),
            titleEn = "Extension features",
        ),
        SettingsSearchEntry(
            id = "tools",
            titleRes = R.string.settings_tools,
            groupRes = R.string.settings_group_module,
            page = SettingsPage.MODULE,
            anchor = SettingsSection.TOOLS,
            summaryRes = R.string.settings_tools_summary,
            aliases = listOf("工具箱", "工具", "tools", "toolbox"),
            titleEn = "Tools",
        ),
        SettingsSearchEntry(
            id = "default_umount",
            titleRes = R.string.settings_umount_modules_default,
            groupRes = R.string.settings_group_module,
            page = SettingsPage.MODULE,
            anchor = SettingsSection.DEFAULT_UMOUNT_MODULES,
            summaryRes = R.string.settings_umount_modules_default_summary,
            aliases = listOf("默认卸载模块", "umount", "mount detach"),
            titleEn = "Umount modules by default",
        ),
        SettingsSearchEntry(
            id = "auto_delete_module_zip",
            titleRes = R.string.settings_auto_delete_module_zip,
            groupRes = R.string.settings_group_module,
            page = SettingsPage.MODULE,
            anchor = SettingsSection.AUTO_DELETE_MODULE_ZIP,
            summaryRes = R.string.settings_auto_delete_module_zip_summary,
            aliases = listOf("删除模块压缩包", "zip cleanup", "install cleanup"),
            titleEn = "Delete module zip after install",
        ),

        // ── Root 与安全 ─────────────────────────────────────────────────────────
        SettingsSearchEntry(
            id = "temporary_root",
            titleRes = R.string.temporary_root_title,
            groupRes = R.string.settings_group_root_security,
            page = SettingsPage.ROOT_SECURITY,
            anchor = SettingsSection.TEMPORARY_ROOT,
            summaryRes = R.string.temporary_root_switch_summary,
            aliases = listOf("临时 root", "临时权限", "temp root", "temporary su"),
            titleEn = "Temporary Root",
        ),
        SettingsSearchEntry(
            id = "su_compat",
            titleRes = R.string.settings_sucompat,
            groupRes = R.string.settings_group_root_security,
            page = SettingsPage.ROOT_SECURITY,
            anchor = SettingsSection.SU_COMPAT,
            summaryRes = R.string.settings_sucompat_summary,
            aliases = listOf("su 命令", "root 命令", "sucompat", "classic su"),
            titleEn = "Classic SU command",
        ),
        SettingsSearchEntry(
            id = "kernel_umount",
            titleRes = R.string.settings_kernel_umount,
            groupRes = R.string.settings_group_root_security,
            page = SettingsPage.ROOT_SECURITY,
            anchor = SettingsSection.KERNEL_UMOUNT,
            summaryRes = R.string.settings_kernel_umount_summary,
            aliases = listOf("内核卸载", "kernel umount", "kernel detach"),
            titleEn = "Kernel umount",
        ),
        SettingsSearchEntry(
            id = "selinux_hide",
            titleRes = R.string.settings_selinux_hide,
            groupRes = R.string.settings_group_root_security,
            page = SettingsPage.ROOT_SECURITY,
            anchor = SettingsSection.SELINUX_HIDE,
            summaryRes = R.string.settings_selinux_hide_summary,
            aliases = listOf("隐藏 selinux", "selinux", "security policy"),
            titleEn = "Hide SELinux modification",
        ),
        SettingsSearchEntry(
            id = "avc_spoof",
            titleRes = R.string.settings_avc_spoof,
            groupRes = R.string.settings_group_root_security,
            page = SettingsPage.ROOT_SECURITY,
            anchor = SettingsSection.AVC_SPOOF,
            summaryRes = R.string.settings_avc_spoof_summary,
            aliases = listOf("avc 欺骗", "avc 日志", "avc spoof", "audit log"),
            titleEn = "AVC log spoofing",
        ),
        SettingsSearchEntry(
            id = "mount_hide",
            titleRes = R.string.settings_mount_hide,
            groupRes = R.string.settings_group_root_security,
            page = SettingsPage.ROOT_SECURITY,
            anchor = SettingsSection.MOUNT_HIDE,
            summaryRes = R.string.settings_mount_hide_summary,
            aliases = listOf("隐藏挂载", "mount hide", "hide mounts"),
            titleEn = "Hide suspicious mounts",
        ),
        SettingsSearchEntry(
            id = "sulog",
            titleRes = R.string.settings_sulog,
            groupRes = R.string.settings_group_root_security,
            page = SettingsPage.ROOT_SECURITY,
            anchor = SettingsSection.SULOG,
            summaryRes = R.string.settings_sulog_summary,
            aliases = listOf("日志", "su 日志", "sulog", "log viewer"),
            titleEn = "SU Log",
        ),
        SettingsSearchEntry(
            id = "adb_root",
            titleRes = R.string.settings_adb_root,
            groupRes = R.string.settings_group_root_security,
            page = SettingsPage.ROOT_SECURITY,
            anchor = SettingsSection.ADB_ROOT,
            summaryRes = R.string.settings_adb_root_summary,
            aliases = listOf("adb 提权", "adb root", "adb su", "debug bridge"),
            titleEn = "ADB Root",
        ),
        SettingsSearchEntry(
            id = "shell_su_adb_only",
            titleRes = R.string.settings_shell_su_adb_only,
            groupRes = R.string.settings_group_root_security,
            page = SettingsPage.ROOT_SECURITY,
            anchor = SettingsSection.SHELL_SU_ADB_ONLY,
            summaryRes = R.string.settings_shell_su_adb_only_summary,
            aliases = listOf("shell 限制", "adb 限制", "shell root", "adbd shell"),
            titleEn = "Restrict shell root to ADB",
        ),
        SettingsSearchEntry(
            id = "soft_reboot",
            titleRes = R.string.settings_soft_reboot,
            groupRes = R.string.settings_group_root_security,
            page = SettingsPage.ROOT_SECURITY,
            anchor = SettingsSection.SOFT_REBOOT,
            summaryRes = R.string.settings_soft_reboot_summary,
            aliases = listOf("软重启", "重启", "soft reboot", "restart"),
            titleEn = "Soft restart instead of reboot",
        ),
        SettingsSearchEntry(
            id = "zygisk_next",
            titleRes = R.string.settings_zygisk_next,
            groupRes = R.string.settings_group_root_security,
            page = SettingsPage.ROOT_SECURITY,
            anchor = SettingsSection.ZYGISK_NEXT,
            summaryRes = R.string.settings_zygisk_next_summary,
            aliases = listOf(
                "zygisk", "zygisk next", "rezygisk", "neozygisk",
                "安装 zygisk", "下载 zygisk", "zygote inject",
            ),
            titleEn = "Zygisk Next",
        ),
        SettingsSearchEntry(
            id = "package_rename",
            titleRes = R.string.pkg_rename_title,
            groupRes = R.string.settings_group_root_security,
            page = SettingsPage.ROOT_SECURITY,
            anchor = SettingsSection.PACKAGE_RENAME,
            summaryRes = R.string.pkg_rename_entry_summary,
            aliases = listOf("包名修改", "改包名", "rename package", "package rename"),
            titleEn = "Rename package",
        ),
        SettingsSearchEntry(
            id = "auto_jailbreak",
            titleRes = R.string.settings_auto_jailbreak,
            groupRes = R.string.settings_group_root_security,
            page = SettingsPage.ROOT_SECURITY,
            anchor = SettingsSection.AUTO_JAILBREAK,
            summaryRes = R.string.settings_auto_jailbreak_summary,
            aliases = listOf("越狱", "jailbreak", "root 隐藏", "hide root"),
            titleEn = "Auto jailbreak",
        ),

        // ── 诊断与维护 ──────────────────────────────────────────────────────────
        SettingsSearchEntry(
            id = "github_proxy",
            titleRes = R.string.settings_proxy_title,
            groupRes = R.string.settings_group_maintenance,
            page = SettingsPage.MAINTENANCE,
            anchor = SettingsSection.GITHUB_PROXY,
            summaryRes = R.string.settings_proxy_summary,
            aliases = listOf(
                "代理", "加速", "vpn", "proxy", "github 加速", "mirror",
                "多线程", "分片", "线程", "线程数", "低速", "segmented", "threads", "slow",
            ),
            titleEn = "GitHub download acceleration",
        ),
        SettingsSearchEntry(
            id = "send_log",
            titleRes = R.string.send_log,
            groupRes = R.string.settings_group_maintenance,
            page = SettingsPage.MAINTENANCE,
            anchor = SettingsSection.SEND_LOG,
            aliases = listOf("日志", "反馈", "send log", "report", "debug log"),
            titleEn = "Send logs",
        ),
        SettingsSearchEntry(
            id = "web_debugging",
            titleRes = R.string.enable_web_debugging,
            groupRes = R.string.settings_group_maintenance,
            page = SettingsPage.MAINTENANCE,
            anchor = SettingsSection.WEB_DEBUGGING,
            summaryRes = R.string.enable_web_debugging_summary,
            aliases = listOf("webview 调试", "调试", "web debug", "inspect web"),
            titleEn = "WebView debugging",
        ),
        SettingsSearchEntry(
            id = "uninstall",
            titleRes = R.string.settings_uninstall,
            groupRes = R.string.settings_group_maintenance,
            page = SettingsPage.MAINTENANCE,
            anchor = SettingsSection.UNINSTALL,
            aliases = listOf("卸载", "uninstall", "remove", "delete app"),
            titleEn = "Uninstall",
        ),
        SettingsSearchEntry(
            id = "app_help",
            titleRes = R.string.app_help_title,
            groupRes = R.string.settings_group_maintenance,
            page = SettingsPage.MAINTENANCE,
            anchor = SettingsSection.HELP,
            summaryRes = R.string.app_help_summary,
            aliases = listOf("帮助", "教程", "使用说明", "术语", "名词", "help", "guide", "manual", "glossary"),
            titleEn = "App help",
        ),
        SettingsSearchEntry(
            id = "fastboot_rescue",
            titleRes = R.string.fastboot_rescue_title,
            groupRes = R.string.settings_group_maintenance,
            page = SettingsPage.MAINTENANCE,
            anchor = SettingsSection.FASTBOOT_RESCUE,
            summaryRes = R.string.fastboot_rescue_summary,
            aliases = listOf("fastboot", "fastbootd", "救援", "救援模式", "音量键", "音量上键", "救砖", "rescue"),
            titleEn = "fastbootd rescue mode",
        ),
        SettingsSearchEntry(
            id = "safe_mode_rescue",
            titleRes = R.string.safe_mode_rescue_title,
            groupRes = R.string.settings_group_maintenance,
            page = SettingsPage.MAINTENANCE,
            anchor = SettingsSection.SAFE_MODE_RESCUE,
            summaryRes = R.string.safe_mode_rescue_summary,
            aliases = listOf(
                "安全模式", "自动救砖", "救砖", "音量减键", "音量下键", "禁用模块",
                "safe mode", "safe_mode", "unbrick", "volume down", "disable modules", "bootloop",
            ),
            titleEn = "Safe mode (unbrick)",
        ),
        // ── 关于 ────────────────────────────────────────────────────────────────
        SettingsSearchEntry(
            id = "check_update",
            titleRes = R.string.settings_check_update,
            groupRes = R.string.about,
            page = SettingsPage.ABOUT,
            anchor = SettingsSection.CHECK_UPDATE,
            summaryRes = R.string.settings_check_update_summary,
            aliases = listOf("更新检查", "升级", "update", "check update", "ota"),
            titleEn = "Check for updates",
        ),
        SettingsSearchEntry(
            id = "module_check_update",
            titleRes = R.string.settings_module_check_update,
            groupRes = R.string.about,
            page = SettingsPage.ABOUT,
            anchor = SettingsSection.MODULE_CHECK_UPDATE,
            summaryRes = R.string.settings_check_update_summary,
            aliases = listOf("模块更新", "更新模块", "module update", "update modules"),
            titleEn = "Check for module updates",
        ),
        SettingsSearchEntry(
            id = "auto_delete_update_apk",
            titleRes = R.string.settings_auto_delete_update_apk,
            groupRes = R.string.about,
            page = SettingsPage.ABOUT,
            anchor = SettingsSection.AUTO_DELETE_UPDATE_APK,
            summaryRes = R.string.settings_auto_delete_update_apk_summary,
            aliases = listOf("保留安装包", "安装包清理", "apk cleanup", "installer"),
            titleEn = "Don't keep the installer after updating",
        ),
    )

    /**
     * 按关键字过滤并排序：命中标题 / 别名 / 英文 / 摘要中任一项即保留，
     * 分组标题命中只作低权重排序加权；命中分数高的排前，同分保持索引原始顺序。
     *
     * stringResource 只能在 @Composable 作用域里调用，这里先把资源字符串解析成
     * [ResolvedEntry]，打分排序走纯 Kotlin 的 [matchResolved]，便于单测覆盖。
     */
    @Composable
    fun match(entries: List<SettingsSearchEntry>, query: String): List<SettingsSearchEntry> {
        val resolved = entries.map { entry ->
            ResolvedEntry(
                entry = entry,
                title = stringResource(entry.titleRes),
                group = stringResource(entry.groupRes),
                summary = entry.summaryRes?.let { stringResource(it) },
            )
        }
        return matchResolved(resolved, query)
    }
}
