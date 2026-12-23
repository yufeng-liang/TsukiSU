package com.sukisu.ultra.ai

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** 一张可分享的本地图片：路径 + 可选展示名（用于多选预览标题）。 */
data class AiShareImageItem(val path: String, val label: String = "")

private const val DEFAULT_MAX_IMAGES = 20

/**
 * 从会话消息里收集可分享的本地图片路径。
 *
 * 收集口径与现有分享图（AiShareDialog）一致：助手 / 工具轮次落盘的生成图、MCP 抓图
 * （imagePath / imagePaths）。按出现顺序去重，只保留本地非空路径；远程 http(s) 与
 * content:// 不经过 FileProvider 授权，直接丢弃。
 */
fun collectShareableImages(
    messages: List<AiChatMessage>,
    max: Int = DEFAULT_MAX_IMAGES,
): List<String> {
    val seen = LinkedHashSet<String>()
    messages.forEach { message ->
        message.imagePath?.takeIf { it.isNotBlank() }?.let(seen::add)
        message.imagePaths.forEach { path ->
            if (path.isNotBlank()) seen.add(path)
        }
    }
    return seen.filter { isLocalImagePath(it) }.take(max)
}

private fun isLocalImagePath(path: String): Boolean {
    val scheme = path.trim().substringBefore("://").lowercase()
    return scheme != "http" && scheme != "https" && scheme != "content"
}

/** 切换选中；已选中则取消，未选中且未超上限才加入。返回新的不可变集合。 */
fun toggleSelection(
    selected: Set<String>,
    path: String,
    max: Int = DEFAULT_MAX_IMAGES,
): Set<String> {
    val next = selected.toMutableSet()
    if (path in next) {
        next.remove(path)
    } else if (next.size < max) {
        next.add(path)
    }
    return next
}

/** 把候选路径全选（受上限约束）。 */
fun selectAll(paths: List<String>, max: Int = DEFAULT_MAX_IMAGES): Set<String> =
    paths.take(max).toSet()

/** 按候选顺序返回仍被选中的路径。 */
fun selectedPathsInOrder(all: List<String>, selected: Set<String>): List<String> =
    all.filter { it in selected }

/**
 * 把选中的本地图片分享出去。
 *
 * - 先过滤不存在的文件；统一复制到 `cacheDir/ai_share_multi` 再授权，避免 FileProvider
 *   遇到未登记路径抛 IllegalArgumentException；
 * - 单张走 ACTION_SEND，多张走 ACTION_SEND_MULTIPLE，type 用 image 通配 MIME；
 * - FLAG_GRANT_READ_URI_PERMISSION 授权，ClipData 携带；
 * - IO 线程拷贝，主线程弹 chooser；任意失败返回 false，不向上抛。
 */
suspend fun shareAiImageFiles(
    context: Context,
    paths: List<String>,
    title: String = "",
): Boolean = withContext(Dispatchers.IO) {
    runCatching {
        val staged = stageImages(context, paths)
        if (staged.isEmpty()) return@withContext false
        val uris = staged.map { file ->
            FileProvider.getUriForFile(
                context,
                context.packageName + ".fileprovider",
                file,
            )
        }
        val label = title.trim().ifBlank { "分享图片" }
        val intent = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).apply {
                type = "image/*"
                putExtra(Intent.EXTRA_STREAM, uris.first())
                clipData = ClipData.newUri(context.contentResolver, label, uris.first())
            }
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = "image/*"
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
                val clip = ClipData.newUri(context.contentResolver, label, uris.first())
                uris.drop(1).forEach { clip.addItem(ClipData.Item(it)) }
                clipData = clip
            }
        }
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        withContext(Dispatchers.Main) {
            context.startActivity(Intent.createChooser(intent, label))
        }
        true
    }.getOrElse { false }
}

/** 把待分享文件拷进 cacheDir 下的专用目录；不存在 / 非文件的条目跳过。 */
private fun stageImages(context: Context, paths: List<String>): List<File> {
    val root = File(context.cacheDir, "ai_share_multi").apply { mkdirs() }
    val staged = mutableListOf<File>()
    paths.forEachIndexed { index, raw ->
        val source = File(raw)
        if (!source.exists() || !source.isFile) return@forEachIndexed
        val extension = source.extension.ifBlank { "jpg" }
        val safeBase = safeStem(source.nameWithoutExtension, index)
        val stamp = System.nanoTime()
        val target = File(root, "$safeBase-$index-$stamp.$extension")
        source.inputStream().use { input ->
            target.outputStream().use { output -> input.copyTo(output) }
        }
        staged += target
    }
    return staged
}

private fun safeStem(name: String, index: Int): String {
    val cleaned = name
        .replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "")
        .trim()
        .trimStart('.', ' ')
    if (cleaned.isBlank()) return "image-$index"
    return cleaned.take(40)
}
