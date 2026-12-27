package com.sukisu.ultra.ai

import kotlinx.serialization.Serializable
import java.net.URI

/**
 * AI 助手「搜索引用来源」纯逻辑模块（实施计划模块① A）。
 *
 * 本文件只做解析 / 合并 / 链接化等纯函数，不依赖任何 Compose、Android 框架符号，
 * 便于在 JVM 单测里直接覆盖。UI 层见 AiCitationComponentsMaterial.kt / AiCitationComponentsMiuix.kt。
 *
 * 注意：`AiChatMessage.sources` 字段由集成负责人后续添加；本文件不直接引用该字段，
 * 而是通过 [mergeTurnSources] 的 `sourcesOf` 扩展参数接入——集成后把新字段传进去即可，
 * 未传时按旧会话口径从工具消息正文回退解析。
 */

/** 单条引用来源。[index] 是合并后重新编号后的 1..N 序号。 */
@Serializable
data class AiCitationSource(
    val index: Int = 0,
    val title: String = "",
    val url: String = "",
    val snippet: String = "",
    val toolName: String = "",
)

/**
 * 助手回复正文里的帮助引用解析结果。
 *
 * 模型按提示词在正文中写 `[help:<id>]`，并在结尾另起一行写「参考：应用使用帮助 · 标题」
 * （英文 `Source: App help · title`，多个标题用顿号 / 分号分隔）。[ids] 来自行内标记，
 * [titles] 来自结尾参考行；两者按出现顺序去重，供 UI 解析成可点击的帮助来源条目。
 */
internal data class AiHelpCitationRef(
    val ids: List<String> = emptyList(),
    val titles: List<String> = emptyList(),
) {
    val isEmpty: Boolean get() = ids.isEmpty() && titles.isEmpty()
}

private val helpTokenRegex = Regex("""\[help:([A-Za-z0-9._-]+)]""")
private val helpRefLineRegex = Regex(
    """(?im)^\s*(?:[-*]\s*)?(?:\*\*)?(?:参考\s*[：:]\s*应用使用帮助|Source\s*:\s*App help)(?:\*\*)?\s*(?:[·:：\-]\s*)?(.*)$""",
)

// 逐行清理空白用的正则提到文件级复用：以前每行都要重新编译两条 Regex，
// 带帮助引用的长回复在列表里每次进入组合都会跑一遍，白白拖慢滑动。
private val multiBlankRegex = Regex("[ \\t]{2,}")
private val blankBeforePunctuationRegex = Regex("\\s+([，。；：！？,.;:!?])")

/** 从回复正文提取 `[help:<id>]` 与「参考：应用使用帮助 · 标题」两处帮助引用信息。 */
internal fun parseHelpCitationRefs(markdown: String): AiHelpCitationRef {
    if (markdown.isBlank()) return AiHelpCitationRef()
    val ids = helpTokenRegex.findAll(markdown)
        .map { it.groupValues[1].trim() }
        .filter { it.isNotEmpty() }
        .distinct()
        .toList()
    val titles = mutableListOf<String>()
    helpRefLineRegex.findAll(markdown).forEach { match ->
        val rest = match.groupValues[1].trim().trim('*').trim()
        if (rest.isNotEmpty()) {
            rest.split('、', '；', ';', '｜', '|').forEach { raw ->
                val title = raw.trim().trim('。', '.').trim()
                if (title.isNotEmpty() && title !in titles) titles += title
            }
        }
    }
    return AiHelpCitationRef(ids = ids, titles = titles)
}

/**
 * 去掉给模型看的帮助引用语法（`[help:<id>]` 行内标记与结尾参考行），
 * 让聊天正文只保留自然语言；帮助来源由底部引用区域统一展示。
 */
internal fun stripHelpCitationMarkup(markdown: String): String {
    if (markdown.isBlank()) return markdown
    val hasToken = markdown.contains("[help:")
    val hasRefLine = helpRefLineRegex.containsMatchIn(markdown)
    if (!hasToken && !hasRefLine) return markdown
    var cleaned = if (hasRefLine) helpRefLineRegex.replace(markdown, "") else markdown
    if (hasToken) cleaned = helpTokenRegex.replace(cleaned, "")
    val lines = cleaned.lines().map { line ->
        line.replace(multiBlankRegex, " ")
            .replace(blankBeforePunctuationRegex, "$1")
            .trimEnd()
    }.toMutableList()
    while (lines.isNotEmpty() && lines.last().isBlank()) lines.removeAt(lines.lastIndex)
    return lines.joinToString("\n").trim()
}

/** 复制给用户的纯文本：正文不带 `[help:<id>]` 标记，保留一行可读的帮助参考出处。 */
internal fun readableAssistantCopyText(markdown: String): String {
    val ref = parseHelpCitationRefs(markdown)
    val body = stripHelpCitationMarkup(markdown)
    val labels = ref.titles.ifEmpty { ref.ids }.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
    if (labels.isEmpty()) return body
    val refLine = "参考：应用使用帮助 · ${labels.joinToString("、")}"
    return if (body.isBlank()) refLine else "$body\n\n$refLine"
}

/** 一次合并最多保留的来源条数。 */
internal const val MAX_CITATION_SOURCES = 10

private val searchToolRegex = Regex("search", RegexOption.IGNORE_CASE)
private val numberedLineRegex = Regex("^\\s*(\\d+)\\.\\s+(.*)$")

/** 判断是否为可安全点击的 http/https 链接（其它 scheme（file、javascript 等）一律不链接）。 */
internal fun isHttpUrl(url: String): Boolean {
    val trimmed = url.trim().lowercase()
    return trimmed.startsWith("http://") || trimmed.startsWith("https://")
}

/** 取 URL 的 host（小写、去端口）；解析失败返回空串。 */
internal fun hostOfCitationUrl(url: String): String {
    if (url.isBlank()) return ""
    return runCatching {
        URI(url).host?.lowercase()?.trim('[', ']').orEmpty()
    }.getOrDefault("")
}

/**
 * favicon 占位图地址：优先用 Google s2 favicon 服务按 host 取图标；
 * host 缺失时返回 null，由 UI 退回「host 首字母」纯色兜底块。本函数不发起任何网络请求。
 */
internal fun citationFaviconUrl(url: String): String? {
    val host = hostOfCitationUrl(url)
    if (host.isBlank()) return null
    return "https://www.google.com/s2/favicons?domain=$host&sz=32"
}

/** favicon 加载失败 / 无 host 时的兜底首字母（大写）。 */
internal fun citationFallbackLetter(url: String): Char {
    val host = hostOfCitationUrl(url).ifBlank { url.trim() }
    return host.firstOrNull()?.uppercaseChar() ?: '?'
}

/** 去重键：小写 scheme/host、去 fragment、去尾部斜杠；解析失败按原文小写。 */
private fun normalizeUrlKey(url: String): String {
    val cleaned = url.trim()
    val uri = runCatching { URI(cleaned) }.getOrNull() ?: return cleaned.lowercase()
    val scheme = uri.scheme?.lowercase().orEmpty()
    val host = uri.host?.lowercase()?.trim('[', ']') ?: return cleaned.lowercase()
    val port = uri.port.takeIf { it != -1 }?.let { ":$it" }.orEmpty()
    var path = uri.path.orEmpty()
    if (path.length > 1) path = path.trimEnd('/')
    val query = uri.query?.let { "?$it" }.orEmpty()
    return "$scheme://$host$port$path$query"
}

/** 去掉行尾粘连的标点与空白。 */
private fun sanitizeUrl(raw: String): String =
    raw.trim().trimEnd('.', ',', ';', ')', ']', '}', '|', '>')

private class MutableCitation(
    var title: String,
    var url: String = "",
    var snippet: String = "",
)

/**
 * 解析现有 web_search（及 github_search 等同类编号输出）结果文本。
 *
 * 兼容 [AiWebSearch.formatResults] 的「1. 标题\nURL\n摘要」格式，条目之间用空行分隔；
 * 旧会话里没有结构化字段时也能从正文回退解析。仅接受 http/https，去空 / 去重，最多 10 条。
 * 非搜索类工具（工具名不含 search 且非空）返回空列表。
 */
internal fun parseSearchSources(toolName: String, resultText: String): List<AiCitationSource> {
    if (resultText.isBlank()) return emptyList()
    val looksSearch = toolName.isBlank() || searchToolRegex.containsMatchIn(toolName)
    if (!looksSearch) return emptyList()

    val lines = resultText.replace("\r", "").split("\n")
    val entries = mutableListOf<MutableCitation>()
    var current: MutableCitation? = null
    for (raw in lines) {
        val trimmedLine = raw.trim()
        val numbered = numberedLineRegex.matchEntire(trimmedLine)
        if (numbered != null) {
            current = MutableCitation(title = numbered.groupValues[2].trim())
            entries.add(current)
            continue
        }
        val entry = current ?: continue
        if (trimmedLine.isEmpty()) continue
        if (entry.url.isEmpty() && isHttpUrl(trimmedLine)) {
            entry.url = sanitizeUrl(trimmedLine)
        } else {
            entry.snippet = if (entry.snippet.isEmpty()) {
                trimmedLine
            } else {
                "${entry.snippet} $trimmedLine"
            }
        }
    }

    val seen = HashSet<String>()
    val valid = entries.filter { isHttpUrl(it.url) && seen.add(normalizeUrlKey(it.url)) }
    return valid.take(MAX_CITATION_SOURCES).mapIndexed { index, entry ->
        AiCitationSource(
            index = index + 1,
            title = entry.title.ifBlank { entry.url },
            url = entry.url,
            snippet = entry.snippet.trim(),
            toolName = toolName,
        )
    }
}

/**
 * 按消息顺序合并本轮所有工具消息带来的引用来源。
 *
 * - 仅合并 role 为 TOOL 的消息；
 * - 优先使用 [sourcesOf] 提取（集成后可直接传 `message.sources` 字段）；
 * - 提取结果为空时，回退用 [parseSearchSources] 从工具正文解析（兼容旧会话）；
 * - 按 URL 去重，重新编号 1..N，最多 [MAX_CITATION_SOURCES] 条。
 */
internal fun mergeTurnSources(
    messages: List<AiChatMessage>,
    sourcesOf: (AiChatMessage) -> List<AiCitationSource> = { message ->
        parseSearchSources(message.toolName.orEmpty(), message.content)
    },
): List<AiCitationSource> {
    val seen = HashSet<String>()
    val merged = mutableListOf<AiCitationSource>()
    for (message in messages) {
        if (message.role != AiMessageRole.TOOL) continue
        val direct = sourcesOf(message)
        val list = if (direct.isNotEmpty()) {
            direct
        } else {
            parseSearchSources(message.toolName.orEmpty(), message.content)
        }
        for (source in list) {
            if (!isHttpUrl(source.url)) continue
            val key = normalizeUrlKey(source.url)
            if (!seen.add(key)) continue
            merged.add(source)
        }
    }
    return merged.take(MAX_CITATION_SOURCES).mapIndexed { index, source ->
        source.copy(index = index + 1)
    }
}

/**
 * 把正文里的裸引用 `[n]` 替换成可点击的 Markdown 链接 `[n](<url>)`。
 *
 * 跳过：fenced code block（```...```）、inline code（`...`）、已有链接 `[n](...)`、
 * 图片语法 `![...](...)`；只替换落在 1..sources.size 内、且 URL 为 http/https 的索引。
 * 无来源时原样返回。
 */
internal fun linkAiCitations(markdown: String, sources: List<AiCitationSource>): String {
    if (sources.isEmpty()) return markdown
    val output = StringBuilder(markdown.length)
    var i = 0
    val length = markdown.length
    while (i < length) {
        // fenced code block：整段原样保留
        if (markdown.startsWith("```", i)) {
            val end = markdown.indexOf("```", i + 3)
            val stop = if (end == -1) length else end + 3
            output.append(markdown.substring(i, stop))
            i = stop
            continue
        }
        // inline code：反引号内原样保留
        if (markdown[i] == '`') {
            val end = markdown.indexOf('`', i + 1)
            val stop = if (end == -1) length else end + 1
            output.append(markdown.substring(i, stop))
            i = stop
            continue
        }
        // 图片语法：![alt](url) 整段跳过
        if (markdown.startsWith("![", i)) {
            val close = markdown.indexOf(']', i + 2)
            if (close != -1 && close + 1 < length && markdown[close + 1] == '(') {
                val paren = markdown.indexOf(')', close + 2)
                val stop = if (paren == -1) length else paren + 1
                output.append(markdown.substring(i, stop))
                i = stop
                continue
            }
        }
        // 方括号：判断是否为可链接的裸引用编号
        if (markdown[i] == '[') {
            val close = markdown.indexOf(']', i + 1)
            if (close != -1) {
                val inner = markdown.substring(i + 1, close)
                val followedByLink = close + 1 < length && markdown[close + 1] == '('
                val asIndex = inner.toIntOrNull()
                if (!followedByLink && asIndex != null && asIndex in 1..sources.size) {
                    val url = sources[asIndex - 1].url
                    if (isHttpUrl(url)) {
                        output.append("[").append(inner).append("](").append(url).append(")")
                        i = close + 1
                        continue
                    }
                }
            }
        }
        output.append(markdown[i])
        i++
    }
    return output.toString()
}
