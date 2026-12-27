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

import com.sukisu.ultra.ui.util.module.COMMUNITY_STATIC_BASE_URL
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.LinkedHashMap
import java.util.concurrent.TimeUnit

/**
 * 社区站点 `data/pub/` 静态快照的统一拉取层（计划 §14.1 B1–B7、§14.2、§14.6 Task H）。
 *
 * 为什么要有它：投稿校验（[ModuleContribution.checkBatch]）、「我的模块」（/mine）、
 * 收录进度（/progress）、评论首屏（/comments）过去全部打 Cloudflare Worker，
 * 而这些数据里的绝大部分（社区索引、归属台账、投稿台账、进度、评论）已经由
 * modules-repo 的 GitHub Actions 定时导出成公开静态 JSON，放在
 * `https://cool-module.pages.dev/data/pub/`。App 优先读静态文件，只有以下情况才回落
 * Worker（[ModuleContribution.BASE_URL]）：
 *  - 静态文件拉不到 / 解析不了（网络、404、超时、超体积）；
 *  - 静态快照本身不足以回答（如 ownership 缺该 id 的归属、评论 truncated 且无游标）。
 *
 * ── 缓存 ─────────────────────────────────────────────────────────────────────
 *
 * 进程内 LRU：按完整 URL 缓存解析后的 [JSONObject]，TTL [CACHE_TTL_MS]（10 分钟，
 * 与 [ModuleRepoApi] 社区静态缓存同档），最多 [CACHE_MAX_ENTRIES] 条。**只缓存成功
 * 结果**：失败不写，下一次调用立刻重试，避免一次网络抖动把故障「缓存住」。
 *
 * ── 口径 ─────────────────────────────────────────────────────────────────────
 *
 * 本文件里的纯解析/判定函数（[classifyStatus]、[classifyChecks]、[assembleMine]、
 * [selectMyProgress] 以及各快照 parse 函数）必须与 Worker
 * （contrib/worker/src/index.ts 的 parseIndex / classifyStatus / handleMine /
 * handleProgress 与 pub-export.ts 的导出形状）逐字同口径；改动一边时必须同步另一边，
 * 并在 ModulePubDataTest 里保留样本对照。（/my-likes 的解析在 ModuleComments.parseMyLikes。）
 *
 * 本文件不做任何 UI、不弹提示：所有失败都以 null / 空结果表达，由调用方决定回落。
 */
object ModulePubData {

    /** 静态快照根地址（末尾带 `/`，拼接相对路径用）。 */
    const val PUB_BASE_URL = "$COMMUNITY_STATIC_BASE_URL/data/pub/"

    /** 社区索引的旧静态地址（data/pub/index.json 的同形回退，见 [loadIndex]）。 */
    const val LEGACY_INDEX_URL = "$COMMUNITY_STATIC_BASE_URL/data/index.json"

    private const val CACHE_TTL_MS = 10 * 60 * 1000L
    private const val CACHE_MAX_ENTRIES = 64

    /** 普通快照的读取超时；ownership 单文件上限 8MiB，弱网下给宽一点。 */
    private const val FETCH_TIMEOUT_MS = 8_000L

    // 各快照的响应体上限（peekBody 限量读取，超限按失败处理，避免异常大响应压内存）。
    private const val MAX_INDEX_BYTES = 16L * 1024 * 1024
    private const val MAX_OWNERSHIP_BYTES = 16L * 1024 * 1024
    private const val MAX_MINE_BYTES = 8L * 1024 * 1024
    private const val MAX_PROGRESS_BYTES = 8L * 1024 * 1024
    private const val MAX_COMMENTS_BYTES = 2L * 1024 * 1024

    /** 模块 id 形状：与 ModuleRepoApi / ModuleContribution.isValidId 的白名单一致。 */
    private val MODULE_ID_RE = Regex("^[A-Za-z0-9][A-Za-z0-9._-]{0,99}$")

    // ── 进程内 JSON LRU ────────────────────────────────────────────────────────

    private data class CachedJson(val value: JSONObject, val at: Long)

    private val cache = object : LinkedHashMap<String, CachedJson>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedJson>?): Boolean =
            size > CACHE_MAX_ENTRIES
    }

    /** 测试用：清空全部静态快照缓存。 */
    internal fun clearCacheForTest() {
        synchronized(cache) { cache.clear() }
    }

    /**
     * 拉一个静态 JSON（[pathOrUrl] 可以是 `ownership.json` 这样的 pub 相对路径，
     * 也可以是完整 http(s) URL）。成功返回解析后的对象并写 LRU；任何失败返回 null，
     * **不抛异常**（协程取消除外，必须照常往外传）。
     */
    suspend fun fetchJson(pathOrUrl: String, maxBytes: Long, timeoutMs: Long = FETCH_TIMEOUT_MS): JSONObject? =
        withContext(Dispatchers.IO) {
            val url = resolveUrl(pathOrUrl) ?: return@withContext null
            val now = System.currentTimeMillis()
            synchronized(cache) {
                cache[url]?.takeIf { now - it.at < CACHE_TTL_MS }?.let { return@withContext it.value }
            }
            val call = runCatching {
                client().newCall(Request.Builder().url(url).get().build())
            }.getOrNull() ?: return@withContext null
            try {
                withTimeout(timeoutMs) {
                    runCatching { call.timeout().timeout(timeoutMs, TimeUnit.MILLISECONDS) }
                    call.execute().use { response ->
                        if (!response.isSuccessful) return@use null
                        // peekBody 限量：超出 maxBytes 直接按失败，不把整段读进内存再截断。
                        val body = response.peekBody(maxBytes + 1).string()
                        if (body.length > maxBytes) return@use null
                        val json = runCatching { JSONObject(body) }.getOrNull() ?: return@use null
                        synchronized(cache) { cache[url] = CachedJson(json, System.currentTimeMillis()) }
                        json
                    }
                }
            } catch (e: CancellationException) {
                if (e is TimeoutCancellationException) null else throw e
            } catch (e: Throwable) {
                null
            } finally {
                runCatching { call.cancel() }
            }
        }

    /**
     * 把快照里出现的路径解析成可直接 GET 的完整 URL（纯函数，便于单测）。
     *
     * 两种绝对前缀都要兼容：
     *  - Worker 导出器（contrib/worker/src/pub-export.ts 的 `PUB_DIR='json/pub'`）写的是
     *    modules-repo 仓库前缀 `json/pub/...`；modules-site 的 sync-module-data.mjs 把文件
     *    原样同步到 Pages 的 `public/data/pub/...`，**不改 JSON 内容**，所以分片指针里的
     *    `shards[].path` 实际仍是 `json/pub/...`，这里映射到站点 `/data/pub/...`；
     *  - 任务契约/站点 URL 口径写作 `data/pub/...`，若未来导出器直接写站点前缀也必须能识别。
     * 相对路径（`ownership.json`、`comments/<id>.json`、`ownership/x.json`）拼 [PUB_BASE_URL]。
     */
    internal fun resolvePubUrl(
        pathOrUrl: String,
        siteBase: String = COMMUNITY_STATIC_BASE_URL,
        pubBase: String = PUB_BASE_URL,
    ): String? {
        val raw = pathOrUrl.trim()
        if (raw.isEmpty()) return null
        if (raw.startsWith("http://") || raw.startsWith("https://")) return raw
        val site = siteBase.trimEnd('/')
        val pub = pubBase.trimEnd('/') + "/"
        val noLeadingSlash = raw.removePrefix("/")
        return when {
            noLeadingSlash.startsWith("data/pub/") -> "$site/$noLeadingSlash"
            noLeadingSlash.startsWith("json/pub/") ->
                "$site/data/pub/${noLeadingSlash.removePrefix("json/pub/")}"
            raw.startsWith("/") -> "$site/$noLeadingSlash"
            else -> pub + noLeadingSlash
        }
    }

    private fun resolveUrl(pathOrUrl: String): String? = resolvePubUrl(pathOrUrl)

    private fun client(): okhttp3.OkHttpClient =
        runCatching { com.sukisu.ultra.ksuApp.okhttpClient }
            .getOrElse { okhttp3.OkHttpClient.Builder().connectTimeout(8, TimeUnit.SECONDS).build() }

    // ── 社区索引（index.json，与 GET /index.json 同形）────────────────────────

    /** 索引里一个版本的公开字段（mine 拼装只需要这几格）。 */
    data class PubVersion(
        val version: String,
        val versionCode: Long,
        val sha256: String,
        val time: Long,
        val prerelease: Boolean,
    )

    /** 索引里一个模块的公开字段。 */
    data class PubModule(
        val id: String,
        val name: String,
        val author: String,
        val versions: List<PubVersion>,
    )

    /**
     * 索引快照：
     * - [ids] 是 `id → 该 id 全部版本（含模块层 versionCode）的最大 versionCode`，
     *   与 Worker `parseIndex` 同口径，供本地 check 判定；
     * - [modules] 是 mine 拼装需要的版本明细。
     */
    data class PubIndex(
        val ids: Map<String, Long>,
        val modules: Map<String, PubModule>,
    )

    /**
     * 拉社区索引：优先 `data/pub/index.json`（Task F 起与 Worker /index.json 逐字同形），
     * 失败再回退既有 `data/index.json` 静态地址（RepoSourceRepository 也在用）。
     * 两个地址都不可用 / 形状不对时返回 null，调用方整批回落 Worker。
     */
    suspend fun loadIndex(): PubIndex? {
        fetchJson("index.json", MAX_INDEX_BYTES)?.let { parseIndex(it)?.let { index -> return index } }
        fetchJson(LEGACY_INDEX_URL, MAX_INDEX_BYTES)?.let { parseIndex(it)?.let { index -> return index } }
        return null
    }

    /** 纯解析：与 Worker parseIndex + parseIndexModuleInfo 同一份口径。 */
    fun parseIndex(json: JSONObject): PubIndex? {
        val arr = json.optJSONArray("modules") ?: return null
        val ids = LinkedHashMap<String, Long>()
        val modules = LinkedHashMap<String, PubModule>()
        for (i in 0 until arr.length()) {
            val row = arr.optJSONObject(i) ?: continue
            val id = row.optString("id", "").trim()
            if (id.isEmpty()) continue

            // parseIndex：versions[] 里有限的 versionCode 取最大，再与模块层 versionCode 取最大。
            var best: Double? = null
            val versions = ArrayList<PubVersion>()
            val versionsArr = row.optJSONArray("versions")
            if (versionsArr != null) {
                for (j in 0 until versionsArr.length()) {
                    val v = versionsArr.optJSONObject(j) ?: continue
                    val vc = finiteNumber(v, "versionCode") ?: continue
                    if (vc <= 0.0) continue
                    best = maxOf(best ?: vc, vc)
                    val version = v.optString("version", "").trim().ifEmpty { "v${vc.toLong()}" }
                    versions.add(
                        PubVersion(
                            version = version,
                            versionCode = vc.toLong(),
                            sha256 = v.optString("sha256", "").trim().lowercase(),
                            time = (finiteNumber(v, "time") ?: 0.0).toLong().coerceAtLeast(0L),
                            prerelease = v.optBoolean("prerelease", false),
                        )
                    )
                }
            }
            finiteNumber(row, "versionCode")?.let { top -> best = maxOf(best ?: top, top) }
            if (best != null) ids[id] = best.toLong()

            modules[id] = PubModule(
                id = id,
                name = row.optString("name", "").trim().ifEmpty { id },
                author = row.optString("author", "").trim(),
                versions = versions,
            )
        }
        return PubIndex(ids, modules)
    }

    /** 读一个可能是数字或数字字符串的有限数值；null / 非法 / 非有限返回 null。 */
    private fun finiteNumber(row: JSONObject, key: String): Double? {
        if (!row.has(key) || row.isNull(key)) return null
        val raw = row.opt(key) ?: return null
        val value = when (raw) {
            is Number -> raw.toDouble()
            is String -> raw.trim().toDoubleOrNull()
            else -> null
        } ?: return null
        return value.takeIf { it.isFinite() }
    }

    // ── ownership 台账（owners / mine / subs，含 8MiB 分片指针）──────────────

    /** 一个模块的归属记录（ownership.json 的 owners[id]）。 */
    data class OwnerRecord(
        val uid: String,
        val atMs: Long,
        /** 模块自带更新源；空串/null 表示没有（此时社区渠道谁都能发新版）。 */
        val updateJson: String?,
    )

    /** 一条投稿台账（ownership.json 的 subs[uid][]）。 */
    data class SubEntry(
        val id: String,
        val versionCode: Long,
        val pr: Int?,
        val atMs: Long?,
    )

    /** 某个 uid 的本人投影：mine 是已收录 id 名单，subs 是投稿台账。 */
    data class UserLedger(
        val mineIds: List<String>,
        val subs: List<SubEntry>,
    )

    /**
     * 批量加载若干 id 的 owner 记录。
     *
     * 返回 null 表示 ownership 快照整体不可用（指针/分片拉取或解析失败），调用方必须把
     * 「需要归属判定」的枚数回落 Worker；返回空 Map 表示快照可用但这些 id 都没有 owner
     * 记录（Worker 此时会走 git 历史对账，本地无法复刻，同样应回落 Worker，见
     * [classifyChecks] 的 needsWorker）。
     */
    suspend fun loadOwnerRecords(ids: Collection<String>): Map<String, OwnerRecord>? {
        val wanted = ids.map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        if (wanted.isEmpty()) return emptyMap()
        val pointer = fetchJson("ownership.json", MAX_OWNERSHIP_BYTES) ?: return null

        if (pointer.optBoolean("sharded", false) != true) {
            val owners = pointer.optJSONObject("owners") ?: return emptyMap()
            return filterOwners(owners, wanted)
        }

        val refs = pointer.optJSONArray("shards") ?: return null
        val out = LinkedHashMap<String, OwnerRecord>()
        for (i in 0 until refs.length()) {
            val ref = refs.optJSONObject(i) ?: continue
            if (ref.optString("kind") != "owners") continue
            val prefix = ref.optString("prefix")
            // 只拉与本次 id 首字符匹配的分片；首字符规则与 pub-export safePrefixChar 一致。
            if (wanted.none { safePrefixChar(it) == prefix }) continue
            val path = ref.optString("path")
            if (path.isEmpty()) return null
            val shard = fetchJson(path, MAX_OWNERSHIP_BYTES) ?: return null
            val body = shard.optJSONObject("owners") ?: continue
            out.putAll(filterOwners(body, wanted))
        }
        return out
    }

    private fun filterOwners(owners: JSONObject, wanted: Set<String>): Map<String, OwnerRecord> {
        val out = LinkedHashMap<String, OwnerRecord>()
        val keys = owners.keys()
        while (keys.hasNext()) {
            val id = keys.next()
            if (id !in wanted) continue
            val row = owners.optJSONObject(id) ?: continue
            val uid = row.optString("uid", "").trim()
            if (uid.isEmpty()) continue
            val updateJson = row.optString("updateJson", "").trim().takeIf { it.isNotEmpty() }
            out[id] = OwnerRecord(uid, row.optLong("at", 0L), updateJson)
        }
        return out
    }

    /**
     * 加载某个 uid 的 mine/subs 投影。优先 ownership.json（单文件直解或按 uid 首字符拉
     * 分片）；ownership 不可用时回退便利投影 mine.json（始终单文件）。两者都失败返回 null。
     */
    suspend fun loadUserLedger(uid: String): UserLedger? {
        val u = uid.trim()
        if (u.isEmpty()) return null

        val pointer = fetchJson("ownership.json", MAX_OWNERSHIP_BYTES)
        if (pointer != null) {
            val ledger = if (pointer.optBoolean("sharded", false) != true) {
                parseLedgerFromOwnership(pointer, u)
            } else {
                parseShardedLedger(pointer, u)
            }
            if (ledger != null) return ledger
            // 分片指针在、但所需分片拉取失败：继续尝试 mine.json 便利投影。
        }

        val mineJson = fetchJson("mine.json", MAX_MINE_BYTES) ?: return null
        return parseLedgerFromOwnership(mineJson, u)
    }

    /** 从单文件 ownership.json / mine.json 的 mine[uid]、subs[uid] 解析。 */
    private fun parseLedgerFromOwnership(json: JSONObject, uid: String): UserLedger? {
        val mineArr = json.optJSONObject("mine")?.optJSONArray(uid)
        val subsArr = json.optJSONObject("subs")?.optJSONArray(uid)
        // 两个族都缺失（不是空数组）说明文件形状不对，交给调用方回退。
        if (mineArr == null && subsArr == null) return null
        return UserLedger(parseStringIdList(mineArr), parseSubEntries(subsArr))
    }

    /** 分片模式：只拉 kind=mine/subs 且 prefix 匹配 uid 首字符的分片。 */
    private suspend fun parseShardedLedger(pointer: JSONObject, uid: String): UserLedger? {
        val refs = pointer.optJSONArray("shards") ?: return null
        val prefix = safePrefixChar(uid)
        val mineIds = LinkedHashSet<String>()
        val subs = ArrayList<SubEntry>()
        for (i in 0 until refs.length()) {
            val ref = refs.optJSONObject(i) ?: continue
            val kind = ref.optString("kind")
            if (kind != "mine" && kind != "subs") continue
            if (ref.optString("prefix") != prefix) continue
            val path = ref.optString("path")
            if (path.isEmpty()) return null
            val shard = fetchJson(path, MAX_OWNERSHIP_BYTES) ?: return null
            when (kind) {
                "mine" -> shard.optJSONObject("mine")?.optJSONArray(uid)?.let { mineIds.addAll(parseStringIdList(it)) }
                "subs" -> shard.optJSONObject("subs")?.optJSONArray(uid)?.let { subs.addAll(parseSubEntries(it)) }
            }
        }
        // 指针里没有该 prefix 的任何分片 = 该 uid 没有任何台账（合法空结果）；
        // 只有 refs 数组本身缺失/为空才视为指针损坏，交给 mine.json 兜底。
        if (refs.length() == 0) return null
        return UserLedger(mineIds.toList(), subs)
    }

    private fun parseStringIdList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        val out = ArrayList<String>(arr.length())
        for (i in 0 until arr.length()) {
            val id = arr.optString(i, "").trim()
            if (id.isNotEmpty()) out.add(id)
        }
        return out
    }

    private fun parseSubEntries(arr: JSONArray?): List<SubEntry> {
        if (arr == null) return emptyList()
        val out = ArrayList<SubEntry>(arr.length())
        for (i in 0 until arr.length()) {
            val row = arr.optJSONObject(i) ?: continue
            val id = row.optString("id", "").trim()
            if (id.isEmpty()) continue
            val vc = row.optLong("versionCode", 0L)
            if (vc <= 0L) continue
            val pr = if (row.has("pr") && !row.isNull("pr")) {
                row.optInt("pr", 0).takeIf { it > 0 }
            } else {
                null
            }
            val at = if (row.has("at") && !row.isNull("at")) row.optLong("at", 0L).takeIf { it > 0L } else null
            out.add(SubEntry(id, vc, pr, at))
        }
        return out
    }

    /**
     * 与 pub-export safePrefixChar 逐字同口径：只认 ASCII 字母数字，其余首字符（含中文等
     * Unicode 字母）一律归到 `_`；空串归 `0`。注意不能用 Kotlin 的 isLetterOrDigit()——
     * 它对中文返回 true，会和 Worker 的 `/^[A-Za-z0-9]$/` 分叉导致分片错拉。
     */
    internal fun safePrefixChar(key: String): String {
        val ch = key.firstOrNull() ?: return "0"
        val asciiAlnum = ch in 'a'..'z' || ch in 'A'..'Z' || ch in '0'..'9'
        return if (asciiAlnum) ch.toString() else "_"
    }

    // ── progress.json ──────────────────────────────────────────────────────────

    /** progress.json items["id:vc"] 的最小投影。 */
    data class PubProgressEntry(val stage: String, val pr: Int?)

    /** 拉全局进度表；失败返回 null（调用方回落 Worker /progress）。 */
    suspend fun loadProgress(): Map<String, PubProgressEntry>? {
        val json = fetchJson("progress.json", MAX_PROGRESS_BYTES) ?: return null
        val items = json.optJSONObject("items") ?: return emptyMap()
        val out = LinkedHashMap<String, PubProgressEntry>()
        val keys = items.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val row = items.optJSONObject(key) ?: continue
            val pr = if (row.has("pr") && !row.isNull("pr")) {
                row.optInt("pr", 0).takeIf { it > 0 }
            } else {
                null
            }
            out[key] = PubProgressEntry(row.optString("stage", "").trim(), pr)
        }
        return out
    }

    // ── comments/<id>.json ─────────────────────────────────────────────────────

    /**
     * 拉某模块的评论静态首屏（与匿名 GET /comments 同形，额外带 truncated）。
     * id 形状不合法直接 null（不发请求）；调用方据此回落 Worker。
     */
    suspend fun loadCommentsSnapshot(moduleId: String): JSONObject? {
        val id = moduleId.trim()
        if (!MODULE_ID_RE.matches(id)) return null
        return fetchJson("comments/$id.json", MAX_COMMENTS_BYTES)
    }

    /** 发/删评论后作废该模块的静态评论缓存（CDN 源站更新前避免内存层继续给旧 JSON）。 */
    fun invalidateComments(moduleId: String) {
        val id = moduleId.trim()
        if (id.isEmpty()) return
        val url = resolveUrl("comments/$id.json") ?: return
        synchronized(cache) { cache.remove(url) }
    }

    // ── 本地 check 判定（与 Worker classifyStatus / 归属闸同口径）──────────────

    /** 本地判定结果：[answers] 是可直接用的答案；[needsWorker] 是静态快照答不了、需回落 POST /check 的枚。 */
    data class LocalCheckResult(
        val answers: Map<String, CheckAnswer>,
        val needsWorker: List<Pair<String, Long>>,
    )

    /**
     * 与 Worker `classifyStatus` 逐字同口径的纯函数：
     * - ids 为 null（索引不可用）/ id 空 / vc 非法 → [CheckStatus.UNKNOWN]；
     * - 索引里没有这个 id → [CheckStatus.NEW]；
     * - 请求 vc 大于索引最大 vc → [CheckStatus.VERSION_UPDATE]；
     * - 否则 [CheckStatus.RECORDED]。
     */
    fun classifyStatus(id: String?, versionCode: Long?, ids: Map<String, Long>?): CheckStatus {
        if (ids == null || id.isNullOrEmpty() || versionCode == null) return CheckStatus.UNKNOWN
        val recordedMax = ids[id] ?: return CheckStatus.NEW
        return if (versionCode > recordedMax) CheckStatus.VERSION_UPDATE else CheckStatus.RECORDED
    }

    /**
     * 用静态索引 + ownership 快照对一批 (id, versionCode) 做本地判定。
     *
     * 归属三态严格对齐 Worker POST /check：
     * - 非 version_update、或 uid 形状不合法：eligibility = UNKNOWN（这一问没有对象）；
     * - owner 快照不可用（[owners] == null）：所有 version_update+uid 枚列入 [LocalCheckResult.needsWorker]，
     *   答案先给 status 确定但 eligibility=UNKNOWN 的暂定态；
     * - owner 记录缺失：Worker 还会做 git 历史对账，本地无法复刻，同样列入 needsWorker；
     * - owner 存在且 uid 相同，或该模块没有 updateJson：MINE（Worker 此时也直接放行）；
     * - owner 是别人且带 updateJson：Worker 还有一次「台账陈旧自愈」的 git 对账可能改判，
     *   本地不赌，列入 needsWorker；暂定 UNKNOWN，绝不本地伪造 NOT_MINE 拦截。
     */
    fun classifyChecks(
        requested: List<Pair<String, Long>>,
        uid: String,
        index: PubIndex,
        owners: Map<String, OwnerRecord>?,
    ): LocalCheckResult {
        val who = uid.trim()
        val uidValid = who.isNotEmpty() && ModuleContribution.isValidUid(who)
        val answers = LinkedHashMap<String, CheckAnswer>()
        val needsWorker = LinkedHashMap<String, Long>()

        for ((rawId, versionCode) in requested) {
            val id = rawId.trim()
            if (id.isEmpty()) continue
            val status = classifyStatus(id, versionCode, index.ids)
            if (status != CheckStatus.VERSION_UPDATE || !uidValid) {
                answers[id] = CheckAnswer(status)
                continue
            }

            val owner = owners?.get(id)
            if (owners == null || owner == null) {
                // 归属快照整体不可用，或该 id 没有 owner 记录（Worker 可能 git 对账成功）。
                answers[id] = CheckAnswer(status, UpdateEligibility.UNKNOWN)
                needsWorker.putIfAbsent(id, versionCode)
                continue
            }

            when {
                owner.uid == who ->
                    answers[id] = CheckAnswer(status, UpdateEligibility.MINE)

                owner.updateJson.isNullOrBlank() ->
                    // 没有更新源：社区索引是唯一渠道，谁都能发新版（与 Worker `!who.updateJson` 同判据）。
                    answers[id] = CheckAnswer(status, UpdateEligibility.MINE)

                else -> {
                    // 别人的模块且自带 updateJson：Worker 可能因 git 历史自愈改判，回落权威判定。
                    answers[id] = CheckAnswer(status, UpdateEligibility.UNKNOWN)
                    needsWorker.putIfAbsent(id, versionCode)
                }
            }
        }
        return LocalCheckResult(answers, needsWorker.map { it.key to it.value })
    }

    /**
     * 拉快照并做本地判定的挂起入口。索引不可用返回 null（调用方整批回落旧 POST /check）；
     * 索引可用时返回 [LocalCheckResult]（其中可能含 needsWorker，调用方只对这些枚补 Worker）。
     */
    suspend fun evaluateChecks(
        requested: List<Pair<String, Long>>,
        uid: String,
    ): LocalCheckResult? {
        if (requested.isEmpty()) return LocalCheckResult(emptyMap(), emptyList())
        val index = loadIndex() ?: return null
        val who = uid.trim()
        val mayNeedOwners = who.isNotEmpty() && ModuleContribution.isValidUid(who) &&
            requested.any { (id, vc) -> classifyStatus(id.trim(), vc, index.ids) == CheckStatus.VERSION_UPDATE }
        val owners: Map<String, OwnerRecord>? = if (mayNeedOwners) {
            val updateIds = requested.mapNotNull { (rawId, vc) ->
                val id = rawId.trim()
                if (classifyStatus(id, vc, index.ids) == CheckStatus.VERSION_UPDATE) id else null
            }.distinct()
            loadOwnerRecords(updateIds)
        } else {
            emptyMap()
        }
        return classifyChecks(requested, who, index, owners)
    }

    // ── 「我的模块」本地拼装（对齐 Worker handleMine）────────────────────────

    /**
     * 用索引 + mine 台账拼装「我的模块」。索引或台账不可用返回 null（调用方回落 GET /mine）；
     * 台账为空返回空表（合法：一个都没投过）。
     */
    suspend fun assembleMineForUid(uid: String): List<MineModule>? {
        val who = uid.trim()
        if (who.isEmpty()) return null
        val index = loadIndex() ?: return null
        val ledger = loadUserLedger(who) ?: return null
        return assembleMine(index, ledger.mineIds)
    }

    /**
     * 纯拼装：稳定版优先（全是预发布才用预发布），取 versionCode 最大的一版；
     * 跳过索引里没有 / 没有任何版本的 id（还在 pending，不属于已收录名单）；
     * 按版本 time 降序、再按 versionCode 降序。字段与 App 的 [MineModule] 同形
     * （App 模型不含 versions/source/repoUrl/pr，故不解析这些格）。
     */
    fun assembleMine(index: PubIndex, mineIds: List<String>): List<MineModule> {
        val out = ArrayList<MineModule>()
        for (id in mineIds) {
            val module = index.modules[id] ?: continue
            if (module.versions.isEmpty()) continue
            val stable = module.versions.filter { !it.prerelease }
            val pool = stable.ifEmpty { module.versions }
            val latest = pool.maxByOrNull { it.versionCode } ?: continue
            out.add(
                MineModule(
                    id = module.id,
                    name = module.name,
                    author = module.author,
                    version = latest.version,
                    versionCode = latest.versionCode,
                    sha256 = latest.sha256,
                    time = latest.time,
                )
            )
        }
        out.sortWith(compareByDescending<MineModule> { it.time }.thenByDescending { it.versionCode })
        return out
    }

    // ── 进度本地过滤与拼装（对齐 Worker handleProgress 的本人过滤）────────────

    /**
     * 从全局 progress.json 里过滤出「我的」投稿并拼成 [ProgressItem]。
     *
     * 过滤集合（三类来源并集，全部以 `id:versionCode` 为键）：
     *  1. ownership.subs[uid] 投稿台账（**同一 id 只保留最近一条**，见下）；
     *  2. ownership.mine[uid] 每个 id 在索引里的最新 versionCode（与 Worker 补 published 键同源）；
     *  3. 本机 pending 记录（刚提交、台账/索引可能还没导出）。
     *
     * 必须与 Worker `handleProgress`（index.ts 约 :8908-8917）同口径：
     *  - Worker 先把 subs 按 id 归约成 `latest`（`at` 最大，同 at 保留后出现者），再与 mine ids
     *    取并集，**每个 id 只回答一行**。ownership 导出的 subs 是只增不减的全量历史台账
     *    （同一 id 多版都会在），若全量铺出会让进度弹层/缓存出现 Worker 永不返回的历史版本行，
     *    所以这里同样按 id 归约：at 最大者胜，at 相同取 versionCode 更大者（导出按
     *    id/vc/pr 排序，结果确定）。
     *  - 同一 id 同时来自 mine 与 subs 时只出一行：版本号取 subs 最新 vc / 本机 pending vc /
     *    索引最新 vc 的最大值（正常投稿 vc 单调，台账 vc 恒不小于当时索引最新；取 max 还能兜住
     *    台账导出滞后于索引的边界），避免「已收录旧版 + 审核中新版本」重复两行。
     *  - 索引版本清单里**精确存在**该 vc 时，stage 直接定 PUBLISHED（Worker 的 published 短路
     *    优先于 PR 事实，即使 progress.json 导出滞后也以索引为准）；否则全局 items 有键就用
     *    快照 stage + pr；再缺失则合成 SUBMITTED（静态导出滞后，Worker 此刻会实时查 PR，
     *    本地不伪造 pr/时间线）。
     *
     * 静态快照没有 timeline / reason / updatedAt，这些字段置 null/0；终态磁盘缓存会在
     * VM 的 mergeProgressWithCache 里保留旧的完整值。输出按 id 升序，对齐 Worker
     * 「updatedAt 相同时 id 升序」的 tie-break（静态 updatedAt 全为 0）。
     */
    fun selectMyProgress(
        global: Map<String, PubProgressEntry>,
        ledger: UserLedger,
        localPending: List<Pair<String, Long>>,
        index: PubIndex,
    ): List<ProgressItem> {
        // 1) subs 按 id 归约到最近一条（对齐 Worker latest Map：at 最大；同 at 取 vc 大）。
        val latestSub = LinkedHashMap<String, SubEntry>()
        for (entry in ledger.subs) {
            val id = entry.id.trim()
            if (id.isEmpty()) continue
            val cur = latestSub[id]
            val entryAt = entry.atMs ?: 0L
            val curAt = cur?.atMs ?: 0L
            if (cur == null || entryAt > curAt ||
                (entryAt == curAt && entry.versionCode > cur.versionCode)
            ) {
                latestSub[id] = entry
            }
        }

        // 2) 本机 pending 按 id 取最大 vc（设备刚提交、台账/导出可能还没有）。
        val latestLocal = LinkedHashMap<String, Long>()
        for ((rawId, vc) in localPending) {
            val id = rawId.trim()
            if (id.isEmpty() || vc <= 0L) continue
            val cur = latestLocal[id]
            if (cur == null || vc > cur) latestLocal[id] = vc
        }

        // 3) 候选 id 并集：mine ∪ subs ∪ local；每个 id 最终只产出一行。
        val ids = LinkedHashSet<String>()
        ledger.mineIds.forEach { id -> id.trim().takeIf { it.isNotEmpty() }?.let(ids::add) }
        latestSub.keys.forEach(ids::add)
        latestLocal.keys.forEach(ids::add)

        val out = ArrayList<ProgressItem>(ids.size)
        for (id in ids) {
            val sub = latestSub[id]
            val localVc = latestLocal[id]
            val indexLatestVc = index.ids[id] ?: 0L
            val vc = maxOf(sub?.versionCode ?: 0L, localVc ?: 0L, indexLatestVc)
            // mine 有 id 但索引无版本、也没有任何台账/pending（Worker 会回一条 vc=0 的 pending
            // 幽灵行）：没有可定位的版本键，/mine 列表同样会跳过它，这里不造 id@0 行。
            if (vc <= 0L) continue

            val key = progressPubKey(id, vc)
            val entry = global[key]
            val indexHasVersion = index.modules[id]?.versions?.any { it.versionCode == vc } == true
            // PR 链接只在「全局条目带 pr」或「台账那条恰好就是当前 vc」时使用，避免把旧版本
            // 台账里的 PR 号挂到更新的已收录版本上。
            val pr = entry?.pr ?: sub?.takeIf { it.versionCode == vc }?.pr
            val stage = when {
                indexHasVersion -> ProgressStage.PUBLISHED
                entry != null -> progressStageOf(entry.stage)
                else -> ProgressStage.SUBMITTED
            }
            out.add(
                ProgressItem(
                    id = id,
                    versionCode = vc,
                    stage = stage,
                    prUrl = pr?.let { ModuleContribution.repoPullRequestUrl(it) },
                    reason = null,
                    updatedAt = 0L,
                )
            )
        }
        out.sortBy { it.id }
        return out
    }

    /** 静态 progress.json 的键格式（冒号），区别于 App 缓存键 `id@vc`（progressKey）。 */
    fun progressPubKey(id: String, versionCode: Long): String = "$id:$versionCode"
}
