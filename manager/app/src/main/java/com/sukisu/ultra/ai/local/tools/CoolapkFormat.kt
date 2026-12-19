package com.sukisu.ultra.ai.local.tools

import com.sukisu.ultra.ai.local.CoolapkException
import com.sukisu.ultra.ai.local.CoolapkJson
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToInt

// 搜索/浏览类工具共用助手：响应信封解包、字段读取、HTML 清洗、时间格式化、
// 动态与评论的文本渲染、分页脚注、作者权威度评分。
// 单独成文的原因：8 个工具的输出口径必须完全一致，模型才能跨工具比较点赞数与时间。

// 单条动态正文输出上限（字符）。酷安长文可上万字，一次工具调用把几万字塞进上下文
// 既贵又会挤掉后续对话；超限时截断并标出“已截断”，需要全文再走 coolapk_feed_detail。
internal const val COOLAPK_FEED_CONTENT_MAX = 2000
// 评论正文上限（评论一般不长，阈值更低）
internal const val COOLAPK_REPLY_CONTENT_MAX = 800
// 单次输出评论条数上限（all_replies 能翻几百条，全塞进来会淹没正文）
internal const val COOLAPK_REPLY_MAX_ITEMS = 60
// 列表类接口的页大小（酷安 /v6/page/dataList 每页 10 条）
internal const val COOLAPK_PAGE_SIZE = 10
// 搜索接口每页约 20 条，与列表接口不同，判 has_more 时不能混用
internal const val COOLAPK_SEARCH_PAGE_SIZE = 20

/**
 * 列表场景（搜索结果、用户动态、首页流）单条正文上限。
 *
 * 用 [COOLAPK_FEED_CONTENT_MAX] 渲染 20 条搜索结果会产出上万字，
 * 一次工具调用就能吃掉模型的上下文；列表只保留能判断相关性的前几行。
 */
internal const val COOLAPK_LIST_CONTENT_MAX = 400
// 简介 / 标题 / 说明这类短字段的字符上限：接口字段长度不可控，不封顶会把上下文撑满
internal const val COOLAPK_FIELD_MAX = 200
// 页码硬上限：手机端翻不到这么深；但参数被写成 1e20 时 Int 会饱和成 Int.MAX_VALUE，
// 下一页 page+1 立刻溢出成负数，统一在这里封顶。
internal const val COOLAPK_PAGE_MAX = 1000
// 列表类工具单次输出的累计字符上限（coolapk_user_feeds 一次能收 10 页、100 条）。
// 单条 400 字 × 100 条约 5 万字符，一次调用就能把模型上下文吃光。
internal const val COOLAPK_LIST_TOTAL_MAX = 12_000
// 评论输出的累计字符上限：60 条评论 + 每条最多 3 条楼中楼，最坏能到 50 万字符。
internal const val COOLAPK_REPLY_TOTAL_MAX = 16_000
// 楼中楼内联条数与单条字符上限：只用来判断“有没有人接话”，不需要全文。
internal const val COOLAPK_SUB_REPLY_MAX_ITEMS = 3
internal const val COOLAPK_SUB_REPLY_CONTENT_MAX = 200
// 标题类字段的输出上限：接口里的 messageTitle 偶尔塞整段正文或长 HTML。
internal const val COOLAPK_TITLE_MAX = 200

// 一条动态（列表项或详情主体）。字段名对齐 Python 版 FeedModel，便于对照排查。
internal data class CoolapkFeedItem(
    val id: Long = 0L,
    val title: String = "",
    val content: String = "",
    val contentTruncated: Boolean = false,
    val feedType: String = "feed",
    val tag: String = "",
    val username: String = "",
    val uid: Long = 0L,
    val userLevel: Int = 0,
    val likeNum: Int = 0,
    val replyNum: Int = 0,
    val forwardNum: Int = 0,
    val readNum: Int = 0,
    val dateline: String = "",
    val device: String = "",
    val ipLocation: String = "",
    val images: List<String> = emptyList(),
    val postScore: Int = 0,
    val discussionRatio: Double = 0.0,
    val suspectedAd: Boolean = false,
    val shareUrl: String = "",
) {
    companion object {
        fun fromApi(o: JsonObject, contentLimit: Int = COOLAPK_FEED_CONTENT_MAX): CoolapkFeedItem {
            val user = CoolapkFormat.obj(o["userInfo"])
            val rawContent = CoolapkFormat.stripHtml(CoolapkFormat.str(o, "message"))
            val cut = CoolapkFormat.truncate(rawContent, contentLimit)
            val like = CoolapkFormat.int(o, "likenum")
            val reply = CoolapkFormat.int(o, "replynum")
            val forward = CoolapkFormat.int(o, "forwardnum")
            // 标题同样来自接口字符串，可能带 HTML 甚至整段正文：先清洗再按上限截断
            val rawTitle = CoolapkFormat.str(o, "messageTitle").ifEmpty { CoolapkFormat.str(o, "title") }
            val title = CoolapkFormat.truncate(CoolapkFormat.stripHtml(rawTitle), COOLAPK_TITLE_MAX).first
            return CoolapkFeedItem(
                id = CoolapkFormat.long(o, "id"),
                title = title,
                content = cut.first,
                contentTruncated = cut.second,
                feedType = CoolapkFormat.str(o, "feedType").ifEmpty { "feed" },
                tag = CoolapkFormat.field(CoolapkFormat.str(o, "tag")),
                username = CoolapkFormat.field(CoolapkFormat.str(user, "username")),
                uid = CoolapkFormat.long(user, "uid"),
                userLevel = CoolapkFormat.int(user, "level"),
                likeNum = like,
                replyNum = reply,
                forwardNum = forward,
                readNum = CoolapkFormat.int(o, "readNum"),
                dateline = CoolapkFormat.formatTime(CoolapkFormat.long(o, "dateline")),
                device = CoolapkFormat.field(CoolapkFormat.str(o, "deviceTitle")),
                ipLocation = CoolapkFormat.field(CoolapkFormat.str(o, "ipLocation")),
                images = CoolapkFormat.pics(o),
                postScore = CoolapkFormat.postScore(like, reply, forward),
                discussionRatio = CoolapkFormat.discussionRatio(like, reply),
                suspectedAd = CoolapkFormat.bool(o, "suspected_ad"),
                shareUrl = CoolapkFormat.str(o, "shareUrl"),
            )
        }
    }
}

// 一条评论（含楼中楼）
internal data class CoolapkReplyItem(
    val id: Long = 0L,
    val content: String = "",
    val contentTruncated: Boolean = false,
    val username: String = "",
    val uid: Long = 0L,
    val likeNum: Int = 0,
    val dateline: String = "",
    val isAuthor: Boolean = false,
    val replyCount: Int = 0,
    val replyTo: String = "",
    val links: List<String> = emptyList(),
    val subReplies: List<CoolapkReplyItem> = emptyList(),
    val matchKind: String = "",
) {
    companion object {
        fun fromApi(o: JsonObject): CoolapkReplyItem {
            val user = CoolapkFormat.obj(o["userInfo"])
            val rawMessage = CoolapkFormat.str(o, "message")
            val cut = CoolapkFormat.truncate(CoolapkFormat.stripHtml(rawMessage), COOLAPK_REPLY_CONTENT_MAX)
            val subs = ArrayList<CoolapkReplyItem>()
            CoolapkFormat.arr(o["replyRows"])?.forEach { node ->
                val sub = node as? JsonObject
                if (sub != null) subs.add(fromApi(sub))
            }
            return CoolapkReplyItem(
                id = CoolapkFormat.long(o, "id"),
                content = cut.first,
                contentTruncated = cut.second,
                username = CoolapkFormat.field(CoolapkFormat.str(user, "username")),
                uid = if (CoolapkFormat.long(user, "uid") != 0L) CoolapkFormat.long(user, "uid") else CoolapkFormat.long(o, "uid"),
                likeNum = CoolapkFormat.int(o, "likenum"),
                dateline = CoolapkFormat.formatTime(CoolapkFormat.long(o, "dateline")),
                isAuthor = CoolapkFormat.bool(o, "isFeedAuthor"),
                replyCount = CoolapkFormat.int(o, "replynum"),
                replyTo = CoolapkFormat.field(CoolapkFormat.str(o, "rusername")),
                links = CoolapkFormat.extractLinks(rawMessage.ifEmpty { cut.first }),
                subReplies = subs,
            )
        }
    }
}

// 一个用户（资料页、作者画像、搜索结果共用）
internal data class CoolapkUserItem(
    val uid: Long = 0L,
    val username: String = "",
    val bio: String = "",
    val level: Int = 0,
    val fansNum: Int = 0,
    val followNum: Int = 0,
    val feedNum: Int = 0,
    val verifyTitle: String = "",
    val regDate: String = "",
    val city: String = "",
    val gender: String = "",
) {
    companion object {
        fun fromApi(o: JsonObject): CoolapkUserItem = CoolapkUserItem(
            uid = CoolapkFormat.long(o, "uid"),
            username = CoolapkFormat.field(CoolapkFormat.str(o, "username")),
            bio = CoolapkFormat.stripHtml(CoolapkFormat.str(o, "bio")),
            level = CoolapkFormat.int(o, "level"),
            fansNum = CoolapkFormat.int(o, "fans"),
            followNum = CoolapkFormat.int(o, "follow"),
            feedNum = CoolapkFormat.int(o, "feed"),
            verifyTitle = CoolapkFormat.field(CoolapkFormat.str(o, "verifyTitle")),
            regDate = CoolapkFormat.formatTime(CoolapkFormat.long(o, "regdate")),
            city = CoolapkFormat.field(CoolapkFormat.str(o, "city")),
            gender = when (CoolapkFormat.int(o, "gender")) {
                1 -> "男"
                2 -> "女"
                else -> ""
            },
        )
    }
}

// 一个话题（搜索结果里 type=feedTopic 时出现）
internal data class CoolapkTopicItem(
    val id: Long = 0L,
    val title: String = "",
    val tag: String = "",
    val followNum: Int = 0,
    val commentNum: Int = 0,
    val description: String = "",
) {
    companion object {
        fun fromApi(o: JsonObject): CoolapkTopicItem = CoolapkTopicItem(
            id = CoolapkFormat.long(o, "id"),
            title = CoolapkFormat.field(CoolapkFormat.str(o, "title")),
            tag = CoolapkFormat.field(CoolapkFormat.str(o, "tag")).ifEmpty { CoolapkFormat.field(CoolapkFormat.str(o, "title")) },
            followNum = CoolapkFormat.int(o, "follownum"),
            commentNum = if (CoolapkFormat.int(o, "commentnum") != 0) CoolapkFormat.int(o, "commentnum") else CoolapkFormat.int(o, "newsnum"),
            description = CoolapkFormat.stripHtml(CoolapkFormat.str(o, "description")),
        )
    }
}

// 一个应用（搜索结果里 type=app 时出现）
internal data class CoolapkAppItem(
    val id: Long = 0L,
    val title: String = "",
    val packageName: String = "",
    val description: String = "",
    val followNum: Int = 0,
    val downloadNum: Int = 0,
    val version: String = "",
) {
    companion object {
        fun fromApi(o: JsonObject): CoolapkAppItem = CoolapkAppItem(
            id = CoolapkFormat.long(o, "id"),
            title = CoolapkFormat.field(CoolapkFormat.str(o, "title")),
            // 包名三套字段：搜索结果是 pkgname，应用详情（/v6/apk/detail）用 apkname，旧接口还有 apkname2
            packageName = CoolapkFormat.str(o, "pkgname")
                .ifEmpty { CoolapkFormat.str(o, "apkname") }
                .ifEmpty { CoolapkFormat.str(o, "apkname2") },
            // 简介同样是 HTML 片段：详情页会把整段富文本塞进 description
            description = CoolapkFormat.stripHtml(
                CoolapkFormat.str(o, "description")
                    .ifEmpty { CoolapkFormat.str(o, "keywords") }
                    .ifEmpty { CoolapkFormat.str(o, "subtitle") }
            ),
            followNum = CoolapkFormat.int(o, "followNum")
                .let { if (it != 0) it else CoolapkFormat.int(o, "follownum") },
            downloadNum = if (CoolapkFormat.int(o, "downloadCount") != 0) CoolapkFormat.int(o, "downloadCount") else CoolapkFormat.int(o, "downloadnum"),
            // 版本：详情接口给 apkversionname 与 version，搜索给 versionName
            version = CoolapkFormat.field(
                CoolapkFormat.str(o, "versionName")
                    .ifEmpty { CoolapkFormat.str(o, "apkversionname") }
                    .ifEmpty { CoolapkFormat.str(o, "version") }
            ),
        )
    }
}

internal object CoolapkFormat {

    // ---- 响应信封 ----

    // 酷安正常响应是 {"data": ...}，少数接口（搜索、话题动态）顶层直接就是数组。
    // 这里两种形态都能吃：顶层有 data 键就取 data，否则原样返回。
    fun dataOf(raw: String): JsonElement {
        val root = CoolapkJson.parse(raw)
        if (root is JsonObject && root.containsKey("data")) {
            return root["data"] ?: JsonObject(emptyMap())
        }
        return root
    }

    fun obj(el: JsonElement?): JsonObject? = el as? JsonObject

    fun arr(el: JsonElement?): JsonArray? = el as? JsonArray

    // 下面三个取值函数统一委托 CoolapkJson：那边已经处理了数字串、12.0 这类小数形态与 JsonNull，
    // 这里只负责把 null 换成渲染用的默认值，避免两套实现慢慢漂移。
    fun str(o: JsonObject?, key: String): String = CoolapkJson.str(o, key) ?: ""

    fun long(o: JsonObject?, key: String): Long = CoolapkJson.long(o, key) ?: 0L

    fun int(o: JsonObject?, key: String): Int = CoolapkJson.int(o, key) ?: 0

    /**
     * 布尔字段保留独立实现：CoolapkJson.bool 用 booleanOrNull，只认 JSON 布尔值，
     * 而酷安部分接口（例如 suspected_ad）给的是 "1"/"0" 字符串，这里要一起兼容。
     */
    fun bool(o: JsonObject?, key: String): Boolean {
        if (o == null) return false
        val p = o[key] as? JsonPrimitive ?: return false
        val text = p.content.trim().lowercase()
        return text == "true" || text == "1"
    }

    // 图片数组：可能是 JSON 数组，也可能是被转义成字符串的数组，还可能是单图单值。
    // 三种形态都在这里收口，避免每个工具各写一遍还写歪。
    fun pics(o: JsonObject): List<String> {
        val el = o["picArr"] ?: o["pic"] ?: return emptyList()
        if (el is JsonArray) {
            return el.mapNotNull { node -> (node as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() } }
        }
        if (el is JsonPrimitive) {
            val raw = el.content.trim()
            if (raw.isEmpty()) return emptyList()
            if (raw.startsWith("[")) {
                val parsed = runCatching { CoolapkJson.parse(raw) }.getOrNull()
                if (parsed is JsonArray) {
                    return parsed.mapNotNull { node -> (node as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() } }
                }
                return emptyList()
            }
            return listOf(raw)
        }
        return emptyList()
    }

    // ---- 文本清洗 ----

    // 评论与正文都是 HTML。清洗顺序很关键：必须先把实体还原，再剥标签。
    // 反过来（先剥标签、后解实体）时 &lt;script&gt; 会被还原成真标签，
    // 工具输出里就出现可执行 HTML，模型也会把它当结构而不是正文。
    // 做法：换行标签先换行 → 解实体 → 循环剥标签直到稳定（实体可能套多层）→ 过滤控制字符 → 输出前转义尖括号。
    fun stripHtml(html: String): String {
        if (html.isEmpty()) return ""
        var text = html.replace(Regex("<br[^>]*>", RegexOption.IGNORE_CASE), "\n")
        text = text.replace(Regex("</p[^>]*>", RegexOption.IGNORE_CASE), "\n")
        // 先解实体：&amp;lt; 这类两层写法还原一次还可能留下标签，所以下面要循环剥
        text = unescapeEntities(text)
        var previous: String
        do {
            previous = text
            text = text.replace(Regex("<[^>]+>"), " ")
        } while (text != previous)
        text = text.replace(Regex("[ \t\u00A0]+"), " ")
        // 控制字符（保留换行与制表）会让输出变成不可见乱码，统一去掉
        text = text.filter { ch -> ch == '\n' || ch == '\t' || ch.code >= 0x20 }
        val lines = text.split('\n').map { it.trim() }.filter { it.isNotEmpty() }
        // 输出前转义，残留的 < > & 只会作为正文出现，不再被下游当成标签
        return escapeAngles(lines.joinToString("\n"))
    }

    // 只转义尖括号与 &，不动中文与 emoji：工具输出进入模型上下文，安全性比可读性优先
    private fun escapeAngles(text: String): String {
        if (text.isEmpty()) return text
        val sb = StringBuilder(text.length + 16)
        for (ch in text) {
            when (ch) {
                '<' -> sb.append("&lt;")
                '>' -> sb.append("&gt;")
                '&' -> sb.append("&amp;")
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun unescapeEntities(input: String): String {
        var text = input
        text = text.replace("&nbsp;", " ")
        text = text.replace("&lt;", "<")
        text = text.replace("&gt;", ">")
        text = text.replace("&quot;", "\"")
        text = text.replace("&#39;", "'")
        text = text.replace("&apos;", "'")
        text = text.replace("&amp;", "&")
        val dec = Regex("&#([0-9]+);")
        text = dec.replace(text) { m -> codePoint(m.groupValues[1].toIntOrNull()) }
        val hex = Regex("&#[xX]([0-9a-fA-F]+);")
        text = hex.replace(text) { m -> codePoint(m.groupValues[1].toIntOrNull(16)) }
        return text
    }

    private fun codePoint(value: Int?): String {
        if (value == null || value <= 0) return ""
        return runCatching { String(Character.toChars(value)) }.getOrDefault("")
    }

    /**
     * 按字符数截断，返回（文本，是否截断）。limit<=0 表示不限制。
     *
     * 截断点落在代理对（emoji、部分生僻字）中间时向前退一位：
     * 只切一半会得到一个孤立的高代理，后续 UTF-8 编码变成 U+FFFD，模型看到的就是乱码。
     */
    fun truncate(text: String, limit: Int): Pair<String, Boolean> {
        if (limit <= 0 || text.length <= limit) return text to false
        var end = limit
        if (end > 0 && Character.isHighSurrogate(text[end - 1])) end -= 1
        return (text.substring(0, end).trimEnd() + "…") to true
    }

    // 归一化：去空白、井号与下划线并转小写。“小米15 Ultra”与“#小米15Ultra#”视为同一个词。
    fun normalizeKey(s: String?): String {
        if (s.isNullOrEmpty()) return ""
        val sb = StringBuilder(s.length)
        for (ch in s) {
            when {
                ch.isWhitespace() -> Unit
                ch == '#' || ch == '＃' || ch == '_' -> Unit
                else -> sb.append(ch.lowercaseChar())
            }
        }
        return sb.toString()
    }

    /**
     * 脱敏：只留前 2 位与末 2 位；太短就整体打码，避免把 uid / 设备标识直接写进模型上下文。
     * login_status 与 doctor 统一走这份口径（P3-26）。
     */
    fun maskSecret(value: String): String {
        val text = value.trim()
        if (text.isEmpty()) return "空"
        if (text.length <= 6) return text.take(1) + "***"
        return text.take(2) + "***" + text.takeLast(2)
    }

    // 从评论/正文里抽网盘与仓库链接。酷安把 & 转义成 &amp;，先还原再剥尾部标点，
    // 否则 https://x/a?pwd=1&amp;y=2 会被截成 ?pwd=1。
    fun extractLinks(text: String): List<String> {
        if (text.isEmpty()) return emptyList()
        val out = LinkedHashSet<String>()
        for (m in LINK_REGEX.findAll(text)) {
            var url = m.value
            url = url.replace("&amp;", "&")
            url = url.trimEnd(')', '.', ',', '，', '。', '、', '"', '\'')
            if (url.isNotEmpty()) out.add(url)
        }
        return out.toList()
    }

    private val LINK_REGEX = Regex(
        "https?://[^ \"'<>]+" +
            "|(?:(?:wwl\\.|[a-z0-9-]+\\.)?(?:pan\\.quark|pan\\.baidu|aliyundrive|alipan|123pan|" +
            "mega\\.nz|cloud\\.189|caiyun\\.139|drive\\.uc|github\\.com|gitee\\.com|lanzou[a-z]*\\.[a-z]+))[^ \"'<>]*",
        RegexOption.IGNORE_CASE,
    )

    // ---- 时间 ----

    // 酷安 dateline 是东八区 Unix 秒。固定 +08:00 偏移，不依赖手机本地时区，
    // 输出与 Python 版一致的 ISO8601（如 2023-11-15T06:13+08:00）。
    fun formatTime(seconds: Long): String {
        if (seconds <= 0L) return ""
        return runCatching {
            val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm", Locale.US)
            fmt.timeZone = TimeZone.getTimeZone("GMT+08:00")
            fmt.format(Date(seconds * 1000L)) + "+08:00"
        }.getOrDefault("")
    }

    // ---- 质量评分（对齐 Python scoring.py）----

    fun postScore(likeNum: Int, replyNum: Int, forwardNum: Int): Int =
        likeNum + replyNum * 3 + forwardNum * 2

    fun discussionRatio(likeNum: Int, replyNum: Int): Double {
        if (likeNum <= 0) return 0.0
        return (replyNum * 100.0 / likeNum).roundToInt() / 100.0
    }

    fun authorTier(level: Int, fansNum: Int): String = when {
        fansNum >= 30000 && level >= 10 -> "top"
        fansNum >= 10000 && level >= 8 -> "expert"
        fansNum >= 1000 && level >= 5 -> "active"
        else -> "normal"
    }

    fun tierLabel(tier: String): String = when (tier) {
        "top" -> "领域顶流"
        "expert" -> "该领域大佬"
        "active" -> "活跃创作者"
        else -> "普通用户"
    }

    private val EXPERTISE_KEYWORDS = linkedMapOf(
        "解锁/Root" to listOf("解锁", "bl", "bootloader", "root", "提权", "magisk", "面具"),
        "刷机/救砖" to listOf("刷机", "rom", "固件", "线刷", "9008", "救砖", "刷入", "降级"),
        "模块/内核" to listOf("模块", "lsposed", "kernelsu", "sukisu", "内核", "kernel", "框架"),
        "美化/主题" to listOf("美化", "主题", "状态栏", "字体", "图标", "壁纸"),
        "省电/性能" to listOf("省电", "续航", "性能", "调度", "温控", "功耗", "充电"),
    )

    // 从 bio 与帖子文本推断专长领域，最多 3 个。纯关键词计数，零外部依赖。
    fun inferExpertise(bio: String, texts: List<String>): List<String> {
        val corpus = StringBuilder(bio)
        for (t in texts) {
            if (t.isEmpty()) continue
            corpus.append('\n').append(t.take(600))
        }
        val blob = corpus.toString().lowercase()
        if (blob.isBlank()) return emptyList()
        val hits = ArrayList<Pair<Int, String>>()
        for ((field, words) in EXPERTISE_KEYWORDS) {
            var count = 0
            for (w in words) {
                var idx = blob.indexOf(w)
                while (idx >= 0) {
                    count++
                    idx = blob.indexOf(w, idx + w.length)
                }
            }
            if (count > 0) hits.add(count to field)
        }
        hits.sortWith(compareByDescending<Pair<Int, String>> { it.first }.thenBy { it.second })
        return hits.take(3).map { it.second }
    }

    fun authorTierText(user: CoolapkUserItem, posts: List<String>): String {
        val tier = authorTier(user.level, user.fansNum)
        val sb = StringBuilder()
        sb.append("作者画像 ").append(user.username.ifEmpty { "（无昵称）" }).append("（uid=").append(user.uid).append("）\n")
        sb.append("分级 ").append(tier).append("（").append(tierLabel(tier)).append("）")
        sb.append(" · 专家 ").append(if (tier == "top" || tier == "expert") "是" else "否")
        sb.append(" · 精发度 ").append(if (user.feedNum > 0) user.fansNum / user.feedNum else 0)
        sb.append(" 粉/帖\n")
        val expertise = inferExpertise(user.bio, posts)
        sb.append("专长 ").append(if (expertise.isEmpty()) "（未识别）" else expertise.joinToString("、")).append('\n')
        return sb.toString()
    }

    // ---- 数字与链接 ----

    // 大数字更易读：1.4万 / 12.3万。模型也会据此判断体量。
    fun count(value: Int): String {
        if (value < 10000) return value.toString()
        return String.format(Locale.US, "%.1f万", value / 10000.0)
    }

    fun feedUrl(id: Long): String = "https://www.coolapk.com/feed/" + id

    fun userUrl(uid: Long): String = "https://www.coolapk.com/u/" + uid

    // 把多行文本压成单行，列表场景用：多行正文会把一条动态撑成十几行。
    fun oneLine(text: String): String {
        if (text.isEmpty()) return ""
        return text
            .replace('\r', ' ')
            .replace('\n', ' ')
            .replace('\t', ' ')
            .replace(Regex(" {2,}"), " ")
            .trim()
    }

    /**
     * 单行字段清洗：昵称、机型、IP 属地、认证名、城市、标签都来自接口字符串。
     *
     * 它们会被拼进「作者 昵称(uid=1)」这类行里，若原样带换行或 HTML，
     * 模型看到的就是一条被伪造的新行（例如昵称里塞「换行 + 赞 99999」）。
     * 渲染前统一在这里去标签、压单行。
     */
    fun field(text: String): String = oneLine(stripHtml(text))

    /** 短字段统一清洗：去 HTML、压单行、按 [COOLAPK_FIELD_MAX] 封顶，避免超长简介/说明撑上下文（P3-31） */
    fun fieldLine(text: String): String = truncate(oneLine(stripHtml(text)), COOLAPK_FIELD_MAX).first

    // ---- 渲染：动态 ----

    fun feedBlock(index: Int, feed: CoolapkFeedItem, contentLimit: Int): String {
        val sb = StringBuilder()
        val head = feed.title.ifEmpty { "（无标题）" }
        sb.append(index).append(". ").append(oneLine(head)).append('\n')
        sb.append("   作者 ").append(feed.username.ifEmpty { "匿名" }).append("(uid=").append(feed.uid).append(')')
        if (feed.userLevel > 0) sb.append(" Lv").append(feed.userLevel)
        if (feed.dateline.isNotEmpty()) sb.append(" · ").append(feed.dateline)
        if (feed.device.isNotEmpty()) sb.append(" · ").append(feed.device)
        if (feed.ipLocation.isNotEmpty()) sb.append(" · IP ").append(feed.ipLocation)
        sb.append('\n')
        sb.append("   赞 ").append(feed.likeNum).append(" 评 ").append(feed.replyNum)
        sb.append(" 转 ").append(feed.forwardNum).append(" 热度 ").append(feed.postScore)
        sb.append(" 讨论比 ").append(feed.discussionRatio)
        if (feed.tag.isNotEmpty()) sb.append(" · #").append(feed.tag).append('#')
        if (feed.suspectedAd) sb.append(" · [疑似广告]")
        sb.append('\n')
        val body = truncate(oneLine(feed.content), contentLimit)
        if (body.first.isNotEmpty()) sb.append("   正文 ").append(body.first).append('\n')
        if (feed.images.isNotEmpty()) {
            sb.append("   图片 ").append(feed.images.size).append(" 张")
            // 附前 2 张直链：模型可直接拿去调 coolapk_read_image，不必先猜 URL
            val shown = minOf(2, feed.images.size)
            for (i in 0 until shown) sb.append('\n').append("     - ").append(feed.images[i])
            if (feed.images.size > shown) {
                sb.append('\n').append("     …（另有 ").append(feed.images.size - shown).append(" 张）")
            }
            sb.append('\n')
        }
        sb.append("   链接 ").append(feedUrl(feed.id)).append('\n')
        return sb.toString()
    }

    fun feedListText(items: List<CoolapkFeedItem>, contentLimit: Int): String =
        feedListTextLimited(items, contentLimit, 0).first

    /**
     * 列表渲染 + 累计字符预算，返回（文本，实际输出条数）。
     *
     * 列表类工具一次最多收 10 页、100 条，单条 400 字就是 5 万字符；
     * 这里累计到 [totalLimit]（<=0 表示不限制）就停，并把剩余条数写进输出。
     * 调用方拿到实际输出条数，可以在分页脚注里同步说明被截断的事实。
     */
    fun feedListTextLimited(items: List<CoolapkFeedItem>, contentLimit: Int, totalLimit: Int): Pair<String, Int> {
        if (items.isEmpty()) return "" to 0
        val sb = StringBuilder()
        var shown = 0
        for ((i, item) in items.withIndex()) {
            val block = feedBlock(i + 1, item, contentLimit)
            // 首条永远输出（否则会返回空列表）；之后累计超预算就停，不切半条
            if (shown > 0 && totalLimit > 0 && sb.length + block.length > totalLimit) break
            sb.append(block)
            shown++
        }
        if (shown < items.size) {
            sb.append("  …已按 ").append(totalLimit).append(" 字符预算输出前 ").append(shown)
            sb.append(" 条，另有 ").append(items.size - shown).append(" 条未输出（可用 page 翻页或减小 pages 再取）。\n")
        }
        return sb.toString() to shown
    }

    // ---- 渲染：评论 ----

    fun replyBlock(index: Int, reply: CoolapkReplyItem): String {
        val sb = StringBuilder()
        sb.append("  [").append(index).append("] ").append(reply.username.ifEmpty { "匿名" })
        sb.append("(uid=").append(reply.uid).append(')')
        if (reply.isAuthor) sb.append(" 【楼主】")
        if (reply.likeNum > 0) sb.append(" 赞 ").append(reply.likeNum)
        if (reply.dateline.isNotEmpty()) sb.append(" · ").append(reply.dateline)
        if (reply.replyTo.isNotEmpty()) sb.append(" 回复 @").append(reply.replyTo)
        if (reply.matchKind == "comment") sb.append(" ★关键词命中")
        if (reply.matchKind == "sub_reply") sb.append(" ★关键词命中于楼中楼")
        sb.append('\n')
        if (reply.content.isNotEmpty()) {
            for (line in reply.content.split('\n')) sb.append("      ").append(line).append('\n')
        }
        if (reply.contentTruncated) sb.append("      （评论正文已截断）\n")
        if (reply.links.isNotEmpty()) sb.append("      链接 ").append(reply.links.joinToString(" ")).append('\n')
        if (reply.subReplies.isNotEmpty()) {
            sb.append("      楼中楼 ").append(reply.subReplies.size).append(" 条")
            if (reply.replyCount > reply.subReplies.size) sb.append("（共 ").append(reply.replyCount).append(" 条，未取全）")
            sb.append('\n')
            // 楼中楼只用来判断“有没有人接话”，不需要全文：
            // 每条只留前 3 条、每条 200 字。否则 60 条评论、每条 10 层楼中楼能写出 50 万字符。
            val inlineSubs = reply.subReplies.take(COOLAPK_SUB_REPLY_MAX_ITEMS)
            for (sub in inlineSubs) {
                sb.append("      - ").append(sub.username.ifEmpty { "匿名" })
                if (sub.isAuthor) sb.append(" 【楼主】")
                if (sub.likeNum > 0) sb.append(" 赞 ").append(sub.likeNum)
                if (sub.replyTo.isNotEmpty()) sb.append(" 回复 @").append(sub.replyTo)
                sb.append("：").append(truncate(oneLine(sub.content), COOLAPK_SUB_REPLY_CONTENT_MAX).first).append('\n')
                if (sub.links.isNotEmpty()) sb.append("        链接 ").append(sub.links.joinToString(" ")).append('\n')
            }
            if (reply.subReplies.size > inlineSubs.size) {
                sb.append("      …（其余 ").append(reply.subReplies.size - inlineSubs.size).append(" 条楼中楼未内联）\n")
            }
        } else if (reply.replyCount > 0) {
            sb.append("      楼中楼 ").append(reply.replyCount).append(" 条（未内联，可开 expand_sub_replies）\n")
        }
        return sb.toString()
    }

    /**
     * 评论列表渲染 + 累计字符预算（[charLimit]，<=0 表示不限制）。
     *
     * 单条评论 800 字、最多 60 条，加上楼中楼最坏能到 50 万字符，
     * 一次 feed_detail 就能把模型上下文顶爆。这里边拼边算，超预算就停，
     * 并在末尾说明“输出了多少条、还有多少条没输出”。
     */
    fun replyListText(items: List<CoolapkReplyItem>, charLimit: Int = COOLAPK_REPLY_TOTAL_MAX): String {
        if (items.isEmpty()) return ""
        val sb = StringBuilder()
        var shown = 0
        for ((i, item) in items.withIndex()) {
            val block = replyBlock(i + 1, item)
            // 预算按“整条”判断：半条评论比没有评论更容易误导模型；首条永远输出
            if (shown > 0 && charLimit > 0 && sb.length + block.length > charLimit) break
            sb.append(block)
            shown++
        }
        if (shown < items.size) {
            sb.append("  …已按 ").append(charLimit).append(" 字符预算输出前 ").append(shown)
            sb.append(" 条评论，另有 ").append(items.size - shown).append(" 条未输出（可缩小 reply_page 或用关键词过滤）。\n")
        }
        return sb.toString()
    }

    // ---- 渲染：用户与其它条目 ----

    fun userBlock(user: CoolapkUserItem): String {
        val sb = StringBuilder()
        sb.append("用户 ").append(user.username.ifEmpty { "（无昵称）" })
        sb.append("（uid=").append(user.uid).append("）\n")
        sb.append("等级 Lv").append(user.level)
        sb.append(" · 粉丝 ").append(count(user.fansNum))
        sb.append(" · 关注 ").append(count(user.followNum))
        sb.append(" · 动态 ").append(count(user.feedNum))
        if (user.verifyTitle.isNotEmpty()) sb.append(" · 认证 ").append(user.verifyTitle)
        sb.append('\n')
        val extras = ArrayList<String>()
        if (user.regDate.isNotEmpty()) extras.add("注册 " + user.regDate)
        if (user.city.isNotEmpty()) extras.add("城市 " + user.city)
        if (user.gender.isNotEmpty()) extras.add("性别 " + user.gender)
        if (extras.isNotEmpty()) sb.append(extras.joinToString(" · ")).append('\n')
        if (user.bio.isNotEmpty()) sb.append("简介：").append(fieldLine(user.bio)).append('\n')
        sb.append("主页 ").append(userUrl(user.uid)).append('\n')
        return sb.toString()
    }

    fun topicBlock(topic: CoolapkTopicItem): String {
        val sb = StringBuilder()
        sb.append("话题 #").append(topic.tag.ifEmpty { topic.title }).append('#')
        sb.append("（id=").append(topic.id).append("）\n")
        if (topic.title.isNotEmpty()) sb.append("标题 ").append(fieldLine(topic.title)).append('\n')
        sb.append("关注 ").append(count(topic.followNum)).append(" · 讨论 ").append(count(topic.commentNum)).append('\n')
        if (topic.description.isNotEmpty()) sb.append("说明 ").append(fieldLine(topic.description)).append('\n')
        return sb.toString()
    }

    fun appBlock(app: CoolapkAppItem): String {
        val sb = StringBuilder()
        sb.append("应用 ").append(app.title.ifEmpty { "（无名称）" }).append('\n')
        sb.append("包名 ").append(app.packageName.ifEmpty { "（未知）" })
        if (app.version.isNotEmpty()) sb.append(" · 版本 ").append(app.version)
        sb.append(" · 关注 ").append(count(app.followNum))
        sb.append(" · 下载 ").append(count(app.downloadNum)).append('\n')
        if (app.description.isNotEmpty()) sb.append("简介 ").append(fieldLine(app.description)).append('\n')
        // 包名可直接拼出详情页：模型据此给用户可点的链接，不必再猜
        if (app.packageName.isNotEmpty()) {
            sb.append("链接 https://www.coolapk.com/apk/").append(app.packageName).append('\n')
        }
        return sb.toString()
    }

    // ---- 分页与错误 ----

    // 全项目唯一的分页脚注实现（搜索与杂项工具都走这里）。
    // hasMore 优先：接口明确给了 hasMore/isEnd/nextPage 就照它说；没给就只报告条数并如实说“不知道到底了没有”，
    // 绝不用“本页不满”断言末页——fromFeedAuthor / popular 这类端点会恒定提前停。
    // 传进来的 filled 必须是接口原始条数（不是关键词过滤后的条数）。
    fun pagingFooter(
        page: Int,
        filled: Int,
        size: Int,
        hasMore: Boolean? = null,
        argName: String = "page",
    ): String {
        if (size <= 0) return "分页提示：本服务已关闭分页建议。"
        // page 是 Int，page=Int.MAX_VALUE 时 page+1 会溢出成负数；
        // 页码也有硬上限 COOLAPK_PAGE_MAX，到顶就明确提示换检索条件，别再给假页码。
        val capped = page >= COOLAPK_PAGE_MAX
        val capNote = "已到页码上限 " + COOLAPK_PAGE_MAX + "，请改用关键词或其它筛选条件。"
        return when (hasMore) {
            true -> if (capped) { "分页：本页 " + filled + " 条，接口标记还有下一页；" + capNote }
                else { "分页：本页 " + filled + " 条，接口标记还有下一页，下一页用 " + argName + "=" + (page + 1) + "。" }
            false -> "分页：本页 " + filled + " 条，接口标记已无下一页。"
            null -> if (capped) { "分页：本页 " + filled + " 条；" + capNote }
                else { "分页：本页 " + filled + " 条；接口没给是否到底的标记，可继续用 " + argName + "=" + (page + 1) + " 翻页确认是否到底。" }
        }
    }

    // 空搜索结果的解释：区分“酷安没有”“被严格过滤掉”“只剩广告位”三种原因。
    // 只说“没搜到”会让模型误判成社区没有这个内容。
    fun searchEmptyHint(rawCount: Int, keywordFiltered: Int, keyword: String): String {
        if (keywordFiltered > 0) {
            return "酷安返回 " + rawCount + " 条，其中 " + keywordFiltered +
                " 条因关键词严格匹配被过滤；可设 strict=false 看原始结果，或把「" + keyword +
                "」拆成更短的词后重试。"
        }
        if (rawCount > 0) {
            return "酷安返回 " + rawCount + " 条但没有可用帖子（多为卡片或广告位），与 strict 无关；请换页码或换个更通用的关键词。"
        }
        return "酷安没有搜到「" + keyword + "」：换更通用的说法，或先用 coolapk_search 的 type=feedTopic 查话题名。"
    }

    // 统一错误文案：协议层会把异常变成 isError，但友好中文文案对模型更可用。
    // 除了「哪里错了」，这里再给一句「接下来该做什么」：错误分类不同，下一步差异很大，
    // 模型自己猜很容易把「等冷却」猜成「去重新登录」，白让用户折腾一遍。
    fun failText(e: Throwable): String {
        if (e is CoolapkException) {
            val kind = e.kind.ifBlank { "api" }
            val sb = StringBuilder("调用失败：")
            sb.append(kind).append(" — ").append(e.message ?: "未知错误")
            if (e.errorCode != -1) sb.append("（code=").append(e.errorCode).append("）")
            val retry = e.retryAfter
            if (retry != null) sb.append("，建议 ").append(retry).append(" 秒后重试")
            sb.append("\n下一步：").append(nextActionText(e))
            return sb.toString()
        }
        val name = e.javaClass.simpleName ?: "未知异常"
        return "调用失败：internal — " + name + "：" + (e.message ?: "无详细信息")
    }

    /**
     * 按错误分类给一句可执行的下一步。
     *
     * 自带 [CoolapkException.nextAction] 的优先用它（调用点更清楚当时缺什么）；
     * 其余的按 kind 给通用建议，宁可保守也不要让模型把「风控」误判成「重新登录」。
     */
    fun nextActionText(e: CoolapkException): String = e.nextAction
        ?: if (e.challenge != null) {
            "这次需要过一次人机验证：调用 coolapk_captcha（action=start）让用户「完成验证」；" +
                "验过之后原样重试本请求即可，端点冷却会自动解除。"
        } else {
            when (e.kind) {
                CoolapkException.KIND_CAPTCHA ->
                    "端点正在验证码冷却期，先别重复调用：等冷却结束后原样重试；" +
                        "反复出现就运行 coolapk_doctor，看登录态与设备码来源是否正常。"
                CoolapkException.KIND_RISK ->
                    "告诉用户等 1~2 分钟再试；风控通常与登录态无关，不要让用户重新导入 Cookie；" +
                        "持续出现再运行 coolapk_doctor。"
                CoolapkException.KIND_AUTH_EXPIRED ->
                    "到「设置 - AI 助手 - 酷安」点「一键就绪」重新读取本机酷安登录态，或粘贴新的 Cookie，然后重试。"
                CoolapkException.KIND_CONFIG ->
                    "到「设置 - AI 助手 - 酷安」点「一键就绪」补齐设备码与签名材料；" +
                        "签名材料已随包内置，通常不再需要 root 提取。"
                CoolapkException.KIND_NETWORK ->
                    "检查网络或代理是否可用（本机酷安工具走的是设备自己的网络），然后原样重试。"
                CoolapkException.KIND_TRANSIENT -> "服务端临时故障，等一会儿原样重试，不必改参数。"
                CoolapkException.KIND_PARSE ->
                    "接口返回的不是 JSON（多是风控页或网关错误页）：稍后重试；把原文交给用户能帮他判断是不是网络被劫持。"
                CoolapkException.KIND_API ->
                    if (e.errorCode == -415) {
                        "让用户到「设置 - AI 助手 - 酷安」重新生成设备码，然后重试。"
                    } else {
                        "核对参数后重试；不确定就先跑 coolapk_doctor 看登录态与设备码。"
                    }
                else -> "原样重试；连续失败时运行 coolapk_doctor 排查。"
            }
        }

    // ---- 输入解析 ----

    // 帖子 ID 解析：只接受纯数字或 /feed/<id> 链接路径；不再从整段分享文案里抓任意长数字串，
    // 避免误取版本号、时间戳（P3-32）。
    fun extractFeedId(input: String): Long? {
        val text = input.trim()
        if (text.isEmpty()) return null
        text.toLongOrNull()?.let { if (it > 0L) return it }
        Regex("/feed/([0-9]{3,})").find(text)?.groupValues?.getOrNull(1)?.toLongOrNull()?.let { return it }
        return null
    }

    // 解析动态列表：只收真实动态。酷安列表会混入 entityType=card 的运营卡片
    // （“优质图文”等），也会混进 product / topic / user / ad 这类非动态实体，
    // 它们的 id 常为 0，直接渲染会得到 id=0、链接 /feed/0 的幽灵条目。
    // 卡片里内嵌的 feed 子项照常展开，与 Python 版同口径。
    // 返回（动态数组，接口本页原始条数，被过滤掉的条数）：
    // 原始条数用来判 has_more；过滤条数单独带出去，接口一改版就能从差额里发现。
    fun parseFeedList(el: JsonElement?): Triple<List<JsonObject>, Int, Int> {
        val array = el as? JsonArray ?: return Triple(emptyList(), 0, 0)
        val fill = array.size
        val items = ArrayList<JsonObject>(fill)
        var dropped = 0
        for (node in array) {
            val o = node as? JsonObject ?: continue
            if (str(o, "entityType") == "card") {
                arr(o["entities"])?.forEach { sub ->
                    val so = sub as? JsonObject
                    if (so != null && isFeedEntity(so)) items.add(so) else dropped++
                }
                continue
            }
            if (!isFeedEntity(o)) {
                dropped++
                continue
            }
            items.add(o)
        }
        return Triple(items, fill, dropped)
    }

    // 已知的非动态实体：商品、话题、用户、广告位、应用条目。即便带 id 也不是动态。
    private val NON_FEED_TYPES = setOf("product", "topic", "user", "ad", "app", "apk")

    // 真实动态判定：entityType=feed 且 id>0 才算；没给类型的老接口按 id>0 判；
    // 具名非动态实体直接拒绝；id<=0 一律拒绝（拼不出有效链接，就是假动态）。
    private fun isFeedEntity(o: JsonObject): Boolean {
        val type = str(o, "entityType").lowercase(Locale.US)
        if (type.isNotEmpty()) {
            if (type == "feed") return long(o, "id") > 0L
            if (NON_FEED_TYPES.contains(type)) return false
        }
        return long(o, "id") > 0L
    }
}

// 工具参数读取：MCP 客户端可能把数字参数发成字符串，这里统一宽松解析。
// JsonNull 也是 JsonPrimitive（content 恒为字符串 "null"），必须单独判掉：
// 否则客户端显式传 "page": null 会被读成字符串 "null"，再被解析成 0 或默认值。
internal object CoolapkArgs {
    fun str(o: JsonObject, key: String, def: String = ""): String {
        val p = o[key] as? JsonPrimitive ?: return def
        if (p is JsonNull) return def
        val text = p.content
        return if (text.isEmpty()) def else text
    }

    fun int(o: JsonObject, key: String, def: Int): Int {
        val p = o[key] as? JsonPrimitive ?: return def
        if (p is JsonNull) return def
        val text = p.content.trim()
        if (text.isEmpty()) return def
        text.toIntOrNull()?.let { return it }
        // 1e20 这类超大数字直接 toInt() 会饱和成 Int.MAX_VALUE，翻页时 page+1 立刻溢出成负数；
        // 超出 Int 范围就当作非法参数退回默认值，让调用方用默认页码重来
        val asDouble = text.toDoubleOrNull() ?: return def
        if (asDouble.isNaN()) return def
        if (asDouble > Int.MAX_VALUE.toDouble() || asDouble < Int.MIN_VALUE.toDouble()) return def
        return asDouble.toInt()
    }

    fun bool(o: JsonObject, key: String, def: Boolean): Boolean {
        val p = o[key] as? JsonPrimitive ?: return def
        if (p is JsonNull) return def
        return when (p.content.trim().lowercase()) {
            "true", "1" -> true
            "false", "0" -> false
            else -> def
        }
    }
}

// 搜索结果后处理：卡片剔除、按 id 与“同作者 + 相同正文开头”去重、疑似广告标记、
// 严格关键词过滤。酷安搜索按时间偏向排序且不剔除推广内容，不洗一遍结果质量很差。
// 只做标记与过滤，不改变原始数据语义。
internal object CoolapkSearchFilter {

    private val AD_PATTERNS = listOf(
        "秒解bl", "远程解锁", "远程root", "远程秒解",
        "刷root+", "降级+5", "刷官改", "过环境", "解锁bl锁",
    )
    private const val AD_KEY = "suspected_ad"

    internal data class Meta(
        val keyword: String = "",
        val strict: Boolean = false,
        val rawCount: Int = 0,
        val cardsRemoved: Int = 0,
        val duplicatesRemoved: Int = 0,
        val keywordFiltered: Int = 0,
        val suspectedAds: Int = 0,
        val resultCount: Int = 0,
    )

    internal data class Outcome(val items: List<JsonObject>, val meta: Meta)

    fun filter(input: List<JsonObject>, keyword: String, strict: Boolean): Outcome {
        var cards = 0
        val entities = ArrayList<JsonObject>(input.size)
        for (item in input) {
            if (CoolapkFormat.str(item, "entityType") == "card") cards++ else entities.add(item)
        }
        val terms = keyword.split(' ', '\t', '\n')
            .map { CoolapkFormat.normalizeKey(it) }
            .filter { it.isNotEmpty() }
        val kept = ArrayList<JsonObject>(entities.size)
        val seenIds = HashSet<Long>()
        val seenContent = HashSet<String>()
        var duplicates = 0
        var filtered = 0
        var ads = 0
        for (item in entities) {
            val entityType = CoolapkFormat.str(item, "entityType")
            val id = CoolapkFormat.long(item, "id")
            val user = CoolapkFormat.obj(item["userInfo"])
            val uid = if (CoolapkFormat.long(item, "uid") != 0L) CoolapkFormat.long(item, "uid") else CoolapkFormat.long(user, "uid")
            val rawText = CoolapkFormat.str(item, "message").ifEmpty { CoolapkFormat.str(item, "messageTitle") }
            val contentKey = uid.toString() + ":" + CoolapkFormat.normalizeKey(rawText.take(80))
            if (id != 0L && seenIds.contains(id)) {
                duplicates++
                continue
            }
            if (entityType == "feed" && seenContent.contains(contentKey)) {
                duplicates++
                continue
            }
            val haystack = CoolapkFormat.normalizeKey(feedFullText(item))
            var markedAd = false
            if (entityType == "feed" && AD_PATTERNS.any { haystack.contains(it) }) {
                markedAd = true
                ads++
            }
            if (strict && terms.isNotEmpty() && entityType == "feed" && !terms.all { haystack.contains(it) }) {
                filtered++
                continue
            }
            if (id != 0L) seenIds.add(id)
            if (entityType == "feed") seenContent.add(contentKey)
            if (markedAd) {
                val map = item.toMutableMap()
                map[AD_KEY] = JsonPrimitive(true)
                kept.add(JsonObject(map))
            } else {
                kept.add(item)
            }
        }
        val meta = Meta(
            keyword = keyword,
            strict = strict,
            rawCount = input.size,
            cardsRemoved = cards,
            duplicatesRemoved = duplicates,
            keywordFiltered = filtered,
            suspectedAds = ads,
            resultCount = kept.size,
        )
        return Outcome(kept, meta)
    }

    // 关键词判定用的“全文”：标题 + 正文 + 作者名。
    // 必须走 stripHtml（解实体 + 剥标签 + 转义）再归一化：原始 HTML 里的标签名与 &lt; 这类实体
    // 会干扰关键词，出现“明明有却搜不到”的假阴性。
    private fun feedFullText(item: JsonObject): String {
        val user = CoolapkFormat.obj(item["userInfo"])
        val parts = ArrayList<String>(5)
        val candidates = listOf(
            CoolapkFormat.str(item, "messageTitle"),
            CoolapkFormat.str(item, "title"),
            CoolapkFormat.str(item, "message"),
            CoolapkFormat.str(user, "username"),
            CoolapkFormat.str(item, "username"),
        )
        for (c in candidates) if (c.isNotEmpty()) parts.add(CoolapkFormat.stripHtml(c))
        return parts.joinToString(" ")
    }
}
