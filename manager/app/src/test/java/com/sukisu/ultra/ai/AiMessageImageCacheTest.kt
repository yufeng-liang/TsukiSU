package com.sukisu.ultra.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File

/**
 * 消息图片缓存链路的纯 JVM 回归：路径收集（单张 + 批量）、白名单清理、有界读取。
 *
 * 全部走临时目录与内存流，不碰网络、不碰 Android Keystore；临时目录在 finally 里回收。
 */
class AiMessageImageCacheTest {

    private fun message(
        id: String,
        imagePath: String? = null,
        imagePaths: List<String> = emptyList(),
    ) = AiChatMessage(
        id = id,
        role = AiMessageRole.USER,
        content = "content-$id",
        imagePath = imagePath,
        imagePaths = imagePaths,
    )

    // ------------------------------------------------------------ 路径收集

    @Test
    fun collectMergesSingleAndBatchPathsDropsBlanksDedupesAndKeepsOrder() {
        val messages = listOf(
            message(
                "m1",
                imagePath = "/root/ai-generated-1.png",
                imagePaths = listOf("/mcp/1.png", "   ", "", "/mcp/2.png"),
            ),
            message(
                "m2",
                imagePath = "/mcp/1.png",
                imagePaths = listOf("/root/ai-generated-1.png", "/root/ai-generated-2.png"),
            ),
            message("m3", imagePath = null, imagePaths = listOf("/mcp/3.png", "/mcp/3.png")),
        )

        // imagePath 先入，imagePaths 后入；空串/纯空白被丢掉；跨槽位重复只留第一次出现。
        assertEquals(
            listOf(
                "/root/ai-generated-1.png",
                "/mcp/1.png",
                "/mcp/2.png",
                "/root/ai-generated-2.png",
                "/mcp/3.png",
            ),
            collectMessageImagePaths(messages),
        )
    }

    @Test
    fun collectReturnsEmptyWhenMessagesEmptyOrEveryPathIsBlank() {
        assertTrue(collectMessageImagePaths(emptyList()).isEmpty())

        val messages = listOf(
            message("m1", imagePath = null, imagePaths = listOf("")),
            message("m2", imagePath = "  ", imagePaths = listOf("   ")),
        )
        assertTrue(collectMessageImagePaths(messages).isEmpty())
    }

    // ------------------------------------------------------------ 缓存清理

    @Test
    fun deleteRemovesRootWhitelistAndMcpImagesWhileLeavingOtherPathsAlone() {
        val dir = kotlin.io.path.createTempDirectory("ai-cache-test").toFile()
        val outsideDir = File(dir.parentFile, "ai-cache-outside")
        try {
            // 允许删除：根目录 ai-generated-* / ai-edit-source-* 与 mcp_images/ 内文件。
            val rootGenerated = listOf("ai-generated-1.png", "ai-generated-2.png")
            val rootEditSource = "ai-edit-source-1.png"
            val mcpImages = listOf("shot-1.png", "shot-2.png")
            rootGenerated.forEach { File(dir, it).writeBytes(ByteArray(1)) }
            File(dir, rootEditSource).writeBytes(ByteArray(1))
            val mcpDir = File(dir, MCP_IMAGE_DIR).apply { mkdirs() }
            mcpImages.forEach { File(mcpDir, it).writeBytes(ByteArray(1)) }

            // 不得误删：根目录其他名字、根目录同名目录、mcp_images 嵌套子目录、普通兄弟目录。
            File(dir, "plain-note.txt").writeBytes(ByteArray(1))
            File(dir, "ai-not-generated.txt").writeBytes(ByteArray(1))
            val generatedDir = File(dir, "ai-generated-dir").apply { mkdirs() }
            File(generatedDir, "inner.png").writeBytes(ByteArray(1))
            val nestedDir = File(mcpDir, "sub").apply { mkdirs() }
            File(nestedDir, "deep.png").writeBytes(ByteArray(1))
            val otherDir = File(dir, "other_dir").apply { mkdirs() }
            File(otherDir, "outside.png").writeBytes(ByteArray(1))

            // 不得越界：root 之外的兄弟目录、带 `..` 段但解析到 root 之外的文件、不存在的文件。
            outsideDir.mkdirs()
            val sibling = File(outsideDir, "ai-generated-sibling.png").apply {
                writeBytes(ByteArray(1))
            }
            val escaped = File(outsideDir, "ai-generated-escape.png").apply {
                writeBytes(ByteArray(1))
            }
            // 输入路径里带 `..` 跳出 root，规范化后落在 outsideDir（root 之外），必须被忽略。
            val escapedPath = File(dir, "../${outsideDir.name}/ai-generated-escape.png").absolutePath
            val missing = File(dir, "ai-generated-missing.png")

            val paths = buildList {
                rootGenerated.forEach { add(File(dir, it).absolutePath) }
                add(File(dir, rootEditSource).absolutePath)
                mcpImages.forEach { add(File(mcpDir, it).absolutePath) }
                add(File(dir, "plain-note.txt").absolutePath)
                add(File(dir, "ai-not-generated.txt").absolutePath)
                add(File(generatedDir, "inner.png").absolutePath)
                add(File(nestedDir, "deep.png").absolutePath)
                add(File(otherDir, "outside.png").absolutePath)
                add(sibling.absolutePath)
                add(escapedPath)
                add(missing.absolutePath)
                add("")
                add(" ")
                // 含 NUL 的非法路径：规范化失败必须被收敛跳过，不得抛异常。
                add("ai-generated-\u0000.png")
            }

            val deleted = deleteMessageImageCache(dir, paths)

            assertEquals(5, deleted)

            // 白名单文件已被删掉。
            assertFalse(File(dir, rootGenerated[0]).exists())
            assertFalse(File(dir, rootGenerated[1]).exists())
            assertFalse(File(dir, rootEditSource).exists())
            assertFalse(File(mcpDir, mcpImages[0]).exists())
            assertFalse(File(mcpDir, mcpImages[1]).exists())

            // 受保护的文件全部保留。
            assertTrue(File(dir, "plain-note.txt").exists())
            assertTrue(File(dir, "ai-not-generated.txt").exists())
            assertTrue(File(generatedDir, "inner.png").exists())
            assertTrue(File(nestedDir, "deep.png").exists())
            assertTrue(File(otherDir, "outside.png").exists())
            assertTrue(sibling.exists())
            assertTrue(escaped.exists())
            assertFalse(missing.exists())
        } finally {
            outsideDir.deleteRecursively()
            dir.deleteRecursively()
        }
    }

    @Test
    fun deleteOnNonexistentRootReturnsZeroAndDoesNotThrow() {
        val missingRoot = kotlin.io.path.createTempDirectory("ai-cache-missing").toFile()
        missingRoot.deleteRecursively()
        try {
            val paths = listOf(
                File(missingRoot, "ai-generated-x.png").absolutePath,
                File(File(missingRoot, MCP_IMAGE_DIR), "shot.png").absolutePath,
            )
            assertEquals(0, deleteMessageImageCache(missingRoot, paths))
        } finally {
            missingRoot.deleteRecursively()
        }
    }

    // ------------------------------------------------------------ 有界读取

    @Test
    fun readBoundedBytesReadsWholeContentWhenWithinLimit() {
        val data = ByteArray(10) { it.toByte() }
        val result = readBoundedBytes(ByteArrayInputStream(data), 20)!!
        assertEquals(data.toList(), result.toList())
    }

    @Test
    fun readBoundedBytesAcceptsPayloadExactlyAtLimit() {
        val data = ByteArray(5) { it.toByte() }
        val result = readBoundedBytes(ByteArrayInputStream(data), 5)!!
        assertEquals(5, result.size)
        assertEquals(data.toList(), result.toList())
    }

    @Test
    fun readBoundedBytesReturnsNullWhenOneByteOverLimit() {
        val data = ByteArray(6) { it.toByte() }
        assertEquals(null, readBoundedBytes(ByteArrayInputStream(data), 5))
    }

    @Test
    fun readBoundedBytesSpanningMultipleBuffersHonoursLimit() {
        val underLimit = ByteArray(100_000) { it.toByte() }
        assertEquals(100_000, readBoundedBytes(ByteArrayInputStream(underLimit), 200_000)!!.size)

        val overLimit = ByteArray(100_001) { it.toByte() }
        assertEquals(null, readBoundedBytes(ByteArrayInputStream(overLimit), 100_000))
    }

    @Test
    fun readBoundedBytesEmptyStreamReturnsEmptyArray() {
        val result = readBoundedBytes(ByteArrayInputStream(ByteArray(0)), 10)!!
        assertTrue(result.isEmpty())
    }

    @Test
    fun readBoundedBytesNegativeLimitReturnsNull() {
        val data = ByteArray(8) { it.toByte() }
        assertEquals(null, readBoundedBytes(ByteArrayInputStream(data), -1))
    }
}
