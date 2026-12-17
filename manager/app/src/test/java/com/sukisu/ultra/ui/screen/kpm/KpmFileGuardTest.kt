package com.sukisu.ultra.ui.screen.kpm

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.file.Files

/**
 * KPM 选档前的文件护栏：ELF 头部识别 + 带体积上限的流式拷贝。
 *
 * 这里只跑纯 JVM 能做的部分（临时文件 + 字节流）；真正打开 contentResolver / 走 root 安装的
 * 链路留给真机验证。
 */
class KpmFileGuardTest {

    private fun tempFile(): File = Files.createTempFile("kpm-test", ".kpm").toFile()

    /** 拼一份最小 ELF64 小端头（64 字节），后面再补一段正文，保证长度够整份头。 */
    private fun elf64LeHeader(payload: ByteArray = ByteArray(64)): ByteArray {
        val header = ByteArray(64)
        header[0] = 0x7f
        header[1] = 0x45 // 'E'
        header[2] = 0x4c // 'L'
        header[3] = 0x46 // 'F'
        header[4] = 2 // EI_CLASS = ELF64
        header[5] = 1 // EI_DATA = little-endian
        return header + payload + ByteArray(40)
    }

    @Test
    fun `a valid ELF64 LE file is accepted`() {
        val file = tempFile()
        file.writeBytes(elf64LeHeader())
        assertTrue(isElfFile(file))
        assertTrue(isValidKpmFile(file))
        file.delete()
    }

    @Test
    fun `a plain text file without ELF magic is rejected`() {
        val file = tempFile()
        // 写够整份 ELF 头长度，让失配只来自魔数，而不是过短。
        file.writeText("not an elf, just a plain text config line padded well past the header")
        assertFalse(isElfFile(file))
        file.delete()
    }

    @Test
    fun `a file shorter than the ELF header is rejected`() {
        val file = tempFile()
        file.writeBytes(byteArrayOf(0x7f, 0x45, 0x4c, 0x46, 2, 1))
        assertFalse(isElfFile(file))
        file.delete()
    }

    @Test
    fun `an invalid EI_CLASS byte is rejected`() {
        val file = tempFile()
        val header = elf64LeHeader()
        header[4] = 7 // 既不是 32 位也不是 64 位
        file.writeBytes(header)
        assertFalse(isElfFile(file))
        file.delete()
    }

    @Test
    fun `copy within the capped limit succeeds and keeps content`() {
        val target = tempFile()
        val payload = ByteArray(50) { it.toByte() }
        val ok = copyCapped(ByteArrayInputStream(payload), target, 100)
        assertTrue(ok)
        assertTrue(target.exists())
        assertTrue(target.length() == 50L)
        fileEquals(target, payload)
        target.delete()
    }

    @Test
    fun `copy exceeding the capped limit fails and removes the staged target`() {
        val target = tempFile()
        val payload = ByteArray(200) { it.toByte() }
        val ok = copyCapped(ByteArrayInputStream(payload), target, 100)
        assertFalse(ok)
        assertFalse(target.exists())
    }

    private fun fileEquals(file: File, expected: ByteArray) {
        assertTrue(file.readBytes().contentEquals(expected))
    }
}
