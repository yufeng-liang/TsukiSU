package com.sukisu.ultra.ai.host

import com.sukisu.ultra.ai.AiSession
import com.sukisu.ultra.data.backup.BackupKind
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

/**
 * 聊天归档的「盘上那份字节」。
 *
 * 两件事在这里钉住：
 * 1. 校验和与体积算的是**压缩后**的字节（恢复侧 VerifyingInputStream 校验的也是它）；
 * 2. 同一份内容重复导出，指纹一样——否则每次备份都被当成新内容，云端/共享目录会堆满重复归档。
 */
class AiChatBackupSourceTest {

    private val fixedClock = { Instant.ofEpochMilli(1_700_000_000_000L) }

    @Test
    fun `sha256 and size describe the compressed bytes, not the json`() = runBlocking {
        val source = AiChatBackupSource(read = { bundle() }, clock = fixedClock)

        val artifact = source.export(selected = null, onPacking = {}).getOrThrow().artifacts.single()
        val onDisk = artifact.openContent().readBytes()

        assertEquals(BackupKind.AI_CHAT, artifact.kind)
        assertEquals(onDisk.size.toLong(), artifact.sizeBytes)
        // gzip 魔数：盘上那份必须是压过的，否则 sizeBytes/sha256 又变回"算的是明文"。
        assertArrayEquals(byteArrayOf(0x1f, 0x8b.toByte()), onDisk.copyOf(2))
        // 明文比压过的大：这条顺带证明 sizeBytes 不是明文长度。
        val plain = AiBackupCodec.renderChat(bundle()).toByteArray().size
        assertTrue("compressed ${onDisk.size} should be smaller than plain $plain", onDisk.size < plain)
    }

    @Test
    fun `the same content produces the same fingerprint twice`() = runBlocking {
        // GZIPOutputStream 的头里没有 mtime（JDK 恒写 0），所以同一份输入必然得到同一份字节。
        // 这条一旦破了，去重规则会把每次自动备份都算成新内容。
        val first = AiChatBackupSource(read = { bundle() }, clock = fixedClock)
            .export(null) {}.getOrThrow().artifacts.single()
        val second = AiChatBackupSource(read = { bundle() }, clock = fixedClock)
            .export(null) {}.getOrThrow().artifacts.single()

        assertEquals(first.sha256, second.sha256)
        assertEquals(first.sizeBytes, second.sizeBytes)
        assertEquals(first.fileName, second.fileName)
    }

    @Test
    fun `an empty chat history produces no archive`() = runBlocking {
        val source = AiChatBackupSource(
            read = { AiBackupCodec.ChatBundle() },
            clock = fixedClock,
        )

        assertTrue(source.export(null) {}.getOrThrow().artifacts.isEmpty())
    }

    private fun bundle() = AiBackupCodec.ChatBundle(
        activeSessionId = "s_1",
        sessions = listOf(
            AiSession(
                id = "s_1",
                title = "备份那点事",
                updatedAt = 1_700_000_000_000L,
                turns = emptyList(),
                mcpServerIds = setOf("m1"),
            ),
        ),
    )
}
