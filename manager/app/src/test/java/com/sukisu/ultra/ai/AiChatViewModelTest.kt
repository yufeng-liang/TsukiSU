package com.sukisu.ultra.ai

import com.sukisu.ultra.R
import com.sukisu.ultra.ai.api.AiModuleFlashPhase
import com.sukisu.ultra.ai.api.AiModuleFlashState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

/**
 * P1-4：AiChatViewModel 直接单测。
 *
 * 用 fake host / 内存 prefs / 临时目录驱动真实 ViewModel，不联网：
 * 失败路径用「禁用」「未配置端点」；队列/取消用禁止执行的 TestDispatcher 把生成任务卡在启动前。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AiChatViewModelTest {

    private lateinit var host: FakeAiHost

    @Before
    fun setUp() {
        host = installFakeAiHost()
        Dispatchers.setMain(UnconfinedTestDispatcher())
        runBlocking { AiSessionStore.awaitIdleForTest() }
    }

    @After
    fun tearDown() {
        runBlocking { runCatching { AiSessionStore.awaitIdleForTest() } }
        Dispatchers.resetMain()
        AiAssistant.resetForTest()
    }

    @Test
    fun initialStateLoadsActiveSessionHistoryAndConfig() {
        AiSettings.save(AiConfig(endpoint = "https://e.example.com", model = "m1", keepHistory = true))
        val s = AiSession(
            id = "s1",
            title = "既有会话",
            updatedAt = 10L,
            turns = listOf(AiTurn(role = "user", content = "你好"), AiTurn(role = "assistant", content = "你好呀")),
        )
        AiSessionStore.save(s)
        AiSessionStore.setActiveId("s1")
        runBlocking { AiSessionStore.awaitIdleForTest() }

        val vm = AiChatViewModel()
        awaitInitialLoad(vm)
        val state = vm.uiState.value

        assertEquals("s1", state.activeSessionId)
        assertEquals("既有会话", state.sessionTitle)
        assertEquals("m1", state.config.model)
        assertEquals(listOf("你好", "你好呀"), state.messages.map { it.content })
        assertEquals(listOf(AiMessageRole.USER, AiMessageRole.ASSISTANT), state.messages.map { it.role })
        // 恢复的历史会话首帧不能先亮出欢迎页默认建议再被清掉，否则底部「聊天建议」行
        // 一闪一收会把消息内容顶得跳一下。
        assertTrue(state.suggestions.isEmpty())
        assertFalse(state.suggestionsLoading)
    }

    @Test
    fun restoringSessionDoesNotExposeDefaultSuggestionsBeforeLoadCompletes() {
        AiSettings.save(AiConfig(endpoint = "https://e.example.com", model = "m1", keepHistory = true))
        AiSessionStore.save(
            AiSession(
                id = "s-suggest",
                title = "既有会话",
                updatedAt = 10L,
                turns = listOf(AiTurn(role = "user", content = "你好"), AiTurn(role = "assistant", content = "你好呀")),
            )
        )
        AiSessionStore.setActiveId("s-suggest")
        runBlocking { AiSessionStore.awaitIdleForTest() }

        val vm = AiChatViewModel()
        // 进入加载态的第一帧（还没等到 IO 回填）就不该带默认建议。
        assertTrue(vm.uiState.value.suggestions.isEmpty())
        awaitInitialLoad(vm)
        val state = vm.uiState.value
        assertFalse(state.isRestoring)
        assertEquals(2, state.messages.size)
        assertTrue(state.suggestions.isEmpty())
        assertFalse(state.suggestionsLoading)

        // continueAsking 关闭时刷新建议也不该再回填默认 chip。
        vm.refreshSuggestions(showSpinner = false)
        assertTrue(vm.uiState.value.suggestions.isEmpty())
    }

    @Test
    fun attachmentOnlyUserTurnRestoresImagesAndFilesFromSnapshot() = runBlocking {
        AiSettings.save(AiConfig(endpoint = "https://e.example.com", model = "m1", keepHistory = true))
        val s = AiSession(
            id = "att",
            updatedAt = 10L,
            turns = listOf(
                AiTurn(role = "user", content = ""),
                AiTurn(role = "assistant", content = "收到"),
            ),
        )
        AiSessionStore.save(s)
        AiSessionStore.saveAttachmentGroups(
            "att",
            listOf(
                AiAttachmentGroup(
                    images = listOf(AiImage("image/jpeg", "aW1n")),
                    files = listOf(AiFileAttachment("note.txt", "text/plain", "aGk=", 2L)),
                ),
                AiAttachmentGroup(),
            ),
        )
        AiSessionStore.setActiveId("att")
        AiSessionStore.awaitIdleForTest()

        val vm = AiChatViewModel()
        awaitInitialLoad(vm)
        val restored = vm.uiState.value.messages

        assertEquals(2, restored.size)
        assertEquals("", restored[0].content)
        assertEquals(listOf("aW1n"), restored[0].images.map { it.base64 })
        assertEquals(listOf("note.txt"), restored[0].files.map { it.name })
        assertEquals("aGk=", restored[0].files.single().base64)
    }

    @Test
    fun attachmentOnlyUserMessageCountsAsPersistedTurn() {
        val imageOnly = AiChatMessage("u1", AiMessageRole.USER, "", images = listOf(AiImage("image/jpeg", "aW1n")))
        val fileOnly = AiChatMessage(
            "u2",
            AiMessageRole.USER,
            "",
            files = listOf(AiFileAttachment("a.txt", "text/plain", "aGk=", 2L)),
        )
        val blankUser = AiChatMessage("u3", AiMessageRole.USER, "")
        val blankAssistant = AiChatMessage("a1", AiMessageRole.ASSISTANT, "")

        assertTrue(imageOnly.isPersistedTurn())
        assertTrue(fileOnly.isPersistedTurn())
        assertFalse(blankUser.isPersistedTurn())
        assertFalse(blankAssistant.isPersistedTurn())
    }

    @Test
    fun toolImageTurnCountsAsPersistedTurn() {
        val toolWithImagePath = AiChatMessage("t1", AiMessageRole.TOOL, "", imagePath = "/cache/ai-generated-x.png")
        val toolWithImagePaths = AiChatMessage(
            "t2",
            AiMessageRole.TOOL,
            "",
            imagePaths = listOf("/cache/mcp_images/a.png"),
        )
        val blankTool = AiChatMessage("t3", AiMessageRole.TOOL, "")
        val userWithImagePath = AiChatMessage("u1", AiMessageRole.USER, "", imagePath = "/cache/ai-generated-x.png")

        assertTrue(toolWithImagePath.isPersistedTurn())
        assertTrue(toolWithImagePaths.isPersistedTurn())
        assertFalse(blankTool.isPersistedTurn())
        // 用户角色不带工具图路径口径：谓词仍按角色闸门过滤，不保留。
        assertFalse(userWithImagePath.isPersistedTurn())
    }

    @Test
    fun sendWhenDisabledReportsErrorAndKeepsInput() {
        // 关闭历史落盘，避免 init 的 loadInitialSession 在后台创建/写入会话，跨测试污染存储。
        AiSettings.save(AiConfig(enabled = false, keepHistory = false))
        val vm = AiChatViewModel()

        vm.onInputChange("  hello  ")
        vm.send()

        // JVM 单测里 Context.getString 是 android.jar 桩（返回 null，或被我们转成空串），
        // 这里只断言失败路径的状态契约：不进入生成、不追加消息、输入框保留、有错误位。
        assertNotNull("禁用时应有错误提示", vm.uiState.value.error)
        assertFalse(vm.uiState.value.isSending)
        assertEquals("  hello  ", vm.uiState.value.input)
        assertTrue(vm.uiState.value.messages.isEmpty())
        vm.clearError()
        assertNull(vm.uiState.value.error)
    }

    @Test
    fun sendWhenEndpointOrModelMissingReportsNotConfigured() {
        AiSettings.save(AiConfig(enabled = true, endpoint = "", model = "", keepHistory = false))
        val vm = AiChatViewModel()

        vm.onInputChange("hello")
        vm.send()

        assertNotNull("未配置端点/模型时应有错误提示", vm.uiState.value.error)
        assertFalse(vm.uiState.value.isSending)
        assertTrue(vm.uiState.value.messages.isEmpty())
    }

    @Test
    fun queueDuringSendingAndStopPausesQueueWithoutRunningChat() {
        // 这个测试要把发送协程卡在启动前，才能稳定验证 isSending 期间的排队与用户停止
        val dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        AiSettings.save(AiConfig(endpoint = "https://invalid host", model = "m", enabled = true, keepHistory = false))
        val vm = AiChatViewModel()

        vm.onInputChange("first")
        vm.send()
        assertTrue("startSend 同步进入生成态", vm.uiState.value.isSending)
        assertEquals(1, vm.uiState.value.messages.size)
        assertEquals("first", vm.uiState.value.messages.single().content)
        assertEquals(AiMessageRole.USER, vm.uiState.value.messages.single().role)
        assertEquals("", vm.uiState.value.input)

        vm.onInputChange("second")
        vm.send() // isSending → im
        vm.onInputChange("third")
        vm.send()
        assertEquals(listOf("second", "third"), vm.uiState.value.queuedMessages.map { it.text })
        assertEquals("", vm.uiState.value.input)

        vm.stop()
        val stopped = vm.uiState.value
        assertFalse(stopped.isSending)
        assertTrue("用户停止后保留队列并暂停", stopped.queuePaused)
        assertEquals(listOf("second", "third"), stopped.queuedMessages.map { it.text })
        assertFalse(stopped.messages.any { it.role == AiMessageRole.ASSISTANT && it.streaming })

        // 再点一次停止：没有生成任务时队列空才复位 paused；有队列则保持 paused
        vm.stop()
        assertTrue(vm.uiState.value.queuePaused)

        // 摘掉队列项 / 编辑队列项
        val queued = vm.uiState.value.queuedMessages
        vm.editQueued(queued.first().id, "second-edited")
        assertEquals("second-edited", vm.uiState.value.queuedMessages.first().text)
        vm.removeQueued(queued.first().id)
        assertEquals(listOf("third"), vm.uiState.value.queuedMessages.map { it.text })
    }

    @Test
    fun updateConfigPersistsAndRefreshesState() {
        AiSettings.save(AiConfig(keepHistory = false))
        val vm = AiChatViewModel()
        val updated = vm.currentConfig().copy(
            endpoint = "https://new.example.com",
            model = "new-model",
            temperature = 0.3f,
            systemPrompt = "be brief",
        )

        vm.updateConfig(updated)

        assertEquals("new-model", vm.uiState.value.config.model)
        assertEquals(0.3f, vm.uiState.value.config.temperature)
        val reloaded = AiSettings.load()
        assertEquals("https://new.example.com", reloaded.endpoint)
        assertEquals("be brief", reloaded.systemPrompt)

        // 外部（如设置页另一次保存）改完 prefs 后 refreshConfig 重新读入
        AiSettings.save(reloaded.copy(model = "other-model"))
        vm.refreshConfig()
        assertEquals("other-model", vm.uiState.value.config.model)
    }

    @Test
    fun newSessionClearsMessagesAndSwitchesActiveSession() {
        AiSettings.save(AiConfig(keepHistory = true))
        AiSessionStore.save(AiSession(id = "s1", updatedAt = 1L, turns = listOf(AiTurn("user", "old"))))
        AiSessionStore.setActiveId("s1")
        runBlocking { AiSessionStore.awaitIdleForTest() }
        val vm = AiChatViewModel()
        awaitInitialLoad(vm)
        assertEquals(listOf("old"), vm.uiState.value.messages.map { it.content })

        vm.newSession()

        val state = vm.uiState.value
        assertNotEquals("s1", state.activeSessionId)
        assertTrue(state.messages.isEmpty())
        assertTrue(state.sessionTitle.isNotEmpty())
        assertTrue(state.sessions.any { it.id == state.activeSessionId })
        assertEquals(state.activeSessionId, AiSessionStore.activeId())
    }

    @Test
    fun renameSessionValidatesEmptyAndTooLongTitles() {
        AiSettings.save(AiConfig(keepHistory = false))
        val vm = AiChatViewModel()
        val id = vm.uiState.value.activeSessionId

        assertEquals(R.string.ai_session_name_empty, vm.renameSession(id, "   "))
        assertEquals(R.string.ai_session_name_too_long, vm.renameSession(id, "x".repeat(AI_SESSION_TITLE_MAX_LENGTH + 1)))
        assertNull(vm.renameSession(id, "合法标题"))
    }

    @Test
    fun syncAfterRestoreReloadsSessionAndBlocksSendWhileRestoring() {
        val dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        AiSettings.save(AiConfig(keepHistory = true))
        AiSessionStore.save(AiSession(id = "old", updatedAt = 1L, turns = listOf(AiTurn("user", "old-msg"))))
        AiSessionStore.setActiveId("old")
        runBlocking { AiSessionStore.awaitIdleForTest() }
        val vm = AiChatViewModel()
        assertEquals("old", vm.uiState.value.activeSessionId)

        val restored = AiSession(
            id = "restored",
            title = "恢复的会话",
            updatedAt = 99L,
            turns = listOf(AiTurn("user", "new-msg")),
        )
        val result = runBlocking { AiSessionStore.applyRestore(listOf(restored), replace = true) }
        assertTrue(result.status == SessionRestoreResult.Status.DONE)
        // 覆盖恢复会清掉旧 activeId 指向的会话；这里显式选回恢复出来的会话再触发重载。
        AiSessionStore.setActiveId("restored")

        vm.syncAfterRestore()
        assertTrue("恢复重载期间应显示占位并拦发送", vm.uiState.value.isRestoring)
        vm.onInputChange("blocked")
        vm.send()
        assertFalse("isRestoring 时 send 不得启动生成", vm.uiState.value.isSending)
        assertEquals("blocked", vm.uiState.value.input)

        val deadline = System.currentTimeMillis() + 3_000L
        while (true) {
            dispatcher.scheduler.advanceUntilIdle()
            if (!vm.uiState.value.isRestoring) break
            if (System.currentTimeMillis() > deadline) error("restore reload did not finish")
            Thread.sleep(10)
        }
        val state = vm.uiState.value
        assertEquals("restored", state.activeSessionId)
        assertEquals("恢复的会话", state.sessionTitle)
        assertEquals(listOf("new-msg"), state.messages.map { it.content })
        // 重载开始时会清掉旧输入框；重载期间新敲进去的字不再被 send 发走，但也不该被吞掉
        assertEquals("blocked", state.input)
    }

    @Test
    fun adoptFlashStateScopesOverlayToOwningSession() {
        AiSettings.save(AiConfig(keepHistory = true))
        AiSessionStore.save(AiSession(id = "s1", updatedAt = 1L, turns = listOf(AiTurn("user", "old"))))
        AiSessionStore.setActiveId("s1")
        runBlocking { AiSessionStore.awaitIdleForTest() }
        val vm = AiChatViewModel()
        awaitInitialLoad(vm)
        val ownerSession = vm.uiState.value.activeSessionId
        val done = AiModuleFlashState(
            id = "flash-1",
            phase = AiModuleFlashPhase.SUCCESS,
            displayName = "demo.zip",
            moduleId = "demo",
        )

        vm.adoptFlashState(done)
        assertEquals(done, vm.uiState.value.flashState)
        assertEquals(ownerSession, vm.uiState.value.flashOwnerSessionId)

        vm.openFlashDialog()
        assertTrue(vm.uiState.value.flashDialogVisible)
        vm.closeFlashDialog()
        assertFalse(vm.uiState.value.flashDialogVisible)

        // 切会话后旧会话的刷入状态不能再把浮层弹出来
        vm.newSession()
        vm.openFlashDialog()
        assertFalse(vm.uiState.value.flashDialogVisible)
        assertNotNull(vm.uiState.value.flashState)
    }

    @Test
    fun deleteNonActiveSessionOnlyUpdatesList() {
        AiSettings.save(AiConfig(keepHistory = true))
        AiSessionStore.save(AiSession(id = "a", updatedAt = 2L, turns = listOf(AiTurn("user", "a"))))
        AiSessionStore.save(AiSession(id = "b", updatedAt = 3L, turns = listOf(AiTurn("user", "b"))))
        AiSessionStore.setActiveId("a")
        runBlocking { AiSessionStore.awaitIdleForTest() }
        val vm = AiChatViewModel()
        awaitInitialLoad(vm)
        assertEquals("a", vm.uiState.value.activeSessionId)

        vm.deleteSession("b")

        assertEquals("a", vm.uiState.value.activeSessionId)
        assertTrue(vm.uiState.value.sessions.none { it.id == "b" })
    }

    @Test
    fun clearHistoryPersistsEmptySessionAndDropsAttachments() = runBlocking {
        AiSettings.save(AiConfig(keepHistory = true))
        AiSessionStore.save(
            AiSession(
                id = "c1",
                title = "旧会话",
                updatedAt = 10L,
                turns = listOf(AiTurn(role = "user", content = "旧消息"), AiTurn(role = "assistant", content = "旧回复")),
            ),
        )
        AiSessionStore.saveAttachmentGroups(
            "c1",
            listOf(AiAttachmentGroup(images = listOf(AiImage("image/jpeg", "img")), files = emptyList())),
        )
        AiSessionStore.setActiveId("c1")
        AiSessionStore.awaitIdleForTest()

        val vm = AiChatViewModel()
        awaitInitialLoad(vm)
        assertEquals(listOf("旧消息", "旧回复"), vm.uiState.value.messages.map { it.content })

        vm.clearHistory()
        // clearHistory 的落盘在 viewModelScope IO 协程里，awaitIdle 栅栏等不到它开跑；
        // 轮询直到 store 轮次与附件快照都清空（3s 超时再失败）。
        waitUntil {
            AiSessionStore.load("c1")?.turns?.isEmpty() == true &&
                AiSessionStore.loadAttachmentGroups("c1").isEmpty()
        }

        // 落盘轮次与附件快照都已清空：进程重建 / 切回后不再回潮。
        val reloaded = AiSessionStore.load("c1")
        assertNotNull(reloaded)
        assertTrue("轮次应落盘清空", reloaded!!.turns.isEmpty())
        assertTrue("附件快照应清空", AiSessionStore.loadAttachmentGroups("c1").isEmpty())

        // 模拟重进：新 ViewModel 从盘上读到空会话，首条消息不带旧上下文。
        val vm2 = AiChatViewModel()
        awaitInitialLoad(vm2)
        assertTrue(vm2.uiState.value.messages.isEmpty())
        assertEquals("c1", vm2.uiState.value.activeSessionId)
    }

    @Test
    fun persistedAttachmentOnlyTurnSurvivesSaveAndReload() = runBlocking {
        AiSettings.save(AiConfig(endpoint = "https://e.example.com", model = "m1", keepHistory = true))
        val cacheDir = host.context.cacheDir
        // 在白名单位置建真实文件：回填路径要通过 cacheDir 白名单校验。
        val generatedFile = File(cacheDir, "ai-generated-loop.png").apply { writeBytes(ByteArray(1)) }
        val mcpDir = File(cacheDir, MCP_IMAGE_DIR).apply { mkdirs() }
        val mcpA = File(mcpDir, "loop-a.png").apply { writeBytes(ByteArray(1)) }
        val mcpB = File(mcpDir, "loop-b.png").apply { writeBytes(ByteArray(1)) }

        val messages = listOf(
            AiChatMessage(
                "u-img",
                AiMessageRole.USER,
                "",
                images = listOf(AiImage("image/jpeg", "img-base64")),
            ),
            AiChatMessage(
                "u-file",
                AiMessageRole.USER,
                "",
                files = listOf(AiFileAttachment("note.txt", "text/plain", "file-base64", 12L)),
            ),
            // 正文空白但带工具单图路径：靠谓词保留。
            AiChatMessage("t1", AiMessageRole.TOOL, "", imagePath = generatedFile.absolutePath),
            AiChatMessage(
                "t2",
                AiMessageRole.TOOL,
                "MCP 返回 2 张图片",
                imagePaths = listOf(mcpA.absolutePath, mcpB.absolutePath),
            ),
            // 空正文 / 空附件：应被过滤，不落盘。
            AiChatMessage("blank", AiMessageRole.USER, ""),
        )
        val persisted = buildPersistedHistory(messages)
        val turns = persisted.map { it.first }
        val groups = persisted.map { it.second }

        AiSessionStore.save(AiSession(id = "close", updatedAt = 1L, turns = turns))
        AiSessionStore.saveAttachmentGroups("close", groups)
        AiSessionStore.setActiveId("close")
        AiSessionStore.awaitIdleForTest()

        val vm = AiChatViewModel()
        awaitInitialLoad(vm)
        val restored = vm.uiState.value.messages

        assertEquals(4, restored.size)
        assertEquals(
            listOf(AiMessageRole.USER, AiMessageRole.USER, AiMessageRole.TOOL, AiMessageRole.TOOL),
            restored.map { it.role },
        )
        // 图片-only 用户消息：附件 base64 从旁路快照回填。
        assertEquals("", restored[0].content)
        assertEquals(listOf("img-base64"), restored[0].images.map { it.base64 })
        // 文件-only 用户消息：文件名 / base64 / 大小元数据原样回填。
        assertEquals(listOf("note.txt"), restored[1].files.map { it.name })
        assertEquals("file-base64", restored[1].files.single().base64)
        assertEquals(12L, restored[1].files.single().sizeBytes)
        // 工具单图 / 多图路径原样回填。
        assertEquals(generatedFile.absolutePath, restored[2].imagePath)
        assertEquals(listOf(mcpA.absolutePath, mcpB.absolutePath), restored[3].imagePaths)
    }

    @Test
    fun orderedAssistantPartsRestoreAndBuildSameBlockOrder() = runBlocking {
        AiSettings.save(AiConfig(endpoint = "https://e.example.com", model = "m1", keepHistory = true))
        val parts = listOf(
            AiMessagePart.Reasoning(text = "第一段思考", reasoningMs = 320L, startedAt = 10L, finishedAt = 330L),
            AiMessagePart.Text("第一段正文"),
            AiMessagePart.Reasoning(text = "第二段思考", reasoningMs = 280L, startedAt = 500L, finishedAt = 780L),
            AiMessagePart.Text("第二段正文"),
        )
        val turns = listOf(
            AiTurn(role = "user", content = "问题"),
            AiTurn(role = "assistant", content = "第一段正文第二段正文", reasoning = "第一段思考第二段思考", parts = parts),
        )
        AiSessionStore.save(AiSession(id = "ordered-parts", updatedAt = 1L, turns = turns))
        AiSessionStore.setActiveId("ordered-parts")
        AiSessionStore.awaitIdleForTest()

        val vm = AiChatViewModel()
        awaitInitialLoad(vm)
        val restored = vm.uiState.value.messages
        val assistant = restored.last()
        assertEquals(parts, assistant.parts)

        val blocks = buildAiTurnView(restored).blocks
        assertEquals(4, blocks.size)
        assertEquals(
            listOf("第一段思考", "第二段思考"),
            blocks.filterIsInstance<AiTurnBlock.Thinking>()
                .flatMap { block -> block.steps.filterIsInstance<AiThinkingStep.Reasoning>().map { it.text } },
        )
        assertEquals(
            listOf("第一段正文", "第二段正文"),
            blocks.filterIsInstance<AiTurnBlock.Content>().map { it.text },
        )
    }

    @Test
    fun restoredMessagesDropsUntrustedImagePaths() = runBlocking {
        AiSettings.save(AiConfig(keepHistory = true))
        val cacheDir = host.context.cacheDir
        val mcpDir = File(cacheDir, MCP_IMAGE_DIR).apply { mkdirs() }
        val mcpOk = File(mcpDir, "trusted.png").apply { writeBytes(ByteArray(1)) }

        val turns = listOf(
            AiTurn(role = "tool", content = "外部单图", imagePath = "/outside/ai-generated-x.png"),
            AiTurn(
                role = "tool",
                content = "混合多图",
                imagePaths = listOf("/outside/a.png", mcpOk.absolutePath),
            ),
        )
        AiSessionStore.save(AiSession(id = "untrusted", updatedAt = 1L, turns = turns))
        AiSessionStore.setActiveId("untrusted")
        AiSessionStore.awaitIdleForTest()

        val vm = AiChatViewModel()
        awaitInitialLoad(vm)
        val restored = vm.uiState.value.messages

        assertEquals(2, restored.size)
        // cacheDir 外的单图路径丢弃。
        assertNull(restored[0].imagePath)
        assertTrue(restored[0].imagePaths.isEmpty())
        // 多图列表里越界项被过滤，白名单内的保留。
        assertEquals(listOf(mcpOk.absolutePath), restored[1].imagePaths)
    }

    /** 等待冷启动的 IO 会话回填完成；keepHistory 关闭或无历史时立即返回。 */
    private fun awaitInitialLoad(vm: AiChatViewModel) {
        val deadline = System.currentTimeMillis() + 3_000L
        while (vm.uiState.value.isRestoring) {
            if (System.currentTimeMillis() > deadline) error("initial session load did not finish")
            Thread.sleep(10)
        }
    }

    /** 轮询等待条件成立；3s 超时再失败，不用固定 sleep。 */
    private fun waitUntil(timeoutMs: Long = 3_000L, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!condition()) {
            if (System.currentTimeMillis() > deadline) error("condition not met within ${timeoutMs}ms")
            Thread.sleep(10)
        }
    }
}