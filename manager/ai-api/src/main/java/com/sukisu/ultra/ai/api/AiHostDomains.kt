package com.sukisu.ultra.ai.api

import android.net.Uri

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
