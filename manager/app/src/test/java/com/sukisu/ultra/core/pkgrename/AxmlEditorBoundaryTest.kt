package com.sukisu.ultra.core.pkgrename

import org.junit.Assert.assertThrows
import org.junit.Test

/**
 * AxmlEditor 边界检查单测：损坏/越界的字符串池不能触发 ArrayIndexOutOfBounds 崩溃，
 * 必须抛带偏移信息的受控异常 [AxmlException]。
 */
class AxmlEditorBoundaryTest {

    private fun u16(v: Int): ByteArray =
        byteArrayOf(v.toByte(), (v shr 8).toByte())

    private fun u32(v: Int): ByteArray =
        byteArrayOf(v.toByte(), (v shr 8).toByte(), (v shr 16).toByte(), (v shr 24).toByte())

    /** 文件头声明的总长度超过实际数据：rewriteStrings 应受控抛异常而不是越界读。 */
    @Test
    fun rewriteStrings_fileSizeExceedingData_throwsControlledException() {
        val data = u16(3) + u16(8) + u32(16) // 仅 8 字节，fileSize 却写 16
        val ex = assertThrows(AxmlException::class.java) {
            AxmlEditor.rewriteStrings(data) { it }
        }
        assert(ex.message?.contains("fileSize") == true)
    }

    /** 块长度超出文件范围：禁止 copyOfRange/偏移越界。 */
    @Test
    fun rewriteStrings_chunkOverflow_throwsControlledException() {
        val data = u16(3) + u16(8) + u32(24) + u16(1) + u32(30) + ByteArray(10)
        val ex = assertThrows(AxmlException::class.java) {
            AxmlEditor.rewriteStrings(data) { it }
        }
        assert(ex.message?.contains("@ 8") == true)
    }

    /** 块长度为 0：损坏清单，受控抛异常。 */
    @Test
    fun rewriteStrings_zeroChunkSize_throwsControlledException() {
        val data = u16(3) + u16(8) + u32(24) + u16(1) + u32(0) + ByteArray(10)
        assertThrows(AxmlException::class.java) {
            AxmlEditor.rewriteStrings(data) { it }
        }
    }

    /** listStrings 对同样的越界数据也必须抛 AxmlException，而不是数组下标崩溃。 */
    @Test
    fun listStrings_chunkOverflow_throwsControlledException() {
        val data = u16(3) + u16(8) + u32(24) + u16(1) + u32(30) + ByteArray(10)
        assertThrows(AxmlException::class.java) {
            AxmlEditor.listStrings(data)
        }
    }

    /** 过短数据：两个入口都应受控抛异常。 */
    @Test
    fun listStrings_tooShort_throwsControlledException() {
        assertThrows(AxmlException::class.java) {
            AxmlEditor.listStrings(ByteArray(4))
        }
    }
}
