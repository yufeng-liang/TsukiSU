package com.sukisu.ultra.data.backup

import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

enum class BackupKind(val wireName: String) {
    MODULE("module"),

    /**
     * 旧版「原厂 boot 镜像」备份，已停用。
     *
     * 保留这个值只为两件事：① 旧索引里还躺着 `boot` 条目，[BackupManifest] 认不出 kind 会把
     * 整份索引判成损坏（不是跳过那几条，是全部读不出来），所以 wireName 必须继续认得；
     * ② 导入旧归档时能认出它，好明确告诉用户"这个功能已经换成分区快照了"。
     *
     * 它不再有 [BackupSource]，因此既不会被备份，也不会出现在列表里。
     */
    BOOT("boot"),

    /** 分区快照：直接读块设备，把 boot / init_boot 原样存下来，恢复时按分区刷回。 */
    PARTITION("partition"),

    REPO_CONFIG("repo"),

    /**
     * 管理器自身的设置：语言、外观、行为开关、代理、模块安装向导、一次性脚本等。
     *
     * 这是"换机/重装后最不想重新点一遍"的那部分，内容只有几 KB，所以默认勾选。
     * 具体哪些 pref 文件、哪些键进归档由 [AppSettingsBackupSource] 的白名单决定，
     * 密钥类一律不进。
     */
    APP_SETTINGS("settings"),

    /**
     * AI 助手设置：提供商与模型、能力开关（root/模块/主题/备份…）、MCP 服务器、联网搜索。
     *
     * 与 [AI_CHAT] 分开，是因为两者的风险等级不同：设置里含 API 密钥，聊天记录里含用户
     * 说过的话。分开存才能让用户单独决定"要不要把密钥写进归档"。
     */
    AI_SETTINGS("ai_settings"),

    /** AI 助手的会话记录：会话标题、轮次、最后活跃会话 id。 */
    AI_CHAT("ai_chat"),
    ;

    companion object {
        /**
         * 这个版本仍然产出、仍然能恢复的类型。
         *
         * [BOOT] 不在里面：它只为读旧索引和认出旧归档而保留（见枚举里的说明）。界面上的勾选项、
         * 导入后并进状态里的类型都必须从这里取，否则退役的 kind 会溜进状态、以默认分支的身份
         * 混进列表，用户既恢复不了也删不掉。
         */
        val LIVE_KINDS: Set<BackupKind> =
            setOf(MODULE, PARTITION, REPO_CONFIG, APP_SETTINGS, AI_SETTINGS, AI_CHAT)
    }
}

object ArchiveNaming {
    const val INDEX_FILE = "index.json"
    const val MANIFEST_SCHEMA = "sukisu.backup.manifest"
    const val MODULE_SCHEMA = "sukisu.module.backup"
    const val PARTITION_SCHEMA = "sukisu.partition.backup"
    const val MANIFEST_VERSION = 1

    /** 外部来源的名字洗干净后什么都不剩时的兜底名字。 */
    const val IMPORTED_FALLBACK_NAME = "imported.bin"

    private const val MODULE_PREFIX = "module_"
    private const val MODULE_SUFFIX = ".zip"
    private const val PARTITION_PREFIX = "partition_"
    private const val PARTITION_SUFFIX = ".img"
    private const val GZIP_SUFFIX = ".gz"
    private const val REPO_PREFIX = "repo_"
    private const val REPO_SUFFIX = ".json"
    private const val SETTINGS_PREFIX = "settings_"
    private const val SETTINGS_SUFFIX = ".json"
    private const val AI_SETTINGS_PREFIX = "ai_settings_"
    private const val AI_CHAT_PREFIX = "ai_chat_"

    /**
     * 退役的原厂镜像备份用过的前缀。
     *
     * 只在 [kindOf] 里用：让手工导入的旧归档能被认出来并以 [BackupKind.BOOT] 汇报，
     * 从而被明确拒绝（见 `BackupEngine.importFrom`），而不是当成模块收下。
     */
    private const val BOOT_PREFIX = "boot_"

    private val TIMESTAMP = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss").withZone(ZoneOffset.UTC)

    fun timestamp(at: Instant): String = TIMESTAMP.format(at)

    private val SESSION = Regex("_(\\d{8}_\\d{6})")

    /**
     * 归档名里的会话号：一次备份写出的所有归档共用同一个时间戳。
     *
     * 列表分组（界面）和保留额度（数据层）都要按"哪一次备份"来算，判定必须是同一套，
     * 所以它定义在这里，而不是两边各写一份正则。
     */
    fun sessionOf(fileName: String): String? = SESSION.find(fileName)?.groupValues?.get(1)

    /** 文件名里只允许 [A-Za-z0-9._-]，其余字符（含路径分隔符）替换为下划线。 */
    fun safeId(raw: String): String =
        raw.map { if (it.isLetterOrDigit() || it == '.' || it == '-' || it == '_') it else '_' }
            .joinToString("")

    private val MODULE_ID = Regex("^[A-Za-z0-9._-]{1,128}$")

    /**
     * 模块 id 是不是"原样可用"的（KernelSU 的模块 id 就是 `[A-Za-z0-9._-]+`）。
     *
     * 与 [safeId] 的"把危险字符洗掉"不同，这里要的是"要么原样，要么拒绝"：这个字符串会被拼进
     * 以 root 身份执行的 `ksud module enable|disable <id>`，而它来自索引——索引躺在共享存储或
     * 远端 WebDAV 上，谁都能改。洗出一个"看着还行"的 id，等于把一份被改过的索引变成一条以
     * root 执行的命令；只有拒绝执行才是安全的。
     */
    fun isValidModuleId(raw: String): Boolean = MODULE_ID.matches(raw)

    fun moduleArchiveName(moduleId: String, versionCode: Long, timestamp: String): String =
        "$MODULE_PREFIX${safeId(moduleId)}_${versionCode}_$timestamp$MODULE_SUFFIX"

    /**
     * 分区快照归档名，例如 `partition_boot_a_20261019_120000.img`。
     *
     * 名字里带分区名而不是校验和：恢复时"这份东西该刷回哪个分区"必须一眼可见——刷错分区是
     * 真能变砖的，让用户在列表里看到 `boot_a` 比看到一段哈希有用得多。同一分区内容的唯一性
     * 由索引里的 sha256 判（[DuplicatePolicy]），不靠文件名。
     *
     * @param partition 已带槽位后缀的分区名，如 `boot_a`、`init_boot_b`
     * @param compressed 是否 gzip 压缩；扩展名跟着变，恢复时按它决定要不要解压
     */
    fun partitionArchiveName(partition: String, timestamp: String, compressed: Boolean): String {
        val suffix = if (compressed) "$PARTITION_SUFFIX$GZIP_SUFFIX" else PARTITION_SUFFIX
        return "$PARTITION_PREFIX${safeId(partition)}_$timestamp$suffix"
    }

    fun repoConfigArchiveName(timestamp: String): String =
        "${REPO_PREFIX}config_$timestamp$REPO_SUFFIX"

    fun metaFileNameFor(archiveName: String): String = "$archiveName.meta.json"

    /**
     * 外部来源（SAF 导入、索引里的条目）给的文件名，先压成单层再交给后端。
     *
     * 这些字符串会一路走到以 root 身份执行的 shell 命令里，所以只保留最后一段、
     * 并清掉路径分隔符与引号一类的字符——既防目录穿越，也防命令拼接。
     */
    fun safeFileName(raw: String): String {
        val last = raw.substringAfterLast('/').substringAfterLast('\\').trim()
        val cleaned = safeId(last)
        return cleaned.takeIf { it.isNotBlank() && it != "." && it != ".." } ?: IMPORTED_FALLBACK_NAME
    }

    /**
     * 目标文件名已被占用时补一个序号。
     *
     * 时间戳只到秒：同一模块在同一秒内产出不同内容会撞名，直接覆盖会让索引里留下两条
     * 指向同一文件的条目，随后删"旧"条目就把新条目指向的文件一起删掉。
     */
    fun uniqueName(desired: String, taken: Set<String>): String {
        if (desired !in taken) return desired
        val dot = desired.lastIndexOf('.')
        val base = if (dot > 0) desired.substring(0, dot) else desired
        val ext = if (dot > 0) desired.substring(dot) else ""
        var n = 2
        while ("${base}_$n$ext" in taken) n++
        return "${base}_$n$ext"
    }

    /** 管理器设置归档名，例如 `settings_20261128_120000.json`。 */
    fun appSettingsArchiveName(timestamp: String): String =
        "$SETTINGS_PREFIX$timestamp$SETTINGS_SUFFIX"

    /** AI 助手设置归档名，例如 `ai_settings_20261128_120000.json`。 */
    fun aiSettingsArchiveName(timestamp: String): String =
        "$AI_SETTINGS_PREFIX$timestamp$SETTINGS_SUFFIX"

    /**
     * AI 助手聊天记录归档名，例如 `ai_chat_20261128_120000.json.gz`。
     *
     * 和另外三类设置归档不同，聊天记录可以到几十 MB（1000 条会话），所以压一层 gzip 再写：
     * 云端上传和共享目录里的体积都小一个量级。旧版本产出的 `.json` 仍然认。
     */
    fun aiChatArchiveName(timestamp: String): String =
        "$AI_CHAT_PREFIX$timestamp$SETTINGS_SUFFIX$GZIP_SUFFIX"

    fun kindOf(archiveName: String): BackupKind? = when {
        archiveName.startsWith(MODULE_PREFIX) && archiveName.endsWith(MODULE_SUFFIX) -> BackupKind.MODULE
        // 分区快照要先判：它和旧的 boot 归档同为 .img（还可能带 .gz），但前缀不同。
        archiveName.startsWith(PARTITION_PREFIX) &&
            (archiveName.endsWith(PARTITION_SUFFIX) || archiveName.endsWith("$PARTITION_SUFFIX$GZIP_SUFFIX")) ->
            BackupKind.PARTITION
        archiveName.startsWith(BOOT_PREFIX) && archiveName.endsWith(PARTITION_SUFFIX) -> BackupKind.BOOT
        // 三类设置归档共用 .json 后缀，靠前缀区分；AI 前缀先判，避免被宽泛的 settings_ 吃掉。
        // 聊天记录可能是 `.json.gz`（新）或 `.json`（旧），两种都认。
        archiveName.startsWith(AI_CHAT_PREFIX) &&
            (archiveName.endsWith(SETTINGS_SUFFIX) || archiveName.endsWith("$SETTINGS_SUFFIX$GZIP_SUFFIX")) ->
            BackupKind.AI_CHAT
        archiveName.startsWith(AI_SETTINGS_PREFIX) && archiveName.endsWith(SETTINGS_SUFFIX) -> BackupKind.AI_SETTINGS
        archiveName.startsWith(SETTINGS_PREFIX) && archiveName.endsWith(SETTINGS_SUFFIX) -> BackupKind.APP_SETTINGS
        archiveName.startsWith(REPO_PREFIX) && archiveName.endsWith(REPO_SUFFIX) -> BackupKind.REPO_CONFIG
        else -> null
    }

    /** 归档名里是否带 gzip 压缩（恢复时据此决定要不要先解压）。 */
    fun isCompressed(archiveName: String): Boolean = archiveName.endsWith(GZIP_SUFFIX)
}
