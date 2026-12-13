package com.sukisu.ultra.ui.util

import com.sukisu.ultra.R
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * 批量投稿的纯 JVM 钉子。
 *
 * 这里的三条 v2 黄金值是用 Node 的 `crypto` 按 Worker `proof.ts` 同一算法独立算出来的，
 * 不是从 Kotlin 反推的——否则测试只是在证明「Kotlin 等于 Kotlin」。
 */
class ContributionBatchTest {

    private val shaA = "a".repeat(64)
    private val shaB = "b".repeat(64)
    private val shaC = "c".repeat(64)

    private fun item(id: String, sha: String) = ProofItem(id, sha)

    @Test
    fun `v2 golden - single item`() {
        val items = listOf(item("demo", shaA))
        assertEquals("04b95a88fc09", ContributionBatch.proofPrefixV2(items))
        assertEquals("04b95a88fc09-abc123", ContributionBatch.proofTextV2(items, "abc123"))
    }

    @Test
    fun `v2 golden - two items ignores input order`() {
        val items = listOf(item("demo", shaA), item("alpha", shaB))
        assertEquals("8b33dae199af", ContributionBatch.proofPrefixV2(items))
        assertEquals("8b33dae199af-abc123", ContributionBatch.proofTextV2(items, "abc123"))
        // 反过来喂同一套，前缀必须一样。
        assertEquals(
            "8b33dae199af",
            ContributionBatch.proofPrefixV2(items.reversed()),
        )
    }

    @Test
    fun `v2 golden - three items with a Chinese id`() {
        val items = listOf(item("demo", shaA), item("alpha", shaB), item("中文模块", shaC))
        val canon = ContributionBatch.canonicalProofSet(items)
        assertEquals(
            "alpha:$shaB,demo:$shaA,中文模块:$shaC",
            canon,
        )
        assertEquals("eaa48e138662", ContributionBatch.proofPrefixV2(items))
        assertEquals("eaa48e138662-abc123", ContributionBatch.proofTextV2(items, "abc123"))
        // 输入顺序不能改变结果（排序是这套的一部分）。
        assertEquals(
            "eaa48e138662",
            ContributionBatch.proofPrefixV2(items.reversed()),
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun `canonical set rejects empty`() {
        ContributionBatch.canonicalProofSet(emptyList())
    }

    @Test(expected = IllegalArgumentException::class)
    fun `canonical set rejects bad sha`() {
        ContributionBatch.canonicalProofSet(listOf(item("demo", "A".repeat(64))))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `canonical set rejects duplicate id`() {
        ContributionBatch.canonicalProofSet(listOf(item("demo", shaA), item("demo", shaB)))
    }

    @Test
    fun `manifest carries version and per-module fields`() {
        val modules = listOf(
            batchZip("demo", "a.zip", shaA.uppercase(), "https://www.coolapk.com/feed/1"),
            batchZip("other", "b.zip", shaB, "https://www.coolapk.com/feed/2"),
        )
        val json = JSONObject(ContributionBatch.buildManifestJson(modules))
        assertEquals("batch-v1", json.getString("version"))
        val arr = json.getJSONArray("modules")
        assertEquals(2, arr.length())
        val first = arr.getJSONObject(0)
        assertEquals("demo", first.getString("id"))
        assertEquals(shaA, first.getString("sha256")) // 声明值统一小写
        assertEquals("https://www.coolapk.com/feed/1", first.getString("source"))
        assertEquals(7L, first.getLong("versionCode"))
        assertEquals("Demo", first.getString("name"))
        assertEquals("1.0", first.getString("version"))
        assertEquals("me", first.getString("author"))
        assertEquals("desc", first.getString("description"))
    }

    @Test
    fun `multipart puts manifest first and zips in manifest order`() {
        val modules = listOf(
            batchZip("demo", "a.zip", shaA, "https://www.coolapk.com/feed/1"),
            batchZip("other", "b.zip", shaB, "https://www.coolapk.com/feed/2"),
        )
        val body = ModuleContribution.buildBatchBody(modules, "nick", "1000", "abc123")
        val dispositions = body.parts.map { part ->
            part.headers?.get("Content-Disposition").orEmpty()
        }
        // 共享字段恒在顶层，形状不随登录状态变：manifest 必须第一，session 恒发
        // （空串也发），zip 按 manifest 顺序排在最后。
        assertEquals(8, dispositions.size)
        assertTrue(dispositions[0].contains("name=\"manifest\""))
        assertTrue(dispositions[1].contains("name=\"uploader\""))
        assertTrue(dispositions[2].contains("name=\"coolapkUid\""))
        assertTrue(dispositions[3].contains("name=\"pledge\""))
        assertTrue(dispositions[4].contains("name=\"nonce\""))
        assertTrue(dispositions[5].contains("name=\"session\""))
        assertTrue(dispositions[6].contains("name=\"zip\""))
        assertTrue(dispositions[6].contains("filename=\"a.zip\""))
        assertTrue(dispositions[7].contains("name=\"zip\""))
        assertTrue(dispositions[7].contains("filename=\"b.zip\""))
    }

    /**
     * 上传时的 part 文件名有三档，顺序不能换。
     *
     * 背景：staging 里那份 zip 叫 `upload-xxxxxxxx.zip`（随机临时名），拿它当资产名
     * 会让服务端索引里全是随机串；但旧调用点不传 fileName，那时还得按真实文件名走。
     */
    @Test
    fun `zip part filename prefers the caller supplied name`() {
        val withName = ModuleContribution.buildBatchBody(
            listOf(
                batchZip(
                    "demo",
                    "upload-1234.zip",
                    shaA,
                    "https://www.coolapk.com/feed/1",
                    fileName = "demo-7.zip",
                ),
            ),
            "nick",
            "1000",
            "abc123",
        )
        assertTrue(
            withName.parts[6].headers?.get("Content-Disposition").orEmpty()
                .contains("filename=\"demo-7.zip\""),
        )

        // 不传 fileName：退回真实文件名（旧调用点的行为不变）。
        val withoutName = ModuleContribution.buildBatchBody(
            listOf(batchZip("demo", "real.zip", shaA, "https://www.coolapk.com/feed/1")),
            "nick",
            "1000",
            "abc123",
        )
        assertTrue(
            withoutName.parts[6].headers?.get("Content-Disposition").orEmpty()
                .contains("filename=\"real.zip\""),
        )
    }

    @Test
    fun `multipart carries the session token when one is given`() {
        val modules = listOf(
            batchZip("demo", "a.zip", shaA, "https://www.coolapk.com/feed/1"),
        )
        val token = "a".repeat(64)
        val body = ModuleContribution.buildBatchBody(modules, "nick", "1000", "abc123", token)
        val session = body.parts[5].body?.let { okio.Buffer().also { buf -> it.writeTo(buf) }.readUtf8() }.orEmpty()
        assertEquals(token, session)
        // manifest 仍是第一个 part —— 令牌在场也不能把它挤到后面。
        assertTrue(body.parts[0].headers?.get("Content-Disposition").orEmpty().contains("name=\"manifest\""))
    }

    @Test
    fun `local gate blocks when limits are unknown`() {
        assertEquals(
            text(R.string.module_upload_limit_unknown),
            ContributionBatch.localRejection(listOf(batchZip("demo", "a.zip", shaA, "https://www.coolapk.com/feed/1")), null),
        )
    }

    @Test
    fun `local gate treats zero limits as unknown`() {
        // 0 不是「不限」：三个上限里任何一个没读到，大小闸就等于被拆掉，必须先拦住。
        val modules = listOf(batchZip("demo", "a.zip", shaA, "https://www.coolapk.com/feed/1"))
        for (limits in listOf(
            BatchLimits(maxModules = 8, maxBytes = 0, maxTotalBytes = 1000),
            BatchLimits(maxModules = 8, maxBytes = 100, maxTotalBytes = 0),
            BatchLimits(maxModules = 0, maxBytes = 100, maxTotalBytes = 1000),
        )) {
            assertEquals(
                text(R.string.module_upload_limit_unknown),
                ContributionBatch.localRejection(modules, limits),
            )
        }
    }

    @Test
    fun `local gate blocks too many modules`() {
        val modules = (0..2).map { i ->
            batchZip("m$i", "m$i.zip", shaA, "https://www.coolapk.com/feed/$i")
        }
        val limits = BatchLimits(maxModules = 2, maxBytes = 100, maxTotalBytes = 1000)
        assertEquals(
            text(R.string.module_upload_limit_too_many, 2),
            ContributionBatch.localRejection(modules, limits),
        )
    }

    @Test
    fun `local gate blocks a single oversized zip`() {
        val big = batchZip("demo", "big.zip", shaA, "https://www.coolapk.com/feed/1", size = 20)
        val limits = BatchLimits(maxModules = 8, maxBytes = 10, maxTotalBytes = 1000)
        val tooBig = ContributionBatch.localRejection(listOf(big), limits) as ContributionText.Res
        assertEquals(R.string.module_upload_zip_too_large, tooBig.id)
        // 尺寸括注是嵌套的一条文案（外层括号 + 内层带单位），不是拼好的字符串：
        // 这两层都进资源，才能跟着语言/单位走，所以断言比的是嵌套结构而不是「（10 B）」。
        assertEquals(
            listOf(text(R.string.mo_up_size_hint, text(R.string.mo_up_size_b, 10L))),
            tooBig.args,
        )
    }

    @Test
    fun `local gate blocks total over limit`() {
        val a = batchZip("a", "a.zip", shaA, "https://www.coolapk.com/feed/1", size = 10)
        val b = batchZip("b", "b.zip", shaB, "https://www.coolapk.com/feed/2", size = 10)
        val limits = BatchLimits(maxModules = 8, maxBytes = 100, maxTotalBytes = 15)
        val overTotal = ContributionBatch.localRejection(listOf(a, b), limits) as ContributionText.Res
        assertEquals(R.string.module_upload_batch_too_large, overTotal.id)
        assertEquals(
            listOf(text(R.string.mo_up_size_hint, text(R.string.mo_up_size_b, 15L))),
            overTotal.args,
        )
    }

    @Test
    fun `local gate blocks duplicate ids and blank source`() {
        val limits = BatchLimits(maxModules = 8, maxBytes = 100, maxTotalBytes = 1000)
        val dup = listOf(
            batchZip("same", "a.zip", shaA, "https://www.coolapk.com/feed/1"),
            batchZip("same", "b.zip", shaB, "https://www.coolapk.com/feed/2"),
        )
        val duplicate = ContributionBatch.localRejection(dup, limits) as ContributionText.Res
        assertEquals(R.string.module_upload_duplicate_id, duplicate.id)
        assertEquals(listOf("same"), duplicate.args)
        val blank = listOf(batchZip("demo", "a.zip", shaA, " "))
        assertEquals(text(R.string.module_upload_origin_required), ContributionBatch.localRejection(blank, limits))
    }

    @Test
    fun `local gate passes a clean batch`() {
        val modules = listOf(batchZip("demo", "a.zip", shaA, "https://www.coolapk.com/feed/1"))
        val limits = BatchLimits(maxModules = 8, maxBytes = 100, maxTotalBytes = 1000)
        assertNull(ContributionBatch.localRejection(modules, limits))
    }

    @Test
    fun `error copy maps stable codes and falls back to status`() {
        // 用户可见文案里不再有「口令」这个词：它对用户没有意义（用户改的是酷安签名），
        // 而同一屏里其它文案（module_upload_proof_*）一律说「签名」，两种叫法并存会让
        // 用户以为要改的是两个地方。断言跟着改，语义（哪个 code 映射到哪句）不变。
        assertEquals(
            text(R.string.module_upload_proof_rotated),
            ContributionBatch.errorCopy(403, "proof_used", null),
        )
        // 上限未知时只给「超过上限」，绝不在本地编一个数字出来。
        // 未知被表示成「空串文案」而不是 null：外层资源照样有一个 %1$s，只是渲染出来是空的。
        assertEquals(
            text(R.string.module_upload_zip_too_large, rawText("")),
            ContributionBatch.errorCopy(413, "zip_too_large", null),
        )
        assertEquals(text(R.string.module_upload_rate_limited), ContributionBatch.errorCopy(429, null, null))
        assertEquals(
            text(R.string.module_upload_server_error_retry),
            ContributionBatch.errorCopy(502, null, null),
        )
        assertEquals(
            text(R.string.module_upload_rejected_reason, "签名里没有这次口令"),
            ContributionBatch.errorCopy(403, null, "签名里没有这次口令"),
        )
    }

    @Test
    fun `a not owner rejection is not blamed on the signature`() {
        // 403 的通用兜底句是「请核对签名 / 等级后重试」，而归属拒绝跟签名和等级都无关。
        // 这条钉住：有码就必须走专属那一支，不能落进 403 兜底去误导用户反复改签名。
        // 文案全进资源之后，「有没有提签名」由资源键本身决定：专属键是一条专属句，
        // 通用 403 兜底是另一个键 —— 断言直接比键，比 grep 中文更硬。
        assertEquals(
            text(R.string.module_upload_not_owner),
            ContributionBatch.errorCopy(403, "not_owner", null),
        )
        assertNotEquals(
            text(R.string.module_upload_rejected_check_identity),
            ContributionBatch.errorCopy(403, "not_owner", null),
        )
        // 服务端给了原话就原样用（它会指出是哪个 id），本地不覆盖。
        assertEquals(
            rawText("模块 `demo` 已由其他上传者收录，只有原作者能发更新版本。"),
            ContributionBatch.errorCopy(
                403,
                "not_owner",
                "模块 `demo` 已由其他上传者收录，只有原作者能发更新版本。",
            ),
        )
    }

    @Test
    fun `error copy carries the server limits when known`() {
        val limits = BatchLimits(
            maxModules = 8,
            maxBytes = 8L * 1024 * 1024,
            maxTotalBytes = 64L * 1024 * 1024,
        )
        assertEquals(
            text(
                R.string.module_upload_zip_too_large,
                text(R.string.mo_up_size_hint, text(R.string.mo_up_size_mib, 8L)),
            ),
            ContributionBatch.errorCopy(413, "zip_too_large", null, limits),
        )
        assertEquals(
            text(
                R.string.module_upload_batch_too_large,
                text(R.string.mo_up_size_hint, text(R.string.mo_up_size_mib, 64L)),
            ),
            ContributionBatch.errorCopy(413, "batch_too_large", null, limits),
        )
        assertEquals(
            text(R.string.module_upload_limit_too_many, 8),
            ContributionBatch.errorCopy(400, "too_many_modules", null, limits),
        )
        // 拿不到上限时不编数字：提示位留空，句子里只说「超过上限」。
        assertEquals(
            text(R.string.module_upload_zip_too_large, rawText("")),
            ContributionBatch.errorCopy(413, "zip_too_large", null, null),
        )
    }

    @Test
    fun `a rejected 2xx without a reason is not reported as HTTP 200`() {
        val copy = ContributionBatch.errorCopy(200, null, null)
        // 说「被拒绝、稍后再试」，绝不把 200 当成失败码念给用户。
        assertEquals(text(R.string.module_upload_rejected_later), copy)
    }


    // ── 来源二选一 ─────────────────────────────────────────────────────────

    @Test
    fun `a repo alone passes the local gate`() {
        val limits = BatchLimits(maxModules = 8, maxBytes = 100, maxTotalBytes = 1000)
        val modules = listOf(
            batchZip("demo", "a.zip", shaA, "", repoUrl = "https://github.com/owner/repo"),
        )
        assertNull(ContributionBatch.localRejection(modules, limits))
    }

    @Test
    fun `an inherited repo alone passes the local gate`() {
        // 索引里已绑定、用户留空：boundRepo 说明「沿用」，本地闸不能当成没填。
        val limits = BatchLimits(maxModules = 8, maxBytes = 100, maxTotalBytes = 1000)
        val modules = listOf(batchZip("demo", "a.zip", shaA, "", boundRepo = true))
        assertNull(ContributionBatch.localRejection(modules, limits))
    }

    @Test
    fun `a malformed repo is rejected with its own wording`() {
        val limits = BatchLimits(maxModules = 8, maxBytes = 100, maxTotalBytes = 1000)
        val modules = listOf(batchZip("demo", "a.zip", shaA, "", repoUrl = "https://gitlab.com/o/r"))
        assertEquals(
            text(R.string.module_upload_repo_invalid),
            ContributionBatch.localRejection(modules, limits),
        )
    }

    @Test
    fun `manifest omits an empty source and normalizes the repo`() {
        val modules = listOf(
            batchZip("demo", "a.zip", shaA, "", repoUrl = "https://GitHub.com/Owner/Repo.git/"),
        )
        val json = JSONObject(ContributionBatch.buildManifestJson(modules))
        val first = json.getJSONArray("modules").getJSONObject(0)
        // 空值省略键，而不是写空串：服务端用「键在不在」区分「没填」与「填错」。
        assertFalse(first.has("source"))
        assertEquals("https://github.com/Owner/Repo", first.getString("repoUrl"))
        assertEquals(shaA, first.getString("sha256"))
    }

    @Test
    fun `manifest keeps a source when one is given`() {
        val modules = listOf(
            batchZip("demo", "a.zip", shaA, " https://www.coolapk.com/feed/1 ", repoUrl = "https://github.com/o/r"),
        )
        val first = JSONObject(ContributionBatch.buildManifestJson(modules))
            .getJSONArray("modules").getJSONObject(0)
        assertEquals("https://www.coolapk.com/feed/1", first.getString("source"))
        assertEquals("https://github.com/o/r", first.getString("repoUrl"))
    }

    // ── helpers ────────────────────────────────────────────────────────────

    private fun batchZip(
        id: String,
        name: String,
        sha: String,
        source: String,
        size: Int = 4,
        fileName: String = "",
        repoUrl: String = "",
        boundRepo: Boolean = false,
    ): BatchZip {
        val dir = Files.createTempDirectory("batch-test").toFile()
        val file = File(dir, name)
        file.writeBytes(ByteArray(size))
        return BatchZip(
            file = file,
            meta = ModulePropInfo(
                id = id,
                name = "Demo",
                version = "1.0",
                versionCode = 7L,
                author = "me",
                description = "desc",
            ),
            sha256 = sha,
            source = source,
            repoUrl = repoUrl,
            boundRepo = boundRepo,
            fileName = fileName,
        )
    }
}
