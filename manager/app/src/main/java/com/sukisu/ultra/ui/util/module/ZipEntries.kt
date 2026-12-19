package com.sukisu.ultra.ui.util.module

import org.apache.commons.compress.archivers.zip.ZipArchiveEntry
import org.apache.commons.compress.archivers.zip.ZipFile as CommonsZipFile
import org.tukaani.xz.XZInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream

/**
 * 读取模块 zip 的统一入口，兼容 JDK / Android 自带 `java.util.zip` 不支持的压缩方法。
 *
 * 为什么需要它：LSPosed 2.x 的模块包（以及 Magisk 的某些模板）把脚本、二进制等条目用
 * XZ（zip compression method 95）压缩。`java.util.zip` 只有 STORED(0) / DEFLATED(8)：
 * - `java.util.zip.ZipFile` 在部分 JDK 上打开中央目录就会抛 `invalid CEN header`
 *   （Android 上则是在 `getInputStream` 时抛 `invalid entry compression method`）；
 * - `ZipInputStream.nextEntry` 跳过 XZ 条目时直接抛 `invalid compression method`，连后面
 *   的条目名都看不到。
 * 于是「包结构预检」「读 module.prop」「查符号链接」都会把正常模块包误判成无效包。
 *
 * 内核侧的 ksud 用 Rust `zip` crate 的 `xz` feature 解压，本来就能装 LSPosed；缺的只是
 * App 侧读元数据的能力。这里改用 Apache Commons Compress 的 `ZipFile` 解析中央目录
 * （不校验压缩方法，能列出 XZ 条目），读取内容时按方法分派：STORED/DEFLATED 交给它自带的
 * 流，XZ 走 `getRawInputStream` + `XZInputStream`。
 */
object ZipEntries {

    private const val METHOD_STORED = 0
    private const val METHOD_DEFLATED = 8
    private const val METHOD_XZ = 95

    /**
     * 列出 zip 内全部条目名（含目录条目，目录名以 `/` 结尾）。
     *
     * 只看中央目录，不解压任何数据，所以 XZ 条目也不会让它失败。
     * 文件不存在、不是 zip 或中央目录损坏时返回 null。
     */
    fun entryNames(zipFile: File): List<String>? = runCatching {
        open(zipFile)?.use { zip ->
            zip.entries.asSequence().map { it.name }.toList()
        }
    }.getOrNull()

    /**
     * 读取单个条目的完整内容，最多 [maxBytes] 字节。
     *
     * 条目不存在、是目录、声明的解压后大小超过上限、压缩方法不认识、或解压后实际超过上限，
     * 一律返回 null（不抛异常）；调用方按「读不出来」处理。
     */
    fun readEntry(zipFile: File, entryName: String, maxBytes: Int): ByteArray? = runCatching {
        open(zipFile)?.use { zip ->
            val entry = zip.getEntry(entryName) ?: return@use null
            if (entry.isDirectory) return@use null
            // 先看中央目录声明的大小：解压炸弹常把大小写小，但 header 里已经写大的可以直接拒。
            if (entry.size > maxBytes) return@use null
            openEntryStream(zip, entry)?.use { input ->
                val bytes = readAtMost(input, maxBytes + 1)
                if (bytes.size > maxBytes) null else bytes
            }
        }
    }.getOrNull()

    /** 按压缩方法打开条目流；不认识的压缩方法返回 null，由调用方当读不出来。 */
    fun openEntryStream(zip: CommonsZipFile, entry: ZipArchiveEntry): InputStream? =
        when (entry.method) {
            METHOD_STORED, METHOD_DEFLATED -> zip.getInputStream(entry)
            METHOD_XZ -> zip.getRawInputStream(entry)?.let { raw -> XZInputStream(raw) }
            else -> null
        }

    /** 打开一个只读的 Commons Compress ZipFile；失败返回 null。 */
    fun open(zipFile: File): CommonsZipFile? = runCatching {
        CommonsZipFile.builder().setFile(zipFile).get()
    }.getOrNull()

    /** 最多读 [limit] 字节；流还没结束时返回值一定等于 [limit]。 */
    private fun readAtMost(input: InputStream, limit: Int): ByteArray {
        val buffer = ByteArrayOutputStream(minOf(limit, 8 * 1024))
        val chunk = ByteArray(8 * 1024)
        var remaining = limit
        while (remaining > 0) {
            val read = input.read(chunk, 0, minOf(chunk.size, remaining))
            if (read <= 0) break
            buffer.write(chunk, 0, read)
            remaining -= read
        }
        return buffer.toByteArray()
    }
}