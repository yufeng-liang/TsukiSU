package com.sukisu.ultra.data.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

class BackupLimitsTest {

    @Test
    fun `text within the limit is read whole`() {
        val body = "backup manifest".toByteArray()

        assertEquals(
            "backup manifest",
            ByteArrayInputStream(body).readBoundedText(BackupLimits.MAX_TEXT_BYTES, "index.json"),
        )
    }

    @Test
    fun `text over the limit is refused as an unreadable index`() {
        // 报 IndexUnreadable 而不是 ReadFailed：文件在、只是不可能是我们要的清单——引擎据此
        // 拒绝把索引整体写回去，而不是拿半份内容覆盖掉它。
        val error = assertThrows(BackupReasonException::class.java) {
            ByteArrayInputStream(ByteArray(4097)).readBoundedText(4096, "index.json")
        }

        assertTrue("expected IndexUnreadable but got ${error.reason}", error.reason is BackupReason.IndexUnreadable)
    }

    @Test
    fun `the cap is eight mebibytes`() {
        // 上限本身也是行为的一部分：调大它等于允许更大的内存尖峰，调小它等于把正常索引挡在门外。
        assertEquals(8L * 1024 * 1024, BackupLimits.MAX_TEXT_BYTES)
    }

    @Test
    fun `entry over its limit is refused as too large, not as a broken index`() {
        // 正文超限曾经复用 IndexUnreadable：用户备份的是聊天记录，却被告知"索引读不出来"。
        val error = assertThrows(BackupReasonException::class.java) {
            ByteArrayInputStream(ByteArray(17)).readEntryText("ai_chat_x.json", limit = 16)
        }

        assertTrue("expected EntryTooLarge but got ${error.reason}", error.reason is BackupReason.EntryTooLarge)
        assertEquals(16L, (error.reason as BackupReason.EntryTooLarge).limitBytes)
        assertEquals("ai_chat_x.json", error.reason.let { (it as BackupReason.EntryTooLarge).fileName })
    }

    @Test
    fun `limit is measured after decompression`() {
        // 上限量的是**解压后**的字节：压到很小的一份内容，解压后超限照样要拒绝。
        val packed = gzip(ByteArray(4096))

        val error = assertThrows(BackupReasonException::class.java) {
            ByteArrayInputStream(packed).readEntryText("ai_chat_x.json.gz", limit = 1024)
        }

        assertTrue(error.reason is BackupReason.EntryTooLarge)
    }

    @Test
    fun `a gz name on non-gzip bytes is reported as corrupt`() {
        val error = assertThrows(BackupReasonException::class.java) {
            ByteArrayInputStream("not gzip at all".toByteArray()).readEntryText("ai_chat_x.json.gz")
        }

        assertTrue("expected EntryCorrupt but got ${error.reason}", error.reason is BackupReason.EntryCorrupt)
    }

    @Test
    fun `a truncated gz stream is reported as corrupt`() {
        val packed = gzip("hello hello hello".toByteArray())
        val truncated = packed.copyOf(packed.size - 4)

        val error = assertThrows(BackupReasonException::class.java) {
            ByteArrayInputStream(truncated).readEntryText("ai_chat_x.json.gz")
        }

        assertTrue("expected EntryCorrupt but got ${error.reason}", error.reason is BackupReason.EntryCorrupt)
    }

    @Test
    fun `the gz suffix is matched regardless of case`() {
        // 共享目录里的文件可能被改成 .GZ：那还是同一份 gzip，不该当成明文去解析。
        val packed = gzip("{\"ok\":true}".toByteArray())

        assertEquals(
            "{\"ok\":true}",
            ByteArrayInputStream(packed).readEntryText("ai_settings_x.JSON.GZ"),
        )
    }

    @Test
    fun `chat entries get their own, larger cap`() {
        // 1000 条会话 × 长上下文：按 32 MiB 掐，用户自己产出的归档会恢复不回来。
        assertEquals(128L * 1024 * 1024, BackupLimits.MAX_CHAT_TEXT_BYTES)
        assertTrue(BackupLimits.MAX_CHAT_TEXT_BYTES > BackupLimits.MAX_ENTRY_TEXT_BYTES)
    }

    private fun gzip(bytes: ByteArray): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        java.util.zip.GZIPOutputStream(out).use { it.write(bytes) }
        return out.toByteArray()
    }
}
