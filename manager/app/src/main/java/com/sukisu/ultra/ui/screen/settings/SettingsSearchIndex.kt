package com.sukisu.ultra.ui.screen.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.res.stringResource
import com.sukisu.ultra.R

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
 * @param groupRes 所属一级页的标题，搜索结果按它分组
 * @param page     点击后进入哪张一级页，取值与 [SettingsSection.pageFor] 保持一致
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

/** 命中分数：标题 3，分组 / 别名 / 英文 2，摘要 1；无命中返回 0。 */
private fun scoreEntry(
    title: String,
    group: String,
    summary: String?,
    aliases: List<String>,
    titleEn: String,
    query: String,
): Int {
    var score = 0
    if (title.contains(query, ignoreCase = true)) score += 3
    if (group.contains(query, ignoreCase = true)) score += 2
    for (alias in aliases) {
        if (alias.contains(query, ignoreCase = true)) score += 2
    }
    if (titleEn.contains(query, ignoreCase = true)) score += 2
    if (summary != null && summary.contains(query, ignoreCase = true)) score += 1
    return score
}

/** 内部打分结果：分数高的排前，同分保持索引原始顺序。 */
private data class ScoredEntry(val entry: SettingsSearchEntry, val score: Int)

/**
 * 全量设置项索引，按一级页顺序排列：外观与语言 → 模块与扩展 → Root 与安全 → 诊断与维护。
 *
 * 两个硬约束，改索引时必须同时满足：
 * 1. [SettingsSearchEntry.anchor] 必须出现在 [SettingsSection.ALL] 里，否则 AI 助手拿它跳转时
 *    会被 [SettingsSection.normalize] 静默降级成 general；
 * 2. [SettingsSearchEntry.page] 必须和 [SettingsSection.pageFor] 对该锚点的结论一致，
 *    否则搜索页会把用户送到错误的二级页。
 */
object SettingsSearchIndex {

    val entries: List<SettingsSearchEntry> = listOf(
        // ── 外观与语言 ──────────────────────────────────────────────────────────
        SettingsSearchEntry(
            id = "theme_store",
            titleRes = R.string.theme_store_title,
            groupRes = R.string.settings_section_appearance,
            page = SettingsPage.APPEARANCE,
            anchor = SettingsSection.THEME_STORE,
            summaryRes = R.string.theme_store_summary,
            aliases = listOf("主题商店", "主题仓库", "theme store", "store"),
            titleEn = "Theme store",
        ),
        SettingsSearchEntry(
            id = "ui_mode",
            titleRes = R.string.settings_ui_mode,
            groupRes = R.string.settings_section_appearance,
            page = SettingsPage.APPEARANCE,
            anchor = SettingsSection.UI_MODE,
            summaryRes = R.string.settings_ui_mode_summary,
            aliases = listOf("界面风格", "皮肤", "miuix", "material", "ui skin"),
            titleEn = "UI Style",
        ),
        SettingsSearchEntry(
            id = "language",
            titleRes = R.string.settings_language,
            groupRes = R.string.settings_section_appearance,
            page = SettingsPage.APPEARANCE,
            anchor = SettingsSection.LANGUAGE,
            summaryRes = R.string.settings_language_summary,
            aliases = listOf("语言", "locale", "i18n", "translation"),
            titleEn = "Language",
        ),
        SettingsSearchEntry(
            id = "theme",
            titleRes = R.string.settings_theme,
            groupRes = R.string.settings_section_appearance,
            page = SettingsPage.APPEARANCE,
            anchor = SettingsSection.THEME,
            summaryRes = R.string.settings_theme_summary,
            aliases = listOf("主题", "配色", "颜色", "palette", "color scheme"),
            titleEn = "Theme",
        ),

        // ── 模块与扩展 ──────────────────────────────────────────────────────────
        SettingsSearchEntry(
            id = "module_upload",
            titleRes = R.string.module_upload_entry_title,
            // 这一行已经搬到一级页，分组标签不能再写「模块与扩展」，否则搜到的人会被指去页外
            groupRes = R.string.settings,
            page = SettingsPage.APPEARANCE,
            anchor = SettingsSection.MODULE_UPLOAD,
            summaryRes = R.string.module_upload_entry_summary,
            aliases = listOf("模块上传", "上传模块", "upload module", "publish"),
            titleEn = "Module upload",
        ),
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
        // 这一行已经搬进「关于」页：page 必须跟 SettingsSection.pageFor 一致（ABOUT），
        // 否则搜索页会把人送到维护页那个已经不存在的锚点上
        SettingsSearchEntry(
            id = "auto_delete_update_apk",
            titleRes = R.string.settings_auto_delete_update_apk,
            groupRes = R.string.settings_group_maintenance,
            page = SettingsPage.ABOUT,
            anchor = SettingsSection.AUTO_DELETE_UPDATE_APK,
            summaryRes = R.string.settings_auto_delete_update_apk_summary,
            aliases = listOf("保留安装包", "安装包清理", "apk cleanup", "installer"),
            titleEn = "Don't keep the installer after updating",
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
            id = "builtin_zygisk",
            titleRes = R.string.settings_builtin_zygisk,
            groupRes = R.string.settings_group_root_security,
            page = SettingsPage.ROOT_SECURITY,
            anchor = SettingsSection.BUILTIN_ZYGISK,
            summaryRes = R.string.settings_builtin_zygisk_summary,
            aliases = listOf("zygisk", "内置 zygisk", "zygote inject"),
            titleEn = "Built-in Zygisk",
        ),
        // 仪表盘行只在内置 Zygisk 打开时才渲染；索引照样保留，因为搜索要解决的是「找得到」，不是「此刻可见」。
        SettingsSearchEntry(
            id = "builtin_zygisk_dashboard",
            titleRes = R.string.settings_builtin_zygisk_dashboard,
            groupRes = R.string.settings_group_root_security,
            page = SettingsPage.ROOT_SECURITY,
            anchor = SettingsSection.BUILTIN_ZYGISK_DASHBOARD,
            summaryRes = R.string.settings_builtin_zygisk_dashboard_summary,
            aliases = listOf("zygisk 面板", "zygisk dashboard", "zygisk manager"),
            titleEn = "BuiltZygisk Dashboard",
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
            aliases = listOf("代理", "加速", "vpn", "proxy", "github 加速", "mirror"),
            titleEn = "GitHub download acceleration",
        ),
        SettingsSearchEntry(
            id = "backup",
            titleRes = R.string.backup_title,
            groupRes = R.string.settings_group_maintenance,
            page = SettingsPage.MAINTENANCE,
            anchor = SettingsSection.BACKUP,
            summaryRes = R.string.backup_entry_summary,
            aliases = listOf("备份", "恢复", "backup", "restore", "snapshot"),
            titleEn = "Backup & restore",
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
            id = "about",
            titleRes = R.string.about,
            // 同上：关于是一级页末尾的独立卡片
            groupRes = R.string.settings,
            page = SettingsPage.APPEARANCE,
            anchor = SettingsSection.ABOUT,
            aliases = listOf("关于", "版本", "about", "version", "info"),
            titleEn = "About",
        ),
    )

    /**
     * 按锚点查回索引项。外部传进来的可能是别名、带空格或大写写法，
     * 先用 [SettingsSection.normalize] 归一化再比对，查不到返回 null 交给调用方兜底。
     */
    fun entryForAnchor(anchor: String): SettingsSearchEntry? {
        val id = SettingsSection.normalize(anchor)
        return entries.firstOrNull { it.anchor == id }
    }

    /**
     * 按关键字过滤并排序：命中标题 / 分组 / 别名 / 英文 / 摘要中任一项即保留，
     * 命中分数高的排前，同分保持索引原始顺序。
     *
     * 这里用 for 循环而不是 filter/map，是因为 stringResource 只能在 @Composable 作用域里
     * 调用，普通集合 lambda 里拿不到资源字符串。索引规模只有几十项，逐帧重算的代价可接受。
     */
    @Composable
    fun match(entries: List<SettingsSearchEntry>, query: String): List<SettingsSearchEntry> {
        val q = query.trim()
        if (q.isEmpty()) return entries
        val originalOrder = entries.withIndex().associate { it.value.id to it.index }
        val scored = entries.map { entry ->
            val title = stringResource(entry.titleRes)
            val group = stringResource(entry.groupRes)
            val summary = entry.summaryRes?.let { stringResource(it) }
            ScoredEntry(
                entry = entry,
                score = scoreEntry(
                    title = title,
                    group = group,
                    summary = summary,
                    aliases = entry.aliases,
                    titleEn = entry.titleEn,
                    query = q,
                ),
            )
        }.filter { it.score > 0 }
        return scored
            .sortedWith(
                compareByDescending<ScoredEntry> { it.score }
                    .thenBy { originalOrder[it.entry.id] ?: Int.MAX_VALUE },
            )
            .map { it.entry }
    }
}
