package com.sukisu.ultra.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sukisu.ultra.ui.screen.modulerepo.CommentDraftStore
import com.sukisu.ultra.ui.screen.upload.ModuleUploadPrefs
import com.sukisu.ultra.ui.util.ModuleComments.CommentItem
import com.sukisu.ultra.ui.util.ModuleComments
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 详情页评论区的状态板：拉列表、发评论、删评论、翻页，全部经由 [ModuleComments]。
 *
 * 会话从投稿链路的同一张令牌里来（[ModuleUploadPrefs.readSession]）：有且有效才带
 * 鉴权，游客身份照样能看评论——只是不能发言与点赞。
 */
class ModuleCommentsViewModel(
    private val moduleId: String,
    /**
     * 索引带过来的初始点赞数：只当首屏占位用，拉到 `GET /likes` 的真实值后就被覆盖
     * （索引里的是构建索引时的快照，且完全不知道本人点过没）。
     */
    initialLikeCount: Int = 0,
    /**
     * 是否按需请求 `GET /likes`。详情评论页不渲染点赞入口，这个请求纯属多余的一次往返，
     * 构造时关掉；列表卡片自己的点赞态由列表 VM 经本地缓存回填，不依赖详情页这次查询。
     */
    private val requestLikes: Boolean = true,
    /**
     * 草稿键（模块 id + 版本，见 [CommentDraftStore.draftKey]）。空串表示不记草稿。
     * 两主题共用同一份 prefs，离开页面 / 进程重建后回来草稿还在；提交成功后清掉该键。
     */
    private val draftKey: String = "",
) : ViewModel() {

    /** 一屏的状态：加载态、当前页、游标、我的身份，全部集中在这里让界面只管画。 */
    data class UiState(
        val loading: Boolean = false,
        /** 首次加载失败（区别于翻页失败：前者整页空，后者只在尾部提示）。 */
        val loadFailed: Boolean = false,
        /** 给人看的一句话；空串表示没有可说的（网络层已把「不知道哪坏了」压成空串）。 */
        val error: String = "",
        /** 需要重新验证身份（401 / 令牌过期）。 */
        val needVerify: Boolean = false,
        val comments: List<CommentItem> = emptyList(),
        /** 下一页游标；空串表示没有了。 */
        val nextCursor: String = "",
        /** 正在提交评论/删除/翻页，期间输入框与按钮禁用。 */
        val submitting: Boolean = false,
        val paging: Boolean = false,
        /** 翻页失败原因：保留已加载评论，界面据此显示「加载失败，重试」；空串表示翻页正常。 */
        val pagingError: String = "",
        /** 提交失败原因（发送框下面显示，不弹 toast：贴着输入框才看得到因果）。 */
        val submitError: String = "",
        /** 输入框草稿（已落盘到 [CommentDraftStore]）；空串表示没有草稿。 */
        val draft: String = "",
        val myUid: String = "",
        val myNickname: String = "",
        /** 已登录会话可用（能发言/点赞）。 */
        val canInteract: Boolean = false,
        /**
         * 我点赞过的模块 id 集合。进页面与身份变化时由 [refreshLikeState] 从
         * `GET /likes` 回填，所以重进页面、换账号后红心状态都是服务端口径；
         * 列表卡片上的点赞/取消写路径在 ModuleRepoViewModel.toggleLike，那边也会把服务端
         * 回的权威值经 [ModuleComments] 缓存同步到这里，所以本页红心不必自己再算一遍。
         */
        val likedModuleIds: Set<String> = emptySet(),
        /**
         * 该模块的点赞数：先放索引带过来的快照值，[refreshLikeState] 拉到真实计数后覆盖，
         * 点赞/取消点赞成功后再用写接口回的权威值校正一次。
         */
        val likeCount: Int = 0,
        /**
         * 服务端的评论总数（不含已删除）。-1 表示还没拿到（首屏未加载完成），
         * 界面此时回退到「已加载条数」，别显示 0（A5）。
         */
        val totalComments: Int = -1,
        /** 评论接口 404：该模块暂不支持评论（未收录、或端点还没部署），整块换成说明卡片（A8）。 */
        val commentsUnsupported: Boolean = false,
    )

    private val _uiState = MutableStateFlow(UiState())
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    private var sessionToken: String = ""

    init {
        _uiState.update { it.copy(likeCount = initialLikeCount) }
        // 先定身份、再读草稿：草稿键带身份维度（见 CommentDraftStore.scopedKey），顺序反了
        // 会把「游客那一格」的草稿铺进来。readSession() 只读内存里的会话快照，不动磁盘，
        // 放主线程安全；放在 refresh() 之前，首屏评论请求就能带上令牌（少一次游客往返）。
        readSession()
        // 再把落盘的草稿铺进输入框：进程重建 / 离开页面再回来草稿还在；读盘是 IO。
        viewModelScope.launch {
            CommentDraftStore.load(draftKey, _uiState.value.myUid).let { saved ->
                _uiState.update { it.copy(draft = saved) }
            }
        }
        // 评论首屏有 2 分钟进程内短缓存：命中就直接铺上，不再打 /comments；
        // 没命中（或已过期）才发请求。手动下拉刷新走 refresh()，会绕过缓存。
        val cachedPage = ModuleComments.cachedCommentPage(moduleId)
        if (cachedPage != null) {
            _uiState.update {
                it.copy(
                    comments = cachedPage.comments,
                    nextCursor = cachedPage.nextCursor,
                    totalComments = cachedPage.total,
                    loading = false,
                    loadFailed = false,
                    error = "",
                )
            }
        } else {
            refresh()
        }
        // 先把本地记忆里的权威态铺上：缓存命中时红心与计数立刻对，省一帧闪烁，且不发请求。
        applyCachedLikeState()
        // 读完会话再查点赞状态：带不带令牌决定服务端回 liked 还是 liked=false，
        // 顺序反了会先按游客查一次、白白多一次往返。详情页不渲染点赞入口时跳过这个请求。
        if (requestLikes) refreshLikeState()
        // 会话在别处变了（登出、换令牌）：立刻跟着变，不等用户离开再进来。
        // drop(1) 跳过当前值 —— 首次读会话上面那一行已经做了。
        viewModelScope.launch {
            ModuleUploadPrefs.sessionVersion.drop(1).collect {
                // 进程级点赞缓存没有身份维度：换账号/退出时先抹掉，否则下一个用户会看到
                // 上一个人的红心与计数（A3）。抹完再读会话，避免读到一半又被旧缓存盖回去。
                ModuleComments.clearLikeStateCache()
                readSession()
                // 草稿同理按身份分桶：换了身份就把输入框换成「这个人」的草稿（通常是空的），
                // 不让上一个人没发完的文字跟着新账号走。
                CommentDraftStore.load(draftKey, _uiState.value.myUid).let { saved ->
                    _uiState.update { state -> state.copy(draft = saved) }
                }
                // 换了身份，红心归属跟着变：重查一次，否则新身份会顶着上一个人的点赞状态。
                if (requestLikes) refreshLikeState()
            }
        }
    }

    /**
     * 读投稿链路的会话；过期/不存在就按游客处理，不在这里逼用户去验证。
     *
     * 返回「令牌相比上次发生了变化（从无到有或换了一张新串）」：只有 recheckSession
     * 用得上 —— 用户刚在评论区验证页换完令牌回来，界面要把「需要验证」的卡片撤下、
     * 把列表连身份一起重刷。init 里的那一次变化不触发刷新（refresh() 本来就先跑）。
     */
    private fun readSession(): Boolean {
        val previous = sessionToken
        val session = ModuleUploadPrefs.readSession()
        sessionToken = if (session != null && session.validAt(System.currentTimeMillis())) session.token else ""
        _uiState.update { state ->
            val nextUid = session?.uid.orEmpty()
            // 点赞记忆（likedModuleIds）是按「这个人点过」记的：身份没了、或者换了一个
            // UID，它就不再成立 —— 留着的话，登出/换账号之后同一个页面还会亮着上一个人
            // 点过的红心。
            val keepLikes = sessionToken.isNotEmpty() && nextUid == state.myUid
            state.copy(
                myUid = nextUid,
                myNickname = session?.nickname.orEmpty(),
                canInteract = sessionToken.isNotEmpty(),
                likedModuleIds = if (keepLikes) state.likedModuleIds else emptySet(),
            )
        }
        return sessionToken.isNotEmpty() && sessionToken != previous
    }

    /** 重新加载第一页（下拉/进页面/发完评论后刷新）。 */
    fun refresh() {
        if (_uiState.value.loading) return
        _uiState.update { it.copy(loading = true, loadFailed = false, error = "") }
        viewModelScope.launch {
            val result = ModuleComments.fetchComments(moduleId, sessionToken = sessionToken.ifEmpty { null })
            when (result) {
                is ModuleComments.CommentsResult.Ok -> {
                    val page = ModuleComments.parseCommentPage(result.value)
                    ModuleComments.cacheCommentPage(moduleId, page)
                    _uiState.update {
                        it.copy(
                            loading = false,
                            loadFailed = false,
                            comments = page.comments,
                            nextCursor = page.nextCursor,
                            totalComments = page.total,
                            commentsUnsupported = false,
                            error = "",
                            pagingError = "",
                        )
                    }
                }
                ModuleComments.CommentsResult.NeedVerify -> _uiState.update {
                    it.copy(loading = false, loadFailed = false, needVerify = true, canInteract = false)
                }
                is ModuleComments.CommentsResult.Failed -> _uiState.update {
                    if (result.httpStatus == 404) {
                        // 404 不是「加载失败」：评论端点没开（模块未收录，或网关说明端点还没部署）。
                        // 换成说明卡片，别让用户对着「重试」按钮白按（A8）。
                        it.copy(
                            loading = false,
                            loadFailed = false,
                            commentsUnsupported = true,
                            comments = emptyList(),
                            nextCursor = "",
                            totalComments = 0,
                            error = "",
                        )
                    } else {
                        // 空列表 + 失败 → 显示整页错误态；已有内容 → 保留旧内容只记错误。
                        it.copy(
                            loading = false,
                            loadFailed = it.comments.isEmpty(),
                            error = result.message,
                        )
                    }
                }
            }
        }
    }

    /** 翻下一页；没有下一页时是空操作。 */
    fun loadMore() {
        val s = _uiState.value
        if (s.paging || s.loading || s.nextCursor.isEmpty()) return
        _uiState.update { it.copy(paging = true) }
        viewModelScope.launch {
            val result = ModuleComments.fetchComments(moduleId, cursor = s.nextCursor, sessionToken = sessionToken.ifEmpty { null })
            when (result) {
                is ModuleComments.CommentsResult.Ok -> {
                    val page = ModuleComments.parseCommentPage(result.value)
                    val current = _uiState.value
                    val mergedComments = current.comments + page.comments
                    val mergedPage = ModuleComments.CommentPage(
                        comments = mergedComments,
                        nextCursor = page.nextCursor,
                        total = maxOf(current.totalComments, page.total),
                    )
                    // 翻过页的结果也写回缓存：退出再进能直接看到已经翻出来的那几页。
                    ModuleComments.cacheCommentPage(moduleId, mergedPage)
                    _uiState.update {
                        it.copy(
                            paging = false,
                            comments = mergedComments,
                            nextCursor = page.nextCursor,
                            pagingError = "",
                        )
                    }
                }
                is ModuleComments.CommentsResult.Failed -> _uiState.update {
                    // 翻页撞上 404：这个模块的评论端点不可用，别再把「加载更多」留给用户点。
                    if (result.httpStatus == 404) {
                        it.copy(paging = false, nextCursor = "", commentsUnsupported = true, pagingError = "")
                    } else {
                        // 网络/解析失败：已加载的评论保留，游标不清空（重试从同一页接着拉），
                        // 只把失败原因暴露给界面显示「加载失败，重试」。
                        it.copy(paging = false, pagingError = result.message)
                    }
                }
                else -> _uiState.update { it.copy(paging = false) }
            }
        }
    }

    /** 输入框内容变化：更新界面态并落盘草稿（空串等于清键，见 [CommentDraftStore.save]）。 */
    fun updateDraft(text: String) {
        _uiState.update { it.copy(draft = text) }
        val identity = _uiState.value.myUid
        viewModelScope.launch(Dispatchers.IO) {
            CommentDraftStore.save(draftKey, identity = identity, text = text)
        }
    }

    /** 提交成功后清掉该模块的草稿。 */
    fun clearDraft() {
        val identity = _uiState.value.myUid
        _uiState.update { it.copy(draft = "") }
        viewModelScope.launch(Dispatchers.IO) { CommentDraftStore.clear(draftKey, identity) }
    }

    /**
     * 发一条评论（顶级或回复）。
     *
     * 成功后把新评论插进本地列表头部（顶级）或目标楼中楼尾部（回复），并刷新——
     * 本地插入让反馈即时，刷新兜底服务端排序；两者叠加最多重复一瞬，可接受。
     */
    fun submit(content: String, parentId: String? = null, replyToUid: String? = null, onDone: (Boolean) -> Unit = {}) {
        val s = _uiState.value
        if (s.submitting) return
        if (sessionToken.isEmpty()) {
            _uiState.update { it.copy(needVerify = true) }
            onDone(false)
            return
        }
        val trimmed = content.trim()
        // 按 Unicode 码点计长：与服务端 `Array.from(s).length` 对齐，emoji 不会被算成两个
        // 字符而挤掉一半余量；输入框一侧同样用码点计（A7）。
        if (trimmed.isEmpty() || ModuleComments.codePointLength(trimmed) > ModuleComments.MAX_COMMENT_LENGTH) return
        _uiState.update { it.copy(submitting = true, submitError = "") }
        viewModelScope.launch {
            val result = ModuleComments.postComment(sessionToken, moduleId, trimmed, parentId, replyToUid)
            when (result) {
                is ModuleComments.CommentsResult.Ok -> {
                    val posted = ModuleComments.parsePostedComment(result.value)
                    _uiState.update { state ->
                        val newComments = when {
                            posted == null -> state.comments
                            parentId == null -> listOf(posted) + state.comments
                            else -> state.comments.map { top ->
                                if (top.id == parentId) top.copy(replies = top.replies + posted) else top
                            }
                        }
                        state.copy(submitting = false, comments = newComments, submitError = "")
                    }
                    onDone(true)
                    // 顶级评论提交成功后清掉草稿；楼中楼回复不占主输入框草稿。
                    if (parentId == null) clearDraft()
                    // 本地插入只保证即时反馈；重拉第一页让服务端排序与分页游标追上。
                    refresh()
                }
                ModuleComments.CommentsResult.NeedVerify -> _uiState.update {
                    it.copy(submitting = false, needVerify = true, submitError = "")
                }
                is ModuleComments.CommentsResult.Failed -> _uiState.update {
                    // 404 = 评论功能没开（不是「发送失败」）：转成 UI 侧键，由发送框映射成说明文案（A8）。
                    it.copy(
                        submitting = false,
                        submitError = if (result.httpStatus == 404) {
                            ModuleComments.ERROR_COMMENTS_UNSUPPORTED
                        } else {
                            result.message
                        },
                        commentsUnsupported = result.httpStatus == 404,
                    )
                }
            }
        }
    }

    /** 删除自己的一条评论（顶级删除后服务端会把 content 置空并保留楼中楼）。 */
    fun delete(commentId: String, onDone: (Boolean) -> Unit = {}) {
        val s = _uiState.value
        if (s.submitting) return
        if (sessionToken.isEmpty()) {
            _uiState.update { it.copy(needVerify = true) }
            onDone(false)
            return
        }
        _uiState.update { it.copy(submitting = true) }
        viewModelScope.launch {
            val result = ModuleComments.deleteComment(sessionToken, commentId)
            when (result) {
                is ModuleComments.CommentsResult.Ok -> {
                    // 删掉的评论不能留在 2 分钟首屏缓存里；下次再进详情页要重新拉。
                    ModuleComments.invalidateCommentPage(moduleId)
                    _uiState.update { state ->
                        // 顶级：按服务端行为置成「已删除」占位（保留楼中楼）；楼中楼：整条摘掉。
                        val newComments = state.comments.map { top ->
                            when {
                                // 标 deleted=true：服务端回的是 {deleted:true,content:""}，界面据此渲染
                                // 「该评论已删除」占位，而不是靠 content 空串猜（A6）。
                                top.id == commentId -> top.copy(content = "", uid = "", deleted = true)
                                else -> top.copy(replies = top.replies.filterNot { it.id == commentId })
                            }
                        }
                        state.copy(submitting = false, comments = newComments)
                    }
                }
                ModuleComments.CommentsResult.NeedVerify -> _uiState.update {
                    it.copy(submitting = false, needVerify = true)
                }
                is ModuleComments.CommentsResult.Failed -> _uiState.update {
                    // 删除打的是同一个 /comments 端点：404 同样说明评论功能没部署，按 A8 提示不支持。
                    it.copy(
                        submitting = false,
                        submitError = if (result.httpStatus == 404) {
                            ModuleComments.ERROR_COMMENTS_UNSUPPORTED
                        } else {
                            result.message
                        },
                        commentsUnsupported = result.httpStatus == 404,
                    )
                }
            }
            onDone(result is ModuleComments.CommentsResult.Ok)
        }
    }


    /**
     * 从服务端拉「我点过没 + 真实点赞数」，补齐冷启动时的红心与计数。
     *
     * 调用点：进页面（init）、身份变化（sessionVersion）、用户从验证页回来后
     * [recheckSession]。失败静默：界面继续用索引带过来的计数、红心按未点显示，
     * 不弹错误也不加加载占位 —— 点赞属于附加信息，一次失败不该把评论区打成错误页。
     * 未登录也照常请求：服务端对无令牌请求回 liked=false + 真实计数，这是游客唯一能拿到的准数。
     */
    fun refreshLikeState() {
        // 写路径（列表卡片那次点赞、或本页刷新前的写）会 bump 缓存版本：请求发出时记下版本，
        // 回来若已变，说明期间用户点过赞，这次 GET 就是过时的，丢弃 —— 否则慢查询会把刚点亮
        // 的红心盖回「未点」。防护挂在真正会被调用的读路径上，靠版本号而非独立计数器（A2）。
        val version = ModuleComments.likeStateVersion.value
        viewModelScope.launch {
            val result = ModuleComments.fetchLikeState(moduleId, sessionToken = sessionToken.ifEmpty { null })
            when (result) {
                is ModuleComments.CommentsResult.Ok -> {
                    if (version != ModuleComments.likeStateVersion.value) return@launch
                    val state = ModuleComments.parseLikeState(result.value)
                    // 只有仍属当前代际的读结果才能进缓存，避免旧 GET 覆盖用户刚完成的点赞。
                    ModuleComments.cacheLikeState(moduleId, state)
                    _uiState.update { current ->
                        // 本地记忆里已点亮就保持点亮：刚点完立刻重查时服务端读取可能有延迟，
                        // 不能让一次「旧读」把用户刚做的操作回滚。
                        val likedNow = state.liked || current.likedModuleIds.contains(moduleId)
                        current.copy(
                            likeCount = state.likeCount,
                            likedModuleIds = if (likedNow) {
                                current.likedModuleIds + moduleId
                            } else {
                                current.likedModuleIds - moduleId
                            },
                        )
                    }
                }
                ModuleComments.CommentsResult.NeedVerify -> {
                    // 401：令牌失效，服务端不认这个人；本模块的点赞记忆随之作废，红心不能还亮着。
                    // 缓存里也可能留着上一张令牌时期的态，一并抹掉，等重新验证后由下一次读取回填（A11）。
                    ModuleComments.clearLikeStateCache()
                    _uiState.update { current ->
                        current.copy(
                            likedModuleIds = current.likedModuleIds - moduleId,
                            canInteract = false,
                        )
                    }
                }
                // 404（模块未收录 / 端点未部署）与网络失败都静默：点赞是附加信息，不打扰用户。
                is ModuleComments.CommentsResult.Failed -> Unit
            }
        }
    }

    /** 把本地记忆里的点赞态回填进首屏：缓存没有就什么都不做，绝不额外发请求（A10）。 */
    private fun applyCachedLikeState() {
        val cached = ModuleComments.cachedLikeState(moduleId) ?: return
        _uiState.update { current ->
            current.copy(
                // 计数缺失（-1）时保留索引带过来的快照值，别把列表数打回 0。
                likeCount = if (cached.likeCount >= 0) cached.likeCount else current.likeCount,
                likedModuleIds = if (cached.liked) {
                    current.likedModuleIds + moduleId
                } else {
                    current.likedModuleIds - moduleId
                },
            )
        }
    }

    /**
     * 会话在别处 renewed（例如用户去评论区验证页换了一张新令牌后回来）：重读一次。
     *
     * 令牌真的到手就当场把「需要验证」撤下、把列表连身份一起刷一遍 —— 用户从验证页
     * pop 回来时详情页重组，LaunchedEffect 调的就是这里；不刷的话卡片会一直挂着，
     * 直到用户手动下拉才消失。
     */
    fun recheckSession() {
        if (readSession()) {
            _uiState.update { it.copy(needVerify = false) }
            refresh()
            // 令牌变了，liked 归属也变了：评论列表重拉的同时把红心状态也对齐。
            if (requestLikes) refreshLikeState()
        }
    }
}
