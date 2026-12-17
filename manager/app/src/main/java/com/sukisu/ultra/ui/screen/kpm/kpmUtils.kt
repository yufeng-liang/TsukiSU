package com.sukisu.ultra.ui.screen.kpm

import android.util.Log
import com.sukisu.ultra.ui.screen.susfs.util.SuSFSConfig
import com.sukisu.ultra.ui.util.getRootShell
import com.topjohnwu.superuser.Shell
import java.io.File
import java.io.InputStream

fun isSafeKpmModuleId(name: String): Boolean = name.isNotBlank() &&
    name != "." && name != ".." && name.none { it == '/' || it == '\\' || it.isISOControl() }

fun extractModuleName(file: File): String? = extractModuleName(file) { getRootShell().newJob() }

internal fun extractModuleName(file: File, newJob: () -> Shell.Job): String? = try {
    val result = newJob()
        .add("strings ${SuSFSConfig.shellQuote(file.absolutePath)}")
        // libsu discards stdout unless an output destination is explicitly supplied.
        .to(ArrayList(), ArrayList())
        .exec()
    if (result.isSuccess) result.out.firstOrNull { it.startsWith("name=") }
        ?.substringAfter("name=")?.trim()?.takeIf(::isSafeKpmModuleId) else null
} catch (e: Exception) {
    Log.e("Kpm", "Failed to extract module name", e)
    null
}

/**
 * KPM（内核模块 ELF）选档大小上限。
 *
 * 与 `.ko` 归档链路的单模块上限（`MAX_ARCHIVE_KO_BYTES`，32 MiB）对齐：正常内核模块体积
 * 远小于此值，选档误触的镜像 / 整包归档会在拷贝阶段被截断拒绝，不会先整份写进 cacheDir。
 */
internal const val MAX_KPM_BYTES = 32L * 1024 * 1024

/** ELF32 头最小字节数；ELF64 头为 64 字节。 */
private const val ELF32_HEADER_BYTES = 52

// ei_class（头偏移 4）：1 = 32 位，2 = 64 位；其余值不是合法 ELF。
private const val ELF_CLASS_32 = 1
private const val ELF_CLASS_64 = 2

// ei_data（头偏移 5）：1 = 小端，2 = 大端；其余值不是合法 ELF。
private const val ELF_DATA_LITTLE = 1
private const val ELF_DATA_BIG = 2

// MIME types are provider supplied; validate the file itself before invoking the loader.
fun isValidKpmFile(file: File): Boolean = isElfFile(file)

fun isElfFile(file: File): Boolean = try {
    // 至少要有一整份 ELF 头；过短的文件（空文件 / 文本碎片）不用再判头字段。
    if (file.length() < ELF32_HEADER_BYTES) return false
    file.inputStream().use { input ->
        val header = ByteArray(64)
        val read = input.read(header)
        if (read < ELF32_HEADER_BYTES) return false
        if (!header.copyOfRange(0, 4).contentEquals(byteArrayOf(0x7f, 0x45, 0x4c, 0x46))) return false
        val elfClass = header[4].toInt() and 0xff
        val elfData = header[5].toInt() and 0xff
        (elfClass == ELF_CLASS_32 || elfClass == ELF_CLASS_64) &&
            (elfData == ELF_DATA_LITTLE || elfData == ELF_DATA_BIG)
    }
} catch (e: Exception) {
    Log.e("Kpm", "Failed to check ELF file", e)
    false
}

/**
 * 流式拷贝到 [target]，累计超过 [maxBytes] 时删除目标文件并返回 false。
 *
 * 不一次性 `readBytes()` 进内存，也不先整份落盘再判大小：超限在拷贝中途即中止，
 * 避免误选超大文件把 cacheDir / 内存顶爆。
 *
 * @return true 拷贝完成且未超限；false 超限（目标文件已删除）或拷贝失败。
 */
internal fun copyCapped(source: InputStream, target: File, maxBytes: Long): Boolean {
    val buffer = ByteArray(64 * 1024)
    var total = 0L
    var exceeded = false
    return try {
        target.outputStream().use { output ->
            while (true) {
                val read = source.read(buffer)
                if (read < 0) break
                total += read
                if (total > maxBytes) {
                    exceeded = true
                    break
                }
                output.write(buffer, 0, read)
            }
        }
        // 不能在输出流仍打开时删文件：Windows 上会失败并留下空壳目标。
        if (exceeded) {
            target.delete()
            false
        } else {
            true
        }
    } catch (e: Exception) {
        Log.e("Kpm", "Failed to stage KPM file", e)
        target.delete()
        false
    }
}
