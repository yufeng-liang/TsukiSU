package com.sukisu.ultra.ui.viewmodel

import android.os.SystemClock
import android.util.Log
import android.widget.Toast
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.sukisu.ultra.R
import com.sukisu.ultra.data.repository.ModuleRepository
import com.sukisu.ultra.data.repository.ModuleRepositoryImpl
import com.sukisu.ultra.data.repository.ModuleRepoRepository
import com.sukisu.ultra.data.repository.ModuleRepoRepositoryImpl
import com.sukisu.ultra.data.repository.RepoColumnRepository
import com.sukisu.ultra.data.repository.RepoColumnRepositoryImpl
import com.sukisu.ultra.data.repository.RepoSource
import com.sukisu.ultra.data.repository.RepoSourceRepository
import com.sukisu.ultra.data.backup.BackupRepository
import com.sukisu.ultra.data.repository.RepoSourceRepositoryImpl
import com.sukisu.ultra.data.repository.SettingsRepository
import com.sukisu.ultra.data.repository.SettingsRepositoryImpl
import com.sukisu.ultra.data.repository.RepoCandidate
import com.sukisu.ultra.data.repository.defaultRepoCandidates
import com.sukisu.ultra.data.repository.isSameSource
import com.sukisu.ultra.ksuApp
import com.sukisu.ultra.ui.component.SearchStatus
import com.sukisu.ultra.ui.screen.upload.ModuleUploadPrefs
import com.sukisu.ultra.ui.util.ModuleComments
import com.sukisu.ultra.ui.screen.modulerepo.ModuleRepoUiState
import com.sukisu.ultra.ui.screen.modulerepo.RepoCandidateUi
import com.sukisu.ultra.ui.screen.modulerepo.RepoIndexCache
import com.sukisu.ultra.ui.screen.modulerepo.RepoSort
import com.sukisu.ultra.ui.util.PinyinUtil
import com.sukisu.ultra.ui.util.hasAnyNetwork
import java.text.Collator
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

class ModuleRepoViewModel(
    private val repo: ModuleRepoRepository = ModuleRepoRepositoryImpl(),
    private val sourceRepo: RepoSourceRepository = RepoSourceRepositoryImpl(),
    private val settingsRepo: SettingsRepository = SettingsRepositoryImpl(),
    private val columnRepo: RepoColumnRepository = RepoColumnRepositoryImpl(),
    private val moduleRepo: ModuleRepository = ModuleRepositoryImpl(),
) : ViewModel() {

    companion object {
        private const val TAG = "ModuleRepoViewModel"

        /**
         * 商店列表的进程级缓存有效期：这段时间内再次进出商店直接复用上次结果，不再打网络。
         *
         * 商店索引一天才更新几次，而用户常常「进来看一眼 → 退出去装模块 → 再进来」；
         * 每次都重拉既费流量，也要多看一次骨架屏。下拉刷新不受这个限制。
         */
        private const val STORE_CACHE_TTL_MS = 10 * 60 * 1000L

        /** 上次成功抓取的时刻（[SystemClock.elapsedRealtime]）；0 = 这个进程还没拉过。 */
        @Volatile
        private var lastFetchAtMs = 0L

        /** 上次成功抓到的列表，用来把界面立刻铺满，省掉一次磁盘快照读取的等待。 */
        @Volatile
        private var lastModules: List<com.sukisu.ultra.data.model.RepoModule> = emptyList()

        /** 与 [lastModules] 同一趟的专栏：命中缓存时连 columns.json 都不必再请求一次。 */
        @Volatile
        private var lastColumns: List<com.sukisu.ultra.data.model.RepoColumn> = emptyList()

        /** 候选源实时模块数（url → 数量）；成功拉过一次后回填，失败时界面退回 [RepoCandidate.moduleCount] 快照。 */
        @Volatile
        private var liveCandidateCounts: Map<String, Int> = emptyMap()

        /** 上次成功拉到候选源实时模块数的时刻（[SystemClock.elapsedRealtime]）。 */
        @Volatile
        private var liveCandidateCountsAtMs = 0L

        /** 是否已有一趟候选源计数请求在飞，避免弹窗反复开关时并发重复拉。 */
        @Volatile
        private var candidateCountsRefreshing = false

        /** 候选源实时模块数的进程级缓存有效期：索引一天才变几次，没必要每次开弹窗都重拉。 */
        private const val CANDIDATE_COUNTS_TTL_MS = 30 * 60 * 1000L

        private fun isCacheFresh(): Boolean {
            if (lastFetchAtMs == 0L || lastModules.isEmpty()) return false
            return SystemClock.elapsedRealtime() - lastFetchAtMs < STORE_CACHE_TTL_MS
        }
    }

    typealias RepoModule = com.sukisu.ultra.data.model.RepoModule

    private val _uiState = MutableStateFlow(ModuleRepoUiState())
    val uiState: StateFlow<ModuleRepoUiState> = _uiState.asStateFlow()

    private val searchQuery = MutableStateFlow("")

    /**
     * 正在写点赞的模块 id（A2）。
     *
     * 连点两次时，两个协程会各自读到同一个「未点」并按取反发 POST，服务端收到两次同向写。
     * 用集合把同一模块的写串起来：后一次点击直接丢弃（点赞不是必须成功的操作，不值得排队重发）。
     */
    private val likingModules = ConcurrentHashMap.newKeySet<String>()

    init {
        val ordinal = settingsRepo.moduleRepoSortOrder
        val initial = RepoSort.entries.getOrElse(ordinal) { RepoSort.UPDATED }
        val sources = sourceRepo.loadSources()
        _uiState.update {
            it.copy(
                sortOrder = initial,
                offline = !hasAnyNetwork(ksuApp),
                sources = sources,
                candidates = candidatesFor(sources),
                disclaimerAccepted = settingsRepo.moduleRepoDisclaimerAccepted,
            )
        }

        viewModelScope.launchSearchQueryCollector(searchQuery, ::applySearchText)

        // 命中进程缓存就把上次的列表先铺上：再次进商店不该每次都先闪一遍骨架屏。
        if (isCacheFresh()) {
            val cached = lastModules
            val cachedColumns = lastColumns
            _uiState.update {
                it.copy(
                    modules = cached,
                    hasLoadedOnce = true,
                    columns = cachedColumns,
                    columnsLoaded = cachedColumns.isNotEmpty(),
                )
            }
        }

        // 详情页评论区查到/点到的最新点赞态经 ModuleComments.likeStateVersion 广播出来：
        // 回到列表时据此纠正卡片底栏的计数与红心。列表本身不逐卡发查询（一屏十几张卡就是
        // 十几次往返，见 ModuleRepoUiState.likedModuleIds），只有进过详情的模块才会有缓存。
        viewModelScope.launch {
            ModuleComments.likeStateVersion.collect { applyCachedLikeStates() }
        }

        // Task H：登录用户用一次 GET /my-likes 拿整份已赞集合，列表红心直接用它，
        // 不再逐卡 GET /likes；集合写入/乐观更新时经 myLikesVersion 同步。游客不发请求。
        viewModelScope.launch {
            ModuleComments.myLikesVersion.collect {
                val uid = withContext(Dispatchers.IO) { ModuleUploadPrefs.readSession()?.uid.orEmpty() }
                val ids = ModuleComments.cachedMyLikedIds(uid) ?: return@collect
                _uiState.update { it.copy(likedModuleIds = ids) }
            }
        }
        refreshMyLikes()

        // 登录态变了（登出、换账号）：点赞缓存是进程级、键里没有身份维度，先抹掉；列表上的
        // 红心/计数/404 收起标记也一起复位，别让上一个人的点赞状态留在卡片上（A3）。
        viewModelScope.launch {
            ModuleUploadPrefs.sessionVersion.drop(1).collect {
                ModuleComments.clearLikeStateCache()
                _uiState.update { state ->
                    state.copy(
                        likedModuleIds = emptySet(),
                        likeOverrides = emptyMap(),
                        unsupportedLikeIds = emptySet(),
                    )
                }
                // 新身份（或重新登录）：拉一次它的整份已赞集合；游客/无 uid 时内部直接跳过。
                refreshMyLikes()
            }
        }

        // 读取本机已装模块，商店卡片据此回显「已安装 / 可更新」。
        loadInstalledModules()

        // 启动先用磁盘索引快照垫底：断网 / 冷启动不至于对着空列表或错误页。快照只作兜底，
        // 网络回来后的刷新会覆盖它；读快照是 IO，放到协程里不阻塞主线程。
        viewModelScope.launch {
            RepoIndexCache.peek()?.let { snapshot ->
                _uiState.update { state ->
                    if (state.modules.isEmpty()) {
                        state.copy(modules = snapshot.modules, indexCached = true, indexCachedAt = snapshot.savedAt)
                    } else {
                        state
                    }
                }
            }
        }
    }

    /**
     * The known repositories, with the ones already configured marked so the dialog can stop
     * offering to add them again.
     */
    private fun candidatesFor(sources: List<RepoSource>): List<RepoCandidateUi> =
        defaultRepoCandidates.map { candidate ->
            RepoCandidateUi(
                name = candidate.name,
                url = candidate.url,
                moduleCount = liveCandidateCounts[candidate.url] ?: candidate.moduleCount,
                isAdded = sources.any { source -> isSameSource(source.url, candidate.url) },
            )
        }.sortedByDescending { it.moduleCount }

    /**
     * 管理源弹窗打开时刷新内置候选源的模块数。
     *
     * 清单里的 [RepoCandidate.moduleCount] 只是复核时的快照，索引会一直长（KernelSU Modules
     * 就从 18 长到了 86）。这里并发拉一遍各候选索引，把真实条目数回填到 candidates；个别源
     * 抓取失败就保留它的快照数，不弹错、不阻塞弹窗。结果记在进程级缓存里，30 分钟内再次
     * 打开弹窗不重复请求。
     */
    fun refreshCandidateCounts() {
        if (candidateCountsRefreshing) return
        if (liveCandidateCounts.isNotEmpty() &&
            SystemClock.elapsedRealtime() - liveCandidateCountsAtMs < CANDIDATE_COUNTS_TTL_MS
        ) return
        if (!hasAnyNetwork(ksuApp)) return
        candidateCountsRefreshing = true
        viewModelScope.launch {
            try {
                val counts = withContext(Dispatchers.IO) { repo.fetchCandidateCounts() }
                if (counts.isNotEmpty()) {
                    liveCandidateCounts = liveCandidateCounts + counts
                    liveCandidateCountsAtMs = SystemClock.elapsedRealtime()
                    _uiState.update { state ->
                        state.copy(
                            candidates = state.candidates
                                .map { candidate ->
                                    liveCandidateCounts[candidate.url]
                                        ?.let { candidate.copy(moduleCount = it) }
                                        ?: candidate
                                }
                                .sortedByDescending { it.moduleCount },
                        )
                    }
                }
            } finally {
                candidateCountsRefreshing = false
            }
        }
    }

    /** Re-reads the configured sources and refreshes which candidates are already added. */
    private fun reloadSources() {
        val sources = sourceRepo.loadSources()
        _uiState.update { it.copy(sources = sources, candidates = candidatesFor(sources)) }
    }

    /**
     * 把 ModuleComments 缓存里的点赞态落到列表卡片上（没缓存的模块保持原样）。
     *
     * 只在值真的变了才发新 state：这个函数由版本 Flow 触发，每写一次缓存就跑一遍，
     * 无脑 copy 会让整张列表无谓重组。
     */
    private fun applyCachedLikeStates() {
        _uiState.update { state ->
            // 主列表与搜索结果都画红心，两处一起对齐。
            val visible = state.modules + state.searchResults
            if (visible.isEmpty()) return@update state
            var liked = state.likedModuleIds
            var overrides = state.likeOverrides
            var changed = false
            visible.forEach { module ->
                val cached = ModuleComments.cachedLikeState(module.moduleId) ?: return@forEach
                if (overrides[module.moduleId] != cached.likeCount) {
                    overrides = overrides + (module.moduleId to cached.likeCount)
                    changed = true
                }
                if (liked.contains(module.moduleId) != cached.liked) {
                    liked = if (cached.liked) liked + module.moduleId else liked - module.moduleId
                    changed = true
                }
            }
            if (changed) state.copy(likedModuleIds = liked, likeOverrides = overrides) else state
        }
    }

    /**
     * 拉当前会话的整份已赞集合（GET /my-likes）并铺到列表红心。
     *
     * 游客/无 uid 直接跳过（不发请求，红心保持空，计数用索引快照）；命中 10 分钟进程缓存时
     * 不联网。请求失败静默：列表继续用索引计数与本地乐观态，不弹错误（点赞是附加信息）。
     */
    private fun refreshMyLikes() {
        viewModelScope.launch {
            val session = withContext(Dispatchers.IO) { ModuleUploadPrefs.readSession() } ?: return@launch
            val uid = session.uid.trim()
            if (uid.isEmpty()) return@launch
            val cached = ModuleComments.cachedMyLikedIds(uid)
            if (cached != null) {
                _uiState.update { it.copy(likedModuleIds = cached) }
                return@launch
            }
            when (val result = ModuleComments.fetchMyLikes(session.token, uid)) {
                is ModuleComments.CommentsResult.Ok -> {
                    val ids = ModuleComments.parseMyLikes(result.value)
                    ModuleComments.cacheMyLikes(uid, ids)
                    _uiState.update { it.copy(likedModuleIds = ids) }
                }
                // 401（会话失效）与网络/404 都静默：写操作时会再走 NeedVerify 提示重新验证。
                else -> Unit
            }
        }
    }

    /**
     * 读取本机已装模块的 id → versionCode 集合，供商店卡片回显安装/更新状态。
     *
     * 读取失败（例如本机模块列表暂不可用）时保持空集合，卡片不画安装角标，不阻断商店浏览。
     */
    private fun loadInstalledModules() = reloadInstalledModules()

    /** 重新读取本机已装模块集合：安装/卸载/启停完成后调用，刷新商店卡片的已装/可更新角标。 */
    fun reloadInstalledModules() {
        viewModelScope.launch {
            val installed = withContext(Dispatchers.IO) {
                moduleRepo.getModules().getOrNull().orEmpty().associate { it.id to it.versionCode }
            }
            _uiState.update { it.copy(installedModules = installed) }
        }
    }

    private fun sortModules(list: List<RepoModule>, order: RepoSort): List<RepoModule> {
        if (list.isEmpty()) return list
        return when (order) {
            RepoSort.UPDATED -> list.sortedByDescending { it.latestReleaseTime }
            RepoSort.CREATED -> list.sortedByDescending { it.createdAt }
            RepoSort.NAME -> {
                val collator = Collator.getInstance(Locale.getDefault())
                list.sortedWith(compareBy(collator) { it.moduleName })
            }

            RepoSort.STARS -> list.sortedByDescending { it.stargazerCount }
        }
    }

    private fun filterModules(modules: List<RepoModule>, text: String): List<RepoModule> {
        if (text.isEmpty()) return emptyList()

        return modules.filter {
            it.moduleId.contains(text, true) ||
                    it.moduleName.contains(text, true) ||
                    it.authors.contains(text, true) ||
                    it.summary.contains(text, true) ||
                    it.sourceName.contains(text, true) ||
                    PinyinUtil.toPinyin(it.moduleName).contains(text, true)
        }
    }

    private suspend fun applySearchText(text: String) {
        _uiState.update {
            it.copy(
                searchStatus = it.searchStatus.copy(
                    resultStatus = searchLoadingStatusFor(text)
                )
            )
        }

        if (text.isEmpty()) {
            _uiState.update { state ->
                state.copy(
                    searchResults = emptyList(),
                    searchStatus = state.searchStatus.copy(resultStatus = SearchStatus.ResultStatus.DEFAULT)
                )
            }
            return
        }

        val result = withContext(Dispatchers.IO) {
            sortModules(filterModules(_uiState.value.modules, text), _uiState.value.sortOrder)
        }

        _uiState.update {
            it.copy(
                searchResults = result,
                searchStatus = it.searchStatus.copy(resultStatus = searchResultStatusFor(text, result.isEmpty()))
            )
        }
    }

    private fun refreshSearchResults() {
        val state = _uiState.value
        val text = state.searchStatus.searchText
        val results = sortModules(filterModules(state.modules, text), state.sortOrder)
        _uiState.update {
            it.copy(
                searchResults = results,
                searchStatus = it.searchStatus.copy(resultStatus = searchResultStatusFor(text, results.isEmpty()))
            )
        }
    }

    private var pendingRefresh = false

    /**
     * 是否已有一趟专栏请求在飞。
     *
     * 专栏和模块列表是两条独立请求，而 [refresh] 会被连续调用（下拉刷新、切源、增删改源），
     * 没有这个标记同一份文档就会被并发拉好几遍。
     */
    private var columnsRefreshing = false

    init {
        // 进程内已有专栏缓存就先渲染出来，网络回来再覆盖。没有这一步，每进一次详情页都要
        // 新建一个 ViewModel、重新等一整趟网络，看起来就是「永远在转圈」。
        // 读磁盘是 IO：放到协程里，不阻塞主线程。
        viewModelScope.launch {
            RepoColumnRepositoryImpl.peekCached()?.let { cached ->
                _uiState.update { state ->
                    // 读缓存是异步的，可能比网络请求还慢：已经有数据（网络结果或别处先放的缓存）
                    // 就不要再拿旧缓存覆盖它。
                    if (state.columns.isEmpty()) {
                        state.copy(columns = cached, columnsCached = true)
                    } else {
                        state
                    }
                }
            }
        }
    }

    /**
     * 拉一趟专栏。
     *
     * 专栏是可选内容：**失败一律静默**——不弹 Toast、不写 [ModuleRepoUiState.error]，它拉不到不该
     * 让用户以为整个模块商店坏了。成功才写入状态并置 `columnsLoaded`，失败留空等下一次刷新重试。
     *
     * @param force true 时忽略 `columnsLoaded` 强制再拉；默认按「已经拉过就不再拉」处理。
     */
    fun refreshColumns(force: Boolean = false) {
        if (!force && _uiState.value.columnsLoaded) return
        if (columnsRefreshing) return
        columnsRefreshing = true
        viewModelScope.launch {
            try {
                val result = columnRepo.fetchColumns()
                // 磁盘缓存的读取本身会切到 IO 线程，放在主线程切换之前完成。
                val cached = if (result.isFailure) RepoColumnRepositoryImpl.peekCached() else null
                withContext(Dispatchers.Main) {
                    // 失败不写 error、不弹提示（专栏拉不到不等于商店坏了），但要留一个标记让
                    // 专栏区显示「没加载出来 + 重试」，否则用户看到的就是专栏凭空消失。
                    result.onSuccess { columns ->
                        lastColumns = columns
                        _uiState.update {
                            it.copy(
                                columns = columns,
                                columnsLoaded = true,
                                columnsCached = false,
                                columnsFailed = false,
                            )
                        }
                    }.onFailure {
                        // 断网/被墙时退到上次成功拉到的缓存：有内容可点比空一块好，
                        // 这时候不打「没加载出来」——缓存本身就是上一次的结果。
                        // 注意不能置 columnsLoaded：这次网络请求是失败的，下次刷新还要继续重试。
                        if (cached != null) {
                            _uiState.update {
                                it.copy(
                                    columns = cached,
                                    columnsCached = true,
                                    columnsFailed = false,
                                )
                            }
                        } else {
                            _uiState.update { it.copy(columnsFailed = true) }
                        }
                    }
                }
            } finally {
                // 取消也要放行：否则一次被打断的请求会把这个标记永久占住。
                columnsRefreshing = false
            }
        }
    }

    /**
     * 列表卡片底栏的点赞/取消点赞。
     *
     * 点赞成功后用服务端回的 like_count 覆盖 [ModuleRepoUiState.likeOverrides]，卡片立即显示
     * 新计数；失败只提示、不动本地状态——避免「点了没反应又看不出错」。
     */
    fun toggleLike(module: RepoModule) {
        val moduleId = module.moduleId
        if (moduleId.isEmpty()) return
        // 同一模块同时只跑一个写：连点时后一次直接丢弃，否则两个 POST 会互相踩（A2）。
        if (!likingModules.add(moduleId)) return
        viewModelScope.launch {
            try {
                val session = withContext(Dispatchers.IO) { ModuleUploadPrefs.readSession() }
                if (session == null) {
                    Toast.makeText(ksuApp, R.string.module_comments_need_verify, Toast.LENGTH_SHORT).show()
                    return@launch
                }
                // 点击意图必须在协程内重读：launch 只是排队，真正跑起来时上一次写可能已经落库，
                // 协程外读到的 likedNow 会过期——两次连点都发 POST 就死在这一步（A2）。
                val likedNow = _uiState.value.likedModuleIds.contains(moduleId)
                when (val result = ModuleComments.setLike(session.token, moduleId, !likedNow)) {
                    is ModuleComments.CommentsResult.Ok -> {
                        // 状态以服务端回的 liked/like_count 为准，再退回「本地取反 / 旧计数」：
                        // 并发点赞（另一台设备）时「我以为点成了」与服务端实际结果可能相反。
                        val serverLiked = result.value.optBoolean("liked", !likedNow)
                        val count = result.value.optInt("like_count", -1)
                        _uiState.update { state ->
                            state.copy(
                                likedModuleIds = if (serverLiked) {
                                    state.likedModuleIds + moduleId
                                } else {
                                    state.likedModuleIds - moduleId
                                },
                                likeOverrides = if (count >= 0) {
                                    state.likeOverrides + (moduleId to count)
                                } else {
                                    state.likeOverrides
                                },
                            )
                        }
                    }
                    ModuleComments.CommentsResult.NeedVerify ->
                        Toast.makeText(ksuApp, R.string.module_comments_need_verify, Toast.LENGTH_SHORT).show()
                    is ModuleComments.CommentsResult.Failed -> {
                        // 404 = 模块未收录或点赞端点还没部署：网页此刻不显示点赞，客户端也静默收掉，
                        // 不拿「点赞失败」的 toast 把用户拽去点一个没实现的功能；其余失败照旧提示（A8）。
                        if (result.httpStatus == 404) {
                            _uiState.update { state ->
                                state.copy(unsupportedLikeIds = state.unsupportedLikeIds + moduleId)
                            }
                        } else {
                            Toast.makeText(ksuApp, R.string.module_comments_like_failed, Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            } finally {
                // 失败、取消、提前 return 都要放行；漏了这一步这个模块的点赞按钮就永久点不动。
                likingModules.remove(moduleId)
            }
        }
    }

    fun refresh(force: Boolean = false) {
        // 同一进程里反复进出商店不必次次重拉：ViewModel 是跟着导航条目走的，退出就销毁，
        // 所以「刚才已经拉过」只能记在进程级的时间戳上。下拉刷新走 force = true，照旧打网络。
        if (!force && isCacheFresh()) return
        // 专栏与模块列表并行拉，互不阻塞；拉不到只是专栏区不显示（见 refreshColumns）。
        // 放在刷新去重判断之前：被排队的那次刷新也应该把专栏带上。
        refreshColumns()
        if (_uiState.value.isRefreshing) {
            pendingRefresh = true
            return
        }
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isRefreshing = true,
                    error = null,
                    offline = !hasAnyNetwork(ksuApp)
                )
            }
            val result = repo.fetchModules()

            withContext(Dispatchers.Main) {
                result.onSuccess { outcome ->
                    val current = _uiState.value
                    // 一次成功的抓取就记下时间：这才是缓存的有效起点，失败不算。
                    if (outcome.modules.isNotEmpty()) lastFetchAtMs = SystemClock.elapsedRealtime()
                    // When every source fails, keep the previous list instead of blanking the page.
                    val keepOld = outcome.modules.isEmpty() && outcome.sourceErrors.isNotEmpty() && current.modules.isNotEmpty()
                    val order = current.sortOrder
                    val sorted = if (keepOld) {
                        current.modules
                    } else {
                        withContext(Dispatchers.Default) { sortModules(outcome.modules, order) }
                    }
                    // 本次成功拉到模块才覆盖磁盘快照；keepOld 时沿用旧快照，不拿空列表盖掉好缓存。
                    if (!keepOld && outcome.modules.isNotEmpty()) {
                        lastModules = sorted
                        viewModelScope.launch(Dispatchers.IO) { RepoIndexCache.save(sorted) }
                    }
                    // 新的抓取结果落地时把「已关掉的通知」清空：用户关掉的是这一次的失败，不是表示
                    // 以后都不想看见，所以每次刷新都重新通知一遍。
                    _uiState.update {
                        it.copy(
                            modules = sorted,
                            sourceErrors = resolveSourceErrorKeys(outcome.sourceErrors, current.sources),
                            dismissedSourceErrors = emptySet(),
                            offline = !hasAnyNetwork(ksuApp),
                            // keepOld（各源都失败、沿用旧列表）时保留旧的缓存标记与时间；
                            // 本次网络成功则快照标记撤下，时间记为本次。
                            indexCached = if (keepOld) current.indexCached else false,
                            indexCachedAt = if (keepOld) current.indexCachedAt else System.currentTimeMillis(),
                        )
                    }
                    // 新列表落地后补上详情页缓存过的点赞态，否则刚进过详情的卡片会退回索引计数。
                    applyCachedLikeStates()
                    // 列表刷新后再核对一遍本机已装状态：用户刚装完/卸完模块回到商店，角标要跟着变。
                    loadInstalledModules()
                    // 失败原因由列表里的错误卡片逐条给出（哪个源、什么原因），这里不再弹一遍 Toast：
                    // 同一件事说两次，而且 Toast 只带得走一条消息，信息量反而不如卡片。
                    refreshSearchResults()
                    _uiState.update { it.copy(isRefreshing = false, hasLoadedOnce = true) }
                    runPendingRefresh()
                }.onFailure { e ->
                    Log.e(TAG, "fetch modules failed", e)
                    // Only blame the network when it is really unavailable;
                    // otherwise the index server itself may be down (e.g. HTTP 404/5xx).
                    val offlineNow = !hasAnyNetwork(ksuApp)
                    Toast.makeText(
                        ksuApp,
                        ksuApp.getString(
                            if (offlineNow) R.string.network_offline
                            else R.string.module_repo_unavailable
                        ),
                        Toast.LENGTH_SHORT
                    ).show()
                    // 本次失败且本地还没有任何列表：退回磁盘快照垫底，至少有内容可看；
                    // 已有旧列表则原样保留，不闪空。
                    val fallback = if (_uiState.value.modules.isEmpty()) RepoIndexCache.peek() else null
                    _uiState.update {
                        it.copy(
                            isRefreshing = false,
                            hasLoadedOnce = true,
                            error = e,
                            offline = offlineNow,
                            modules = fallback?.modules ?: it.modules,
                            indexCached = fallback != null,
                            indexCachedAt = fallback?.savedAt ?: 0L,
                        )
                    }
                    runPendingRefresh()
                }
            }
        }
    }

    fun setSortOrder(order: RepoSort) {
        if (_uiState.value.sortOrder == order) return
        settingsRepo.moduleRepoSortOrder = order.ordinal
        viewModelScope.launch {
            val state = _uiState.value
            val (sortedModules, sortedSearch) = withContext(Dispatchers.Default) {
                sortModules(state.modules, order) to sortModules(state.searchResults, order)
            }
            _uiState.update {
                it.copy(
                    sortOrder = order,
                    modules = sortedModules,
                    searchResults = sortedSearch,
                )
            }
        }
    }

    /**
     * 用户在免责说明里勾了"不再提示"：落盘，之后进入本页不再弹。不勾则不会调用它，
     * [ModuleRepoUiState.disclaimerAccepted] 保持 false，下次进来还会弹。
     */
    fun acceptDisclaimer() {
        settingsRepo.moduleRepoDisclaimerAccepted = true
        _uiState.update { it.copy(disclaimerAccepted = true) }
    }

    fun updateSearchStatus(status: SearchStatus) {
        val previous = _uiState.value.searchStatus
        _uiState.update { it.copy(searchStatus = status) }
        if (previous.searchText != status.searchText) {
            searchQuery.value = status.searchText
        }
    }

    fun updateSearchText(text: String) {
        updateSearchStatus(_uiState.value.searchStatus.copy(searchText = text))
    }

    fun addSource(rawUrl: String, name: String? = null) {
        if (_uiState.value.isAddingSource) return
        viewModelScope.launch {
            _uiState.update { it.copy(isAddingSource = true, addingSourceUrl = rawUrl) }
            val result = sourceRepo.addSource(rawUrl, name)
            withContext(Dispatchers.Main) {
                _uiState.update { it.copy(isAddingSource = false, addingSourceUrl = null) }
                reloadSources()
                result.onSuccess {
                    // 先记下这次添加成功（内容就是用户填的原字符串），对话框看到它变化才清空输入框；
                    // 失败路径不动它，用户填的地址就留在输入框里等着改或重试。
                    _uiState.update { it.copy(lastAddedSourceUrl = rawUrl) }
                    Toast.makeText(ksuApp, ksuApp.getString(R.string.module_repo_source_added), Toast.LENGTH_SHORT).show()
                    // 源集合变了，缓存作废：必须真的再拉一次。
                    refresh(force = true)
                    autoBackupRepoConfig()
                }.onFailure { e ->
                    // 原始异常只进日志，不把堆栈/原始 message 直接抛给用户；按异常类别映射成可读文案。
                    Log.e(TAG, "add source failed: $rawUrl", e)
                    Toast.makeText(ksuApp, addSourceFailureMessage(e), Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    /**
     * 加源失败的异常分类映射：
     * - 网络类（IO/超时/连接/主机不可达）→ 商店不可用文案；
     * - 解析类（JSON 解析失败）→ 数据格式错误文案；
     * - 校验类（URL 非法、重复、站点根缺失等）→ 保留仓库层已经本地化的 message；
     * - 其余未知异常 → 通用未知错误。原始异常已在 [addSource] 处写日志。
     */
    private fun addSourceFailureMessage(e: Throwable): String {
        val networkMsg = ksuApp.getString(R.string.module_repo_unavailable)
        val formatMsg = ksuApp.getString(R.string.module_repo_source_format_error)
        val unknownMsg = ksuApp.getString(R.string.horizon_unknown_error)
        return when (e) {
            is java.io.IOException -> networkMsg
            is org.json.JSONException -> formatMsg
            is IllegalArgumentException, is IllegalStateException ->
                e.message ?: unknownMsg
            else -> {
                val simple = e.javaClass.simpleName
                when {
                    simple.contains("Timeout", ignoreCase = true) -> networkMsg
                    simple.contains("JSON", ignoreCase = true) -> formatMsg
                    else -> unknownMsg
                }
            }
        }
    }

    /**
     * 仓库源有增删改时触发一次自动备份（与模块自动备份共用总开关与目的地开关）。
     *
     * 火-忘-不管：失败只在"上次自动备份"记录里可见，不弹 toast 打断用户的仓库管理操作。
     * 内容没变时（比如把开关开了又关回去）会被去重跳过，无成本。
     */
    private fun autoBackupRepoConfig() {
        viewModelScope.launch {
            try {
                BackupRepository().autoBackupRepoConfig()
            } catch (e: kotlin.coroutines.cancellation.CancellationException) {
                throw e
            } catch (_: Exception) {
                // 引擎内部的失败已折进"上次自动备份"记录；能抛到这里的只剩环境性异常，
                // 同样火-忘-不管，不弹 toast 打断用户的仓库管理操作。
            }
        }
    }

    fun removeSource(id: String) {
        sourceRepo.removeSource(id)
        reloadSources()
        dropSelectionIfLost(id)
        refresh(force = true)
        autoBackupRepoConfig()
    }

    fun setSourceEnabled(id: String, enabled: Boolean) {
        sourceRepo.setSourceEnabled(id, enabled)
        reloadSources()
        if (!enabled) dropSelectionIfLost(id)
        refresh(force = true)
        autoBackupRepoConfig()
    }

    /**
     * 把用户删掉的「酷安社区模块」源放回列表。
     *
     * 恢复出来的是默认关闭的那一条（见 [RepoSourceRepository.restoreCoolapkSource]）：开启它
     * 仍然要走商店页入口卡的说明与两次确认，这里只是让那个入口重新有东西可开。
     */
    fun restoreCoolapkSource() {
        sourceRepo.restoreCoolapkSource()
        reloadSources()
        refresh(force = true)
        autoBackupRepoConfig()
    }

    /**
     * 商店页顶部的来源筛选。
     *
     * 只改界面状态：筛选不是配置，不落盘、不触发重新抓取——模块列表本来就是全部源的并集，
     * 切筛选只是换一种看法。
     */
    fun selectSource(sourceId: String?) {
        _uiState.update { it.copy(selectedSourceId = sourceId) }
    }

    /**
     * 正被筛着的源被停用或删掉了，就回到「全部」。
     *
     * 不回收的话列表会突然空掉，而空列表在这页是有专门含义的（「所有源都停用了」/「还没配源」），
     * 用户会以为配置坏了。
     */
    private fun dropSelectionIfLost(sourceId: String) {
        _uiState.update { if (it.selectedSourceId == sourceId) it.copy(selectedSourceId = null) else it }
    }

    fun renameSource(id: String, name: String) {
        if (name.isBlank()) return
        val trimmed = name.trim()
        val previousName = _uiState.value.sources.firstOrNull { it.id == id }?.name ?: return
        sourceRepo.renameSource(id, trimmed)
        // A renamed source also appears as the alternate of every module another source won,
        // so the rename has to reach those entries too.
        fun renamed(m: RepoModule): RepoModule {
            val alternates = m.alternateSourceNames.map { if (it == previousName) trimmed else it }
            return when {
                m.sourceId == id -> m.copy(sourceName = trimmed, alternateSourceNames = alternates)
                alternates != m.alternateSourceNames -> m.copy(alternateSourceNames = alternates)
                else -> m
            }
        }
        val sources = sourceRepo.loadSources()
        _uiState.update { st ->
            st.copy(
                sources = sources,
                candidates = candidatesFor(sources),
                modules = st.modules.map(::renamed),
                searchResults = st.searchResults.map(::renamed),
                // 错误的键现在是源地址（见 resolveSourceErrorKeys），改名不影响它；展示用的名字是
                // 渲染时按当前源列表现算的，所以这里不用再跟着改名把键修一遍。
                sourceErrors = st.sourceErrors,
            )
        }
        // 改名也是一次源变更，和增删/开关一样要自动备份（设置页文案承诺的就是"增删改"）。
        autoBackupRepoConfig()
    }

    /**
     * 数据层是按源「名字」上报失败的，而名字允许重复（同一个 host 下的两个索引默认就同名），
     * 重名时后者会把前者顶掉，界面上根本看不出是哪个源失败了。进界面状态前先把名字换成源地址，
     * 让每个源各占一个键。名字对不上任何源（源已被删除或改过名）或对应多个源时保留原键，
     * 由界面在文案里补上能区分的地址。
     */
    /** 关掉一条失败通知，直到下一次抓取结果落地为止。 */
    fun dismissSourceError(message: String) {
        _uiState.update { it.copy(dismissedSourceErrors = it.dismissedSourceErrors + message) }
    }

    private fun resolveSourceErrorKeys(
        sourceErrors: Map<String, String>,
        sources: List<RepoSource>,
    ): Map<String, String> {
        if (sourceErrors.isEmpty()) return sourceErrors
        val resolved = LinkedHashMap<String, String>(sourceErrors.size)
        sourceErrors.forEach { (name, message) ->
            val matched = sources.filter { it.name == name }
            resolved[if (matched.size == 1) matched.first().url else name] = message
        }
        return resolved
    }

    private fun runPendingRefresh() {
        if (pendingRefresh) {
            pendingRefresh = false
            // 排队的那次是用户明确要的刷新，别被缓存挡掉。
            refresh(force = true)
        }
    }
}
