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

    private fun cacheLikeState(moduleId: String, state: LikeState) {
        val id = moduleId.trim()
        if (id.isEmpty()) return
        // 计数没变也照发版本：liked 可能变了（例如服务端只改归属、总数不动），红心要跟着灭。
        likeStateCache[id] = state
        _likeStateVersion.update { it + 1 }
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
        data class Failed(val message: String) : CommentsResult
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
    )

    /** 一页评论：列表 + 翻页游标（空串表示没有下一页）。 */
    data class CommentPage(
        val comments: List<CommentItem>,
        val nextCursor: String,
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
        executeRequest(request, WRITE_TIMEOUT_MS)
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
            // 写接口回的 liked/like_count 是权威值：顺手刷进缓存，列表卡片一回去就能对上。
            if (result is CommentsResult.Ok) cacheLikeState(moduleId, parseLikeState(result.value))
            result
        }

    /**
     * 查「这个模块我点过没 + 现在的点赞数」：GET /likes?module_id=...
     *
     * 令牌可选——没令牌也照常发请求，服务端会回 liked=false 但 like_count 是真的。
     * 这正是冷启动时唯一的信息来源：索引里带的只是个快照计数，且完全不知道本人点过没，
     * 所以不能因为「没登录」就不发，否则界面永远显示未点。
     *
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
        val result = executeRequest(builder.build(), QUERY_TIMEOUT_MS)
        // 查到的准数进缓存：商店列表卡片据此纠正红心与计数（见 likeStateCache）。
        if (result is CommentsResult.Ok) cacheLikeState(id, parseLikeState(result.value))
        result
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
        return CommentPage(comments = list, nextCursor = nextCursor)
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
     * 发一个请求并把响应统一成 [CommentsResult]。
     *
     * 401 → NeedVerify；其余非 2xx → Failed（服务端 body 里的 code 优先展示）。
     * 网络异常按 Failed 降级，超时也一样——评论区没有「值得让用户等」的操作。
     */
    private suspend fun executeRequest(request: Request, timeoutMs: Long): CommentsResult =
        withContext(Dispatchers.IO) {
            val call = runCatching { client().newCall(request) }.getOrNull()
                ?: return@withContext CommentsResult.Failed("")
            try {
                withTimeout(timeoutMs) {
                    runCatching { call.timeout().timeout(timeoutMs, TimeUnit.MILLISECONDS) }
                    call.execute().use { response ->
                        val body = runCatching { response.body.string() }.getOrNull().orEmpty()
                        if (response.code == 401) return@use CommentsResult.NeedVerify
                        if (!response.isSuccessful) {
                            val reason = runCatching { JSONObject(body).optString("code", "") }.getOrNull().orEmpty()
                            return@use CommentsResult.Failed(reason)
                        }
                        val json = runCatching { JSONObject(body) }.getOrNull()
                            ?: return@use CommentsResult.Failed("")
                        if (!json.optBoolean("ok", false)) {
                            // ok=false 但 HTTP 200：服务端的业务失败（如 sensitive/rate_limited），code 在 body 里。
                            val reason = json.optString("code", "").trim()
                            return@use if (reason == "unauthorized") CommentsResult.NeedVerify else CommentsResult.Failed(reason)
                        }
                        CommentsResult.Ok(json)
                    }
                }
            } catch (e: CancellationException) {
                if (e is TimeoutCancellationException) CommentsResult.Failed("") else throw e
            } catch (e: Throwable) {
                CommentsResult.Failed("")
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
        else -> R.string.module_repo_comment_failed
    }
}
