package com.sukisu.ultra.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CountDownLatch

/**
 * P1-4：AiSessionStore 直接单测。
 *
 * 用 FakeContext/FakeSharedPreferences + 临时 filesDir 驱动真实的串行写队列、落盘、恢复与淘汰，
 * 不碰真机、不联网。通过 awaitIdleForTest 栅栏等待队列处理完再断言，避免依赖 sleep。
 */
class AiSessionStoreTest {

    private lateinit var host: FakeAiHost
    private val prefs by lazy { host.context.prefs("ai_sessions") }
    private val sessionDir by lazy { File(host.context.filesDir, "ai_sessions") }

    @Before
    fun setUp() {
        host = installFakeAiHost()
        runBlocking { AiSessionStore.awaitIdleForTest() }
    }

    @After
    fun tearDown() {
        runBlocking { runCatching { AiSessionStore.awaitIdleForTest() } }
        AiAssistant.resetForTest()
    }

    private fun turn(role: String, content: String) = AiTurn(role = role, content = content)

    private fun session(id: String, updatedAt: Long, title: String = id) = AiSession(
        id = id,
        title = title,
        updatedAt = updatedAt,
        turns = listOf(turn("user", "hello-$id")),
    )

    @Test
    fun savePersistsFileAndIndexAndDeleteCleansBoth() = runBlocking {
        val s = session("s1", 100L, "标题一")
        AiSessionStore.setActiveId("s1")
        AiSessionStore.save(s)
        AiSessionStore.saveAttachmentGroups(
            "s1",
            listOf(AiAttachmentGroup(images = listOf(AiImage("image/png", "b64-1")), files = emptyList())),
        )
        AiSessionStore.awaitIdleForTest()

        val file = File(sessionDir, "s1.json")
        assertTrue("会话文件应落盘", file.isFile)
        assertTrue(file.readText().contains("hello-s1"))
        val attachFile = File(File(sessionDir, "attachments"), AiSessionStore.fileNameFor("s1") + ".attachments.json")
        assertTrue("附件快照应先落盘", attachFile.isFile)
        val indexJson = prefs.rawString("index_json").orEmpty()
        assertTrue(indexJson.contains("\"id\":\"s1\""))

        // 模拟进程重启：清掉内存索引/缓存，从 fake prefs + 文件重新读
        AiSessionStore.resetForTest()
        val reloaded = AiSessionStore.load("s1")
        assertNotNull(reloaded)
        assertEquals("标题一", reloaded?.title)
        assertEquals(listOf("hello-s1"), reloaded?.turns?.map { it.content })

        AiSessionStore.delete("s1")
        AiSessionStore.awaitIdleForTest()
        assertFalse("删除后文件应清理", file.isFile)
        assertFalse("删除后附件快照应一并清理", attachFile.isFile)
        assertEquals("", AiSessionStore.activeId())
        assertFalse(prefs.rawString("index_json").orEmpty().contains("\"id\":\"s1\""))
        assertNull(AiSessionStore.load("s1"))
    }

    @Test
    fun toolImagePathsSurviveReload() = runBlocking {
        val single = turn("tool", "生成图片").copy(
            toolName = "generate_image",
            imagePath = "/cache/ai-generated-1.png",
        )
        val batch = turn("tool", "MCP 工具返回 2 张图片").copy(
            toolName = "coolapk_read_image",
            imagePaths = listOf("/cache/mcp_images/a.png", "/cache/mcp_images/b.png"),
        )
        AiSessionStore.save(AiSession(id = "img", updatedAt = 1L, turns = listOf(single, batch)))
        AiSessionStore.awaitIdleForTest()

        // 模拟进程重启：内存缓存清空后重新从磁盘读回。
        AiSessionStore.resetForTest()
        val reloaded = AiSessionStore.load("img")
        assertNotNull(reloaded)
        assertEquals("/cache/ai-generated-1.png", reloaded?.turns?.get(0)?.imagePath)
        assertEquals(
            listOf("/cache/mcp_images/a.png", "/cache/mcp_images/b.png"),
            reloaded?.turns?.get(1)?.imagePaths,
        )
    }

    @Test
    fun orderedAssistantPartsSurviveReload() = runBlocking {
        val parts = listOf(
            AiMessagePart.Reasoning(text = "先思考", reasoningMs = 600L, startedAt = 10L, finishedAt = 610L),
            AiMessagePart.Text("再正文"),
            AiMessagePart.Reasoning(text = "又思考", reasoningMs = 300L, startedAt = 700L, finishedAt = 1000L),
            AiMessagePart.Text("最终正文"),
        )
        AiSessionStore.save(
            AiSession(
                id = "parts",
                updatedAt = 1L,
                turns = listOf(
                    AiTurn(role = "assistant", content = "再正文最终正文", parts = parts),
                ),
            ),
        )
        AiSessionStore.awaitIdleForTest()
        AiSessionStore.resetForTest()

        val reloaded = AiSessionStore.load("parts")
        assertNotNull(reloaded)
        assertEquals(parts, reloaded?.turns?.single()?.parts)
    }

    @Test
    fun legacySessionWithoutPartsStillDecodes() = runBlocking {
        AiSessionStore.save(
            AiSession(
                id = "legacy",
                updatedAt = 1L,
                turns = listOf(
                    AiTurn(role = "assistant", content = "旧正文", reasoning = "旧思考", reasoningMs = 400L),
                ),
            ),
        )
        AiSessionStore.awaitIdleForTest()
        AiSessionStore.resetForTest()

        val reloaded = AiSessionStore.load("legacy")
        assertNotNull(reloaded)
        val turn = reloaded?.turns?.single()
        assertTrue(turn?.parts?.isEmpty() == true)
        assertEquals("旧思考", turn?.reasoning)
        assertEquals("旧正文", turn?.content)
    }

    @Test
    fun capTurnsKeepsSystemHeadAndNewestTurns() {
        val turns = (1..AiSessionStore.MAX_TURNS_PER_SESSION + 20).map { turn("user", "u$it") }
            .toMutableList()
        turns.add(0, turn("system", "sys"))
        val capped = AiSessionStore.capTurns(turns)
        assertEquals(AiSessionStore.MAX_TURNS_PER_SESSION, capped.size)
        assertEquals("sys", capped.first().content)
        assertEquals("user", capped.last().role)
        assertEquals("u${AiSessionStore.MAX_TURNS_PER_SESSION + 20}", capped.last().content)
    }

    @Test
    fun evictsOldestSessionsBeyond1000Cap() = runBlocking {
        for (i in 1..1001) {
            AiSessionStore.save(AiSession(id = "s$i", title = "t$i", updatedAt = i.toLong()))
        }
        AiSessionStore.awaitIdleForTest()

        val index = AiSessionStore.index()
        assertEquals(1000, index.size)
        assertFalse("最旧的第 1 条应被淘汰", index.any { it.id == "s1" })
        assertTrue(index.any { it.id == "s1001" })
        assertFalse("被淘汰的会话文件必须删除", File(sessionDir, "s1.json").isFile)
        assertTrue(File(sessionDir, "s1001.json").isFile)
    }

    @Test
    fun applyRestoreMergeAndOverwriteUpdateIndexFilesAndEpoch() = runBlocking {
        AiSessionStore.save(session("a", 100L))
        AiSessionStore.save(session("b", 200L))
        AiSessionStore.awaitIdleForTest()
        val epoch0 = AiSessionStore.restoreEpoch()

        val incoming = listOf(
            session("a", 400L, "新标题"),
            session("c", 300L),
            session("c", 350L, "重复应去重"),
        )
        val merged = AiSessionStore.applyRestore(incoming, replace = false)
        assertEquals(SessionRestoreResult.Status.DONE, merged.status)
        assertEquals(2, merged.written)
        assertEquals(0, merged.dropped)
        assertEquals(0, merged.removed)
        assertEquals(epoch0 + 1, AiSessionStore.restoreEpoch())
        val idsAfterMerge = AiSessionStore.index().map { it.id }.toSet()
        assertEquals(setOf("a", "b", "c"), idsAfterMerge)
        assertTrue(File(sessionDir, "b.json").isFile)

        val overwritten = AiSessionStore.applyRestore(listOf(session("c", 500L)), replace = true)
        assertEquals(SessionRestoreResult.Status.DONE, overwritten.status)
        assertEquals(1, overwritten.written)
        assertEquals(2, overwritten.removed)
        assertEquals(epoch0 + 2, AiSessionStore.restoreEpoch())
        assertEquals(setOf("c"), AiSessionStore.index().map { it.id }.toSet())
        assertFalse("覆盖恢复必须删掉本机独有会话文件", File(sessionDir, "a.json").isFile)
        assertFalse(File(sessionDir, "b.json").isFile)
        assertTrue(File(sessionDir, "c.json").isFile)
    }

    @Test
    fun applyRestoreReturnsBusyWhileGenerationIsRunning() = runBlocking {
        AiChatActivity.begin()
        try {
            val epochBefore = AiSessionStore.restoreEpoch()
            val result = AiSessionStore.applyRestore(listOf(session("c", 1L)), replace = true)
            assertEquals(SessionRestoreResult.Status.BUSY, result.status)
            assertEquals(0, result.written)
            assertEquals(epochBefore, AiSessionStore.restoreEpoch())
            assertFalse(File(sessionDir, "c.json").isFile)
        } finally {
            AiChatActivity.end()
        }
    }

    @Test
    fun applyRestoreTimesOutAsStalledWhenQueueIsBlocked() = runBlocking {
        val gate = CountDownLatch(1)
        prefs.commitGate = gate
        AiSessionStore.restoreTimeoutMsForTest = 150L
        try {
            val result = AiSessionStore.applyRestore(listOf(session("slow", 1L)), replace = false)
            assertEquals(SessionRestoreResult.Status.STALLED, result.status)
            assertEquals(0, result.written)
            assertEquals(0, result.removed)
        } finally {
            // 放行被堵住的队列，让后续测试/栅栏能正常收尾
            gate.countDown()
            prefs.commitGate = null
            AiSessionStore.restoreTimeoutMsForTest = 30_000L
            AiSessionStore.awaitIdleForTest()
        }
    }

    @Test
    fun applyRestoreRethrowsWhenCallerCancelsBlockedRestore() = runBlocking {
        val gate = CountDownLatch(1)
        prefs.commitGate = gate
        val baseCommits = prefs.commits()
        val job = launch(Dispatchers.Default) {
            AiSessionStore.applyRestore(listOf(session("cancelled", 1L)), replace = false)
        }
        try {
            waitUntil { prefs.commits() > baseCommits }
            job.cancelAndJoin()
            assertTrue("调用方取消不能被吞成 STALLED", job.isCancelled)
        } finally {
            gate.countDown()
            prefs.commitGate = null
            AiSessionStore.awaitIdleForTest()
        }
    }

    @Test
    fun applyRestoreCountsFailedFilesWhenDiskWriteFails() = runBlocking {
        val blockedRoot = Files.createTempFile("ai-session-not-a-dir", ".tmp").toFile()
        try {
            host.context.filesDirOverride = blockedRoot
            val result = AiSessionStore.applyRestore(listOf(session("bad", 1L)), replace = false)
            assertEquals(SessionRestoreResult.Status.DONE, result.status)
            assertEquals(0, result.written)
            assertEquals(1, result.failed)
            assertTrue("写文件失败的会话不能留在索引里", AiSessionStore.index().none { it.id == "bad" })
        } finally {
            blockedRoot.delete()
        }
    }

    @Test
    fun updateSessionMergesMetadataWithoutClobbering() = runBlocking {
        AiSessionStore.save(session("m1", 100L, "旧标题"))
        AiSessionStore.awaitIdleForTest()

        // 两路元数据改动：改名先落、MCP 勾选后落；后一路从最新快照出发，不能用旧快照把标题盖掉。
        AiSessionStore.updateSession("m1") { it.copy(title = "新标题", customTitle = true) }
        AiSessionStore.updateSession("m1") { it.copy(mcpServerIds = setOf("mcp-a")) }
        AiSessionStore.awaitIdleForTest()

        val reloaded = AiSessionStore.load("m1")
        assertNotNull(reloaded)
        assertEquals("新标题", reloaded?.title)
        assertTrue(reloaded?.customTitle == true)
        assertEquals(setOf("mcp-a"), reloaded?.mcpServerIds)
        // 元数据更新不应把已有轮次清掉。
        assertEquals(listOf("hello-m1"), reloaded?.turns?.map { it.content })
    }

    @Test
    fun updateSessionAbortsWhenTransformReturnsNull() = runBlocking {
        AiSessionStore.save(session("n1", 1L))
        AiSessionStore.awaitIdleForTest()

        val result = AiSessionStore.updateSession("n1") { null }
        assertNull(result)

        val reloaded = AiSessionStore.load("n1")
        assertNotNull(reloaded)
        assertEquals("n1", reloaded?.title)
    }

    @Test
    fun clearSessionEmptiesTurnsAndRemovesAttachments() = runBlocking {
        AiSessionStore.save(session("c1", 100L, "要清空的会话"))
        AiSessionStore.saveAttachmentGroups(
            "c1",
            listOf(
                AiAttachmentGroup(
                    images = listOf(AiImage("image/jpeg", "img-base64")),
                    files = listOf(AiFileAttachment("note.txt", "text/plain", "file-base64", 12L)),
                ),
            ),
        )
        AiSessionStore.awaitIdleForTest()

        val attachFile = File(File(sessionDir, "attachments"), AiSessionStore.fileNameFor("c1") + ".attachments.json")
        assertTrue("附件快照应先落盘", attachFile.isFile)

        AiSessionStore.clearSession("c1")
        AiSessionStore.awaitIdleForTest()

        val reloaded = AiSessionStore.load("c1")
        assertNotNull(reloaded)
        assertTrue("轮次应被清空", reloaded!!.turns.isEmpty())
        assertEquals("标题应保留", "要清空的会话", reloaded.title)
        assertFalse("附件快照文件应删除", attachFile.isFile)
        assertTrue(AiSessionStore.loadAttachmentGroups("c1").isEmpty())
    }

    @Test
    fun attachmentGroupsRoundTripPreserveImagesAndFiles() = runBlocking {
        AiSessionStore.save(session("a1", 1L))
        val groups = listOf(
            AiAttachmentGroup(images = listOf(AiImage("image/png", "b64-1")), files = emptyList()),
            AiAttachmentGroup(images = emptyList(), files = listOf(AiFileAttachment("f.zip", "application/zip", "b64-2", 99L))),
        )
        AiSessionStore.saveAttachmentGroups("a1", groups)
        AiSessionStore.awaitIdleForTest()

        val restored = AiSessionStore.loadAttachmentGroups("a1")
        assertEquals(2, restored.size)
        assertEquals("b64-1", restored[0].images.single().base64)
        assertEquals("f.zip", restored[1].files.single().name)
    }

    private fun waitUntil(timeoutMs: Long = 3_000L, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!condition()) {
            if (System.currentTimeMillis() > deadline) error("condition not met within ${timeoutMs}ms")
            Thread.sleep(10)
        }
    }
}