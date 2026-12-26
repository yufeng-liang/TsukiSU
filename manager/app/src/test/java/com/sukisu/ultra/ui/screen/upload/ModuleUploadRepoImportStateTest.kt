package com.sukisu.ultra.ui.screen.upload

import com.sukisu.ultra.R
import com.sukisu.ultra.ui.util.ContributionText
import com.sukisu.ultra.ui.util.ModuleContribution
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 仓库导入弹窗轮询状态机 [decideRepoImportPoll] 的纯 JVM 单测。
 *
 * 全部用例都**真实调用抽出的纯函数**（而不是在测试里复制一遍 when 分支），钉住这些一旦写错
 * 就会直接坑用户的口径：
 * - 首次 choose 才展示候选；choose 提交后读到的旧 choose 必须忽略、继续轮询（回归点）；
 * - ready 必须校验 module.id / sha256 / size，合法时产出的 [RemoteZip] 就是 onReady 的参数；
 * - error/failed 走统一的本地化错误码映射；空候选报 choose_required；
 * - null / 中间态 / 未知 state 一律继续等，不提前结束轮询。
 *
 * 文案只比资源 id（[ContributionText.Res.id]），不渲染中文：纯 JVM 没有 Android Context，
 * 与 ModuleContributionTest 的断言方式一致。
 */
class ModuleUploadRepoImportStateTest {

    private val ticket = "0123456789abcdef0123456789abcdef"
    private val validSha = "a".repeat(64)
    private val fallbackRepoUrl = "https://github.com/owner/repo"

    private fun candidate(
        assetId: Long = 10L,
        tag: String = "v1.0",
        assetName: String = "demo-v1.0.zip",
        size: Long = 2048L,
    ) = ModuleContribution.RepoImportCandidate(
        releaseId = 1L,
        assetId = assetId,
        tag = tag,
        assetName = assetName,
        size = size,
        prerelease = false,
        publishedAt = "2026-12-27T00:00:00Z",
        digest = "",
    )

    private fun module(id: String = "demo_module") = ModuleContribution.RepoImportModule(
        id = id,
        name = "Demo",
        version = "1.0",
        versionCode = 1L,
        author = "someone",
        description = "desc",
        updateJson = "",
    )

    private fun status(
        state: String,
        candidates: List<ModuleContribution.RepoImportCandidate> = emptyList(),
        module: ModuleContribution.RepoImportModule? = null,
        sha256: String = validSha,
        size: Long = 1024L,
        repo: String = "https://github.com/owner/repo",
        message: String = "",
        code: String = "",
    ) = ModuleContribution.RepoImportStatus(
        state = state,
        ticket = ticket,
        repo = repo,
        candidates = candidates,
        module = module,
        sha256 = sha256,
        size = size,
        message = message,
        code = code,
    )

    /** 测试里的统一入口：allowChoose 默认 true（prepare 后的首次轮询）。 */
    private fun decide(
        status: ModuleContribution.RepoImportStatus?,
        allowChoose: Boolean = true,
        fallbackRepoUrl: String = this.fallbackRepoUrl,
    ): RepoImportPollStep = decideRepoImportPoll(
        status = status,
        allowChoose = allowChoose,
        ticket = ticket,
        fallbackRepoUrl = fallbackRepoUrl,
    )

    private inline fun <reified T : RepoImportPollStep> expectStep(step: RepoImportPollStep): T =
        step as? T
            ?: throw AssertionError("期望 ${T::class.simpleName}，实际是 $step")

    private fun resId(error: ContributionText): Int =
        (error as? ContributionText.Res)?.id
            ?: throw AssertionError("期望资源文案 ContributionText.Res，实际是 $error")

    // ── choose：首次展示候选；choose 后忽略旧 choose ─────────────────────────

    @Test
    fun `initial choose with candidates shows them`() {
        val candidates = listOf(
            candidate(assetId = 10L, assetName = "a-v1.0.zip"),
            candidate(assetId = 11L, assetName = "b-v1.0.zip"),
        )

        val step = decide(status("choose", candidates = candidates), allowChoose = true)

        val shown = expectStep<RepoImportPollStep.ShowCandidates>(step)
        assertEquals(candidates, shown.candidates)
    }

    @Test
    fun `stale choose after choosing is ignored and keeps waiting`() {
        // 回归：/choose 成功后 Worker 已把票据记为 chosen，但新 Actions 还没把 status.json
        // 从 choose 翻成 resolving（通常 10~40s）。这段时间读到旧 choose：
        // 1) 有候选也不能再弹候选页（否则轮询提前结束、用户被迫重点一次）；
        // 2) 候选为空也不能报 choose_required——那是「从没选过」才该出现的错误。
        val withCandidates = status("choose", candidates = listOf(candidate()))
        assertEquals(
            RepoImportPollStep.Wait,
            decide(withCandidates, allowChoose = false),
        )

        val emptyCandidates = status("choose", candidates = emptyList())
        assertEquals(
            RepoImportPollStep.Wait,
            decide(emptyCandidates, allowChoose = false),
        )
    }

    @Test
    fun `choose with empty candidates reports choose required`() {
        val step = decide(status("choose", candidates = emptyList()), allowChoose = true)

        val required = expectStep<RepoImportPollStep.ChooseRequired>(step)
        assertEquals(
            R.string.module_upload_repo_import_choose_required,
            resId(required.error),
        )
    }

    // ── ready：校验 + 构造 RemoteZip（即 onReady 的两个参数）─────────────────

    @Test
    fun `ready with valid fields builds RemoteZip and carries module`() {
        val mod = module()

        val step = decide(
            status(
                state = "ready",
                module = mod,
                // 大写 hex 也要被 trim + 小写归一化后再放进 RemoteZip。
                sha256 = "A".repeat(64),
                size = 4096L,
                repo = "https://github.com/owner/repo",
            ),
        )

        val ready = expectStep<RepoImportPollStep.Ready>(step)
        assertEquals(ticket, ready.remoteZip.ticket)
        // status.repo 是 Actions 写入的完整仓库 URL，优先于用户输入。
        assertEquals("https://github.com/owner/repo", ready.remoteZip.repoUrl)
        assertEquals(validSha, ready.remoteZip.sha256)
        assertEquals(4096L, ready.remoteZip.size)
        // Controller 原样把这两个对象交给 onReady，模块字段不能在这一层被复制/改写。
        assertEquals(mod, ready.module)
    }

    @Test
    fun `ready with blank status repo falls back to the typed repository url`() {
        val step = decide(
            status("ready", module = module(), repo = "   "),
            fallbackRepoUrl = fallbackRepoUrl,
        )

        val ready = expectStep<RepoImportPollStep.Ready>(step)
        assertEquals(fallbackRepoUrl, ready.remoteZip.repoUrl)
    }

    @Test
    fun `ready accepts a sha padded with whitespace and normalizes it`() {
        val padded = " \n\t" + validSha + " \t "

        val ready = expectStep<RepoImportPollStep.Ready>(
            decide(status("ready", module = module(), sha256 = padded)),
        )

        assertEquals(validSha, ready.remoteZip.sha256)
    }

    @Test
    fun `ready with missing or invalid fields reports not ready`() {
        val invalidCases = listOf(
            "module missing" to status("ready", module = null),
            "blank module id" to status("ready", module = module(id = "   ")),
            "sha too short" to status("ready", module = module(), sha256 = "abc123"),
            "sha wrong charset" to status("ready", module = module(), sha256 = "g".repeat(64)),
            "sha wrong length" to status("ready", module = module(), sha256 = "a".repeat(63)),
            "size zero" to status("ready", module = module(), size = 0L),
            "size negative" to status("ready", module = module(), size = -1L),
        )

        for ((label, invalidStatus) in invalidCases) {
            val step = decide(invalidStatus)
            val notReady = expectStep<RepoImportPollStep.NotReady>(step)
            assertEquals(
                "$label 应映射到 not_ready 文案",
                R.string.module_upload_repo_import_not_ready,
                resId(notReady.error),
            )
        }
    }

    // ── error / failed：本地化错误码映射 ───────────────────────────────────

    @Test
    fun `error and failed states both map machine codes to localized copy`() {
        // 两种失败 state 走同一条映射：先认本功能专属码。
        for (state in listOf("error", "failed")) {
            val session = expectStep<RepoImportPollStep.Failed>(
                decide(status(state, code = "session_expired", message = "ignored")),
            )
            assertEquals(
                "$state + session_expired 应引导核实身份",
                R.string.module_upload_repo_import_need_session,
                resId(session.error),
            )
        }

        val ticketMissing = expectStep<RepoImportPollStep.Failed>(
            decide(status("failed", code = "ticket_expired")),
        )
        assertEquals(
            R.string.module_upload_repo_import_ticket_missing,
            resId(ticketMissing.error),
        )

        val notReady = expectStep<RepoImportPollStep.Failed>(
            decide(status("failed", code = "module_not_ready")),
        )
        assertEquals(
            R.string.module_upload_repo_import_not_ready,
            resId(notReady.error),
        )

        val chooseRequired = expectStep<RepoImportPollStep.Failed>(
            decide(status("error", code = "choose_required")),
        )
        assertEquals(
            R.string.module_upload_repo_import_choose_required,
            resId(chooseRequired.error),
        )
    }

    @Test
    fun `error with an unknown code keeps the server message as raw text`() {
        // status.json 固定 HTTP 200，未知 code 落到通用映射的 2xx 分支：
        // 服务端原话必须原样保留（Raw），不能被一句通用兜底吞掉。
        val failed = expectStep<RepoImportPollStep.Failed>(
            decide(status("error", code = "some_new_code", message = "服务端原话")),
        )

        assertEquals(ContributionText.Raw("服务端原话"), failed.error)
    }

    @Test
    fun `error with blank code and message still carries a fallback copy`() {
        val failed = expectStep<RepoImportPollStep.Failed>(decide(status("failed")))

        assertTrue(failed.error is ContributionText.Res)
        assertEquals(
            R.string.module_upload_rejected_later,
            resId(failed.error),
        )
    }

    // ── 继续等待：null / 中间态 / 未知 state ───────────────────────────────

    @Test
    fun `null busy and unknown statuses keep polling`() {
        // 没读到合法 JSON：下一轮再试。
        assertEquals(RepoImportPollStep.Wait, decide(null))

        // queued / resolving / archiving 是契约里的中间态；done 由提交后的 ViewModel
        // pollRemoteArchive 负责，本弹窗轮询不提前结束；其余未知 state 同样继续等。
        for (state in listOf("queued", "resolving", "archiving", "done", "some_future_state")) {
            assertEquals(
                "$state 不应结束轮询",
                RepoImportPollStep.Wait,
                decide(status(state)),
            )
        }
    }
}
