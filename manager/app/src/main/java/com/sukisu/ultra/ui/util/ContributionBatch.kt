package com.sukisu.ultra.ui.util

import com.sukisu.ultra.R
import com.sukisu.ultra.data.backup.sha256Hex
import com.sukisu.ultra.data.model.AuthorLinks
import com.sukisu.ultra.data.model.GitHubRepoAddress
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale

/**
 * 批量投稿的纯数据与纯规则。
 *
 * 与 [ModuleContribution] 分开：那一份是网络层（会碰 OkHttp、协程、超时），
 * 这一份只做字符串/集合/上限判定，JVM 单测可以直接跑。三处实现里 App 这一份是
 * 第三份口令算法（Worker `proof.ts`、网页 `proof.js`、这里），所以
 * [proofPrefixV2] 必须由黄金值单测钉住，不能只靠注释。
 */
data class BatchLimits(
    val maxModules: Int,
    val maxBytes: Long,
    val maxTotalBytes: Long,
) {
    /**
     * 三个上限必须都是正数。
     *
     * 0 或负数不是「不限」，而是「这一项没读到」：放行等于把大小闸整个拆掉，
     * 与拿不到上限同一条处理——先不放行。
     */
    val usable: Boolean
        get() = maxModules > 0 && maxBytes > 0 && maxTotalBytes > 0
}

/** 口令集合里的一枚：模块 id 与整包 sha256（64 位小写十六进制）。 */
data class ProofItem(val id: String, val zipSha: String)

/** 一枚待上传的包：文件、包内 module.prop、整包哈希、这一枚的出处。 */
data class BatchZip(
    val file: File,
    val meta: ModulePropInfo,
    val sha256: String,
    val source: String,
    /**
     * 作者公开的源码仓库，归一化后提交；空表示这一枚没填。
     *
     * 与 [source] 是「二选一」：两个都空、且 [boundRepo] 为 false 时本地就拦下，
     * 不用等服务端 400。
     */
    val repoUrl: String = "",
    /**
     * 作者本人主页，归一化后提交；空表示没填，服务端会沿用索引里的旧值。
     *
     * 与 [repoUrl] 不同，这两个字段**不**参与「来源二选一」：作者主页只是附加信息，
     * 少填一条不影响这次投稿能不能发。
     */
    val authorCoolapkUrl: String = "",
    val authorGithubUrl: String = "",
    /**
     * 索引里这个模块已经绑过仓库（用户留空将沿用服务端记着的那一个）。
     *
     * 只影响本地判据与 manifest 的键：留空时不写 `repoUrl`，服务端看到「没填且有
     * 归属」就会继承；这里传 true 只是让本地别把「留空」误判成「没有来源」。
     */
    val boundRepo: Boolean = false,
    /**
     * 上传时给服务端看的文件名，形如 `{id}-{versionCode}.zip`。
     *
     * 不能直接用 [file] 的名字：staging 里那份是 `File.createTempFile("upload-", ".zip")`
     * 生成的随机名，服务端如果按 part 文件名给资产命名，索引里就会出现一串 `upload-1234.zip`。
     * 留空时退回 id-versionCode（单测与旧调用点不必都改）。
     */
    val fileName: String = "",
)

/** 成功应答里的逐枚回显。 */
data class SubmittedModule(
    val id: String,
    val versionCode: Long,
    val sha256: String,
    val assetName: String,
)

/**
 * 批量提交里的逐枚结果。
 *
 * 一批 N 枚在一次 multipart 请求里发出；服务端应答按枚回显时，每枚单独落一条记录：
 * [success] 为真即收录成功；为假时 [reason] 是已经分类映射好的本地化文案（资源键 + 参数），
 * 界面直接渲染，不再直出服务端英文原文。
 *
 * [name] 是包内 `module.prop` 的名字；服务端没回显时兜底用 [id]，保证明细里每一行都有
 * 一个能认得出来的标识。
 */
data class BatchItemResult(
    val id: String,
    val name: String,
    val versionCode: Long,
    val success: Boolean,
    val reason: ContributionText = ContributionText.empty,
)

/**
 * 服务端在这一次提交里签发的那一张令牌（只有服务端知道的两个值）。
 *
 * 昵称、头像、UID 不在这里 —— 应答里没有它们，App 用的是自己刚刚核实过的那一份
 * （见 [UploadSession.renewed]）。把「服务端给的」与「本地已有的」分开，是为了让
 * 这一层不依赖任何界面状态。
 */
data class SessionGrant(
    val token: String,
    val expiresAt: Long,
    /**
     * 签发时的等级（服务端可选回抄；旧版应答没有就落 -1）。
     * 0..1 = 评论级令牌（mode=comment 签发的，够点赞评论、不够投稿）；
     * ≥2 = 可投稿；-1 = 未知（旧盘/旧服务端），一切按旧逻辑走。
     */
    val level: Int = -1,
)

/**
 * 长期会话令牌：**一次改签名，九十天免改**。
 *
 * 服务端只在「这一次真的过了一遍签名核对」之后才签发它（走令牌来的提交不重签，
 * 否则一张令牌可以无限自我续期）。令牌本身是一个 64 位小写十六进制串，
 * 服务端 KV 里只存它的 sha256，所以泄了 KV 也拿不到能用的令牌。
 *
 * [uid] 是签发时核实过的酷安 UID。[expiresAt] 是**服务端的**到期时刻（毫秒），
 * 本地只拿来显示「还有多久」并提前判定失效；真正作数的是服务端那一份 ——
 * 本地改这个数不会延长任何东西。
 */
data class UploadSession(
    val token: String,
    val uid: String,
    val nickname: String,
    val avatar: String,
    val expiresAt: Long,
    /**
     * 这份令牌的等级：0..1 = 评论级（mode=comment 签发的，够点赞评论、不够投稿）；
     * ≥2 = 可投稿；-1 = 未知（旧盘/旧服务端没回抄），按「可投稿」的旧逻辑走 ——
     * 宁可让投稿被服务端拒，也不把一个可能只是等级低的用户挡在评论区外面。
     */
    val level: Int = -1,
) {
    /** 形状与服务端 `SESSION_TOKEN_RE`（`/^[0-9a-f]{64}$/`）同一条。 */
    val wellFormed: Boolean
        get() = SESSION_TOKEN_RE.matches(token) && uid.isNotEmpty() && expiresAt > 0L

    /**
     * 这一份令牌此刻还算不算数。
     *
     * 留 60 秒余量：界面在到期前一秒还显示「已验证」、提交时服务端却说失效，
     * 那种错位比提前一分钟让用户重新验证更糟。
     */
    fun validAt(now: Long): Boolean = wellFormed && expiresAt - VALIDITY_SKEW_MS > now

    /**
     * 服务端续签了一张：换上新的 token 与到期时刻，身份沿用本地这份。
     *
     * 续签只可能发生在「这次真过了一遍签名核对」之后，所以身份（uid/昵称/头像）
     * 用的就是这一趟刚核实到的那一份 —— 不取应答里的（应答里本来也没有）。
     */
    fun renewed(grant: SessionGrant): UploadSession = copy(
        token = grant.token,
        expiresAt = grant.expiresAt,
        // 服务端这次带了等级就照它更新（升级/降级都可能）；没带（-1）沿用本地这份的。
        level = grant.level.takeIf { it >= 0 } ?: level,
    )

    private companion object {
        /**
         * 令牌形状只留一份实现：[com.sukisu.ultra.ui.util.ModuleContribution.SESSION_TOKEN_RE]。
         *
         * 这里曾经抄了第二条 `Regex("^[0-9a-f]{64}$")`。两条一模一样的正则不会立刻出错，
         * 但它们的**用途**不同（这条判本地这份能不能用，那条判发不发给服务端），
         * 服务端改形状时只改一处就会造出「本地认为合法、网络层认为该丢弃」的静默错位：
         * 界面上写着「已验证」，请求里却没带令牌，用户拿到一次莫名的 403。
         */
        val SESSION_TOKEN_RE = ModuleContribution.SESSION_TOKEN_RE

        /** 到期前的余量：宁可早一分钟失效，也不要「界面说有效、服务端说没有」。 */
        const val VALIDITY_SKEW_MS = 60_000L
    }
}

/**
 * 批量提交结果。
 *
 * [message] 在成功时留空：成功文案由界面按 locale 取，不在这里写死中文；
 * 失败时由 [ContributionBatch.errorCopy] 给一个资源键 + 参数，界面渲染成一句人话。
 */
data class BatchSubmitResult(
    val ok: Boolean,
    val prUrl: String?,
    val modules: List<SubmittedModule>,
    val message: ContributionText = ContributionText.empty,
    val code: String? = null,
    /**
     * 逐枚结果：成功/失败与失败原因，按发出顺序排列。
     *
     * 老调用方只看 [modules]（成功清单）；明细展示一律以这份为准。空列表表示服务端
     * 应答里没有可解析的逐枚回显（脏应答 / 旧协议），界面退回整批一句话。
     */
    val items: List<BatchItemResult> = emptyList(),
    /**
     * 服务端在这一次真的过了一遍签名核对之后签发的长期令牌。
     *
     * 三态，不要合并：
     * - `null`：没签（走令牌来的这一笔不重签 / 服务端没配 KV）——**保持手里那张不变**；
     * - 非 null 且形状合法：换上新的一张；
     * - 非 null 但形状不合法：服务端回了脏数据，当作没签（同上，别把好令牌顶掉）。
     */
    val session: SessionGrant? = null,
)

object ContributionBatch {

    private val SHA256_RE = Regex("^[0-9a-f]{64}$")
    private const val PREFIX_LEN = 12

    /**
     * 规范串：按 id 升序（同 id 再按 zipSha 升序）逐枚写 `id:zipSha`，用 `,` 连接。
     *
     * 与 Worker `canonicalProofSet` / 网页 `canonicalProofSet` 逐字同算法。
     * 三条拒绝（空集、非 64 位小写十六进制、同 id 重复）都是客户端可控的边界输入；
     * 放过去只会把形状问题推到「口令对不上」那一格。
     */
    fun canonicalProofSet(items: List<ProofItem>): String {
        require(items.isNotEmpty()) { "proof set must not be empty" }
        for (item in items) {
            require(item.id.isNotEmpty()) { "proof item id must not be empty" }
            require(SHA256_RE.matches(item.zipSha)) {
                "zip sha256 is not 64 lowercase hex chars: ${item.id}"
            }
        }
        val duplicate = items.map { it.id }.groupBy { it }.firstNotNullOfOrNull { (id, copies) ->
            id.takeIf { copies.size > 1 }
        }
        require(duplicate == null) { "duplicate module id in proof set: $duplicate" }
        val sorted = items.sortedWith(compareBy<ProofItem> { it.id }.thenBy { it.zipSha })
        return sorted.joinToString(",") { "${it.id}:${it.zipSha}" }
    }

    /** v2 前缀 = `sha256("sukisu-proof-v2:" + 规范串)` 的前 12 位小写十六进制。 */
    fun proofPrefixV2(items: List<ProofItem>): String =
        "sukisu-proof-v2:${canonicalProofSet(items)}"
            .toByteArray(Charsets.UTF_8)
            .sha256Hex()
            .take(PREFIX_LEN)

    /** 整串口令 = 12 位前缀 + `-` + 6 位 nonce，恒 19 字符。 */
    fun proofTextV2(items: List<ProofItem>, nonce: String): String =
        "${proofPrefixV2(items)}-$nonce"

    /**
     * manifest 文本。`version` 恒为 `batch-v1`；共享字段（uploader / coolapkUid /
     * pledge / nonce / 令牌）留在 multipart 顶层，不进这里。
     *
     * 字段顺序按契约写，便于人读；服务端解析 JSON，不依赖键序。
     */
    fun buildManifestJson(modules: List<BatchZip>): String {
        val arr = JSONArray()
        for (module in modules) {
            val entry = JSONObject()
                .put("id", module.meta.id)
                .put("sha256", module.sha256.trim().lowercase(Locale.ROOT))
                .put("name", module.meta.name)
                .put("version", module.meta.version)
                .put("versionCode", module.meta.versionCode)
                .put("author", module.meta.author)
                .put("description", module.meta.description)
            // 空值省略键、不写 null：契约（§1）明确要求，服务端按「键在不在」判断，
            // 一个空串会被当成「作者填了、但填错了」。
            module.source.trim().takeIf { it.isNotEmpty() }?.let { entry.put("source", it) }
            GitHubRepoAddress.normalize(module.repoUrl)?.let { entry.put("repoUrl", it) }
            AuthorLinks.normalizeCoolapk(module.authorCoolapkUrl)?.let {
                entry.put("authorCoolapkUrl", it)
            }
            AuthorLinks.normalizeGithub(module.authorGithubUrl)?.let {
                entry.put("authorGithubUrl", it)
            }
            arr.put(entry)
        }
        return JSONObject()
            .put("version", "batch-v1")
            .put("modules", arr)
            .toString()
    }

    /**
     * 本地四闸 + 形状检查。返回 null 表示放行，否则是一条可直接渲染的文案。
     *
     * 大小口径只信服务端自报的 [BatchLimits]：拿不到上限（`limits == null` 或三档有
     * 非正数）时**不做大小预判拒绝**——本地不再用猜出来的 8 / 8 MiB 把用户拦下，
     * 大小是否超限交给服务端校验，服务端随后回超限错误时再由 [errorCopy] 翻成本地化文案。
     * 本地只保留「明显异常」的兜底：文件不存在、0 字节、扩展名不是 zip，以及 module.prop
     * 自身的形状 / 必填字段 / 链接形状 / 重复 id 这些不依赖大小口径的判据。
     */
    fun localRejection(modules: List<BatchZip>, limits: BatchLimits?): ContributionText? {
        if (modules.isEmpty()) return text(R.string.module_upload_empty_batch)
        // 0 不是「不限」：三个上限里任何一个没读到，大小闸就等于被拆掉，必须先拦住。
        val safeLimits = limits?.takeIf { it.usable }
            ?: return text(R.string.module_upload_limit_unknown)
        if (modules.size > safeLimits.maxModules) {
            return text(R.string.module_upload_limit_too_many, safeLimits.maxModules)
        }
        val seen = mutableSetOf<String>()
        for (module in modules) {
            if (!module.file.isFile) {
                return text(R.string.module_upload_zip_missing_named, module.file.name)
            }
            if (module.file.length() <= 0L) {
                return text(R.string.module_upload_zip_empty, module.file.name)
            }
            if (!looksLikeZip(module.file.name)) {
                return text(R.string.module_upload_not_a_zip, module.file.name)
            }
            if (module.meta.id.isBlank()) return text(R.string.module_upload_id_unreadable)
            // 形状与必填字段先于网络闸：这些是包自己 module.prop 的问题，
            // 用户能做的是换一份作者原包，而不是等服务端 400 再回头猜哪一项坏了。
            //
            // 必填清单与网页端、服务端对齐：只有 id / name / version / versionCode 与
            // 「来源或源码仓库」是硬的；author 与 description 可选（服务端缺了会回落包内值），
            // 这里再拦一次就成了「网页能传、App 传不了」的那种两端不一致。
            if (!ModuleContribution.isValidId(module.meta.id)) {
                return text(R.string.mo_up_reject_id_invalid, module.meta.id)
            }
            if (module.meta.name.isBlank()) {
                return text(R.string.mo_up_reject_name_missing, module.meta.id)
            }
            if (module.meta.version.isBlank()) {
                return text(R.string.mo_up_reject_version_missing, module.meta.id)
            }
            if (module.meta.versionCode <= 0L) {
                return text(R.string.mo_up_reject_version_code_invalid, module.meta.id)
            }
            if (!SHA256_RE.matches(module.sha256.trim().lowercase(Locale.ROOT))) {
                return text(R.string.module_upload_sha_pending)
            }
            if (module.source.isBlank() && module.repoUrl.isBlank() && !module.boundRepo) {
                return text(R.string.module_upload_origin_required)
            }
            if (module.repoUrl.isNotBlank() && GitHubRepoAddress.normalize(module.repoUrl) == null) {
                return text(R.string.module_upload_repo_invalid)
            }
            if (module.authorCoolapkUrl.isNotBlank() &&
                AuthorLinks.normalizeCoolapk(module.authorCoolapkUrl) == null
            ) {
                return text(R.string.module_upload_author_coolapk_invalid)
            }
            if (module.authorGithubUrl.isNotBlank() &&
                AuthorLinks.normalizeGithub(module.authorGithubUrl) == null
            ) {
                return text(R.string.module_upload_author_github_invalid)
            }
            if (!seen.add(module.meta.id)) {
                return text(R.string.module_upload_duplicate_id, module.meta.id)
            }
            // 单包大小闸：只有拿得到上限才判；未知口径下放行到服务端。
            if (safeLimits != null && module.file.length() > safeLimits.maxBytes) {
                return text(R.string.module_upload_zip_too_large, sizeHint(safeLimits.maxBytes))
            }
        }
        // 整批总量闸：同样只在拿得到上限时判。
        if (safeLimits != null) {
            val total = modules.sumOf { it.file.length() }
            if (total > safeLimits.maxTotalBytes) {
                return text(R.string.module_upload_batch_too_large, sizeHint(safeLimits.maxTotalBytes))
            }
        }
        return null
    }

    /**
     * 轻量 zip 兜底：扩展名小写后以 `.zip` 结尾。
     *
     * 不做 PK 魔数校验：本地暂存 / 挑选出来的包可能被裁剪过尾部，魔数反误报；真正的
     * 归档有效性由服务端在收到字节后判。这里只挡「明显不是压缩包」的扩展名。
     */
    private fun looksLikeZip(fileName: String): Boolean =
        fileName.lowercase(Locale.ROOT).endsWith(".zip")

    /**
     * 服务端失败码 → 一句人话。判据只用 [status] 与 [code]；[serverError] 只在
     * 403/400 没有稳定码时兜底显示。**不 grep 服务端中文文案做分支**。
     *
     * [limits] 用来把「上限是多少」写进话术（§1.3 的 `%1$s` / `%1$d`）；拿不到时
     * 只说「超过上限」，不编一个数字。
     */
    fun errorCopy(
        status: Int,
        code: String?,
        serverError: String?,
        limits: BatchLimits? = null,
    ): ContributionText? {
        val server = serverError?.takeIf { it.isNotBlank() }
        return when (code) {
            "zip_too_large" -> text(R.string.module_upload_zip_too_large, sizeHint(limits?.maxBytes))
            "batch_too_large" ->
                text(R.string.module_upload_batch_too_large, sizeHint(limits?.maxTotalBytes))

            "too_many_modules" -> {
                val max = limits?.maxModules?.takeIf { it > 0 }
                if (max != null) {
                    text(R.string.module_upload_limit_too_many, max)
                } else {
                    text(R.string.module_upload_limit_too_many_generic)
                }
            }

            "manifest_invalid" -> text(R.string.module_upload_manifest_invalid)
            "manifest_late" -> text(R.string.module_upload_manifest_late)
            "batch_incomplete" -> text(R.string.module_upload_batch_incomplete)
            "sha_mismatch" -> text(R.string.module_upload_sha_mismatch)
            "proof_used" -> text(R.string.module_upload_proof_rotated)

            // 归属拒绝：`not_owner` 是 Worker 在「这一版更新权在别人手里」时回的唯一码。
            // 单独立一支，是因为 403 的通用兜底句是「请核对签名 / 等级后重试」——
            // 对这条拒绝来说那句是**误导**：签名和等级都没问题，换谁去重试都不会通过，
            // 只有原作者能发。服务端给了原话就用原话（它会指出是哪个 id），没给才说这句。
            "not_owner" -> server?.let { rawText(it) }
                ?: text(R.string.module_upload_not_owner)

            // 作者主页三条：形状不对的两条本地已经拦过，走到这里说明是服务端按同一规则
            // 又判了一次（客户端版本旧、或批量里另一枚）；能走到 author_locked 说明这次
            // 请求想把已收录模块的作者链接改掉，而那只能由台账里的归属人做。
            "bad_author_coolapk_url" -> server?.let { rawText(it) }
                ?: text(R.string.module_upload_author_coolapk_invalid)

            "bad_author_github_url" -> server?.let { rawText(it) }
                ?: text(R.string.module_upload_author_github_invalid)

            "author_locked" -> server?.let { rawText(it) }
                ?: text(R.string.module_upload_author_locked)

            // 下面两条同为 403，但语义是「我们这边查不了」，服务端文案里已经明写
            // 「与你的包无关」。落到通用 403 兜底会被冠上「服务端拒绝了这次上传」，
            // 等于把我们的故障说成用户的错 —— 原话照搬，只在没原话时补一句真话。
            "index_unavailable" -> server?.let { rawText(it) }
                ?: text(R.string.module_upload_index_unavailable)

            "owner_unknown" -> server?.let { rawText(it) }
                ?: text(R.string.module_upload_owner_unknown)

            else -> when {
                status == 429 -> text(R.string.module_upload_rate_limited)
                status >= 500 -> text(R.string.module_upload_server_error_retry)
                status == 403 -> server?.let { text(R.string.module_upload_rejected_reason, it) }
                    ?: text(R.string.module_upload_rejected_check_identity)
                status == 413 -> text(R.string.module_upload_rejected_too_big)
                status == 400 -> server?.let { rawText(it) }
                    ?: text(R.string.module_upload_rejected_check_form)
                status == 0 -> server?.let { rawText(it) }
                    ?: text(R.string.module_upload_incomplete_retry)
                // 2xx 但 ok:false：服务端明确拒绝，却没有给原因。别把它说成「HTTP 200」。
                status in 200..299 -> server?.let { rawText(it) }
                    ?: text(R.string.module_upload_rejected_later)
                else -> server?.let { rawText(it) }
                    ?: text(R.string.module_upload_failed_http, status)
            }
        }
    }

    /**
     * 容量提示：外层括号 + 带单位的大小。
     *
     * 单位（B / KiB / MiB）与括号都走资源串，数字用参数占位 —— 全角括号与单位写死在
     * 代码里，换语言或换度量口径时要动 JVM 单测之外的 util 代码。返回一条嵌套的
     * [ContributionText]，由界面按当前语言一起渲染（见 [ContributionText.Res] 的嵌套解析）。
     */
    private fun sizeHint(bytes: Long?): ContributionText =
        if (bytes != null && bytes > 0) text(R.string.mo_up_size_hint, humanBytes(bytes))
        else ContributionText.empty

    private fun humanBytes(bytes: Long): ContributionText = when {
        bytes >= 1024L * 1024L -> text(R.string.mo_up_size_mib, bytes / (1024L * 1024L))
        bytes >= 1024L -> text(R.string.mo_up_size_kib, bytes / 1024L)
        else -> text(R.string.mo_up_size_b, bytes)
    }
}
