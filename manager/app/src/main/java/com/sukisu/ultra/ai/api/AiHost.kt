package com.sukisu.ultra.ai.api

import android.content.Context
import android.net.Uri
import java.io.File

/**
 * Stable integration surface shared by the host application and the optional
 * AI library.
 *
 * The host only compiles against this module. The full assistant is an AAR
 * discovered at runtime through [AiFeatureBridge]; when it is absent the host
 * still builds and every AI entry stays hidden.
 */
interface AiHost {
    val context: Context

    
    fun isBackgroundImageActive(): Boolean

    
    fun cardBackgroundAlpha(): Float

    
    fun avatarDrawables(): AiAvatarDrawables?

    
    fun showAiHomeCard(): Boolean

    
    fun registerShowAiHomeCardListener(listener: () -> Unit): AutoCloseable

    
    suspend fun executeRootShell(command: String): AiShellOutput

    val environment: AiEnvironmentService
    val theme: AiThemeService
    val extensions: AiExtensionsService
    val superuser: AiSuperuserService
    val modules: AiModuleService
    val features: AiFeatureService
    val themeImages: AiThemeImageService

    /**
     * 「隐藏环境」专栏执行服务。
     *
     * 宿主没接入专栏时返回 null（旧版本宿主），助手侧工具会直接回答「这个宿主版本不支持」。
     */
    val column: AiColumnService? get() = null

    /**
     * 备份与恢复服务。
     *
     * 和专栏一样：宿主没接入时返回 null（旧版本宿主），助手侧工具直接回答「这个宿主版本不支持」。
     */
    val backup: AiBackupService? get() = null

    /** 主题商店（目录、下载、评论、关注、我的主题）。宿主没接入时为 null。 */
    val themeStore: AiThemeStoreService? get() = null

    /** GitHub 代理。宿主没接入时为 null。 */
    val proxy: AiProxyService? get() = null

    /** 外观之外的管理器设置。宿主没接入时为 null。 */
    val settings: AiSettingsService? get() = null

    /** 维护与诊断（SU 日志、SELinux、诊断报告、内核模块黑名单）。宿主没接入时为 null。 */
    val maintenance: AiMaintenanceService? get() = null

    /** 模块写操作（启用/禁用/卸载/action/检查更新）。宿主没接入时为 null。 */
    val moduleOps: AiModuleOpsService? get() = null

    /** 内核模块（松散 .ko）的安装、加载、卸载与开机加载控制。宿主没接入时为 null。 */
    val kernelModules: AiKernelModuleService? get() = null

    /** 换包名。宿主没接入时为 null。 */
    val packageRename: AiPackageRenameService? get() = null

    /** 模块刷入（本机文件、直链下载、重启）。宿主没接入时为 null。 */
    val moduleFlash: AiModuleFlashService? get() = null
}

data class AiAvatarDrawables(
    val iconRes: Int,
    val foregroundRes: Int,
)

data class AiShellOutput(
    val output: String,
    val exitCode: Int,
    val timedOut: Boolean = false,
)


interface AiNavigationTarget {
    val settingsFocus: AiSettingsTarget? get() = null
}

data class AiOpenPageResult(
    val text: String,
    val target: AiNavigationTarget? = null,
    val title: String? = null,
)

data class AiThemeImageResult(
    val displayPath: String,
    val themePath: String,
    val target: String,
)

data class GithubModuleAsset(
    val repo: String,
    val tag: String,
    val name: String,
    val size: Long,
    val url: String,
    val sha256: String?,
)


data class AiEnvironmentScopes(
    val root: Boolean,
    val superuser: Boolean,
    val superuserRootControl: Boolean,
    val superuserTemporaryRoot: Boolean,
    val superuserSwitch: Boolean,
    val modules: Boolean,
    val extensions: Boolean,
    val web: Boolean,
    val theme: Boolean,
    val includeContext: Boolean,
)

interface AiEnvironmentService {
    suspend fun snapshot(scopes: AiEnvironmentScopes, force: Boolean = false): String
}


interface AiThemeService {
    suspend fun read(): String
    fun optionsJson(): String
    fun customTextKeysJson(): String
    suspend fun summaryJson(): String
    suspend fun set(key: String, value: String): String
    suspend fun setCustomText(key: String, text: String): String
    suspend fun resetAppearance(): String
    suspend fun resetAllCustomTexts(): String
    suspend fun clearThemeImage(target: String): String
    suspend fun exportThemePackage(uri: Uri): String
    suspend fun shareThemePackage(): String
}


interface AiExtensionsService {
    suspend fun readOverview(): String
    suspend fun capabilities(): String
    suspend fun toggleExtension(name: String, enabled: Boolean): String
    suspend fun setVersionSpoof(
        version: String? = null,
        full: String? = null,
        uapi: String? = null,
        hideWarning: Boolean? = null,
        reset: Boolean = false,
    ): String

    suspend fun setCpuSpoof(
        cpus: List<Int>,
        midr: String,
        bogomips: Int = 0,
        hwcap: String = "",
        hwcap2: String = "",
    ): String

    suspend fun umount(action: String, path: String? = null, flags: Int = -1): String
    suspend fun dynamicManager(action: String, enabled: Boolean? = null, name: String? = null): String
    suspend fun kpm(
        action: String,
        name: String? = null,
        path: String? = null,
        args: String? = null,
        embed: Boolean = false,
        enabled: Boolean? = null,
        stage: String? = null,
        order: Int? = null,
        config: String? = null,
        apply: Boolean = false,
    ): String

    suspend fun susfs(action: String, enabled: Boolean? = null): String
    suspend fun susfsConfigRead(): String
    suspend fun susfsConfigSet(
        action: String,
        enabled: Boolean? = null,
        uname: String? = null,
        buildTime: String? = null,
        path: String? = null,
        newPath: String? = null,
        packageName: String? = null,
        oldConfig: String? = null,
        configFields: String? = null,
        packages: List<String> = emptyList(),
        fileUri: Uri? = null,
    ): String
}


interface AiSuperuserService {
    suspend fun capabilities(): String
    suspend fun readApps(limit: Int = 50, includeDenied: Boolean = false): String
    suspend fun appInfo(packageName: String? = null, uid: Int? = null): String
    suspend fun setRoot(packageName: String?, uid: Int?, enabled: Boolean): String
    suspend fun setTemporaryRoot(
        packageName: String?,
        uid: Int?,
        seconds: Long?,
        untilReboot: Boolean,
        revoke: Boolean,
    ): String

    suspend fun setGlobalSu(mode: String): String
}


interface AiModuleService {
    suspend fun installedModules(limit: Int = 80): String
    fun moduleCapabilities(): String
    suspend fun search(query: String?, limit: Int = 8): String
    suspend fun install(moduleId: String, version: String? = null, onProgress: (String) -> Unit = {}): String
    suspend fun installGithubAsset(asset: GithubModuleAsset, onProgress: (String) -> Unit = {}): String
}


interface AiFeatureService {
    suspend fun entriesJson(rootProbeAllowed: Boolean = true, extensionReadAllowed: Boolean = true): String
    suspend fun openPage(
        id: String,
        rootProbeAllowed: Boolean = true,
        extensionReadAllowed: Boolean = true,
        allowSuperuserRead: Boolean = true,
        packageName: String? = null,
        uid: Int? = null,
        moduleId: String? = null,
        section: String? = null,
        tab: String? = null,
        columnId: String? = null,
        topicId: String? = null,
    ): AiOpenPageResult
}

/**
 * Theme image storage. Image generation/editing stays in the optional library;
 * the host only stores the resulting files and exposes the current slots.
 */
interface AiThemeImageService {
    suspend fun applyToTheme(source: File, target: String): AiThemeImageResult
    suspend fun setFromUri(uri: Uri, target: String): AiThemeImageResult
    fun currentThemeImage(target: String): File?
    fun shareImages(files: List<File>, title: String): Boolean
}

/**
 * 「隐藏环境」专栏的执行契约。
 *
 * 只读动作（[overview]/[status]/[checks]）直接把结果拼成模型可读文本返回；写动作（[runStep]/[reboot]/
 * [rollback]）由宿主负责「先问用户、再执行」，助手侧只按 [AiColumnOutcome] 播报结果。
 *
 * 文本化而不是结构化，是为了让这个模块保持零依赖：专栏文档模型留在宿主应用里，
 * 助手库不需要跟着它升级。
 */
interface AiColumnService {
    /** 专栏 + 专题清单（档位、风险、步骤数、是否要密钥）。 */
    suspend fun overview(): String

    /** 进度账本 + 「重启后待继续」标记。 */
    suspend fun status(): String

    /** 12 项只读自检的红绿结果。 */
    suspend fun checks(): String

    /** 单个专题的步骤清单（id/标题/类型/是否可选/是否需要确认）。 */
    suspend fun steps(columnId: String, topicId: String): String

    /**
     * 执行一步；重启步骤会被拒绝，要走 [reboot]。
     *
     * [force] 是「重做 / 覆盖」：设备上已有的文件会被真的改写一遍，同时跳过顺序保护；
     * [optIn] 对应步骤上的「需勾选」，必须由用户明确同意后传 true。
     */
    suspend fun runStep(
        columnId: String,
        topicId: String,
        stepId: String,
        force: Boolean = false,
        optIn: Boolean = false,
    ): AiColumnOutcome

    /**
     * 重启后的接续：把重启那一步补记为完成、清掉「待继续」标记，并返回下一步是哪一步。
     *
     * 只做记账，不替用户跑下一步——设计上是被动接续，用户说「继续」之后助手才调用它。
     */
    suspend fun resume(columnId: String, topicId: String): AiColumnOutcome

    /** 用户回报「这一步我自己做完了」时补记完成；只记账，不执行任何命令。 */
    suspend fun markDone(columnId: String, topicId: String, stepId: String): AiColumnOutcome

    /** 给确认卡用的一句话：这一步到底会改什么（标题 + kind + 命令/写入路径）。 */
    suspend fun stepBrief(columnId: String, topicId: String, stepId: String): String

    /**
     * 审批策略要用的事实；拿不到时返回 null（调用方退回「每步都问、且不许记住」）。
     *
     * [AiColumnStepFacts.planDigest] 是当前索引版本下整个专题正文的摘要，用来把
     * 「本次请求始终允许」限制在**用户真正看过的那一版内容**上。
     */
    suspend fun stepFacts(columnId: String, topicId: String, stepId: String): AiColumnStepFacts?

    /** 写续跑标记后重启设备。返回后进程可能随时被杀。 */
    suspend fun reboot(columnId: String, topicId: String, stepId: String): AiColumnOutcome

    /** 逆序撤销该专题本次的改动。 */
    suspend fun rollback(columnId: String, topicId: String): AiColumnOutcome

    /** 记下用户选的档位（专题 id）；返回给用户看的一句话。 */
    fun selectTier(columnId: String, topicId: String, tier: String): String

    /** 读回档位偏好；没选过为 null。 */
    fun selectedTier(columnId: String, topicId: String): String?
}

/** 一步的审批事实：谁能批量放行、谁必须逐步确认。 */
data class AiColumnStepFacts(
    val stepId: String,
    val title: String,
    val kind: String,
    /** 命令 / 配置写入 / 带 confirm / 需勾选：每步都要真人点。 */
    val needsOwnConfirmation: Boolean,
    /** installapp / askuser：用户自己动手，助手不执行命令。 */
    val userAction: Boolean,
    val optIn: Boolean,
    /** 专题正文摘要（16 位），索引一改就变。 */
    val planDigest: String,
    /** 专题里可见步骤数。 */
    val topicSteps: Int,
    /** 其中可以走批量授权的常规步骤数。 */
    val routineSteps: Int,
    /** 这些常规步骤的标题：确认卡列出来，用户才知道「批量」放行的是哪几步。 */
    val routineTitles: List<String>,
)

/** 一步执行的结果：给模型看的文本 + 两个必须由调用方处理的状态位。 */
data class AiColumnOutcome(
    val text: String,
    /** 这一步是否成功（NEEDS_USER / 失败都是 false）。 */
    val ok: Boolean = false,
    /** 这一步要用户自己在设备上做，模型必须停下来问结果。 */
    val needsUser: Boolean = false,
    /** 已经发出重启命令，进程随时会死。 */
    val rebooting: Boolean = false,
)

/**
 * 备份与恢复服务：模块归档、分区快照、仓库配置、管理器设置、AI 设置、AI 聊天六种类别，本机与云端两个来源。
 *
 * 约定与专栏一致：只返回模型可读文本，宿主的备份模型类型不出现在这个接口里；
 * 审批（确认卡、能力开关）在助手侧的 AiTools 里做，这一层只负责「把闸门事实说清楚」和「真的执行」。
 */
interface AiBackupService {
    /** 备份页概览：云端是否已配置、各来源各类别的条目数、当前内核版本。 */
    suspend fun overview(): String

    /** 列出某个来源下某一类归档。origin 取 local/cloud，kind 取 module/partition/repo/settings/ai_settings/ai_chat。 */
    suspend fun list(origin: String, kind: String): String

    /**
     * 恢复前的闸门事实：条目名、大小、sha256、分区尺寸与内核版本比对。
     *
     * 分区条目必须把 partitionSizeBytes 与当前 blockdev 尺寸、kernelRelease 与 uname -r 都摆出来；
     * KMI 不一致也要照实写出两个版本号——由用户在确认卡上自己决定，不在这里硬拒。
     *
     * [mode] 是恢复方式（merge/overwrite，见数据层 RestoreMode），决定「这一下会怎么覆盖本机」，
     * 必须原样写进确认卡：用户是要看着后果点确认的，不是点完再发现。
     */
    suspend fun inspect(
        origin: String,
        kind: String,
        entryId: String,
        mode: String = "merge",
    ): String

    /**
     * 执行备份。origins 为 local/cloud 的子集，selected 为空表示该类别的全部条目。
     *
     * [onProgress] 在每个阶段回调一句面向用户的中文进度（收集清单 → 打包 → 写本机 → 写云端 → 收尾），
     * 助手侧把它转成工具执行中的可见提示；实现方按需调用，不调用也不影响结果。
     */
    suspend fun backup(
        kinds: List<String>,
        origins: List<String>,
        selected: List<String> = emptyList(),
        onProgress: (String) -> Unit = {},
    ): String

    /** 执行恢复；[onProgress] 语义同 [backup]。 */
    suspend fun restore(
        origin: String,
        kind: String,
        entryId: String,
        mode: String = "merge",
        onProgress: (String) -> Unit = {},
    ): String

    /** 删除归档；[onProgress] 语义同 [backup]。 */
    suspend fun delete(
        origin: String,
        kind: String,
        entryIds: List<String>,
        onProgress: (String) -> Unit = {},
    ): String

    /**
     * 从用户选中的文件导入归档，返回识别出的类别（归档名里带身份，可能与传入的 kind 不同）；
     * [onProgress] 语义同 [backup]。
     */
    suspend fun importSaf(
        uri: Uri,
        kind: String,
        onProgress: (String) -> Unit = {},
    ): String

    /** 自动备份现状：三个开关与最近一次自动备份记录（只读，不产生副作用）。 */
    suspend fun autoStatus(): String

    /**
     * 修改自动备份开关，[afterInstall]/[local]/[cloud] 为 null 表示该项保持原样。
     *
     * 改完必须回读一遍并返回新的状态，让模型看到的是真实生效值而不是请求值。
     */
    suspend fun autoConfigure(
        afterInstall: Boolean?,
        local: Boolean?,
        cloud: Boolean?,
    ): String

    /**
     * 云端备份配置现状（只读）：是否启用、WebDAV 地址、远端目录、是否已存凭据。
     *
     * 地址必须脱敏到只剩 scheme + host，绝不输出账号、密码或令牌；这一层不提供写入，
     * 凭据只能由用户在设置页填写。
     */
    suspend fun cloudStatus(): String
}
