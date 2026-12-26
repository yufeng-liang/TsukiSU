/*
 * Copyright (C) 2025 SukiSU Ultra
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

@file:Suppress("RETURN_VALUE_NOT_USED")

package com.sukisu.ultra.ui.util

import com.sukisu.ultra.R
import com.sukisu.ultra.ksuApp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * 一份投稿此刻走到哪一步了。
 *
 * 与 [CheckStatus] 是两件事：那个回答「索引里有没有这一版」（静态事实），
 * 这个回答「这份投稿的收录流程到哪了」（有先后顺序的状态机）。
 */
enum class ProgressStage {
    /** 已提交：服务端收到了，还没开 PR（或者已经开了但用户看不到）。 */
    SUBMITTED,

    /** 待审核：PR 开着，等维护者看。 */
    REVIEWING,

    /** 已合并：PR 合进了索引仓库，但索引还没重新发布。 */
    MERGED,

    /** 已收录：索引已经发布，商店里应能搜到。 */
    PUBLISHED,

    /**
     * 未通过收录：被关掉或退回，[ProgressItem.reason] 里是给用户的理由。
     *
     * 界面把它画成「停在待审核」并把这个节点染成错误色，而不是在四步之外另开一步 ——
     * 被拒不是「进度更靠后」，而是这条路走到头了。
     */
    REJECTED,
}

/**
 * 进度各节点的达成时间（毫秒时间戳）；worker 拿不到的阶段就是 null —— 界面对 null
 * 一律不画时间，而不是拿别的字段凑数。
 */
data class ProgressTimeline(
    /** 提交进台账的时间（必有；0 = 老台账没记，当「未知」）。 */
    val submittedAt: Long,
    /** 进入审核（PR 创建）时间。 */
    val reviewedAt: Long?,
    /** PR 合并时间。 */
    val mergedAt: Long?,
    /** 被拒时间。 */
    val rejectedAt: Long?,
    /** 上架（索引发布）时间。 */
    val publishedAt: Long?,
)

/**
 * 一条投稿的进度。
 *
 * [versionCode] 是 **Long**：worker 的 versionCode 契约上界是 999999999999（12 位），
 * 超出 Int 范围的值是合法值；过去按 Int 解析会把 3000000000 截成负数并让
 * `progressKey(id, versionCode)` 与投稿记录里的 Long 对不上（进度永远查无此项）。
 * 用 [progressKey] 建索引，避免两处各写一遍拼接格式。
 */
data class ProgressItem(
    val id: String,
    val versionCode: Long,
    val stage: ProgressStage,
    val prUrl: String?,
    val reason: String?,
    val updatedAt: Long,
    /**
     * 这条排在「最近 12 枚」之外、worker 没去查，stage 只是兜底值。
     *
     * 此时**不许**给 PR 链接（那一条根本不是这次查出来的结论），也不许说「已收录」。
     */
    val unverified: Boolean = false,
    /** 各节点达成时间；旧 worker 应答没有这个字段时为 null，界面不画时间。 */
    val timeline: ProgressTimeline? = null,
)

/** 拉进度这一趟的结果；失败只带一句话，不区分网络/协议 —— 界面对用户的说法是同一个。 */
sealed interface ProgressOutcome {
    data class Ok(val items: List<ProgressItem>, val degraded: Boolean = false) : ProgressOutcome

    data class Failed(val message: String) : ProgressOutcome
}

/** 进度接口的超时：与 `/check`、`/mine` 同一档（都是安装/查看时的附加一步）。 */
private const val PROGRESS_TIMEOUT_MS = 8_000L

/** 失败时给界面兜底的一句话；真正的用户文案由界面按 string 资源渲染。 */
private const val UNAVAILABLE = "progress_unavailable"

/**
 * 令牌失效（HTTP 401）时给界面的稳定码：`Failed.message` 携带它回去，VM 据此停掉
 * 轮询并把提示换成「登录状态已过期」。session_missing / session_invalid 两种 401
 * 对用户是同一句话，都映射到这一个码。
 */
internal const val PROGRESS_SESSION_EXPIRED = "progress_session_expired"

/**
 * 按 `id@versionCode` 建进度索引。
 *
 * 同一个模块投过多版时每一版各有自己的进度，只按 id 建索引会让「上一版已收录」
 * 盖住「这一版还在审核」。Long 传入是为了让调用方不必先转 Int。
 */
fun progressKey(id: String, versionCode: Long): String = "$id@$versionCode"

/**
 * 「打开商店」只在**已收录**时出现。
 *
 * 抽成纯函数是为了能被单测钉住：一旦有人把判据改成 `stage >= MERGED`，
 * 用户点进商店却搜不到自己那一版，回来只会觉得这个入口在骗人。
 */
fun ProgressItem?.allowsStoreLink(): Boolean = this?.stage == ProgressStage.PUBLISHED

/**
 * 四步进度里某一节点此刻该画成什么样。
 *
 * 抽成纯函数（而不是在两个皮肤的 Composable 里各写一遍 if）：两套皮肤的配色不同，
 * 但「哪一格是走过的、哪一格是当前、哪一格是没到」必须是同一个答案，否则同一份数据
 * 在 Material 与 Miuix 上会讲出两段不同的进度。
 */
enum class ProgressNodeState {
    /** 已经走过：用次级文字色 + 连线。 */
    DONE,

    /** 当前所在：高亮 + 实心圆点。 */
    CURRENT,

    /** 还没到：灰。 */
    UPCOMING,

    /** 被拒：停在「待审核」并把这一格染成错误色。 */
    FAILED,
}

/** 「未通过收录」在步骤条里停在第几格（待审核）。 */
private const val REJECTED_NODE_INDEX = 1

/** 四步的序号：0 已提交 / 1 待审核 / 2 已合并 / 3 已收录。 */
fun ProgressStage.nodeIndex(): Int = when (this) {
    ProgressStage.SUBMITTED -> 0
    ProgressStage.REVIEWING -> 1
    ProgressStage.MERGED -> 2
    ProgressStage.PUBLISHED -> 3
    // 被拒不是「更靠后」，而是这条路走到头了；画在待审核那一格上。
    ProgressStage.REJECTED -> REJECTED_NODE_INDEX
}

/**
 * 第 [index] 格该画成什么。
 *
 * 没有进度数据（null）时四格全灰：这时候界面显示的是「查不到」，
 * 而不是替用户猜一个「已提交」。
 */
fun ProgressItem?.nodeStateOf(index: Int): ProgressNodeState {
    val stage = this?.stage ?: return ProgressNodeState.UPCOMING
    if (stage == ProgressStage.REJECTED) {
        return when {
            index < REJECTED_NODE_INDEX -> ProgressNodeState.DONE
            index == REJECTED_NODE_INDEX -> ProgressNodeState.FAILED
            else -> ProgressNodeState.UPCOMING
        }
    }
    val current = stage.nodeIndex()
    return when {
        index < current -> ProgressNodeState.DONE
        index == current -> ProgressNodeState.CURRENT
        else -> ProgressNodeState.UPCOMING
    }
}

/**
 * 第 [index] 格的达成时间；worker 没给（旧应答/没查到/还没走到）就是 null，界面不画。
 *
 * 被拒时「待审核」那格显示的是被拒时间（rejectedAt），其余照各阶段自己的时间。
 */
fun ProgressItem?.nodeTimeAt(index: Int): Long? {
    val timeline = this?.timeline ?: return null
    return when (index) {
        0 -> timeline.submittedAt
        1 -> if (stage == ProgressStage.REJECTED) timeline.rejectedAt else timeline.reviewedAt
        2 -> timeline.mergedAt
        3 -> timeline.publishedAt
        else -> null
    }?.takeIf { it > 0L }
}

/**
 * 节点时间的显示格式：到秒。
 *
 * 「已提交 → 待检查」通常只隔几秒（worker 写台账与 GitHub 创建 PR 几乎同一刻），
 * 只到分钟的话这两格会显示成同一个时间，看起来像后端把提交时间复制了一遍。
 * 带上秒才能如实把四个阶段分开。
 */
private val ProgressTimeFormat = SimpleDateFormat("MM-dd HH:mm:ss", Locale.getDefault())

/** 把毫秒时间戳格式化成步骤条行尾的短时间；非正数返回 null（调用方不画）。 */
fun formatProgressTime(ms: Long): String? {
    if (ms <= 0L) return null
    return ProgressTimeFormat.format(Date(ms))
}

/**
 * 进度弹层里的一行：某一版投稿 + 它此刻的进度（null = 这一次没查到）。
 *
 * 版本号与模块名来自 `/mine`（投稿记录），stage 来自 `/progress` —— 两个端点各答一半，
 * 在这里合起来，界面层就不必再各拼一次。
 */
data class ProgressVersion(
    val id: String,
    val name: String,
    val version: String,
    val versionCode: Long,
    val progress: ProgressItem?,
) {
    /** 「打开商店」只认这一版真的已收录（见 [ProgressItem?.allowsStoreLink]）。 */
    val allowsStoreLink: Boolean
        get() = progress.allowsStoreLink()
}

/**
 * 把「选了哪几个模块」翻译成「要显示哪几行」。
 *
 * [ids] 是模块 id（入口长在模块卡上）；同一个模块投过多版时每一版都列出来，新的在上 ——
 * 用户要看的是「我投的这一版到哪了」，而不是一个模块一个汇总结论。
 * 不在这里排序去重之外的加工：查不到的版本保留，进度显示为空（界面画「查不到」）。
 */
fun progressVersions(
    modules: List<MineModule>,
    ids: List<String>,
    progress: Map<String, ProgressItem>,
): List<ProgressVersion> = ids.flatMap { id ->
    modules.asSequence()
        .filter { it.id == id }
        .sortedByDescending { it.versionCode }
        .map { module ->
            ProgressVersion(
                id = module.id,
                name = module.name,
                version = module.version,
                versionCode = module.versionCode,
                progress = progress[progressKey(module.id, module.versionCode)],
            )
        }
        .toList()
}

/** 进度是否已走到终点：已收录或被拒后时间线不会再变，应该长期缓存、不再随每次查进度覆盖。 */
fun ProgressStage.isTerminalProgress(): Boolean =
    this == ProgressStage.PUBLISHED || this == ProgressStage.REJECTED

/** 这条进度是否已到终态（见 [ProgressStage.isTerminalProgress]）。 */
fun ProgressItem.isTerminalProgress(): Boolean = stage.isTerminalProgress()

/**
 * 把服务端这一趟的进度与本机已有的进度缓存合并。
 *
 * 规则：
 * - 已在本机缓存的终态（已收录/被拒）**原样保留**：服务端就算返回同一 stage 也不拿它的
 *   时间覆盖；服务端这一趟没返回这条（比如只查了最近几条）也继续留着，记录一直缓存。
 * - 服务端返回同一 stage 以外的结果（例如被拒后重开成待审核）以服务端为准；
 * - 未到终态的条目永远用服务端这一趟的新值。
 */
fun mergeProgressWithCache(
    cached: Map<String, ProgressItem>,
    incoming: List<ProgressItem>,
): Map<String, ProgressItem> {
    val merged = LinkedHashMap<String, ProgressItem>()
    cached.forEach { (key, item) -> if (item.isTerminalProgress()) merged[key] = item }
    incoming.forEach { item ->
        val key = progressKey(item.id, item.versionCode)
        val prev = cached[key]
        if (prev != null && prev.isTerminalProgress() && prev.stage == item.stage) {
            // 终态记录不会变：保留缓存里的那一份（含时间线），不刷新。
            merged[key] = prev
        } else {
            merged[key] = item
        }
    }
    return merged
}

private fun progressStageRaw(stage: ProgressStage): String = when (stage) {
    ProgressStage.SUBMITTED -> "pending"
    ProgressStage.REVIEWING -> "pr_open"
    ProgressStage.MERGED -> "merged"
    ProgressStage.PUBLISHED -> "published"
    ProgressStage.REJECTED -> "rejected"
}

/**
 * 终态进度的本机持久化编码（与 `/progress` 应答同构，直接复用 [parseProgressItemObject]）。
 * 只编码终态条目；未到终态的进度会继续从服务端刷新，不该落盘冒充缓存。
 */
internal fun encodeProgressCache(items: Collection<ProgressItem>): String {
    val array = org.json.JSONArray()
    items.forEach { item ->
        if (!item.isTerminalProgress()) return@forEach
        val row = JSONObject()
        row.put("id", item.id)
        row.put("versionCode", item.versionCode)
        row.put("stage", progressStageRaw(item.stage))
        item.prUrl?.let { row.put("prUrl", it) }
        item.reason?.let { row.put("reason", it) }
        row.put("updatedAt", item.updatedAt)
        item.timeline?.let { t ->
            val tl = JSONObject()
            tl.put("submittedAt", t.submittedAt)
            t.reviewedAt?.let { tl.put("reviewedAt", it) }
            t.mergedAt?.let { tl.put("mergedAt", it) }
            t.rejectedAt?.let { tl.put("rejectedAt", it) }
            t.publishedAt?.let { tl.put("publishedAt", it) }
            row.put("timeline", tl)
        }
        array.put(row)
    }
    return array.toString()
}

/**
 * 本机记下的「刚投出去、还没进索引」的投稿（按账号分开存，见 ModuleUploadPrefs）。
 *
 * `/mine` 只列已经录进索引的模块；刚提交成功的投稿要等收录之后才会出现在那份名单里。
 * 这份本机副本只用于在等待收录期间把记录先摆进「上传记录」，字段形状与 /mine 的条目
 * 完全一致（[MineModule]），收录后由 /mine 返回的同 id 更高版本号条目自然顶替。
 */
internal fun encodePendingSubmissions(items: Collection<MineModule>): String {
    val array = org.json.JSONArray()
    items.forEach { item ->
        val row = JSONObject()
        row.put("id", item.id)
        row.put("name", item.name)
        row.put("author", item.author)
        row.put("version", item.version)
        row.put("versionCode", item.versionCode)
        row.put("sha256", item.sha256)
        row.put("time", item.time)
        array.put(row)
    }
    return array.toString()
}

/** 读回本机记下的待收录投稿；坏数据、缺 id 的条目忽略，不抛。 */
internal fun parsePendingSubmissions(raw: String?): List<MineModule> {
    val array = runCatching { org.json.JSONArray(raw.orEmpty()) }.getOrNull() ?: return emptyList()
    val out = ArrayList<MineModule>(array.length())
    for (i in 0 until array.length()) {
        val row = array.optJSONObject(i) ?: continue
        val id = row.optString("id").trim()
        if (id.isEmpty()) continue
        out.add(
            MineModule(
                id = id,
                name = row.optString("name").trim(),
                author = row.optString("author").trim(),
                version = row.optString("version").trim(),
                versionCode = row.optLong("versionCode", 0L),
                sha256 = row.optString("sha256").trim(),
                time = row.optLong("time", 0L),
            )
        )
    }
    return out
}

/** 读回本机缓存的终态进度；坏数据、非终态条目一律忽略，不抛。 */
internal fun parseProgressCache(raw: String?): Map<String, ProgressItem> {
    val array = runCatching { org.json.JSONArray(raw.orEmpty()) }.getOrNull() ?: return emptyMap()
    val out = LinkedHashMap<String, ProgressItem>()
    for (i in 0 until array.length()) {
        val row = array.optJSONObject(i) ?: continue
        val item = parseProgressItemObject(row) ?: continue
        if (!item.isTerminalProgress()) continue
        out[progressKey(item.id, item.versionCode)] = item
    }
    return out
}

/**
 * 服务端的 `stage` 字符串 → 状态。
 *
 * 认不出的值一律兜底 [ProgressStage.SUBMITTED]：将来 worker 加一个新阶段（比如
 * `checks_failed`）时，旧客户端应当显示「已提交，还在走流程」，而不是掉进一个
 * 「未知」分支把整块进度藏起来。大小写与首尾空格都不敏感 —— 协议里写的是小写，
 * 但让客户端为一个空格崩掉判据没有意义。
 */
fun progressStageOf(raw: String): ProgressStage = when (raw.trim().lowercase()) {
    "pr_open" -> ProgressStage.REVIEWING
    "merged" -> ProgressStage.MERGED
    "published" -> ProgressStage.PUBLISHED
    "rejected" -> ProgressStage.REJECTED
    else -> ProgressStage.SUBMITTED
}

/** 单个进度 JSON 对象 → [ProgressItem]；字段缺失按既有兜底，不抛。 */
internal fun parseProgressItemObject(row: JSONObject): ProgressItem? {
    val id = row.optString("id").trim()
    if (id.isEmpty()) return null
    val unverified = row.optBoolean("unverified", false)
    val prUrl = row.optString("prUrl").trim()
    // timeline 是可选字段（旧 worker 应答没有）：缺了就整体为 null，界面不画时间。
    val timeline = row.optJSONObject("timeline")?.let { t ->
        ProgressTimeline(
            submittedAt = t.optLong("submittedAt", 0L),
            reviewedAt = t.optLong("reviewedAt", 0L).takeIf { it > 0L },
            mergedAt = t.optLong("mergedAt", 0L).takeIf { it > 0L },
            rejectedAt = t.optLong("rejectedAt", 0L).takeIf { it > 0L },
            publishedAt = t.optLong("publishedAt", 0L).takeIf { it > 0L },
        )
    }
    return ProgressItem(
        id = id,
        versionCode = row.optLong("versionCode", 0L),
        // 未核验的那几条按 pending 展示：worker 没去查，别把兜底值说成结论。
        stage = if (unverified) ProgressStage.SUBMITTED else progressStageOf(row.optString("stage")),
        // 同上：没核验过就不给 PR 链接，否则用户点过去看到的可能是别人的/不相干的 PR。
        prUrl = if (unverified) null else prUrl.takeIf { it.isNotEmpty() },
        reason = row.optString("reason").trim().takeIf { it.isNotEmpty() },
        updatedAt = row.optLong("updatedAt", 0L),
        unverified = unverified,
        timeline = timeline,
    )
}

/**
 * 徽标用的短文案：直接复用步骤条那组四语言键（已提交/待审核/已合并/已收录/未通过收录），
 * 不为「卡片上的徽标」另起一套说法 —— 两处说的是同一件事，叫法必须一致。
 */
fun ProgressStage.labelRes(): Int = when (this) {
    ProgressStage.SUBMITTED -> R.string.module_upload_progress_step_submitted
    ProgressStage.REVIEWING -> R.string.module_upload_progress_step_reviewing
    ProgressStage.MERGED -> R.string.module_upload_progress_step_merged
    ProgressStage.PUBLISHED -> R.string.module_upload_progress_step_published
    ProgressStage.REJECTED -> R.string.module_upload_progress_step_rejected
}

/**
 * 解析 `GET /progress` 的应答体；**任何形状问题都只返回失败，不抛**。
 *
 * 传 null（读不出 body）也走失败：调用点有一堆（提交成功后的顺带、历史页、
 * 30 秒轮询），任何一个抛出去都是一次崩溃，而它要回答的只是「查得到吗」。
 */
internal fun parseProgressBody(body: String?): ProgressOutcome {
    val json = runCatching { JSONObject(body.orEmpty()) }.getOrNull()
        ?: return ProgressOutcome.Failed(UNAVAILABLE)
    if (!json.optBoolean("ok", false)) {
        val code = json.optString("code").trim()
        return ProgressOutcome.Failed(code.ifEmpty { UNAVAILABLE })
    }
    val array = json.optJSONArray("items")
    val items = ArrayList<ProgressItem>(array?.length() ?: 0)
    for (i in 0 until (array?.length() ?: 0)) {
        val row = array?.optJSONObject(i) ?: continue
        items.add(parseProgressItemObject(row) ?: continue)
    }
    return ProgressOutcome.Ok(items, degraded = json.optBoolean("degraded", false))
}

/**
 * 查「我投过的这些现在到哪一步了」（`GET /progress?token=`，与 `/mine` 同一套令牌）。
 *
 * 连不上、超时、坏 JSON、401 一律返回 [ProgressOutcome.Failed] —— **不抛异常**：
 * 调用点在提交成功之后与轮询里，抛出去就是把「查不到进度」变成一次崩溃。
 * 令牌只进 query（服务端就是这么定的），与 [ModuleContribution.fetchMine] 同一个形状。
 */
suspend fun fetchProgress(token: String): ProgressOutcome = withContext(Dispatchers.IO) {
    val tok = token.trim()
    if (tok.isEmpty()) return@withContext ProgressOutcome.Failed(UNAVAILABLE)
    val url = runCatching {
        "${ModuleContribution.BASE_URL.trimEnd('/')}/progress".toHttpUrlOrNull()
            ?.newBuilder()
            ?.addQueryParameter("token", tok)
            ?.build()
            ?.toString()
    }.getOrNull() ?: return@withContext ProgressOutcome.Failed(UNAVAILABLE)
    val call = runCatching { client().newCall(Request.Builder().url(url).get().build()) }.getOrNull()
        ?: return@withContext ProgressOutcome.Failed(UNAVAILABLE)
    try {
        withTimeout(PROGRESS_TIMEOUT_MS) { execute(call) }.use { response ->
            // 401 是「令牌失效/没带」：单独给码，别和「暂时查不到」混在一句里——
            // 轮询要靠它熄火，用户要靠它知道该去重新验证。
            if (response.code == 401) return@withContext ProgressOutcome.Failed(PROGRESS_SESSION_EXPIRED)
            if (!response.isSuccessful) return@withContext ProgressOutcome.Failed(UNAVAILABLE)
            val body = runCatching { response.body.string() }.getOrNull()
            parseProgressBody(body)
        }
    } catch (e: CancellationException) {
        // 只吞自己那次超时；调用方取消（弹层关了、作用域销毁）必须照常往外传。
        if (e is TimeoutCancellationException) ProgressOutcome.Failed(UNAVAILABLE) else throw e
    } catch (e: Throwable) {
        ProgressOutcome.Failed(UNAVAILABLE)
    }
}

/**
 * 查「我投过的这些现在到哪一步了」（静态优先版，Task H，计划 §14.2/§14.6）。
 *
 * 先用 `data/pub/progress.json`（全局快照）+ `ownership.json` 的 mine/subs 台账 +
 * 社区索引最新版本 + 本机 pending 记录，在本地过滤出**属于当前 uid** 的 `id:vc` 条目
 * （全局快照是公开投影，绝不能不加过滤直接展示）。任一静态快照不可用、uid 为空或过滤
 * 过程异常时，整体回落旧的 [fetchProgress]（带令牌打 Worker /progress，含完整 timeline）。
 *
 * [localPendingKeys] 是本机记下的待收录投稿 `id to versionCode`（ModuleUploadPrefs
 * readPendingSubmissions）：它们可能还没进台账/索引，需要补进过滤集合。
 *
 * 静态拼装的条目没有 timeline/reason/updatedAt（分别为 null/null/0）；终态磁盘缓存由
 * 调用方的 [mergeProgressWithCache] 保留，时间线在缓存命中时不丢。
 */
suspend fun fetchProgressStaticFirst(
    token: String,
    uid: String,
    localPendingKeys: List<Pair<String, Long>> = emptyList(),
): ProgressOutcome = withContext(Dispatchers.IO) {
    val tok = token.trim()
    val who = uid.trim()
    if (tok.isEmpty() || who.isEmpty()) return@withContext fetchProgress(tok)
    val static = try {
        val ledger = ModulePubData.loadUserLedger(who)
        val global = if (ledger != null) ModulePubData.loadProgress() else null
        val index = if (ledger != null && global != null) ModulePubData.loadIndex() else null
        if (ledger != null && global != null && index != null) {
            ModulePubData.selectMyProgress(global, ledger, localPendingKeys, index)
        } else {
            null
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        null
    }
    if (static != null) ProgressOutcome.Ok(static) else fetchProgress(tok)
}

/** 客户端可以被换掉（与 [ModuleContribution] 同一个来源），生产路径用应用里那一份。 */
private fun client(): OkHttpClient =
    runCatching { ksuApp.okhttpClient }.getOrElse { OkHttpClient() }

/**
 * 阻塞式执行，并把 OkHttp 自己的 socket 超时对齐到 [PROGRESS_TIMEOUT_MS]。
 *
 * 只靠外层 [withTimeout] 掐不住「连上了但服务端不回话」的请求：协程超时之后
 * socket 还会自己挂很久，占着线程。
 */
private fun execute(call: okhttp3.Call): Response {
    runCatching { call.timeout().timeout(PROGRESS_TIMEOUT_MS, TimeUnit.MILLISECONDS) }
    return call.execute()
}
