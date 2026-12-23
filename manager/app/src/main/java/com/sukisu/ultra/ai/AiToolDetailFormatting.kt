package com.sukisu.ultra.ai

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * AI 助手「工具详情」纯逻辑模块（实施计划模块① B）：
 * JSON 语法高亮分词 + 写入 / 导出类工具的文件产物采集。
 *
 * 本文件不依赖 Compose / Android 框架符号；UI 层见 AiJsonArtifactComponentsMaterial.kt /
 * AiJsonArtifactComponentsMiuix.kt。所有函数都是纯函数：不读磁盘、不联网、不抛异常给调用方。
 */

/** JSON 高亮分词的类别。 */
enum class AiJsonTokenKind {
    KEY,
    STRING,
    NUMBER,
    BOOLEAN,
    NULL,
    PUNCTUATION,
    WHITESPACE,
}

/** 一个 JSON 分词：原始文本 + 类别。 */
data class AiJsonToken(
    val text: String,
    val kind: AiJsonTokenKind,
)

/** 一次工具详情最多展示的文件产物条数。 */
internal const val MAX_TOOL_ARTIFACTS = 8

/** 单条文件产物：被写入 / 导出 / 生成的本地路径。 */
internal data class AiEditedFileArtifact(
    val path: String,
    val name: String,
    val action: String = "",
)

private val prettyJson = Json {
    prettyPrint = true
    encodeDefaults = true
}

private val looseJson = Json {
    ignoreUnknownKeys = true
}

/**
 * 把原始 JSON（可选被 Markdown ```json ... ``` 围栏包裹）解析、pretty-print 后切成高亮 token。
 *
 * 合法 JSON 值 / 对象 / 数组都接受；空串、非法 JSON、解析失败返回 null，由 UI 回退纯文本渲染。
 * 任何异常都被吞掉，不会向上抛。
 */
internal fun highlightToolJson(raw: String): List<AiJsonToken>? {
    if (raw.isBlank()) return null
    val body = stripJsonFence(raw)
    val element = runCatching { looseJson.parseToJsonElement(body) }.getOrNull() ?: return null
    val pretty = runCatching {
        prettyJson.encodeToString(JsonElement.serializer(), element)
    }.getOrNull() ?: return null
    return tokenizeJson(pretty)
}

/** 去掉首尾的 Markdown 代码围栏；没有围栏时原样返回。 */
private fun stripJsonFence(raw: String): String {
    val text = raw.trim()
    if (!text.startsWith("```")) return text
    val firstNewline = text.indexOf('\n')
    val close = text.lastIndexOf("```")
    return if (firstNewline in 0..close) {
        text.substring(firstNewline + 1, close).trim()
    } else {
        text
    }
}

private val jsonTokenRegex = Regex(
    listOf(
        """(?<KEY>"(?:[^"\\]|\\.)*"(?=\s*:))""",
        """(?<STRING>"(?:[^"\\]|\\.)*")""",
        """(?<NUMBER>-?\d+(?:\.\d+)?(?:[eE][+-]?\d+)?)""",
        """(?<BOOLEAN>true|false)""",
        """(?<NULL>null)""",
        """(?<PUNCT>[{}\[\]\\:,])""",
        """(?<WS>\s+)""",
    ).joinToString("|"),
)

/** 按正则把 pretty JSON 切成 token；存在无法识别的残片时返回 null（视为非法，回退纯文本）。 */
private fun tokenizeJson(pretty: String): List<AiJsonToken>? {
    val tokens = mutableListOf<AiJsonToken>()
    var last = 0
    for (match in jsonTokenRegex.findAll(pretty)) {
        if (match.range.first != last) return null
        val kind = when {
            match.groups["KEY"] != null -> AiJsonTokenKind.KEY
            match.groups["STRING"] != null -> AiJsonTokenKind.STRING
            match.groups["NUMBER"] != null -> AiJsonTokenKind.NUMBER
            match.groups["BOOLEAN"] != null -> AiJsonTokenKind.BOOLEAN
            match.groups["NULL"] != null -> AiJsonTokenKind.NULL
            match.groups["PUNCT"] != null -> AiJsonTokenKind.PUNCTUATION
            else -> AiJsonTokenKind.WHITESPACE
        }
        tokens.add(AiJsonToken(match.value, kind))
        last = match.range.last + 1
    }
    if (last != pretty.length) return null
    return tokens
}

// ---- 文件产物采集 ----------------------------------------------------------

/** 写 / 改 / 存 / 导出 / 生成 / 安装 / 替换 / 备份 / 报告 等写语义工具名关键词（小写匹配）。 */
private val writeKeywords = listOf(
    "write", "edit", "save", "export", "generate", "install",
    "create", "replace", "backup", "bugreport",
)

/** 参数 JSON 里可能携带文件路径的字段名。 */
private val pathArgumentKeys = listOf(
    "path", "file_path", "file", "output", "output_path",
    "dest", "target_path", "target", "destination",
)

/** 结果文本里允许采集的本地绝对路径前缀。 */
private val resultPathRegex = Regex(
    """(/(?:storage|sdcard|data/adb|data/local/tmp|data|cache|tmp)/[^\s"'<>\\]+)""",
)

/** 路径长度上限，避免把超长命令行片段当成文件。 */
private const val MAX_PATH_LENGTH = 512

/**
 * 最小可靠地采集写入 / 导出 / 生成类工具产出的本地文件路径。
 *
 * - 仅当工具名命中写语义关键词时才采集，只读工具返回空列表；
 * - 先从参数 JSON 的常见路径字段取值，再从结果文本采集明确的本地绝对路径；
 * - 排除 URL（http/https）、命令行 flag、空白；按路径去重，最多 8 条，文件名取末段；
 * - 纯函数：不检查磁盘是否存在。
 */
internal fun extractEditedFileArtifacts(
    toolName: String,
    argumentsJson: String,
    resultText: String,
): List<AiEditedFileArtifact> {
    val lowerName = toolName.lowercase()
    val isWriteSemantic = writeKeywords.any { lowerName.contains(it) }
    if (!isWriteSemantic) return emptyList()

    val collected = LinkedHashSet<String>()

    if (argumentsJson.isNotBlank()) {
        val obj = runCatching {
            looseJson.parseToJsonElement(argumentsJson) as? JsonObject
        }.getOrNull()
        if (obj != null) {
            for (key in pathArgumentKeys) {
                val value = (obj[key] as? JsonPrimitive)?.contentOrNull ?: continue
                if (looksLikeLocalPath(value)) collected.add(normalizePath(value))
            }
        }
    }

    if (resultText.isNotBlank()) {
        resultPathRegex.findAll(resultText).forEach { match ->
            val path = normalizePath(match.value)
            if (looksLikeLocalPath(path)) collected.add(path)
        }
    }

    return collected.mapNotNull { path ->
        val name = path.substringAfterLast('/')
        if (name.isBlank()) return@mapNotNull null
        AiEditedFileArtifact(path = path, name = name, action = toolName)
    }.take(MAX_TOOL_ARTIFACTS)
}

/** 路径基础合法性：绝对路径、非 URL、无空白 / 控制字符、长度在限制内。 */
private fun looksLikeLocalPath(value: String): Boolean {
    if (value.isBlank() || value.length > MAX_PATH_LENGTH) return false
    if (value.startsWith('-')) return false
    if (value.startsWith("http://") || value.startsWith("https://")) return false
    if (!value.startsWith('/')) return false
    if (value.any { it.isWhitespace() }) return false
    return true
}

/** 去掉首尾引号、空白与尾部斜杠。 */
private fun normalizePath(value: String): String {
    var path = value.trim().trim('"', '\'', '`')
    if (path.length > 1) path = path.trimEnd('/')
    return path
}
