@file:Suppress("RETURN_VALUE_NOT_USED")

package com.sukisu.ultra.ui.util

import androidx.annotation.StringRes
import com.sukisu.ultra.R
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * 模块商店「点赞 + 评论」的网络层（`/likes`、`/comments`、`/my-comments`）。
 *
 * 与投稿链路（[ModuleContribution]）共用同一批基建，但**不复用它的私有件**：
 * [ModuleContribution.client] 与 [ModuleContribution.execute] 是 private，拷一份最小实现
 * 比把它改 public 牵动更小——这里只有轻量 JSON 请求，没有上传那样的取消语义。
 *
 * ── 地址 ─────────────────────────────────────────────────────────────────────
 *
 * 与投稿同一个 Worker：地址必须走 [ModuleContribution.BASE_URL]（Cloudflare Pages 网关），
 * 而不是 Worker 的 `*.workers.dev` 直连——后者在国内被 DNS 投毒 + SNI 阻断（理由见
 * [ModuleContribution.BASE_URL] 的注释），评论请求若直连会把整个评论区打成永久空白。
 *
 * ── 鉴权 ─────────────────────────────────────────────────────────────────────
 *
 * 写操作（发评论、删评论、点赞）与 `/my-comments` 用 `Authorization: Bearer <token>`；
 * 只读的 `GET /likes` 令牌**可选**（不带就看游客视角：liked=false + 真实计数，服务端不会因此 401）；
 * token 就是投稿链路验证过的那张九十天会话令牌（[UploadSession.token]）：
 * 调用方传进来的是**已经过 [UploadSession.validAt] 检查**的会话，这里只做最后一道
 * 形状校验（64 位小写 hex），不合格直接按「需要验证」返回，不发请求。
 *
 * ── 错误降级 ─────────────────────────────────────────────────────────────────
 *
 * 每个请求都返回 [CommentsResult]，不抛异常：评论区是附加功能，网络坏了让界面显示
 * 「加载失败/重试」，比把异常甩给 Composable 再崩掉整个详情页诚实得多。
 * 401 单独成态（[CommentsResult.NeedVerify]）：会话过期是用户能自己解决的事
 * （去上传页重新验证），与「服务器坏了」的提示走向不同。
 */
object ModuleComments {

    /** 查询类请求（列表、点赞状态）的超时：与投稿查询同一档。 */
    private const val QUERY_TIMEOUT_MS = 8_000L

    /** 发评论/点赞这类写操作的超时：后端只是一次 KV 写 + 计数，8 秒绑绑有余；放宽到与查询同档即可。 */
    private const val WRITE_TIMEOUT_MS = 12_000L

    /** 服务端单条评论的长度上限（500 字）；客户端先拦一道，省一次注定失败的往返。 */
    const val MAX_COMMENT_LENGTH = 500
    /** 评论/点赞响应体上限；超限按失败处理，避免异常大响应压内存。 */
    private const val MAX_COMMENT_BODY_BYTES = 256 * 1024

    /** Worker 业务错误键：/likes 404 时模块未被收录（网页侧此时不显示点赞）。 */
    const val ERROR_MODULE_NOT_FOUND = "module_not_found"

    /**
     * UI 侧错误键：该模块暂不支持评论。
     *
     * 评论接口 404（模块未收录、或网关兜底 404 说明端点还没部署）时写进 ViewModel 的
     * `submitError`，再由 [submitFailureMessageRes] 映射成文案 —— 服务端不会真的回这个键。
     */
    const val ERROR_COMMENTS_UNSUPPORTED = "comments_unsupported"

    /** 网关兜底 404 的 body 文案：出现它就说明端点还没部署（Cloudflare Pages 的 fallback）。 */
    private const val GATEWAY_ENDPOINT_MISSING = "接口不存在"

    /**
     * 按 Unicode 码点计字数，与服务端的 `Array.from(s).length` 一致：emoji 只算 1，
     * 不会因为 UTF-16 代理对多算一倍（A7）。
     */
    fun codePointLength(text: String): Int = text.codePointCount(0, text.length)

    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

    /**
     * 进程内的点赞状态缓存：key = moduleId，value = 最近一次查到/写回的 [LikeState]。
     *
     * 为什么要有它：`GET /likes` 是**按单个模块**查的接口，商店列表一屏十几张卡片
     * 逐个查就是十几次往返，移动网络下不划算。于是只让详情页（评论区）查那一次，
     * 结果留在这里；商店列表回去时直接取用 —— 用户进过详情的模块，红心与计数都能对上。
     */
    private val likeStateCache = ConcurrentHashMap<String, LikeState>()

    /**
     * 缓存版本号：每写入一次 +1。
     *
     * 列表页在 ViewModel 里 collect 这个 Flow 再回写 UiState，写法与
     * [ModuleUploadPrefs.sessionVersion] 一致 —— 界面只认 StateFlow，不必感知缓存本身。
     */
    private val _likeStateVersion = MutableStateFlow(0)
    val likeStateVersion: StateFlow<Int> = _likeStateVersion.asStateFlow()

    /** 读某个模块缓存里的点赞态；没查过、也没点过时返回 null（调用方保持原样即可）。 */
    fun cachedLikeState(moduleId: String): LikeState? = likeStateCache[moduleId.trim()]

    /**
     * 清空点赞缓存（逐枚状态 + 整份 /my-likes 集合）。
     *
     * 缓存是进程级的，键里没有身份维度：换账号/退出登录时必须抹掉，否则下一个用户会顶着
     * 上一个人的红心与计数（A3）。调用点见两个 ViewModel 的 sessionVersion 收集分支。
     */
    fun clearLikeStateCache() {
        likeStateCache.clear()
        clearMyLikes()
    }

    /** 写入点赞缓存；仅供 ViewModel 在通过代际校验后调用。 */
    fun cacheLikeState(moduleId: String, state: LikeState) {
        val id = moduleId.trim()
        if (id.isEmpty()) return
        // 计数没变也照发版本：liked 可能变了（例如服务端只改归属、总数不动），红心要跟着灭。
        likeStateCache[id] = state
        _likeStateVersion.update { it + 1 }
    }

    // ── 整份已赞集合 GET /my-likes（Task H：登录用户一次拉全，替代逐枚 /likes）────

    /** /my-likes 整份集合的进程内缓存寿命：10 分钟（计划给定 5~30 分钟区间）。 */
    const val MY_LIKES_CACHE_TTL_MS = 10 * 60 * 1000L

    private data class MyLikesCache(val uid: String, val ids: Set<String>, val at: Long)

    @Volatile
    private var myLikesCache: MyLikesCache? = null

    /** 整份已赞集合的版本号：写入/清空时 +1，列表页据此把红心集合应用到卡片。 */
    private val _myLikesVersion = MutableStateFlow(0)
    val myLikesVersion: StateFlow<Int> = _myLikesVersion.asStateFlow()

    /** 读某 uid 未过期的整份已赞集合；未拉过 / 换号 / 过期返回 null（调用方决定是否联网）。 */
    fun cachedMyLikedIds(uid: String, now: Long = System.currentTimeMillis()): Set<String>? {
        val u = uid.trim()
        if (u.isEmpty()) return null
        val hit = myLikesCache ?: return null
        if (hit.uid != u || now - hit.at >= MY_LIKES_CACHE_TTL_MS) return null
        return hit.ids
    }

    /** 写入整份已赞集合（仅在通过身份/代际校验后由 ViewModel 调用）。 */
    fun cacheMyLikes(uid: String, ids: Set<String>, now: Long = System.currentTimeMillis()) {
        val u = uid.trim()
        if (u.isEmpty()) return
        val clean = ids.map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        // 整份集合是登录用户红心归属的权威来源：落地前清掉此前 /my-likes 失败时逐枚
        // GET /likes 回落写入的旧结论，避免列表的 likeStateVersion collector 之后用旧的
        // 单模块缓存把整份集合里的红心改回去。计数不丢：列表 VM 的 likeOverrides 已持有
        // 写接口回包计数，而集合接口本身不带计数。
        if (likeStateCache.isNotEmpty()) {
            likeStateCache.clear()
            _likeStateVersion.update { it + 1 }
        }
        myLikesCache = MyLikesCache(u, clean, now)
        _myLikesVersion.update { it + 1 }
    }

    /** 清空整份已赞集合（换号/登出时与 [clearLikeStateCache] 一起调用）。 */
    fun clearMyLikes() {
        if (myLikesCache != null) {
            myLikesCache = null
            _myLikesVersion.update { it + 1 }
        }
    }

    /**
     * 写操作（点赞/取消）成功后乐观更新整份集合；当前没有已加载集合（游客或尚未拉取）时
     * 什么都不做，避免为了同步一个集合额外发请求。
     */
    fun applyMyLikeWrite(moduleId: String, liked: Boolean) {
        val id = moduleId.trim()
        if (id.isEmpty()) return
        val hit = myLikesCache ?: return
        val next = if (liked) hit.ids + id else hit.ids - id
        if (next == hit.ids) return
        myLikesCache = hit.copy(ids = next)
        _myLikesVersion.update { it + 1 }
    }

    /**
     * 拉当前会话的整份已赞集合：GET /my-likes（Bearer 令牌）。
     *
     * 与逐枚 GET /likes 的区别：列表/详情只需知道「我点过哪些」，一个集合请求替代一屏十几次
     * 单模块请求（计划 §14.1 B9）。401 → [CommentsResult.NeedVerify]；其余失败由调用方回落
     * 逐枚 [fetchLikeState]。
     */
    suspend fun fetchMyLikes(sessionToken: String, uid: String): CommentsResult = withContext(Dispatchers.IO) {
        val session = requireSession(sessionToken) ?: return@withContext CommentsResult.NeedVerify
        val url = ModuleContribution.BASE_URL.trimEnd('/').toHttpUrlOrNull()
            ?.newBuilder()
            ?.addPathSegments("my-likes")
            ?.build()
            ?.toString() ?: return@withContext CommentsResult.Failed("")
        val request = Request.Builder().url(url).get()
            .header("Authorization", "Bearer " + session.token)
            .build()
        executeRequest(request, QUERY_TIMEOUT_MS)
    }

    /** 解析 `{"ok":true,"ids":[...]}` 为去重后的模块 id 集合；结构异常返回空集（不抛）。 */
    fun parseMyLikes(json: JSONObject): Set<String> {
        val arr = json.optJSONArray("ids") ?: return emptySet()
        val out = LinkedHashSet<String>(arr.length())
        for (i in 0 until arr.length()) {
            // 只收字符串：optString 会把数字 7 转成 "7"，而 id 契约里是字符串，
            // 异常类型直接忽略，避免把脏数据当成一个模块 id。
            val raw = arr.opt(i) as? String ?: continue
            raw.trim().takeIf { it.isNotEmpty() }?.let { out.add(it) }
        }
        return out
    }

    /**
     * 游客（未登录）的点赞态：**不发任何 /likes 请求**（Task H 额度优化）。
     * 计数直接用索引快照里的 like_count（[indexLikeCount]），liked 恒为 false。
     */
    fun guestLikeState(indexLikeCount: Int): LikeState =
        LikeState(liked = false, likeCount = indexLikeCount.coerceAtLeast(0))

    /**
     * 首屏评论的进程内短缓存：key = moduleId，value = 最近一次拉到的第一页（或翻过几页的合并结果）。
     *
     * 为什么只缓存 2 分钟：评论比模块索引变得勤，但「看完自述切到评论再切回来」「退出详情页马上
     * 再进」这种往返都发生在几十秒内，每次都打 `/comments` 纯属重复。过期的、手动下拉刷新、
     * 换会话、发/删评论后的刷新都会绕过或作废它，不会拿旧数据糊弄人。
     */
    const val COMMENT_PAGE_CACHE_TTL_MS = 2 * 60 * 1000L

    private data class CachedCommentPage(val page: CommentPage, val at: Long)
    private val commentPageCache = ConcurrentHashMap<String, CachedCommentPage>()

    /** 读某模块还没过期的首屏评论缓存；没有或已过期返回 null（过期项顺手清掉）。 */
    fun cachedCommentPage(moduleId: String, now: Long = System.currentTimeMillis()): CommentPage? {
        val id = moduleId.trim()
        if (id.isEmpty()) return null
        val hit = commentPageCache[id] ?: return null
        if (hit.at <= 0L || now - hit.at >= COMMENT_PAGE_CACHE_TTL_MS) {
            commentPageCache.remove(id, hit)
            return null
        }
        return hit.page
    }

    /** 把刚拉到的评论页（或已合并的翻页结果）放进进程内缓存。 */
    fun cacheCommentPage(moduleId: String, page: CommentPage, now: Long = System.currentTimeMillis()) {
        val id = moduleId.trim()
        if (id.isEmpty()) return
        commentPageCache[id] = CachedCommentPage(page, now)
    }

    /** 作废某模块的首屏评论缓存（发/删评论后调用，下次打开必须重新拉）。 */
    fun invalidateCommentPage(moduleId: String) {
        commentPageCache.remove(moduleId.trim())
    }

    /** 清空全部评论首屏缓存。 */
    fun clearCommentPageCache() {
        commentPageCache.clear()
    }

    /**
     * 评论请求的统一出口。
     *
     * [ok] 携带解析好的载荷；[NeedVerify] 表示服务端回了 401 或本地令牌形状不合格——
     * 两种情况的下一步都是「去重新验证身份」；[Failed] 是网络/服务器/解析失败，
     * [message] 是给人看的一句话（服务端的 code 优先），界面直接展示。
     */
    sealed interface CommentsResult {
        data class Ok(val value: JSONObject) : CommentsResult
        data object NeedVerify : CommentsResult
        /**
         * 失败。[message] 是服务端的业务错误键（先读 `code`、再读 `error`，见 [readErrorReason]）。
         *
         * [httpStatus] 单独留一份：调用方要按 404 分语义处理——评论接口 404 说明该模块
         * 暂不支持评论，点赞接口 404 则静默（模块未收录 / 端点未部署），只看 [message]
         * 分不出这两种 404。0 表示没拿到响应（网络异常、超时、解析失败）。
         */
        data class Failed(val message: String, val httpStatus: Int = 0) : CommentsResult
    }

    /**
     * 一个模块的点赞状态快照：本人点过没 + 全站点赞数。
     *
     * 单独成类型而不是把裸 JSONObject 交给 ViewModel：字段名（like_count 是下划线风格）、
     * 缺省值、非法值都收在这一层，日后契约变动只改一处，界面上层不受影响。
     */
    data class LikeState(val liked: Boolean, val likeCount: Int)

    /** 一条评论（或楼中楼里的一条回复）。字段与 Worker 的行结构一一对应。 */
    data class CommentItem(
        val id: String,
        val uid: String,
        val nickname: String,
        val avatar: String,
        val content: String,
        /** ISO-8601；空串表示服务端没给（按「未知时间」显示）。 */
        val createdAt: String,
        /** 被回复人的昵称（仅楼中楼回复带）：UI 拿它画「@昵称」前缀。 */
        val replyToNickname: String = "",
        /** 楼中楼：只挂在这条评论是顶级评论时；回复本身不再有回复。 */
        val replies: List<CommentItem> = emptyList(),
        /** 服务端已删（`{deleted:true,content:""}`）：界面显示「该评论已删除」占位（A6 契约）。 */
        val deleted: Boolean = false,
    )

    /**
     * 一页评论：列表 + 翻页游标（空串表示没有下一页）。
     *
     * [truncated] 只在静态快照 `comments/<id>.json` 上有意义：静态文件因条数/字节上限或
     * 上游还有分页而被截断时为 true。此时若 [nextCursor] 非空，可直接用游标回落 Worker
     * 翻页；若游标为空（字节截断且上游无 cursor），静态页不完整，调用方应整体回落 Worker 首屏。
     * Worker 实时接口不返回该字段，解析时缺省 false。
     */
    data class CommentPage(
        val comments: List<CommentItem>,
        val nextCursor: String,
        /** 该模块的评论总数（不含已删除）；旧服务端缺 `total` 时退化为本页条数。 */
        val total: Int,
        val truncated: Boolean = false,
    )

    /** 「我的评论」里的一行。 */
    data class MyCommentItem(
        val id: String,
        val moduleId: String,
        val content: String,
        val createdAt: String,
        /** 服务端已删（楼主删的顶级评论），界面显示「已删除」占位。 */
        val deleted: Boolean,
    )

    // ---- 请求出口 ------------------------------------------------------------

    /**
     * 拉一页评论。游客也能看：[sessionToken] 为空时按未登录发请求。
     *
     * [cursor] 传上一页返回的 nextCursor；首页传空串。
     */
    suspend fun fetchComments(
        moduleId: String,
        cursor: String = "",
        sessionToken: String? = null,
    ): CommentsResult = withContext(Dispatchers.IO) {
        if (moduleId.isBlank()) return@withContext CommentsResult.Failed("")
        // BASE_URL 是写死的 https 常量，parse 不会失败；失败时整个请求当网络故障降级。
        val url = ModuleContribution.BASE_URL.trimEnd('/').toHttpUrlOrNull()
            ?.newBuilder()
            ?.addPathSegments("comments")
            ?.addQueryParameter("module_id", moduleId.trim())
            ?.apply {
                if (cursor.isNotBlank()) addQueryParameter("cursor", cursor.trim())
                addQueryParameter("limit", "20")
            }
            ?.build()
            ?.toString() ?: return@withContext CommentsResult.Failed("")
        val request = Request.Builder().url(url).get().build()
        executeRequest(request, QUERY_TIMEOUT_MS)
    }

    /**
     * 评论首屏的静态优先入口（Task H，计划 §14.1 B5）。
     *
     * 先读 `data/pub/comments/<id>.json`（GitHub Actions 定时导出，与匿名 GET /comments
     * 同形，带 10 分钟进程内 LRU，见 [ModulePubData]）：
     *  - 静态快照可用且未截断：直接用（即使带 next_cursor 也保留，后续「加载更多」走 Worker）；
     *  - 静态快照 truncated 但 next_cursor 非空：首屏仍可用，翻页由 Worker 游标接续；
     *  - 静态快照 truncated 且 next_cursor 为空（字节截断、无法翻页）：整体回落 Worker 首屏；
     *  - 静态快照缺失/404/解析失败：回落 Worker GET /comments（404 语义由调用方按原逻辑处理）。
     *
     * 注意：静态快照是公开投影，不带本人视角；首屏评论本来就是游客可见内容，无需令牌。
     * [sessionToken] 仅在回落 Worker 时透传（与旧 [fetchComments] 行为一致）。
     */
    suspend fun fetchInitialComments(
        moduleId: String,
        sessionToken: String? = null,
    ): CommentsResult = withContext(Dispatchers.IO) {
        val id = moduleId.trim()
        if (id.isEmpty()) return@withContext CommentsResult.Failed("")
        val static = runCatching { ModulePubData.loadCommentsSnapshot(id) }.getOrNull()
        if (static != null && static.optBoolean("ok", false)) {
            val page = parseCommentPage(static)
            if (staticPageUsable(page)) {
                return@withContext CommentsResult.Ok(static)
            }
        }
        fetchComments(id, cursor = "", sessionToken = sessionToken)
    }

    /**
     * 静态首屏是否可直接使用（纯判定，便于单测钉住回落条件）：
     * 未截断 → 可用；截断但带 next_cursor → 首屏可用，翻页走 Worker；
     * 截断且无游标（字节截断、无法续翻）→ 不可用，整体回落 Worker 首屏。
     */
    fun staticPageUsable(page: CommentPage): Boolean =
        !page.truncated || page.nextCursor.isNotEmpty()

    /** 发一条评论（顶级或楼中楼回复）。 */
    suspend fun postComment(
        sessionToken: String,
        moduleId: String,
        content: String,
        parentId: String? = null,
        replyToUid: String? = null,
    ): CommentsResult = withContext(Dispatchers.IO) {
        val session = requireSession(sessionToken) ?: return@withContext CommentsResult.NeedVerify
        val body = JSONObject().apply {
            put("module_id", moduleId.trim())
            put("content", content.trim())
            if (!parentId.isNullOrBlank()) put("parent_id", parentId.trim())
            if (!replyToUid.isNullOrBlank()) put("reply_to_uid", replyToUid.trim())
        }
        val request = Request.Builder()
            .url(ModuleContribution.BASE_URL.trimEnd('/') + "/comments")
            .post(body.toString().toRequestBody(JSON_MEDIA_TYPE))
            .header("Authorization", "Bearer " + session.token)
            .build()
        val result = executeRequest(request, WRITE_TIMEOUT_MS)
        if (result is CommentsResult.Ok) invalidateCommentPage(moduleId)
        result
    }

    /** 删除自己的评论（Worker 侧按令牌 UID 归属校验）。 */
    suspend fun deleteComment(sessionToken: String, commentId: String): CommentsResult =
        withContext(Dispatchers.IO) {
            val session = requireSession(sessionToken) ?: return@withContext CommentsResult.NeedVerify
            val url = ModuleContribution.BASE_URL.trimEnd('/').toHttpUrlOrNull()
                ?.newBuilder()
                ?.addPathSegments("comments")
                ?.addQueryParameter("id", commentId.trim())
                ?.build()
                ?.toString() ?: return@withContext CommentsResult.Failed("")
            val request = Request.Builder()
                .url(url)
                .delete()
                .header("Authorization", "Bearer " + session.token)
                .build()
            executeRequest(request, WRITE_TIMEOUT_MS)
        }

    /** 点赞/取消点赞：[liked] 为 true 是点赞，false 是取消。 */
    suspend fun setLike(sessionToken: String, moduleId: String, liked: Boolean): CommentsResult =
        withContext(Dispatchers.IO) {
            val session = requireSession(sessionToken) ?: return@withContext CommentsResult.NeedVerify
            val body = JSONObject().apply { put("module_id", moduleId.trim()) }
            val builder = Request.Builder()
                .url(ModuleContribution.BASE_URL.trimEnd('/') + "/likes")
                .header("Authorization", "Bearer " + session.token)
            val request = if (liked) {
                builder.post(body.toString().toRequestBody(JSON_MEDIA_TYPE)).build()
            } else {
                builder.delete(body.toString().toRequestBody(JSON_MEDIA_TYPE)).build()
            }
            val result = executeRequest(request, WRITE_TIMEOUT_MS)
            // 写接口回的 liked/like_count 是权威值：两个字段都在才顺手刷进缓存，列表卡片一回去就能对上。
            // 缺字段不写：缓存只存完整快照，否则半份数据会盖掉之前查到的真实态（与读取方的 has() 防御一致，A4）。
            if (result is CommentsResult.Ok &&
                result.value.has("liked") &&
                result.value.has("like_count")
            ) {
                val state = parseLikeState(result.value)
                cacheLikeState(moduleId, state)
                // 同步整份 /my-likes 集合（若已加载），避免集合缓存与单模块缓存分叉；
                // 用服务端回包的权威 liked，而不是请求里的意图值（幂等/并发下两者可能不同）。
                applyMyLikeWrite(moduleId, state.liked)
            }
            result
        }

    /**
     * 查「这个模块我点过没 + 现在的点赞数」：GET /likes?module_id=...
     *
     * Task H 之后这是**回落路径**：登录用户首屏优先用一次 GET /my-likes 拿整份已赞集合
     * （[fetchMyLikes]），只有集合请求失败时才逐枚调本方法；游客**不发任何 /likes**，
     * 直接用索引快照计数 + liked=false（见 [guestLikeState]）。保留本方法是为了在
     * /my-likes 不可用（旧 Worker/网络失败）时仍能按模块补齐，以及详情页单模块刷新。
     *
     * 令牌可选——没令牌也照常发请求，服务端会回 liked=false 但 like_count 是真的。
     * 令牌形状不合格时按「未登录」发，而不是回 [CommentsResult.NeedVerify]：这是只读查询，
     * 一张过期/畸形的旧令牌不该把整页打成「去重新验证」——把计数读出来、红心按未点亮即可。
     */
    suspend fun fetchLikeState(
        moduleId: String,
        sessionToken: String? = null,
    ): CommentsResult = withContext(Dispatchers.IO) {
        val id = moduleId.trim()
        if (id.isEmpty()) return@withContext CommentsResult.Failed("")
        val url = ModuleContribution.BASE_URL.trimEnd('/').toHttpUrlOrNull()
            ?.newBuilder()
            ?.addPathSegments("likes")
            ?.addQueryParameter("module_id", id)
            ?.build()
            ?.toString() ?: return@withContext CommentsResult.Failed("")
        val builder = Request.Builder().url(url).get()
        val token = sessionToken?.trim().orEmpty()
        if (ModuleContribution.SESSION_TOKEN_RE.matches(token)) {
            builder.header("Authorization", "Bearer " + token)
        }
        // 这里不直接写缓存：GET 可能乱序返回，调用方要通过点赞代际校验后才能写，
        // 否则旧快照会覆盖用户刚完成的点赞（见 ModuleCommentsViewModel.refreshLikeState）。
        executeRequest(builder.build(), QUERY_TIMEOUT_MS)
    }

    /** 我的评论（跨模块），cursor 翻页。 */
    suspend fun fetchMyComments(sessionToken: String, cursor: String = ""): CommentsResult =
        withContext(Dispatchers.IO) {
            val session = requireSession(sessionToken) ?: return@withContext CommentsResult.NeedVerify
            val url = ModuleContribution.BASE_URL.trimEnd('/').toHttpUrlOrNull()
                ?.newBuilder()
                ?.addPathSegments("my-comments")
                ?.apply { if (cursor.isNotBlank()) addQueryParameter("cursor", cursor.trim()) }
                ?.build()
                ?.toString() ?: return@withContext CommentsResult.Failed("")
            val request = Request.Builder()
                .url(url)
                .get()
                .header("Authorization", "Bearer " + session.token)
                .build()
            executeRequest(request, QUERY_TIMEOUT_MS)
        }

    // ---- 解析 ----------------------------------------------------------------

    /** 把 `{"ok":true,"comments":[...],"next_cursor":...}` 拆成一页。 */
    fun parseCommentPage(json: JSONObject): CommentPage {
        val arr = json.optJSONArray("comments") ?: JSONArray()
        val list = ArrayList<CommentItem>(arr.length())
        for (i in 0 until arr.length()) {
            val row = arr.optJSONObject(i) ?: continue
            parseComment(row)?.let { list.add(it) }
        }
        // 服务端没有下一页时给的是 JSON null；optString 会把它变成字符串 "null"，
        // 不判掉的话 nextCursor 永远非空，「加载更多」会一直显示。
        val rawCursor = json.opt("next_cursor")
        val nextCursor = if (rawCursor is String && rawCursor.isNotBlank() && rawCursor != "null") {
            rawCursor.trim()
        } else {
            ""
        }
        // total 是服务端统计的真实条数（不含已删除）；旧服务端没有这个字段时退回本页条数，
        // 保证列表头部不会因为缺字段显示 0（A5）。
        val total = json.optInt("total", -1)
        return CommentPage(
            comments = list,
            nextCursor = nextCursor,
            total = if (total >= 0) total else list.size,
            truncated = json.optBoolean("truncated", false),
        )
    }

    /**
     * `created_at` 有两种形态：仓库索引给 ISO-8601 字符串，评论接口给秒级 epoch 数字。
     * [JSONObject.optString] 对数字会取 toString，直接当 ISO 解析必然失败并把秒数原样显示，
     * 所以这里统一归一成 ISO 字符串，再交给 formatRepoTime 排版。
     */
    private fun readCreatedAt(row: JSONObject): String {
        val raw: Any? = row.opt("created_at")
        return when {
            raw == null || raw == JSONObject.NULL -> ""
            raw is Number -> runCatching { Instant.ofEpochSecond(raw.toLong()).toString() }.getOrDefault("")
            else -> raw.toString().trim()
        }
    }

    /** 把单条评论对象拆成 [CommentItem]；id 缺失的行丢弃。 */
    fun parseComment(row: JSONObject): CommentItem? {
        val id = row.optString("id", "").trim()
        if (id.isEmpty()) return null
        val repliesArr = row.optJSONArray("replies") ?: JSONArray()
        val replies = ArrayList<CommentItem>(repliesArr.length())
        for (i in 0 until repliesArr.length()) {
            // 楼中楼里不再有楼中楼：递归一层即可，避免服务端形状变化时死循环。
            (repliesArr.optJSONObject(i) ?: continue).let { r ->
                val rid = r.optString("id", "").trim()
                if (rid.isNotEmpty()) {
                    replies.add(
                        CommentItem(
                            id = rid,
                            uid = r.optString("uid", "").trim(),
                            nickname = r.optString("nickname", "").trim(),
                            avatar = r.optString("avatar", "").trim(),
                            content = r.optString("content", "").trim(),
                            createdAt = readCreatedAt(r),
                            replyToNickname = r.optString("reply_to_nickname", "").trim(),
                            deleted = r.optBoolean("deleted", false),
                        )
                    )
                }
            }
        }
        return CommentItem(
            id = id,
            uid = row.optString("uid", "").trim(),
            nickname = row.optString("nickname", "").trim(),
            avatar = row.optString("avatar", "").trim(),
            content = row.optString("content", "").trim(),
            createdAt = readCreatedAt(row),
            replies = replies,
            deleted = row.optBoolean("deleted", false),
        )
    }

    /** 「我的评论」一行：id 缺失丢弃；deleted 缺省按 false。 */
    fun parseMyComment(row: JSONObject): MyCommentItem? {
        val id = row.optString("id", "").trim()
        if (id.isEmpty()) return null
        return MyCommentItem(
            id = id,
            moduleId = row.optString("module_id", "").trim(),
            content = row.optString("content", "").trim(),
            createdAt = readCreatedAt(row),
            deleted = row.optBoolean("deleted", false),
        )
    }

    /** 把 `{"ok":true,"comment":{...}}` 拆成单条；结构异常时返回 null 由调用方降级。 */
    fun parsePostedComment(json: JSONObject): CommentItem? =
        json.optJSONObject("comment")?.let { parseComment(it) }

    /**
     * 把 `{"ok":true,"like_count":N,"liked":bool}` 读成 [LikeState]。
     *
     * 缺字段一律退到「未点 + 0」，不抛异常：点赞状态属于附加信息，个别字段缺失时
     * 让界面显示保守值，比把整页评论打成「加载失败」合理。负数计数归零（计数不可能是负的）。
     */
    fun parseLikeState(json: JSONObject): LikeState = LikeState(
        liked = json.optBoolean("liked", false),
        likeCount = json.optInt("like_count", 0).coerceAtLeast(0),
    )

    // ---- 内部 ----------------------------------------------------------------

    /** 令牌形状校验 + 构造鉴权会话；不合格返回 null（调用方回 NeedVerify）。 */
    private fun requireSession(token: String): UploadSession? {
        val t = token.trim()
        if (!ModuleContribution.SESSION_TOKEN_RE.matches(t)) return null
        return UploadSession(token = t, uid = "", nickname = "", avatar = "", expiresAt = Long.MAX_VALUE)
    }

    private fun client(): OkHttpClient =
        runCatching { com.sukisu.ultra.ksuApp.okhttpClient }
            .getOrElse { OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).build() }

    /**
     * 读服务端业务错误的键：先 `code`、再 `error`。
     *
     * Worker 的业务错误（限流、敏感词、未收录）走 `error` 字段，早期客户端只读 `code`，
     * 结果所有业务文案都退化成通用失败；两种契约定都要能读到，所以先 code 后 error（A1）。
     */
    private fun readErrorReason(json: JSONObject): String =
        json.optString("code", "").trim().ifEmpty { json.optString("error", "").trim() }

    /**
     * 发一个请求并把响应统一成 [CommentsResult]。
     *
     * 401 → NeedVerify；404 → Failed(httpStatus=404)（两种来源：Worker 的 module_not_found、
     * 网关兜底 404「接口不存在」，区别留给调用方按语义处理）；其余非 2xx → Failed
     * （服务端 body 里的 code/error 优先展示）。网络异常按 Failed 降级，超时也一样——
     * 评论区没有「值得让用户等」的操作。返回前一定 cancel：协程取消不会打断阻塞的 execute()（A9）。
     */
    private suspend fun executeRequest(request: Request, timeoutMs: Long): CommentsResult =
        withContext(Dispatchers.IO) {
            val call = runCatching { client().newCall(request) }.getOrNull()
                ?: return@withContext CommentsResult.Failed("")
            try {
                withTimeout(timeoutMs) {
                    runCatching { call.timeout().timeout(timeoutMs, TimeUnit.MILLISECONDS) }
                    call.execute().use { response ->
                        // 限量读取：peekBody 超限即按失败处理，不在整段读进内存后再截断。
                        val body = response
                            .peekBody((MAX_COMMENT_BODY_BYTES + 1).toLong())
                            .string()
                        if (body.length > MAX_COMMENT_BODY_BYTES) {
                            return@use CommentsResult.Failed("", httpStatus = response.code)
                        }
                        if (response.code == 401) return@use CommentsResult.NeedVerify
                        if (response.code == 404) {
                            // 404 必须带上状态码出栈：调用方要分开「模块未收录」与「端点未部署」，
                            // 前者不显示点赞、后者提示不支持评论（A8）。
                            // 网关兜底 404 的 body 是 {"ok":false,"error":"接口不存在"}：那是「端点还没部署」，
                            // 不是业务错误键，别把它当文案往上传，直接留空交给调用方按 404 分支处理（A8/契约 3）。
                            val reason = runCatching { JSONObject(body) }.getOrNull()
                                ?.let { readErrorReason(it) }
                                ?.takeUnless { it == GATEWAY_ENDPOINT_MISSING }.orEmpty()
                            return@use CommentsResult.Failed(reason, httpStatus = 404)
                        }
                        if (!response.isSuccessful) {
                            val reason = runCatching { JSONObject(body) }.getOrNull()
                                ?.let { readErrorReason(it) }.orEmpty()
                            return@use CommentsResult.Failed(reason, httpStatus = response.code)
                        }
                        val json = runCatching { JSONObject(body) }.getOrNull()
                            ?: return@use CommentsResult.Failed("", httpStatus = response.code)
                        if (!json.optBoolean("ok", false)) {
                            // ok=false 但 HTTP 200：服务端的业务失败（如 sensitive/rate_limited），键在 body 里。
                            val reason = readErrorReason(json)
                            return@use if (reason == "unauthorized") CommentsResult.NeedVerify
                            else CommentsResult.Failed(reason, httpStatus = response.code)
                        }
                        CommentsResult.Ok(json)
                    }
                }
            } catch (e: CancellationException) {
                if (e is TimeoutCancellationException) CommentsResult.Failed("") else throw e
            } catch (e: Throwable) {
                CommentsResult.Failed("")
            } finally {
                // 协程取消时 withTimeout 直接退出，但 call.execute() 的阻塞读不会跟着停：
                // 显式 cancel 才能把底层连接摘掉，否则线程会被一次没人要的请求占着（A9）。
                runCatching { call.cancel() }
            }
        }

    /**
     * 把 [CommentsResult.Failed.message]（服务端 code 或空串）映射成用户可见的本地化文案资源。
     *
     * 服务端 code 只有有限的几种能被用户「解决」：限流（稍后再试）、敏感词（改内容）；
     * 其余 code 与空串（网络异常/超时/解析失败）都落回通用失败文案。两套主题的评论区
     * 共用这一个映射，避免同一 code 在两边文案不一致。
     */
    @StringRes
    fun submitFailureMessageRes(reason: String): Int = when (reason) {
        "rate_limited" -> R.string.module_repo_comment_rate_limited
        "sensitive" -> R.string.module_repo_comment_sensitive
        // 评论接口 404：不是「提交失败」，而是这个模块根本没有评论区（A8）。
        ERROR_COMMENTS_UNSUPPORTED -> R.string.module_comments_unsupported
        else -> R.string.module_repo_comment_failed
    }
}
