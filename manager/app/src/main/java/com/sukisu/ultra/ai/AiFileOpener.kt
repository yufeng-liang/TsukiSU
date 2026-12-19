package com.sukisu.ultra.ai

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Base64
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import com.sukisu.ultra.R
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 聊天里点开文件时暂存到 cacheDir 的子目录，FileProvider 的 cache-path 已经覆盖整个 cacheDir。 */
private const val AI_OPEN_DIR = "ai_open"

/** 临时副本保留多久：打开后留给第三方应用的读取时间，过期在下次点开时顺手清掉。 */
private const val AI_OPEN_TTL_MS = 24L * 60L * 60L * 1000L

/**
 * 用系统「选择打开方式」打开聊天里的文件附件。
 *
 * 不做内置阅读器：把 base64 还原成临时文件，经 FileProvider 授权给系统，交给用户已安装的
 * 应用处理任意格式。暂存与解码在 IO 线程，启动选择器回到主线程；没有可用应用或解码失败
 * 返回 false，由调用方提示。
 */
internal suspend fun openAiFileWithChooser(context: Context, file: AiFileAttachment): Boolean {
    val uri = withContext(Dispatchers.IO) { stageAiFileForView(context, file) } ?: return false
    val mime = resolveAiFileMime(file)
    return withContext(Dispatchers.Main) {
        runCatching {
            val view = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mime)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                // 有些系统在 chooser 里不转发 flag，带上 ClipData 才能把读权限授给最终选中的应用。
                clipData = ClipData.newUri(context.contentResolver, file.name, uri)
            }
            context.startActivity(
                Intent.createChooser(view, context.getString(R.string.ai_file_open_with)),
            )
        }.isSuccess
    }
}

/** 把附件写到 cacheDir/ai_open/<安全文件名>，返回可授权的 content:// Uri；失败返回 null。 */
private fun stageAiFileForView(context: Context, file: AiFileAttachment): Uri? = runCatching {
    val dir = File(context.cacheDir, AI_OPEN_DIR).apply { mkdirs() }
    val now = System.currentTimeMillis()
    dir.listFiles()?.forEach { stale ->
        if (now - stale.lastModified() > AI_OPEN_TTL_MS) runCatching { stale.delete() }
    }
    val bytes = runCatching {
        if (!base64WithinDecodeLimit(file.base64)) null
        else Base64.decode(file.base64, Base64.DEFAULT)
    }.getOrNull() ?: return@runCatching null
    // 同名附件（如两个 report.pdf）加唯一短后缀，避免后写覆盖先写、打开串内容。
    val uniqueName = appendUniqueSuffix(safeAiFileName(file.name), UUID.randomUUID().toString().take(8))
    val target = File(dir, uniqueName)
    target.writeBytes(bytes)
    FileProvider.getUriForFile(context, context.packageName + ".fileprovider", target)
}.getOrNull()

/** 在扩展名前插入唯一后缀；无扩展名时追加在末尾。 */
private fun appendUniqueSuffix(name: String, suffix: String): String {
    val dot = name.lastIndexOf('.')
    return if (dot in 1 until name.length - 1) {
        name.substring(0, dot) + "-" + suffix + name.substring(dot)
    } else {
        "$name-$suffix"
    }
}

/** 附件名可能带路径分隔符或控制字符，也可能超长：清洗成单个目录下的安全文件名。 */
private fun safeAiFileName(raw: String): String {
    val cleaned = raw.trim()
        .replace(Regex("""[\\/:*?"<>|\u0000-\u001f]"""), "_")
        .trim('.')
    val name = cleaned.ifBlank { "attachment" }
    if (name.length <= 120) return name
    val dot = name.lastIndexOf('.')
    return if (dot in 1 until name.length - 1) {
        val ext = name.substring(dot).take(16)
        name.take(120 - ext.length) + ext
    } else {
        name.take(120)
    }
}

/** 附件自带的 MIME 为空/泛化时按扩展名再猜一次；声明类型与扩展名冲突时以扩展名兜底。 */
private fun resolveAiFileMime(file: AiFileAttachment): String {
    val declared = file.mimeType.trim()
    val generic = declared.isEmpty() || declared == "application/octet-stream" || declared == "*/*"
    val ext = file.name.substringAfterLast('.', "").lowercase()
    val guessed = if (ext.isNotEmpty()) {
        MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
    } else {
        null
    }
    if (generic) return guessed ?: declared.ifBlank { "application/octet-stream" }
    // 声明类型与扩展名主类型不一致时（如扩展名是压缩包/可执行文件却声明成 image/*），
    // 以扩展名识别结果兜底，避免把错误类型交给分件器；扩展名识别不出时保留声明值。
    if (guessed != null && declared.substringBefore('/') != guessed.substringBefore('/')) return guessed
    return declared
}