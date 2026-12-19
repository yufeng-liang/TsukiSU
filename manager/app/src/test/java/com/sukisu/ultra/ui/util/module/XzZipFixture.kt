package com.sukisu.ultra.ui.util.module

import org.tukaani.xz.LZMA2Options
import org.tukaani.xz.XZOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.CRC32
import kotlin.io.path.createTempDirectory

/**
 * 测试用的最小 zip 构造器：能写出 XZ（method 95）与 STORED（method 0）条目。
 *
 * 标准 `ZipOutputStream` 只会写 DEFLATED/STORED，无法复现 LSPosed 这类
 * 「zip 里夹着 method 95 条目」的真实包；这里按 PKWARE 格式手写本地文件头、中央目录和 EOCD。
 */
internal object XzZipFixture {

    data class ZipItem(val name: String, val content: ByteArray, val xz: Boolean)

    fun item(name: String, content: String, xz: Boolean = true): ZipItem =
        ZipItem(name, content.toByteArray(Charsets.UTF_8), xz)

    fun zip(vararg items: ZipItem, fileName: String = "module.zip"): File {
        val bytes = buildZip(items.toList())
        val dir = createTempDirectory("xz-zip-").toFile()
        return File(dir, fileName).apply { writeBytes(bytes) }
    }

    private const val METHOD_STORED = 0
    private const val METHOD_XZ = 95
    private const val FLAG_UTF8 = 0x0800
    private const val DOS_TIME = 0
    private const val DOS_DATE = 0x0021
    private const val UNIX_REGULAR_FILE = 0x81A4

    private fun buildZip(items: List<ZipItem>): ByteArray {
        val out = ByteArrayOutputStream()
        val central = ByteArrayOutputStream()
        for (item in items) {
            val nameBytes = item.name.toByteArray(Charsets.UTF_8)
            val payload = if (item.xz) xzCompress(item.content) else item.content
            val method = if (item.xz) METHOD_XZ else METHOD_STORED
            val crc = CRC32().apply { update(item.content) }.value
            val localOffset = out.size()

            // 本地文件头，30 字节 + 名字
            out.le32(0x04034b50)
            out.le16(20)
            out.le16(FLAG_UTF8)
            out.le16(method)
            out.le16(DOS_TIME)
            out.le16(DOS_DATE)
            out.le32(crc)
            out.le32(payload.size.toLong())
            out.le32(item.content.size.toLong())
            out.le16(nameBytes.size)
            out.le16(0)
            out.write(nameBytes)
            out.write(payload)

            // 中央目录记录，46 字节 + 名字
            central.le32(0x02014b50)
            central.le16(20)
            central.le16(20)
            central.le16(FLAG_UTF8)
            central.le16(method)
            central.le16(DOS_TIME)
            central.le16(DOS_DATE)
            central.le32(crc)
            central.le32(payload.size.toLong())
            central.le32(item.content.size.toLong())
            central.le16(nameBytes.size)
            central.le16(0)
            central.le16(0)
            central.le16(0)
            central.le16(0)
            central.le32((UNIX_REGULAR_FILE shl 16).toLong())
            central.le32(localOffset.toLong())
            central.write(nameBytes)
        }
        val centralBytes = central.toByteArray()
        val centralOffset = out.size()
        out.write(centralBytes)

        // EOCD，22 字节
        out.le32(0x06054b50)
        out.le16(0)
        out.le16(0)
        out.le16(items.size)
        out.le16(items.size)
        out.le32(centralBytes.size.toLong())
        out.le32(centralOffset.toLong())
        out.le16(0)
        return out.toByteArray()
    }

    private fun xzCompress(bytes: ByteArray): ByteArray {
        val buffer = ByteArrayOutputStream()
        XZOutputStream(buffer, LZMA2Options()).use { it.write(bytes) }
        return buffer.toByteArray()
    }

    private fun ByteArrayOutputStream.le16(value: Int) {
        write(value and 0xFF)
        write((value ushr 8) and 0xFF)
    }

    private fun ByteArrayOutputStream.le32(value: Long) {
        write((value and 0xFF).toInt())
        write(((value ushr 8) and 0xFF).toInt())
        write(((value ushr 16) and 0xFF).toInt())
        write(((value ushr 24) and 0xFF).toInt())
    }
}