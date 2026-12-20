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

package com.sukisu.ultra.ui.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 收录进度里**不依赖网络与 Android** 的那几段判据：stage 映射、坏响应的兜底、
 * 「打开商店」的准入、步骤条节点状态。
 *
 * 这些是 UI 之外唯一会真的出错的地方——服务端多一个 stage 值、响应半截、
 * 或者某个字段缺失，界面都不该崩，也不该把「没查到」画成「没过审」。
 */
class ModuleProgressTest {

    @Test
    fun `an unknown stage is shown as merely submitted`() {
        // 服务端将来加了第六个 stage，旧客户端不能把它当成「未通过」，
        // 更不能抛：退回到最保守的「已提交」，等用户刷新时再看。
        assertEquals(ProgressStage.SUBMITTED, progressStageOf("queued"))
        assertEquals(ProgressStage.SUBMITTED, progressStageOf(""))
        assertEquals(ProgressStage.SUBMITTED, progressStageOf(" PENDING "))
        assertEquals(ProgressStage.REVIEWING, progressStageOf("pr_open"))
        assertEquals(ProgressStage.PUBLISHED, progressStageOf("PUBLISHED"))
    }

    @Test
    fun `a broken body becomes a failure instead of an exception`() {
        // 连不上、被网关截断、返回一段 HTML：都只能得到「查不到」，
        // 绝不能把异常抛到组合层（那里没有 catch）。
        val truncated = parseProgressBody("{\"ok\":true,\"items\":[{\"id\":\"device_faker\"")
        assertTrue(truncated is ProgressOutcome.Failed)

        val empty = parseProgressBody(null)
        assertTrue(empty is ProgressOutcome.Failed)

        // 401 的响应体也是合法 JSON，但它没有 ok=true：同样按「查不到」处理。
        val sessionMissing =
            parseProgressBody("{\"ok\":false,\"code\":\"session_missing\",\"error\":\"no session\"}")
        assertTrue(sessionMissing is ProgressOutcome.Failed)
    }

    @Test
    fun `an unverified item is submitted without a pr link`() {
        // 排在「最近 12 枚」之外的条目没有去查过：按 pending 画，但 PR 链接必须藏掉，
        // 否则用户点进去看到的是一份还没轮到的状态，像是进度倒退了。
        val outcome = parseProgressBody(
            "{\"ok\":true,\"items\":[{\"id\":\"device_faker\",\"versionCode\":10300," +
                "\"stage\":\"merged\",\"prUrl\":\"https://github.com/o/r/pull/9\",\"unverified\":true}]}",
        )
        val item = (outcome as ProgressOutcome.Ok).items.single()
        assertEquals(ProgressStage.SUBMITTED, item.stage)
        assertNull(item.prUrl)
        assertTrue(item.unverified)
    }

    @Test
    fun `only a published version may offer the store link`() {
        val published = progressItem(stage = ProgressStage.PUBLISHED)
        val reviewing = progressItem(stage = ProgressStage.REVIEWING)
        val rejected = progressItem(stage = ProgressStage.REJECTED)

        assertTrue(published.allowsStoreLink())
        assertFalse(reviewing.allowsStoreLink())
        assertFalse(rejected.allowsStoreLink())
        // 查不到（null）时同样不给：商店里搜不到「还没收录」的这一版。
        assertFalse((null as ProgressItem?).allowsStoreLink())
    }

    @Test
    fun `a rejected version stops at review and marks that node as failed`() {
        val rejected = progressItem(stage = ProgressStage.REJECTED)

        // 已提交是走过的，待审核是失败的那一格，后两格还没到。
        assertEquals(ProgressNodeState.DONE, rejected.nodeStateOf(0))
        assertEquals(ProgressNodeState.FAILED, rejected.nodeStateOf(1))
        assertEquals(ProgressNodeState.UPCOMING, rejected.nodeStateOf(2))
        assertEquals(ProgressNodeState.UPCOMING, rejected.nodeStateOf(3))

        // 没查到的时候四格全灰，而不是把第一格点亮成「进行中」。
        val unknown: ProgressItem? = null
        assertEquals(ProgressNodeState.UPCOMING, unknown.nodeStateOf(0))
        assertEquals(ProgressStage.SUBMITTED, progressStageOf("pending"))
    }

    @Test
    fun `a version code above Int MAX is kept instead of overflowing`() {
        // worker 的 versionCode 契约上界是 12 位（999999999999），20261219001 这类日期式版本号
        // 是合法的且大于 Int.MAX_VALUE：按 Int 解析会截成负数，progressKey 与投稿记录对不上。
        val outcome = parseProgressBody(
            "{\"ok\":true,\"items\":[{\"id\":\"device_faker\",\"versionCode\":20261219001," +
                "\"stage\":\"PUBLISHED\"}]}",
        )
        val item = (outcome as ProgressOutcome.Ok).items.single()
        assertEquals(20_261_219_001L, item.versionCode)
        assertEquals("device_faker@20261219001", progressKey(item.id, item.versionCode))
        assertTrue(item.allowsStoreLink())
    }

    @Test
    fun `all four stages keep their own times and seconds distinguish adjacent stages`() {
        // 四个阶段的时间各自取自 timeline 的对应字段，不能互相顶替；
        // 已提交与待检查常只差几秒，显示格式必须带秒，否则同一分钟里看起来一模一样。
        val outcome = parseProgressBody(
            "{\"ok\":true,\"items\":[{\"id\":\"zygisk_lsposed\",\"versionCode\":7982," +
                "\"stage\":\"published\",\"timeline\":{\"submittedAt\":1797683838000," +
                "\"reviewedAt\":1797683840000,\"mergedAt\":1798104649000,\"publishedAt\":1798104736000}}]}",
        )
        val item = (outcome as ProgressOutcome.Ok).items.single()
        assertEquals(1_797_683_838_000L, item.nodeTimeAt(0))
        assertEquals(1_797_683_840_000L, item.nodeTimeAt(1))
        assertEquals(1_798_104_649_000L, item.nodeTimeAt(2))
        assertEquals(1_798_104_736_000L, item.nodeTimeAt(3))
        assertNotEquals(
            formatProgressTime(item.nodeTimeAt(0)!!),
            formatProgressTime(item.nodeTimeAt(1)!!),
        )
    }

    @Test
    fun `terminal progress cache round trips timeline and skips non terminal entries`() {
        val published = progressItem(stage = ProgressStage.PUBLISHED).copy(
            prUrl = "https://github.com/o/r/pull/12",
            updatedAt = 1_798_104_736_000L,
            timeline = ProgressTimeline(
                submittedAt = 1_797_683_838_000L,
                reviewedAt = 1_797_683_840_000L,
                mergedAt = 1_798_104_649_000L,
                rejectedAt = null,
                publishedAt = 1_798_104_736_000L,
            ),
        )
        val rejected = progressItem(stage = ProgressStage.REJECTED).copy(
            versionCode = 10301,
            reason = "缺少说明",
            updatedAt = 1_793_090_000_000L,
            timeline = ProgressTimeline(
                submittedAt = 1_793_089_943_000L,
                reviewedAt = null,
                mergedAt = null,
                rejectedAt = 1_793_090_000_000L,
                publishedAt = null,
            ),
        )
        val reviewing = progressItem(stage = ProgressStage.REVIEWING).copy(versionCode = 10302)

        val raw = encodeProgressCache(listOf(published, rejected, reviewing))
        val restored = parseProgressCache(raw)

        assertEquals(2, restored.size)
        assertNull(restored[progressKey(reviewing.id, reviewing.versionCode)])
        val restoredPublished = restored[progressKey(published.id, published.versionCode)]!!
        assertEquals(ProgressStage.PUBLISHED, restoredPublished.stage)
        assertEquals(1_798_104_736_000L, restoredPublished.timeline?.publishedAt)
        assertEquals(1_797_683_838_000L, restoredPublished.nodeTimeAt(0))
        assertEquals(1_798_104_649_000L, restoredPublished.nodeTimeAt(2))
        val restoredRejected = restored[progressKey(rejected.id, rejected.versionCode)]!!
        assertEquals(ProgressStage.REJECTED, restoredRejected.stage)
        assertEquals("缺少说明", restoredRejected.reason)
        assertEquals(1_793_090_000_000L, restoredRejected.nodeTimeAt(1))
    }

    @Test
    fun `merge keeps cached terminal records and only takes server values for active ones`() {
        val cachedPublished = progressItem(stage = ProgressStage.PUBLISHED).copy(
            updatedAt = 1_798_104_736_000L,
            timeline = ProgressTimeline(
                submittedAt = 1_797_683_838_000L,
                reviewedAt = null,
                mergedAt = null,
                rejectedAt = null,
                publishedAt = 1_798_104_736_000L,
            ),
        )
        val cachedReviewing = progressItem(stage = ProgressStage.REVIEWING).copy(versionCode = 10301)
        val cachedRejected = progressItem(stage = ProgressStage.REJECTED).copy(versionCode = 10302)
        val cached = mapOf(
            progressKey(cachedPublished.id, cachedPublished.versionCode) to cachedPublished,
            progressKey(cachedReviewing.id, cachedReviewing.versionCode) to cachedReviewing,
            progressKey(cachedRejected.id, cachedRejected.versionCode) to cachedRejected,
        )

        // 服务端这次给已收录换了个 updatedAt，并给出待审核的最新值；另一条被拒没出现在结果里。
        val incoming = listOf(
            cachedPublished.copy(updatedAt = 1_800_000_000_000L, timeline = null),
            progressItem(stage = ProgressStage.MERGED).copy(versionCode = 10301),
        )
        val merged = mergeProgressWithCache(cached, incoming)

        val publishedKey = progressKey(cachedPublished.id, cachedPublished.versionCode)
        assertEquals(cachedPublished, merged[publishedKey])
        assertEquals(ProgressStage.MERGED, merged[progressKey("device_faker", 10301)]?.stage)
        assertEquals(cachedRejected, merged[progressKey("device_faker", 10302)])

        // 被拒后重新打开审核：stage 变了，以服务端为准。
        val reopened = mergeProgressWithCache(
            cached,
            listOf(progressItem(stage = ProgressStage.REVIEWING).copy(versionCode = 10302)),
        )
        assertEquals(ProgressStage.REVIEWING, reopened[progressKey("device_faker", 10302)]?.stage)
    }

    @Test
    fun `parse progress cache tolerates broken data`() {
        assertTrue(parseProgressCache(null).isEmpty())
        assertTrue(parseProgressCache("not json").isEmpty())
        assertTrue(parseProgressCache("[]").isEmpty())
        assertTrue(parseProgressCache("[{\"id\":\"x\",\"stage\":\"reviewing\"}]").isEmpty())
    }

    private fun progressItem(stage: ProgressStage) = ProgressItem(
        id = "device_faker",
        versionCode = 10300,
        stage = stage,
        prUrl = "https://github.com/o/r/pull/9",
        reason = null,
        updatedAt = 1_793_089_943_775L,
    )
}
