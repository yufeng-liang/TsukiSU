package com.sukisu.ultra.ui.screen.upload

import com.sukisu.ultra.R
import com.sukisu.ultra.data.model.AuthorLinks
import com.sukisu.ultra.data.model.GitHubRepoAddress
import com.sukisu.ultra.ui.util.BatchLimits
import com.sukisu.ultra.ui.util.CheckStatus
import com.sukisu.ultra.ui.util.ContributionBatch
import com.sukisu.ultra.ui.util.MineModule
import com.sukisu.ultra.ui.util.ModuleContribution
import com.sukisu.ultra.ui.util.ProofItem
import com.sukisu.ultra.ui.util.UpdateEligibility
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.text.Collator
import com.sukisu.ultra.ui.util.formatFileSize
import java.util.Locale

/**
 * 「模块上传」列表页与表单页的全部纯规则。
 *
 * 抽成纯函数是为了让 JVM 单测能直接盯住三件容易写歪的事：
 * - **筛选**：四个筛选项各自包含哪些状态（把「查不了」混进「未收录」会让用户对着
 *   一堆其实已经收录的模块重新上传）；
 * - **状态文案**：四种状态说的必须是四件不同的事，尤其中间两种；
 * - **口令失效**：集合（id + 整包 sha256）一变，用户写进酷安签名的那串就作废，
 *   界面必须把「我已写进签名」重新打回未勾选，而不是让一次注定 403 的提交发出去。
 *
 * 这些规则同时被 Material 与 Miuix 两套界面使用。任何一条只写在某一套 Composable 里，
 * 另一套主题上就会跑偏——这正是把规则放在这里的原因。
 */
object ModuleUploadRules {

    /** 列表筛选。顺序即界面上的顺序：全部 / 未收录 / 已收录 / 查不了。 */
    enum class Filter {
        ALL,
        NOT_RECORDED,
        RECORDED,
        UNKNOWN,
    }

    /**
     * 一轮收录查询最多覆盖多少个模块。
     *
     * 超出的部分不需要用户做任何事：ViewModel 的 [startCheck] 会一批一批续查下去，
     * 直到没有候选为止（轮与轮之间串行）。
     */
    const val CHECK_CAP = 200

    /**
     * 服务端没给 maxModules 时的分批大小。**刻意低于** worker 的 MAX_MODULES_PER_SUBMIT
     * （8，contrib/worker/src/proof.ts:182）：worker 的 /check 与 /submit 用同一条常量封顶，
     * 服务端哪天调小它而 `/` 端点又恰好拿不到时，兜底若与它齐平就会整批 400。
     * 降级模式宁可多跑两趟；拿到 limits.maxModules 时永远用服务端自报值。
     */
    const val FALLBACK_CHUNK_SIZE = 4

    /** 同时最多跑几批 `checkBatch`。 */
    const val CHECK_CONCURRENCY = 2

    /** 口令长度：12 位前缀 + `-` + 6 位 nonce。测试里钉住它，两套界面不必各自数一遍。 */
    const val PROOF_LENGTH = 19

    /** 列表里一行：模块 + 当前查到的状态（null = 还没查）。 */
    data class RowView(
        val id: String,
        val name: String,
        val status: CheckStatus?,
    )

    /** 一行状态对应的两条文案（标题 + 一句解释），由界面渲染。 */
    data class StatusCopy(val title: Int, val summary: Int)

    /**
     * 状态文案。
     *
     * `null` 是「还没查」（刚进页面，或这一趟还没轮到它），与 [CheckStatus.UNKNOWN]
     * 的「查了但没问出来」分开说：前者下一趟查询自然会把它捞回来，后者只能等网络恢复。
     */
    fun statusCopy(status: CheckStatus?): StatusCopy = when (status) {
        CheckStatus.RECORDED -> StatusCopy(
            R.string.module_upload_status_recorded,
            R.string.module_upload_status_recorded_summary,
        )

        CheckStatus.VERSION_UPDATE -> StatusCopy(
            R.string.module_upload_status_version_update,
            R.string.module_upload_status_version_update_summary,
        )

        CheckStatus.NEW -> StatusCopy(
            R.string.module_upload_status_new,
            R.string.module_upload_status_new_summary,
        )

        CheckStatus.UNKNOWN -> StatusCopy(
            R.string.module_upload_status_unknown,
            R.string.module_upload_status_unknown_summary,
        )

        null -> StatusCopy(
            R.string.module_upload_status_not_checked,
            R.string.module_upload_status_not_checked_summary,
        )
    }

    /**
     * 这个状态落不落在筛选项里。
     *
     * 「未收录」只收 [CheckStatus.NEW] 与 [CheckStatus.VERSION_UPDATE]：
     * 这两种都是「索引里没有这一版」，可以上传。查不了的、还没查的一律进「查不了」，
     * 因为界面不能把「不知道」当成「没有」——那会诱导用户重复上传已经收录的模块。
     */
    fun matchesFilter(status: CheckStatus?, filter: Filter): Boolean = when (filter) {
        Filter.ALL -> true
        Filter.NOT_RECORDED -> status == CheckStatus.NEW || status == CheckStatus.VERSION_UPDATE
        Filter.RECORDED -> status == CheckStatus.RECORDED
        Filter.UNKNOWN -> status == null || status == CheckStatus.UNKNOWN
    }

    /**
     * 筛选 + 搜索 + 排序。
     *
     * 搜索只比 id 与名称：描述往往很长，把描述也算进去会让「搜 A 出来 B」。
     * 排序按名称（[Collator] 跟随系统语言），名称相同的再按 id，保证顺序稳定。
     */
    fun visibleRows(
        rows: List<RowView>,
        filter: Filter,
        query: String,
    ): List<RowView> {
        val text = query.trim()
        return rows.asSequence()
            .filter { matchesFilter(it.status, filter) }
            .filter { text.isEmpty() || it.matches(text) }
            .sortedWith(
                compareBy<RowView, String>(Collator.getInstance(Locale.getDefault())) { it.name }
                    .thenBy { it.id }
            )
            .toList()
    }

    private fun RowView.matches(text: String): Boolean =
        id.contains(text, ignoreCase = true) || name.contains(text, ignoreCase = true)

    /**
     * 分批大小：服务端给了正数就用它，否则退回 [FALLBACK_CHUNK_SIZE]（4）。
     *
     * 兜底值刻意低于 worker 的 MAX_MODULES_PER_SUBMIT，理由见上面那条常量的注释：
     * 服务端调小上限而 `/` 又拿不到时，退到 4 只是多跑一趟，不会整批 400。
     */
    fun checkChunkSize(limits: BatchLimits?): Int =
        limits?.maxModules?.takeIf { it > 0 } ?: FALLBACK_CHUNK_SIZE

    /**
     * 这一趟该送去服务端的行（[CHECK_CAP] 之前的那批候选）。
     *
     * 判据只有两句：**本趟已经碰过的行不再入候选**（[askedThisRun]），以及没有 [force] 时
     * 「还没有确定结论（[UploadRow.status] 为 null 或 UNKNOWN）且没被问过（不在 [checkedIds]）」。
     * 失败的行会从 [checkedIds] 撤下来，所以下一趟还会被捞回去重问；[checkedIds] 里已有的
     * 行本趟不重复问，保证同一趟对每一行最多发一次请求。
     *
     * 这两句合起来就是终止性的来源：行数有限、[askedThisRun] 只增不减，所以 ViewModel 那个
     * 「一直续查到没有候选」的循环必然停下来；`force`（手动刷新）无视已有结论，但同样绕不过
     * [askedThisRun]。
     *
     * 抽成纯函数是为了让 JVM 单测能直接钉住它：这里歪一点点，症状就是「排在后面的行永远轮不到」
     * ——界面上看不出来，只有去数「已查询 N/M」才发现少了尾巴。
     */
    fun nextBatch(
        rows: List<UploadRow>,
        askedThisRun: Set<String>,
        checkedIds: Set<String>,
        force: Boolean,
        cap: Int = CHECK_CAP,
    ): List<UploadRow> = rows.asSequence()
        .filter { row ->
            row.id !in askedThisRun &&
                (force || (row.status.let { it == null || it == CheckStatus.UNKNOWN } && row.id !in checkedIds))
        }
        .take(cap)
        .toList()

    // ── 上传记录（GET /mine）────────────────────────────────────────────────

    /**
     * 一个模块的全部上传记录。
     *
     * `/mine` 的每一行是一份**投稿**（模块 id + 版本 + 整包 sha），同一模块投过几版就有几行。
     * 界面要的是「先看有哪些模块，点开再看这个模块投过哪几版」，所以先按 id 归并：
     * 模块级的两个计数（版本数、最新版）在列表上就要能看到，展开才去画那几行明细。
     */
    data class MineGroup(
        val id: String,
        val name: String,
        val author: String,
        /** 这一模块投过的全部版本，版本号大的在前（同版本按时间新的在前）。 */
        val versions: List<MineModule>,
    ) {
        /** 最新那一版；[versions] 为空时不存在，这里按非空保证。 */
        val latest: MineModule get() = versions.first()

        /** 最新版的 versionCode。用作「本地装的是不是更新」的判据。 */
        val latestVersionCode: Long get() = latest.versionCode
    }

    /**
     * 把 `/mine` 的扁平行归并成「模块 → 版本列表」。
     *
     * 只按 id 归并，不改任何字段：名称/作者取第一份非空值（索引里老条目可能缺名称，
     * 而更新的一行又可能带着，取非空比取第一行更不容易空着）。
     * 排序按最新版的 versionCode 倒序：上传记录是「最近干了什么」，不是通讯录。
     */
    fun groupMine(modules: List<MineModule>): List<MineGroup> {
        if (modules.isEmpty()) return emptyList()
        return modules.groupBy { it.id }
            .map { (id, rows) ->
                MineGroup(
                    id = id,
                    name = rows.firstOrNull { it.name.isNotBlank() }?.name.orEmpty(),
                    author = rows.firstOrNull { it.author.isNotBlank() }?.author.orEmpty(),
                    versions = rows.sortedWith(
                        compareByDescending<MineModule> { it.versionCode }.thenByDescending { it.time }
                    ),
                )
            }
            .sortedWith(
                compareByDescending<MineGroup> { it.latestVersionCode }
                    .thenBy(Collator.getInstance(Locale.getDefault())) { it.name.ifBlank { it.id } }
            )
    }

    /** 每个模块投稿过的最新 versionCode；给「上传更新」标签与列表做判据。 */
    fun uploadedMaxVersions(modules: List<MineModule>): Map<String, Long> =
        modules.groupBy { it.id }.mapValues { (_, rows) -> rows.maxOf { it.versionCode } }

    /**
     * 「上传更新」：这个模块是你投过的，而你本地装着的版本比投过的都新。
     *
     * 三个条件缺一不可：
     * - 有投稿记录（[uploadedVersionCode] 非 null）—— 没投过就没有「更新」可言；
     * - 本地版本号更大 —— 相等就是同一版，不提示；
     * - 这一版还没被收录（`status != RECORDED`）—— 已经收录了就没得传，
     *   这一条也顺手挡住了「别人已经替你传了同一版」的情况。
     */
    fun showsUploadUpdate(
        localVersionCode: Long,
        status: CheckStatus?,
        uploadedVersionCode: Long?,
    ): Boolean = uploadedVersionCode != null &&
        status != CheckStatus.RECORDED &&
        localVersionCode > uploadedVersionCode

    /** 单批上传的上限条数；界面据此提前拦下超量选择。 */
    fun maxModules(limits: BatchLimits?): Int =
        limits?.maxModules?.takeIf { it > 0 } ?: FALLBACK_CHUNK_SIZE

    /** 本地预检结论。界面把它翻成一句人话，提交前就能拦下。 */
    enum class LimitProblem {
        NONE,
        LIMITS_UNKNOWN,
        TOO_MANY,
        SINGLE_TOO_BIG,
        TOTAL_TOO_BIG,
    }

    /**
     * 本地限制预检（与服务端同一组阈值，来自 [BatchLimits]）。
     *
     * 返回 [LimitProblem.NONE] 表示放行。拿不到上限（`limits == null` 或三档有非正数）时
     * 一律按 [LimitProblem.LIMITS_UNKNOWN] 拦住：0 不是「不限」，上限没读到就等于三道闸
     * 全被拆掉，放行只会把包送到服务端再被拒。上限读到后才判条数 / 单包 / 整批总量。
     */
    fun limitProblem(count: Int, sizes: List<Long>, limits: BatchLimits?): LimitProblem {
        val safe = limits?.takeIf { it.usable } ?: return LimitProblem.LIMITS_UNKNOWN
        if (count > safe.maxModules) return LimitProblem.TOO_MANY
        if (sizes.any { it > safe.maxBytes }) return LimitProblem.SINGLE_TOO_BIG
        if (sizes.sum() > safe.maxTotalBytes) return LimitProblem.TOTAL_TOO_BIG
        return LimitProblem.NONE
    }

    /**
     * 源码仓库校验结论。与 [SourceProblem] 分开：两者是「二选一」的两条来源，
     * 合并成一个枚举的话，「填了出处但仓库为空」会被当成「出处有问题」。
     */
    enum class RepoProblem {
        /** 用户没填。 */
        EMPTY,

        /** 填了，但不是 GitHub 的 `<owner>/<repo>`。 */
        INVALID,

        OK,
    }

    /**
     * 源码仓库必须是 GitHub 仓库：`https://github.com/<owner>/<repo>`（协议可省、末尾 `/` 与
     * `.git` 可带）。归一化与网页端、Worker 同一条规则（见 [GitHubRepoAddress]）。
     *
     * 本地只判形状，**不**判断仓库是否存在、是否公开、最新版有没有被覆盖——那三件事
     * 都要问 GitHub，由服务端在提交时做，失败会硬失败并把原因写回来。
     */
    fun repoProblem(raw: String): RepoProblem {
        val text = raw.trim()
        if (text.isEmpty()) return RepoProblem.EMPTY
        return if (GitHubRepoAddress.normalize(text) != null) RepoProblem.OK else RepoProblem.INVALID
    }

    /** 作者主页校验结论。 */
    enum class AuthorProblem {
        /** 用户没填：合法，服务端会沿用索引里的旧值。 */
        EMPTY,

        /** 填了，但不是该平台的主页地址。 */
        INVALID,

        OK,
    }

    /**
     * 作者酷安主页：`https://www.coolapk.com/u/<4-12 位数字>`。
     *
     * 与 Worker、网页端同一条规则（见 [AuthorLinks.normalizeCoolapk]）：作者链接是上传者
     * 自己填的、没人核过，形状卡严一点，至少保证它指向酷安的某个用户页而不是任意站点。
     */
    fun authorCoolapkProblem(raw: String): AuthorProblem {
        val text = raw.trim()
        if (text.isEmpty()) return AuthorProblem.EMPTY
        return if (AuthorLinks.normalizeCoolapk(text) != null) AuthorProblem.OK else AuthorProblem.INVALID
    }

    /**
     * 作者 GitHub 主页：`https://github.com/<login>`。
     *
     * 同上：只判形状，不判断这个账号是否存在、是不是作者本人——那是服务端与人工的事，
     * 详情页会明确标注「由上传者填写，未验证」。
     */
    fun authorGithubProblem(raw: String): AuthorProblem {
        val text = raw.trim()
        if (text.isEmpty()) return AuthorProblem.EMPTY
        return if (AuthorLinks.normalizeGithub(text) != null) AuthorProblem.OK else AuthorProblem.INVALID
    }

    /**
     * 这一枚在本地算不算「有来源」：出处是酷安链接、仓库形状合法、或索引里已经绑过仓库。
     *
     * 第三种是契约里「留空将沿用」的那条路：用户改一版老模块时不想重填仓库，
     * 只要索引里记着，服务端就会继承，本地没理由拦。
     */
    fun hasOrigin(item: UploadZip): Boolean =
        sourceProblem(item.source) == SourceProblem.OK ||
            repoProblem(item.repoUrl) == RepoProblem.OK ||
            item.indexRepoUrl.isNotBlank()

    /**
     * 「资料完整度」的 7 个评估项，顺序与网页端保持一致。
     *
     * 它只做鼓励与定位，**不参与提交闸门**：缺了只会少一颗星，不会拦住上传。
     * 模块名称是必填项（缺了本来就过不了 [blockers]），其余六项都是建议填写。
     */
    enum class CompletenessField(val required: Boolean) {
        NAME(true),
        AUTHOR(false),
        AUTHOR_COOLAPK(false),
        AUTHOR_GITHUB(false),
        DESCRIPTION(false),
        SOURCE(false),
        REPO(false),
    }

    enum class CompletenessState {
        /** 已填写且格式正确。 */
        OK,

        /** 还没填。 */
        MISSING,

        /** 填了但格式不对，需要修正。 */
        BAD,
    }

    data class CompletenessItem(
        val field: CompletenessField,
        val state: CompletenessState,
    ) {
        val ok: Boolean get() = state == CompletenessState.OK
        val bad: Boolean get() = state == CompletenessState.BAD
    }

    data class Completeness(val items: List<CompletenessItem>) {
        val filled: Int = items.count { it.ok }
        val total: Int = items.size
        val allOk: Boolean get() = filled == total

        /** 还空着的建议项（不含必填的名称）。 */
        val missingSuggested: List<CompletenessItem>
            get() = items.filter { !it.field.required && it.state == CompletenessState.MISSING }

        val badCount: Int get() = items.count { it.bad }
        val pendingCount: Int get() = items.count { !it.ok }
        val fraction: Float get() = if (total == 0) 0f else filled.toFloat() / total
    }

    /**
     * 按网页端同一套口径评估当前这一枚模块的资料完整度。
     *
     * 作者主页与源码仓库在 App 里会从索引预填进输入框；用户清空后服务端仍会沿用旧值，
     * 所以这里把 [UploadZip.indexAuthorCoolapkUrl] / [UploadZip.indexAuthorGithubUrl] /
     * [UploadZip.indexRepoUrl] 也算作已有，避免出现「明明会沿用却提示待完善」。
     */
    fun completenessOf(item: UploadZip): Completeness {
        val authorCoolapk = when {
            item.authorCoolapkUrl.isNotBlank() ->
                if (authorCoolapkProblem(item.authorCoolapkUrl) == AuthorProblem.OK) {
                    CompletenessState.OK
                } else {
                    CompletenessState.BAD
                }

            item.indexAuthorCoolapkUrl.isNotBlank() -> CompletenessState.OK
            else -> CompletenessState.MISSING
        }
        val authorGithub = when {
            item.authorGithubUrl.isNotBlank() ->
                if (authorGithubProblem(item.authorGithubUrl) == AuthorProblem.OK) {
                    CompletenessState.OK
                } else {
                    CompletenessState.BAD
                }

            item.indexAuthorGithubUrl.isNotBlank() -> CompletenessState.OK
            else -> CompletenessState.MISSING
        }
        val repo = when {
            item.repoUrl.isNotBlank() ->
                if (repoProblem(item.repoUrl) == RepoProblem.OK) {
                    CompletenessState.OK
                } else {
                    CompletenessState.BAD
                }

            item.indexRepoUrl.isNotBlank() -> CompletenessState.OK
            else -> CompletenessState.MISSING
        }
        val source = when (sourceProblem(item.source)) {
            SourceProblem.OK -> CompletenessState.OK
            SourceProblem.EMPTY -> CompletenessState.MISSING
            SourceProblem.NOT_COOLAPK -> CompletenessState.BAD
        }
        return Completeness(
            listOf(
                CompletenessItem(
                    CompletenessField.NAME,
                    if (item.name.isBlank()) CompletenessState.MISSING else CompletenessState.OK,
                ),
                CompletenessItem(
                    CompletenessField.AUTHOR,
                    if (item.author.isBlank()) CompletenessState.MISSING else CompletenessState.OK,
                ),
                CompletenessItem(CompletenessField.AUTHOR_COOLAPK, authorCoolapk),
                CompletenessItem(CompletenessField.AUTHOR_GITHUB, authorGithub),
                CompletenessItem(
                    CompletenessField.DESCRIPTION,
                    if (item.description.isBlank()) CompletenessState.MISSING else CompletenessState.OK,
                ),
                CompletenessItem(CompletenessField.SOURCE, source),
                CompletenessItem(CompletenessField.REPO, repo),
            )
        )
    }

    /** 出处校验结论。 */
    enum class SourceProblem {
        EMPTY,
        NOT_COOLAPK,
        OK,
    }

    /**
     * 出处必须是酷安链接。
     *
     * 只认 `coolapk.com` 与其子域（`www.` / `m.`）：`evil-coolapk.com` 这种后缀相同的
     * 冒名域名必须拒掉，否则「出处」一栏就成了一个可以指向任意站点的文本框。
     * 协议只认 http/https（`toHttpUrlOrNull` 本身也只解析这两种）。
     *
     * 没写协议时按 `https://` 补全再判，与网页端和 Worker 同一条规则：
     * 用户从酷安复制出来的链接常常是 `www.coolapk.com/feed/123`，只因为少个协议
     * 就在本地被拦下，而服务端明明会收。
     */
    fun sourceProblem(raw: String): SourceProblem {
        val text = raw.trim()
        if (text.isEmpty()) return SourceProblem.EMPTY
        val candidate = if (text.contains("://")) text else "https://$text"
        val url = candidate.toHttpUrlOrNull() ?: return SourceProblem.NOT_COOLAPK
        val host = url.host.lowercase(Locale.ROOT)
        val coolapk = host == "coolapk.com" || host.endsWith(".coolapk.com")
        return if (coolapk) SourceProblem.OK else SourceProblem.NOT_COOLAPK
    }

    /**
     * 口令要等每个包的 sha256 都算完才显示：半截哈希算出来的口令一定是废的。
     *
     * 这里连形状一起查（64 位小写十六进制、id 非空且不重复），因为
     * [ContributionBatch.canonicalProofSet] 对坏输入是 `require` 抛异常：
     * 这个属性在组合里求值，抛出去就是整屏崩掉。形状不满足时按「还没算完」处理。
     */
    fun proofReady(items: List<UploadZip>): Boolean =
        items.isNotEmpty() &&
            items.all { it.id.isNotBlank() && SHA256_RE.matches(it.sha256) } &&
            items.map { it.id }.toSet().size == items.size

    private val SHA256_RE = Regex("^[0-9a-f]{64}$")

    /**
     * 一次口令快照：口令文本 + 它绑定的输入指纹。
     *
     * 指纹用 [ContributionBatch.canonicalProofSet]（与服务端同一条规范化规则）**加上 nonce**，
     * 「我已写进签名」存的是指纹而不是布尔值——输入一变，存下来的指纹自然对不上，
     * 勾选自动失效，不需要在每个改 id / 换包 / 换 nonce 的地方记得手动清一次。
     */
    data class ProofSnapshot(val text: String, val setKey: String)

    fun proofSnapshot(items: List<UploadZip>, nonce: String): ProofSnapshot {
        // 先按 id 排序再交给契约：界面里的顺序会随「移除一个再加回来」变化，
        // 而同一批模块必须永远算出同一串口令（否则勾选还在、签名里的那串却变了）。
        val proofs = items.sortedBy { it.id }.map { ProofItem(it.id, it.sha256) }
        return ProofSnapshot(
            text = ContributionBatch.proofTextV2(proofs, nonce),
            // nonce 必须进指纹：口令文本由「集合 + nonce」共同决定，换了 nonce 就是另一串口令，
            // 用户写进签名的那一行已经不是它了。只绑集合的话，这一条得靠每个改 nonce 的地方
            // 手动清一次（现在证明作废、重投都各自清了一次），忘一处就是「勾着已确认、
            // 提交一串谁都没写过的口令」。两条分量都是受控字符串（canonical 形如 `id:sha,...`，
            // nonce 是 6 位字母数字），用 `|` 分隔拼不出歧义。
            setKey = ContributionBatch.canonicalProofSet(proofs) + "|" + nonce.trim(),
        )
    }

    /** 「我已写进签名」是否仍然有效。 */
    fun signatureStillValid(confirmedSetKey: String?, currentSetKey: String): Boolean =
        !confirmedSetKey.isNullOrEmpty() && confirmedSetKey == currentSetKey

    /**
     * 把字节数说成人话（表单上的大小、提交中的总量）。
     *
     * 直接转 [formatFileSize]：同一屏上「单个包 8.0 MiB、留存的包占了 8.0 MB」这种
     * 双单位混排，用户会以为两处说的是不同东西。留这个壳只是为了让调用点与测试
     * 继续按「规则层」的名字取用。
     */
    fun formatBytes(bytes: Long): String = formatFileSize(bytes)

    /**
     * 提交按钮为灰的原因；见 [submitBlockers]。
     *
     * 这份枚举是**唯一**的判据来源：[canSubmit] 与界面上的「还差 N 项」都从
     * [submitBlockers] 取。以前界面另抄了一份只有 5 项的小账，而按钮实际要过 9 道门，
     * 于是会出现「还差 0 项才能上传」而按钮是灰的——两份判据迟早会分叉。
     */
    enum class SubmitBlocker {
        /** 这一批已经传成功了。 */
        ALREADY_SUBMITTED,
        SUBMITTING,
        EMPTY,
        LIMITS,
        /** UID 形状不对（不是 4–12 位数字）。存不存在由服务端判，本地不预判。 */
        UID,
        /** 没有可用的上传者署名：反查没拿到，用户也没手填。 */
        NICKNAME,
        CONSENT,
        PROOF,
        CHECKING,
        RECORDED,
        SOURCE,
        /** 填了仓库地址，但不是 GitHub 的 `<owner>/<repo>`。 */
        REPO,
        /** 填了作者酷安主页，但不是 `https://www.coolapk.com/u/<数字>`。 */
        AUTHOR_COOLAPK,
        /** 填了作者 GitHub 主页，但不是 `https://github.com/<用户名>`。 */
        AUTHOR_GITHUB,
        /** 出处与仓库都没填，索引里也没绑过仓库——连一条来源都没有。 */
        ORIGIN,
        OWNERSHIP,
        /** 模块 id 不符合命名规则（首字母开头，只含字母/数字/点/下划线/连字符）。 */
        ID_INVALID,
        /** 模块名称是空的（可在表单里改，不必回包里改）。 */
        NAME_MISSING,
        /** 版本名（展示用）是空的。 */
        VERSION_MISSING,
        /** versionCode 不是正数。 */
        VERSION_CODE_INVALID,
    }

    /**
     * 提交按钮的唯一判据。
     *
     * 七道门缺一不可：每个包都有 sha、UID 核实通过、每个包都有合法出处、勾了确认、
     * 「身份这一关」过了、当前不在提交中、归属上没有被服务端明确判给别人的包。
     *
     * 第五条是 `signatureValid || sessionActive` 二选一，不是两道都要：
     * - 手里有**有效的长期令牌**（[sessionActive]）：服务端认这张令牌，这一次不用改签名，
     *   所以 `signatureValid` 恒为假也不影响放行；
     * - 没有令牌：只能走「改签名 + 勾选确认」那条路，判据回到「签名与当前集合一致」。
     *
     * 为什么签名那条用「与当前集合一致」而不是「用户勾过复选框」：集合在勾选之后又变了的话，
     * 酷安签名里那串已经不匹配，放行只会换来一次 403 和一次白上传。
     *
     * 令牌这条路也**不是免检**：它只是把「每次改签名」换成「九十天一次」，令牌本身仍由
     * 服务端每次提交时核对（KV 里只存它的 sha256，且可以被吊销）。
     *
     * 第七道是**归属闸**：服务端明确回了「这一版已被别人收录」（[UpdateEligibility.NOT_MINE]）
     * 时不许提交——更新权归原作者，非原作者传上去也会被服务端拒掉，本地拦下只是把一个必然失败
     * 的请求提前到按钮上，省下一次整包上传。
     *
     * [UpdateEligibility.UNKNOWN]（不知道）**不拦**：服务端没回这个字段、索引读不到、
     * 或者用户还没查过归属，都属于「不知道归谁」而不是「不是你的」。把它当拒绝，会让索引
     * 抖动的时段里谁都提交不了、也没人能自救（界面上没有「重新问一次归属」这个按钮）。
     * 不知道就放行，让真正握有权威的服务端去裁决——本屏只拦**已经知道**的那一种。
     */
    fun canSubmit(
        items: List<UploadZip>,
        uidReady: Boolean,
        nicknameReady: Boolean,
        consent: Boolean,
        signatureValid: Boolean,
        submitting: Boolean,
        limitProblem: LimitProblem,
        sessionActive: Boolean = false,
        /** 这一批已经提交成功过：再点一次没有意义（UI 用同一份判据画按钮）。 */
        submitted: Boolean = false,
    ): Boolean = submitBlockers(
        items = items,
        uidReady = uidReady,
        nicknameReady = nicknameReady,
        consent = consent,
        signatureValid = signatureValid,
        submitting = submitting,
        limitProblem = limitProblem,
        sessionActive = sessionActive,
        submitted = submitted,
    ).isEmpty()

    /**
     * 提交按钮为灰的**全部**原因；为空即「可以上传」。
     *
     * [canSubmit] 与界面上的「还差 N 项」都从这里取：以前界面另抄了一份只有 5 项的小账，
     * 而按钮实际要过 9 道门，于是会出现「还差 0 项才能上传」而按钮是灰的——
     * 两份判据迟早会分叉，所以只留一份，界面只负责把这些原因翻成人话。
     *
     * [uidReady] 只判形状、[nicknameReady] 只判「有没有一个能写进索引的署名」：
     * 存不存在、是不是本人，都由服务端那一次核对说了算（与网页端同一道门）。
     */
    fun submitBlockers(
        items: List<UploadZip>,
        uidReady: Boolean,
        nicknameReady: Boolean,
        consent: Boolean,
        signatureValid: Boolean,
        submitting: Boolean,
        limitProblem: LimitProblem,
        sessionActive: Boolean = false,
        submitted: Boolean = false,
    ): List<SubmitBlocker> {
        val blockers = LinkedHashSet<SubmitBlocker>()
        if (submitted) blockers += SubmitBlocker.ALREADY_SUBMITTED
        if (submitting) blockers += SubmitBlocker.SUBMITTING
        if (items.isEmpty()) blockers += SubmitBlocker.EMPTY
        if (limitProblem != LimitProblem.NONE) blockers += SubmitBlocker.LIMITS
        if (!uidReady) blockers += SubmitBlocker.UID
        if (!nicknameReady) blockers += SubmitBlocker.NICKNAME
        if (!consent) blockers += SubmitBlocker.CONSENT
        if (!signatureValid && !sessionActive) blockers += SubmitBlocker.PROOF
        if (!proofReady(items)) blockers += SubmitBlocker.PROOF
        // 索引键（id / versionCode）来自包内 module.prop，本地只判形状；名称、版本名、作者、
        // 描述是**可覆盖的文案**，其中只有前两项必填 —— 与网页端的必填项完全一致，
        // 作者与描述留空合法（服务端也不要求）。
        if (items.any { !ModuleContribution.isValidId(it.id) }) blockers += SubmitBlocker.ID_INVALID
        if (items.any { it.name.isBlank() }) blockers += SubmitBlocker.NAME_MISSING
        if (items.any { it.version.isBlank() }) blockers += SubmitBlocker.VERSION_MISSING
        if (items.any { it.versionCode <= 0L }) blockers += SubmitBlocker.VERSION_CODE_INVALID
        // 手选包的收录状态查完再放行：正在查时别让用户抢在结果前面提交；
        // 已经收录的那一版不再重复投（要换内容走下架/更新那条路，不在本屏）。
        if (items.any { it.checking }) blockers += SubmitBlocker.CHECKING
        if (items.any { it.status == CheckStatus.RECORDED }) blockers += SubmitBlocker.RECORDED
        // 来源是「出处」与「源码仓库」二选一：两条都空（且索引里也没有可沿用的仓库）
        // 才拦；填了但形状不对则分别报 SOURCE / REPO，避免同一处问题算成两项。
        val anyMissingOrigin = items.any {
            it.source.isBlank() && it.repoUrl.isBlank() && it.indexRepoUrl.isBlank()
        }
        if (anyMissingOrigin) blockers += SubmitBlocker.ORIGIN
        if (items.any { sourceProblem(it.source) == SourceProblem.NOT_COOLAPK }) {
            blockers += SubmitBlocker.SOURCE
        }
        if (items.any { repoProblem(it.repoUrl) == RepoProblem.INVALID }) {
            blockers += SubmitBlocker.REPO
        }
        // 作者主页是选填的，只有「填了但形状不对」才拦；空着交给服务端沿用旧值。
        if (items.any { authorCoolapkProblem(it.authorCoolapkUrl) == AuthorProblem.INVALID }) {
            blockers += SubmitBlocker.AUTHOR_COOLAPK
        }
        if (items.any { authorGithubProblem(it.authorGithubUrl) == AuthorProblem.INVALID }) {
            blockers += SubmitBlocker.AUTHOR_GITHUB
        }
        // 归属闸：只要有一枚被服务端判成「别人的」，整批都不许发。
        // 一批是原子提交（一个 PR、一次口令），放过这一枚等于让整批带着一次必然的拒绝走完全程。
        if (items.any { it.eligibility.blocksSubmit }) blockers += SubmitBlocker.OWNERSHIP
        return blockers.toList()
    }

    /**
     * 用户「还得自己动手」才能消掉的原因数。
     *
     * 已提交成功、正在查/已收录、正在上传这几类不算：它们要么用户做不了什么，
     * 要么等一下就好，把它们算进「还差 N 项」等于派给用户一件做不完的事。
     */
    fun actionableBlockerCount(blockers: List<SubmitBlocker>): Int = blockers.count { it.actionable }

    /** 有没有「用户得自己动手」的原因——界面用它决定提示要不要用错误色。 */
    fun hasActionableBlocker(blockers: List<SubmitBlocker>): Boolean = blockers.any { it.actionable }

    /** 这一条原因是不是用户动手就能消掉的。 */
    private val SubmitBlocker.actionable: Boolean
        get() = when (this) {
            SubmitBlocker.UID,
            SubmitBlocker.NICKNAME,
            SubmitBlocker.CONSENT,
            SubmitBlocker.PROOF,
            SubmitBlocker.SOURCE,
            SubmitBlocker.REPO,
            SubmitBlocker.AUTHOR_COOLAPK,
            SubmitBlocker.AUTHOR_GITHUB,
            SubmitBlocker.ORIGIN,
            SubmitBlocker.LIMITS,
            SubmitBlocker.EMPTY,
            SubmitBlocker.ID_INVALID,
            SubmitBlocker.NAME_MISSING,
            SubmitBlocker.VERSION_MISSING,
            SubmitBlocker.VERSION_CODE_INVALID,
            -> true

            SubmitBlocker.ALREADY_SUBMITTED,
            SubmitBlocker.SUBMITTING,
            SubmitBlocker.CHECKING,
            SubmitBlocker.RECORDED,
            SubmitBlocker.OWNERSHIP,
            -> false
        }

    /**
     * 提交按钮上方那句「为什么点不了」的文案，没有归属问题时返回空串。
     *
     * 文案**优先用服务端原话**（即 `reason` 字段，[UploadZip.eligibilityReason]）：
     * 那是唯一知道「这一版到底归谁、为什么不是你」的一方，本地替它编一句，说错了用户会
     * 照着错的解释去猜。只有当服务端没给话（空串）时才退回中性兜底句——兜底句只说
     * 「已由其他上传者收录」这个从 [UpdateEligibility.NOT_MINE] 本身就能确定的事实，
     * 不添加任何原因。
     *
     * 只看第一枚 [UpdateEligibility.NOT_MINE]：`canSubmit` 已经把整批判死，多显示几屏
     * 也改变不了「这一批发不出去」，用户先要解决的是手头最先挡路的那一枚。
     */
    fun ownershipBlockReason(items: List<UploadZip>): String {
        val blocked = items.firstOrNull { it.eligibility.blocksSubmit } ?: return ""
        // 服务端没给原话就返回空串，由界面取本地化兜底句
        // （`module_upload_ownership_not_mine_summary`）。这里不再写死中文：
        // 那句硬编码会原样出现在英文/日文界面上。
        return blocked.eligibilityReason.trim()
    }
}
