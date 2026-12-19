package com.sukisu.ultra.ui.util.module

import java.io.File
import java.io.RandomAccessFile

/**
 * 安装前的 zip 条目安全检查（App 侧第二道防线；实际解压仍由 ksud 执行）。
 *
 * 纯函数 + 单测覆盖：这里拒绝会造成路径穿越 / 越界写的条目，
 * 包括绝对路径、盘符、`..` 段、NUL 字节，以及 Unix 符号链接条目。
 * 硬链接不会被 zip 的 external attributes 编码，无法在读取阶段识别，解压侧仍需兜底。
 */
object ZipSafety {

    private val WINDOWS_DRIVE = Regex("^[A-Za-z]:[\\\\/]")

    /** Unix 文件类型位（externalAttributes 高 16 位）里的符号链接。 */
    private const val S_IFLNK = 0xA000

    /**
     * 单条条目检查；返回 null 表示安全，否则给出可展示的原因。
     *
     * @param unixMode 从 externalAttributes 解出的 Unix mode（高 16 位）；读不到传 null。
     */
    fun unsafeEntryReason(name: String?, unixMode: Int?): String? {
        val entry = name ?: return "empty entry name"
        if (entry.isEmpty()) return "empty entry name"
        if (entry.indexOf('\u0000') >= 0) return "NUL byte in entry name"
        if (entry.startsWith('/') || entry.startsWith('\\')) return "absolute entry path: $entry"
        if (WINDOWS_DRIVE.containsMatchIn(entry)) return "Windows drive entry: $entry"
        for (segment in entry.split('/', '\\')) {
            if (segment == "..") return "parent-directory segment in entry: $entry"
        }
        if (unixMode != null && (unixMode and 0xF000) == S_IFLNK) {
            return "symlink entry: $entry"
        }
        return null
    }

    /** 遍历整个 zip，返回第一个不安全条目的原因；全部安全返回 null。读不了包也返回原因。 */
    fun firstUnsafeEntryReason(zipFile: File): String? = runCatching {
        val modes = unixModesByName(zipFile)
        // 条目名走 ZipEntries（Commons Compress 中央目录解析）：java.util.zip.ZipFile 遇到
        // XZ（method 95）条目会在打开阶段报 invalid CEN header，把正常包误报成「读不了」。
        val names = ZipEntries.entryNames(zipFile) ?: return@runCatching "unreadable zip"
        for (name in names) {
            val unixMode = modes[name]
            val reason = unsafeEntryReason(name, unixMode)
            if (reason != null) return@runCatching reason
        }
        null
    }.getOrElse { it.message ?: "unreadable zip" }

    /**
     * java.util.zip.ZipEntry 不暴露 external attributes，这里按中央目录记录自行读取
     * Unix mode（高 16 位）。解析失败或 Zip64 时返回空表，调用方按「读不到」处理。
     */
    private fun unixModesByName(file: File): Map<String, Int> {
        return runCatching {
            RandomAccessFile(file, "r").use { raf ->
                val length = raf.length()
                if (length < 22L) return@use emptyMap()
                val tailLength = minOf(length, 65557L).toInt()
                val tail = ByteArray(tailLength)
                raf.seek(length - tailLength)
                raf.readFully(tail)
                var eocd = -1
                for (i in tailLength - 22 downTo 0) {
                    if (le32(tail, i) == 0x06054b50L) {
                        eocd = i
                        break
                    }
                }
                if (eocd < 0) return@use emptyMap()
                val cdSize = le32(tail, eocd + 12)
                val cdOffset = le32(tail, eocd + 16)
                if (cdSize <= 0L || cdSize > Int.MAX_VALUE || cdOffset < 0L || cdOffset + cdSize > length) {
                    return@use emptyMap()
                }
                val cd = ByteArray(cdSize.toInt())
                raf.seek(cdOffset)
                raf.readFully(cd)
                val result = HashMap<String, Int>()
                var p = 0
                while (p + 46 <= cd.size) {
                    if (le32(cd, p) != 0x02014b50L) break
                    val nameLen = le16(cd, p + 28)
                    val extraLen = le16(cd, p + 30)
                    val commentLen = le16(cd, p + 32)
                    val next = p + 46 + nameLen + extraLen + commentLen
                    if (next > cd.size) break
                    val externalAttrs = le32(cd, p + 38)
                    val name = String(cd, p + 46, nameLen, Charsets.UTF_8)
                    result[name] = (externalAttrs ushr 16).toInt()
                    p = next
                }
                result
            }
        }.getOrDefault(emptyMap())
    }

    private fun le16(bytes: ByteArray, offset: Int): Int =
        (bytes[offset].toInt() and 0xFF) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 8)

    private fun le32(bytes: ByteArray, offset: Int): Long =
        (bytes[offset].toLong() and 0xFF) or
            ((bytes[offset + 1].toLong() and 0xFF) shl 8) or
            ((bytes[offset + 2].toLong() and 0xFF) shl 16) or
            ((bytes[offset + 3].toLong() and 0xFF) shl 24)
}
