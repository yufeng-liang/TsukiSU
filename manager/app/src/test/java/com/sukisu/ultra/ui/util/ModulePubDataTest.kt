package com.sukisu.ultra.ui.util

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Task H 静态快照层的纯函数钉子测试。
 *
 * 网络拉取（[ModulePubData.fetchJson]）依赖真机 OkHttp 调用栈，不在纯 JVM 单测里碰；
 * 这里钉死的是与 Worker（contrib/worker/src/index.ts 的 parseIndex/classifyStatus/
 * handleMine/handleProgress、pub-export.ts 的快照形状）同口径的解析与本地判定：
 * 索引解析、check 状态/归属三态、mine 拼装、progress 本人过滤，以及「哪些枚必须回落
 * Worker」的 needsWorker 决策。
 */
class ModulePubDataTest {

    private fun indexJson(body: String): JSONObject = JSONObject(body.trimIndent())

    private val sampleIndex = indexJson(
        """
        {
          "modules": [
            {
              "id": "alpha",
              "name": "Alpha",
              "author": " 作者甲 ",
              "versionCode": 100,
              "versions": [
                {"version": "1.0", "versionCode": 100, "sha256": "ABCDEF", "time": 1000, "prerelease": false},
                {"version": "1.1-beta", "versionCode": 110, "sha256": "def000", "time": 2000, "prerelease": true}
              ]
            },
            {
              "id": "beta",
              "versionCode": 200,
              "versions": [{"versionCode": 201}]
            },
            {"id": "   ", "versionCode": 1},
            {"id": "gamma", "versions": [{"versionCode": "300"}]}
          ]
        }
        """,
    )

    // ── parseIndex：ids 最大版本 + 模块明细 ─────────────────────────────────

    @Test
    fun `parseIndex takes max version across versions and top level`() {
        val index = ModulePubData.parseIndex(sampleIndex)!!
        // alpha：versions 最大 110 与模块层 100 取最大 → 110
        assertEquals(110L, index.ids["alpha"])
        // beta：versions 201 盖过模块层 200
        assertEquals(201L, index.ids["beta"])
        // gamma：字符串数字 versionCode 也认（Worker Number() 同样接受）
        assertEquals(300L, index.ids["gamma"])
        // 空 id 不进 Map
        assertNull(index.ids["   "])
        assertEquals(3, index.ids.size)
    }

    @Test
    fun `parseIndex normalizes module and version fields`() {
        val index = ModulePubData.parseIndex(sampleIndex)!!
        val alpha = index.modules["alpha"]!!
        assertEquals("Alpha", alpha.name)
        assertEquals("作者甲", alpha.author)
        assertEquals(2, alpha.versions.size)
        // sha 统一小写
        assertEquals("abcdef", alpha.versions[0].sha256)
        // 缺 version 名时兜底 v<vc>
        assertEquals("v201", index.modules["beta"]!!.versions.single().version)
        // prerelease 只有严格 true 才算
        assertTrue(alpha.versions[1].prerelease)
        assertFalse(alpha.versions[0].prerelease)
    }

    @Test
    fun `parseIndex returns null without modules array`() {
        assertNull(ModulePubData.parseIndex(JSONObject("""{"ok":true}""")))
        assertNull(ModulePubData.parseIndex(JSONObject("{}")))
    }

    // ── classifyStatus：与 Worker classifyStatus 同口径 ──────────────────────

    private val ids = mapOf("alpha" to 110L, "beta" to 201L)

    @Test
    fun `classifyStatus mirrors worker four states`() {
        assertEquals(CheckStatus.UNKNOWN, ModulePubData.classifyStatus("alpha", 110L, null))
        assertEquals(CheckStatus.UNKNOWN, ModulePubData.classifyStatus("", 110L, ids))
        assertEquals(CheckStatus.UNKNOWN, ModulePubData.classifyStatus("alpha", null, ids))
        assertEquals(CheckStatus.NEW, ModulePubData.classifyStatus("ghost", 1L, ids))
        assertEquals(CheckStatus.RECORDED, ModulePubData.classifyStatus("alpha", 110L, ids))
        assertEquals(CheckStatus.RECORDED, ModulePubData.classifyStatus("alpha", 100L, ids))
        assertEquals(CheckStatus.VERSION_UPDATE, ModulePubData.classifyStatus("alpha", 111L, ids))
    }

    // ── classifyChecks：归属三态 + needsWorker 回落决策 ────────────────────

    private val index = ModulePubData.parseIndex(sampleIndex)!!
    private val uid = "10001"

    private fun owner(uid: String, updateJson: String? = null) =
        ModulePubData.OwnerRecord(uid, 1L, updateJson)

    @Test
    fun `checks without valid uid only answer status and never need worker`() {
        val result = ModulePubData.classifyChecks(
            listOf("alpha" to 120L, "ghost" to 1L),
            uid = "",
            index = index,
            owners = null,
        )
        assertEquals(CheckStatus.VERSION_UPDATE, result.answers["alpha"]!!.status)
        assertEquals(UpdateEligibility.UNKNOWN, result.answers["alpha"]!!.eligibility)
        assertEquals(CheckStatus.NEW, result.answers["ghost"]!!.status)
        assertTrue(result.needsWorker.isEmpty())

        // 非法形状 uid（Worker COOLAPK_UID_RE 不通过）同样不查归属
        val badUid = ModulePubData.classifyChecks(
            listOf("alpha" to 120L), "abc", index, null,
        )
        assertTrue(badUid.needsWorker.isEmpty())
        assertEquals(UpdateEligibility.UNKNOWN, badUid.answers["alpha"]!!.eligibility)
    }

    @Test
    fun `recorded and new never carry eligibility even with owners available`() {
        val result = ModulePubData.classifyChecks(
            listOf("alpha" to 110L, "ghost" to 1L),
            uid,
            index,
            mapOf("alpha" to owner(uid)),
        )
        assertEquals(UpdateEligibility.UNKNOWN, result.answers["alpha"]!!.eligibility)
        assertEquals(UpdateEligibility.UNKNOWN, result.answers["ghost"]!!.eligibility)
        assertTrue(result.needsWorker.isEmpty())
    }

    @Test
    fun `missing owner record defers to worker for git reconciliation`() {
        // owners 快照可用（空 Map）但没有 alpha：Worker lookupOwner 还会做 git 历史对账，
        // 本地不能编造归属，必须列入 needsWorker，答案先给 UNKNOWN 暂定态。
        val result = ModulePubData.classifyChecks(
            listOf("alpha" to 120L), uid, index, emptyMap(),
        )
        assertEquals(CheckStatus.VERSION_UPDATE, result.answers["alpha"]!!.status)
        assertEquals(UpdateEligibility.UNKNOWN, result.answers["alpha"]!!.eligibility)
        assertEquals(listOf("alpha" to 120L), result.needsWorker)

        // ownership 快照整体不可用（null）同样回落
        val unavailable = ModulePubData.classifyChecks(
            listOf("alpha" to 120L), uid, index, null,
        )
        assertEquals(listOf("alpha" to 120L), unavailable.needsWorker)
    }

    @Test
    fun `owner self or no updateJson means mine`() {
        val self = ModulePubData.classifyChecks(
            listOf("alpha" to 120L), uid, index, mapOf("alpha" to owner(uid)),
        )
        assertEquals(UpdateEligibility.MINE, self.answers["alpha"]!!.eligibility)
        assertTrue(self.needsWorker.isEmpty())

        // 别人的模块但没声明 updateJson：社区渠道谁都能发新版（Worker `!who.updateJson`）
        val noUpdateJson = ModulePubData.classifyChecks(
            listOf("alpha" to 120L), uid, index,
            mapOf("alpha" to owner("20002", updateJson = "   ")),
        )
        assertEquals(UpdateEligibility.MINE, noUpdateJson.answers["alpha"]!!.eligibility)
        assertTrue(noUpdateJson.needsWorker.isEmpty())
    }

    @Test
    fun `other owner with updateJson defers to worker instead of local block`() {
        // 别人 + 自带 updateJson：Worker 还有台账陈旧自愈的 git 对账可能改判，
        // 本地不赌，给 UNKNOWN 并回落；绝不本地伪造 NOT_MINE 拦截。
        val result = ModulePubData.classifyChecks(
            listOf("alpha" to 120L), uid, index,
            mapOf("alpha" to owner("20002", "https://example.com/update.json")),
        )
        assertEquals(UpdateEligibility.UNKNOWN, result.answers["alpha"]!!.eligibility)
        assertTrue(result.answers["alpha"]!!.reason.isEmpty())
        assertEquals(listOf("alpha" to 120L), result.needsWorker)
    }

    // ── assembleMine：稳定版优先 + 排序 ────────────────────────────────────

    @Test
    fun `assembleMine prefers stable version over newer prerelease`() {
        val mineIndex = ModulePubData.parseIndex(
            JSONObject(
                """
                {"modules":[
                  {"id":"m1","name":"M1","author":"a","versions":[
                    {"version":"1.0","versionCode":100,"sha256":"aaa","time":1000},
                    {"version":"2.0-beta","versionCode":200,"sha256":"bbb","time":2000,"prerelease":true}
                  ]},
                  {"id":"m2","name":"M2","author":"b","versions":[
                    {"version":"3.0-beta","versionCode":300,"sha256":"ccc","time":5000,"prerelease":true}
                  ]},
                  {"id":"m3","name":"Missing","versions":[]}
                ]}
                """,
            ),
        )!!

        // m3 在台账里但索引无版本 → 跳过；ghost 不在台账 → 不出现
        val modules = ModulePubData.assembleMine(mineIndex, listOf("m1", "m2", "m3", "ghost"))
        assertEquals(listOf("m2", "m1"), modules.map { it.id })
        // m1 选稳定版 100，而不是更大的预发布 200
        val m1 = modules.first { it.id == "m1" }
        assertEquals(100L, m1.versionCode)
        assertEquals("1.0", m1.version)
        assertEquals("aaa", m1.sha256)
        // m2 全是预发布时退回预发布
        assertEquals(300L, modules.first { it.id == "m2" }.versionCode)
    }

    @Test
    fun `assembleMine sorts by time desc then versionCode desc`() {
        val mineIndex = ModulePubData.parseIndex(
            JSONObject(
                """
                {"modules":[
                  {"id":"old","versions":[{"versionCode":1,"time":1000}]},
                  {"id":"new","versions":[{"versionCode":9,"time":3000}]},
                  {"id":"same1","versions":[{"versionCode":5,"time":2000}]},
                  {"id":"same2","versions":[{"versionCode":7,"time":2000}]}
                ]}
                """,
            ),
        )!!
        val modules = ModulePubData.assembleMine(mineIndex, listOf("old", "new", "same1", "same2"))
        assertEquals(listOf("new", "same2", "same1", "old"), modules.map { it.id })
    }

    // ── selectMyProgress：本人过滤 + 每 id 最新归约 + 缺失合成 + PR 链接 ──────

    private fun progressIndex(body: String): ModulePubData.PubIndex =
        ModulePubData.parseIndex(indexJson(body))!!

    @Test
    fun `selectMyProgress filters global items to my ledger and pending keys`() {
        // mine1/mine2 已在索引里（精确版本存在 → published 短路）；sub1/sub2/pend1 尚未收录。
        val index = progressIndex(
            """
            {"modules":[
              {"id":"mine1","versions":[{"versionCode":200}]},
              {"id":"mine2","versions":[{"versionCode":300}]}
            ]}
            """,
        )
        val global = mapOf(
            "sub1:100" to ModulePubData.PubProgressEntry("pr_open", 42),
            "mine1:200" to ModulePubData.PubProgressEntry("published", null),
            "ghost:9" to ModulePubData.PubProgressEntry("published", null),
        )
        val ledger = ModulePubData.UserLedger(
            mineIds = listOf("mine1", "mine2"),
            subs = listOf(
                ModulePubData.SubEntry("sub1", 100L, 42, 1000L),
                ModulePubData.SubEntry("sub2", 5L, null, 500L),
            ),
        )
        val pending = listOf("pend1" to 9L)

        val items = ModulePubData.selectMyProgress(global, ledger, pending, index)
        val byKey = items.associateBy { it.id to it.versionCode }

        // 不属于本人的全局条目被过滤掉
        assertNull(byKey["ghost" to 9L])

        // subs 有条目：快照 stage 映射 + PR 链接
        val sub1 = byKey["sub1" to 100L]!!
        assertEquals(ProgressStage.REVIEWING, sub1.stage)
        assertEquals(
            "https://github.com/SukiSU-Community/modules-repo/pull/42",
            sub1.prUrl,
        )
        // subs 有台账但全局缺条目、索引也没有 → 合成 SUBMITTED，无 PR
        val sub2 = byKey["sub2" to 5L]!!
        assertEquals(ProgressStage.SUBMITTED, sub2.stage)
        assertNull(sub2.prUrl)

        // mine 最新版：索引精确存在该版本 → 即使全局缺条目也定 PUBLISHED
        assertEquals(ProgressStage.PUBLISHED, byKey["mine1" to 200L]!!.stage)
        assertEquals(ProgressStage.PUBLISHED, byKey["mine2" to 300L]!!.stage)

        // 本机 pending 键：缺失合成 SUBMITTED
        assertEquals(ProgressStage.SUBMITTED, byKey["pend1" to 9L]!!.stage)

        // 静态条目没有时间线/拒因/更新时间
        assertTrue(items.all { it.timeline == null && it.reason == null && it.updatedAt == 0L })
        // 输出按 id 升序（Worker 同 updatedAt 的 id tie-break）
        assertEquals(listOf("mine1", "mine2", "pend1", "sub1", "sub2"), items.map { it.id })
    }

    @Test
    fun `selectMyProgress keeps only latest submission per id and dedupes mine and subs`() {
        // m1 已收录 v100；subs 台账里还有更早的 v100（已合并 PR1）与最新 v200（PR2 审核中）。
        val index = progressIndex(
            """{"modules":[{"id":"m1","versions":[{"versionCode":100}]}]}""",
        )
        val global = mapOf(
            "m1:100" to ModulePubData.PubProgressEntry("published", 1),
            "m1:200" to ModulePubData.PubProgressEntry("pr_open", 2),
        )
        val ledger = ModulePubData.UserLedger(
            mineIds = listOf("m1"),
            subs = listOf(
                ModulePubData.SubEntry("m1", 100L, 1, 1000L),
                ModulePubData.SubEntry("m1", 200L, 2, 2000L),
            ),
        )

        val items = ModulePubData.selectMyProgress(global, ledger, emptyList(), index)

        // 同一 id 只出一行，且是最新投稿 v200（不能把 v100 历史版本再铺一行）
        assertEquals(1, items.size)
        val only = items.single()
        assertEquals("m1", only.id)
        assertEquals(200L, only.versionCode)
        assertEquals(ProgressStage.REVIEWING, only.stage)
        assertEquals(
            "https://github.com/SukiSU-Community/modules-repo/pull/2",
            only.prUrl,
        )
    }

    @Test
    fun `selectMyProgress latest sub wins by at and local pending merges per id`() {
        val index = progressIndex("""{"modules":[]}""")
        val global = mapOf(
            // 同 id 两条历史：at 小的 v1 与 at 大的 v2
            "m:1" to ModulePubData.PubProgressEntry("rejected", 1),
            "m:2" to ModulePubData.PubProgressEntry("pr_open", 2),
            // 本机刚投的 v3 还没进全局快照
        )
        val ledger = ModulePubData.UserLedger(
            mineIds = emptyList(),
            subs = listOf(
                ModulePubData.SubEntry("m", 1L, 1, 1000L),
                ModulePubData.SubEntry("m", 2L, 2, 2000L),
            ),
        )

        // 本机 pending 同 id 有更新的 v3：与 subs 归约后仍只一行，vc 取最大 → v3 合成 SUBMITTED
        val items = ModulePubData.selectMyProgress(
            global,
            ledger,
            listOf("m" to 3L),
            index,
        )
        assertEquals(1, items.size)
        assertEquals(3L, items.single().versionCode)
        assertEquals(ProgressStage.SUBMITTED, items.single().stage)
        assertNull(items.single().prUrl)

        // 没有本机 pending 时按 at 取最新 v2
        val withoutLocal = ModulePubData.selectMyProgress(global, ledger, emptyList(), index)
        assertEquals(2L, withoutLocal.single().versionCode)
        assertEquals(ProgressStage.REVIEWING, withoutLocal.single().stage)
    }

    @Test
    fun `selectMyProgress maps every snapshot stage`() {
        val index = progressIndex("""{"modules":[]}""")
        val global = mapOf(
            "a:1" to ModulePubData.PubProgressEntry("pending", null),
            "b:2" to ModulePubData.PubProgressEntry("pr_open", 1),
            "c:3" to ModulePubData.PubProgressEntry("merged", 2),
            "d:4" to ModulePubData.PubProgressEntry("published", 3),
            "e:5" to ModulePubData.PubProgressEntry("rejected", 4),
            "f:6" to ModulePubData.PubProgressEntry("unknown_future_stage", null),
        )
        val ledger = ModulePubData.UserLedger(
            mineIds = emptyList(),
            subs = (1..6).map { ModulePubData.SubEntry("${'a' + it - 1}", it.toLong(), null, it.toLong() * 1000) },
        )
        val items = ModulePubData.selectMyProgress(global, ledger, emptyList(), index)
        val stages = items.associate { it.id to it.stage }
        assertEquals(ProgressStage.SUBMITTED, stages["a"])
        assertEquals(ProgressStage.REVIEWING, stages["b"])
        assertEquals(ProgressStage.MERGED, stages["c"])
        assertEquals(ProgressStage.PUBLISHED, stages["d"])
        assertEquals(ProgressStage.REJECTED, stages["e"])
        // 认不出的新阶段兜底 SUBMITTED（与 progressStageOf 同口径）
        assertEquals(ProgressStage.SUBMITTED, stages["f"])
    }

    @Test
    fun `progress pub key uses colon distinct from app cache at sign`() {
        assertEquals("demo:123", ModulePubData.progressPubKey("demo", 123L))
        // App 磁盘缓存键是 id@vc，两者不能混用
        assertEquals("demo@123", progressKey("demo", 123L))
    }

    // ── resolvePubUrl：仓库前缀 json/pub 与站点前缀 data/pub 都要正确映射 ──────

    @Test
    fun `resolvePubUrl maps relative paths onto pub base`() {
        val base = "https://cool-module.pages.dev/data/pub/"
        assertEquals(base + "ownership.json", ModulePubData.resolvePubUrl("ownership.json"))
        assertEquals(base + "comments/demo.json", ModulePubData.resolvePubUrl("comments/demo.json"))
        // 前导斜杠的站点绝对路径按站点根拼接
        assertEquals(
            "https://cool-module.pages.dev/data/index.json",
            ModulePubData.resolvePubUrl("/data/index.json"),
        )
    }

    @Test
    fun `resolvePubUrl maps repo json pub prefix to site data pub prefix`() {
        // Worker 导出器 PUB_DIR=json/pub，分片指针里的 path 实际长这样；
        // sync-module-data.mjs 原样落盘到 public/data/pub，内容不改写。
        assertEquals(
            "https://cool-module.pages.dev/data/pub/ownership/owners-a.json",
            ModulePubData.resolvePubUrl("json/pub/ownership/owners-a.json"),
        )
        assertEquals(
            "https://cool-module.pages.dev/data/pub/ownership/mine-1.json",
            ModulePubData.resolvePubUrl("/json/pub/ownership/mine-1.json"),
        )
    }

    @Test
    fun `resolvePubUrl accepts site data pub prefix verbatim`() {
        // 任务契约口径与未来若导出器直接写站点前缀的兼容路径
        assertEquals(
            "https://cool-module.pages.dev/data/pub/ownership/subs-9.json",
            ModulePubData.resolvePubUrl("data/pub/ownership/subs-9.json"),
        )
        assertEquals(
            "https://cool-module.pages.dev/data/pub/ownership/subs-9.json",
            ModulePubData.resolvePubUrl("/data/pub/ownership/subs-9.json"),
        )
    }

    @Test
    fun `resolvePubUrl keeps absolute urls and rejects blank`() {
        val url = "https://example.com/x.json?y=1"
        assertEquals(url, ModulePubData.resolvePubUrl(url))
        assertNull(ModulePubData.resolvePubUrl("   "))
    }

    @Test
    fun `safePrefixChar matches worker ascii-only rule`() {
        // 与 pub-export safePrefixChar 的 /^[A-Za-z0-9]$/ 同口径
        assertEquals("a", ModulePubData.safePrefixChar("alpha"))
        assertEquals("Z", ModulePubData.safePrefixChar("Zeta"))
        assertEquals("9", ModulePubData.safePrefixChar("9x"))
        // 非 ASCII 字母（中文）也要归到 _，不能用 Unicode isLetterOrDigit
        assertEquals("_", ModulePubData.safePrefixChar("模块"))
        assertEquals("_", ModulePubData.safePrefixChar("-dash"))
        // 空串归 0（Worker 的 c || '0'）
        assertEquals("0", ModulePubData.safePrefixChar(""))
    }
}
