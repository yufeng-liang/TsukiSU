@file:Suppress("RETURN_VALUE_NOT_USED", "RETURN_VALUE_NOT_USED_COERCION")

package com.sukisu.ultra.ui.util

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.util.concurrent.ConcurrentHashMap

internal class DownloadDestination private constructor(
    val uri: Uri,
    val displayName: String,
    private val openOutput: () -> OutputStream,
    private val publishOutput: () -> Unit,
    private val cleanupOutput: () -> Unit,
) {
    fun openOutputStream(): OutputStream = openOutput()
    fun publish() = publishOutput()
    fun delete() {
        cleanupOutput()
        LegacyDownloadFiles.forget(uri)
    }

    companion object {
        /**
         * [requiredBytes] 是本次落盘至少需要的字节数（已知 Content-Length 时由服务层按
         * 1.2 倍余量算出；未知时传一个下限）。落盘前先用 StatFs 预检，空间不足直接失败，
         * 不把 IOException 留到写盘中途。
         */
        fun create(context: Context, displayName: String, mimeType: String?, requiredBytes: Long = 0L): DownloadDestination {
            val safeName = sanitizeDownloadDisplayName(displayName)
            ensureFreeSpace(context, requiredBytes)
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                createMediaStoreDestination(context, safeName, mimeType)
            } else {
                createCacheDestination(context, safeName)
            }
        }

        @RequiresApi(Build.VERSION_CODES.Q)
        private fun createMediaStoreDestination(
            context: Context,
            displayName: String,
            mimeType: String?,
        ): DownloadDestination {
            // MediaStore 落盘前先查同名：已有用户文件时自动加 (1)/(2) 后缀，避免静默覆盖。
            val uniqueName = uniqueMediaStoreName(context, displayName)
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, uniqueName)
                put(MediaStore.Downloads.MIME_TYPE, mimeType ?: "application/octet-stream")
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = context.contentResolver.insert(
                MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
                values,
            ) ?: throw IOException("Failed to create download")
            return DownloadDestination(
                uri = uri,
                displayName = uri.getFileName(context) ?: displayName,
                openOutput = {
                    context.contentResolver.openOutputStream(uri)
                        ?: throw IOException("Failed to open download")
                },
                publishOutput = {
                    val published = ContentValues().apply {
                        put(MediaStore.Downloads.IS_PENDING, 0)
                    }
                    if (context.contentResolver.update(uri, published, null, null) != 1) {
                        throw IOException("Failed to publish download")
                    }
                },
                cleanupOutput = {
                    runCatching { context.contentResolver.delete(uri, null, null) }
                },
            )
        }

        private fun createCacheDestination(context: Context, displayName: String): DownloadDestination {
            val directory = File(context.cacheDir, "downloads").apply { mkdirs() }
            val file = createUniqueFile(directory, displayName)
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file,
            )
            LegacyDownloadFiles.remember(uri, file)
            return DownloadDestination(
                uri = uri,
                displayName = file.name,
                openOutput = { file.outputStream() },
                publishOutput = {},
                cleanupOutput = { file.delete() },
            )
        }

        private fun createUniqueFile(directory: File, displayName: String): File {
            val dot = displayName.lastIndexOf('.')
            val stem = if (dot > 0) displayName.substring(0, dot) else displayName
            val extension = if (dot > 0) displayName.substring(dot) else ""
            var file = File(directory, displayName)
            var index = 1
            while (!file.createNewFile()) {
                file = File(directory, "$stem (${index++})$extension")
            }
            return file
        }

        @RequiresApi(Build.VERSION_CODES.Q)
        private fun uniqueMediaStoreName(context: Context, desired: String): String {
            val existing = runCatching {
                val uri = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                context.contentResolver.query(
                    uri,
                    arrayOf(MediaStore.Downloads.DISPLAY_NAME),
                    null, null, null,
                )?.use { cursor ->
                    val idx = cursor.getColumnIndex(MediaStore.Downloads.DISPLAY_NAME)
                    buildSet {
                        while (cursor.moveToNext()) {
                            cursor.getString(idx)?.let(::add)
                        }
                    }
                }
            }.getOrNull() ?: emptySet()
            if (desired !in existing) return desired
            val dot = desired.lastIndexOf('.')
            val stem = if (dot > 0) desired.substring(0, dot) else desired
            val extension = if (dot > 0) desired.substring(dot) else ""
            var index = 1
            var candidate = desired
            while (candidate in existing) {
                candidate = "$stem (${index++})$extension"
            }
            return candidate
        }

        /**
         * 落盘前检查可用空间：外部公共下载目录（Q+）与私有缓存目录（Pre-Q）都看一遍，
         * 任一文件系统剩余空间不足 [requiredBytes] 就抛 IOException。
         */
        private fun ensureFreeSpace(context: Context, requiredBytes: Long) {
            if (requiredBytes <= 0L) return
            val roots = listOfNotNull(
                context.cacheDir,
                runCatching { Environment.getExternalStorageDirectory() }.getOrNull(),
            )
            for (root in roots) {
                val stat = StatFs(root.absolutePath)
                val free = stat.blockSizeLong * stat.availableBlocksLong
                if (free < requiredBytes) {
                    throw IOException("Not enough free space for ${requiredBytes} bytes on ${root.absolutePath}")
                }
            }
        }
    }
}

/**
 * 公共下载目录（MediaStore Downloads / 旧版缓存目录）里落盘时使用的显示名清洗规则。
 *
 * 抽成顶层函数供下载复用逻辑按同一口径匹配历史文件名（例如 `foo.zip` 与 `foo (1).zip`）。
 */
internal fun sanitizeDownloadDisplayName(raw: String): String {
    val base = raw.substringAfterLast('/').substringAfterLast('\\')
        // 控制字符与 Windows 非法文件名字符 `: * ? " < > |` 替换成下划线。
        .replace(Regex("[\\x00-\\x1F:*?\"<>|]"), "_")
        .trim()
        .trim('.')
        .trim()
    return base.ifBlank { "download.bin" }
}

internal object LegacyDownloadFiles {
    private val files = ConcurrentHashMap<String, File>()

    fun remember(uri: Uri, file: File) {
        files[uri.toString()] = file
    }

    fun forget(uri: Uri) {
        files.remove(uri.toString())
    }

    fun delete(uri: Uri): Boolean {
        val file = files.remove(uri.toString()) ?: return false
        return runCatching { file.delete() }.getOrDefault(false)
    }
}
