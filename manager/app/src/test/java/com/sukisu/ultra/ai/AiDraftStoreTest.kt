package com.sukisu.ultra.ai

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import kotlin.io.path.createTempDirectory

/**
 * AiDraftStore 纯单测：临时目录驱动真实的写盘 / 读取 / 清理逻辑，不依赖 Robolectric、不碰真机。
 */
class AiDraftStoreTest {

    private lateinit var root: File
    private lateinit var store: AiDraftStore

    @Before
    fun setUp() {
        root = createTempDirectory("ai-draft-store-test").toFile()
        store = AiDraftStore(root)
    }

    @After
    fun tearDown() {
        root.deleteRecursively()
    }

    @Test
    fun saveAndLoadRoundTripsDraft() {
        val draft = AiStoredDraft(
            text = "今晚吃什么",
            images = listOf(AiImage("image/png", "b64-img-1")),
            files = listOf(AiFileAttachment("note.txt", "text/plain", "b64-file-1", 9L)),
            editingMessageId = "msg-12",
            editingText = "编辑中原文",
            updatedAt = 1700000000L,
        )

        assertTrue(store.save("session-a", draft))
        val loaded = store.load("session-a")

        requireNotNull(loaded)
        assertEquals(draft.text, loaded.text)
        assertEquals(1, loaded.images.size)
        assertEquals("image/png", loaded.images[0].mimeType)
        assertEquals("b64-img-1", loaded.images[0].base64)
        assertEquals(1, loaded.files.size)
        assertEquals("note.txt", loaded.files[0].name)
        assertEquals(9L, loaded.files[0].sizeBytes)
        assertEquals("msg-12", loaded.editingMessageId)
        assertEquals("编辑中原文", loaded.editingText)
        assertEquals(1700000000L, loaded.updatedAt)
    }

    @Test
    fun loadMissingFileReturnsNull() {
        assertNull(store.load("never-saved"))
    }

    @Test
    fun overwriteReplacesPreviousDraft() {
        assertTrue(store.save("session-b", AiStoredDraft(text = "第一版")))
        assertTrue(store.save("session-b", AiStoredDraft(text = "第二版", files = emptyList())))

        val loaded = requireNotNull(store.load("session-b"))
        assertEquals("第二版", loaded.text)
        assertTrue(loaded.images.isEmpty())
        assertTrue(loaded.files.isEmpty())
    }

    @Test
    fun clearRemovesSingleSessionDraft() {
        assertTrue(store.save("session-c", AiStoredDraft(text = "待清理")))
        store.clear("session-c")
        assertNull(store.load("session-c"))
    }

    @Test
    fun clearAllRemovesOnlyDraftJsonInsideRoot() {
        assertTrue(store.save("session-d", AiStoredDraft(text = "草稿一")))
        assertTrue(store.save("session-e", AiStoredDraft(text = "草稿二")))
        // 目录外 / 非 json 文件不应被 clearAll 触碰。
        val outside = File(root, "keep-me.txt").apply { writeText("保留") }
        val subDir = File(root, "sub").apply { mkdirs() }
        val subJson = File(subDir, "nested.json").apply { writeText("{}") }

        store.clearAll()

        assertNull(store.load("session-d"))
        assertNull(store.load("session-e"))
        assertTrue(outside.exists())
        assertTrue(subJson.exists())
    }

    @Test
    fun corruptedJsonReturnsNullAndDoesNotThrow() {
        val file = store.draftFile("session-f")
        file.parentFile?.mkdirs()
        file.writeText("{这不是合法 JSON")

        assertNull(store.load("session-f"))
    }

    @Test
    fun blankDraftDeletesPreviousFile() {
        assertTrue(store.save("session-g", AiStoredDraft(text = "已有内容")))
        // 空草稿保存：旧文件被删掉，而不是留一份空 JSON。
        assertTrue(store.save("session-g", AiStoredDraft.EMPTY))

        assertNull(store.load("session-g"))
    }

    @Test
    fun blankSessionIdIsIgnored() {
        assertFalse(store.save("   ", AiStoredDraft(text = "不该落盘")))
        assertNull(store.load(""))
        store.clear("")
        store.clearAll()
        assertTrue(root.listFiles().isNullOrEmpty())
    }

    @Test
    fun pathTraversalSessionIdIsKeptInsideRoot() {
        val traversal = "../../../etc/ai-draft"
        val file = store.draftFile(traversal)

        // 解析后的真实路径必须仍在草稿目录内，不允许跳出 rootDir。
        val rootCanonical = root.canonicalFile
        val fileCanonical = file.canonicalFile
        assertTrue(fileCanonical.startsWith(rootCanonical))

        assertTrue(store.save(traversal, AiStoredDraft(text = "穿越测试")))
        val loaded = requireNotNull(store.load(traversal))
        assertEquals("穿越测试", loaded.text)
    }

    @Test
    fun oversizedDraftIsRejectedWithoutDamagingExistingFile() {
        assertTrue(store.save("session-h", AiStoredDraft(text = "原有安全草稿")))

        // 构造一份超过 24MB 估算的草稿：base64 串凑够上限字节数即可，不真实写盘。
        val huge = AiStoredDraft(
            text = "超长内容",
            images = listOf(AiImage("image/png", "x".repeat((AiDraftStore.MAX_DRAFT_BYTES + 1).toInt()))),
        )

        assertFalse(store.save("session-h", huge))

        val preserved = requireNotNull(store.load("session-h"))
        assertEquals("原有安全草稿", preserved.text)
    }

    @Test
    fun isEmptyReflectsDraftContent() {
        assertTrue(AiStoredDraft.EMPTY.isEmpty)
        assertTrue(AiStoredDraft(text = "   ", editingText = "\t").isEmpty)
        assertFalse(AiStoredDraft(text = "有字").isEmpty)
        assertFalse(AiStoredDraft(images = listOf(AiImage("image/png", "b"))).isEmpty)
        assertFalse(AiStoredDraft(files = listOf(AiFileAttachment("f.zip", "application/zip", "b", 1L))).isEmpty)
        assertFalse(AiStoredDraft(editingMessageId = "m").isEmpty)
        assertFalse(AiStoredDraft(editingText = "编辑中").isEmpty)
    }
}
