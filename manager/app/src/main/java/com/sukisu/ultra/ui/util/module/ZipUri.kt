package com.sukisu.ultra.ui.util.module

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import java.io.File

/**
 * 把内容 Uri 临时落成本地文件，供只接受 [File] 的 zip 解析工具复用。
 *
 * 为什么不能直接用流式 ZipInputStream：LSPosed 等包里的条目用 XZ（method 95）压缩，
 * 流式解析跳过这种条目时会抛异常，既列不全条目名也读不到后面的内容；而 zip 的中央目录
 * 在文件末尾，必须能随机访问。调用方应放在 IO 线程上执行。
 */
object ZipUri {

    /** 拷进缓存的字节上限：正常模块包远小于此值，超限按读取失败处理，避免写满缓存。 */
    private const val MAX_COPY_BYTES = 512L * 1024 * 1024

    /**
     * 对 Uri 指向的 zip 执行 [block]：`file://` 直接传原文件（不删），其余 scheme 复制到
     * cacheDir 临时文件，结束后删除。复制失败或超过上限返回 null。
     */
    fun <T> withLocalFile(context: Context, uri: Uri, block: (File) -> T): T? {
        if (uri.scheme == ContentResolver.SCHEME_FILE) {
            val file = uri.path?.let(::File) ?: return null
            return block(file)
        }
        val temp = runCatching { File.createTempFile("zip_source_", ".zip", context.cacheDir) }.getOrNull()
            ?: return null
        return try {
            val copied = runCatching {
                val input = context.contentResolver.openInputStream(uri) ?: return@runCatching false
                input.use { source ->
                    temp.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var total = 0L
                        var withinLimit = true
                        while (true) {
                            val read = source.read(buffer)
                            if (read < 0) break
                            if (read == 0) continue
                            total += read
                            if (total > MAX_COPY_BYTES) {
                                withinLimit = false
                                break
                            }
                            output.write(buffer, 0, read)
                        }
                        withinLimit
                    }
                }
            }.getOrDefault(false)
            if (copied) block(temp) else null
        } finally {
            temp.delete()
        }
    }
}