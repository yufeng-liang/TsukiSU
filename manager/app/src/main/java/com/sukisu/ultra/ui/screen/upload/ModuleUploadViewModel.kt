package com.sukisu.ultra.ui.screen.upload

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sukisu.ultra.R
import com.sukisu.ultra.data.model.GitHubRepoAddress
import com.sukisu.ultra.data.model.Module
import com.sukisu.ultra.data.model.RepoModule
import com.sukisu.ultra.data.modulezip.ModuleZipArchive
import com.sukisu.ultra.data.modulezip.PendingModuleShareStore
import com.sukisu.ultra.data.repository.COOLAPK_COMMUNITY_INDEX_URL
import com.sukisu.ultra.data.repository.ModuleRepository
import com.sukisu.ultra.data.repository.ModuleRepositoryImpl
import com.sukisu.ultra.data.repository.SettingsRepository
import com.sukisu.ultra.data.repository.SettingsRepositoryImpl
import com.sukisu.ultra.data.repository.fetchIndexModules
import com.sukisu.ultra.ksuApp
import com.sukisu.ultra.ui.component.CoolapkUidState
import com.sukisu.ultra.ui.component.SearchStatus
import com.sukisu.ultra.ui.component.toState
import com.sukisu.ultra.ui.screen.module.ModuleContributionEntry
import com.sukisu.ultra.ui.util.BatchLimits
import com.sukisu.ultra.ui.util.BatchSubmitResult
import com.sukisu.ultra.ui.util.BatchZip
import com.sukisu.ultra.ui.util.CheckStatus
import com.sukisu.ultra.ui.util.ContributionBatch
import com.sukisu.ultra.ui.util.ContributionText
import com.sukisu.ultra.ui.util.CoolapkUidLookup
import com.sukisu.ultra.ui.util.IssueOutcome
import com.sukisu.ultra.ui.util.MineModule
import com.sukisu.ultra.ui.util.MineResult
import com.sukisu.ultra.ui.util.ModuleContribution
import com.sukisu.ultra.ui.util.PLEDGE_VERSION
import com.sukisu.ultra.ui.util.PROGRESS_SESSION_EXPIRED
import com.sukisu.ultra.ui.util.ProgressOutcome
import com.sukisu.ultra.ui.util.ProofItem
import com.sukisu.ultra.ui.util.SessionCheck
import com.sukisu.ultra.ui.util.SessionGrant
import com.sukisu.ultra.ui.util.SubmittedModule
import com.sukisu.ultra.ui.util.UpdateEligibility
import com.sukisu.ultra.ui.util.UploadSession
import com.sukisu.ultra.ui.util.fetchProgressStaticFirst
import com.sukisu.ultra.ui.util.formatFileSize
import com.sukisu.ultra.ui.util.isTerminalProgress
import com.sukisu.ultra.ui.util.makeNonce
import com.sukisu.ultra.ui.util.mergeProgressWithCache
import com.sukisu.ultra.ui.util.progressKey
import com.sukisu.ultra.ui.util.text
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 「我投过的模块」（`GET /mine`）的状态。
 *
 * 为什么不是一个 `List<MineModule>` 加一个可空错误串：`/mine` 的三个落点
 * （[MineResult.Ok] / [MineResult.NeedVerify] / [MineResult.Failed]）对用户意味着
 * **完全不同的下一步**——「真的一枚都没投过」要引导去投第一枚，「令牌失效」要引导
 * 重新验证，「拉不下来」只要重试。压成「空列表 + 一句加载失败」，用户就分不清
 * 自己该做什么。
 *
 * [degraded] 尤其不能和「空列表」混为一谈：[degraded] 为真时服务端回的就是空列表，
 * 但那是**索引读不到**，不是「你没有模块」。把它显示成后者，用户会以为投稿丢了，
 * 然后重投一遍。
 */
@Immutable
data class MineState(
    val loading: Boolean = false,
    val modules: List<MineModule> = emptyList(),
    /** 服务端明确说索引读不到：这一份列表不完整，不能当成「全部」。 */
    val degraded: Boolean = false,
    /** 没有令牌，或令牌已失效：需要重新核实酷安 UID。 */
    val needVerify: Boolean = false,
    /** 网络/服务端故障：同一份状态重试即可，不需要重新验证。 */
    val failed: Boolean = false,
    /** 一次性的补充说明（例如「已经有名单，但这次没刷新成功」）；常态提示由界面按上面的标志取。 */
    val message: String? = null,
)

/**
 * 「模块上传」的唯一状态源：列表页与表单页共用。
 *
 * 一个路由里两屏，共用一个 ViewModel 是刻意的：从列表挑完 zip 之后，
 * 表单要拿到的是**同一批已经落进 staging 的文件**，拆成两个 ViewModel 就得把
 * 文件路径与 sha 在导航参数里来回搬，任何一次重组都可能搬丢。
 *
 * 收录状态在这里只做「这一趟」的活数据，跨趟、跨进程复用走
 * [ModuleUploadCheckCache]（30 分钟 TTL，手动刷新绕过）。早先这两件事是同一句话——
 * 「索引随时在变，所以只放内存」——但那样每进一次页面就要把整张表重问一遍，
 * 装上二十个模块就是三次请求，而进出这一页的频率远高于索引变化的频率。
 * 现在改成「短期可信 + 过期即问」，代价是半小时内可能看到一个已经过时的「未收录」。
 */
class ModuleUploadViewModel(
    private val repo: ModuleRepository = ModuleRepositoryImpl(),
    private val archive: ModuleZipArchive = ModuleZipArchive.default(),
    private val settings: SettingsRepository = SettingsRepositoryImpl(),
) : ViewModel() {

    // 首屏默认身份页：磁盘上有没有令牌要等 refreshSession() 读完才知道，
    // 先摆列表会闪一帧「模块列表是空的」，那对没验过身份的人是误导。
    // 有令牌时 refreshSession() 会立刻把这一步推到 LIST，最多一帧。
    private val _step = MutableStateFlow(UploadStep.IDENTITY)
    val step: StateFlow<UploadStep> = _step.asStateFlow()

    private val _listState = MutableStateFlow(ModuleUploadListState())
    val listState: StateFlow<ModuleUploadListState> = _listState.asStateFlow()

    private val _formState = MutableStateFlow(ModuleUploadFormState())
    val formState: StateFlow<ModuleUploadFormState> = _formState.asStateFlow()

    private val _mineState = MutableStateFlow(MineState())
    val mineState: StateFlow<MineState> = _mineState.asStateFlow()

    /**
     * 必须由用户确认一次的长提示（挑错包、版本对不上）。
     *
     * 与 [ModuleUploadListState.message] 分开：那条走 Toast，只给一句话说得完的结果。
     * 这里的两条都要对照两个 id / 两个版本号读，Toast 既会被截断也会自己消失。
     */
    private val _notice = MutableStateFlow<UploadNotice?>(null)
    val notice: StateFlow<UploadNotice?> = _notice.asStateFlow()

    private var checkJob: Job? = null
    /** 串行化批量上限的读取：同时有待恢复草稿与挑包时，只让一个协程真正去读一次静态 limits.json。 */
    private val limitsLock = Mutex()
    private var loadJob: Job? = null
    private var lookupJob: Job? = null
    private var mineJob: Job? = null
    /** 对进程级上传任务状态流的订阅（见 [attachUploadTask]）；离开上传流程时要收掉，免得重进时叠出两条。 */
    private var uploadTaskJob: Job? = null

    /**
     * 仓库导入（repo-import）提交后的归档轮询协程（见 [submitRemote]）。
     * 与进程级 [ModuleUploadTaskManager] 不同：远程包没有本地上传字节，提交后只轮询
     * status.json，协程绑本 ViewModel；取消 / 离开流程时一并取消。
     */
    private var remoteSubmitJob: Job? = null
    /** /mine 上次成功（且非 degraded）的时间；0 表示没有可信缓存。 */
    private var mineFetchedAt = 0L
    /** 上面那份 /mine 名单属于哪个酷安 UID；换账号后旧缓存失效。 */
    private var mineFetchedUid: String? = null

    /** 补做待吊销令牌的那个协程：只用来防重入（onEnter 每次进出都会调），与页面生命周期无关。 */
    private var pendingRevokeJob: Job? = null

    private var indexLoadJob: Job? = null

    /**
     * 酷安社区索引的模块表，按 moduleId 索引；null 表示还没读过。
     *
     * 只用于给表单预填「来源/源码仓库」。失败时写空表而不是留 null：
     * 留 null 会让每加一个包都再打一次注定失败的请求。
     */
    private var indexModules: Map<String, RepoModule>? = null

    /** 已经问过服务端的 id；和 status 分开记，查成 UNKNOWN 的行本趟也不重复发请求，等刷新或下一趟再问。 */
    private val checkedIds = mutableSetOf<String>()

    /**
     * 屏幕上那些归属结论是「照哪个 UID 问出来的」。
     *
     * 归属是 (版本, UID) 的二元答案：UID 一换，手上已经问到的答案就全部过期了。
     * 换个号继续沿用前一个号的「是你的」，等于把上一个人的权限借给下一个人看。
     */
    private var eligibilityUid: String = ""

    private var entered = false

    /**
     * 安装后分享遇到「还没验证 / 令牌失效」时：包已先放进表单，等身份页核验通过后
     * 自动把用户带回表单，而不是丢回上传列表让用户重新找刚才那几个包。
     */
    private var openFormAfterVerify = false

    /** 安装后分享正在把原始包复制进表单的协程；离开上传流程时要能取消并回收半成品。 */
    private var shareStageJob: Job? = null

    /** 上传上限暂时读不到时的后台补取（保证安装后分享打开的表单联网后能直接提交）。 */
    private var limitsRetryJob: Job? = null

    /** 提交批次号；结果回来时对不上就丢弃（见 [submit]）。 */
    private var submitGeneration = 0

    /**
     * 正在等结果的那一批的批次号。
     *
     * 与 [submitGeneration] 分开：取消会把 [submitGeneration] 加一，如果订阅里直接拿「当前值」
     * 去比对，永远相等、护栏形同虚设——取消之后才落定的结果会被当成有效结果画上去。
     * 这里记的是「发起时那一批」的号，取消后自然对不上。
     *
     * 进程级任务在页面重建后仍然活着时，新实例的这两个号都是 0，照样能接上结果。
     */
    private var pendingGeneration = 0

    /**
     * 留存目录的世代号：每次「清空留存包」+1。
     *
     * [loadModules] 的快照（ids/usage）是在 IO 线程上读的，读的过程中用户可能已经点了
     * 「清空留存包」。没有这个号的话，那份在清空前读出来的快照会在清空之后落地，
     * 把刚归零的计数与 archived 标记又填回去——界面显示「已留存 3 个」，
     * 而磁盘上明明已经空了，点进去只会得到「包已不在」。
     *
     * 只在主线程读写（ViewModel 的 update 与启动协程都在主线程），不需要额外同步。
     */
    private var archiveEpoch = 0

    // ── 列表 ────────────────────────────────────────────────────────────────

    /** 进入页面：拉模块列表 + 服务端限制，然后开查。重复进入不重跑。 */
    fun onEnter() {
        if (entered) return
        entered = true
        // 验证串先备好：没有就现生成一串。它是这台设备的身份凭据，与令牌一起活——
        // 退出验证（[signOut]）**不**换它，否则用户每次都要回去改一遍酷安签名。
        _formState.update { it.copy(identitySecret = ModuleUploadPrefs.ensureIdentitySecret()) }
        // 批量上限先读盘（24 小时内有效）：表单预检与分批大小都靠它，命中时连进页面
        // 第一趟 `/check` 都不必为了拿上限额外发一次请求。读盘失败再按需现取。
        ModuleUploadPrefs.readLimits()?.let { cached ->
            limitsMemo = cached.limits
            limitsMemoAt = cached.at
            _listState.update { state ->
                if (state.limits == null) state.copy(limits = cached.limits) else state
            }
        }
        // 进程重建后先把草稿里还在的包与填好的出处链接接回来（凭据 / 承诺不进草稿，
        // 见 ModuleUploadDraft 的边界说明）；接不回来的文件已被丢弃，再同步一次草稿。
        val restored = restoreDraft()
        openFormAfterVerify = restored.isNotEmpty()
        // 草稿里已经有待投稿的包、但盘上也没有上限缓存：按需补取一次（不阻塞首帧）。
        if (_formState.value.items.isNotEmpty() && _listState.value.limits?.usable != true) {
            viewModelScope.launch { ensureLimits() }
        }
        // 进程级上传任务：在飞就把进度接回表单，并订阅后续落定结果。
        attachUploadTask()
        // 令牌先读出来：用户一进表单就该看到「已验证」，不该等网络。
        refreshSession()
        // 草稿不带收录状态（见 ModuleUploadDraft 边界）：接回来后必须照常重新问一遍，
        // 否则恢复出来的条目状态是 null，表单里既没有状态行、底部栏还可能拿另一枚的
        // 结论当提示。放在 refreshSession 之后，才能带上刚恢复的已验证 UID 问归属。
        if (restored.isNotEmpty()) checkManual(restored)
        // 已收录 / 未通过收录的进度时间不会再变：先把本机缓存读回来直接展示（离线也能看）。
        restoreProgressCache()
        startSessionTicker()
        // 顺手回收上一次进程被杀时留下的暂存副本：onCleared 在那种情况下不会执行，
        // 不在这里清就只能等下一次挑包（而挑包只在 copyIntoStaging 之前顺带清一次）。
        // 当前表单里正在引用的那几份要留着——它们正是「下一批」要接着用的文件。
        val keep = _formState.value.items.map { it.path }
        viewModelScope.launch { ModuleUploadStaging.purgeStale(keep) }
        // 上次登出时吊销失败的令牌：进页面顺手再试一次（幂等，没待办就直接返回）。
        retryPendingRevokes()
        loadModules(thenCheck = true)
    }

    /** 进页面时把草稿接回表单；只接暂存文件仍在的那几枚，结论与承诺不恢复。返回本次接回的条目，供调用方重查收录状态。 */
    private fun restoreDraft(): List<UploadZip> {
        val saved = ModuleUploadDraft.restore()
        if (saved.isEmpty()) return emptyList()
        var restored: List<UploadZip> = emptyList()
        _formState.update { state ->
            val kept = saved.filter { draft -> state.items.none { it.path == draft.path } }
            if (kept.isEmpty()) return@update state
            restored = kept
            state.copy(
                items = state.items + kept,
                totalBytes = (state.items + kept).sumOf { it.sizeBytes },
                selectedPath = state.selectedPath ?: kept.firstOrNull()?.path,
            )
        }
        // 读回时已经丢过不存在的文件：把落盘草稿收敛成当前这一份。
        ModuleUploadDraft.save(_formState.value.items)
        return restored
    }

    /** 表单条目 / 出处链接变化后回写草稿；凭据、承诺不经过这里。 */
    private fun persistDraft() {
        // 远程仓库导入项（remote != null）没有本机文件、票据也短期有效，
        // ModuleUploadDraft.save 内部会显式 filterNot 掉，绝不写进草稿。
        ModuleUploadDraft.save(_formState.value.items)
    }

    /**
     * 手动刷新：**绕过缓存**重查一遍。这是用户能要求「就要此刻的结论」的唯一入口。
     *
     * 不再先把 status 清成 null：清掉之后整屏先变成一片「未查」，而这一趟要发的请求
     * 一条都不会少。留着旧标签、只把 checking 打开，界面上是「这些正在重查」，
     * 比「什么都不知道」诚实；查询失败的批也不会把已知的结论抹成「查不了」
     * （见 [queryChunk] 对缺失那一格的处理）。
     */
    fun refresh() {
        if (_listState.value.refreshing) return
        checkJob?.cancel()
        checkedIds.clear()
        loadModules(thenCheck = true, refreshing = true, forceCheck = true)
        // 顶栏那个刷新按钮对整屏负责，不只对「已装模块」负责：同一屏上还挂着
        // 「上传更新」标签，而它读的是 /mine —— 只刷本地扫描的话，标签会停在旧结论上。
        // 两件事互不依赖（一个是本地扫描、一个是带令牌的 GET /mine），并行发即可。
        // 这里是用户明确要求的整屏刷新，必须绕过 /mine 的缓存窗口。
        refreshMine(force = true)
    }

    fun setFilter(filter: ModuleUploadRules.Filter) {
        _listState.update { it.copy(filter = filter) }
    }

    /**
     * 同步顶栏搜索状态机；搜索文本变化时写入 [ModuleUploadListState.query]，
     * 与上游 ModuleViewModel/ModuleRepoViewModel 的 updateSearchStatus 同一模式。
     */
    fun updateSearchStatus(status: SearchStatus) {
        _listState.update { it.copy(searchStatus = status, query = status.searchText) }
    }

    fun updateSearchText(text: String) {
        updateSearchStatus(_listState.value.searchStatus.copy(searchText = text))
    }

    fun toggleExpanded(id: String) {
        _listState.update { it.copy(expandedId = if (it.expandedId == id) null else id) }
    }

    fun consumeMessage() {
        _listState.update { it.copy(message = null) }
    }

    /**
     * 弹一条要用户确认的长提示（挑错包 / 版本对不上）。
     *
     * 同一时刻只留一条：连着挑错两个包时后一条顶掉前一条 —— 两条说的是同一件事
     * （这一个包不能用），叠着弹只会让用户点两次才回到表单。
     */
    private fun postNotice(title: String, body: String) {
        _notice.value = UploadNotice(title, body)
    }

    /**
     * 用户点了「知道了」。
     *
     * 与 [consumeNotice] 不是一回事：那条清的是**表单里**的一段一次性文本
     * （提交相关的提醒），这条清的是列表层弹出的确认框。
     */
    fun dismissNotice() {
        _notice.value = null
    }

    private fun loadModules(
        thenCheck: Boolean,
        refreshing: Boolean = false,
        /** 查的时候要不要无视缓存（手动刷新）。 */
        forceCheck: Boolean = false,
    ) {
        loadJob?.cancel()
        _listState.update { it.copy(loading = it.rows.isEmpty(), refreshing = refreshing) }
        val epoch = archiveEpoch
        loadJob = viewModelScope.launch {
            val (modulesResult, archived, usage) = withContext(Dispatchers.IO) {
                Triple(repo.getModules(), archive.ids(), archive.usage())
            }
            // 读快照期间用户清空了留存包：这份快照已经过期，落地只会把计数填回去。
            // 但两个进行中标志必须复位——清空流程不碰它们，早退不还回去的话，
            // 下拉刷新的转圈会一直挂在界面上。
            if (epoch != archiveEpoch) {
                _listState.update { it.copy(loading = false, refreshing = false) }
                return@launch
            }
            val modules = modulesResult.getOrNull()
            if (modules == null) {
                // 「扫描失败」不能当成「一个模块都没装」：后者会让列表被清空、
                // 让孤儿包计数变成全部留存包（顺带把「只清孤儿」变成一次全删）。
                // 保留上一次的行与计数，只把失败说出来。
                _listState.update {
                    it.copy(
                        loading = false,
                        refreshing = false,
                        scanFailed = true,
                        message = res.getString(R.string.module_upload_scan_failed),
                    )
                }
                return@launch
            }
            _listState.update {
                val rows = modules.map { module -> module.toRow(it.rows, archived) }
                // 留存了、但对应模块已经不在安装列表里的那几份：没有行可以复用它们，
                // 单独计数给「只清理这些」的入口用，别让用户为回收它们而清空全部。
                val installed = modules.mapTo(mutableSetOf()) { module -> ModuleZipArchive.safeId(module.id) }
                it.copy(
                    loading = false,
                    refreshing = false,
                    scanFailed = false,
                    rows = rows,
                    keepZip = settings.keepModuleZip,
                    archivedCount = usage.entries,
                    archivedBytes = usage.totalBytes,
                    orphanCount = archived.count { id -> id !in installed },
                )
            }
            if (thenCheck) startCheck(force = forceCheck)
        }
    }

    /**
     * 查询主体。
     *
     * [force] = true 时无视缓存、把所有行重问一遍（手动刷新那条路）；否则先拿
     * [ModuleUploadCheckCache] 里没过期的结论垫上，只把剩下的送去服务端。
     *
     * 分批大小取服务端的 `maxModules`（拿不到就退到 [ModuleUploadRules.FALLBACK_CHUNK_SIZE]，即 4），
     * 单批由服务端定大小，客户端只负责别把整张表一次性压上去；同时最多
     * [ModuleUploadRules.CHECK_CONCURRENCY] 批在飞。
     *
     * **一次调用会一直续查到没有候选为止**：每轮最多 [ModuleUploadRules.CHECK_CAP] 条，
     * 轮与轮之间串行，所以模块数超过上限时也不再只剩前一批有结论——全部调度都在这里，
     * 没有「继续查」这种要用户点的入口（那个按钮早就删了）。收敛性由 `askedThisRun`
     * 保证：本趟碰过的 id 一律排除在候选之外，于是同一趟不会对同一行问第二遍，循环必然
     * 终止（`force` 那条路也一样）。
     *
     * 任何一批失败都不改已知状态——没问到的仍留在「查不了」，绝不猜成「未收录」。
     */
    private fun startCheck(force: Boolean) {
        if (checkJob?.isActive == true) return
        checkJob = viewModelScope.launch {
            // 这一趟的结论是不是全部来自缓存：只在「一条请求都没发」时成立。
            var servedFromCache = false
            // 本趟已经碰过的行（不论成败）。候选里必须排除它们：失败的行会从 checkedIds
            // 撤下来，不排除的话它立刻又变成候选，循环原地打转（`force` 那条路也一样）。
            val askedThisRun = mutableSetOf<String>()
            var sentAny = false
            try {
                val uid = listQueryUid()
                syncEligibilityUid(uid)
                // 缓存先垫：标签在这一刻就定下来，用户不必盯着空标签等网络。
                // 全中的话下面直接跳出，`checking` 连亮都不亮——那才是「没在查」。
                val filled = if (force) 0 else applyCached(uid, System.currentTimeMillis())
                // 上限改到「真有一次 /check 要发」时才取：全部命中缓存时这一趟一条网络
                // 请求都不该发。null 时 [ModuleUploadRules.checkChunkSize] 退到默认 4，
                // 不影响这一趟的查询；表单那边的预检由 [ensureLimits] 在挑包/提交前补上。
                var limits = _listState.value.limits?.takeIf { it.usable }
                var limitsResolved = limits != null
                val gate = Semaphore(ModuleUploadRules.CHECK_CONCURRENCY)
                while (true) {
                    // 手动刷新是「全部重问」，判据不能还是「没有结论的那些」：那时候每一行
                    // 都还挂着上一趟的旧标签，按 status == null 筛出来会是空集，一次请求都发不出去。
                    val rowsNow = _listState.value.rows
                    // 候选判据挪进了 [ModuleUploadRules.nextBatch]：那边有 JVM 单测盯着，
                    // 「排在后面的行永远轮不到」这类错不会再躲过回归。
                    val pending = ModuleUploadRules.nextBatch(
                        rows = rowsNow,
                        askedThisRun = askedThisRun,
                        checkedIds = checkedIds,
                        force = force,
                    )
                    if (pending.isEmpty()) break
                    if (!limitsResolved) {
                        // 只尝试一次：网络失败也不在每一轮重试，整趟退回默认分批 4，
                        // 否则网络断时会在循环里反复打 `GET /`。
                        limits = fetchLimits()?.takeIf { it.usable }
                        limitsResolved = true
                    }
                    val chunkSize = ModuleUploadRules.checkChunkSize(limits)
                    // 真要发请求了：这批读数不再「全部来自缓存」，而且「已经问过」要当场记下来
                    // —— 记晚了的话下面撤 checkedIds 的那一步会让它退回候选。
                    sentAny = true
                    _listState.update { it.copy(checking = true, fromCache = false) }
                    pending.forEach { row ->
                        askedThisRun += row.id
                        checkedIds += row.id
                    }
                    markChecking(pending.map { it.id }, checking = true)

                    // queryChunk 返回「这一块问成了没」：失败的块把 id 从 checkedIds 撤下来，
                    // 让下一趟候选（status == null 且没问过）自然重问；UNKNOWN 有意不落缓存，
                    // 不撤的话这一块就固化成「查不了」，只有手动刷新才问得到。按块撤，
                    // 成功的块缓存照常生效。
                    val failedChunks = coroutineScope {
                        pending.chunked(chunkSize).map { chunk ->
                            async {
                                gate.withPermit { chunk to queryChunk(chunk, uid) }
                            }
                        }.awaitAll()
                    }.filter { !it.second }

                    if (failedChunks.isNotEmpty()) {
                        // 有限重试：整块失败多半是网络抖了一下，或服务端索引正在降级，当场用
                        // 更小的批再问一遍（[ModuleUploadRules.FALLBACK_CHUNK_SIZE]），一趟里
                        // 只给这一次。为什么是「有限」：网络全断时每一批都会失败，重试预算不能
                        // 跟着列表长度一起涨，否则一次进页面就是几百个请求。再失败就不管了——
                        // id 已在上面撤出 checkedIds，留给下一次 startCheck。
                        val failedRows = failedChunks.flatMap { (chunk, _) -> chunk }
                        failedRows.forEach { row -> checkedIds -= row.id }
                        markChecking(failedRows.map { it.id }, checking = true)
                        val stillFailed = coroutineScope {
                            failedRows.chunked(ModuleUploadRules.FALLBACK_CHUNK_SIZE).map { chunk ->
                                async {
                                    gate.withPermit { chunk to queryChunk(chunk, uid) }
                                }
                            }.awaitAll()
                        }.filter { !it.second }
                        if (stillFailed.isNotEmpty()) {
                            // 重试也没成：这一格退回「还没查」。状态照旧不写（上面写过为什么），
                            // 行上的转圈也得收掉——markChecking(true) 是给重试期间用的，留着的话
                            // 列表里会一直挂着「查询中」。id 已撤出 checkedIds，下一趟自然会问。
                            val stillFailedRows = stillFailed.flatMap { (chunk, _) -> chunk }
                            checkedIds -= stillFailedRows.map { it.id }.toSet()
                            markChecking(stillFailedRows.map { it.id }, checking = false)
                        }
                    }
                }
                if (!sentAny) servedFromCache = filled > 0
            } finally {
                // 被 refresh() 取消时不要在这里写状态：新的一轮已经把 checking 打开了，
                // 旧协程再关一次会让界面显示「没在查」而实际还在查。
                if (isActive) {
                    _listState.update { it.copy(checking = false, fromCache = servedFromCache) }
                }
            }
        }
    }

    /**
     * 拿缓存里没过期的结论把还空着的行填上，返回填了几条。
     *
     * 填 `status == null` 或 `UNKNOWN` 的行：前者还没查过，后者上一次没问出来；
     * 已有「已收录 / 未收录」等确定结论的行不覆盖——那要么来自这一趟更晚的查询，
     * 要么就是缓存里那份更新的数据。缓存里的 `UNKNOWN` 本身也不往下填，否则等于把
     * 「没问出来」固化成结论。
     *
     * 归属单独判：条目里记着「当时是照哪个 UID 问的」，换了号就只留 [UploadRow.status]，
     * 归属退回 UNKNOWN。否则前一个号的「是你的」会顺着缓存漏给下一个人。
     */
    private suspend fun applyCached(uid: String, now: Long): Int {
        val cached = ModuleUploadCheckCache.read(now)
        if (cached.isEmpty()) return 0
        var filled = 0
        val rows = _listState.value.rows.map { row ->
            // UNKNOWN 不是「已经查过并有结论」，只是上一次没问出来：缓存里如果有这一版的
            // 确定结论（已收录 / 未收录），照常拿来垫上，避免离开表单回来后整排退化成「未知」。
            if (row.status != null && row.status != CheckStatus.UNKNOWN) return@map row
            val entry = cached[row.id] ?: return@map row
            if (entry.status == CheckStatus.UNKNOWN) return@map row
            // 键是 (id, versionCode)：模块升级之后，上一版的结论不再适用于这一版。
            if (entry.versionCode != row.versionCode) return@map row
            filled++
            val sameWho = entry.uid == uid
            row.copy(
                status = entry.status,
                eligibility = if (sameWho) entry.eligibility else UpdateEligibility.UNKNOWN,
                eligibilityReason = if (sameWho) entry.reason else "",
            )
        }
        if (filled > 0) _listState.update { it.copy(rows = rows) }
        return filled
    }

    private suspend fun fetchLimits(): BatchLimits? = limitsLock.withLock { fetchLimitsLocked() }

    private suspend fun fetchLimitsLocked(): BatchLimits? {
        val now = System.currentTimeMillis()
        val memo = limitsMemo
        if (memo != null && memo.usable && now - limitsMemoAt < LIMITS_TTL_MS) {
            _listState.update { it.copy(limits = memo) }
            return memo
        }
        // 内存没有（进程刚起来）再读盘：与内存同一份 24 小时缓存，命中就不去读静态 limits.json。
        ModuleUploadPrefs.readLimits(now)?.let { cached ->
            limitsMemo = cached.limits
            limitsMemoAt = cached.at
            _listState.update { it.copy(limits = cached.limits) }
            return cached.limits
        }
        val limits = try {
            ModuleContribution.fetchLimits()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            null
        }
        // 只记取到的那一份：把 null 也缓存下来的话，一次网络抖动会让接下来一天里
        // 所有人都卡在「拿不到上限」而不能提交。
        if (limits != null && limits.usable) {
            limitsMemo = limits
            limitsMemoAt = now
            ModuleUploadPrefs.writeLimits(limits, now)
            _listState.update { it.copy(limits = limits) }
            return limits
        }
        _listState.update { it.copy(limits = null) }
        return null
    }

    /**
     * 拿批量上限（内存 → 磁盘 → 网络）。挑包、草稿恢复这类「用之前必须知道大小上限」
     * 的入口先 `await` 它，避免懒加载后把没取到上限误报成限制未知。
     */
    private suspend fun ensureLimits(): BatchLimits? {
        _listState.value.limits?.takeIf { it.usable }?.let { return it }
        return fetchLimits()?.takeIf { it.usable }
    }

    private suspend fun queryChunk(chunk: List<UploadRow>, uid: String): Boolean {
        // 版本号超出 Int 的直接算「查不了」：截断会让两个不同版本查到同一个结果。
        val query = chunk.mapNotNull { row ->
            ModuleContributionEntry.checkableVersionCode(row.versionCode)?.let { row.id to it }
        }
        // 这一趟是不是「没问出来」：网络失败，或整块没拿到任何答案。调用方据此把这批
        // id 从 checkedIds 撤下来，让下一轮候选自然重问；UNKNOWN 有意不落缓存（见下），
        // 不撤的话这一块就固化成「查不了」，只有手动刷新才问得到。query 为空不算失败：
        // 版本号溢出的行重问也不会有结果。
        var chunkFailed = false
        val result = if (query.isEmpty()) {
            emptyMap()
        } else {
            try {
                // 带上 uid：本地静态判定与 Worker 都用它算 `update_eligible`（这一版更新权归不归我）。
                // 不带的话只回收录状态，归属恒为 UNKNOWN —— 「一键更新」
                // 这条路正是靠归属拦「不是你的模块」，不传等于闸门是空的。
                // Task H 起 checkBatch 静态快照优先，仅归属无法本地判定时才回落 POST /check。
                ModuleContribution.checkBatch(query, uid)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                chunkFailed = true
                emptyMap()
            }
        }
        // checkBatch 内部把静态/网络失败收成空 Map 不抛（静态索引不可用时整批回落
        // checkBatchRemote/checkBatchChunk）：请求非空而 result 全空，同样是「没问出来」。
        if (query.isNotEmpty() && result.isEmpty()) chunkFailed = true
        // 缓存只记服务端**真的回了**的那几格：整批失败 / 漏回的那一格是「没问出来」，
        // 把它当结论存下去，接下来半小时都会拿着一个「查不了」不再去问。
        val at = System.currentTimeMillis()
        val fresh = LinkedHashMap<String, ModuleUploadCheckCache.Entry>(chunk.size)
        chunk.forEach { row ->
            result[row.id]?.let { answer ->
                // 「查不出来」不是结论：存下来的话，applyCached 会把它当 status != null 垫上，
                // startCheck 的候选（status == null）就再也挑不到这一行，半小时内一直显示
                // 「查不了」且不再重问。服务端索引降级的时段里这会让整屏卡住。
                if (answer.status == CheckStatus.UNKNOWN) return@let
                fresh[row.id] = ModuleUploadCheckCache.Entry(
                    versionCode = row.versionCode,
                    status = answer.status,
                    uid = uid,
                    eligibility = answer.eligibility,
                    reason = answer.reason,
                    at = at,
                )
            }
        }
        ModuleUploadCheckCache.write(fresh, at)
        // 只认「同一个 id 且同一个 versionCode」：查的这段时间里列表可能刷新过，
        // 把旧版本的结论写给新版本，等于给用户看了一个不属于这一版的读数。
        val queried = chunk.associateBy { it.id }
        _listState.update { state ->
            state.copy(
                rows = state.rows.map { row ->
                    val asked = queried[row.id]
                    if (asked != null && asked.versionCode == row.versionCode) {
                        // 服务端漏了这一格（整批失败 / 没回这个 id）：没结论就不写结论。
                        // status 保持原值（可能仍是 null，也就是「还没查过」），下一趟
                        // startCheck 的候选（status == null 且没问过）自然会把它捞回来重问；
                        // 写成 UNKNOWN 的话这一行就固化成「查不了」，只有手动刷新才问得到，
                        // 而且列表上「已查询 N/M」的计数（读的就是 status != null）会被一次
                        // 超时污染。归属同理：缺失不等于「不是你的」——UNKNOWN 不会让
                        // 归属闸拦任何东西。
                        val answer = result[row.id]
                        // 服务端这一次回 UNKNOWN 只是「这一趟没问出来」，不能把之前已经确认的
                        // 收录结论抹掉（否则进一趟表单回来，整排标签就从「已收录/未收录」变成未知）。
                        val resolvedStatus = when {
                            answer == null -> row.status
                            answer.status == CheckStatus.UNKNOWN && row.status != null -> row.status
                            else -> answer.status
                        }
                        row.copy(
                            status = resolvedStatus,
                            eligibility = answer?.eligibility ?: row.eligibility,
                            eligibilityReason = answer?.reason ?: row.eligibilityReason,
                            checking = false,
                        )
                    } else {
                        row
                    }
                }
            )
        }
        return !chunkFailed
    }

    /**
     * 列表页问归属时用的 UID。
     *
     * 优先级：表单里**核实过**的那个（用户刚刚证明了自己是谁）→ 手里这张有效令牌
     * 绑的那个（服务端签发时就绑定了，比任何本地记录硬）→ 上次核实通过时记下的那串。
     * 都没有就回空串：服务端见空 uid 会把 `update_eligible` 回成 null（UNKNOWN），
     * 归属闸保持「不知道」，而不是拿一个没核实过的号去问出个假答案。
     */
    private fun listQueryUid(): String {
        verifiedFormUid().takeIf { it.isNotEmpty() }?.let { return it }
        val session = _formState.value.session?.takeIf { it.validAt(System.currentTimeMillis()) }
        if (session != null && session.uid.isNotBlank()) return session.uid.trim()
        return ModuleUploadPrefs.lastUid().trim()
    }

    /** 表单里那一串「已经核实过」的 UID；没核实（含正在核实）就是空串。 */
    private fun verifiedFormUid(): String {
        val form = _formState.value
        return if (form.uidState is CoolapkUidState.Verified) form.uid.trim() else ""
    }

    private fun markChecking(ids: List<String>, checking: Boolean) {
        val idSet = ids.toSet()
        _listState.update { state ->
            state.copy(
                rows = state.rows.map { if (it.id in idSet) it.copy(checking = checking) else it }
            )
        }
    }

    /**
     * 换了 UID：把已经问到的归属结论全部作废。
     *
     * 为什么只作废 [UploadRow.eligibility] / [UploadZip.eligibility] 而不动 `status`：
     * 收录状态与「谁问的」无关，换个号再问一遍答案一模一样；归属才是那个会跟着人
     * 变的答案。空串**不**算换人——那是「还不知道是谁」，拿它去覆盖已经问到的答案
     * 只会把列表上「是你的」标签抹成「不知道」（表单还没核实完时就会这样）。
     */
    private fun syncEligibilityUid(uid: String) {
        val who = uid.trim()
        if (who.isEmpty() || who == eligibilityUid) return
        eligibilityUid = who
        val unknown = UpdateEligibility.UNKNOWN
        _listState.update { state ->
            state.copy(
                rows = state.rows.map {
                    if (it.eligibility == unknown && it.eligibilityReason.isEmpty()) it
                    else it.copy(eligibility = unknown, eligibilityReason = "")
                }
            )
        }
        _formState.update { state ->
            state.copy(
                items = state.items.map {
                    if (it.eligibility == unknown && it.eligibilityReason.isEmpty()) it
                    else it.copy(eligibility = unknown, eligibilityReason = "")
                }
            )
        }
    }

    // ── 挑 zip ──────────────────────────────────────────────────────────────

    /**
     * 从某一行的详情里挑这个模块的原始 zip。
     *
     * [expectedId] 不为空时要求 zip 里的 id 与这一行一致：不一致说明用户挑错了包，
     * 拿它上传会把这个包登记到另一个模块名下，所以只警告、不加入。
     */
    fun stageForRow(context: Context, uri: Uri, expectedId: String?) {
        // 上传在飞时不再改这一套：文件正被 OkHttp 当请求体读，换包/删包都会让请求半路烂掉。
        if (_formState.value.submitting) return
        val current = _listState.value
        if (current.pickingFor != null) return
        _listState.update { it.copy(pickingFor = expectedId) }
        viewModelScope.launch {
            try {
                // 上限是懒加载的（可能还在网络路上）：用之前先等它，拿不到就不往 cache 里搬——
                // 既没法提前判大小，提交时也一定会被拦。
                val maxBytes = ensureLimits()?.maxBytes
                if (maxBytes == null) {
                    postMessage(res.getString(R.string.module_upload_limit_unknown))
                    return@launch
                }
                when (val result = ModuleUploadStaging.stage(context, uri, maxBytes)) {
                    is ModuleUploadStaging.Result.Ok -> {
                        if (expectedId != null && result.zip.id != expectedId) {
                            File(result.zip.path).delete()
                            // 走对话框而不是 Toast：这句里有两个模块 id 要对照，
                            // Toast 在窄屏上会被截断，也留不住给用户回看。
                            postNotice(
                                title = res.getString(R.string.module_upload_pick_wrong_title),
                                body = res.getString(
                                    R.string.module_upload_id_mismatch,
                                    expectedId,
                                    result.zip.id,
                                ),
                            )
                        } else {
                            addToForm(listOf(result.zip))
                        }
                    }

                    ModuleUploadStaging.Result.UnreadableModule ->
                        postMessage(res.getString(R.string.module_upload_unreadable_prop))

                    ModuleUploadStaging.Result.NoInstaller -> postNoInstallerNotice()

                    is ModuleUploadStaging.Result.TooBig ->
                        postMessage(stageTooBigMessage(result))

                    ModuleUploadStaging.Result.Failed ->
                        postMessage(res.getString(R.string.module_upload_stage_failed))
                }
            } finally {
                _listState.update { it.copy(pickingFor = null) }
            }
        }
    }

    /**
     * 直接用安装时留存的那份原始包，不再让用户去文件管理器里找。
     *
     * 只在 [UploadRow.archived] 为 true 时才有得用；留存包被淘汰或损坏（`entry` 返回
     * null）时退回「请手动挑」的提示，不静默失败。
     */
    fun stageArchived(row: UploadRow) {
        if (_formState.value.submitting) return
        val current = _listState.value
        if (current.pickingFor != null) return
        _listState.update { it.copy(pickingFor = row.id) }
        viewModelScope.launch {
            try {
                val maxBytes = ensureLimits()?.maxBytes
                if (maxBytes == null) {
                    postMessage(res.getString(R.string.module_upload_limit_unknown))
                    return@launch
                }
                val entry = withContext(Dispatchers.IO) { archive.entry(row.id) }
                if (entry == null) {
                    // 索引说在、实际读不出来：把这一行的 archived 翻成 false，别再骗人。
                    markArchived(row.id, false)
                    postMessage(res.getString(R.string.module_upload_archived_missing, row.id))
                    return@launch
                }
                when (val result = ModuleUploadStaging.stageFile(entry.file, maxBytes)) {
                    is ModuleUploadStaging.Result.Ok -> {
                        if (result.zip.id != row.id) {
                            // 留存包里的 id 与这一行对不上：文件被换过或索引串了，宁可不用。
                            File(result.zip.path).delete()
                            markArchived(row.id, false)
                            postNotice(
                                title = res.getString(R.string.module_upload_pick_wrong_title),
                                body = res.getString(
                                    R.string.module_upload_id_mismatch,
                                    row.id,
                                    result.zip.id,
                                ),
                            )
                        } else if (result.zip.versionCode != row.versionCode) {
                            // 留存的那份不是当前装着的这一版。真实路径有三条：用户在终端用
                            // `ksud module install` 升过级（不走 flashModule，归档不触发）、
                            // 备份恢复（archiveSource = false，故意不覆盖）、留存开关关着
                            // 的那段时间升过级。放过去就是把旧版当新版投，而入口文案明确
                            // 说「安装这个模块时已自动留存」，暗示它就是当前这版。
                            File(result.zip.path).delete()
                            postNotice(
                                title = res.getString(R.string.module_upload_version_mismatch_title),
                                body = res.getString(
                                    R.string.module_upload_archived_version_mismatch,
                                    result.zip.version,
                                    result.zip.versionCode,
                                    row.version,
                                    row.versionCode,
                                ),
                            )
                        } else {
                            addToForm(listOf(result.zip))
                        }
                    }

                    ModuleUploadStaging.Result.UnreadableModule ->
                        postMessage(res.getString(R.string.module_upload_unreadable_prop))

                    ModuleUploadStaging.Result.NoInstaller -> postNoInstallerNotice()

                    is ModuleUploadStaging.Result.TooBig ->
                        postMessage(stageTooBigMessage(result))

                    ModuleUploadStaging.Result.Failed ->
                        postMessage(res.getString(R.string.module_upload_stage_failed))
                }
            } finally {
                _listState.update { it.copy(pickingFor = null) }
            }
        }
    }

    /**
     * 安装后分享：把用户勾选的那几枚模块的原始留存包一起放进表单并预填。
     *
     * 一次重启前可能装了好几个模块，所以按 id 列表批量处理；任何一枚读不出都不拦其余几枚，
     * 能放进表单的先放，最后统一提示失败原因。上传用的就是安装时 ksud 消费的那份原始 zip，
     * 与作者发布的包字节一致。
     *
     * [onFinished] 为 true 表示本轮已处理完（有包进表单或已给出失败提示），调用方可以消费待办；
     * 为 false 表示在复制中途被取消（例如用户退出上传流程），待办要留给下次回到 App 再问。
     */
    fun stageArchivedModules(ids: List<String>, onFinished: (Boolean) -> Unit = {}) {
        if (ids.isEmpty() || _formState.value.submitting) {
            onFinished(false)
            return
        }
        val uniqueIds = ids.distinct()
        shareStageJob?.cancel()
        shareStageJob = viewModelScope.launch {
            var completed = false
            var missingId: String? = null
            var unreadable = 0
            var failed = 0
            var noInstaller = 0
            var tooBig: ModuleUploadStaging.Result.TooBig? = null
            val staged = mutableListOf<UploadZip>()
            try {
                // 只用当前已有的上限（磁盘缓存/内存里现成的）：不在这里阻塞等网络。
                // 读不到时先按不限大小把原始包放进表单（stageFile 支持 maxBytes=null），
                // 后台补取上限；上传页底部在 limits 未知时仍会拦住提交，拿到后自然放行。
                val maxBytes = _listState.value.limits?.maxBytes
                if (maxBytes == null) retryLimitsInBackground()
                val pendingById = withContext(Dispatchers.IO) {
                    PendingModuleShareStore.default().snapshot().associateBy { it.id }
                }
                val shareArchive = ModuleZipArchive.pendingShare()
                uniqueIds.forEach { id ->
                    val pending = pendingById[id]
                    val sourceArchive = if (pending?.temporaryArchive == true) shareArchive else archive
                    val entry = withContext(Dispatchers.IO) {
                        runCatching { sourceArchive.entry(id) }.getOrNull()
                    }
                    if (entry == null) {
                        if (missingId == null) missingId = id
                        return@forEach
                    }
                    when (val result = ModuleUploadStaging.stageFile(entry.file, maxBytes)) {
                        is ModuleUploadStaging.Result.Ok -> {
                            if (result.zip.id != id) {
                                File(result.zip.path).delete()
                                failed++
                            } else {
                                staged += result.zip
                            }
                        }

                        ModuleUploadStaging.Result.UnreadableModule -> unreadable++
                        ModuleUploadStaging.Result.NoInstaller -> noInstaller++
                        is ModuleUploadStaging.Result.TooBig -> if (tooBig == null) tooBig = result
                        ModuleUploadStaging.Result.Failed -> failed++
                    }
                }
                if (staged.isNotEmpty()) {
                    val canEnterForm = hasUsableUploadSession()
                    addToForm(staged, enterForm = canEnterForm)
                    if (!canEnterForm) {
                        // 留在身份页等核验；核验通过由 openFormAfterVerifyOrList() 自动进入表单。
                        _step.value = UploadStep.IDENTITY
                    }
                    if (_listState.value.limits?.usable != true) retryLimitsInBackground()
                }
                val missing = missingId
                val oversize = tooBig
                when {
                    noInstaller > 0 -> postNoInstallerNotice()
                    oversize != null -> postMessage(stageTooBigMessage(oversize))
                    missing != null -> postMessage(res.getString(R.string.module_upload_archived_missing, missing))
                    unreadable > 0 -> postMessage(
                        res.getString(R.string.module_upload_unreadable_prop_count, unreadable)
                    )

                    failed > 0 -> postMessage(res.getString(R.string.module_upload_stage_failed))
                }
                completed = true
            } catch (e: CancellationException) {
                staged.forEach { zip -> File(zip.path).delete() }
                throw e
            } finally {
                val currentJob = currentCoroutineContext()[Job]
                if (shareStageJob === currentJob) shareStageJob = null
                onFinished(completed)
            }
        }
    }

    /** 当前磁盘上的令牌是否足以直接进入投稿表单（有令牌且等级够投稿）。 */
    private fun hasUsableUploadSession(): Boolean {
        val now = System.currentTimeMillis()
        val session = ModuleUploadPrefs.readSession() ?: return false
        return session.validAt(now) && session.level !in 0..1
    }

    /**
     * 身份核验通过 / 会话恢复后的落点：安装后分享带进来的包还在表单里就直接回表单，
     * 否则按原流程回上传列表。
     */
    private fun openFormAfterVerifyOrList() {
        val items = _formState.value.items
        if (openFormAfterVerify && items.isNotEmpty()) {
            openFormAfterVerify = false
            _step.value = UploadStep.FORM
            persistDraft()
            prefillFromIndex()
            checkManual(items)
        } else {
            openFormAfterVerify = false
            _step.value = UploadStep.LIST
        }
    }

    /** 上限暂时取不到：后台隔几秒重试几次，拿到后列表状态更新，表单底部自然放行提交。 */
    private fun retryLimitsInBackground() {
        if (limitsRetryJob?.isActive == true) return
        limitsRetryJob = viewModelScope.launch {
            repeat(6) { attempt ->
                if (_listState.value.limits?.usable == true) return@launch
                ensureLimits()
                if (_listState.value.limits?.usable == true) return@launch
                if (attempt < 5) delay(2500L)
            }
        }
    }

    /**
     * 「这个包没有安装脚本」的统一出口。
     *
     * 走确认框而不是 Toast：这条要说的不是「失败了」，而是「你得换一个包，以及为什么」——
     * 两段话在 Toast 里既显示不全也留不住。三条挑包路径都会撞到它，所以文案只写一份，
     * 由 [ModuleUploadStaging.Result.NoInstaller] 统一触发。
     */
    private fun postNoInstallerNotice() {
        postNotice(
            title = res.getString(R.string.module_upload_no_installer_title),
            body = res.getString(R.string.module_upload_no_installer_body),
        )
    }

    /**
     * 进入「上传记录」路由（独立 NavKey，返回交给系统导航 / 预测性返回）：
     * 它自己也要一份最新的 /mine，不能只靠进列表时那一次。
     */
    fun onEnterHistory() {
        refreshMine()
        // 徽标长在记录页的每张卡上：进页面不查的话，它只能一直是灰的「已提交」。
        refreshProgressIfStale()
    }

    /** 离开上传记录路由：把进度弹层与 30 秒轮询一并收掉，别让它在列表页继续跑。 */
    fun onHistoryLeft() {
        closeProgress()
    }

    /**
     * 离开整个上传流程（回设置/模块页）时的清理。ViewModel 被提成 activity 作用域（上传列表与
     * 上传记录两条路由共用同一份状态），系统不会在离开路由时自动调用 [onCleared]，
     * 所以由宿主在 back stack 里不再有上传相关路由时显式调用：取消在飞协程、回收暂存文件、
     * 把状态复位成下一次进入时的初值。
     */
    fun onFlowExited() {
        if (!entered) return
        entered = false
        checkJob?.cancel(); checkJob = null
        loadJob?.cancel(); loadJob = null
        lookupJob?.cancel(); lookupJob = null
        mineJob?.cancel(); mineJob = null
        indexLoadJob?.cancel(); indexLoadJob = null
        identityJob?.cancel(); identityJob = null
        progressJob?.cancel(); progressJob = null
        progressPollJob?.cancel(); progressPollJob = null
        sessionJob?.cancel(); sessionJob = null
        tickerJob?.cancel(); tickerJob = null
        uploadTaskJob?.cancel(); uploadTaskJob = null
        remoteSubmitJob?.cancel(); remoteSubmitJob = null
        shareStageJob?.cancel(); shareStageJob = null
        limitsRetryJob?.cancel(); limitsRetryJob = null
        openFormAfterVerify = false
        if (!_formState.value.submitting) {
            // 远程项没有本机文件：只删本地 staging 副本，跳过 remote != null。
            _formState.value.items.forEach { item ->
                if (item.remote == null) File(item.path).delete()
            }
            ModuleUploadDraft.clear()
        }
        checkedIds.clear()
        eligibilityUid = ""
        mineFetchedAt = 0L
        mineFetchedUid = null
        indexModules = null
        pendingGeneration = 0
        _notice.value = null
        _step.value = UploadStep.IDENTITY
        _listState.value = ModuleUploadListState()
        _formState.value = ModuleUploadFormState()
        _mineState.value = MineState()
    }

    /** 只改这一行的「有没有留存包」标记，其余状态不动。 */
    private fun markArchived(id: String, archived: Boolean) {
        _listState.update { state ->
            state.copy(
                rows = state.rows.map { row ->
                    if (row.id == id) row.copy(archived = archived) else row
                }
            )
        }
    }

    /**
     * 打开/关闭「安装时留存原始 zip」。
     *
     * 只写设置，**不动已经留存的包**：关开关的语义是「以后别再留新的」，
     * 顺手把旧的删掉属于用户没要求的数据删除。要清空有 [clearArchived]。
     */
    fun setKeepModuleZip(enabled: Boolean) {
        settings.keepModuleZip = enabled
        _listState.update { it.copy(keepZip = enabled) }
    }

    /**
     * 清空所有留存的包，并把每一行的 archived 标记翻回 false。
     *
     * 清完要让界面立刻反映「占用 0 / 没有包可复用」，所以重算 usage 与标记，
     * 而不是等下次刷新。
     *
     * 两条约束：
     * - 正在为某一行挑包时不许清：挑包流程会把留存包复制到 staging，清空与它抢同一个
     *   目录，可能删掉刚被打开的那份（用户点了「用留存包」，结果拿到「包已不在」）。
     * - [archiveEpoch] 先加：清空前就已经在飞的那次 [loadModules] 拿的是旧快照，
     *   落地时必须作废，否则「已清空」的界面会被填回旧计数。
     */
    fun clearArchived() {
        if (_listState.value.pickingFor != null) return
        // 清空前先记下「当前还装着哪些模块」：清空后 survivors 里若还有它们之外的包，
        // 说明有文件没删掉，那些孤儿计数得如实反映出来。
        val installed = _listState.value.rows.mapTo(mutableSetOf()) { row -> ModuleZipArchive.safeId(row.id) }
        archiveEpoch++
        viewModelScope.launch {
            val cleared = withContext(Dispatchers.IO) {
                val clearedBytes = archive.clear()
                // 删不掉的文件（被占用等）会留在目录里：报数要按清空后的实际统计，
                // 而不是清空前 stat 出来的那个数；archived 标记也只留还给得出包的那些。
                Triple(clearedBytes, archive.ids(), archive.usage())
            }
            val (freed, survivors, remaining) = cleared
            _listState.update { state ->
                state.copy(
                    rows = state.rows.map { row -> row.copy(archived = ModuleZipArchive.safeId(row.id) in survivors) },
                    archivedCount = remaining.entries,
                    archivedBytes = remaining.totalBytes,
                    // 不能硬置 0：删不掉的文件（被占用等）会留在目录里，那些孤儿包
                    // 仍然存在，计数得跟着 survivors 走，否则入口消失、包还占着空间。
                    orphanCount = survivors.count { id -> id !in installed },
                    message = res.getString(
                        R.string.module_upload_clear_archived_zip_done,
                        formatFileSize(freed),
                    ),
                )
            }
        }
    }

    /**
     * 只回收「已卸载模块」遗留的那几份留存包，动也不动当前还装着的那些。
     *
     * 与 [clearArchived] 同一组约束（挑包途中不动、[archiveEpoch] 先加），因为两者删的是
     * 同一个目录；区别只在保留集合——这里把当前安装的 id 全留下，用户点完还能继续用。
     */
    fun clearOrphanArchived() {
        if (_listState.value.pickingFor != null) return
        // 「哪些是孤儿」只能从已安装列表算出来。列表为空不是「一个都没装」，而是
        // 还没扫到/扫失败——这时动 clearExcept(空集合) 等于把全部留存包删掉，
        // 而入口上写的是「只清已卸载模块遗留的那几份」。
        if (_listState.value.rows.isEmpty()) {
            postMessage(res.getString(R.string.module_upload_scan_failed))
            return
        }
        val installed = _listState.value.rows.mapTo(mutableSetOf()) { row -> ModuleZipArchive.safeId(row.id) }
        archiveEpoch++
        viewModelScope.launch {
            val (freed, survivors, remaining) = withContext(Dispatchers.IO) {
                val freedBytes = archive.clearExcept(installed)
                // 与 clearArchived 同理：报数按删完的实际统计，而不是删之前算的那个。
                Triple(freedBytes, archive.ids(), archive.usage())
            }
            _listState.update { state ->
                state.copy(
                    rows = state.rows.map { row -> row.copy(archived = ModuleZipArchive.safeId(row.id) in survivors) },
                    archivedCount = remaining.entries,
                    archivedBytes = remaining.totalBytes,
                    orphanCount = survivors.count { id -> id !in installed },
                    message = res.getString(
                        R.string.module_upload_clear_archived_zip_done,
                        formatFileSize(freed),
                    ),
                )
            }
        }
    }

    /** 全局「选择 zip 上传」：多个 uri 一起 stage，能读的都进表单，读不出的逐条提示。 */
    fun stageMany(context: Context, uris: List<Uri>) {
        if (uris.isEmpty()) return
        if (_formState.value.submitting) return
        // SAF 多选偶尔会回同一个 uri 两次；按 uri 去重，别把同一个包复制两遍。
        val uniqueUris = uris.distinctBy { it.toString() }
        viewModelScope.launch {
            val maxBytes = ensureLimits()?.maxBytes
            if (maxBytes == null) {
                postMessage(res.getString(R.string.module_upload_limit_unknown))
                return@launch
            }
            var unreadable = 0
            var failed = 0
            var noInstaller = 0
            var tooBig: ModuleUploadStaging.Result.TooBig? = null
            val staged = mutableListOf<UploadZip>()
            try {
                uniqueUris.forEach { uri ->
                    when (val result = ModuleUploadStaging.stage(context, uri, maxBytes)) {
                        is ModuleUploadStaging.Result.Ok -> staged += result.zip
                        ModuleUploadStaging.Result.UnreadableModule -> unreadable++
                        ModuleUploadStaging.Result.NoInstaller -> noInstaller++
                        is ModuleUploadStaging.Result.TooBig -> if (tooBig == null) tooBig = result
                        ModuleUploadStaging.Result.Failed -> failed++
                    }
                }
            } catch (e: CancellationException) {
                // 半途离开页面：这一轮已经落盘的那些副本没人接手了，删掉再走。
                staged.forEach { zip -> File(zip.path).delete() }
                throw e
            }
            if (staged.isNotEmpty()) addToForm(staged)
            val oversize = tooBig
            when {
                // 缺口号的包要单独说：它的下一步不是「换个文件重试」，而是「去拿作者原包」，
                // 一句话塞不回 Toast 里，所以优先弹说明框。
                noInstaller > 0 -> postNoInstallerNotice()
                // 超限最具体，先说它；其余按「读不出」优先于「复制失败」。
                oversize != null -> postMessage(stageTooBigMessage(oversize))
                unreadable > 0 -> postMessage(
                    res.getString(R.string.module_upload_unreadable_prop_count, unreadable)
                )

                failed > 0 -> postMessage(res.getString(R.string.module_upload_stage_failed))
            }
        }
    }

    private fun stageTooBigMessage(result: ModuleUploadStaging.Result.TooBig): String =
        res.getString(
            R.string.module_upload_stage_too_big,
            ModuleUploadRules.formatBytes(result.sizeBytes),
            ModuleUploadRules.formatBytes(result.maxBytes),
        )

    private fun addToForm(zips: List<UploadZip>, enterForm: Boolean = true) {
        if (_formState.value.submitting) {
            // 提交在飞：这一轮 stage 出来的副本没人接手，直接删掉，别留在 cache。
            zips.forEach { zip -> File(zip.path).delete() }
            return
        }
        val before = _formState.value
        // 同一批里同一个 id 只留最后一份：服务端按 id 归并，两条同 id 会让清单自相矛盾。
        // 被顶掉的那一份副本立刻删掉，别在 cache 里留孤儿。
        val unique = LinkedHashMap<String, UploadZip>()
        zips.forEach { zip ->
            val previous = unique.put(zip.id, zip)
            if (previous != null && previous.path != zip.path) File(previous.path).delete()
        }
        _formState.update { state ->
            // 上一批已经提交成功：再挑 zip 就是开一批新的，旧副本删掉、旧条目清空，
            // 免得新提交把上一次投过的模块又带进去一遍。
            val startingNewBatch = state.outcome is UploadOutcome.Success
            // 远程仓库导入项没有本机文件，开新批清旧条目时跳过删除。
            if (startingNewBatch) state.items.forEach { old -> if (old.remote == null) File(old.path).delete() }
            val merged = (if (startingNewBatch) emptyList() else state.items).toMutableList()
            unique.values.forEach { zip ->
                val index = merged.indexOfFirst { it.id == zip.id }
                if (index >= 0) {
                    val old = merged[index]
                    // 旧条目若是远程项，path 是合成键而非文件，不能 File(path).delete()。
                    if (old.remote == null && old.path != zip.path) File(old.path).delete()
                    merged[index] = zip
                } else {
                    merged += zip
                }
            }
            state.copy(
                items = merged,
                totalBytes = merged.sumOf { it.sizeBytes },
                // 上一批已经烧掉的那枚 nonce 不能带进新一批：带过去第一次提交必得
                // `proof_used`，用户还得再抄一次串。
                nonce = if (startingNewBatch) makeNonce() else state.nonce,
                // 墙上高亮的那一枚：开新批就跳到第一枚；追加时不抢用户的视线，
                // 只有原来那枚不在了（被同 id 顶掉）才回落到第一枚。
                selectedPath = if (startingNewBatch) {
                    merged.firstOrNull()?.path
                } else {
                    state.selectedPath?.takeIf { path -> merged.any { it.path == path } }
                        ?: merged.firstOrNull()?.path
                },
                outcome = null,
                notice = null,
            )
        }
        // 第一次进表单时把上次核实通过的 UID 填回来并重新核实：
        // 记的是"上次用过的那串数字"，不是"上次核实通过的结论"——昵称仍以这次反查为准。
        prefillRememberedUid(before)
        // 只要表单里有包，验证通过/会话恢复后就该回到表单继续，而不是把包留在背后落回列表。
        // enterForm=false 时当前还停在身份页，由 openFormAfterVerifyOrList() 决定何时进表单。
        openFormAfterVerify = unique.isNotEmpty() || _formState.value.items.isNotEmpty()
        if (enterForm) {
            _step.value = UploadStep.FORM
        }
        persistDraft()
        // 先查收录、再预填：预填只动空字段，两件事互不依赖，顺序只影响用户眼睛看到的先后。
        prefillFromIndex()
        checkManual(unique.values.toList())
    }

    /**
     * 把上次核实通过的 UID 填回表单（本地挑包与仓库导入两条入口共用）。
     *
     * 有长期令牌且令牌绑的就是这个 UID 时跳过反查（理由同 [addToForm] 原注释）；
     * 否则用记住的 UID 走一次 [updateUid] 反查。仅在表单还没有任何包、UID 也为空时执行。
     */
    private fun prefillRememberedUid(before: ModuleUploadFormState) {
        if (before.items.isNotEmpty() || before.uid.isNotBlank()) return
        val remembered = ModuleUploadPrefs.lastUid()
        val session = before.session?.takeIf { it.validAt(System.currentTimeMillis()) }
        when {
            session != null && session.uid == remembered && remembered.isNotBlank() -> {
                _formState.update {
                    it.copy(
                        uid = remembered,
                        uidState = CoolapkUidState.Verified(session.nickname, session.avatar),
                    )
                }
            }

            remembered.isNotBlank() -> updateUid(remembered)
        }
    }

    /**
     * 只切到「核实身份」步骤，**不**吊销 / 清除现有会话。
     *
     * 仓库导入弹窗在缺少有效会话（或 uid 不一致）时引导用户去核实身份：这种情况下可能还留着
     * 一张有效的 90 天令牌，不能走 [signOut]（那会清会话并向服务端吊销）。身份页核验通过后
     * 步骤机自己回到 LIST。
     */
    fun openIdentity() {
        _step.value = UploadStep.IDENTITY
    }

    /**
     * 「从 GitHub 仓库获取」ready 后把远程包放进表单，走与本地 zip 完全相同的表单 / 查重 /
     * 提交闸门，只是这一枚没有本机文件（[UploadZip.remote] 非空）。
     *
     * 字段按 [ModuleContribution.RepoImportModule]（Actions 解析 module.prop 的结果）填充，
     * 源码仓库固定回填用户输入并经 Worker 归一化的 [RemoteZip.repoUrl]；sha256 / size 用
     * status.json 里 Actions 实算的值。合并、同 id 替换、开新批、选中态、UID 预填、索引预填、
     * 手动查重都照 [addToForm] 的顺序来；唯一区别是**绝不删除任何文件**（远程项无文件，
     * 被顶掉的旧本地副本仍按本地规则删）。
     */
    fun addRemoteZip(
        remote: RemoteZip,
        module: ModuleContribution.RepoImportModule,
    ) {
        if (_formState.value.submitting) return
        val before = _formState.value
        val normalizedRepo = GitHubRepoAddress.normalize(remote.repoUrl).orEmpty()
            .ifBlank { remote.repoUrl.trim() }
        val zip = UploadZip(
            // 合成稳定身份键（remote:<ticket>），供墙 / 选中态 / 表单更新按 path 索引；
            // 它不是文件路径，所有 File(path) 读删都已对 remote != null 分支。
            path = RemoteZip.pathKey(remote.ticket),
            fileName = "${module.id.ifBlank { "module" }}-${module.versionCode}.zip",
            id = module.id.trim(),
            name = module.name.trim(),
            version = module.version.trim(),
            versionCode = module.versionCode,
            author = module.author.trim(),
            description = module.description.trim(),
            sha256 = remote.sha256.trim().lowercase(),
            sizeBytes = remote.size,
            // 仓库导入没有酷安帖子来源：来源就是源码仓库本身，repoUrl 满足「来源或仓库」闸门。
            source = "",
            authorCoolapkUrl = "",
            authorGithubUrl = "",
            repoUrl = normalizedRepo,
            updateJson = module.updateJson.trim(),
            remote = remote,
        )
        _formState.update { state ->
            // 与 addToForm 同一套「上一批成功后开新批」语义：旧条目清空，旧本地副本删除。
            val startingNewBatch = state.outcome is UploadOutcome.Success
            if (startingNewBatch) {
                state.items.forEach { old -> if (old.remote == null) File(old.path).delete() }
            }
            val merged = (if (startingNewBatch) emptyList() else state.items).toMutableList()
            val index = merged.indexOfFirst { it.id == zip.id }
            if (index >= 0) {
                val old = merged[index]
                // 同 id 被新远程包顶掉：旧的若是本地副本，删掉；远程旧项无文件可删。
                if (old.remote == null && old.path != zip.path) File(old.path).delete()
                merged[index] = zip
            } else {
                merged += zip
            }
            state.copy(
                items = merged,
                totalBytes = merged.sumOf { it.sizeBytes },
                nonce = if (startingNewBatch) makeNonce() else state.nonce,
                selectedPath = if (startingNewBatch) {
                    merged.firstOrNull()?.path
                } else {
                    state.selectedPath?.takeIf { path -> merged.any { it.path == path } }
                        ?: merged.firstOrNull()?.path
                },
                outcome = null,
                notice = null,
                // 新的一轮远程提交：清掉上一轮归档态。
                remoteArchiving = false,
                remoteTicket = null,
            )
        }
        prefillRememberedUid(before)
        _step.value = UploadStep.FORM
        persistDraft()
        prefillFromIndex()
        checkManual(listOf(zip))
    }

    /**
     * 手选包也要查收录状态：列表那一份查的是**已安装版本**，与用户刚选的这个 zip
     * 可能不是同一版。查不出来就是 [CheckStatus.UNKNOWN]，不猜成「未收录」。
     */
    private fun checkManual(zips: List<UploadZip>) {
        if (zips.isEmpty()) return
        val checkable = zips.filter {
            ModuleContributionEntry.checkableVersionCode(it.versionCode) != null
        }
        val query = checkable.mapNotNull { zip ->
            ModuleContributionEntry.checkableVersionCode(zip.versionCode)?.let { zip.id to it }
        }
        val byPath = checkable.associateBy { it.path }
        val allIds = zips.map { it.id }.toSet()
        _formState.update { state ->
            state.copy(
                items = state.items.map { item ->
                    when {
                        item.id !in allIds -> item
                        // 版本号超出可查范围：直接算「查不了」，别让它挂在「正在查」。
                        item.path !in byPath -> item.copy(status = CheckStatus.UNKNOWN, checking = false)
                        else -> item.copy(checking = true)
                    }
                }
            )
        }
        if (query.isEmpty()) return
        viewModelScope.launch {
            // 表单这条路只认「刚刚核实过」的号：输入框里那串数字在核实通过之前
            // 只是用户的自称，拿它去问归属，服务端会按一个还没被证明的身份回答，
            // 而归属是会**拦提交**的答案（NOT_MINE 一票否决）——宁可这里回 UNKNOWN。
            val uid = verifiedFormUid()
            syncEligibilityUid(uid)
            val result = try {
                // 分批大小跟服务端自报的 maxModules 走：写死 8 的话，服务端一调到更小
                // 就是整批 400，这一整批全落成「查不了」。
                ModuleContribution.checkBatch(
                    query,
                    uid,
                    maxPerChunk = ModuleUploadRules.checkChunkSize(_listState.value.limits),
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                emptyMap()
            }
            if (!isActive) return@launch
            _formState.update { state ->
                state.copy(
                    items = state.items.map { item ->
                        // 按 path + versionCode 认这一份：同一个 id 的新版本要被换上来时，
                        // 上一版那次查询的结论不能落到它头上。
                        val asked = byPath[item.path]
                        if (asked != null && item.versionCode == asked.versionCode) {
                            // 服务端漏了这一格（整批失败 / 没回这个 id）：保留已知结论。
                            // 以前这里无条件写 UNKNOWN，于是一次超时就把刚查到的
                            // 「已收录」抹掉，canSubmit 里那道 RECORDED 闸跟着失效——
                            // 已收录的包重新变得可以提交。
                            val answer = result[item.id]
                            item.copy(
                                status = answer?.status ?: item.status ?: CheckStatus.UNKNOWN,
                                eligibility = answer?.eligibility ?: item.eligibility,
                                eligibilityReason = answer?.reason ?: item.eligibilityReason,
                                checking = false,
                            )
                        } else {
                            item
                        }
                    }
                )
            }
        }
    }

    /**
     * 归属只能带「核实过」的号去问，而核实是异步的：用户从列表挑包进表单时，
     * 那一趟 [checkManual] 可能还落在「正在核实」上，只能不带 uid 发出去
     * （服务端回 null → UNKNOWN）。核实一通过就得补问一次，否则「一键更新」
     * 这条路上归属闸永远是空的 —— 而它正是为这条路加的。
     *
     * 只补问还是 UNKNOWN 的那几枚：已经有结论的不重复问。
     */
    private fun recheckEligibility() {
        if (verifiedFormUid().isEmpty()) return
        val pending = _formState.value.items.filter {
            // 正在查的那几枚不用补：它们那一趟回来就会自己落答案，这里再发一次是同一批重复请求。
            !it.checking && it.eligibility == UpdateEligibility.UNKNOWN
        }
        if (pending.isEmpty()) return
        checkManual(pending)
    }

    private fun postMessage(text: String) {
        _listState.update { it.copy(message = text) }
    }

    // ── 表单 ────────────────────────────────────────────────────────────────

    fun removeItem(path: String) {
        // 上传在飞时不许删：这个文件正是请求体，删掉会让上传半路失败。
        if (_formState.value.submitting) return
        val removed = _formState.value.items.firstOrNull { it.path == path }
        // 移除即删副本：staging 里的文件只为这一批活着，留着就是一份没人认领的 cache。
        // 远程仓库导入项没有本机文件（path 是 remote:<ticket> 合成键），绝不能 File(path).delete()。
        if (removed?.remote == null) File(path).delete()
        _formState.update { state ->
            val remaining = state.items.filterNot { it.path == path }
            state.copy(
                items = remaining,
                totalBytes = remaining.sumOf { it.sizeBytes },
                // 删掉的正是墙上那一枚：回落到剩下的第一枚，否则墙会停在不存在的那一枚上。
                selectedPath = state.selectedPath?.takeIf { it != path && remaining.any { item -> item.path == it } }
                    ?: remaining.firstOrNull()?.path,
                outcome = state.outcome.keepUnlessSuccess(),
            )
        }
        persistDraft()
    }

    /** 图标墙上点了另一枚：只换「正在编辑的是谁」，不动任何字段。 */
    fun selectItem(path: String) {
        _formState.update { state ->
            if (state.items.none { it.path == path }) state else state.copy(selectedPath = path)
        }
    }

    fun updateSource(path: String, value: String) {
        // 出处是一个链接，长到几百字符已经不合理；不设上限的话粘贴一整篇文章
        // 会原样进状态并跟着提交发给服务端。
        val trimmed = value.take(SOURCE_MAX_CHARS)
        _formState.update { state ->
            state.copy(
                items = state.items.map { if (it.path == path) it.copy(source = trimmed) else it },
                outcome = state.outcome.keepUnlessSuccess(),
            )
        }
        persistDraft()
    }

    /** 「应用到全部」：把这一张卡上的出处写给所有条目。 */
    fun applySourceToAll(value: String) {
        val trimmed = value.take(SOURCE_MAX_CHARS)
        _formState.update { state ->
            state.copy(
                items = state.items.map { it.copy(source = trimmed) },
                outcome = state.outcome.keepUnlessSuccess(),
            )
        }
        persistDraft()
    }

    /**
     * 改一枚的源码仓库地址。
     *
     * 不在输入过程中归一化：用户可能正敲半截地址，改写会把光标处的文本换成别的东西。
     * 形状判定留给 [ModuleUploadRules.repoProblem]，提交时由 [ContributionBatch] 归一化。
     */
    fun updateRepoUrl(path: String, value: String) {
        val trimmed = value.take(REPO_MAX_CHARS)
        _formState.update { state ->
            state.copy(
                items = state.items.map {
                    if (it.path == path) {
                        // 用户一改输入框就不再算「按更新地址自动填入」：来源标记当场清掉，
                        // 即使之后又敲回同一个地址也不恢复提示与索引覆盖资格（与网页端同口径）。
                        it.copy(repoUrl = trimmed, repoFromUpdate = "")
                    } else {
                        it
                    }
                },
                outcome = state.outcome.keepUnlessSuccess(),
            )
        }
        persistDraft()
    }

    /** 「应用到全部」：把这一张卡上的源码仓库写给所有条目。 */
    fun applyRepoToAll(value: String) {
        val trimmed = value.take(REPO_MAX_CHARS)
        _formState.update { state ->
            state.copy(
                items = state.items.map {
                    // 「应用到全部」是用户主动动作：目标条目一律按手填处理，不保留自动来源标记。
                    it.copy(repoUrl = trimmed, repoFromUpdate = "")
                },
                outcome = state.outcome.keepUnlessSuccess(),
            )
        }
        persistDraft()
    }

    /**
     * 改一枚的作者酷安主页。
     *
     * 同 [updateRepoUrl]：输入过程中不归一化，形状判定在 [ModuleUploadRules.authorCoolapkProblem]，
     * 提交时再由 [ContributionBatch] 归一化。作者主页不提供「应用到全部」——每一枚的作者
     * 本来就可能不是同一个人，一个批量按钮只会把别人的主页写错到别的模块上。
     */
    fun updateAuthorCoolapkUrl(path: String, value: String) {
        val trimmed = value.take(AUTHOR_URL_MAX_CHARS)
        _formState.update { state ->
            state.copy(
                items = state.items.map {
                    if (it.path == path) it.copy(authorCoolapkUrl = trimmed) else it
                },
                outcome = state.outcome.keepUnlessSuccess(),
            )
        }
        persistDraft()
    }

    /** 改一枚的作者 GitHub 主页；理由同 [updateAuthorCoolapkUrl]。 */
    fun updateAuthorGithubUrl(path: String, value: String) {
        val trimmed = value.take(AUTHOR_URL_MAX_CHARS)
        _formState.update { state ->
            state.copy(
                items = state.items.map {
                    if (it.path == path) it.copy(authorGithubUrl = trimmed) else it
                },
                outcome = state.outcome.keepUnlessSuccess(),
            )
        }
        persistDraft()
    }

    // ── 可覆盖的模块文案（名称 / 版本名 / 作者 / 描述）────────────────────────
    //
    // 这四项在包里也有一份（module.prop），网页端一直是「读出来、可以改」。App 以前
    // 只读，导致包里写错一个名字就只能在电脑上改——同一个包两端结论不同。这里补上
    // 同一层能力：只影响本次投稿，ZIP 文件一个字节都不动。
    //
    // 索引键（id / versionCode）**不在**这一组里：服务端要求它们与包内完全一致
    // （`prop.id !== id` 直接 400），放开只会让用户抄完签名才吃到一次拒绝。

    /** 改一枚的模块名称（索引里展示的那一行字）。 */
    fun updateItemName(path: String, value: String) {
        val trimmed = value.take(META_TEXT_MAX_CHARS)
        _formState.update { state ->
            state.copy(
                items = state.items.map { if (it.path == path) it.copy(name = trimmed) else it },
                outcome = state.outcome.keepUnlessSuccess(),
            )
        }
        persistDraft()
    }

    /** 改一枚的版本名（展示用；索引键仍是包内 versionCode）。 */
    fun updateItemVersion(path: String, value: String) {
        val trimmed = value.take(META_TEXT_MAX_CHARS)
        _formState.update { state ->
            state.copy(
                items = state.items.map { if (it.path == path) it.copy(version = trimmed) else it },
                outcome = state.outcome.keepUnlessSuccess(),
            )
        }
        persistDraft()
    }

    /** 改一枚的模块作者（原作者，不是上传者）。 */
    fun updateItemAuthor(path: String, value: String) {
        val trimmed = value.take(META_TEXT_MAX_CHARS)
        _formState.update { state ->
            state.copy(
                items = state.items.map { if (it.path == path) it.copy(author = trimmed) else it },
                outcome = state.outcome.keepUnlessSuccess(),
            )
        }
        persistDraft()
    }

    /** 改一枚的描述。 */
    fun updateItemDescription(path: String, value: String) {
        val trimmed = value.take(DESCRIPTION_MAX_CHARS)
        _formState.update { state ->
            state.copy(
                items = state.items.map { if (it.path == path) it.copy(description = trimmed) else it },
                outcome = state.outcome.keepUnlessSuccess(),
            )
        }
        persistDraft()
    }

    /**
     * 反查没有拿到昵称时，用户自己填的上传者署名。
     *
     * 与网页端同一个兜底：酷安反查抖动、接口被限流都不该把真人挡在投稿之外。
     * 反查成功之后这一格不参与判定（[ModuleUploadFormState.nickname] 以酷安那份为准），
     * 但**不主动清空**：用户可能正是在等反查重试，清掉等于让他重敲一遍。
     */
    fun updateNickname(raw: String) {
        val trimmed = raw.take(NICKNAME_MAX_CHARS)
        _formState.update { it.copy(manualNickname = trimmed) }
    }

    /**
     * 用酷安社区索引给刚选进来的包预填来源字段。
     *
     * 只在**当前为空**的字段上填，绝不覆盖用户已经敲进去的内容；索引里这个 id 没绑仓库
     * 时也不写空串，界面据此判断要不要显示「留空将沿用」。
     *
     * 索引是一次性懒加载：成功缓存整张表，失败也缓存空表——这一页里再加包不会再打一次
     * 注定失败的请求。索引读不到不是错误：预填只是省事，用户照样可以手填。
     */
    private fun prefillFromIndex() {
        val cached = indexModules
        if (cached != null) {
            applyIndexPrefill(cached)
            return
        }
        if (indexLoadJob?.isActive == true) return
        indexLoadJob = viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                runCatching { fetchIndexModules(ksuApp.okhttpClient, COOLAPK_COMMUNITY_INDEX_URL) }
                    .getOrDefault(emptyList())
            }
            val byId = loaded.associateBy { it.moduleId }
            indexModules = byId
            applyIndexPrefill(byId)
        }
    }

    private fun applyIndexPrefill(index: Map<String, RepoModule>) {
        if (index.isEmpty()) return
        _formState.update { state ->
            state.copy(
                items = state.items.map { item ->
                    val hit = index[item.id] ?: return@map item
                    // 从更新地址推断仓库：先看原包 module.prop，再看索引里记的 updateJson。
                    // 只有当前输入是空值，或确实是「按更新地址自动填入且未改过」的自动值（repoFromUpdate
                    // 标记）时才由索引接管；用户手改过的优先。
                    val derivedRepo = GitHubRepoAddress.fromUpdateJson(
                        item.updateJson.ifBlank { hit.updateJson },
                    ).orEmpty()
                    val nextRepo = when {
                        item.repoUrl.isBlank() -> hit.repoUrl.ifBlank { derivedRepo }
                        item.repoAutoFilled && hit.repoUrl.isNotBlank() -> hit.repoUrl
                        // 仍是自动值且索引没绑仓库：跟着最新的更新地址推断值走（索引里的 updateJson 可能变了）。
                        item.repoAutoFilled -> derivedRepo.ifBlank { item.repoUrl }
                        else -> item.repoUrl
                    }
                    // 只有最终值确实来自「更新地址推断」时才保留自动标记；
                    // 被索引登记的 repoUrl 接管、或用户手填的，都不算自动填充。
                    val nextRepoFromUpdate = when {
                        item.repoUrl.isBlank() ->
                            if (hit.repoUrl.isBlank() && derivedRepo.isNotBlank()) derivedRepo else ""
                        item.repoAutoFilled ->
                            if (
                                hit.repoUrl.isBlank() &&
                                derivedRepo.isNotBlank() &&
                                nextRepo == derivedRepo
                            ) {
                                derivedRepo
                            } else {
                                ""
                            }
                        else -> item.repoFromUpdate.takeIf { it == nextRepo }.orEmpty()
                    }
                    item.copy(
                        source = if (item.source.isBlank()) hit.source else item.source,
                        repoUrl = nextRepo,
                        repoFromUpdate = nextRepoFromUpdate,
                        // 作者主页同样只填空字段：用户自己填的优先，留空则沿用索引里的旧值。
                        authorCoolapkUrl = if (item.authorCoolapkUrl.isBlank()) {
                            hit.authorCoolapkUrl
                        } else {
                            item.authorCoolapkUrl
                        },
                        authorGithubUrl = if (item.authorGithubUrl.isBlank()) {
                            hit.authorGithubUrl
                        } else {
                            item.authorGithubUrl
                        },
                        // 记下索引里绑过的仓库：用户把预填清空时，服务端仍会沿用这一个。
                        indexRepoUrl = hit.repoUrl,
                        // 作者链接同理：清空输入框后服务端会保留索引里那一份，提示要照实说。
                        indexAuthorCoolapkUrl = hit.authorCoolapkUrl,
                        indexAuthorGithubUrl = hit.authorGithubUrl,
                    )
                },
            )
        }
    }

    /**
     * 成功提示不能被一次编辑抹掉。
     *
     * 成功之后这一批已经清空；如果编辑又把 outcome 清成 null，表单会从「已提交」
     * 退回可提交态，用户改一个字就能把同一批再投一遍。
     */
    private fun UploadOutcome?.keepUnlessSuccess(): UploadOutcome? =
        if (this is UploadOutcome.Success) this else null

    fun updateUid(raw: String) {
        val cleaned = ModuleUploadPrefs.sanitizeUid(raw)
        val previous = _formState.value.uid.trim()
        // 换了号就把「我已写进签名」的确认作废：口令只绑 (id, sha, nonce)，与 UID 无关，
        // 不清的话 A 号抄好的口令会一路亮到提交，而服务端读的是 B 号的签名 ——
        // 结果是整包传完才收到 403。令牌那条路已经用 sessionMatchesUid 绑定了身份，
        // 签名这条路必须在这里补上同一个绑定。
        val uidChanged = cleaned != previous
        // 换了号就是换了输入指纹：失败冷却按 UID 记，不清的话新号会陪着旧号的冷却一起等。
        // 红字与「等级不足」的拦截也一并清掉 —— 它们说的是**上一个号**的事，留着会让新号
        // 顶着一句跟它无关的失败说明，而且「我已升级，重新验证」按钮会跟着闪一下。
        if (uidChanged) {
            _formState.update {
                if (
                    it.verifyCooldownUntil == 0L && it.verifyFailures == 0 &&
                    it.verifyError == null && it.levelBlockedUid.isEmpty()
                ) {
                    it
                } else {
                    it.copy(
                        verifyCooldownUntil = 0L,
                        verifyFailures = 0,
                        verifyError = null,
                        levelBlockedUid = "",
                    )
                }
            }
        }
        lookupJob?.cancel()
        if (!ModuleContribution.isValidUid(cleaned)) {
            _formState.update {
                it.copy(
                    uid = cleaned,
                    uidState = CoolapkUidState.Empty,
                    confirmedSetKey = if (uidChanged) null else it.confirmedSetKey,
                )
            }
            return
        }
        // 手里那张令牌绑的就是这个 UID：直接用令牌里那份身份，不再打一次 `/user`。
        // 这一条不只是省一次请求 —— `/user` 走酷安反查，风控一抖就会把「已验证」
        // 降级成「没核实成」，而令牌本身是服务端签发并仍有效的，比反查更可信。
        val session = _formState.value.session?.takeIf {
            it.validAt(System.currentTimeMillis()) && it.uid == cleaned
        }
        if (session != null) {
            _formState.update {
                it.copy(
                    uid = cleaned,
                    uidState = CoolapkUidState.Verified(session.nickname, session.avatar),
                    confirmedSetKey = if (uidChanged) null else it.confirmedSetKey,
                )
            }
            // 号可能刚换过：手里那几枚包的归属是照上一个号问的，补问一次。
            recheckEligibility()
            return
        }
        _formState.update {
            it.copy(
                uid = cleaned,
                uidState = CoolapkUidState.Checking,
                confirmedSetKey = if (uidChanged) null else it.confirmedSetKey,
            )
        }
        lookupJob = viewModelScope.launch {
            delay(UID_DEBOUNCE_MS)
            runLookup(cleaned)
        }
    }

    fun retryUidLookup() {
        val uid = _formState.value.uid
        if (!ModuleContribution.isValidUid(uid) || _formState.value.submitting) return
        lookupJob?.cancel()
        _formState.update { it.copy(uidState = CoolapkUidState.Checking) }
        lookupJob = viewModelScope.launch { runLookup(uid) }
    }

    private suspend fun runLookup(uid: String) {
        val result = try {
            ModuleContribution.lookupCoolapkUser(uid)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            CoolapkUidLookup.Unavailable
        }
        // 结果回来时用户可能已经改了输入：只认当前输入仍然是这次查的那个 UID 的结论。
        if (_formState.value.uid != uid) return
        _formState.update { it.copy(uidState = result.toState()) }
        if (result is CoolapkUidLookup.Verified) {
            ModuleUploadPrefs.rememberUid(uid)
            // 刚核实通过：之前那一趟 checkBatch 因为没有可信 uid 只能回 UNKNOWN，补问。
            recheckEligibility()
        }
    }

    fun setConsent(checked: Boolean) {
        _formState.update { it.copy(consent = checked) }
    }

    /**
     * 「我已写进签名」。
     *
     * 勾上时记下**此刻**的集合指纹，而不是一个 true：之后任何 id / 包 / nonce 变化
     * 都会让指纹对不上，勾选自动失效（[ModuleUploadFormState.signatureValid]）。
     */
    fun setSignatureConfirmed(checked: Boolean) {
        _formState.update { state ->
            state.copy(
                confirmedSetKey = if (checked) state.proof?.setKey else null,
            )
        }
    }

    fun consumeNotice() {
        _formState.update { it.copy(notice = null) }
    }

    // ── 长期令牌（九十天免改签名）────────────────────────────────────────────

    /**
     * 进页面时读本地那一张令牌，并顺手问一次服务端它还在不在（[SESSION_CHECK_TTL_MS]
     * 内刚验过则跳过这次网络请求，直接按本地这份恢复已验证态）。
     *
     * 两步都是「只升不降」：
     * - 本地读到就直接放进状态（`validAt` 已经滤掉到期/坏掉的），界面立刻是「已验证」；
     * - 服务端那一次问出结果、且拿回的 uid 与本地一致，就用服务端那份（昵称/头像/到期时刻
     *   都可能是九十天里改过的）；**问不出来什么都不改** —— 网络抖一次不该把用户的便利抹掉。
     */
    fun refreshSession() {
        val stored = ModuleUploadPrefs.readSession()
        if (stored == null) {
            // 这里也要推一格代次、也要掐掉在飞的那次核实：否则「清盘（或换了个 ViewModel
            // 实例）→ 旧 checkSession 晚到 → writeSession 把令牌写回磁盘」这条路还开着。
            // 上一版把代次只加在有令牌那一支，等于默认「没令牌时不会有人在飞」。
            sessionEpoch++
            sessionJob?.cancel()
            // 令牌没了，承诺也必须回到未勾：身份页的「验证并继续」本来就要求先勾统一承诺。
            _formState.update { it.copy(session = null, sessionChecking = false, consent = false) }
            // 手上没有令牌：身份页就是这一趟的起点。核验通过写下令牌之前，列表与表单
            // 都不该露出来（否则用户会在一个「提交必被 403 拒」的界面上白填一遍）。
            _step.value = UploadStep.IDENTITY
            return
        }
        // 本地这张令牌只可能在身份页勾过统一承诺之后签发（评论级令牌 0..1 除外，它
        // 本来就不够投稿、会留在身份页）。进程重建后如果不把 consent 一起接回来，表单上
        // 没有任何地方能再勾它：提交判据一直报 CONSENT，底部只显示「还差 1 项才能上传」，
        // 而用户明明已经填好了一切、也早就验证过身份 —— 所以令牌在，承诺就视为已同意。
        val uploadLevel = stored.level !in 0..1
        _formState.update {
            it.copy(
                session = stored,
                sessionChecking = true,
                consent = it.consent || uploadLevel,
                // 上传令牌在本地恢复时就把 uid/uidState 对齐：否则在首次 /session/check
                // 返回前的窗口里（或它 Unavailable 时）uid 为空，sessionMatchesUid 为 false，
                // 仓库导入弹窗会误判成「需要核实身份」并把用户踢去身份页。
                // 令牌真失效时由服务端 401 兜底，安全边界不变。
                uid = if (uploadLevel) stored.uid else it.uid,
                uidState = if (uploadLevel) {
                    CoolapkUidState.Verified(stored.nickname, stored.avatar)
                } else {
                    it.uidState
                },
            )
        }
        // 磁盘上有令牌就先把人放进列表：核实要出网，慢网下（超时八秒）把人钉在身份页
        // 盯着「为什么要验证」没有道理 —— 他本来就已经验过。核实回 Invalid 会把他退回
        // 身份页，那才是他该看到的地方；回 Unavailable 则留在列表（本地那份照常到期）。
        // 例外：评论级令牌（level 0..1，mode=comment 签发的）够点赞评论、不够投稿，
        // 留在身份页 —— 预填好的身份与「等级不足」的提示卡摆在那里，比把人放进一个
        // 提交必被 403 拒的列表里说得清楚。
        if (_step.value == UploadStep.IDENTITY && stored.level !in 0..1) openFormAfterVerifyOrList()
        sessionJob?.cancel()
        sessionJob = null
        // 这一趟的身份：退出/重开之后回来的旧结果一律不许落地（见 [signOut]）。
        val epoch = ++sessionEpoch
        // 30 分钟内刚向服务端核验过同一张令牌：直接按本地这份恢复「已验证」，
        // 不再每次进上传链路都打 `/session/check`（它只回答「令牌还活着吗」，
        // 短时间内重复问答案不会变；吊销由写操作 401 兜底）。失效/退出会清掉 checkedAt，
        // 手动换令牌也会刷新它。
        val checkedAt = ModuleUploadPrefs.sessionCheckedAt(stored.token)
        val now = System.currentTimeMillis()
        if (checkedAt > 0L && now - checkedAt < SESSION_CHECK_TTL_MS) {
            _formState.update {
                it.copy(
                    session = stored,
                    sessionChecking = false,
                    consent = it.consent || uploadLevel,
                    uid = stored.uid,
                    uidState = CoolapkUidState.Verified(stored.nickname, stored.avatar),
                )
            }
            return
        }
        sessionJob = viewModelScope.launch {
            val result = try {
                ModuleContribution.checkSession(stored.token)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                SessionCheck.Unavailable
            }
            if (epoch != sessionEpoch) return@launch
            when (result) {
                is SessionCheck.Valid -> {
                    // 服务端换了身份（同一张令牌绑的 uid 变了，理论上不会发生）：以服务端为准。
                    ModuleUploadPrefs.writeSession(result.session)
                    // 头像/昵称同步进 uidState：顶栏「上传记录」按钮画的是 uidState 里的
                    // 头像（见 ModuleUploadScreen 的 avatarUrl 推导），只写 session 的话，
                    // 用户没进过表单时列表顶栏永远是历史图标，「我是谁」答不出来。
                    _formState.update {
                        it.copy(
                            session = result.session,
                            sessionChecking = false,
                            // 服务端确认令牌有效：同本地读到令牌一样，可投稿令牌视作已同意统一承诺。
                            consent = it.consent || result.session.level !in 0..1,
                            uid = result.session.uid,
                            uidState = CoolapkUidState.Verified(result.session.nickname, result.session.avatar),
                        )
                    }
                    // 令牌已经确认可用：身份页不该再挡在前面（进页面时若落在身份页，回列表）。
                    // 评论级令牌例外：它够点赞评论、不够投稿，留在身份页（预填身份 + 等级提示）。
                    if (_step.value == UploadStep.IDENTITY && result.session.level !in 0..1) {
                        openFormAfterVerifyOrList()
                    }
                }

                // 服务端**明确**说这张失效了（或本地这串形状已坏）：必须抹掉。
                // 留着它就是这条链上的 P0 —— sessionActive 仍为真，签名区整段收起，
                // 用户拿不到「要改签名」的界面，提交必被 403 拒。
                SessionCheck.Invalid -> {
                    ModuleUploadPrefs.clearSession()
                    _formState.update {
                        it.copy(
                            session = null,
                            sessionChecking = false,
                            // 令牌被服务端判失效：承诺随令牌一起作废，回身份页重新勾。
                            consent = false,
                            // 那串口令也没有依据了：勾选必须重新来。
                            confirmedSetKey = null,
                            // 「已验证」这个结论本来是照着令牌写的（见 updateUid 的会话捷径），
                            // 令牌一没就必须回到「未核实」。这里**不**调 updateUid：那是用户
                            // 主动改号才会走的路，它会白打一次 /user 反查，而这次是服务端
                            // 说失效 —— 反查成功也救不回令牌，失败还会盖上一层「没查成」。
                            uidState = if (it.uid.isBlank()) {
                                it.uidState
                            } else {
                                CoolapkUidState.Empty
                            },
                            notice = res.getString(R.string.module_upload_session_expired),
                        )
                    }
                    // 令牌失效 = 手上没有核验过的身份：退回身份页重新换一张。
                    _step.value = UploadStep.IDENTITY
                }

                // 没问出来（网络/超时/脏应答）：保留本地那份（它自己会按 expiresAt 到期），
                // 只是不再显示「核实中」。网络抖一次不该把用户九十天的便利抹掉。
                SessionCheck.Unavailable -> {
                    _formState.update { it.copy(sessionChecking = false) }
                }
            }
        }
    }

    /**
     * 心跳：每 [SESSION_TICK_MS] 把 [ModuleUploadFormState.nowTick] 往前推一次。
     *
     * 存在的唯一理由见 `nowTick` 的注释：`sessionActive` 依赖「现在几点」，而时间流逝
     * 本身不会触发重组。手里没有令牌时不动状态（不让整张表单每 30 秒白重组一次）。
     */
    private fun startSessionTicker() {
        if (tickerJob?.isActive == true) return
        tickerJob = viewModelScope.launch {
            while (isActive) {
                delay(SESSION_TICK_MS)
                // 只有表单页会把 sessionActive 画出来；停在列表/记录页时每 30 秒唤醒一次
                // 进程改状态纯属浪费电。
                if (_step.value != UploadStep.FORM) continue
                val now = System.currentTimeMillis()
                val snapshot = _formState.value
                val session = snapshot.session
                // 令牌在表单页上过期：这一版表单里已经不再摆「改签名」那一段（身份验过才有
                // 表单），留着只会把人钉在「还差一项」上、找不到能勾的地方 —— 退回身份页重来。
                // 提交中不动：半路把人踢走比让他按一下重试更糟。
                if (!snapshot.submitting && session != null && !session.validAt(now)) {
                    sessionJob?.cancel()
                    sessionJob = null
                    sessionEpoch++
                    ModuleUploadPrefs.clearSession()
                    _formState.update { it.copy(session = null, nowTick = now, consent = false) }
                    _step.value = UploadStep.IDENTITY
                    postMessage(res.getString(R.string.module_upload_identity_expired))
                    continue
                }
                _formState.update { state ->
                    if (state.session == null) state else state.copy(nowTick = now)
                }
            }
        }
    }

    /**
     * 「退出验证」：本地抹掉 + 吊销服务端那一张。
     *
     * 本地先抹、再发吊销（顺序不能反）：吊销请求可能因为网络挂很久，而用户的意图是
     * 「这台设备立刻不再记住我」—— 界面必须马上回到「要改签名」那条路。
     */
    fun signOut() {
        val current = _formState.value
        val token = current.session?.token
        // 在飞的那一次 /session/check 必须先掐掉，并把 epoch 推一格：它八秒后回来时
        // 会无条件 writeSession + 把界面改回「已验证」，而服务端那张刚刚被吊销 ——
        // 用户点的是「退出验证」，看到的却是自己又被验证了一遍。
        sessionJob?.cancel()
        sessionJob = null
        sessionEpoch++
        ModuleUploadPrefs.clearSession()
        // 进度是「这个账号的投稿」的投影：令牌一没，它就不再有依据（下一张令牌可能是
        // 另一个 UID）。不清的话，换账号之后记录页会先闪一遍上一个人的进度。
        progressJob?.cancel()
        progressJob = null
        closeProgress()
        // 「我投过的模块」同样是这个账号的投影：不清的话，记录页会继续列出上一个账号的
        // 模块名/版本/上传者（那份数据来自 GET /mine，令牌一没就没有依据了）。取消在飞请求
        // 再落 needVerify，与 refreshMine 在没有令牌时的落点保持一致。
        mineJob?.cancel()
        mineJob = null
        mineFetchedAt = 0L
        mineFetchedUid = null
        _mineState.value = MineState(needVerify = true)
        _listState.update {
            it.copy(progress = emptyMap(), progressLoading = false, progressError = null)
        }
        _formState.update {
            it.copy(
                session = null,
                sessionChecking = false,
                // 退出验证 = 清掉这张令牌带来的全部结论，统一承诺也回到未勾（注释里一直这么写、
                // 之前漏了这一步，导致退出后身份页的承诺还亮着）。
                consent = false,
                confirmedSetKey = null,
                // 令牌没了，「已验证」这个结论也就没有依据了：那条捷径（updateUid 里跳过
                // /user 的分支）是照着会话写的，会话一没就必须回到「未核实」。否则界面会
                // 一直显示「已验证」，而提交判据其实已经要求改签名 —— 说的人和做的人对不上。
                //
                // 这里**不**调 updateUid：那是「用户改了号」才会走的路，它会白打一次
                // /user 反查（烧酷安风控配额），失败还会在「我主动退出」之后盖一层
                // 「没查成」——语义完全对不上。UID 那串数字留在输入框里，用户想回来时
                // 自己点重试即可。
                uidState = if (it.uid.isBlank()) it.uidState else CoolapkUidState.Empty,
            )
        }
        // 「退出验证」的语义是「换一个上传身份」：回到身份页，而不是留在列表里一个
        // 既没有令牌、也没有核验结论的界面上（那种界面上提交按钮必然是灰的，却没人解释为什么）。
        _step.value = UploadStep.IDENTITY
        if (token.isNullOrBlank()) return
        // 吊销必须挂在 NonCancellable 上：这个协程原本属于 viewModelScope，用户点完
        // 「退出验证」随手一返回，路由销毁 → 作用域取消 → 请求根本没发出去，而服务端
        // 那张令牌会继续有效九十天。本地抹掉只解决这台设备，不解决那张令牌。
        viewModelScope.launch {
            withContext(NonCancellable) {
                // 先记账、再吊销：吊销请求最长要等一次 QUERY_TIMEOUT，这期间进程可能被杀
                // —— 先把「这张令牌还活着」记在盘上，才不会连它一起带走。先入队也让
                // 「登出后立刻重进投稿页」读到的不再是空队列。
                ModuleUploadPrefs.addPendingRevoke(token)
                val revoked = runCatching { ModuleContribution.revokeSession(token) }.getOrDefault(false)
                if (revoked) {
                    ModuleUploadPrefs.removePendingRevoke(token)
                } else {
                    // 服务端没确认吊销（断网、超时、非 2xx，或限流命中时它回的 skipped）：
                    // 用户看到的是「我退了」，而那张令牌还活着（九十天）。留在待办里等下次。
                    Log.w(TAG, "revokeSession not confirmed, kept for retry")
                }
            }
        }
    }

    /**
     * 补做「上次没吊销成」的令牌。
     *
     * 服务端吊销是幂等的（令牌不存在也回 ok），所以重试没有副作用；只有服务端**确认**
     * 吊销了才从待办里划掉，否则留在盘上等下一次。进投稿链路时顺手跑一次（见 [onEnter]）。
     */
    private fun retryPendingRevokes() {
        // 防重入：这个函数挂在 onEnter 上，用户来回进出投稿页会连着调几次；上一次还在
        // 解信封、发请求时再来一次只是白干一遍。
        if (pendingRevokeJob?.isActive == true) return
        pendingRevokeJob = viewModelScope.launch {
            withContext(NonCancellable) {
                // 读队列要解每一张信封（Keystore 调用），不能放在主线程上做。
                val pending = ModuleUploadPrefs.pendingRevokes()
                for (pendingToken in pending) {
                    val revoked = runCatching { ModuleContribution.revokeSession(pendingToken) }.getOrDefault(false)
                    if (revoked) {
                        ModuleUploadPrefs.removePendingRevoke(pendingToken)
                    } else {
                        Log.w(TAG, "pending revoke still failing")
                    }
                }
            }
        }
    }

    // ── 身份（用一次签名核验换九十天令牌）──────────────────────────────────

    /** 身份页上那条错误提示读过了就收起来，别一直压着。 */
    fun consumeVerifyError() {
        _formState.update { if (it.verifyError == null) it else it.copy(verifyError = null) }
    }

    /**
     * 「换一串」：换掉本机的身份验证串。
     *
     * 用户点它等于承认「签名里那串我不打算再用了」。换完必须重新把新承诺抄进签名 ——
     * 所以顺手把核验错误清掉、把承诺勾选也清掉（勾的是旧串那一次）。
     *
     * **不吊销手里的令牌**：令牌是服务端按旧串发的，仍然有效到到期为止；换串只影响
     * 「下次要换令牌时用哪一串」，不是「退出验证」。
     */
    fun renewIdentityCommit() {
        val state = _formState.value
        if (state.verifying) return
        _formState.update {
            it.copy(
                identitySecret = ModuleUploadPrefs.renewIdentitySecret(),
                verifyError = null,
                // 换了一串就是换了一组输入指纹，失败账本跟着归零：否则「刚失败过」的
                // 冷却是按旧串记的，用户换了串还要陪着等。
                verifyFailures = 0,
                verifyCooldownUntil = 0L,
                // 旧的「我抄好了」是对旧串说的，新串还没抄：这个勾必须重新打。
                consent = false,
            )
        }
    }

    /**
     * 「我已升级，重新验证」：解除按 UID 记的「等级不足」禁用。
     *
     * 解除后**不预支任何判断** —— 只是把按钮重新点亮，点了还是走一次真实核验。
     * 之所以要有这个入口：等级是用户能自己改的事（发帖、评论涨等级），
     * 没有它的话这个人就永远停在这一屏，除了卸载重装没有别的路。
     */
    fun clearLevelBlock() {
        _formState.update {
            if (it.levelBlockedUid.isEmpty()) {
                it
            } else {
                it.copy(
                    levelBlockedUid = "",
                    verifyError = null,
                    verifyFailures = 0,
                    verifyCooldownUntil = 0L,
                )
            }
        }
    }

    /**
     * 失败后的冷却时长：30 秒起，连续失败翻倍，5 分钟封顶。
     *
     * 起手 30 秒够「忘了贴签名」的人回去贴一次；翻倍是挡「一直点」的那种，
     * 而不是为难偶尔手滑的人。成功即清零（见 [verifyIdentity]）。
     */
    private fun cooldownMillis(failures: Int): Long = when {
        failures <= 1 -> 30_000L
        failures == 2 -> 60_000L
        failures == 3 -> 120_000L
        else -> 300_000L
    }

    /**
     * 「验证身份」：拿签名里那串承诺对应的验证串换一张九十天的令牌。
     *
     * 成败都落在 [ModuleUploadFormState.verifyError] 上，**不弹一次性 Toast 就算完**：像
     * 「签名里没找到这串承诺」这种话必须留在原地，用户要对着它去改签名。
     *
     * 成功之后这一屏就再也不会出现（除非主动退出验证）：令牌写进磁盘，进页面直接是列表。
     */
    fun verifyIdentity() {
        val state = _formState.value
        if (state.verifying || !state.canVerify) return
        val uid = state.uid.trim()
        val secret = state.identitySecret
        // 冷却期内、或这个号已经被判过等级不足，就别再打这一枪：结果必然一样，只是白烧额度。
        // 界面上的按钮已经禁用了，这里再挡一次是因为「禁用」只是观感，真正的判据在这。
        if (state.verifyCooldownUntil > System.currentTimeMillis()) return
        if (state.levelBlockedUid == uid) return
        _formState.update { it.copy(verifying = true, verifyError = null) }
        identityJob?.cancel()
        identityJob = viewModelScope.launch {
            val outcome = try {
                ModuleContribution.issueIdentitySession(
                    coolapkUid = uid,
                    secret = secret,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                // 原文（"timeout"、"Unable to resolve host" 之类）不进界面：只留稳定错误码，
                // 界面按码映射成 string 资源文案；原始异常进日志，便于排查。
                Log.w(TAG, "verifyIdentity failed", e)
                IssueOutcome(
                    message = text(R.string.module_upload_verify_network_failed),
                    code = VERIFY_NETWORK_ERROR_CODE,
                )
            }
            _formState.update { it.copy(verifying = false) }
            if (!outcome.ok) {
                _formState.update { fail ->
                    when {
                        // 等级不足是**用户事实**：记住这个号，按钮换成「我已升级，重新验证」，
                        // 不这样做他就会一遍遍点同一颗按钮、我们一遍遍回同一个 403。
                        // 不写红字：底下那条提示本来就会用红字说同一件事，还带着解除入口，
                        // 两处都说等于同一句话在屏幕上喊两遍。
                        outcome.code == LEVEL_TOO_LOW_CODE ->
                            fail.copy(
                                verifying = false,
                                verifyError = null,
                                levelBlockedUid = uid,
                            )
                        // 形状不对 / 没生成好这类根本没发请求，冷却它没有意义。
                        outcome.code == IDENTITY_REQUIRED_CODE ->
                            fail.copy(verifying = false, verifyError = outcome.message)
                        else -> {
                            val failures = fail.verifyFailures + 1
                            fail.copy(
                                verifying = false,
                                verifyError = outcome.message,
                                verifyFailures = failures,
                                verifyCooldownUntil = System.currentTimeMillis() + cooldownMillis(failures),
                            )
                        }
                    }
                }
                return@launch
            }
            val grant = outcome.session ?: return@launch
            val identity = outcome.identity
            // 昵称必须在 adoptGrant **之前**落到状态里：adoptGrant 拿 state.nickname 拼
            // UploadSession，拼出一份昵称为空的令牌，下次 /session/check 会把它当脏应答
            // （Unavailable）—— 这次核验的效果在下次进页面时就被打回原形。
            if (identity != null) {
                _formState.update {
                    it.copy(uidState = CoolapkUidState.Verified(identity.nickname, identity.avatar))
                }
            }
            adoptGrant(grant, uid)
            ModuleUploadPrefs.rememberUid(uid)
            _formState.update {
                it.copy(
                    // 统一承诺在身份页勾过了：它是「这个人愿意为自己的上传负责」的一次性
                    // 声明，不该在每次上传时再问一遍。退出验证会把它连同令牌一起清掉。
                    consent = true,
                    verifyError = null,
                    // 验证成功就把失败账本清干净：下一次（九十天后换令牌）从零开始。
                    verifyFailures = 0,
                    verifyCooldownUntil = 0L,
                    levelBlockedUid = "",
                    // 令牌到手，那串口令与勾选都没有依据了：下次要改签名时从干净状态开始。
                    confirmedSetKey = null,
                )
            }
            openFormAfterVerifyOrList()
            postMessage(res.getString(R.string.module_upload_identity_verified))
        }
    }

    /**
     * 评论区验证页的轻量进页准备：备好验证串、预填上次核实过的 UID、读一遍本地令牌。
     *
     * 与 [onEnter] 的差别：那是投稿链路的入口（拉投稿列表、启动进度轮询），评论验证
     * 用不上；这里只做身份屏自己需要的两件事。幂等 —— 详情页与验证页来回切时只在
     * 第一次生效，后面的都是空操作。
     */
    fun prepareForCommentVerify() {
        if (commentPrepared) return
        commentPrepared = true
        _formState.update { it.copy(identitySecret = ModuleUploadPrefs.ensureIdentitySecret()) }
        if (_formState.value.uid.isEmpty()) {
            // 上次核实过的 UID 还记得就替用户填上：防抖反查会把「已找到」挂出来，
            // 用户进来基本只需要点一次「验证身份」。
            ModuleUploadPrefs.lastUid().takeIf { it.isNotEmpty() }?.let { updateUid(it) }
        }
        refreshSession()
    }

    private var commentPrepared = false

    /**
     * 「评论区验证」：与 [verifyIdentity] 同一条 /session/issue，但走评论模式。
     *
     * 与投稿验证的三处不同：
     * - 不要求承诺勾选与验证串（mode=comment 时服务端跳过签名核对，等级门槛也放宽）；
     * - 成功后**不**切投稿的步骤、不弹 Toast、不动 consent —— 这张令牌只服务评论区；
     * - 成功走 [onSuccess] 回调，由界面决定去留（评论验证页按它 pop 回详情页）。
     */
    fun verifyForComment(onSuccess: () -> Unit) {
        val state = _formState.value
        if (state.verifying) return
        val uid = state.uid.trim()
        // 评论模式只要求「酷安那边确实有这个号」：验证串与承诺是投稿链路的事。
        if (state.uidState !is CoolapkUidState.Verified) return
        if (state.verifyCooldownUntil > System.currentTimeMillis()) return
        if (state.levelBlockedUid == uid) return
        _formState.update { it.copy(verifying = true, verifyError = null) }
        identityJob?.cancel()
        identityJob = viewModelScope.launch {
            val outcome = try {
                ModuleContribution.issueIdentitySession(
                    coolapkUid = uid,
                    secret = state.identitySecret,
                    mode = "comment",
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Log.w(TAG, "verifyForComment failed", e)
                IssueOutcome(
                    message = text(R.string.module_upload_verify_network_failed),
                    code = VERIFY_NETWORK_ERROR_CODE,
                )
            }
            _formState.update { it.copy(verifying = false) }
            if (!outcome.ok) {
                _formState.update { fail ->
                    when {
                        // 与投稿验证同一套账本：等级不足记住这个号（评论模式下服务端理论上
                        // 放行所有等级，拦着防旧版服务端），其余按失败次数进冷却。
                        outcome.code == LEVEL_TOO_LOW_CODE ->
                            fail.copy(
                                verifying = false,
                                verifyError = null,
                                levelBlockedUid = uid,
                            )
                        outcome.code == IDENTITY_REQUIRED_CODE ->
                            fail.copy(verifying = false, verifyError = outcome.message)
                        else -> {
                            val failures = fail.verifyFailures + 1
                            fail.copy(
                                verifying = false,
                                verifyFailures = failures,
                                verifyCooldownUntil = System.currentTimeMillis() + cooldownMillis(failures),
                            )
                        }
                    }
                }
                return@launch
            }
            val grant = outcome.session ?: return@launch
            val identity = outcome.identity
            if (identity != null) {
                _formState.update {
                    it.copy(uidState = CoolapkUidState.Verified(identity.nickname, identity.avatar))
                }
            }
            // 就地拼会话而不走 adoptGrant：那边拿表单上的 nickname 拼，评论页没人填过它
            // （拼出来是空的，评论区署名会缺名字）；这里昵称/头像用刚核实到的那份，
            // 等级直接抄 grant 的（评论级令牌 level 0..1，上传页见到它会留在身份页提示）。
            val verified = _formState.value.uidState as? CoolapkUidState.Verified
            val session = UploadSession(
                token = grant.token,
                uid = uid,
                nickname = identity?.nickname ?: verified?.nickname.orEmpty(),
                avatar = verified?.avatar.orEmpty(),
                expiresAt = grant.expiresAt,
                level = grant.level,
            )
            if (session.wellFormed) {
                ModuleUploadPrefs.writeSession(session)
                _formState.update { it.copy(session = session) }
            }
            ModuleUploadPrefs.rememberUid(uid)
            _formState.update {
                it.copy(
                    verifyError = null,
                    verifyFailures = 0,
                    verifyCooldownUntil = 0L,
                    levelBlockedUid = "",
                )
            }
            onSuccess()
        }
    }

    private var identityJob: Job? = null

    // ── 我投过的模块（GET /mine）────────────────────────────────────────────

    /**
     * 拉「我投过的模块」。
     *
     * 没有有效令牌时**不发请求**，直接落到 [MineState.needVerify]：服务端对没带令牌的
     * 请求只会回 `ok:false`（也就是 NeedVerify），发出去只是多等一次超时再得到同一个结论。
     *
     * 四个落点各自对应的界面动作不同，所以状态里不是一句「加载失败」而是四个标志
     * （见 [MineState] 的注释）——把「读不到索引」显示成「你没有模块」，用户会重投一遍。
     */
    fun refreshMine(force: Boolean = false) {
        if (mineJob?.isActive == true) return
        val session = ModuleUploadPrefs.readSession()
        val token = session?.token?.takeIf { it.isNotBlank() }
        val uid = session?.uid.orEmpty()
        // 记录页列表也是读多改少：缓存期内（[MINE_AUTO_REFRESH_MS]）直接复用内存里的那份，
        // 不再每次进页面都打一次 /mine 并转圈；下拉刷新走 force = true 绕过。
        val mine = _mineState.value
        if (!force && mineFetchedAt > 0L && mineFetchedUid == uid &&
            System.currentTimeMillis() - mineFetchedAt < MINE_AUTO_REFRESH_MS &&
            !mine.failed && !mine.needVerify && !mine.degraded
        ) {
            return
        }
        if (token == null) {
            mineJob?.cancel()
            mineFetchedAt = 0L
            mineFetchedUid = null
            _mineState.value = MineState(needVerify = true)
            return
        }
        _mineState.update {
            it.copy(loading = true, needVerify = false, failed = false, message = null)
        }
        mineJob = viewModelScope.launch {
            // Task H：静态快照（index + ownership/mine）本地拼装优先，失败再回落 Worker /mine。
            val result = try {
                ModuleContribution.fetchMineStaticFirst(token, uid)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                MineResult.Failed
            }
            if (!isActive) return@launch
            // 只有拿到完整名单才记缓存时间；degraded（索引读不到）不算，下次进页面重试。
            val cacheable = result is MineResult.Ok && !result.degraded && uid.isNotEmpty()
            mineFetchedAt = if (cacheable) System.currentTimeMillis() else 0L
            mineFetchedUid = if (cacheable) uid else null
            _mineState.update { state ->
                when (result) {
                    // degraded 时服务端回的就是空列表，但语义是「索引读不到」而不是
                    // 「一枚都没投过」：modules 照实落（空），degraded 单独带出去，
                    // 绝不能在列表为空时把它抹成 false。
                    is MineResult.Ok -> {
                        // 刚提交、还没收录的模块不在 /mine 里：把本机记下的那几枚补进来，
                        // 服务端名单已经覆盖到的（同 id 且版本号不低于本机记录）就划掉本机记录。
                        val pending = if (uid.isNotEmpty()) {
                            ModuleUploadPrefs.readPendingSubmissions(uid)
                        } else {
                            emptyList()
                        }
                        val remaining = if (!result.degraded && pending.isNotEmpty()) {
                            pending.filterNot { row ->
                                result.modules.any { it.id == row.id && it.versionCode >= row.versionCode }
                            }
                        } else {
                            pending
                        }
                        if (uid.isNotEmpty() && remaining.size != pending.size) {
                            ModuleUploadPrefs.writePendingSubmissions(uid, remaining)
                        }
                        state.copy(
                            loading = false,
                            modules = mergeMineRows(result.modules, remaining),
                            degraded = result.degraded,
                            needVerify = false,
                            failed = false,
                        )
                    }

                    MineResult.NeedVerify -> state.copy(
                        loading = false,
                        degraded = false,
                        needVerify = true,
                        failed = false,
                    )

                    // 失败不清空已有名单：网络抖一次不该让用户眼前一空；
                    // 但手里明明有一份旧名单时要说一句「这份没刷新」，否则它静默过期。
                    MineResult.Failed -> state.copy(
                        loading = false,
                        needVerify = false,
                        failed = true,
                        message = state.modules.takeIf { it.isNotEmpty() }
                            ?.let { res.getString(R.string.module_upload_mine_failed) },
                    )
                }
            }
        }
    }

    /** 已经弹过的那句补充说明别留到下一次。 */
    fun consumeMineMessage() {
        _mineState.update { if (it.message == null) it else it.copy(message = null) }
    }

    // ── 收录进度（GET /progress）────────────────────────────────────────────

    /**
     * 问一次「我投过的这些现在到哪一步了」。
     *
     * 没有令牌就不发请求：服务端只会回 `session_missing`，白等一次超时之后得到的
     * 还是同一句「暂时查不到」。进度是**补充信息**，令牌失效时不把用户踢回身份页 ——
     * 正在看的是自己的投稿记录，回身份页会把这一屏的上下文也丢掉。
     *
     * 失败不清空已有那一份：网络抖一次就让步骤条全空，比显示几秒前的旧读数更难理解。
     * 但 [ModuleUploadListState.progressError] 会立起来，界面据此说明「这份没刷新」。
     */
    fun refreshProgress() {
        if (progressJob?.isActive == true) return
        // 终点记录（已收录 / 未通过收录）时间线不会变，本机已缓存时不再去刷新它们：
        // 当前弹层里所有版本都已命中终态缓存，直接跳过这一趟 /progress。
        val dialogIds = _listState.value.progressDialogIds
        if (dialogIds != null && allVersionsTerminalCached(dialogIds)) {
            _listState.update { it.copy(progressLoading = false, progressError = null) }
            return
        }
        val session = ModuleUploadPrefs.readSession()
        val token = session?.token?.takeIf { it.isNotBlank() }
        val sessionUid = session?.uid.orEmpty()
        if (token == null) {
            _listState.update {
                it.copy(
                    progressLoading = false,
                    progressError = res.getString(R.string.module_upload_progress_unavailable),
                )
            }
            return
        }
        _listState.update { it.copy(progressLoading = true, progressError = null) }
        progressJob = viewModelScope.launch {
            // Task H：progress.json 静态快照 + mine/subs 台账本地过滤优先（不耗 Worker 额度，
            // 60s 轮询也走静态）；快照不可用时 fetchProgressStaticFirst 内部回落 Worker /progress。
            val pendingKeys = if (sessionUid.isNotEmpty()) {
                ModuleUploadPrefs.readPendingSubmissions(sessionUid).map { it.id to it.versionCode }
            } else {
                emptyList()
            }
            val outcome = try {
                fetchProgressStaticFirst(token, sessionUid, pendingKeys)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                // fetchProgressStaticFirst 自己承诺不抛；留这一层只是不想让将来某次改动把
                // 一个「查不到」变成一次崩溃。
                ProgressOutcome.Failed("unexpected")
            }
            if (!isActive) return@launch
            _listState.update { state ->
                when (outcome) {
                    is ProgressOutcome.Ok -> {
                        // 按 id@版本号 建索引；已到终点的旧记录原样保留（见 mergeProgressWithCache）。
                        val merged = mergeProgressWithCache(state.progress, outcome.items)
                        state.copy(
                            progressLoading = false,
                            progressError = null,
                            progress = merged,
                            // 只在成功时打点：失败的那一趟留给自动查下次进页面补发。
                            progressFetchedAt = System.currentTimeMillis(),
                        )
                    }

                    is ProgressOutcome.Failed ->
                        if (outcome.message == PROGRESS_SESSION_EXPIRED) {
                            // 令牌失效（worker 401）：轮询就地熄火，弹层留着把「请重新验证」
                            // 说清楚——这是登录问题，不是「暂时查不到」的网络抖动。
                            progressPollJob?.cancel()
                            state.copy(
                                progressLoading = false,
                                progressError = res.getString(R.string.module_upload_progress_session_expired),
                            )
                        } else {
                            state.copy(
                                progressLoading = false,
                                progressError = res.getString(R.string.module_upload_progress_unavailable),
                            )
                        }
                }
            }
            // 落盘放在状态更新之后：失败重试不会重复写盘，只把终态条目写入当前账号名下。
            if (outcome is ProgressOutcome.Ok && sessionUid.isNotEmpty()) {
                ModuleUploadPrefs.writeProgressCache(sessionUid, _listState.value.progress)
            }
        }
    }

    /** 把磁盘上缓存的终态进度接回内存；同一进程里已有更新鲜的值时保留内存那一份。 */
    private fun restoreProgressCache() {
        val uid = ModuleUploadPrefs.readSession()?.uid.orEmpty()
        if (uid.isEmpty()) return
        val cached = ModuleUploadPrefs.readProgressCache(uid)
        if (cached.isEmpty()) return
        _listState.update { state ->
            state.copy(progress = cached + state.progress)
        }
    }

    /**
     * 这几枚模块在 /mine 里列出的**所有版本**是否都已经有终态缓存
     * （已收录 / 未通过收录）。是的话说明它们的记录不会再变，不必再请求 /progress。
     */
    private fun allVersionsTerminalCached(ids: List<String>): Boolean {
        val idSet = ids.toSet()
        val modules = _mineState.value.modules.filter { it.id in idSet }
        if (modules.isEmpty()) return false
        // 有 id 在 /mine 里找不到版本清单时不当作「全是终态」——可能还有未加载的版本。
        if (modules.map { it.id }.toSet() != idSet) return false
        val progress = _listState.value.progress
        return modules.all { m ->
            progress[progressKey(m.id, m.versionCode)]?.isTerminalProgress() == true
        }
    }

    /** 记录页上所有已列出的版本是否都已是终态缓存（自动查据此跳过整个 /progress 请求）。 */
    private fun allMineVersionsTerminalCached(): Boolean {
        val modules = _mineState.value.modules
        if (modules.isEmpty()) return false
        val progress = _listState.value.progress
        return modules.all { m ->
            progress[progressKey(m.id, m.versionCode)]?.isTerminalProgress() == true
        }
    }

    /**
     * 进「上传记录」页的自动查：距上次成功不到 [PROGRESS_AUTO_REFRESH_MS] 就不重发。
     *
     * 与手动刷新的分界：弹层里的重试永远发（用户明确要新读数；命中终态缓存除外），
     * 自动查是省一次「打开页面必然撞上」的请求 —— worker 的 60 秒缓存没过期时，
     * 重问拿到的也是同一份。上一次失败的（[ModuleUploadListState.progressError] 非 null）
     * 不节流：进页面先补一发，别让用户手动点重试才能恢复。
     * 所有记录都已是终态缓存时连自动查也不发，见 [allMineVersionsTerminalCached]。
     */
    private fun refreshProgressIfStale() {
        val state = _listState.value
        // 所有记录都已是终态缓存：时间线不会再变，自动查整趟省掉，也不再去打 /progress。
        if (allMineVersionsTerminalCached()) return
        val fresh = state.progressFetchedAt > 0L &&
            System.currentTimeMillis() - state.progressFetchedAt < PROGRESS_AUTO_REFRESH_MS
        if (fresh && state.progressError == null) return
        refreshProgress()
    }

    /**
     * 打开这几个模块的进度弹层，并顺手拉一次。
     *
     * [ids] 是**模块 id**，弹层里按这个 id 列出它投过的每一版（版本号来自 /mine，
     * 进度本身来自 /progress）。用 id 而不是「id@版本号」作参数，是因为入口长在模块卡片上，
     * 用户点的是「这个模块」而不是「这一版」。
     */
    fun openProgress(ids: List<String>) {
        val unique = ids.distinct()
        if (unique.isEmpty()) return
        _listState.update { it.copy(progressDialogIds = unique) }
        // 这个模块投过的所有版本都已是终态缓存时，记录不会变，不请求也不轮询。
        if (allVersionsTerminalCached(unique)) {
            _listState.update { it.copy(progressLoading = false, progressError = null) }
            return
        }
        refreshProgress()
        startProgressPolling()
    }

    /** 关掉进度弹层：同时停掉轮询，别让它在后台空转。 */
    fun closeProgress() {
        progressPollJob?.cancel()
        progressPollJob = null
        _listState.update { if (it.progressDialogIds == null) it else it.copy(progressDialogIds = null) }
    }

    /**
     * 弹层开着时每 60 秒再问一次（[PROGRESS_POLL_INTERVAL_MS]）。
     *
     * 只在 [ModuleUploadListState.progressDialogIds] 非 null 时转：这是一条**人正在看**的
     * 信息，关掉之后继续请求既烧流量也烧服务端配额，而且没有第二条路能让用户看到结果。
     * `refreshProgress` 自带「上一次还没回来就不重发」，所以慢网络下不会堆请求。
     */
    private fun startProgressPolling() {
        if (progressPollJob?.isActive == true) return
        progressPollJob = viewModelScope.launch {
            while (isActive) {
                delay(PROGRESS_POLL_INTERVAL_MS)
                if (_listState.value.progressDialogIds == null) break
                val ids = _listState.value.progressDialogIds ?: break
                // 弹层里的版本都已经走到终态并落盘：记录不会再变，停止轮询。
                if (allVersionsTerminalCached(ids)) break
                refreshProgress()
            }
        }
    }

    /**
     * 提交成功之后顺手取这几条的进度。
     *
     * 不等待、不影响成功本身：拿不到就是空列表，结果卡照样显示「已提交」。
     * 只留**这一次提交的那几枚**（id + versionCode 都要对上），不能把整个账号的进度
     * 铺到结果卡上——用户会以为那几枚也刚刚提交。
     */
    private fun loadSubmittedProgress(submitted: List<SubmittedModule>) {
        if (submitted.isEmpty()) return
        val session = ModuleUploadPrefs.readSession()
        val token = session?.token?.takeIf { it.isNotBlank() } ?: return
        val uid = session.uid.orEmpty()
        viewModelScope.launch {
            // 刚提交的这几枚同时作为本机 pending 键喂给静态过滤，台账尚未导出时也能拿到兜底进度。
            val pendingKeys = submitted.map { it.id to it.versionCode }
            val items = when (val outcome = fetchProgressStaticFirst(token, uid, pendingKeys)) {
                is ProgressOutcome.Ok -> outcome.items.filter { item ->
                    submitted.any { it.id == item.id && it.versionCode == item.versionCode }
                }

                is ProgressOutcome.Failed -> emptyList()
            }
            if (items.isEmpty()) return@launch
            _formState.update { state ->
                val success = state.outcome as? UploadOutcome.Success ?: return@update state
                state.copy(outcome = success.copy(progress = items))
            }
            // 同一份进度也并进记录页那份表：从结果弹窗关掉后立刻进上传记录，
            // 徽标与进度弹层就地有读数，不必等下一趟 /progress。
            _listState.update { state ->
                state.copy(progress = mergeProgressWithCache(state.progress, items))
            }
        }
    }

    /**
     * 刚提交成功、尚未进索引的投稿先记到本机（按账号存），并立刻并进内存里的「我的模块」。
     *
     * `/mine` 只列已收录模块，这一笔在收录前不会出现在服务端名单里；本机记录与
     * [MineModule] 同形状，记录页的分组、版本清单、进度徽标都能直接消费。
     */
    private fun rememberPendingSubmissions(uid: String, submitted: List<SubmittedModule>) {
        if (submitted.isEmpty()) return
        val cleanUid = uid.trim().ifEmpty { ModuleUploadPrefs.readSession()?.uid.orEmpty() }.trim()
        if (cleanUid.isEmpty()) return
        val items = _formState.value.items
        val now = System.currentTimeMillis()
        val fresh = submitted.map { module ->
            val item = items.firstOrNull { it.id == module.id && it.versionCode == module.versionCode }
            MineModule(
                id = module.id,
                name = item?.name?.trim().orEmpty().ifBlank { module.id },
                author = item?.author?.trim().orEmpty(),
                version = item?.version?.trim().orEmpty(),
                versionCode = module.versionCode,
                sha256 = module.sha256,
                time = now,
            )
        }
        val mergedPending = (fresh + ModuleUploadPrefs.readPendingSubmissions(cleanUid))
            .associateBy { it.id to it.versionCode }
            .values
            .sortedByDescending { it.time }
        ModuleUploadPrefs.writePendingSubmissions(cleanUid, mergedPending)
        _mineState.update { state ->
            if (state.needVerify) state
            else state.copy(modules = mergeMineRows(state.modules, fresh))
        }
    }

    /**
     * 把本机记下的「已提交、待收录」条目并进服务端 `/mine` 名单。
     *
     * - 服务端已经给出同 id 且版本号不低于本机记录的条目 ⇒ 说明收录已完成，本机记录可以划掉；
     * - 否则保留，并接在服务端名单后面一起排序（时间倒序，同时间版本号大的在前）。
     */
    private fun mergeMineRows(server: List<MineModule>, pending: List<MineModule>): List<MineModule> {
        if (pending.isEmpty()) return server
        val serverKeys = server.map { it.id to it.versionCode }.toSet()
        val extra = pending.filter { row ->
            (row.id to row.versionCode) !in serverKeys &&
                server.none { it.id == row.id && it.versionCode > row.versionCode }
        }
        if (extra.isEmpty()) return server
        return (server + extra).sortedWith(
            compareByDescending<MineModule> { it.time }.thenByDescending { it.versionCode }
        )
    }

    /** 进度轮询协程（见 [startProgressPolling]）。 */
    private var progressPollJob: Job? = null

    /** 一次性进度请求（见 [refreshProgress]）。 */
    private var progressJob: Job? = null

    /**
     * 把服务端这一趟签发的令牌收进状态与磁盘。
     *
     * 三态（见 [BatchSubmitResult.session]）：null = 没签，保持原样；合法 = 换上新的
     * （有旧的就在旧的基础上续，身份沿用）。
     *
     * [submittedUid] 是**发请求时**那个 UID，不读实时状态：令牌是服务端按那一次的 uid
     * 签的，而提交期间输入框虽然被禁用，将来一旦放开就会出现「A 的令牌被记成 B 的身份」。
     */
    private fun adoptGrant(grant: SessionGrant?, submittedUid: String) {
        if (grant == null) return
        val current = _formState.value
        val uid = submittedUid.trim()
        if (uid.isEmpty()) return
        val base = current.session?.takeIf { it.uid == uid }
            ?: UploadSession(
                token = grant.token,
                uid = uid,
                nickname = current.nickname,
                avatar = "",
                expiresAt = grant.expiresAt,
            )
        val next = base.renewed(grant)
        if (!next.wellFormed) return
        // 换了一个 UID 的身份：上一账号的 /mine 缓存不能继续用。
        if (current.session?.uid != uid) {
            mineFetchedAt = 0L
            mineFetchedUid = null
        }
        ModuleUploadPrefs.writeSession(next)
        _formState.update { it.copy(session = next) }
    }

    private var sessionJob: Job? = null

    /**
     * 会话代次：每次 [refreshSession] 领一个号，[signOut] 把它推一格。
     *
     * 协程回来时号对不上就丢弃 —— 与 [submitGeneration] 同一个套路。没有它，
     * 「进页面 → 八秒内点退出验证」就会让在飞的那次核实把令牌写回磁盘与界面。
     */
    private var sessionEpoch = 0

    /** 心跳协程（见 [startSessionTicker]）。 */
    private var tickerJob: Job? = null

    // 上传由 [ModuleUploadTaskManager] 在独立作用域跑：身份 / nonce 随任务状态一起留在
    // 管理器里，结果落定时由它回填，本 ViewModel 不再另存一份会随进程丢的上下文。

    /**
     * 回到列表；表单内容保留，用户再挑一个包时接着上一批。
     *
     * 提交在飞时不放行：回列表后挑新包会让「这一批」在用户不知情时换掉，
     * 而写入结果的那一侧还以为屏幕上仍是刚提交的那一套。真要退出就先点表单上的
     * 「取消本次上传」（[cancelSubmit]）——那才是说得清的做法。
     */
    fun backToList() {
        // 只有表单那一屏要挡：上传在飞时退出去，屏幕上的状态就没人接了。
        // 记录页没有提交动作，任何时候都该退得回来。
        if (_step.value == UploadStep.FORM && _formState.value.submitting) return
        // 离开记录页时把进度弹层与轮询一并收掉：弹层是记录页里的东西，
        // 留着它会让 30 秒一轮的请求在列表页继续跑，而屏幕上没有任何进度可看。
        closeProgress()
        openFormAfterVerify = false
        _step.value = UploadStep.LIST
    }

    /**
     * 提交整批。
     *
     * 顺序：本地判据 → 人机校验 → 上传。
     *
     * 人机校验拿不到 token 就**不提交**（[TurnstileTokenProvider.getToken] 返回 null），
     * 只留一句「人机校验没完成，本次没有提交」；绝不拿空串或假 token 去试。
     *
     * 真正的 multipart 上传由进程级 [ModuleUploadTaskManager] 承载：协程不绑本 ViewModel，
     * 切后台 / 锁屏 / 页面重建后上传不随屏幕销毁；页面重建后新实例 attach 回在飞进度继续
     * 显示。字节进度由计数请求体逐块回报（[ModuleUploadFormState.bytesSent] /
     * [ModuleUploadFormState.totalBytes]），不是估算动画。
     */
    fun submit(turnstile: TurnstileTokenProvider) {
        val snapshot = _formState.value
        val limits = _listState.value.limits
        // 仓库导入（remote != null）走独立的 /repo-import/submit + status.json 轮询，
        // 不读文件、不走进程级 multipart 任务；首版规则是远程卡片必须单独提交。
        if (snapshot.items.any { it.remote != null }) {
            submitRemoteFlow(snapshot, limits, turnstile)
            return
        }
        // 两条路都不通时才拦：令牌那条（有效且绑的就是这个 UID）或签名那条（勾选后集合没变）。
        // 只看令牌的话，令牌过期/换了号而用户已经老老实实写好签名时，按钮亮着、
        // 点下去却只弹一句「请重新改一次签名」——正是他刚做完的事。
        if (!snapshot.sessionMatchesUid && !snapshot.signatureValid) {
            // 手里还攥着一张过期令牌：canSubmit 恒为 false，静默 return 会让用户对着
            // 一个灰掉的按钮猜原因。这里明说一句。
            if (snapshot.session != null) {
                _formState.update {
                    it.copy(notice = res.getString(R.string.module_upload_session_expired_submit))
                }
            }
            return
        }
        if (!snapshot.canSubmit(limits) || snapshot.submitting || snapshot.preparingSubmit) return
        // 进程级任务已在飞：不另起一路。
        if (ModuleUploadTaskManager.current().inFlight) return

        // 每次提交领一个号：结果回来时如果这一批已经不是当时那一批，就不许写进界面。
        val generation = ++submitGeneration
        pendingGeneration = generation
        // 入口先同步置位，再 launch：连点两次时第二次进函数就能读到已经是 true 的
        // preparingSubmit，不会都在协程排队前放过去。不能只靠按钮禁用态——重组发生前
        // 按钮可能还亮着，两次点击读到的都是旧状态。
        _formState.update {
            it.copy(
                preparingSubmit = true,
                submitting = false,
                outcome = null,
                notice = null,
                totalBytes = snapshot.items.sumOf { item -> item.sizeBytes },
                bytesSent = 0L,
            )
        }
        viewModelScope.launch {
            val token = try {
                turnstile.getToken()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                null
            }
            // 取令牌期间用户点了「取消」：号已经换掉，这一批作废，不能取消完又自己传起来。
            if (generation != submitGeneration) return@launch
            if (token.isNullOrBlank()) {
                _formState.update {
                    it.copy(
                        preparingSubmit = false,
                        notice = res.getString(R.string.module_upload_turnstile_failed),
                    )
                }
                return@launch
            }

            val batch = snapshot.items.map { item ->
                BatchZip(
                    file = File(item.path),
                    meta = ModuleUploadStaging.metaOf(item),
                    sha256 = item.sha256,
                    source = item.source.trim(),
                    repoUrl = item.repoUrl.trim(),
                    authorCoolapkUrl = item.authorCoolapkUrl.trim(),
                    authorGithubUrl = item.authorGithubUrl.trim(),
                    // 索引里记着仓库就等于「服务端会沿用」：用户留空不算没有来源。
                    boundRepo = item.indexRepoUrl.isNotBlank(),
                    fileName = item.fileName,
                )
            }
            ModuleUploadTaskManager.start(
                modules = batch,
                uid = snapshot.uid,
                nickname = snapshot.nickname,
                nonce = snapshot.nonce,
                turnstileToken = token,
                limits = limits,
                // 只有「令牌绑的 UID 就是这次提交的 UID」才带上：换了号还带着旧令牌，
                // 服务端会按「签名里没有本次口令」拒，而用户完全看不出为什么。
                sessionToken = snapshot.session?.takeIf { snapshot.sessionMatchesUid }?.token,
            )
            // 结果由 [attachUploadTask] 里的状态订阅落定；迟到的旧结果对不上号会被
            // [applySubmitResult] 丢弃。
        }
    }

    /**
     * 仓库导入（remote != null）的提交分支。
     *
     * 与本地 [submit] 的区别：
     * - 首版规则：远程卡片必须**单独提交**（队列里只有它一枚），与本地包混排时先引导移除；
     * - 只支持长期会话令牌（repo-import 系列接口不接受酷安签名口令路径），会话缺失直接引导核实身份；
     * - 不读文件、不走 [ModuleUploadTaskManager]，而是 POST /repo-import/submit 后在本协程里
     *   轮询 status.json，直到 done / failed / 超时；归档期间表单显示「后台归档中」加载态；
     * - 成功后复用本地投稿的结果弹窗、本机 pending 记录与 /progress 进度查询，
     *   失败走同一个 [UploadOutcome.Failure] 展示。
     */
    private fun submitRemoteFlow(
        snapshot: ModuleUploadFormState,
        limits: BatchLimits?,
        turnstile: TurnstileTokenProvider,
    ) {
        val remoteCount = snapshot.items.count { it.remote != null }
        // 远程项与本地包混排（或意外出现多枚远程项）：首版不支持混合批次，明确提示单独提交。
        if (snapshot.items.size != 1 || remoteCount != 1) {
            _formState.update {
                it.copy(notice = res.getString(R.string.module_upload_repo_import_alone))
            }
            return
        }
        val item = snapshot.items.first()
        val remote = item.remote ?: return
        // 仓库导入只认会话令牌：签名口令那条路不适用于服务端取包归档。
        if (!snapshot.sessionMatchesUid || snapshot.session == null) {
            _formState.update {
                it.copy(notice = res.getString(R.string.module_upload_repo_import_need_session))
            }
            return
        }
        if (!snapshot.canSubmit(limits) || snapshot.submitting || snapshot.preparingSubmit) return
        if (ModuleUploadTaskManager.current().inFlight) return

        val generation = ++submitGeneration
        pendingGeneration = generation
        _formState.update {
            it.copy(
                preparingSubmit = true,
                submitting = false,
                remoteArchiving = false,
                remoteTicket = null,
                outcome = null,
                notice = null,
                totalBytes = item.sizeBytes,
                bytesSent = 0L,
            )
        }
        remoteSubmitJob?.cancel()
        remoteSubmitJob = viewModelScope.launch {
            val token = try {
                turnstile.getToken()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                null
            }
            if (generation != submitGeneration) return@launch
            if (token.isNullOrBlank()) {
                _formState.update {
                    it.copy(
                        preparingSubmit = false,
                        notice = res.getString(R.string.module_upload_turnstile_failed),
                    )
                }
                return@launch
            }

            val payload = ModuleContribution.RepoImportSubmitModule(
                id = item.id.trim(),
                versionCode = item.versionCode,
                name = item.name.trim(),
                version = item.version.trim(),
                author = item.author.trim(),
                description = item.description.trim(),
                source = item.source.trim(),
                repoUrl = item.repoUrl.trim(),
                authorCoolapkUrl = item.authorCoolapkUrl.trim(),
                authorGithubUrl = item.authorGithubUrl.trim(),
            )
            val accepted = ModuleContribution.repoImportSubmit(
                ticket = remote.ticket,
                session = snapshot.session.token,
                coolapkUid = snapshot.uid,
                uploader = snapshot.nickname.ifBlank { snapshot.session.nickname },
                pledge = PLEDGE_VERSION,
                turnstileToken = token,
                module = payload,
            )
            // 取消 / 新提交已经领了新号：这一趟结果作废。
            if (generation != submitGeneration) return@launch
            if (!accepted.ok) {
                _formState.update {
                    it.copy(
                        preparingSubmit = false,
                        submitting = false,
                        remoteArchiving = false,
                        outcome = UploadOutcome.Failure(accepted.message, proofUsed = false),
                    )
                }
                return@launch
            }

            val ticket = accepted.ticket?.takeIf { it.isNotBlank() } ?: remote.ticket
            _formState.update {
                it.copy(
                    preparingSubmit = false,
                    submitting = true,
                    remoteArchiving = true,
                    remoteTicket = ticket,
                )
            }
            pollRemoteArchive(generation, ticket, item, accepted.pr)
        }
    }

    /**
     * 提交受理后轮询 status.json，等待 GitHub Actions 归档并开 PR（done/failed）。
     *
     * 轮询间隔与总预算是客户端体验值：服务端归档通常在数十秒内完成；超时不代表失败——
     * PR 仍可能在后台开出，因此按「已受理、后台进行中」的成功态落定，并保留 pending 记录，
     * 用户可在上传记录 / 进度里继续看。
     */
    private suspend fun pollRemoteArchive(
        generation: Int,
        ticket: String,
        item: UploadZip,
        acceptedPr: String?,
    ) {
        val submitted = listOf(
            SubmittedModule(
                id = item.id,
                versionCode = item.versionCode,
                sha256 = item.sha256,
                assetName = item.fileName.ifBlank { "${item.id}-${item.versionCode}.zip" },
            ),
        )
        val deadline = System.currentTimeMillis() + REMOTE_ARCHIVE_TIMEOUT_MS
        var terminal: ModuleContribution.RepoImportStatus? = null
        var timedOut = false
        while (currentCoroutineContext().isActive && generation == submitGeneration) {
            delay(REMOTE_STATUS_INTERVAL_MS)
            if (generation != submitGeneration) return
            val status = ModuleContribution.repoImportStatus(ticket)
            when {
                status == null -> Unit // 404 / 网络抖动 / 脏 JSON：下一轮再试
                status.isDone -> {
                    terminal = status
                    break
                }

                status.isError -> {
                    terminal = status
                    break
                }

                // archiving / resolving / queued / choose / ready：提交后理论上只该 archiving，
                // 其余中间态继续等，不提前落定。
                else -> Unit
            }
            if (System.currentTimeMillis() >= deadline) {
                // 轮询预算耗尽前只做一次 GitHub API contents 最终确认；随后仍无终态才按超时兜底。
                val fallback = ModuleContribution.repoImportStatusViaApi(ticket)
                if (fallback != null && (fallback.isDone || fallback.isError)) {
                    terminal = fallback
                    break
                }
                timedOut = true
                break
            }
        }
        if (generation != submitGeneration) return

        val prUrl = terminal?.pr?.takeIf { it.isNotBlank() } ?: acceptedPr
        val uid = _formState.value.uid
        when {
            terminal?.isDone == true -> {
                rememberPendingSubmissions(uid, submitted)
                loadSubmittedProgress(submitted)
                mineFetchedAt = 0L
                mineFetchedUid = null
                ModuleUploadDraft.clear()
                _formState.update {
                    it.copy(
                        submitting = false,
                        remoteArchiving = false,
                        remoteTicket = null,
                        confirmedSetKey = null,
                        outcome = UploadOutcome.Success(
                            message = text(R.string.module_upload_repo_import_done),
                            prUrl = prUrl,
                            items = emptyList(),
                        ),
                    )
                }
            }

            terminal?.isError == true -> {
                val status = terminal
                // status.json 的 message 是 Worker/Actions 写下的可读原因（通常是中文），
                // 作为 serverError 传入统一映射：已知码给本地化文案，未知码原样展示服务端原话。
                val message = ModuleContribution.repoImportErrorCopy(
                    status = 200,
                    code = status.code.ifBlank { null },
                    serverError = status.message.ifBlank { null },
                ).ifBlank { text(R.string.module_upload_repo_import_archive_failed) }
                _formState.update {
                    it.copy(
                        submitting = false,
                        remoteArchiving = false,
                        remoteTicket = null,
                        outcome = UploadOutcome.Failure(message, proofUsed = false),
                    )
                }
            }

            else -> {
                // 轮询超时或协程被取消前的兜底：提交已被 Worker 受理，按后台归档中处理，
                // 记一笔 pending 让上传记录页能查到 /progress。
                if (timedOut) {
                    rememberPendingSubmissions(uid, submitted)
                    loadSubmittedProgress(submitted)
                    mineFetchedAt = 0L
                    mineFetchedUid = null
                    ModuleUploadDraft.clear()
                }
                _formState.update {
                    it.copy(
                        submitting = false,
                        remoteArchiving = false,
                        remoteTicket = null,
                        outcome = UploadOutcome.Success(
                            message = text(R.string.module_upload_repo_import_archive_timeout),
                            prUrl = prUrl,
                            items = emptyList(),
                        ),
                    )
                }
            }
        }
    }

    /**
     * 取消这一次提交（表单上的「取消本次上传」）。
     *
     * 取消落到进程级管理器那里：在飞的上传协程被掐断，状态放平；提示语由这里落下，
     * 不交给被取消的协程写。
     *
     * 领新号（`++submitGeneration`）是取消与「迟到的结果」之间的护栏：已经在飞的那一批回来
     * 时号对不上，[applySubmitResult] 会整个丢弃，不会把一次已取消的提交画成成功或失败。
     *
     * 文案说的是实话里最要紧的那部分：取消只保证客户端不再等，服务端可能已经受理，上传
     * 口令也可能已经消耗——所以要让用户去投稿记录里核对。
     */
    fun cancelSubmit() {
        val current = _formState.value
        if (!ModuleUploadTaskManager.current().inFlight && !current.preparingSubmit && !current.submitting) return
        ++submitGeneration
        ModuleUploadTaskManager.cancel()
        // 远程归档轮询绑本 VM 协程，取消时一并收掉；旧轮询靠 generation 护栏不会再写状态。
        remoteSubmitJob?.cancel()
        remoteSubmitJob = null
        _formState.update {
            it.copy(
                preparingSubmit = false,
                submitting = false,
                remoteArchiving = false,
                remoteTicket = null,
                notice = res.getString(R.string.module_upload_submit_cancelled),
            )
        }
    }

    /**
     * 接上进程级上传任务：页面重建后管理器里的在飞任务仍然活着，先把当前进度接回表单，
     * 再订阅状态流，后续字节进度与落定结果都由这条订阅写进界面。
     */
    private fun attachUploadTask() {
        val task = ModuleUploadTaskManager.current()
        if (task.inFlight) {
            _formState.update {
                it.copy(
                    preparingSubmit = false,
                    submitting = true,
                    bytesSent = task.bytesSent,
                    totalBytes = task.totalBytes,
                )
            }
        }
        uploadTaskJob?.cancel()
        uploadTaskJob = viewModelScope.launch {
            ModuleUploadTaskManager.state.collect { taskState ->
                when {
                    taskState.inFlight -> _formState.update { s ->
                        s.copy(
                            preparingSubmit = false,
                            submitting = true,
                            bytesSent = taskState.bytesSent,
                            totalBytes = taskState.totalBytes,
                        )
                    }

                    taskState.result != null -> {
                        applySubmitResult(
                            taskState.result,
                            submittedNonce = taskState.submittedNonce,
                            // 用「发起时那一批」的号，而不是当前值：取消后两者必然对不上。
                            generation = pendingGeneration,
                            submittedUid = taskState.submittedUid,
                        )
                        ModuleUploadTaskManager.consumeResult()
                    }
                }
            }
        }
    }

    private fun applySubmitResult(
        result: BatchSubmitResult,
        submittedNonce: String,
        generation: Int,
        /** 发请求时用的 UID：令牌要记在这个身份下（见 [adoptGrant]）。 */
        submittedUid: String,
    ) {
        if (generation != submitGeneration) return
        if (result.ok) {
            val count = result.modules.size
            // 服务端这一次可能签了一张新令牌（只有真过了一遍签名核对才会签）。
            // 手里已经有一张就换上新的（续期），没有就按这一次核实到的身份建一张。
            adoptGrant(result.session, submittedUid)
            // 刚投出去的那几枚还不在 /mine 里（要等收录进索引之后才会出现）：先在本地记一笔，
            // 上传记录页据此把它们连同 /progress 的进度一起列出来，收录后由服务端名单顶替。
            rememberPendingSubmissions(submittedUid, result.modules)
            // 成功这一批留在屏幕上（用户要能对照自己投了哪几枚），但 outcome 是 Success
            // 之后 canSubmit 恒为 false：改出处、改 UID 都不会再放出一次提交。
            // 文件等「下一批」或离开路由时再删（见 addToForm / onCleared）。
            _formState.update {
                it.copy(
                    submitting = false,
                    confirmedSetKey = null,
                    outcome = UploadOutcome.Success(
                        message = result.message.ifBlank {
                            if (count > 0) {
                                text(R.string.module_upload_submit_success_count, count)
                            } else {
                                text(R.string.module_upload_submit_success)
                            }
                        },
                        prUrl = result.prUrl,
                        items = result.items,
                    ),
                )
            }
            // 进度是补充信息：拿不到不影响「已提交」这个结论，所以放在成功落定之后
            // 另起一趟，失败了也不会改 outcome。
            loadSubmittedProgress(result.modules)
            // 刚投出一批：记录页的 /mine 名单已经变了，下次进记录页要重新拉。
            mineFetchedAt = 0L
            mineFetchedUid = null
            // 这一批已经投出去：草稿清掉，下一批不会把上一批的出处又带一遍。
            ModuleUploadDraft.clear()
            return
        }

        // 只有服务端明说「这枚口令用过」才换 nonce（code 优先，与旧入口同一条规则）：
        // 其余失败换掉会让用户刚写进签名的那串立刻作废。
        //
        // 这里是**按码精确比对**，不是「凡是失败就换」，也不是「凡是 403 就换」：
        // Worker 的归属拒绝回的是 `not_owner`（`eligibility` 为 false 时那一条），
        // 它必须落进「不换」—— 对着一次归属拒绝去重掷 nonce 再发一遍，不但白烧一次
        // 整包上传，还会把用户刚写进签名的那串作废，而真正该做的是换一个自己的模块
        // 或换 UID。同理 `restricted`、等级不足之类的码也不该触发轮换。
        val proofUsed = result.code == PROOF_USED_CODE
        val message: ContributionText = when {
            result.code == ModuleContribution.CLIENT_TIMEOUT_CODE ->
                text(R.string.module_upload_submit_timeout)

            // 服务端也有一道「包里没有安装脚本」的闸（网页端与旧客户端绕得过本地那道），
            // 它回的是机器码。把机器码换成本地那份同样详细的解释，别把一句英文丢给用户。
            result.code == ModuleContribution.INSTALL_SCRIPT_MISSING_CODE ->
                text(R.string.module_upload_no_installer_body)

            !result.message.isBlank() -> result.message
            else -> ContributionBatch.errorCopy(
                status = if (proofUsed) 403 else 0,
                code = result.code,
                serverError = null,
                limits = _listState.value.limits,
            ) ?: ContributionText.empty
        }
        _formState.update { state ->
            state.copy(
                submitting = false,
                outcome = UploadOutcome.Failure(message, proofUsed, items = result.items),
                nonce = if (proofUsed) makeNonce() else submittedNonce,
                // 换 nonce 后旧口令作废：勾选必须重新来。
                confirmedSetKey = if (proofUsed) null else state.confirmedSetKey,
                notice = if (proofUsed) res.getString(R.string.module_upload_proof_rotated) else null,
            )
        }
    }

    /**
     * 路由被弹掉（系统返回 / 退出页面）时，staging 里的副本没有第二个消费者了。
     * 不在这里删，就只能等 6 小时后的 `cleanupStale()`。
     */
    override fun onCleared() {
        sessionJob?.cancel()
        tickerJob?.cancel()
        uploadTaskJob?.cancel()
        remoteSubmitJob?.cancel()
        // 进度轮询与一次性请求也挂在这里：它们只在页面活着时有意义，
        // 留着它们会在下一个页面里继续每 30 秒打一次 `GET /progress`。
        progressPollJob?.cancel()
        progressJob?.cancel()
        // 上传在飞时先不删：请求体正是这些文件，而取消与 socket 收尾是异步的，
        // 抢在它前面删会让上传线程读到半截文件。残留副本由下一次进页面的
        // ModuleUploadStaging.purgeStale 回收（陈旧阈值 6 小时）。
        if (!_formState.value.submitting) {
            // 远程项没有本机文件：只删本地 staging 副本，跳过 remote != null。
            _formState.value.items.forEach { item ->
                if (item.remote == null) File(item.path).delete()
            }
            // 文件既然删了，草稿里的路径也跟着清；上传在飞时反过来保留草稿，
            // 进程被杀后还能接着这一批重试。
            ModuleUploadDraft.clear()
        }
        super.onCleared()
    }

    private val res get() = ksuApp.resources

    private companion object {
        /** 服务端判「酷安等级不够」时回的码。它和「查不到这个账号」原本共用一个码，现在是两个。 */
        const val LEVEL_TOO_LOW_CODE = "level_too_low"

        /** 本地形状校验就没过（UID 位数不对、验证串没生成好），根本没发请求。 */
        const val IDENTITY_REQUIRED_CODE = "identity_required"

        /** 出处链接的最大长度：够放任何酷安链接，又不至于让人把整篇文章粘进来。 */
        const val SOURCE_MAX_CHARS = 512

        /**
         * 源码仓库地址的长度上限：`https://github.com/` + 39 + 1 + 100 已经不到 200，
         * 留 200 足够；再长必然是粘错了东西。
         */
        const val REPO_MAX_CHARS = 200

        /**
         * 作者主页的长度上限：`https://github.com/` + 39 字符登录名也才 58，
         * 200 足够放下任何合法值；再长必然是粘错了东西。
         */
        const val AUTHOR_URL_MAX_CHARS = 200

        /**
         * 可覆盖文案（名称 / 版本名 / 作者）的长度上限。
         *
         * 与 module.prop 的实际用法对齐：名称与版本名都是「一行字」，超过这个长度必然是
         * 粘错了东西；截断而不是拒收，是因为用户删字比重新挑包便宜。
         */
        const val META_TEXT_MAX_CHARS = 120

        /** 描述的长度上限：与索引里的展示行保持同一量级，再长也没人读。 */
        const val DESCRIPTION_MAX_CHARS = 500

        /** 上传者昵称的长度上限：酷安昵称远短于此，超过只可能是粘错。 */
        const val NICKNAME_MAX_CHARS = 64

        /** 与旧投稿对话框一致：输入停止 500ms 后再核实 UID。 */
        const val UID_DEBOUNCE_MS = 500L

        /** 仓库导入提交后轮询 status.json 的间隔：3 秒（Actions 归档通常数十秒）。 */
        const val REMOTE_STATUS_INTERVAL_MS = 3_000L

        /**
         * 仓库导入归档轮询的客户端总预算：180 秒。
         * 超时按「已受理、后台仍在归档」落成功态并保留 pending 记录，不谎报失败。
         */
        const val REMOTE_ARCHIVE_TIMEOUT_MS = 180_000L

        /**
         * 会话心跳间隔：30 秒。
         *
         * 令牌余量是 60 秒（`UploadSession.VALIDITY_SKEW_MS`），所以最坏情况下界面比
         * 真实到期时刻晚 30 秒才翻成「要改签名」—— 而余量本来就留了一分钟，这个滞后
         * 不会让任何一次提交越过服务端判据。再密一点只是白白重组。
         */
        const val SESSION_TICK_MS = 30_000L

        /**
         * 进度弹层开着时的轮询间隔：60 秒。
         *
         * 与服务端 `/progress` 的 60 秒缓存对齐：30 秒一次有一半请求命中的是同一份
         * 缓存，纯白打；60 秒正好是缓存过期后能拿到新读数的节奏。
         */
        const val PROGRESS_POLL_INTERVAL_MS = 60_000L

        /**
         * 进「上传记录」页自动查进度的节流窗口：5 分钟内重复进出不重发。
         *
         * 比轮询间隔（60 秒）宽得多：自动查面向的是「来回翻页面」的路径，徽标落后
         * 几分钟无感；弹层里还有 60 秒轮询兜底，数据不会真的变陈。
         */
        const val PROGRESS_AUTO_REFRESH_MS = 5 * 60_000L

        /**
         * 上传记录页 `/mine` 名单的内存缓存窗口：5 分钟内重复进出页面直接复用上次结果，
         * 不再每次进入都转圈重拉；用户下拉刷新时会传 `force = true` 强制取新。
         */
        const val MINE_AUTO_REFRESH_MS = 5 * 60_000L

        /** Worker used-nonce 分支的机器可读码（与旧入口同一条约定）。 */
        const val PROOF_USED_CODE = "proof_used"

        /**
         * 服务端限制（单批条数、单包与整批字节上限）的缓存寿命：24 小时。
         *
         * 上限现在读的是站点静态文件 `data/limits.json`（[ModuleContribution.LIMITS_URL]），
         * 不再请求会消耗 Worker 额度的 `GET /`；保留 24 小时双缓存只是省一次静态请求，
         * 改完静态文件后最迟一天（或清缓存 / 重装）App 读到的就是新值。
         * 只有真正需要上限且缓存过期时才去读这个静态文件。
         */
        const val LIMITS_TTL_MS = 24 * 60 * 60 * 1000L

        /**
         * 同一张令牌最近一次向服务端 `/session/check` 通过核验后的免重验窗口：30 分钟。
         *
         * 进上传链路（列表、评论验证）都会走 [refreshSession]，以前每进一次都打一次
         * `/session/check`；窗口内令牌状态不会变，直接复用本地已核验的会话即可。
         * Task H 全站额度优化把窗口从 10 分钟提到 30 分钟（计划区间 30~60 分钟的保守下界）：
         * 会话令牌本身有 90 天有效期，吊销由服务端在写操作（提交/评论/点赞）的 401 上即时兜底，
         * 不依赖这趟定时核验；客户端被服务端吊销的最坏感知延迟就是这 30 分钟。
         * 换令牌/退出/失效会立刻清掉标记。
         */
        const val SESSION_CHECK_TTL_MS = 30 * 60_000L

        /**
         * 上一次取到的限制。放在 companion 里是为了跨 ViewModel 复用：这一页的
         * ViewModel 随路由进出反复重建，实例字段留不住。
         *
         * 只在主线程读写（[fetchLimits] 从 `viewModelScope` 里调用，挂起前后都在主线），
         * 不需要额外同步。
         */
        var limitsMemo: BatchLimits? = null
        var limitsMemoAt = 0L
    }
}

/**
 * verifyIdentity 网络层失败的稳定错误码：catch 兜底不再把 e.message 原文（"timeout"、
 * "Unable to resolve host" 之类）塞进界面，只发这个码，界面按码映射成 string 资源文案。
 */
const val VERIFY_NETWORK_ERROR_CODE = "identity_verify_failed"

private const val TAG = "ModuleUploadViewModel"

/** 把 `ksud module list` 的一行变成上传列表的一行，尽量保留上一次查到的状态。 */
private fun Module.toRow(previous: List<UploadRow>, archived: Set<String>): UploadRow {
    val old = previous.firstOrNull { it.id == id && it.versionCode == versionCode }
    return UploadRow(
        id = id,
        name = name,
        author = author,
        version = version,
        versionCode = versionCode,
        description = description,
        enabled = enabled,
        remove = remove,
        metamodule = metamodule,
        status = old?.status,
        checking = old?.checking == true,
        // 归属必须跟着透传：`ksud module list` 每刷新一次都会重建行对象，
        // 不透传就等于每次刷新把已经问到的归属答案扔掉，列表上的归属标签
        // 与「一键更新」的归属闸都会退回「不知道」。
        eligibility = old?.eligibility ?: UpdateEligibility.UNKNOWN,
        eligibilityReason = old?.eligibilityReason.orEmpty(),
        archived = ModuleZipArchive.safeId(id) in archived,
    )
}
