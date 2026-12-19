package com.sukisu.ultra.ui.navigation3

import android.content.Context
import android.net.Uri
import com.sukisu.ultra.ui.util.module.ZipEntries
import com.sukisu.ultra.ui.util.module.ZipUri
import java.io.File

enum class ZipType {
    MODULE,
    ANYKERNEL3,
    UNKNOWN,
}

/**
 * 按条目名判定 zip 类型。
 *
 * 只看名字、不读任何条目内容：LSPosed 的模块包用 XZ（method 95）压缩，凡是要解压数据才能
 * 遍历下去的流式解析（如 `ZipInputStream.nextEntry` 跳过当前条目）都会中途抛异常，
 * 从而把合法模块包误判成 [ZipType.UNKNOWN]。
 */
internal fun detectFromEntryNames(names: Sequence<String>): ZipType {
    var hasAnyKernelScript = false
    var hasUpdateBinary = false
    var hasModuleEntry = false
    for (rawName in names) {
        // 目录条目不算；zip 里目录名以 '/' 结尾。
        if (rawName.endsWith("/")) continue
        val name = rawName
        hasAnyKernelScript = hasAnyKernelScript || name == "anykernel.sh"
        hasUpdateBinary = hasUpdateBinary || name == "META-INF/com/google/android/update-binary"
        val lowerName = name.lowercase()
        hasModuleEntry = hasModuleEntry || lowerName == "module.prop" ||
            lowerName.endsWith("/module.prop") || lowerName == "install.sh" ||
            lowerName.endsWith("/install.sh") || lowerName == "action.sh" ||
            lowerName.endsWith("/action.sh") || lowerName.endsWith(".patch") ||
            lowerName == "sepolicy.rule" || lowerName.endsWith("/sepolicy.rule")
    }
    // Inspect the whole archive: a kernel may contain patches or install scripts too.
    return when {
        hasAnyKernelScript && hasUpdateBinary -> ZipType.ANYKERNEL3
        hasModuleEntry -> ZipType.MODULE
        else -> ZipType.UNKNOWN
    }
}

/**
 * 文件版判定：只解析 zip 中央目录列条目名，兼容 STORED / DEFLATED / XZ 等任意压缩方法。
 * 读不了或不是 zip 时按无法识别（[ZipType.UNKNOWN]）处理。
 */
internal fun detectZipType(file: File): ZipType {
    val names = ZipEntries.entryNames(file) ?: return ZipType.UNKNOWN
    return detectFromEntryNames(names.asSequence())
}

/**
 * 从内容 [Uri] 判定 zip 类型。
 *
 * 内容流不可随机访问，而 XZ 条目的长度只记在中央目录（zip 末尾），流式解析无法跳过它；
 * 因此这里把内容复制到缓存临时文件后走 [detectZipType] 的文件版，用完即删。
 * 调用方应放在 IO 线程上执行。
 */
internal fun detectZipType(context: Context, uri: Uri): ZipType =
    ZipUri.withLocalFile(context, uri) { file -> detectZipType(file) } ?: ZipType.UNKNOWN