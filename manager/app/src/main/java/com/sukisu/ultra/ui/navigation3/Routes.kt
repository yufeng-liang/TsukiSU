package com.sukisu.ultra.ui.navigation3

import android.net.Uri
import android.os.Parcelable
import kotlinx.parcelize.Parcelize
import kotlinx.serialization.Serializable
import com.sukisu.ultra.data.model.RepoColumn
import com.sukisu.ultra.ui.screen.flash.FlashIt
import com.sukisu.ultra.ui.screen.modulerepo.RepoModuleArg
import com.sukisu.ultra.ui.screen.scriptrun.ScriptRunArg
import com.sukisu.ultra.ui.util.FlashItSerializer
import com.sukisu.ultra.ui.util.RepoModuleArgSerializer
import com.sukisu.ultra.ui.util.ScriptRunArgSerializer
import com.sukisu.ultra.ui.util.TemplateInfoSerializer
import com.sukisu.ultra.ui.util.UriSerializer
import com.sukisu.ultra.ui.viewmodel.TemplateViewModel
import top.yukonga.miuix.kmp.nav.core.NavKey

/**
 * Type-safe navigation keys for miuix-nav.
 * Each destination is a NavKey (data object/data class) and can be saved/restored in the back stack.
 */
@Serializable
sealed interface Route : NavKey, Parcelable {
    @Parcelize
    @Serializable
    data object Main : Route

    @Parcelize
    @Serializable
    data object Home : Route

    @Parcelize
    @Serializable
    data object SuperUser : Route

    @Parcelize
    @Serializable
    data object Module : Route

    @Parcelize
    @Serializable
    data object Settings : Route

    @Parcelize
    @Serializable
    data object ProxySettings : Route

    @Parcelize
    @Serializable
    data object About : Route

    @Parcelize
    @Serializable
    data object Donate : Route

    @Parcelize
    @Serializable
    data object Sulog : Route

    
    @Parcelize
    @Serializable
    data class ColorPalette(
        val section: String? = null,
        
        val importUri: String? = null,
    ) : Route

    @Parcelize
    @Serializable
    data object AppearanceOverlay : Route

    @Parcelize
    @Serializable
    data object CustomTexts : Route

    
    @Parcelize
    @Serializable
    data class ThemeStore(
        val themeId: String? = null,
        val sourceBaseUrl: String? = null,
    ) : Route

    
    @Parcelize
    @Serializable
    data object ThemeStoreAdaptiveUpload : Route

    @Parcelize
    @Serializable
    data object ThemeStoreCurrentUpload : Route

    
    @Parcelize
    @Serializable
    data object ThemeStoreSources : Route

    
    @Parcelize
    @Serializable
    data class ThemeAccount(val tab: String? = null) : Route

    
    @Parcelize
    @Serializable
    data object AdaptiveThemeBuilder : Route

    
    @Parcelize
    @Serializable
    data object AppIcon : Route


    @Parcelize
    @Serializable
    data class BackgroundCrop(val sourcePath: String) : Route

    @Parcelize
    @Serializable
    data class DynamicWallpaper(val card: Boolean = false) : Route

    @Parcelize
    @Serializable
    data object AppProfileTemplate : Route

    @Parcelize
    @Serializable
    data class TemplateEditor(
        @Serializable(with = TemplateInfoSerializer::class) val template: TemplateViewModel.TemplateInfo,
        val readOnly: Boolean
    ) : Route

    @Parcelize
    @Serializable
    data class AppProfile(val uid: Int) : Route

    @Parcelize
    @Serializable
    data class Install(@Serializable(with = UriSerializer::class) val preselectedKernelUri: Uri? = null) : Route

    @Parcelize
    @Serializable
    data object InstallGuide : Route

    @Parcelize
    @Serializable
    data class ModuleRepoDetail(@Serializable(with = RepoModuleArgSerializer::class) val module: RepoModuleArg) : Route

    /**
     * 商店专栏详情。
     *
     * 只带专栏 id：整份专栏（话题、证据、长文案）序列化进 Route 受 Binder 体积上限约束，
     * 内容大时导航会抛 TransactionTooLargeException；页面按 id 从仓库列表里取回。
     */
    @Parcelize
    @Serializable
    data class ModuleColumn(val columnId: String) : Route {
        /** 兼容仍按旧方式传整份专栏的调用点：Route 里只保留 id，不保留快照。 */
        constructor(column: RepoColumn) : this(column.id)
    }

    /**
     * 专栏专题的执行向导。
     *
     * 同样只带 id（专栏 + 专题），向导页自己按 id 找回内容；不再把整份专栏塞进导航 key。
     */
    @Parcelize
    @Serializable
    data class ColumnWizard(
        val columnId: String,
        val topicId: String,
        /** 从主页「接着进行」卡片进入时要高亮的步骤 id；直接从专栏进入时为空串。 */
        val highlightStepId: String = "",
    ) : Route

    /**
     * 模块商店。
     *
     * [selectedSourceId] 非空时进入后直接选中该来源（上传页的商店入口用它定位到酷安社区模块）；
     * 为 null 时沿用商店里原有的筛选状态（全部）。
     */
    @Parcelize
    @Serializable
    data class ModuleRepo(val selectedSourceId: String? = null) : Route

    @Parcelize
    @Serializable
    data class Flash(@Serializable(with = FlashItSerializer::class) val flashIt: FlashIt) : Route

    @Parcelize
    @Serializable
    data class ExecuteModuleAction(val moduleId: String, val fromShortcut: Boolean = false) : Route

    @Parcelize
    @Serializable
    data class ScriptRun(@Serializable(with = ScriptRunArgSerializer::class) val arg: ScriptRunArg) : Route

    @Parcelize
    @Serializable
    data class KernelFlash(@Serializable(with = UriSerializer::class) val kernelUri: Uri, val selectedSlot: String?, val kpmPatchEnabled: Boolean, val kpmUndoPatch: Boolean) : Route

    @Parcelize
    @Serializable
    data object Kpm: Route

    
    @Parcelize
    @Serializable
    data class SuSFS(val tab: String? = null): Route

    @Parcelize
    @Serializable
    data object Tool: Route

    @Parcelize
    @Serializable
    data object Backup : Route

    /** 模块上传：列表（收录状态）与身份页在一条路由里，共用状态与 ViewModel。 */
    @Parcelize
    @Serializable
    data object ModuleUpload : Route

    /**
     * 上传表单（整批提交）：独立路由，从列表页进入时走 NavDisplay 的统一转场，
     * 返回时才能有系统**预测性返回**（侧滑跟手露出下面的列表），不再被路由内 BackHandler 吞掉手势。
     * 与列表页共用 activity 作用域的 [com.sukisu.ultra.ui.screen.upload.ModuleUploadViewModel]。
     */
    @Parcelize
    @Serializable
    data object ModuleUploadForm : Route

    /**
     * 上传记录（「我投过什么 / 收录到哪了」）：从列表顶栏头像进入的独立路由。
     *
     * 不再作为 `Route.ModuleUpload` 内部的一个 step：独立路由才能走 NavDisplay 的统一转场
     * （AOSP / MIUIX 风格设置）与系统**预测性返回**（侧滑跟手露出上一页），
     * 而不是被路由内的 BackHandler 吞掉手势。
     */
    @Parcelize
    @Serializable
    data object ModuleUploadHistory : Route

    /** 评论区验证：为点赞/评论换一张评论级令牌（mode=comment），成功后回详情页。 */
    @Parcelize
    @Serializable
    data object CommentVerify : Route

    /** 我的评论：跨模块列出我在模块商店发过的评论（含已删除占位）。 */
    @Parcelize
    @Serializable
    data object MyComments : Route

    @Parcelize
    @Serializable
    data object UmountManager: Route

    
    @Parcelize
    @Serializable
    data object KernelModules : Route

    @Parcelize
    @Serializable
    data object DynamicManagers : Route

    /** 换包名（运行时改安装包名，避开只认包名的检测）。 */
    @Parcelize
    @Serializable
    data object PackageRename : Route

    
    @Parcelize
    @Serializable
    data object Extensions : Route

    
    @Parcelize
    @Serializable
    data object CpuSpoof : Route

    
    @Parcelize
    @Serializable
    data object VersionSpoof : Route

    
    @Parcelize
    @Serializable
    data object AiAssistant : Route

    
    @Parcelize
    @Serializable
    data object AiSettings : Route

    /** AI 设置页里的 MCP 服务器详情；serverId 对应 MCP 服务器配置里的条目 id。 */
    @Parcelize
    @Serializable
    data class McpServerDetail(val serverId: String) : Route

    @Parcelize
    @Serializable
    data object ModuleSettings : Route

    @Parcelize
    @Serializable
    data object RootSecurity : Route

    @Parcelize
    @Serializable
    data object Maintenance : Route

    @Parcelize
    @Serializable
    data class AppHelp(val entryId: String? = null) : Route

    @Parcelize
    @Serializable
    data object FastbootRescue : Route

    @Parcelize
    @Serializable
    data object SafeModeRescue : Route

    @Parcelize
    @Serializable
    data object SettingsSearch : Route
}
