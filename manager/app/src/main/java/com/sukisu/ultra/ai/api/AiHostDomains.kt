package com.sukisu.ultra.ai.api

import android.net.Uri
import androidx.compose.runtime.Immutable

/**
 * 主题商店服务（只读 + 受控写）。
 *
 * 宿主没接入时返回 null，助手侧工具回答「这个宿主版本不支持」。
 * 所有方法都返回已经渲染好的多行文本：这一层不暴露令牌、密码或原始 JSON，
 * 避免凭据随工具结果进入模型上下文。
 */
interface AiThemeStoreService {
    /** 商店地址、登录状态、作者名、已下载数量与历史条数。 */
    suspend fun overview(): String

    /** 目录检索。[query] 为空表示不过滤；[tag] 为空表示全部分类；[sort] 见 [SORTS]。 */
    suspend fun catalog(query: String, tag: String, sort: String, offset: Int, limit: Int): String

    /** 已下载到本机的主题包。 */
    suspend fun downloads(): String

    /** 浏览/下载历史。 */
    suspend fun history(): String

    /** 下载一个主题包到本机；[version] 为空表示最新版。 */
    suspend fun download(
        themeId: String,
        version: String,
        onProgress: (String) -> Unit = {},
    ): String

    /** 删除一个已下载的主题包。 */
    suspend fun deleteDownload(packageId: String): String

    /** 某个主题的评论。 */
    suspend fun comments(themeId: String, offset: Int): String

    /** 发表评论。 */
    suspend fun postComment(themeId: String, body: String): String

    /** 关注 / 取消关注作者。 */
    suspend fun follow(authorHash: String, follow: Boolean): String

    /** 我发布的主题。 */
    suspend fun myThemes(): String

    /** 下架自己发布的主题。 */
    suspend fun withdraw(themeId: String): String

    companion object {
        /** 目录排序方式，与宿主侧一致。 */
        val SORTS = listOf("latest", "hot", "downloads")
    }
}

/** GitHub 代理服务。代理不碰 root，全部是普通设置读写。 */
interface AiProxyService {
    /** 当前模式、固定节点、最近可用节点、节点列表与健康状态。 */
    suspend fun status(): String

    /** 切换模式。[pinnedId] 只在 mode = "pinned" 时使用。 */
    suspend fun setMode(mode: String, pinnedId: String?): String

    /** 重新拉取节点列表并复测，返回新的排序。 */
    suspend fun refresh(): String

    /** 把一条 GitHub 原始地址按当前模式解析成实际请求地址。 */
    suspend fun resolve(url: String): String

    companion object {
        /** 与宿主 ProxyMode 一一对应。 */
        val MODES = listOf("official", "auto", "pinned")
    }
}

/** 管理器设置服务（外观之外的键）。 */
interface AiSettingsService {
    /** 可写键清单，每行「键｜当前值｜一句话说明」。 */
    suspend fun keys(): String

    /** 读一组键；[keys] 为空表示全部。 */
    suspend fun read(keys: List<String>): String

    /** 写一个键。返回回读后的真实值，不是请求值。 */
    suspend fun write(key: String, value: String): String

    /**
     * 结构化判断一个键是否在白名单内。工具层用它拦截未知键，不再匹配返回文本里的
     * 自然语言报错（文案一改就会漏判）；false 表示键不可写，不要走 [write]。
     */
    suspend fun isWritable(key: String): Boolean

    /** 动态壁纸：从用户选中的文件设置，[fps] 只接受 0/24/30/60，[speed] 会被夹到 0.25..2。 */
    suspend fun setDynamicWallpaper(uri: Uri, fps: Int, speed: Float): String

    /** 清除动态壁纸，回到静态背景。 */
    suspend fun clearDynamicWallpaper(): String
}

/** 维护与诊断服务。全部需要 root。 */
interface AiMaintenanceService {
    /** SU 日志开关、文件清单与总大小；SELinux 模式；内核模块黑名单。 */
    suspend fun status(): String

    /** 读一个日志文件，最多 [lines] 行（服务端有上限）。 */
    suspend fun readSuLog(file: String, lines: Int): String

    /** 清空（截断）一个日志文件。 */
    suspend fun cleanSuLog(file: String): String

    /** 删除一个日志文件。 */
    suspend fun deleteSuLog(file: String): String

    /** 打开 / 关闭 SU 日志采集。 */
    suspend fun setSuLogEnabled(enabled: Boolean): String

    /** 切换 SELinux 模式；[permissive] = false 表示回到 enforcing。 */
    suspend fun setSelinuxPermissive(permissive: Boolean): String

    /** 生成诊断报告（bugreport），返回产物目录与文件清单。 */
    suspend fun exportBugreport(): String

    /** 读内核模块黑名单。 */
    suspend fun kernelBlocklist(): String

    /** 写内核模块黑名单（整批替换）。 */
    suspend fun setKernelBlocklist(modules: List<String>): String
}

/** 模块写操作：启用 / 禁用 / 卸载 / action 脚本 / 检查更新。 */
interface AiModuleOpsService {
    /** 单个模块的详细状态与可执行动作。 */
    suspend fun detail(moduleId: String): String

    /** 启用或禁用模块。 */
    suspend fun setEnabled(moduleId: String, enabled: Boolean): String

    /** 卸载模块。 */
    suspend fun uninstall(moduleId: String): String

    /** 运行模块的 action 脚本，返回输出。 */
    suspend fun runAction(moduleId: String): String

    /** 检查模块更新，返回可更新清单。 */
    suspend fun checkUpdates(): String
}

/**
 * 内核模块（松散 .ko）服务：安装到 /data/adb/kmods、按 ksud 的清单加载、卸载与开机加载。
 *
 * 与 [AiModuleOpsService] 的区别：那一边管的是 Magisk 风格的模块目录，这一边管的是
 * 单个内核模块文件；两边互不影响，权限也分开（MODULE_DATA / MODULE_OPS）。
 */
interface AiKernelModuleService {
    /** 内核版本、ksud 路径、已安装模块、依赖、加载状态与内核黑名单。 */
    suspend fun list(): String

    /** 安装一个用户选中的 .ko（或包含 .ko 的 zip）。[name] 为空时使用模块自身声明的名字。 */
    suspend fun install(
        uri: Uri,
        name: String?,
        method: String?,
        command: String?,
        bootStage: String?,
        loadNow: Boolean,
        params: String?,
    ): String

    /** 修改已安装模块的加载方式、命令、参数或开机阶段。[reload] 表示改完立即重新加载。 */
    suspend fun update(
        name: String,
        method: String?,
        command: String?,
        params: String?,
        bootStage: String?,
        reload: Boolean,
    ): String

    /** 立即加载一个已安装模块。 */
    suspend fun load(name: String): String

    /** 立即卸载一个已加载模块（不删除文件）。 */
    suspend fun unload(name: String): String

    /** 删除管理器接管的模块（文件 + 清单）；未接管的模块只卸载。 */
    suspend fun remove(name: String): String
}

/** 换包名服务。最高危域：名字写错会让已安装的 App 与数据失联。 */
interface AiPackageRenameService {
    /** 当前包名、可用状态、上一次改名记录。 */
    suspend fun status(): String

    /** 执行改名。[packageName] 必须是合法且未被占用的包名。 */
    suspend fun rename(packageName: String): String
}

/** 模块刷入的阶段。 */
enum class AiModuleFlashPhase { DOWNLOADING, FLASHING, SUCCESS, FAILED, CANCELLED }

/**
 * 一次模块刷入的快照。
 *
 * 聊天页的进度卡片与全屏浮层都只读这个对象：它由宿主侧的后台任务持续更新，
 * 通过 [AiModuleFlashService.observe] 推给界面，所以用户切走再回来看到的还是同一份状态。
 */
// 标成 @Immutable：它每推一次日志就是一个新实例，声明不可变后 Compose 才能
// 对「内容相同的实例」跳过重组，而不是一律按不稳定参数重绘整块卡片。
@Immutable
data class AiModuleFlashState(
    val id: String,
    val phase: AiModuleFlashPhase,
    /** 展示用名字，通常是 zip 文件名。 */
    val displayName: String,
    /** 下载进度 0-100；非下载阶段为 100。 */
    val progress: Int = 0,
    /** 脚本 stdout 尾部（已截断），供卡片与浮层展示。 */
    val text: String = "",
    /**
     * 脚本输出里出现「按音量键选择」之类的提示时为 true。
     * 卡片据此高亮提醒用户去按键——按键本身由脚本直接读 /dev/input，不经过 App。
     */
    val awaitingKey: Boolean = false,
    val exitCode: Int = 0,
    val error: String = "",
    /** 刷入成功但模块目录里没有 update 标记：需要重启才生效。 */
    val needsReboot: Boolean = false,
    /** 从 zip 的 module.prop 里读到的模块 id；读不到时为空串。 */
    val moduleId: String = "",
    val startedAt: Long = 0,
    val finishedAt: Long = 0,
) {
    val isRunning: Boolean
        get() = phase == AiModuleFlashPhase.DOWNLOADING || phase == AiModuleFlashPhase.FLASHING
}

/**
 * 刷入请求被拒绝（不是失败）。
 *
 * 典型场景是直链判定不通过：网盘链接需要登录态，助手无法自动下载。
 * 消息本身是给模型看的行动指引，工具层原样回给模型，不加 "Error:" 前缀。
 */
class AiModuleFlashRejected(message: String) : Exception(message)

/**
 * 「卸载残留」的结果。
 *
 * 返回结构化字段而不是一段英文，是为了让聊天页按当前语言拼提示：
 * 宿主层只说发生了什么，界面层决定怎么说。
 */
/**
 * 模块包的静态预检结果。
 *
 * [scannedFiles] 为 0 表示包里没有可读脚本（纯资源包），这不代表可疑，只代表没东西可扫。
 * [confidence] 是 0-100 的粗估，用来在确认卡上给用户一个量级，不是安全评级。
 */
data class AiModuleScanResult(
    val suspicious: Boolean = false,
    val confidence: Int = 0,
    val findings: List<String> = emptyList(),
    val scannedFiles: Int = 0,
    val unreadable: String = "",
)

data class AiModuleCleanupResult(
    val moduleId: String,
    /** 删掉了 /data/adb/modules_update 里刷入中途失败留下的半成品目录。 */
    val removedPendingDir: Boolean = false,
    /** 给已装进 /data/adb/modules 的模块打了 remove 标记，重启后消失。 */
    val markedInstalledForRemoval: Boolean = false,
    /** 给模型看的英文细节，含每一步的绝对路径与结果。 */
    val detail: String = "",
    /** root 命令真的失败了；目录本来就不存在不算失败。 */
    val failed: Boolean = false,
) {
    /** 有东西被改动了（删目录或打标记）。 */
    val changed: Boolean get() = removedPendingDir || markedInstalledForRemoval
}

/**
 * 模块源解析结果：确认卡要在用户点「允许」之前就把这些东西摆出来。
 *
 * 以前确认卡只有用户原话（「module: A」），解析出的模块 id、来源仓库、版本、下载主机
 * 与体积全在确认之后才知道，用户等于在盲签：说「A」实际可能装的是名字里含 A 的另一个模块。
 */
data class AiModuleFlashPreview(
    /** 索引里的模块 id，最终会与 zip 内 module.prop 的 id 对照。 */
    val moduleId: String,
    /** 模块显示名，用于确认卡标题。 */
    val moduleName: String,
    /** 命中的来源仓库名；索引没给源名时为空串。 */
    val sourceName: String = "",
    /** 选中的 release 版本（tag 或 name）；源只给最新版时可能是空串。 */
    val version: String = "",
    /** 下载地址的主机名，确认卡据此让用户看清包是从哪台机器上取的。 */
    val downloadHost: String = "",
    /** 源声明的 zip 体积；0 表示源没给。 */
    val sizeBytes: Long = 0,
    /** 源声明的 SHA-256；空表示没有。 */
    val sha256: String = "",
    /** 按名字「包含」匹配到的（不是 id 或名字全等），卡面要显式标注。 */
    val looseMatch: Boolean = false,
    /** 建议的展示名（模块名 + 版本），工具层直接拿来当任务名。 */
    val displayName: String = "",
)

/**
 * 模块刷入服务。
 *
 * 刷入执行器在 :app 里（ksud 只有 app 能调），所以 :ai 侧只能通过这个契约反向调用。
 * 所有方法都返回已经渲染好的文本，这一层不暴露原始 JSON 或令牌。
 */
interface AiModuleFlashService {
    /** 当前（或最近一次）刷入任务快照；null 表示从没有过任务。 */
    fun current(): AiModuleFlashState?

    /** 订阅状态变化；返回值用于退订。 */
    fun observe(listener: (AiModuleFlashState?) -> Unit): AutoCloseable

    /**
     * 启动一次「本机文件」刷入，立刻返回任务 id。
     *
     * [uri] 可为 content:// 或 file://；[rawPath] 是用户直接给出的绝对路径。
     * 两者至少给一个，都为空时抛 [AiModuleFlashRejected]。
     */
    suspend fun startLocal(uri: Uri?, rawPath: String?, displayName: String): String

    /**
     * 只做预检，不刷入：判断这个 zip 是不是模块包、脚本里有没有典型的危险动作。
     *
     * 工具层在弹确认卡之前调用它，把结论写进卡面；[rawPath] 与 [uri] 至少给一个。
     * 读不出来时返回带 [AiModuleScanResult.unreadable] 的结果，而不是抛异常。
     */
    suspend fun scanLocal(uri: Uri?, rawPath: String?): AiModuleScanResult

    /**
     * 启动一次「直链下载后刷入」，立刻返回任务 id。
     *
     * 判定不通过（网盘、非 zip、体积异常等）时抛 [AiModuleFlashRejected]。
     */
    suspend fun startUrl(url: String, displayName: String): String

    /**
     * 启动一次「从已启用模块源下载后刷入」，立刻返回任务 id。
     *
     * [module] 是模块 id 或模块名，宿主在用户已启用的模块源里按 id、再按名字匹配；
     * [version] 为空表示取该模块最新一个有下载地址的 release。
     * 找不到模块、源里没有可下载资产、或下载地址判定不通过时抛 [AiModuleFlashRejected]。
     */
    suspend fun startRepo(module: String, version: String?, displayName: String): String

    /**
     * 只解析不下载：在已启用的模块源里找到模块、挑出版本与资产，把要装的东西交给确认卡。
     *
     * 工具层在弹确认卡之前调它，卡面因此能写出模块真名、id、来源、版本、下载主机与体积；
     * 用户看到的就是将要装的那个包，而不是自己刚说的一句话。
     *
     * 找不到、多个候选、只有网盘链接时抛 [AiModuleFlashRejected]，消息直接给模型当行动指引。
     * 同一模块短时间内重复解析会复用缓存，避免「预览一次、启动再查一次」打两遍源。
     */
    suspend fun previewRepo(module: String, version: String?): AiModuleFlashPreview

    /** 等任务结束，返回给模型的结果摘要。 */
    suspend fun await(id: String): String

    /** 取消下载阶段的任务；已进入刷入阶段返回 false。 */
    fun cancel(id: String): Boolean

    /** 刷入失败后卸载残留模块：清 modules_update 半成品目录，并给已安装的模块打 remove 标记。 */
    suspend fun uninstallResidue(moduleId: String): AiModuleCleanupResult

    /** 用户是否勾选了「优先软重启」；卡片按钮文字与 [reboot] 的行为都跟它走。 */
    fun softRebootPreferred(): Boolean

    /** 重启设备，软/硬由 [softRebootPreferred] 决定。 */
    suspend fun reboot(): String
}
