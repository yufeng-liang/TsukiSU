package com.sukisu.ultra.ui.screen.upload

import com.sukisu.ultra.R
import com.sukisu.ultra.ui.util.BatchLimits
import com.sukisu.ultra.ui.util.CheckStatus
import com.sukisu.ultra.ui.util.MineModule
import com.sukisu.ultra.ui.util.UpdateEligibility
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

/**
 * 上传列表与表单的纯规则。
 *
 * 这里锁四件事，每一件写错都不是"提示不准"，而是让用户做了错事：
 * - 筛选：把「查不了」混进「未收录」会诱导重复上传；
 * - 状态文案：四种状态必须说四件不同的事；
 * - 本地限制：超量/超大在提交前就该拦下，而不是传完再被服务端拒；
 * - 口令失效：集合一变，勾选必须自动失效，否则用户会拿着一串作废的口令提交。
 *
 * 不碰 Android 运行时：只比较资源 id 与纯函数结果（与 BackupTextTest 同一种写法）。
 */
class ModuleUploadRulesTest {

    private fun zip(
        id: String = "module_a",
        sha: String = "a".repeat(64),
        size: Long = 1024L,
        source: String = "https://www.coolapk.com/feed/1",
        repoUrl: String = "",
        indexRepoUrl: String = "",
        indexAuthorCoolapkUrl: String = "",
        indexAuthorGithubUrl: String = "",
        authorCoolapkUrl: String = "",
        authorGithubUrl: String = "",
        eligibility: UpdateEligibility = UpdateEligibility.UNKNOWN,
        eligibilityReason: String = "",
    ) = UploadZip(
        path = "/tmp/$id.zip",
        fileName = "$id.zip",
        id = id,
        name = id,
        version = "1.0",
        versionCode = 1L,
        author = "someone",
        description = "desc",
        sha256 = sha,
        sizeBytes = size,
        source = source,
        repoUrl = repoUrl,
        indexRepoUrl = indexRepoUrl,
        indexAuthorCoolapkUrl = indexAuthorCoolapkUrl,
        indexAuthorGithubUrl = indexAuthorGithubUrl,
        authorCoolapkUrl = authorCoolapkUrl,
        authorGithubUrl = authorGithubUrl,
        eligibility = eligibility,
        eligibilityReason = eligibilityReason,
    )

    private fun row(id: String, name: String = id, status: CheckStatus? = null) =
        ModuleUploadRules.RowView(id = id, name = name, status = status)

    // ── 筛选 ────────────────────────────────────────────────────────────────

    @Test
    fun `not-recorded holds exactly the two uploadable statuses`() {
        assertTrue(ModuleUploadRules.matchesFilter(CheckStatus.NEW, ModuleUploadRules.Filter.NOT_RECORDED))
        assertTrue(
            ModuleUploadRules.matchesFilter(
                CheckStatus.VERSION_UPDATE,
                ModuleUploadRules.Filter.NOT_RECORDED,
            )
        )
        assertFalse(
            ModuleUploadRules.matchesFilter(
                CheckStatus.RECORDED,
                ModuleUploadRules.Filter.NOT_RECORDED,
            )
        )
    }

    @Test
    fun `unknown and not-yet-checked never count as not recorded`() {
        // 「不知道」不是「没有」。混进未收录会让用户把已收录的模块再传一遍。
        assertFalse(
            ModuleUploadRules.matchesFilter(
                CheckStatus.UNKNOWN,
                ModuleUploadRules.Filter.NOT_RECORDED,
            )
        )
        assertFalse(ModuleUploadRules.matchesFilter(null, ModuleUploadRules.Filter.NOT_RECORDED))
        assertTrue(ModuleUploadRules.matchesFilter(null, ModuleUploadRules.Filter.UNKNOWN))
        assertTrue(ModuleUploadRules.matchesFilter(CheckStatus.UNKNOWN, ModuleUploadRules.Filter.UNKNOWN))
    }

    @Test
    fun `all passes everything and recorded is exclusive`() {
        CheckStatus.entries.forEach { status ->
            assertTrue(ModuleUploadRules.matchesFilter(status, ModuleUploadRules.Filter.ALL))
        }
        assertTrue(ModuleUploadRules.matchesFilter(null, ModuleUploadRules.Filter.ALL))
        assertTrue(ModuleUploadRules.matchesFilter(CheckStatus.RECORDED, ModuleUploadRules.Filter.RECORDED))
        assertFalse(ModuleUploadRules.matchesFilter(CheckStatus.NEW, ModuleUploadRules.Filter.RECORDED))
    }

    @Test
    fun `visible rows filter, search and sort by name`() {
        val rows = listOf(
            row("zeta", name = "Zeta", status = CheckStatus.NEW),
            row("alpha", name = "Alpha", status = CheckStatus.RECORDED),
            row("beta", name = "Beta", status = null),
        )

        val sorted = ModuleUploadRules.visibleRows(rows, ModuleUploadRules.Filter.ALL, "")
        assertEquals(listOf("alpha", "beta", "zeta"), sorted.map { it.id })

        val onlyNew = ModuleUploadRules.visibleRows(rows, ModuleUploadRules.Filter.NOT_RECORDED, "")
        assertEquals(listOf("zeta"), onlyNew.map { it.id })

        // 搜索比 id 与名称，且大小写不敏感。
        assertEquals(
            listOf("beta"),
            ModuleUploadRules.visibleRows(rows, ModuleUploadRules.Filter.ALL, "BET").map { it.id },
        )
        assertEquals(
            listOf("zeta"),
            ModuleUploadRules.visibleRows(rows, ModuleUploadRules.Filter.ALL, "zet").map { it.id },
        )
    }

    // ── 状态文案 ────────────────────────────────────────────────────────────

    @Test
    fun `every status has its own title and summary`() {
        val copies = listOf(
            ModuleUploadRules.statusCopy(null),
            ModuleUploadRules.statusCopy(CheckStatus.UNKNOWN),
            ModuleUploadRules.statusCopy(CheckStatus.NEW),
            ModuleUploadRules.statusCopy(CheckStatus.VERSION_UPDATE),
            ModuleUploadRules.statusCopy(CheckStatus.RECORDED),
        )
        assertEquals(5, copies.map { it.title }.toSet().size)
        assertEquals(5, copies.map { it.summary }.toSet().size)
    }

    @Test
    fun `not-checked and unknown are worded differently`() {
        // 一个是「点继续查」，一个是「等网络恢复」：两句不能是同一句。
        val notChecked = ModuleUploadRules.statusCopy(null)
        val unknown = ModuleUploadRules.statusCopy(CheckStatus.UNKNOWN)
        assertNotEquals(notChecked.title, unknown.title)
        assertNotEquals(notChecked.summary, unknown.summary)
        assertEquals(R.string.module_upload_status_not_checked, notChecked.title)
        assertEquals(R.string.module_upload_status_unknown, unknown.title)
    }

    // ── 本地限制 ────────────────────────────────────────────────────────────

    private val limits = BatchLimits(maxModules = 3, maxBytes = 1_000L, maxTotalBytes = 2_000L)

    @Test
    fun `limits pass when everything fits`() {
        assertEquals(
            ModuleUploadRules.LimitProblem.NONE,
            ModuleUploadRules.limitProblem(2, listOf(500L, 600L), limits),
        )
    }

    @Test
    fun `too many modules is caught before upload`() {
        assertEquals(
            ModuleUploadRules.LimitProblem.TOO_MANY,
            ModuleUploadRules.limitProblem(4, listOf(1L, 1L, 1L, 1L), limits),
        )
    }

    @Test
    fun `a single oversized zip is distinguished from a batch that is too large`() {
        assertEquals(
            ModuleUploadRules.LimitProblem.SINGLE_TOO_BIG,
            ModuleUploadRules.limitProblem(2, listOf(1_500L, 100L), limits),
        )
        // 每个都不超单个上限，但加起来超总量：这是另一句话。
        assertEquals(
            ModuleUploadRules.LimitProblem.TOTAL_TOO_BIG,
            ModuleUploadRules.limitProblem(3, listOf(900L, 900L, 900L), limits),
        )
    }

    @Test
    fun `missing limits blocks locally`() {
        // 没取到服务端限制 = 不知道边界：不能拿猜出来的 8 / 8 MiB 放行，
        // 也不能让用户白传一整批再被服务端拒。界面要显示「暂时拿不到上限」。
        assertEquals(
            ModuleUploadRules.LimitProblem.LIMITS_UNKNOWN,
            ModuleUploadRules.limitProblem(999, listOf(Long.MAX_VALUE), null),
        )
    }

    @Test
    fun `zero limits are unknown rather than unlimited`() {
        // 0 不是「不限」：放行等于把大小闸整个拆掉。
        assertEquals(
            ModuleUploadRules.LimitProblem.LIMITS_UNKNOWN,
            ModuleUploadRules.limitProblem(1, listOf(1L), BatchLimits(8, 0, 1_000)),
        )
        assertEquals(
            ModuleUploadRules.LimitProblem.LIMITS_UNKNOWN,
            ModuleUploadRules.limitProblem(1, listOf(1L), BatchLimits(8, 1_000, 0)),
        )
        assertEquals(
            ModuleUploadRules.LimitProblem.LIMITS_UNKNOWN,
            ModuleUploadRules.limitProblem(1, listOf(1L), BatchLimits(0, 1_000, 1_000)),
        )
    }

    @Test
    fun `check chunks follow the server limit with a fallback of four`() {
        assertEquals(3, ModuleUploadRules.checkChunkSize(limits))
        assertEquals(4, ModuleUploadRules.checkChunkSize(null))
        // 服务端给 0 / 负数属于坏数据：退回兜底值，而不是把待查列表切成 0 条。
        // 兜底刻意低于 worker 的 MAX_MODULES_PER_SUBMIT（8）：worker 调小它时降级路径仍放得过去。
        assertEquals(4, ModuleUploadRules.checkChunkSize(BatchLimits(0, 0, 0)))
        assertEquals(200, ModuleUploadRules.CHECK_CAP)
    }

    // ── 出处 ────────────────────────────────────────────────────────────────

    @Test
    fun `source must be a coolapk link`() {
        assertEquals(
            ModuleUploadRules.SourceProblem.OK,
            ModuleUploadRules.sourceProblem("https://www.coolapk.com/feed/123"),
        )
        assertEquals(
            ModuleUploadRules.SourceProblem.OK,
            ModuleUploadRules.sourceProblem("https://coolapk.com/u/10086001"),
        )
        // 酷安复制出来的链接经常没写协议：网页端与 Worker 都会补 https://，App 不能自己拦掉。
        assertEquals(
            ModuleUploadRules.SourceProblem.OK,
            ModuleUploadRules.sourceProblem("www.coolapk.com/feed/123"),
        )
        assertEquals(
            ModuleUploadRules.SourceProblem.OK,
            ModuleUploadRules.sourceProblem("m.coolapk.com/feed/123"),
        )
        assertEquals(
            ModuleUploadRules.SourceProblem.EMPTY,
            ModuleUploadRules.sourceProblem("   "),
        )
        // 后缀相同的冒名域名必须拒掉。
        assertEquals(
            ModuleUploadRules.SourceProblem.NOT_COOLAPK,
            ModuleUploadRules.sourceProblem("https://evil-coolapk.com/feed/1"),
        )
        // 补协议不能把冒名域名也放进来。
        assertEquals(
            ModuleUploadRules.SourceProblem.NOT_COOLAPK,
            ModuleUploadRules.sourceProblem("evil-coolapk.com/feed/1"),
        )
        assertEquals(
            ModuleUploadRules.SourceProblem.NOT_COOLAPK,
            ModuleUploadRules.sourceProblem("https://example.com/coolapk.com"),
        )
    }

    // ── 口令 ────────────────────────────────────────────────────────────────

    @Test
    fun `proof needs every sha and id`() {
        assertTrue(ModuleUploadRules.proofReady(listOf(zip("a"), zip("b"))))
        assertFalse(ModuleUploadRules.proofReady(emptyList()))
        assertFalse(ModuleUploadRules.proofReady(listOf(zip("a"), zip("b", sha = ""))))
        assertFalse(ModuleUploadRules.proofReady(listOf(zip(""))))
    }

    @Test
    fun `a malformed sha or duplicate id never reaches the hasher`() {
        // proofReady 是组合里求值的前置判据：canonicalProofSet 对坏形状是 require 抛异常，
        // 放进去就是整屏崩掉，而不是「口令还没算完」。
        assertFalse(ModuleUploadRules.proofReady(listOf(zip("a", sha = "A".repeat(64)))))
        assertFalse(ModuleUploadRules.proofReady(listOf(zip("a", sha = "a".repeat(63)))))
        assertFalse(ModuleUploadRules.proofReady(listOf(zip("a"), zip("a", sha = "b".repeat(64)))))
    }

    @Test
    fun `one passphrase covers the whole batch`() {
        val items = listOf(zip("a"), zip("b"), zip("c"))
        val proof = ModuleUploadRules.proofSnapshot(items, "abc123")

        // 契约：整批只有一串 19 个字符（12 位前缀 + "-" + 6 位 nonce）。
        assertEquals(ModuleUploadRules.PROOF_LENGTH, proof.text.length)
        assertEquals(1, proof.text.count { it == '-' })
        assertTrue(proof.text.none { it.isWhitespace() })
    }

    @Test
    fun `proof is stable regardless of the order items were picked`() {
        val a = zip("a")
        val b = zip("b")
        assertEquals(
            ModuleUploadRules.proofSnapshot(listOf(a, b), "abc123"),
            ModuleUploadRules.proofSnapshot(listOf(b, a), "abc123"),
        )
    }

    @Test
    fun `changing an id, a sha or the nonce invalidates the passphrase`() {
        val base = ModuleUploadRules.proofSnapshot(listOf(zip("a"), zip("b")), "abc123")

        assertNotEquals(
            base.text,
            ModuleUploadRules.proofSnapshot(listOf(zip("a"), zip("c")), "abc123").text,
        )
        assertNotEquals(
            base.text,
            ModuleUploadRules.proofSnapshot(
                listOf(zip("a"), zip("b", sha = "b".repeat(64))),
                "abc123",
            ).text,
        )
        assertNotEquals(
            base.text,
            ModuleUploadRules.proofSnapshot(listOf(zip("a"), zip("b")), "zzz999").text,
        )
    }

    @Test
    fun `signature confirmation dies with the batch`() {
        val confirmed = ModuleUploadRules.proofSnapshot(listOf(zip("a")), "abc123").setKey
        val sameSet = ModuleUploadRules.proofSnapshot(listOf(zip("a")), "abc123").setKey
        val changedSet = ModuleUploadRules.proofSnapshot(listOf(zip("a"), zip("b")), "abc123").setKey

        assertTrue(ModuleUploadRules.signatureStillValid(confirmed, sameSet))
        // 集合变了（或换了 nonce 之后用户还没重抄）：勾选必须失效。
        assertFalse(ModuleUploadRules.signatureStillValid(confirmed, changedSet))
        // 换 nonce 也是一串新口令：以前指纹只绑集合，这一格会误判成「还作数」。
        val otherNonce = ModuleUploadRules.proofSnapshot(listOf(zip("a")), "zzz999").setKey
        assertFalse(ModuleUploadRules.signatureStillValid(confirmed, otherNonce))
        assertFalse(ModuleUploadRules.signatureStillValid(null, sameSet))
        assertFalse(ModuleUploadRules.signatureStillValid("", sameSet))
    }

    // ── 提交闸门 ────────────────────────────────────────────────────────────

    @Test
    fun `submit needs every gate`() {
        val defaultItems = listOf(zip("a"))
        fun can(
            items: List<UploadZip> = defaultItems,
            uid: Boolean = true,
            consent: Boolean = true,
            signature: Boolean = true,
            submitting: Boolean = false,
            limit: ModuleUploadRules.LimitProblem = ModuleUploadRules.LimitProblem.NONE,
        ) = ModuleUploadRules.canSubmit(items, uid, true, consent, signature, submitting, limit)

        assertTrue(can())
        assertFalse(can(uid = false))
        assertFalse(can(consent = false))
        assertFalse(can(signature = false))
        assertFalse(can(submitting = true))
        assertFalse(can(limit = ModuleUploadRules.LimitProblem.TOO_MANY))
        assertFalse(can(items = emptyList()))
        // 出处没填 / 不是酷安链接：同样不放行。
        assertFalse(can(items = listOf(zip("a", source = ""))))
        assertFalse(can(items = listOf(zip("a", source = "https://example.com"))))
        // 一个包没算完 sha 也不行。
        assertFalse(can(items = listOf(zip("a"), zip("b", sha = ""))))
        // 手选包的收录状态还没回来时先别放行；已经收录的那一版不重复投。
        assertFalse(can(items = listOf(zip("a").copy(checking = true))))
        assertFalse(can(items = listOf(zip("a").copy(status = CheckStatus.RECORDED))))
        assertTrue(can(items = listOf(zip("a").copy(status = CheckStatus.NEW))))
    }

    /**
     * 按钮的灰与那句「还差 N 项」必须来自同一份判据。
     *
     * 以前界面另抄了一份只有 5 项的小账，按钮实际却要过 9 道门，于是出现过
     * 「还差 0 项才能上传」而按钮是灰的。这条测试锁住两份判据不再分叉。
     */
    @Test
    fun `blockers and canSubmit agree on the same input`() {
        val defaultItems = listOf(zip("a"))
        fun probe(
            items: List<UploadZip> = defaultItems,
            uid: Boolean = true,
            consent: Boolean = true,
            signature: Boolean = true,
            submitting: Boolean = false,
            limit: ModuleUploadRules.LimitProblem = ModuleUploadRules.LimitProblem.NONE,
            sessionActive: Boolean = false,
            submitted: Boolean = false,
        ): Pair<Boolean, List<ModuleUploadRules.SubmitBlocker>> {
            val blockers = ModuleUploadRules.submitBlockers(
                items = items,
                uidReady = uid,
                nicknameReady = true,
                consent = consent,
                signatureValid = signature,
                submitting = submitting,
                limitProblem = limit,
                sessionActive = sessionActive,
                submitted = submitted,
            )
            val can = ModuleUploadRules.canSubmit(
                items = items,
                uidReady = uid,
                nicknameReady = true,
                consent = consent,
                signatureValid = signature,
                submitting = submitting,
                limitProblem = limit,
                sessionActive = sessionActive,
                submitted = submitted,
            )
            return can to blockers
        }

        // 全绿：能传，且一条原因都没有。
        val ok = probe()
        assertTrue(ok.first)
        assertTrue(ok.second.isEmpty())

        // 每一种「传不了」都要在 blockers 里留下对应的那一条。
        assertTrue(
            ModuleUploadRules.SubmitBlocker.UID in probe(uid = false).second,
        )
        assertTrue(
            ModuleUploadRules.SubmitBlocker.CONSENT in probe(consent = false).second,
        )
        assertTrue(
            ModuleUploadRules.SubmitBlocker.PROOF in probe(signature = false).second,
        )
        assertTrue(
            ModuleUploadRules.SubmitBlocker.SUBMITTING in probe(submitting = true).second,
        )
        assertTrue(
            ModuleUploadRules.SubmitBlocker.ALREADY_SUBMITTED in probe(submitted = true).second,
        )
        assertTrue(
            ModuleUploadRules.SubmitBlocker.EMPTY in probe(items = emptyList()).second,
        )
        assertTrue(
            ModuleUploadRules.SubmitBlocker.LIMITS in
                probe(limit = ModuleUploadRules.LimitProblem.TOO_MANY).second,
        )
        assertTrue(
            ModuleUploadRules.SubmitBlocker.CHECKING in
                probe(items = listOf(zip("a").copy(checking = true))).second,
        )
        assertTrue(
            ModuleUploadRules.SubmitBlocker.RECORDED in
                probe(items = listOf(zip("a").copy(status = CheckStatus.RECORDED))).second,
        )
        assertTrue(
            // 空来源现在是「两栏都没填」（ORIGIN）；SOURCE 只留给「填了但不是酷安帖子」。
            ModuleUploadRules.SubmitBlocker.SOURCE in
                probe(items = listOf(zip("a", source = "https://example.com/post"))).second,
        )
        assertTrue(
            ModuleUploadRules.SubmitBlocker.OWNERSHIP in
                probe(items = listOf(zip("a").copy(eligibility = UpdateEligibility.NOT_MINE))).second,
        )

        // 每一组探针都要满足：canSubmit == blockers.isEmpty()。
        listOf(
            probe(),
            probe(uid = false),
            probe(consent = false),
            probe(signature = false),
            probe(submitting = true),
            probe(submitted = true),
            probe(items = emptyList()),
            probe(sessionActive = true, signature = false),
        ).forEach { (can, blockers) ->
            assertEquals(can, blockers.isEmpty())
        }
    }

    /**
     * 「还差 N 项」只数用户动手能消掉的那些。
     *
     * 已提交成功 / 正在查 / 已收录 / 正在上传这几类，用户做什么都消不掉：
     * 把它们算进 N 等于派给他一件做不完的事（界面上就出现「还差 1 项」而按钮怎么点都不亮）。
     */
    @Test
    fun `actionable count excludes states the user cannot change`() {
        val ownership = ModuleUploadRules.submitBlockers(
            items = listOf(zip("a").copy(eligibility = UpdateEligibility.NOT_MINE)),
            uidReady = true,
            nicknameReady = true,
            consent = true,
            signatureValid = true,
            submitting = false,
            limitProblem = ModuleUploadRules.LimitProblem.NONE,
        )
        // 归属被拦不是「用户还得做什么」：他做不了——只有原作者能发更新版本。
        assertEquals(0, ModuleUploadRules.actionableBlockerCount(ownership))
        assertFalse(ModuleUploadRules.hasActionableBlocker(ownership))

        // 但 UID 没核实这种是用户自己能补的，要算进去。
        val uidMissing = ModuleUploadRules.submitBlockers(
            items = listOf(zip("a")),
            uidReady = false,
            nicknameReady = true,
            consent = true,
            signatureValid = true,
            submitting = false,
            limitProblem = ModuleUploadRules.LimitProblem.NONE,
        )
        assertEquals(1, ModuleUploadRules.actionableBlockerCount(uidMissing))
        assertTrue(ModuleUploadRules.hasActionableBlocker(uidMissing))
    }

    @Test
    fun `a valid session replaces the signature requirement`() {
        // 令牌那条路：签名没勾也能放行（服务端认这张九十天有效的令牌）。
        val withSession = ModuleUploadRules.submitBlockers(
            items = listOf(zip("a")),
            uidReady = true,
            nicknameReady = true,
            consent = true,
            signatureValid = false,
            submitting = false,
            limitProblem = ModuleUploadRules.LimitProblem.NONE,
            sessionActive = true,
        )
        assertFalse(ModuleUploadRules.SubmitBlocker.PROOF in withSession)

        // 没有令牌才需要「改签名 + 勾选确认」那条路。
        val withoutSession = ModuleUploadRules.submitBlockers(
            items = listOf(zip("a")),
            uidReady = true,
            nicknameReady = true,
            consent = true,
            signatureValid = false,
            submitting = false,
            limitProblem = ModuleUploadRules.LimitProblem.NONE,
            sessionActive = false,
        )
        assertTrue(ModuleUploadRules.SubmitBlocker.PROOF in withoutSession)
    }

    /**
     * 必填口径与网页端、服务端对齐：作者与描述都是选填。
     *
     * 拦住的只是「名称 / 版本名 / 版本代号」这几项索引里必须有的。以前 App 还额外要求
     * author 与 description，于是同一个包网页能传、手机传不了 —— 两端判据分叉过一次。
     */
    @Test
    fun `author and description are optional but the name is not`() {
        fun blockersOf(items: List<UploadZip>) = ModuleUploadRules.submitBlockers(
            items = items,
            uidReady = true,
            nicknameReady = true,
            consent = true,
            signatureValid = true,
            submitting = false,
            limitProblem = ModuleUploadRules.LimitProblem.NONE,
        )

        assertTrue(blockersOf(listOf(zip("a").copy(author = "", description = ""))).isEmpty())
        // 名称是展示那一行字，网页端必填；空着就要在表单里补，不再靠换包。
        assertTrue(
            ModuleUploadRules.SubmitBlocker.NAME_MISSING in
                blockersOf(listOf(zip("a").copy(name = ""))),
        )
        // 索引键形状：id 必须字母开头、只含字母数字 . _ -；以数字开头形状不合法。
        assertTrue(
            ModuleUploadRules.SubmitBlocker.ID_INVALID in
                blockersOf(listOf(zip("a").copy(id = "1bad-id"))),
        )
        // 版本名空着同样拦：索引那一列没有版本号。
        assertTrue(
            ModuleUploadRules.SubmitBlocker.VERSION_MISSING in
                blockersOf(listOf(zip("a").copy(version = ""))),
        )
        // versionCode 必须是正数：0 / 负数都会被服务端拒。
        assertTrue(
            ModuleUploadRules.SubmitBlocker.VERSION_CODE_INVALID in
                blockersOf(listOf(zip("a").copy(versionCode = 0L))),
        )
        // 形状合法、名称/版本/版本码齐全：这三类阻断一条都不留。
        assertTrue(
            blockersOf(listOf(zip("a").copy(versionCode = 7L))).none {
                it == ModuleUploadRules.SubmitBlocker.ID_INVALID ||
                    it == ModuleUploadRules.SubmitBlocker.NAME_MISSING ||
                    it == ModuleUploadRules.SubmitBlocker.VERSION_MISSING ||
                    it == ModuleUploadRules.SubmitBlocker.VERSION_CODE_INVALID
            }
        )
    }

    /** 没有署名（反查没拿到、也没手填）不该走到提交：索引里那一列会是空的。 */
    @Test
    fun `a missing uploader nickname is its own blocker`() {
        val blockers = ModuleUploadRules.submitBlockers(
            items = listOf(zip("a")),
            uidReady = true,
            nicknameReady = false,
            consent = true,
            signatureValid = true,
            submitting = false,
            limitProblem = ModuleUploadRules.LimitProblem.NONE,
        )
        assertEquals(listOf(ModuleUploadRules.SubmitBlocker.NICKNAME), blockers)
        assertEquals(1, ModuleUploadRules.actionableBlockerCount(blockers))
    }

    @Test
    fun `an upload the server says belongs to someone else never reaches submit`() {
        fun can(items: List<UploadZip>) = ModuleUploadRules.canSubmit(
            items = items,
            uidReady = true,
            nicknameReady = true,
            consent = true,
            signatureValid = true,
            submitting = false,
            limitProblem = ModuleUploadRules.LimitProblem.NONE,
        )

        // 第七条门：服务端明确判给别人时，本地就该拦住 —— 否则用户传完几百 MB 才吃 403。
        assertFalse(can(listOf(zip("a").copy(eligibility = UpdateEligibility.NOT_MINE))))
        // 明确是自己的、或者根本没问出来（UNKNOWN），都照常放行。
        // UNKNOWN 不许拦：它是「不知道」不是「不是你的」，索引抖动时拦了会让谁都没法提交。
        assertTrue(can(listOf(zip("a").copy(eligibility = UpdateEligibility.MINE))))
        assertTrue(can(listOf(zip("a").copy(eligibility = UpdateEligibility.UNKNOWN))))
        // 一批里只要有一枚是别人的，整批不放行。
        assertFalse(
            can(
                listOf(
                    zip("a").copy(eligibility = UpdateEligibility.MINE),
                    zip("b").copy(eligibility = UpdateEligibility.NOT_MINE),
                )
            )
        )
    }

    @Test
    fun `ownership block reason quotes the server and never invents one`() {
        val serverSays = "这个模块由 coolapk:1 收录，只有原作者能发更新版本"
        // 服务端有原话就原样交给界面，本地不替它编原因。
        assertEquals(
            serverSays,
            ModuleUploadRules.ownershipBlockReason(
                listOf(
                    zip("a").copy(
                        eligibility = UpdateEligibility.NOT_MINE,
                        eligibilityReason = serverSays,
                    )
                )
            ),
        )
        // 服务端没给话（纯空白也算没给）：返回空串，由界面取**本地化**兜底句。
        // 这里以前返回一句写死的中文，那句话会原样出现在英文/日文界面上。
        assertEquals(
            "",
            ModuleUploadRules.ownershipBlockReason(
                listOf(zip("a").copy(eligibility = UpdateEligibility.NOT_MINE, eligibilityReason = "   "))
            ),
        )
        // 没有归属问题时不该有理由 —— 界面据此决定这一行显示不显示。
        assertEquals("", ModuleUploadRules.ownershipBlockReason(listOf(zip("a"))))
        // MINE 即使带着一句残留的原话，也不该被界面当成「被拦」的理由。
        assertEquals(
            "",
            ModuleUploadRules.ownershipBlockReason(
                listOf(zip("a").copy(eligibility = UpdateEligibility.MINE, eligibilityReason = serverSays))
            ),
        )
    }

    // ── 杂项 ────────────────────────────────────────────────────────────────

    @Test
    fun `uid input keeps digits only and at most twelve`() {
        assertEquals("10086001", ModuleUploadPrefs.sanitizeUid(" 1008-6001 "))
        assertEquals("123456789012", ModuleUploadPrefs.sanitizeUid("123456789012345"))
        assertEquals("", ModuleUploadPrefs.sanitizeUid("abc"))
    }

    @Test
    fun `byte sizes are readable`() {
        // 与 formatFileSize 同一套单位（KB/MB，不是 KiB/MiB）：界面上「包大小」与
        // 「留存占用」并排显示，两套单位会让用户以为说的是不同东西。
        assertEquals("512 B", ModuleUploadRules.formatBytes(512))
        assertEquals("1 KB", ModuleUploadRules.formatBytes(1024))
        assertEquals("2.0 MB", ModuleUploadRules.formatBytes(2L * 1024 * 1024))
        assertEquals("1.0 GB", ModuleUploadRules.formatBytes(1024L * 1024 * 1024))
    }

    @Test
    fun `byte sizes keep a dot decimal separator in every locale`() {
        // 体积数字要跨语言可比：德语/法语默认 locale 会把小数点写成逗号。
        val original = Locale.getDefault()
        try {
            Locale.setDefault(Locale.GERMANY)
            assertEquals("2.0 MB", ModuleUploadRules.formatBytes(2L * 1024 * 1024))
            Locale.setDefault(Locale.FRANCE)
            assertEquals("2.0 MB", ModuleUploadRules.formatBytes(2L * 1024 * 1024))
        } finally {
            Locale.setDefault(original)
        }
    }

    // ── 上传记录（/mine 归并）────────────────────────────────────────────────

    private fun mine(
        id: String = "module_a",
        name: String = id,
        author: String = "someone",
        version: String = "1.0",
        versionCode: Long = 1L,
        time: Long = 0L,
    ) = MineModule(
        id = id,
        name = name,
        author = author,
        version = version,
        versionCode = versionCode,
        sha256 = "a".repeat(64),
        time = time,
    )

    @Test
    fun `mine rows are merged per module with the newest version first`() {
        // /mine 是扁平的：同一模块投过三版就是三行。归并后一模块一组，版本号大的在前。
        val groups = ModuleUploadRules.groupMine(
            listOf(
                mine("a", versionCode = 1),
                mine("b", versionCode = 7),
                mine("a", versionCode = 3),
                mine("a", versionCode = 2),
            )
        )

        assertEquals(listOf("b", "a"), groups.map { it.id })
        val a = groups.first { it.id == "a" }
        assertEquals(listOf(3L, 2L, 1L), a.versions.map { it.versionCode })
        assertEquals(3L, a.latestVersionCode)
        // 最新那一版就是点开前显示的那一版，别在两处各推一次。
        assertEquals(a.versions.first(), a.latest)
    }

    @Test
    fun `same version code falls back to the newest upload time`() {
        // 同一版重传过（sha 不同、服务端记了两行）：时间新的排前面。
        val groups = ModuleUploadRules.groupMine(
            listOf(
                mine("a", versionCode = 2, time = 100L),
                mine("a", versionCode = 2, time = 900L),
            )
        )
        assertEquals(900L, groups.single().versions.first().time)
    }

    @Test
    fun `a blank name on the newest row is filled from an older one`() {
        // 索引里老条目可能缺名称：取第一个非空值，而不是无脑取第一行。
        val groups = ModuleUploadRules.groupMine(
            listOf(
                mine("a", name = "", versionCode = 5),
                mine("a", name = "实时网速", versionCode = 1),
            )
        )
        assertEquals("实时网速", groups.single().name)
        // 整组都没有名称时留空串：界面按 id 显示，规则层不替它编一个。
        assertEquals("", ModuleUploadRules.groupMine(listOf(mine("b", name = ""))).single().name)
    }

    @Test
    fun `an empty mine list produces no groups`() {
        assertTrue(ModuleUploadRules.groupMine(emptyList()).isEmpty())
    }

    @Test
    fun `uploaded max keeps the highest version per module`() {
        val max = ModuleUploadRules.uploadedMaxVersions(
            listOf(mine("a", versionCode = 1), mine("a", versionCode = 4), mine("b", versionCode = 2))
        )
        assertEquals(mapOf("a" to 4L, "b" to 2L), max)
        assertTrue(ModuleUploadRules.uploadedMaxVersions(emptyList()).isEmpty())
    }

    @Test
    fun `upload update needs a submission, a newer local copy and no recording`() {
        // 三条缺一不可：投过、本地更新、这一版还没被收录。
        assertTrue(ModuleUploadRules.showsUploadUpdate(5, CheckStatus.NEW, 4))
        assertTrue(ModuleUploadRules.showsUploadUpdate(5, CheckStatus.VERSION_UPDATE, 4))
        // 还没查（status == null）也照样提示：不知道收录没有，不等于已经收录了。
        assertTrue(ModuleUploadRules.showsUploadUpdate(5, null, 4))
        // 已经收录：没得传。
        assertFalse(ModuleUploadRules.showsUploadUpdate(5, CheckStatus.RECORDED, 4))
        // 同一版（本地不比投过的新）：不提示。
        assertFalse(ModuleUploadRules.showsUploadUpdate(4, CheckStatus.NEW, 4))
        // 没投过。
        assertFalse(ModuleUploadRules.showsUploadUpdate(5, CheckStatus.NEW, null))
        // 查不了：服务端读不到索引，仍然算「还没收录」，提示照出。
        assertTrue(ModuleUploadRules.showsUploadUpdate(5, CheckStatus.UNKNOWN, 4))
    }

    @Test
    fun `the top bar stays busy through every phase of a refresh`() {
        val idle = ModuleUploadListState(loading = false)
        assertFalse(idle.busy)
        assertTrue(idle.copy(loading = true).busy)
        assertTrue(idle.copy(refreshing = true).busy)
        // 关键这一条：扫描结束、查询才刚开始时 refreshing 已经落回 false。
        // 只看它的话，刷新键会在这里停转，用户会以为刷完了（或者以为没点上）。
        assertTrue(idle.copy(checking = true).busy)
    }
    // ── 来源二选一：出处 / 源码仓库 ─────────────────────────────────────────

    @Test
    fun `repo problem separates empty from malformed`() {
        assertEquals(ModuleUploadRules.RepoProblem.EMPTY, ModuleUploadRules.repoProblem(""))
        assertEquals(ModuleUploadRules.RepoProblem.EMPTY, ModuleUploadRules.repoProblem("   "))
        assertEquals(
            ModuleUploadRules.RepoProblem.OK,
            ModuleUploadRules.repoProblem("https://github.com/owner/repo"),
        )
        // 填了但形状不对，必须与「没填」分开：一个该提醒改，一个该提醒补。
        assertEquals(
            ModuleUploadRules.RepoProblem.INVALID,
            ModuleUploadRules.repoProblem("https://gitlab.com/owner/repo"),
        )
    }

    @Test
    fun `a valid repo replaces the coolapk source`() {
        val blockers = blockersOf(listOf(zip(source = "", repoUrl = "https://github.com/o/r")))
        assertTrue(blockers.isEmpty())
    }

    @Test
    fun `an index-bound repo is enough to submit without typing anything`() {
        // 索引里已经绑了仓库：表单留空表示「沿用」，不该逼用户再抄一遍地址。
        val blockers = blockersOf(
            listOf(zip(source = "", repoUrl = "", indexRepoUrl = "https://github.com/o/r")),
        )
        assertTrue(blockers.isEmpty())
    }

    @Test
    fun `both origins missing blocks the batch`() {
        val blockers = blockersOf(listOf(zip(source = "", repoUrl = "")))
        assertEquals(listOf(ModuleUploadRules.SubmitBlocker.ORIGIN), blockers)
    }

    @Test
    fun `a malformed repo is reported as its own problem`() {
        val blockers = blockersOf(listOf(zip(source = "", repoUrl = "not a repo")))
        assertEquals(listOf(ModuleUploadRules.SubmitBlocker.REPO), blockers)
    }

    @Test
    fun `a non-coolapk source is still rejected even with a repo`() {
        // 「来源」这一栏的语义没变：填了就必须是酷安帖子；不想填就走仓库。
        val blockers = blockersOf(
            listOf(zip(source = "https://example.com/post", repoUrl = "https://github.com/o/r")),
        )
        assertEquals(listOf(ModuleUploadRules.SubmitBlocker.SOURCE), blockers)
    }

    // ── 作者主页：选填，填了就必须是那个平台的用户页 ─────────────────────────

    @Test
    fun `author problems separate empty from malformed`() {
        // 空是合法的：老模块没有这两个字段，新模块也可以不填，服务端会沿用旧值。
        assertEquals(ModuleUploadRules.AuthorProblem.EMPTY, ModuleUploadRules.authorCoolapkProblem(""))
        assertEquals(ModuleUploadRules.AuthorProblem.EMPTY, ModuleUploadRules.authorGithubProblem("  "))
        assertEquals(
            ModuleUploadRules.AuthorProblem.OK,
            ModuleUploadRules.authorCoolapkProblem("https://www.coolapk.com/u/123456"),
        )
        assertEquals(
            ModuleUploadRules.AuthorProblem.OK,
            ModuleUploadRules.authorGithubProblem("https://github.com/octocat"),
        )
        // 填了但指错地方，必须与「没填」分开：一个该提醒改，一个什么都不用做。
        assertEquals(
            ModuleUploadRules.AuthorProblem.INVALID,
            ModuleUploadRules.authorCoolapkProblem("https://www.coolapk.com/feed/1"),
        )
        assertEquals(
            ModuleUploadRules.AuthorProblem.INVALID,
            ModuleUploadRules.authorGithubProblem("https://github.com/octocat/repo"),
        )
    }

    @Test
    fun `author links are optional and do not block a batch`() {
        val blockers = blockersOf(listOf(zip(authorCoolapkUrl = "", authorGithubUrl = "")))
        assertTrue(blockers.isEmpty())
        val filled = blockersOf(
            listOf(
                zip(
                    authorCoolapkUrl = "https://www.coolapk.com/u/123456",
                    authorGithubUrl = "https://github.com/octocat",
                ),
            ),
        )
        assertTrue(filled.isEmpty())
    }

    @Test
    fun `a malformed author coolapk link is its own blocker`() {
        val blockers = blockersOf(listOf(zip(authorCoolapkUrl = "https://www.coolapk.com/u/12")))
        assertEquals(listOf(ModuleUploadRules.SubmitBlocker.AUTHOR_COOLAPK), blockers)
    }

    @Test
    fun `a malformed author github link is its own blocker`() {
        val blockers = blockersOf(listOf(zip(authorGithubUrl = "https://www.github.com/octocat")))
        assertEquals(listOf(ModuleUploadRules.SubmitBlocker.AUTHOR_GITHUB), blockers)
    }

    @Test
    fun `both author fields malformed reports both`() {
        val blockers = blockersOf(
            listOf(zip(authorCoolapkUrl = "nope", authorGithubUrl = "nope")),
        )
        assertEquals(
            listOf(
                ModuleUploadRules.SubmitBlocker.AUTHOR_COOLAPK,
                ModuleUploadRules.SubmitBlocker.AUTHOR_GITHUB,
            ),
            blockers,
        )
    }

    private fun blockersOf(items: List<UploadZip>): List<ModuleUploadRules.SubmitBlocker> =
        ModuleUploadRules.submitBlockers(
            items = items,
            uidReady = true,
            nicknameReady = true,
            consent = true,
            signatureValid = true,
            submitting = false,
            limitProblem = ModuleUploadRules.LimitProblem.NONE,
        )

    // ── 候选批（nextBatch）：钉住「排在后面的行永远轮不到」这个回归 ─────────────

    @Test
    fun `a batch takes the first cap rows and the tail lands in the next batch`() {
        val rows = (0 until 250).map { uploadRow("m" + it.toString().padStart(3, '0')) }

        val first = ModuleUploadRules.nextBatch(rows, emptySet(), emptySet(), force = false)
        assertEquals(ModuleUploadRules.CHECK_CAP, first.size)
        assertEquals("m000", first.first().id)
        assertEquals("m199", first.last().id)

        val asked = first.map { it.id }.toSet()
        val second = ModuleUploadRules.nextBatch(rows, asked, emptySet(), force = false)
        assertEquals(50, second.size)
        assertEquals("m200", second.first().id)
        // 钉子：尾部那行必须在第二批里，否则就是「超出一批的行永远查不到」那个 bug。
        assertEquals("m249", second.last().id)

        val third = ModuleUploadRules.nextBatch(rows, asked + second.map { it.id }, emptySet(), force = false)
        assertTrue(third.isEmpty())
    }

    @Test
    fun `the tail is still reached when the earlier rows keep failing`() {
        val rows = (0 until 250).map { uploadRow("m" + it.toString().padStart(3, '0')) }
        // 第一批整批失败：它们已从 checkedIds 撤下，但本趟记在 askedThisRun 里，
        // 所以下一批必须是尾巴，而不是原地重问前 200 行。
        val asked = rows.take(200).map { it.id }.toSet()

        val next = ModuleUploadRules.nextBatch(rows, asked, emptySet(), force = false)
        assertEquals(50, next.size)
        assertEquals("m249", next.last().id)
    }

    @Test
    fun `rows already asked in this run never come back as candidates`() {
        val rows = listOf(uploadRow("a"), uploadRow("b"), uploadRow("c"))
        val asked = setOf("a", "b", "c")

        assertTrue(ModuleUploadRules.nextBatch(rows, asked, emptySet(), force = false).isEmpty())
        // force（手动刷新）也绕不过：否则同一趟里会对同一行反复发请求，循环就不收敛了。
        assertTrue(ModuleUploadRules.nextBatch(rows, asked, emptySet(), force = true).isEmpty())
    }

    @Test
    fun `a failed row is retried in the next run but not again in this one`() {
        val rows = listOf(uploadRow("a", CheckStatus.RECORDED), uploadRow("b"))

        // checkedIds 里躺着的 id 不再入候选。
        assertTrue(ModuleUploadRules.nextBatch(rows, setOf("b"), setOf("a", "b"), force = false).isEmpty())

        // 失败行被撤出 checkedIds，但本趟已经碰过它：本趟仍不得重回候选（终止性）。
        assertTrue(ModuleUploadRules.nextBatch(rows, setOf("b"), setOf("a"), force = false).isEmpty())

        // 下一趟 startCheck 带着新的空 askedThisRun 来，它就能被捞回去重问。
        assertEquals(
            listOf("b"),
            ModuleUploadRules.nextBatch(rows, emptySet(), setOf("a"), force = false).map { it.id },
        )
    }

    @Test
    fun `unknown rows are retried as candidates but only once per run`() {
        // UNKNOWN 是「没问出来」不是结论：下一趟还要捞回来重查，否则会一直卡在「未知」。
        val rows = listOf(uploadRow("a", CheckStatus.UNKNOWN), uploadRow("b", CheckStatus.RECORDED))

        assertEquals(
            listOf("a"),
            ModuleUploadRules.nextBatch(rows, emptySet(), emptySet(), force = false).map { it.id },
        )
        // 同一趟里已经问过的不再回来（保证失败重试时循环能收敛）。
        assertTrue(ModuleUploadRules.nextBatch(rows, setOf("a"), emptySet(), force = false).isEmpty())
    }

    @Test
    fun `force ignores conclusions and checked ids but not this run asked set`() {
        val rows = listOf(uploadRow("a", CheckStatus.RECORDED), uploadRow("b", CheckStatus.NEW), uploadRow("c"))
        val checked = setOf("a", "b", "c")

        assertTrue(ModuleUploadRules.nextBatch(rows, emptySet(), checked, force = false).isEmpty())
        assertEquals(
            listOf("a", "b", "c"),
            ModuleUploadRules.nextBatch(rows, emptySet(), checked, force = true).map { it.id },
        )
    }

    // ── 资料完整度 ──────────────────────────────────────────────────────────

    @Test
    fun `completeness counts seven fields and missing suggestions do not block`() {
        // zip() 默认已填名称/作者/描述/出处；仓库与两个作者主页空着，正好 4 / 7。
        val result = ModuleUploadRules.completenessOf(zip())

        assertEquals(7, result.total)
        assertEquals(4, result.filled)
        assertFalse(result.allOk)
        assertEquals(0, result.badCount)
        assertEquals(3, result.pendingCount)
        assertEquals(3, result.missingSuggested.size)
        assertEquals(4f / 7f, result.fraction, 0.0001f)
    }

    @Test
    fun `completeness reaches seven of seven when every field is valid`() {
        val item = zip(
            repoUrl = "https://github.com/LSPosed/LSPosed",
            authorCoolapkUrl = "https://www.coolapk.com/u/123456",
            authorGithubUrl = "https://github.com/torvalds",
        )
        val result = ModuleUploadRules.completenessOf(item)

        assertTrue(result.allOk)
        assertEquals(7, result.filled)
        assertEquals(1f, result.fraction, 0.0001f)
        assertTrue(result.missingSuggested.isEmpty())
    }

    @Test
    fun `invalid url fields are flagged bad and blank name is not a suggestion`() {
        val item = zip(
            source = "not-a-coolapk-link",
            repoUrl = "not-a-github-repo",
            authorCoolapkUrl = "https://example.com/u/123456",
            authorGithubUrl = "https://example.com/torvalds",
        ).copy(name = "", author = "", description = "")
        val result = ModuleUploadRules.completenessOf(item)

        assertEquals(0, result.filled)
        assertEquals(4, result.badCount)
        // 名称为空属于必填缺失，不应被当成「建议补充」去计数；作者和描述才是建议项。
        assertEquals(2, result.missingSuggested.size)
        assertEquals(7, result.pendingCount)
        assertTrue(
            result.items.first { it.field == ModuleUploadRules.CompletenessField.NAME }.state ==
                ModuleUploadRules.CompletenessState.MISSING
        )
    }

    @Test
    fun `index values count as filled when the input is left blank to inherit`() {
        val item = zip(
            indexRepoUrl = "https://github.com/LSPosed/LSPosed",
            indexAuthorCoolapkUrl = "https://www.coolapk.com/u/123456",
            indexAuthorGithubUrl = "https://github.com/torvalds",
        )
        val result = ModuleUploadRules.completenessOf(item)

        assertTrue(result.allOk)
        assertEquals(7, result.filled)
    }

    private fun uploadRow(id: String, status: CheckStatus? = null) = UploadRow(
        id = id,
        name = id,
        author = "author",
        version = "1.0",
        versionCode = 1L,
        description = "",
        enabled = true,
        remove = false,
        metamodule = false,
        status = status,
    )
}
