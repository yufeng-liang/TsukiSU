package com.sukisu.ultra.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 生成图缓存淘汰与扩展名魔数识别的回归测试（纯文件操作，临时目录）。 */
class AiImageCachePruneTest {

    @Test
    fun pruneKeepsNewestGeneratedAndRemovesEditSource() {
        val dir = kotlin.io.path.createTempDirectory("ai-prune-test").toFile()
        try {
            val base = System.currentTimeMillis()
            val kept = (1..30).map { index ->
                File(dir, "ai-generated-$index.png").apply {
                    writeBytes(ByteArray(1))
                    setLastModified(base + index)
                }
            }
            val old = File(dir, "ai-generated-old.png").apply {
                writeBytes(ByteArray(1))
                setLastModified(base - 1000)
            }
            val editSource = File(dir, "ai-edit-source-1.png").apply { writeBytes(ByteArray(1)) }

            pruneAiGeneratedImages(dir, KEEP_GENERATED_IMAGES)

            val remaining = dir.listFiles()?.map { it.name }.orEmpty().toSet()
            assertTrue(kept.all { it.name in remaining })
            assertFalse(old.name in remaining)
            assertFalse(editSource.name in remaining)
            assertEquals(KEEP_GENERATED_IMAGES, remaining.size)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun detectsImageExtensionByMagicNumber() {
        assertEquals("jpg", imageExtension(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte())))
        assertEquals(
            "png",
            imageExtension(byteArrayOf(0x89.toByte(), 0x50.toByte(), 0x4E, 0x47)),
        )
        assertEquals(
            "gif",
            // GIF 魔数是 6 字节 "GIF87a"/"GIF89a"，只给 4 字节会被长度闸门挡掉。
            imageExtension(
                byteArrayOf(
                    'G'.code.toByte(), 'I'.code.toByte(), 'F'.code.toByte(),
                    '8'.code.toByte(), '7'.code.toByte(), 'a'.code.toByte(),
                ),
            ),
        )
        val webp = ByteArray(12).apply {
            this[0] = 'R'.code.toByte()
            this[8] = 'W'.code.toByte()
        }
        assertEquals("webp", imageExtension(webp))
        // 识别不出兜底 png。
        assertEquals("png", imageExtension(ByteArray(4)))
    }

    @Test
    fun whitelistAllowsGeneratedEditSourceAndMcpImages() {
        val dir = kotlin.io.path.createTempDirectory("ai-whitelist-allow").toFile()
        try {
            val mcpDir = File(dir, MCP_IMAGE_DIR).apply { mkdirs() }
            File(mcpDir, "a.png").writeBytes(ByteArray(1))

            assertTrue(isAllowedMessageImageCachePath(dir, File(dir, "ai-generated-123.png").absolutePath))
            assertTrue(isAllowedMessageImageCachePath(dir, File(dir, "ai-edit-source-456.png").absolutePath))
            assertTrue(isAllowedMessageImageCachePath(dir, File(mcpDir, "a.png").absolutePath))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun whitelistRejectsOutOfBoundsPaths() {
        val dir = kotlin.io.path.createTempDirectory("ai-whitelist-reject").toFile()
        try {
            // cacheDir 根目录下其他文件名：前缀不匹配，拒绝。
            assertFalse(isAllowedMessageImageCachePath(dir, File(dir, "other.png").absolutePath))
            // 外部目录里的同名文件：父目录不在白名单内，拒绝。
            val outside = File(System.getProperty("java.io.tmpdir"), "ai-generated-outside.png")
            assertFalse(isAllowedMessageImageCachePath(dir, outside.absolutePath))
            // `..` 穿越到 cacheDir 之外：canonical 比对后越界，拒绝。
            val traversal = File(File(dir, ".."), "ai-generated-1.png").absolutePath
            assertFalse(isAllowedMessageImageCachePath(dir, traversal))
            // 相册相对路径：父目录解析不到 cacheDir，拒绝。
            assertFalse(isAllowedMessageImageCachePath(dir, "DCIM/photo.jpg"))
            // 空串 / 非法路径：拒绝。
            assertFalse(isAllowedMessageImageCachePath(dir, ""))
        } finally {
            dir.deleteRecursively()
        }
    }
}
