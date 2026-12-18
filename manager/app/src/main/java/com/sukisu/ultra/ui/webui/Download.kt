package com.sukisu.ultra.ui.webui

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

private const val DEFAULT_WEBUI_DOWNLOAD_NAME = "download.bin"

/**
 * WebUI 单次下载允许写入的字节上限。
 *
 * 与外部 Intent 拷缓存（ZipFileIntentHandler.copyUriToCache）同一道兜底：模块 WebUI 触发的
 * blob / base64 下载理论上可以持续喂数据，没有总闸会把私有缓存写满。512 MB 与
 * DownloadService 的默认上限一致，覆盖模块包/主题包的正常体积，同时挡住异常大的流。
 */
internal const val WEBUI_DOWNLOAD_MAX_BYTES = 512L * 1024 * 1024

/** 超出 [WEBUI_DOWNLOAD_MAX_BYTES] 时抛出，调用方据此删除半截副本并回报失败。 */
class DownloadTooLargeException(val limitBytes: Long) : IOException(
    "Download exceeds ${limitBytes} byte limit",
)

internal fun resolveWebUIDownloadFile(downloadsDir: File, requestedFileName: String?): File {
    val fileName = sanitizeWebUIDownloadFileName(requestedFileName)
    return File(downloadsDir, fileName)
}

/**
 * 清洗 WebUI 下载文件名：
 * - 剥掉路径分隔符前后的目录段，防路径穿越；
 * - 剔除文件系统非法字符 `" : * ? < > |` 与 ASCII 控制字符（含 `\r`、`\n`，避免打断
 *   Content-Disposition 响应头）；
 * - 去掉首尾空格与点号（文件名首尾点在部分文件系统上会被隐藏/判空）；
 * - 扩展名尽量保留；清洗后为空（或仅剩 `.`/`..`）时回退默认名。
 */
internal fun sanitizeWebUIDownloadFileName(requestedFileName: String?): String {
    val trimmed = requestedFileName?.trim().orEmpty()
    if (trimmed.isEmpty()) return DEFAULT_WEBUI_DOWNLOAD_NAME

    val candidate = trimmed
        .substringAfterLast('/')
        .substringAfterLast('\\')
        .replace(Regex("[\\x00-\\x1F:*?\"<>|]"), "_")
        .trim()
        .trim('.')
        .trim()

    if (candidate.isEmpty() || candidate == "." || candidate == "..") {
        return DEFAULT_WEBUI_DOWNLOAD_NAME
    }

    return candidate
}

internal fun writeWebUIDownload(
    target: File,
    source: InputStream,
    outputStreamFactory: (File) -> OutputStream = ::FileOutputStream,
    onBytesWritten: (Long) -> Unit = {},
): Long {
    target.parentFile?.mkdirs()
    return outputStreamFactory(target).use { output ->
        writeWebUIDownload(source, output, onBytesWritten)
    }
}

internal fun writeWebUIDownload(
    source: InputStream,
    output: OutputStream,
    onBytesWritten: (Long) -> Unit = {},
): Long {
    output.buffered(64 * 1024).use { bufferedOutput ->
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val read = source.read(buffer)
            if (read == -1) {
                break
            }
            total += read
            if (total > WEBUI_DOWNLOAD_MAX_BYTES) {
                throw DownloadTooLargeException(WEBUI_DOWNLOAD_MAX_BYTES)
            }
            bufferedOutput.write(buffer, 0, read)
            onBytesWritten(total)
        }
        bufferedOutput.flush()
        return total
    }
}
