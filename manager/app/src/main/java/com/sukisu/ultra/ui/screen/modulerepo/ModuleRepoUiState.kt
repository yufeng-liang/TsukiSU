package com.sukisu.ultra.ui.screen.modulerepo

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.res.stringResource
import com.sukisu.ultra.R
import com.sukisu.ultra.data.model.RepoColumn
import com.sukisu.ultra.data.model.RepoModule
import com.sukisu.ultra.data.repository.RepoSource
import com.sukisu.ultra.ui.component.SearchStatus
import com.sukisu.ultra.ui.navigation3.Route

enum class RepoSort {
    UPDATED,
    CREATED,
    NAME,
    STARS,
}

data class ModuleRepoUiState(
    val isRefreshing: Boolean = false,
    /** True once a fetch has settled, so an empty list stops reading as "still loading". */
    val hasLoadedOnce: Boolean = false,
    val sortOrder: RepoSort = RepoSort.UPDATED,
    val offline: Boolean = false,
    val modules: List<RepoModule> = emptyList(),
    /**
     * 当前展示的模块列表来自本地磁盘快照，而不是本次网络成功的结果（[RepoIndexCache]）。
     *
     * 快照只用于「先有内容可看」：它不代表本次网络拉取成功，下一次进页面 / 刷新仍会继续
     * 尝试网络，成功后 [indexCached] 置 false、[indexCachedAt] 更新为本次时间。
     */
    val indexCached: Boolean = false,
    /** 磁盘快照的保存时间（epoch 毫秒）；0 表示当前列表不是缓存。 */
    val indexCachedAt: Long = 0L,
    /**
     * 点赞数覆盖：key = moduleId，value = 服务端回的计数。
     *
     * 索引里的 likes 只是拉列表那一刻的快照；点赞成功后用这个覆盖立即刷新卡片底栏，
     * 不必为一次点赞重拉整张列表。
     */
    val likeOverrides: Map<String, Int> = emptyMap(),
    /**
     * 我点过赞的模块（列表卡片的红心底色）。
     *
     * 列表页不为每张卡片单独发查询：`GET /likes` 是按单个 module_id 查的接口，
     * 一屏十几张卡片就是十几次往返，移动网络下不划算，而商店列表也不带令牌语义
     * 之外的「我」信息。所以这里保留两个来源：本次会话内点击产生的即时反馈，
     * 以及详情页评论区用 [ModuleCommentsViewModel.refreshLikeState] 拉到的准数
     * （查到的结果会经 [ModuleComments] 的缓存回填到列表卡片，见 ModuleRepoViewModel.applyCachedLikeStates）。
     *
     * 冷启动、且没进过任何详情页时列表仍只有索引计数与「未点」：这是刻意取舍，
     * 一屏十几张卡片逐个查 `GET /likes` 的往返成本比首屏少一个红心更贵。
     */
    val likedModuleIds: Set<String> = emptySet(),
    /**
     * 点赞接口 404 的模块：`/likes` 只对已被收录的模块开放，未收录时网页端也不显示点赞。
     * 卡片据此把点赞控件整块收起，不再让用户点一个注定失败的按钮（A8 的点赞侧语义）。
     */
    val unsupportedLikeIds: Set<String> = emptySet(),
    /**
     * 专栏数据，来自索引仓的 `json/columns.json`，按 `order` 排好序。
     *
     * 空表示还没拉到或拉不到。专栏是可选内容：空的时候界面整块隐藏专栏区，不留空占位，也不报错。
     */
    val columns: List<RepoColumn> = emptyList(),
    /**
     * 专栏成功拿到过一次。
     *
     * 只在成功时置 true：失败的请求留给下一次刷新重试，而成功之后同一次会话里不再重复拉——
     * 专栏内容随索引发布，不会比模块列表变得更快。
     */
    val columnsLoaded: Boolean = false,
    /**
     * 当前展示的专栏来自本地缓存，而不是本次网络成功的结果。
     *
     * 缓存只用于「先有内容可看」：它不把 [columnsLoaded] 置 true，下一次进页面/刷新仍会继续
     * 尝试网络，成功后 [columnsLoaded] 与 [columnsCached] 再相应更新。界面判断「有没有数据
     * 可显示」看 [columns] 是否为空即可，不需要把本字段算进加载态。
     */
    val columnsCached: Boolean = false,
    /**
     * 最近一次专栏请求失败了。
     *
     * 失败本身仍然静默（不写 [error]、不弹提示），但要让专栏区留一行「没加载出来 + 重试」：
     * 之前整块隐藏，用户看到的就是「专栏卡片凭空消失了」，还以为是版本回退。
     */
    val columnsFailed: Boolean = false,
    val searchStatus: SearchStatus = SearchStatus(""),
    val searchResults: List<RepoModule> = emptyList(),
    /**
     * 本机已安装模块：key = 模块 id，value = 本地 versionCode。
     *
     * 商店卡片据此回显「已安装 / 可更新」；索引版本号大于本地即判可更新。本地 versionCode
     * 缺省为 0 的回落比较由本地模块列表那一侧负责，这里只做数值比较。
     */
    val installedModules: Map<String, Long> = emptyMap(),
    val error: Throwable? = null,
    val sources: List<RepoSource> = emptyList(),
    /**
     * 商店页顶部的来源筛选：null 表示「全部」，否则只看这个源的模块。
     *
     * 存 id 不存名字：名字可以重复、也可以被用户改掉。**不落盘**——每次进商店都从「全部」
     * 开始，记住筛选只会让下次进来先看见一片空（那个源这次恰好失败时就更是了）。
     */
    val selectedSourceId: String? = null,
    val sourceErrors: Map<String, String> = emptyMap(),
    /**
     * 本次抓取结果里被用户手动关掉的失败通知（按通知里那条消息记）。下一次抓取结果落到状态里时
     * 会清空：关掉针对的是这一次的失败，不代表以后都不想看见。
     */
    val dismissedSourceErrors: Set<String> = emptySet(),
    val isAddingSource: Boolean = false,
    /** The address being added, so the candidate row it came from can show that it is in flight. */
    val addingSourceUrl: String? = null,
    /** 最近一次新增成功的地址：对话框据此在成功后清空输入框，失败时把用户填的内容留在原处。 */
    val lastAddedSourceUrl: String? = null,
    /** Known repositories offered for one-tap adding, most modules first. */
    val candidates: List<RepoCandidateUi> = emptyList(),
    /**
     * 用户是否已勾过免责说明的"不再提示"。false 时每次进入本页都要弹一次（见
     * [com.sukisu.ultra.data.repository.ModuleRepoDisclaimerPrefs]）。
     */
    val disclaimerAccepted: Boolean = false,
)

/**
 * A candidate repository as the dialog shows it: [moduleCount] is a snapshot taken when the list
 * was last reviewed, and [isAdded] hides the add action for a repository that is already
 * configured, under any of the addresses that reach it.
 */
@Immutable
data class RepoCandidateUi(
    val name: String,
    val url: String,
    val moduleCount: Int,
    val isAdded: Boolean,
)

@Immutable
data class ModuleRepoActions(
    val onBack: () -> Unit,
    val onRefresh: () -> Unit,
    val onSearchTextChange: (String) -> Unit,
    val onClearSearch: () -> Unit,
    val onSearchStatusChange: (SearchStatus) -> Unit,
    val onSetSortOrder: (RepoSort) -> Unit,
    /** 切换来源筛选；null 是「全部」。 */
    val onSelectSource: (String?) -> Unit,
    val onOpenRepoDetail: (RepoModule) -> Unit,
    /**
     * 与 [onOpenRepoDetail] 完全同一个构造器产出的目标路由。
     *
     * 一镜到底的源卡片需要用它绑定 navTransitionSource：route 值必须与真正 push 进栈的
     * Route.ModuleRepoDetail 逐字段相等，否则返回时找不到锚点。
     */
    val detailOneShotRoute: (RepoModule) -> Route.ModuleRepoDetail,
    /** 列表卡片底栏的点赞/取消：点赞是模块维度，入口放在商店列表而不是评论页。 */
    val onToggleLike: (RepoModule) -> Unit,
    /** [name] is the display name to store, or null to derive one from the address. */
    val onAddSource: (url: String, name: String?) -> Unit,
    /** 打开「管理商店源」弹窗时调用：刷新候选源的实时模块数（失败静默保留快照数）。 */
    val onRefreshCandidateCounts: () -> Unit,
    val onRemoveSource: (String) -> Unit,
    val onSetSourceEnabled: (String, Boolean) -> Unit,
    /** 把用户删掉的「酷安社区模块」源放回列表（恢复后仍是关闭状态）。 */
    val onRestoreCoolapkSource: () -> Unit,
    val onRenameSource: (String, String) -> Unit,
    /** 关掉一条失败通知；参数是通知里显示的那条失败消息。 */
    val onDismissSourceError: (String) -> Unit,
    /** 用户点开某个专栏：进专栏详情页。 */
    val onOpenColumn: (RepoColumn) -> Unit,
    /** 用户在免责说明里勾了"不再提示"：落盘，之后不再弹。不勾则不必调用，下次进入仍会弹。 */
    val onDisclaimerAccepted: () -> Unit,
)

@Immutable
data class ModuleRepoDetailUiState(
    val module: RepoModuleArg,
    val readmeHtml: String?,
    val readmeLoaded: Boolean,
    val detailReleases: List<ReleaseArg>,
    val webUrl: String,
    val sourceUrl: String,
    /**
     * 详情请求本身失败了（网络不可达、文档抓不下来或解析失败）。
     *
     * 失败与「内容为空」必须分开：失败时 README/RELEASES 页画错误卡 + 重试按钮，
     * 不能把失败兜底成「暂无 README / 没有可安装压缩包」这种空态文案。
     */
    val failed: Boolean = false,
    /**
     * Markdown 相对图片/链接的基地址：注册表用站点根，MMRL 用源码仓库根。
     * null 表示没有可推导的基地址，相对链接原样保留。
     */
    val readmeBaseUrl: String? = null,
)

/**
 * 版本页该不该说"这个仓库没有可安装的包"。
 *
 * 两个来源都要看：MMRL 与 KernelSU 数组索引的 releases 在列表阶段就有了（[RepoModuleArg.releases]），
 * 而注册表索引根本不带下载地址，它的是打开页面之后才从模块自己的文档里读回来的
 * （[detailReleases]）——只看前者，每个注册表模块一进来都会先挂一句错话。
 *
 * 还要等详情抓完（[readmeLoaded]）才敢说：抓取期间两个来源都可能是空的，那只是"还不知道"。
 * 抓取失败（[failed]）时不说这句话：失败有自己的错误卡，空态文案不能顶替它。
 */
internal fun ModuleRepoDetailUiState.showNoArchiveHint(): Boolean =
    !failed &&
        readmeLoaded &&
        module.releases.none { it.assets.isNotEmpty() } &&
        detailReleases.none { it.assets.isNotEmpty() }

@Immutable
data class ModuleRepoDetailActions(
    val onBack: () -> Unit,
    val onOpenWebUrl: () -> Unit,
    val onOpenUrl: (String) -> Unit,
    val onInstallModule: (android.net.Uri) -> Unit,
    /** README/RELEASES 失败卡上的重试：重新触发一次详情拉取。 */
    val onRetry: () -> Unit = {},
)

/**
 * 列表为空的原因。空态必须按原因分别说：没配过源和源被全部停用是两件不同的事，后者只差用户去
 * 把开关打开，笼统说一句「暂无内容」等于什么都没说。
 */
internal enum class RepoEmptyReason {
    /** 一个源都没配过。 */
    NO_SOURCES,

    /** 配了源，但全都停用了，抓取自然什么都不会有。 */
    ALL_SOURCES_DISABLED,

    /** 源都在跑，只是没抓到模块——没什么可解释的，界面只给出口。 */
    NOTHING_FOUND,
}

/** 只按源的配置判断原因；「有没有模块」由调用方自己看，因为这两个问题的答案不该互相顶替。 */
internal fun repoEmptyReason(sources: List<RepoSource>): RepoEmptyReason = when {
    sources.isEmpty() -> RepoEmptyReason.NO_SOURCES
    sources.none { it.enabled } -> RepoEmptyReason.ALL_SOURCES_DISABLED
    else -> RepoEmptyReason.NOTHING_FOUND
}

/** 空态的说明文字；null 表示没有可解释的原因。 */
@Composable
internal fun repoEmptyHint(reason: RepoEmptyReason): String? = when (reason) {
    RepoEmptyReason.NO_SOURCES -> stringResource(R.string.module_repo_sources_empty)
    RepoEmptyReason.ALL_SOURCES_DISABLED -> stringResource(R.string.module_repo_sources_all_disabled)
    RepoEmptyReason.NOTHING_FOUND -> null
}

/** 空态按钮的文字：源被全部停用时该先去把源打开，而不是再加一个源。 */
@Composable
internal fun repoEmptyAction(reason: RepoEmptyReason): String = when (reason) {
    RepoEmptyReason.ALL_SOURCES_DISABLED -> stringResource(R.string.module_repo_manage_sources)
    else -> stringResource(R.string.module_repo_add_repo)
}
