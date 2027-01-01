package com.sukisu.ultra.ai

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.unit.dp
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import me.rerere.bettertext.markdown.MarkdownDocument

/** 代码块折叠时默认显示的行数。 */
internal const val AI_CODE_COLLAPSED_LINES = 10

/**
 * 代码块单行显示上限（字符数）。横向滚动的代码块没有软换行，一行若是超长数据
 * （压缩后的 JSON、base64 等），Compose 文本布局宽度会超过系统上限导致崩溃
 * （对齐 rikkahub 提交 ded6028 的同类修复）。这里只截断「显示用」的文本并加省略标记，
 * 复制 / 下载 / 执行仍使用原始 block.code。
 */
internal const val AI_CODE_MAX_DISPLAY_LINE_CHARS = 1000

/** 只对显示用的代码截断超长单行；不超长的代码原样返回，不额外拷贝。 */
internal fun truncateLongCodeLinesForDisplay(
    code: String,
    maxChars: Int = AI_CODE_MAX_DISPLAY_LINE_CHARS,
): String {
    if (code.length <= maxChars) return code
    var hasLongLine = false
    var lineStart = 0
    while (lineStart <= code.length) {
        val lineEnd = code.indexOf('\n', lineStart).let { if (it < 0) code.length else it }
        if (lineEnd - lineStart > maxChars) {
            hasLongLine = true
            break
        }
        if (lineEnd >= code.length) break
        lineStart = lineEnd + 1
    }
    if (!hasLongLine) return code
    val out = StringBuilder(code.length)
    var start = 0
    while (start <= code.length) {
        val newline = code.indexOf('\n', start)
        val end = if (newline < 0) code.length else newline
        if (end - start > maxChars) {
            out.append(code, start, start + maxChars)
            // 用语言无关的符号提示省略数量，避免在中文界面里露出硬编码英文。
            out.append(" … (+").append(end - start - maxChars).append(")")
        } else {
            out.append(code, start, end)
        }
        if (newline < 0) break
        out.append('\n')
        start = newline + 1
    }
    return out.toString()
}

/** 判断代码块语言是否支持直接执行。 */
internal fun isExecutableLanguage(language: String?): Boolean {
    return language?.trim()?.lowercase() in setOf(
        "sh", "shell", "bash", "zsh", "ash", "dash", "ksh", "ksu", "su",
    )
}

/** 按语言选择下载文件的扩展名。 */
internal fun codeFileExtension(language: String?): String {
    return when (language?.trim()?.lowercase()?.removePrefix("language-").orEmpty()) {
        "kotlin", "kt" -> "kt"
        "java" -> "java"
        "python", "py" -> "py"
        "javascript", "js" -> "js"
        "typescript", "ts" -> "ts"
        "json" -> "json"
        "xml" -> "xml"
        "html" -> "html"
        "css" -> "css"
        "shell", "bash", "sh", "zsh", "ash", "dash", "ksh", "ksu", "su" -> "sh"
        "sql" -> "sql"
        "c" -> "c"
        "cpp", "c++" -> "cpp"
        "rust", "rs" -> "rs"
        "go" -> "go"
        "yaml", "yml" -> "yml"
        "markdown", "md" -> "md"
        else -> "txt"
    }
}

/**
 * Markdown 链接 scheme 白名单：只放行 http/https/mailto。
 *
 * 模型回复属于不可信远端内容，`javascript:` / `data:` / `file:` 等 scheme 不允许被点击；
 * 未命中白名单的链接在渲染层按纯文本展示。
 */
internal fun isAllowedMarkdownLink(url: String?): Boolean {
    val cleaned = url?.trim().orEmpty()
    if (cleaned.isEmpty()) return false
    val scheme = runCatching { java.net.URI(cleaned).scheme }.getOrNull()?.lowercase() ?: return false
    when (scheme) {
        "http", "https" -> {
            val host = runCatching { java.net.URI(cleaned).host }.getOrNull().orEmpty()
            return host.isNotBlank()
        }
        "mailto" -> return true
        else -> return false
    }
}

/**
 * 包住 bettertext 的 Markdown 渲染：替换 [LocalUriHandler]，点击链接时先过 scheme 白名单，
 * 非白名单 scheme 直接忽略（不交给系统分件器）。与自解析器 [isAllowedMarkdownLink] 同一套口径。
 */
@Composable
internal fun FilteredMarkdownUriHandler(content: @Composable () -> Unit) {
    val defaultHandler = LocalUriHandler.current
    val safeHandler = object : UriHandler {
        override fun openUri(uri: String) {
            if (isAllowedMarkdownLink(uri)) defaultHandler.openUri(uri)
        }
    }
    CompositionLocalProvider(LocalUriHandler provides safeHandler, content)
}

/**
 * 流式 Markdown 的真正贴底时机。
 *
 * `rememberMarkdownDocument` 会在后台解析，`display.text` 变化后渲染用的 [MarkdownDocument]
 * 往往晚一帧甚至几帧才换新；只按可见文本长度补贴底，代码块、表格等解析后才长高的内容仍会
 * 先被顶下去一帧。这里在文档真正换新、子块重排的同一帧、测量前调用 `pinTailNow`，
 * Material / Miuix 以及后续新增的 Markdown 块都自动覆盖。
 */
@Composable
internal fun AiMarkdownDocumentTailPin(document: MarkdownDocument) {
    val pinTailState = rememberUpdatedState(LocalAiChatTailPinner.current)
    val lastDocument = remember { arrayOfNulls<MarkdownDocument>(1) }
    SideEffect {
        if (lastDocument[0] !== document) {
            lastDocument[0] = document
            pinTailState.value?.invoke()
        }
    }
}

/**
 * 把代码文本写入系统下载目录。
 *
 * Android 10 及以上通过 MediaStore 写入 Downloads，低版本回退到外部存储；
 * 任意一步失败都只返回 false，不向调用方抛异常。写入在 IO 线程执行，避免主线程同步落盘卡顿。
 */
internal suspend fun downloadCodeToDownloads(context: Context, code: String, language: String?): Boolean =
    withContext(Dispatchers.IO) {
        runCatching {
            val fileName = "ai-code-${System.currentTimeMillis()}.${codeFileExtension(language)}"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                    put(MediaStore.Downloads.MIME_TYPE, "text/plain")
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: return@runCatching false
                val stream = resolver.openOutputStream(uri)
                if (stream == null) {
                    resolver.delete(uri, null, null)
                    return@runCatching false
                }
                stream.use { output -> output.write(code.toByteArray(Charsets.UTF_8)) }
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            } else {
                @Suppress("DEPRECATION")
                val downloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                if (!downloads.exists() && !downloads.mkdirs()) return@runCatching false
                File(downloads, fileName).writeText(code, Charsets.UTF_8)
            }
            true
        }.getOrDefault(false)
    }

/** 代码块下载按钮使用的矢量图标，避免依赖运行期可能缺失的 extended 图标。 */
internal val AiDownloadIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "AiDownload",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).addPath(
        pathData = PathParser().parsePathString(AI_DOWNLOAD_PATH).toNodes(),
        stroke = SolidColor(Color.Black),
        strokeLineWidth = 2f,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
    ).build()
}

private const val AI_DOWNLOAD_PATH = "M12,3 L12,15 M7,10 L12,15 L17,10 M5,19 L19,19"