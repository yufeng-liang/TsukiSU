package com.sukisu.ultra.core.tasks

import java.io.IOException
import java.nio.ByteBuffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

/** Payload REPLACE 写入循环：短写必须推进偏移，0 字节写入必须失败而不是死循环。 */
class PayloadWriteTest {

    @Test
    fun shortWritesAdvanceOffsetAndWriteEveryByteOnce() {
        val payload = "abcdefghij".toByteArray()
        val target = ByteArray(payload.size)
        val buffer = ByteBuffer.wrap(payload)
        val positions = mutableListOf<Long>()

        writeBufferFully(buffer, startOffset = 3L) { source, position ->
            positions += position
            val count = minOf(2, source.remaining())
            source.get(target, (position - 3L).toInt(), count)
            count
        }

        assertArrayEquals(payload, target)
        assertEquals(listOf(3L, 5L, 7L, 9L, 11L), positions)
    }

    @Test
    fun zeroByteWriteFailsInsteadOfLoopingForever() {
        val buffer = ByteBuffer.wrap("abc".toByteArray())

        assertThrows(IOException::class.java) {
            writeBufferFully(buffer, startOffset = 0L) { _, _ -> 0 }
        }
    }
}