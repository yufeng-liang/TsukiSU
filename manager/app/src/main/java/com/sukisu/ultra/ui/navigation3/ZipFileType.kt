package com.sukisu.ultra.ui.navigation3

import android.content.Context
import android.net.Uri
import java.io.InputStream
import java.util.zip.ZipInputStream

enum class ZipType {
    MODULE,
    ANYKERNEL3,
    UNKNOWN,
}

internal fun detectFromZipStream(zipStream: ZipInputStream): ZipType {
    var hasAnyKernelScript = false
    var hasUpdateBinary = false
    var hasModuleEntry = false
    var entry = zipStream.nextEntry
    while (entry != null) {
        // AnyKernel3 must be installable from the ZIP root, not a nested source archive.
        val name = entry.name
        if (!entry.isDirectory) {
            hasAnyKernelScript = hasAnyKernelScript || name == "anykernel.sh"
            hasUpdateBinary = hasUpdateBinary || name == "META-INF/com/google/android/update-binary"
            val lowerName = name.lowercase()
            hasModuleEntry = hasModuleEntry || lowerName == "module.prop" ||
                lowerName.endsWith("/module.prop") || lowerName == "install.sh" ||
                lowerName.endsWith("/install.sh") || lowerName == "action.sh" ||
                lowerName.endsWith("/action.sh") || lowerName.endsWith(".patch") ||
                lowerName == "sepolicy.rule" || lowerName.endsWith("/sepolicy.rule")
        }
        zipStream.closeEntry()
        entry = zipStream.nextEntry
    }
    // Inspect the whole archive: a kernel may contain patches or install scripts too.
    return when {
        hasAnyKernelScript && hasUpdateBinary -> ZipType.ANYKERNEL3
        hasModuleEntry -> ZipType.MODULE
        else -> ZipType.UNKNOWN
    }
}

/**
 * 可从任意 [InputStream] 复用的薄封装：内部包成 [ZipInputStream] 后走 [detectFromZipStream]。
 * 读取失败或流不可用时按无法识别（[ZipType.UNKNOWN]）处理，避免异常抛到调用方。
 */
internal fun detectZipType(input: InputStream): ZipType = runCatching {
    ZipInputStream(input).use { detectFromZipStream(it) }
}.getOrDefault(ZipType.UNKNOWN)

/**
 * 从内容 [Uri] 复用的薄封装：打开 ContentResolver 输入流后委托给 [detectZipType]。
 * 流打不开时返回 [ZipType.UNKNOWN]。
 */
internal fun detectZipType(context: Context, uri: Uri): ZipType {
    val stream = runCatching { context.contentResolver.openInputStream(uri) }.getOrNull()
        ?: return ZipType.UNKNOWN
    return stream.use { detectZipType(it) }
}
