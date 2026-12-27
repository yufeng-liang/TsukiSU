package com.sukisu.ultra.ui.screen.help

import android.content.Context
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.util.Locale

/** One bilingual help entry shared by the help page and the AI search tool. */
data class AppHelpEntry(
    val id: String,
    val category: String,
    val titleZh: String,
    val titleEn: String,
    val aliasesZh: List<String>,
    val aliasesEn: List<String>,
    val bodyZh: String,
    val bodyEn: String,
    val exampleZh: String,
    val exampleEn: String,
    val pathZh: String,
    val pathEn: String,
    val target: String?,
    val related: List<String>,
) {
    fun title(zh: Boolean) = if (zh) titleZh else titleEn
    fun body(zh: Boolean) = if (zh) bodyZh else bodyEn
    fun example(zh: Boolean) = if (zh) exampleZh else exampleEn
    fun path(zh: Boolean) = if (zh) pathZh else pathEn
    fun aliases(zh: Boolean) = if (zh) aliasesZh else aliasesEn
}

object AppHelpIndex {
    const val ASSET_PATH = "help/app-help.json"

    /** 搜索框允许的最长输入，超长粘贴在索引侧与输入侧都截断，避免放大打分开销。 */
    const val MAX_QUERY_LENGTH = 100

    /** 单 token 参与匹配的最长长度，超过部分不再参与子序列/模糊扫描。 */
    private const val MAX_TOKEN_LENGTH = 24

    @Volatile
    private var cachedBundle: PreparedBundle? = null

    fun isChinese(): Boolean = Locale.getDefault().language.lowercase().startsWith("zh")

    fun entries(context: Context): List<AppHelpEntry> {
        cachedBundle?.let { return it.entries }
        synchronized(this) {
            cachedBundle?.let { return it.entries }
            val text = context.applicationContext.assets.open(ASSET_PATH)
                .bufferedReader(Charsets.UTF_8).use { it.readText() }
            val list = parse(text)
            // 条目静态缓存同寿命：解析完成后一次性预处理好标题/别名/路径/正文，
            // 搜索时只做匹配打分，不再每条每次重建 Prepared。
            cachedBundle = PreparedBundle(list, list.associateWith { prepare(it) })
            return list
        }
    }

    /** 与静态缓存条目绑定的预处理结果；测试或传入临时列表时退回逐列表预计算。 */
    private fun preparedFor(entries: List<AppHelpEntry>): Map<AppHelpEntry, PreparedEntry> =
        cachedBundle?.let { bundle ->
            if (bundle.entries == entries) bundle.prepared else null
        } ?: entries.associateWith { prepare(it) }

    internal fun parse(text: String): List<AppHelpEntry> {
        val root = Json.parseToJsonElement(text) as? JsonObject ?: return emptyList()
        val array = root["entries"] as? JsonArray ?: return emptyList()
        return array.mapNotNull { item ->
            val o = item as? JsonObject ?: return@mapNotNull null
            val id = o.str("id").orEmpty()
            if (id.isBlank()) return@mapNotNull null
            AppHelpEntry(
                id = id,
                category = o.str("category") ?: "faq",
                titleZh = o.bi("title", "zh"),
                titleEn = o.bi("title", "en"),
                aliasesZh = o.biList("aliases", "zh"),
                aliasesEn = o.biList("aliases", "en"),
                bodyZh = o.bi("body", "zh"),
                bodyEn = o.bi("body", "en"),
                exampleZh = o.bi("example", "zh"),
                exampleEn = o.bi("example", "en"),
                pathZh = o.bi("path", "zh"),
                pathEn = o.bi("path", "en"),
                target = o.str("target")?.takeIf { it.isNotBlank() && it != "null" },
                related = (o["related"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull } ?: emptyList(),
            )
        }
    }

    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.bi(key: String, lang: String): String =
        ((this[key] as? JsonObject)?.get(lang) as? JsonPrimitive)?.contentOrNull.orEmpty()
    private fun JsonObject.biList(key: String, lang: String): List<String> =
        ((this[key] as? JsonObject)?.get(lang) as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull } ?: emptyList()

    /** Cross-language fuzzy keyword search, shared by the help page and the AI `search_app_help` tool. */
    fun search(context: Context, query: String, limit: Int = 6): List<AppHelpEntry> =
        search(entries(context), query, limit)

    /**
     * Pure search entry point used by the Context overload and JVM tests.
     *
     * Matching is intentionally lightweight (the built-in corpus is only a few dozen entries):
     * - ignores case and whitespace/punctuation;
     * - exact title/alias > title prefix/contains > alias/path > body;
     * - supports CJK/Latin substrings, character subsequences and small typos (bounded edit distance);
     * - multiple keywords are scored by weighted matched tokens instead of requiring every word;
     * - single-character queries only match title/alias to avoid noisy body hits.
     */
    internal fun search(
        entries: List<AppHelpEntry>,
        query: String,
        limit: Int = 6,
    ): List<AppHelpEntry> {
        if (limit <= 0) return emptyList()
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return emptyList()
        val bounded = trimmed.take(MAX_QUERY_LENGTH)
        val fullNorm = normalize(bounded)
        val tokens = tokenize(bounded)
        if (tokens.isEmpty()) return emptyList()
        val prepared = preparedFor(entries)
        return entries.asSequence()
            .mapNotNull { entry ->
                val score = scoreEntry(prepared[entry] ?: prepare(entry), tokens, fullNorm)
                if (score > 0) ScoredEntry(entry, score) else null
            }
            .sortedByDescending { it.score }
            .take(limit)
            .map { it.entry }
            .toList()
    }

    private data class ScoredEntry(val entry: AppHelpEntry, val score: Int)

    private data class PreparedBundle(
        val entries: List<AppHelpEntry>,
        val prepared: Map<AppHelpEntry, PreparedEntry>,
    )

    private data class SearchField(val norm: String, val words: List<String>)

    private data class PreparedEntry(
        val title: List<SearchField>,
        val aliases: List<SearchField>,
        val paths: List<SearchField>,
        val bodies: List<SearchField>,
        val id: String,
    )

    private enum class FieldKind(
        val exact: Int,
        val prefix: Int,
        val contains: Int,
        val subsequenceBase: Int,
        val fuzzyBase: Int,
        val fuzzyMax: Int,
    ) {
        TITLE(120, 96, 86, 58, 50, 78),
        ALIAS(112, 82, 72, 48, 44, 66),
        PATH(0, 0, 46, 28, 24, 38),
        BODY(0, 0, 28, 0, 0, 0),
    }

    private val querySeparators = Regex("[\\s\\p{Punct}，。！？、；：\"“”‘’（）()【】\\[\\]《》<>·]+")
    private val latinRun = Regex("[a-z0-9]+")
    private val cjkQuestionWords = Regex(
        "是什么样的|是什么意思|是什么|什么是|怎么样|怎么|怎样|如何|为什么|什么|哪里|在哪儿|在哪|哪些|哪个|是否|能不能|可不可以|可以|请问|帮我|一下|关于|我想|我要|吗|呢|啊|吧|了|的|是",
    )

    private fun normalize(value: String): String {
        val lowered = value.lowercase(Locale.ROOT)
        val out = StringBuilder(lowered.length)
        for (ch in lowered) {
            if (ch.isLetterOrDigit()) out.append(ch)
        }
        return out.toString()
    }

    private fun tokenize(query: String): List<String> {
        val base = query.lowercase(Locale.ROOT)
            .split(querySeparators)
            .map(::normalize)
            .filter { it.isNotEmpty() }
            .map { it.take(MAX_TOKEN_LENGTH) }
        val expanded = mutableListOf<String>()
        for (token in base) {
            val hasNonAscii = token.any { it.code >= 128 }
            if (hasNonAscii) {
                // 中文自然语言问句：「怎么卸载模块」「设置在哪里」剥掉疑问词后仍能命中核心词；
                // 剥词成功时用核心词替换原问句，避免冗余原词稀释多词命中的加权占比。
                val coreSegments = token.replace(cjkQuestionWords, " ")
                    .split(' ')
                    .map(::normalize)
                    .filter { it.length >= 2 }
                if (coreSegments.isNotEmpty()) {
                    expanded += coreSegments
                } else if (!isPureQuestionToken(token)) {
                    // 剥完疑问词/停用词后没有实义词：纯疑问词直接跳过，
                    // 不回退原词对正文跑 contains，避免拉出弱噪声命中。
                    expanded += token
                }
                // 中英混排：「selinux是什么」「开启root权限」把英文词单独拆出来。
                latinRun.findAll(token)
                    .map { it.value }
                    .filter { it.length >= 2 }
                    .forEach { expanded += it }
            } else {
                expanded += token
            }
        }
        return expanded.distinct()
    }

    /** token 剥掉疑问词后剩不下任何字符，说明整词都是纯疑问词/停用词。 */
    private fun isPureQuestionToken(token: String): Boolean =
        normalize(token.replace(cjkQuestionWords, "")).isEmpty()

    private fun field(raw: String): SearchField {
        val lowered = raw.lowercase(Locale.ROOT)
        val words = lowered.split(querySeparators).map(::normalize).filter { it.isNotEmpty() }
        return SearchField(normalize(raw), words)
    }

    private fun prepare(entry: AppHelpEntry): PreparedEntry = PreparedEntry(
        title = listOf(field(entry.titleZh), field(entry.titleEn)).filter { it.norm.isNotEmpty() },
        aliases = (entry.aliasesZh + entry.aliasesEn).map(::field).filter { it.norm.isNotEmpty() },
        paths = listOf(field(entry.pathZh), field(entry.pathEn)).filter { it.norm.isNotEmpty() },
        bodies = listOf(field(entry.bodyZh), field(entry.bodyEn)).filter { it.norm.isNotEmpty() },
        id = normalize(entry.id),
    )

    private fun scoreEntry(prepared: PreparedEntry, tokens: List<String>, fullNorm: String): Int {
        val tokenScores = tokens.map { scoreToken(it, prepared) }
        val matched = tokenScores.filter { it > 0 }
        if (matched.isEmpty()) return 0
        var total = matched.sum()
        if (tokens.size > 1 && fullNorm.length >= 2) {
            total += phraseScore(fullNorm, prepared)
        }
        // 多词查询：缺一个词不直接淘汰，但命中词占比越低分越低，保证多词命中排在前面。
        val coverage = 0.65f + 0.35f * matched.size / tokens.size
        return (total * coverage).toInt()
    }

    private fun scoreToken(token: String, entry: PreparedEntry): Int {
        if (token.length == 1) return scoreSingleChar(token, entry)
        val titleScore = entry.title.maxOfOrNull { matchField(token, it, FieldKind.TITLE) } ?: 0
        val aliasScore = entry.aliases.maxOfOrNull { matchField(token, it, FieldKind.ALIAS) } ?: 0
        val pathScore = entry.paths.maxOfOrNull { matchField(token, it, FieldKind.PATH) } ?: 0
        val bodyScore = entry.bodies.maxOfOrNull { matchField(token, it, FieldKind.BODY) } ?: 0
        val idScore = when {
            entry.id == token -> 100
            token.length >= 3 && entry.id.startsWith(token) -> 72
            token.length >= 3 && entry.id.contains(token) -> 62
            else -> 0
        }
        return maxOf(titleScore, aliasScore, pathScore, bodyScore, idScore)
    }

    /** 单字符查询只允许命中标题/别名：中文可出现在词中，英文/数字只认词首，避免正文噪音。 */
    private fun scoreSingleChar(token: String, entry: PreparedEntry): Int {
        val ascii = token[0].code < 128
        fun matches(text: String): Boolean =
            if (ascii) text.startsWith(token) else text.contains(token)
        return when {
            entry.title.any { matches(it.norm) } -> 60
            entry.aliases.any { matches(it.norm) } -> 50
            else -> 0
        }
    }

    private fun phraseScore(phrase: String, entry: PreparedEntry): Int {
        fun best(fields: List<SearchField>, exact: Int, contains: Int): Int = fields.maxOfOrNull { field ->
            when {
                exact > 0 && field.norm == phrase -> exact
                field.norm.contains(phrase) -> contains
                phrase.length >= 3 &&
                    bestFuzzySimilarity(phrase, field) >= fuzzyThreshold(phrase.length) ->
                    (exact * 0.45f).toInt()
                else -> 0
            }
        } ?: 0
        return maxOf(
            best(entry.title, 55, 32),
            best(entry.aliases, 45, 26),
            best(entry.paths, 0, 16),
            best(entry.bodies, 0, 8),
        )
    }

    private fun matchField(token: String, field: SearchField, kind: FieldKind): Int {
        val text = field.norm
        if (text.isEmpty()) return 0
        if (kind.exact > 0 && token == text) return kind.exact
        if (kind.prefix > 0 && text.startsWith(token)) return kind.prefix
        if (text.contains(token)) return kind.contains
        var best = 0
        // 问句里常带额外修饰词（如「怎么设置」里的标题「设置」）：字段整体被查询包含时给一个次一级分数。
        if (text.length >= 2 && token.contains(text)) {
            best = maxOf(best, (kind.contains * 0.75f).toInt())
        }
        // 两字中文常见错别字（如「模组」↔「模块」、形近/同音替换）：只比较等长二字窗口，避免长文本噪音。
        if (kind.fuzzyBase > 0 && token.length == 2 && token.any { it.code >= 128 }) {
            best = maxOf(best, twoCharCjkTypoScore(token, field, kind))
        }
        if (kind.subsequenceBase > 0 && token.length >= 2 && isSubsequence(token, text)) {
            val span = subsequenceSpan(token, text)
            val compactness = token.length.toFloat() / span.coerceAtLeast(token.length)
            best = maxOf(
                best,
                (kind.subsequenceBase * (0.55f + 0.45f * compactness)).toInt(),
            )
        }
        if (kind.fuzzyBase > 0 && token.length >= 3) {
            val similarity = bestFuzzySimilarity(token, field)
            val threshold = fuzzyThreshold(token.length)
            if (similarity >= threshold) {
                val ratio = similarity.coerceIn(0f, 1f)
                best = maxOf(
                    best,
                    kind.fuzzyBase + ((kind.fuzzyMax - kind.fuzzyBase) * ratio).toInt(),
                )
            }
        }
        return best
    }

    private fun twoCharCjkTypoScore(token: String, field: SearchField, kind: FieldKind): Int {
        val text = field.norm
        if (text.length < 2) return 0
        if (!token.all { it.code >= 128 }) return 0
        for (start in 0..text.length - 2) {
            val a = text[start]
            val b = text[start + 1]
            if (a.code < 128 || b.code < 128) continue
            val transposition = token[0] == b && token[1] == a && token[0] != token[1]
            val oneSubstitution = (token[0] == a && token[1] != b) || (token[0] != a && token[1] == b)
            when {
                transposition -> {
                    // 两字换位：编辑距离 1，给略高的模糊分。
                    return (kind.fuzzyBase * 0.6f).toInt()
                }
                oneSubstitution -> {
                    // 单字对齐：显式校验编辑距离 ≤1（窗口内即 1 次替换），
                    // 且权重压到精确/前缀/包含之下，避免弱噪声挤掉精确命中。
                    val window = text.substring(start, start + 2)
                    if (damerauLevenshtein(token, window) <= 1) {
                        return (kind.fuzzyBase * 0.45f).toInt()
                    }
                }
            }
        }
        return 0
    }

    private fun fuzzyThreshold(tokenLength: Int): Float = when {
        tokenLength <= 3 -> 0.66f
        tokenLength <= 5 -> 0.70f
        tokenLength <= 8 -> 0.66f
        else -> 0.78f
    }

    /**
     * Best typo similarity between the query token and this field:
     * whole short field, individual words (English), or sliding CJK windows (Chinese).
     */
    private fun bestFuzzySimilarity(token: String, field: SearchField): Float {
        var best = 0f
        fun consider(candidate: String) {
            if (candidate.isEmpty()) return
            if (kotlin.math.abs(token.length - candidate.length) > 2) return
            val longest = maxOf(token.length, candidate.length)
            val similarity = 1f - damerauLevenshtein(token, candidate).toFloat() / longest
            if (similarity > best) best = similarity
        }
        consider(field.norm)
        if (field.words.size > 1 || field.words.firstOrNull() != field.norm) {
            field.words.forEach(::consider)
        }
        val hasNonAscii = token.any { it.code >= 128 }
        if (hasNonAscii && field.norm.length > token.length + 1) {
            val minSize = maxOf(1, token.length - 1)
            val maxSize = minOf(field.norm.length, token.length + 1)
            for (size in minSize..maxSize) {
                for (start in 0..field.norm.length - size) {
                    consider(field.norm.substring(start, start + size))
                }
            }
        }
        return best
    }

    /** Optimal string alignment distance: insertion/deletion/substitution + adjacent transposition = 1. */
    private fun damerauLevenshtein(a: String, b: String): Int {
        val m = a.length
        val n = b.length
        if (m == 0) return n
        if (n == 0) return m
        var prevPrev = IntArray(n + 1)
        var prev = IntArray(n + 1) { it }
        var curr = IntArray(n + 1)
        for (i in 1..m) {
            curr[0] = i
            for (j in 1..n) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                var value = minOf(curr[j - 1] + 1, prev[j] + 1, prev[j - 1] + cost)
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) {
                    value = minOf(value, prevPrev[j - 2] + cost)
                }
                curr[j] = value
            }
            val recycled = prevPrev
            prevPrev = prev
            prev = curr
            curr = recycled
        }
        return prev[n]
    }

    private fun isSubsequence(needle: String, haystack: String): Boolean {
        if (needle.isEmpty()) return true
        var matched = 0
        for (ch in haystack) {
            if (matched < needle.length && needle[matched] == ch) matched++
            if (matched == needle.length) return true
        }
        return false
    }

    private fun subsequenceSpan(needle: String, haystack: String): Int {
        var matched = 0
        var first = -1
        var last = -1
        for ((index, ch) in haystack.withIndex()) {
            if (matched < needle.length && needle[matched] == ch) {
                if (first < 0) first = index
                last = index
                matched++
                if (matched == needle.length) break
            }
        }
        return if (first < 0 || last < first) haystack.length else last - first + 1
    }

    fun byId(context: Context, id: String?): AppHelpEntry? =
        id?.let { target -> entries(context).firstOrNull { it.id == target } }
}