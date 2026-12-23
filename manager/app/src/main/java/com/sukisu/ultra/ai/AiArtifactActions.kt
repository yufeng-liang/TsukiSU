package com.sukisu.ultra.ai

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 文件产物临时副本目录；FileProvider 的 cache-path 覆盖整个 cacheDir。 */
private const val ARTIFACT_STAGE_DIR = "ai_artifacts"

/** 在 cacheDir 暂存一份可授权副本；读不到源文件返回 null（不伪造成功）。 */
private suspend fun stageArtifact(context: Context, artifact: AiEditedFileArtifact): Pair<Uri, String>? =
    withContext(Dispatchers.IO) {
        runCatching {
            val source = File(artifact.path)
            if (!source.isFile || !source.canRead()) return@runCatching null
            val dir = File(context.cacheDir, ARTIFACT_STAGE_DIR).apply { mkdirs() }
            val safeName = artifact.name
                .replace(Regex("""[\\/:*?"<>|\u0000-\u001f]"""), "_")
                .trim('.')
                .ifBlank { "artifact" }
                .take(120)
            val ext = safeName.substringAfterLast('.', "")
            val base = safeName.substringBeforeLast('.', safeName)
            val unique = source.canonicalPath.hashCode().toUInt().toString(16)
            val stagedName = if (ext.isEmpty()) "$base-$unique" else "$base-$unique.$ext"
            val target = File(dir, stagedName)
            if (target.canonicalPath != source.canonicalPath) {
                source.inputStream().use { input ->
                    target.outputStream().use { output -> input.copyTo(output) }
                }
            }
            val mime = MimeTypeMap.getSingleton()
                .getMimeTypeFromExtension(safeName.substringAfterLast('.', "").lowercase())
                ?: "application/octet-stream"
            val uri = FileProvider.getUriForFile(
                context,
                context.packageName + ".fileprovider",
                target,
            )
            uri to mime
        }.getOrNull()
    }

/** 用系统「打开方式」打开工具产物；失败返回 false。 */
internal suspend fun openAiArtifact(context: Context, artifact: AiEditedFileArtifact): Boolean {
    val (uri, mime) = stageArtifact(context, artifact) ?: return false
    return withContext(Dispatchers.Main) {
        runCatching {
            val view = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mime)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                clipData = ClipData.newUri(context.contentResolver, artifact.name, uri)
            }
            context.startActivity(Intent.createChooser(view, artifact.name))
        }.isSuccess
    }
}

/** 通过系统分享面板分享工具产物；失败返回 false。 */
internal suspend fun shareAiArtifact(context: Context, artifact: AiEditedFileArtifact): Boolean {
    val (uri, mime) = stageArtifact(context, artifact) ?: return false
    return withContext(Dispatchers.Main) {
        runCatching {
            val send = Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                clipData = ClipData.newUri(context.contentResolver, artifact.name, uri)
            }
            context.startActivity(Intent.createChooser(send, artifact.name))
        }.isSuccess
    }
}

/** 把产物复制到 SAF 目标 Uri；失败返回 false。 */
internal suspend fun exportAiArtifactToUri(
    context: Context,
    artifact: AiEditedFileArtifact,
    uri: Uri,
): Boolean = withContext(Dispatchers.IO) {
    runCatching {
        val source = File(artifact.path)
        if (!source.isFile || !source.canRead()) return@runCatching false
        context.contentResolver.openOutputStream(uri)?.use { output ->
            source.inputStream().use { input -> input.copyTo(output) }
        } != null
    }.getOrDefault(false)
}

/** 文件产物导出：内部创建 SAF 文档选择器，返回可调用的 export 回调。 */
@Composable
internal fun rememberAiArtifactExporter(context: Context): (AiEditedFileArtifact) -> Unit {
    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf<AiEditedFileArtifact?>(null) }
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("*/*"),
    ) { uri ->
        val artifact = pending
        pending = null
        if (uri != null && artifact != null) {
            scope.launch {
                if (!exportAiArtifactToUri(context, artifact, uri)) {
                    android.widget.Toast.makeText(
                        context,
                        context.getString(com.sukisu.ultra.R.string.ai_artifact_unavailable),
                        android.widget.Toast.LENGTH_SHORT,
                    ).show()
                }
            }
        }
    }
    return remember(launcher, context) {
        { artifact ->
            pending = artifact
            launcher.launch(artifact.name)
        }
    }
}

/** 用系统浏览器打开 http/https 来源；非安全 scheme 拒绝。 */
internal fun openAiExternalUrl(context: Context, url: String): Boolean {
    if (!isHttpUrl(url)) return false
    return runCatching {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }.isSuccess
}