package com.sukisu.ultra.data.backup

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.GZIPInputStream
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

object BackupLimits {
    /**
     * index.json / `*.meta.json` 这类小文本的读取上限。
     *
     * 索引是"读全量 → 改 → 整体回写"的，边车 meta 只有几百字节；正常情况下它们都远小于这个数。
     * 上限的意义在于：索引文件被换成了一个大文件（误操作、同步客户端塞进来一个大文件、远端被写坏）
     * 时直接报"索引读不出来"，而不是先把几十上百 MB 读进内存再 OOM——OOM 会连"拒绝回写"这一步
     * 都做不到，那才是真正的丢索引。
     */
    const val MAX_TEXT_BYTES: Long = 8L * 1024 * 1024

    /** SAF 手动导入上限：兼顾大型模块与分区镜像，同时限制缓存占用和 hash/拷贝时长。 */
    const val MAX_IMPORT_BYTES: Long = 2L * 1024 * 1024 * 1024

    /**
     * 一份「小 JSON」归档正文的上限（解压后）：管理器设置、AI 设置、仓库源。
     *
     * 索引有 [MAX_TEXT_BYTES] 护着，正文以前没有：备份目录在共享存储上，别的应用能往里放文件，
     * 放一个几百 MB 的 JSON 就能让恢复/巡检整份读进内存时 OOM。这三类内容都是几十 KB 到几百 KB
     * 的量级，32 MiB 是极宽松的上限。
     *
     * 聊天记录**不用**这个值，见 [MAX_CHAT_TEXT_BYTES]。
     */
    const val MAX_ENTRY_TEXT_BYTES: Long = 32L * 1024 * 1024

    /**
     * AI 聊天记录正文的上限（解压后）。
     *
     * 聊天记录是唯一可能很大的正文：会话上限 1000 条，每条含若干轮的正文、思考过程、工具参数，
     * 长上下文的单条会话就能到几百 KB。按「1000 条 × 长会话」留余量取 128 MiB：低于它，
     * 用户自己刚备份的归档会恢复不回来（而且报的还是看不懂的错）；高于它，读进内存前就会
     * 被拒绝，不至于 OOM。gzip 只压**盘上**体积，压不到这个上限——它量的是解压后的字节。
     */
    const val MAX_CHAT_TEXT_BYTES: Long = 128L * 1024 * 1024
}

/** 归档名的 gzip 后缀。判断一律忽略大小写：共享目录里被改成 `.GZ` 不算另一份文件。 */
private const val GZIP_SUFFIX = ".gz"

/**
 * 读一份归档的正文：`.gz`（忽略大小写）先解压，解压后超过 [limit] 立即报错。
 *
 * 三种失败各有各的原因，别混成一句：
 * - 超过 [limit] → [BackupReason.EntryTooLarge]（不是归档坏了，是这份内容太大）；
 * - gzip 头/流坏了、被截断 → [BackupReason.EntryCorrupt]（文件传坏了）；
 * - 解码不出文本 → [BackupReason.EntryCorrupt]。
 *
 * 传进来的流由本函数负责关闭（调用方通常还会再 `use` 一次，重复关闭无害）。
 */
internal fun InputStream.readEntryText(
    fileName: String,
    limit: Long = BackupLimits.MAX_ENTRY_TEXT_BYTES,
): String {
    val stream = if (fileName.endsWith(GZIP_SUFFIX, ignoreCase = true)) {
        try {
            GZIPInputStream(this)
        } catch (error: IOException) {
            throw BackupReasonException(BackupReason.EntryCorrupt(fileName, externalTextOrNull(error)))
        }
    } else {
        this
    }
    return stream.use { it.readEntryBounded(limit, fileName) }
}

/** 带上限地读完一份正文；超限立刻抛，不把多余字节读进内存。 */
private fun InputStream.readEntryBounded(limit: Long, fileName: String): String {
    val out = ByteArrayOutputStream()
    val chunk = ByteArray(64 * 1024)
    while (true) {
        val read = try {
            read(chunk)
        } catch (error: IOException) {
            // 解压途中的 EOF/ZipException 都在这里：流被截断或压缩数据本身坏了。
            throw BackupReasonException(BackupReason.EntryCorrupt(fileName, externalTextOrNull(error)))
        }
        if (read < 0) break
        out.write(chunk, 0, read)
        if (out.size().toLong() > limit) {
            throw BackupReasonException(BackupReason.EntryTooLarge(fileName, limit))
        }
    }
    return out.toByteArray().decodeToString()
}

/** 将用户选择的归档流限制在 [limit] 内；不把超出的字节写入 staging。 */
internal suspend fun InputStream.copyBoundedTo(output: OutputStream, limit: Long, path: String): Long {
    require(limit >= 0L) { "limit must be non-negative" }
    val chunk = ByteArray(64 * 1024)
    var copied = 0L
    while (true) {
        currentCoroutineContext().ensureActive()
        val read = read(chunk)
        if (read < 0) break
        if (copied > limit - read) {
            throw BackupReasonException(BackupReason.ImportTooLarge(path, limit))
        }
        output.write(chunk, 0, read)
        copied += read
    }
    return copied
}

/**
 * 读一份小文本，超过 [limit] 就抛 [BackupReasonException]。
 *
 * 原因用 [BackupReason.IndexUnreadable]：文件在、但内容不可能是我们要的清单，与"读不到"
 * （[BackupReason.ReadFailed]）分开——引擎据此拒绝把索引整体写回去。超限时立即抛，
 * 不会把超出的内容读进内存。
 *
 * 为什么是同步签名、也没有协程取消检查：它只跑在 OkHttp 响应体这类阻塞流上（见
 * [WebDavBackupStorage.readText]），调用方本身已经处在 suspend + runCatchingCancellable
 * 里；把签名改成 suspend 才能调 ensureActive，却要把整个文件拖进协程依赖。取而代之的兜底是
 * [limit] 上限（8 MiB）：最坏也只有 128 次 64 KiB 的 read，阻塞时间有界，取消等下一次
 * 真正的挂起点也不迟。
 */
internal fun InputStream.readBoundedText(limit: Long, path: String): String {
    val out = ByteArrayOutputStream()
    val chunk = ByteArray(64 * 1024)
    while (true) {
        val read = read(chunk)
        if (read < 0) break
        out.write(chunk, 0, read)
        if (out.size() > limit) {
            throw BackupReasonException(
                BackupReason.IndexUnreadable("$path is larger than ${limit / 1024 / 1024} MiB"),
            )
        }
    }
    return out.toByteArray().decodeToString()
}
