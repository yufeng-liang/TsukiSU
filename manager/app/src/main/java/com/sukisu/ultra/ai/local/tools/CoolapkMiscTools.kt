package com.sukisu.ultra.ai.local.tools

import com.sukisu.ultra.ui.util.sharedOkHttpBuilder
import android.util.Base64
import com.sukisu.ultra.ai.AiWebUrlGuard
import com.sukisu.ultra.ai.AiWebVerifyingDns
import com.sukisu.ultra.ai.charsetFromContentType
import com.sukisu.ultra.ai.charsetFromHtmlMeta
import com.sukisu.ultra.ai.trimTrailingIncompleteChar
import com.sukisu.ultra.ai.local.CoolapkCredentialsStore
import com.sukisu.ultra.ai.local.CoolapkException
import com.sukisu.ultra.ai.local.CoolapkJson
import com.sukisu.ultra.ai.local.CoolapkHttpClient
import com.sukisu.ultra.ai.local.CoolapkRuntime
import com.sukisu.ultra.ai.local.LocalMcpImage
import com.sukisu.ultra.ai.local.LocalMcpTool
import com.sukisu.ultra.ai.local.LocalMcpToolResult
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.URI
import java.net.UnknownHostException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

// 杂项 8 个酷安工具：二手 / 话题 / 应用详情 / 通知 / 联想词 / 登录态 / 读图 / 网页正文
// 全部手机本地实现：不依赖服务端 img 中转，也不依赖 Python 侧任何运行时。
//
// 输出规范（与搜索类 8 个工具同一套，16 个业务工具共用一个模板；运维类的 captcha/doctor 不套用）：

//   1. 首行：工具名（关键参数，page=N）：可用 M 条（接口返回 F 条），
//      例「酷安二手市场（不限品牌，page=1）：可用 10 条（接口返回 10 条）」；
//   2. 列表项：编号 + 标题一行，字段行缩进 3 空格（作者 / 统计 / 正文 / 图片 / 链接），
//      统一由 CoolapkFormat.feedBlock 系列渲染，模型跨工具比较点赞数与时间才不会有偏差；
//   3. 分页：CoolapkFormat.pagingFooter 一句话说明还有没有下一页；
//   4. 空结果：写清是哪一种空（接口没返回 / 被过滤 / 已到末页）并给下一步动作；
//   5. 失败：CoolapkFormat.failText，形如「调用失败：auth — ...」，全工具同一句式；
//   6. 不输出 JSON：同一份数据 pretty JSON 的 token 约为文本的 2~3 倍，
//      且模型要跨括号层级找字段；需要机器可用的标识（id / URL / uid）都已在文本行里。

// 与客户端 AiTools.MAX_TOOL_IMAGES 对齐：客户端硬编码单次最多接收 4 张工具图片，超出部分会被丢弃，改动需两侧同步
private const val READ_IMAGE_MAX_ITEMS = 4
// 与客户端 AiTools.MAX_TOOL_IMAGE_BASE64_CHARS（4MB base64 字符串）对齐：base64 膨胀约 4/3，原始字节卡 3MB 正好落在预算内，改动需两侧同步
private const val READ_IMAGE_MAX_BYTES = 3L * 1024 * 1024
// 单次读图总预算：直接按 base64 字符数累计，与客户端 AiTools.MAX_TOOL_IMAGE_TOTAL_BASE64_CHARS（4MB）完全一致。
// 不能按原始字节 3MB 累计：base64 是每 3 字节向上取整成 4 字符，多张相加会多出几个字符，
// 正好落在 3MB 原始字节边界的结果会在客户端被判成超总预算、丢掉最后一张；
// 4 张各 3MB 合计 12MB 同样会撑爆预算。
private const val READ_IMAGE_TOTAL_BASE64_CHARS = 4L * 1024 * 1024
private const val MAX_TEXT_CHARS = 4000
private const val MAX_PAGE_BYTES = 2 * 1024 * 1024
private const val MAX_LINKS = 20
// 手写重定向的最大跳数：OkHttp 默认跟 20 跳，且每跳都不校验白名单，等于把“只校验第一跳”的检查架空
private const val WEB_MAX_REDIRECTS = 3
// 标题、单条链接、链接总量的字符上限：长度完全由对方页面决定，不封顶会把上下文撑满
private const val TITLE_MAX_CHARS = 200
private const val MAX_LINK_CHARS = 500
private const val LINKS_TOTAL_CHARS = 4000

// 抓网页用的普通浏览器 UA；酷安图片 CDN 只认客户端 UA（在 downloadImage 内部已处理）
private const val WEB_UA =
    "Mozilla/5.0 (Linux; Android 14; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"

private val IMAGE_HOSTS = setOf("image.coolapk.com", "avatar.coolapk.com", "static.coolapk.com")
// 通知类型 → 接口路径。酷安的列表类端点都以 List 结尾，旧版的 /notification/<type> 已经下线
private val NOTIFY_TYPES = listOf("atMe", "comment", "atComment", "feedLike", "system", "message")

// 旧参数名保留兼容：写过旧名字的调用照样能用，统一折到新类型上
private val NOTIFY_ALIASES = mapOf(
    "atMeMeFeed" to "atMe",
    "commentMe" to "comment",
    "feedLikeList" to "feedLike",
    "contactsFollow" to "system",
)

// 私信走 /v6/message/list，其余都是 /v6/notification/<X>List
private fun notifyApiPath(ntype: String): String = when (ntype) {
    "atMe" -> "/v6/notification/atMeList"
    "comment" -> "/v6/notification/commentMeList"
    "atComment" -> "/v6/notification/atCommentMeList"
    "feedLike" -> "/v6/notification/feedLikeList"
    "system" -> "/v6/notification/list"
    else -> "/v6/message/list"
}
// 网页正文抓取用独立客户端，不复用带酷安签名的请求链路
private val webClient: OkHttpClient by lazy {
    sharedOkHttpBuilder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .callTimeout(30, TimeUnit.SECONDS)
        // 建连侧复验解析地址，堵 DNS 重绑定窗口（P2-1/P3-34）。
        .dns(AiWebVerifyingDns)
        // 关闭自动重定向：跳转目标必须逐跳过白名单校验，见 fetchWebPage 的手写循环
        .followRedirects(false)
        .followSslRedirects(false)
        .build()
}

/**
 * 用 enqueue 把 OkHttp 回调包成可挂起的响应：协程取消时会取消底层 call，
 * 线程中断/协程取消都能及时断开，不再被同步 execute() 堵在阻塞线程里（P2-23）。
 */
private suspend fun awaitResponse(client: OkHttpClient, request: Request): Response =
    suspendCancellableCoroutine { continuation ->
        val call = client.newCall(request)
        continuation.invokeOnCancellation { runCatching { call.cancel() } }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (continuation.isActive) continuation.resumeWithException(e)
            }
            override fun onResponse(call: Call, response: Response) {
                if (continuation.isActive) continuation.resume(response)
                else runCatching { response.close() }
            }
        })
    }

private val HOST_RE = Regex("""^[a-zA-Z][a-zA-Z0-9+.\-]*://([^/?#]+)""")
private val ROOT_RE = Regex("""^[a-zA-Z][a-zA-Z0-9+.\-]*://[^/]+""")
private val SPACE_RE = Regex("""[ \t\u00A0]+""")
private val MULTI_NEWLINE_RE = Regex("""\n{3,}""")
private val NOISE_RE = Regex(
    """<(script|style|noscript|svg|iframe|head)\b[^>]*>.*?</\1>""",
    setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
)
private val BODY_RE = Regex("""<body\b[^>]*>(.*)</body>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
private val BREAK_RE = Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE)
private val BLOCK_END_RE =
    Regex("""</(p|div|li|tr|h[1-6]|section|article|blockquote)\s*>""", RegexOption.IGNORE_CASE)
private val CRLF_RE = Regex("""[\r\n]+""")
private val TAG_RE = Regex("""<[^>]*>""")
private val TITLE_RE =
    Regex("""<title[^>]*>(.*?)</title>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
private val META_OG_TITLE_RE =
    Regex("""<meta[^>]+property=["og:title"][^>]+content=["]([^"]*)["]""", RegexOption.IGNORE_CASE)
private val HREF_RE = Regex("""href\s*=\s*(["'])([^"']+)""", RegexOption.IGNORE_CASE)
private val ENTITY_NUM_RE = Regex("""&#(\d{1,7});""")
private val ENTITY_HEX_RE = Regex("""&#[xX]([0-9a-fA-F]{1,6});""")
private val FEED_ID_RES = listOf(
    Regex("""coolapk\.com/feed/(\d+)"""),
    Regex("""coolapk\.com/(?:m/)?feed/detail[^\s]*?[?&]id=(\d+)"""),
    Regex("""(?:feedId|feed_id|fid)=(\d+)""")
)
// 统一错误出口：CoolapkException 转中文文案，其余异常兜底，绝不让异常穿到协议层
private suspend fun guarded(block: suspend () -> LocalMcpToolResult): LocalMcpToolResult {
    return try {
        block()
    } catch (e: CancellationException) {
        // 协程取消必须原样抛出，否则退出协程会被当成一次普通工具失败
        throw e
    } catch (e: Exception) {
        LocalMcpToolResult.fail(CoolapkFormat.failText(e))
    }
}


// 局部降级文案：一段请求失败但整次调用仍成功时用，避免出现「xx失败：调用失败：…」的双重前缀
private fun degradeText(label: String, e: Throwable): String {
    val kind = (e as? CoolapkException)?.kind ?: "internal"
    val detail = CoolapkFormat.truncate(e.message ?: e.javaClass.simpleName, 200).first
    return label + "失败（" + kind + "）：" + detail
}

// 凭据来源的中文标签：界面上是中文，工具输出也别回英文枚举
private fun sourceLabel(source: String): String = when (source) {
    "manual" -> "手动填写"
    "app" -> "从酷安 App 读取"
    "none", "" -> "无"
    else -> source
}

// 酷安接口统一包在 data 字段里；兼容个别接口直接返回裸数组/裸对象。
// 与 CoolapkFormat.dataOf 的差别：这里把「data 显式为 null」当成整体响应（data:null 的接口很少见，
// 真遇到时宁可让下游按空结果处理，也不要把 JsonNull 当成有内容传下去）。
private fun payloadOf(root: JsonElement): JsonElement {
    if (root is JsonObject) {
        val data = root["data"]
        if (data != null && data !is JsonNull) {
            return data
        }
    }
    return root
}

private fun firstObject(element: JsonElement?): JsonObject? {
    val target = if (element is JsonArray) element.firstOrNull() else element
    return target as? JsonObject
}

private fun asArray(element: JsonElement?): JsonArray {
    return element as? JsonArray ?: JsonArray(emptyList())
}

private fun primText(o: JsonObject?, key: String): String {
    // 字段读取复用 CoolapkFormat.str：缺失、JsonNull 与非标量都返回空串
    return CoolapkFormat.str(o, key)
}

private fun primInt(o: JsonObject?, key: String): Int? {
    val el = o?.get(key) ?: return null
    if (el is JsonNull || el !is JsonPrimitive) return null
    val text = el.content.trim()
    text.toIntOrNull()?.let { return it }
    val asDouble = text.toDoubleOrNull() ?: return null
    return asDouble.toInt()
}

private fun primBool(o: JsonObject?, key: String): Boolean? {
    val el = o?.get(key) ?: return null
    if (el is JsonNull || el !is JsonPrimitive) return null
    val text = el.content.trim().lowercase(Locale.US)
    return when (text) {
        "true", "1", "yes", "y" -> true
        "false", "0", "no", "n" -> false
        else -> null
    }
}

private fun argStr(o: JsonObject, key: String): String {
    // 参数读取复用 CoolapkArgs（客户端可能把数字参数发成字符串），这里再统一 trim
    return CoolapkArgs.str(o, key).trim()
}

private fun strOf(value: Any?): String {
    if (value == null) return ""
    return value.toString().trim()
}


private fun truncateText(text: String, limit: Int): Pair<String, Boolean> {
    // 截断口径同样复用 CoolapkFormat（超限补省略号并置 truncated=true）
    return CoolapkFormat.truncate(text, limit)
}

private fun kbOf(bytes: Int): Int {
    return bytes / 1024
}

// 酷安 dateline 是东八区 Unix 秒，统一转成 ISO8601 带 +08:00 的分钟精度
private fun isoTime(raw: String): String {
    val text = raw.trim()
    if (text.isEmpty()) return ""
    val seconds = text.toLongOrNull() ?: return ""
    if (seconds <= 0L) return ""
    val formatter = SimpleDateFormat("yyyy-MM-dd'T'HH:mm", Locale.US)
    formatter.timeZone = TimeZone.getTimeZone("GMT+08:00")
    return formatter.format(Date(seconds * 1000L)) + "+08:00"
}

private fun unescapeHtml(raw: String): String {
    var s = raw
    s = s.replace("&nbsp;", " ")
    s = s.replace("&lt;", "<")
    s = s.replace("&gt;", ">")
    s = s.replace("&quot;", "\"")
    s = s.replace("&apos;", "'")
    s = s.replace("&amp;", "&")
    s = ENTITY_NUM_RE.replace(s) { m -> codePointText(m.groupValues[1].toIntOrNull(10)) }
    s = ENTITY_HEX_RE.replace(s) { m -> codePointText(m.groupValues[1].toIntOrNull(16)) }
    return s
}

private fun codePointText(cp: Int?): String {
    if (cp == null || cp <= 0 || cp > 0x10FFFF) return ""
    return try {
        String(Character.toChars(cp))
    } catch (e: Exception) {
        ""
    }
}

private fun stripHtml(html: String): String {
    // 清洗口径与搜索类工具保持一致，统一走 CoolapkFormat，避免两套 HTML 清洗结果不同
    return CoolapkFormat.stripHtml(html)
}
// 动态列表解析统一走 CoolapkFormat.parseFeedList（返回 Pair<可用明细, 接口原始条数>），此处不再保留包装函数

// 图片地址解析已统一走 CoolapkFormat.pics（CoolapkFeedItem.fromApi 内部使用）

private fun primElText(el: JsonElement?): String {
    if (el == null || el is JsonNull) return ""
    if (el is JsonPrimitive) return el.content
    return ""
}

// ---- 文本渲染：与搜索类工具共用 CoolapkFormat 模板 ----
// 列表项走 feedBlock / topicBlock / appBlock，分页走 pagingFooter，报错走 failText。
// 这里只保留「接口对象 → 领域模型 → 一段文本」的薄封装，不再拼 JSON。

private fun topicText(item: JsonObject): String =
    CoolapkFormat.topicBlock(CoolapkTopicItem.fromApi(item))

private fun appText(item: JsonObject): String =
    CoolapkFormat.appBlock(CoolapkAppItem.fromApi(item))

// 本地热度重排：与 CoolapkFormat.postScore 同口径（赞 + 评论×3 + 转发×2）。
// 话题与二手接口不支持服务端排序，只能在拿到的这一页里重排。
private fun hotScore(item: JsonObject): Int = CoolapkFeedItem.fromApi(item).postScore

// 一条通知：首行「谁 · 何时 · 读没读」，随后缩进的标题 / 正文 / 链接
private fun notifyBlock(index: Int, item: JsonObject): String {
    val sb = StringBuilder()
    sb.append('[').append(index).append("] ")
    sb.append(primText(item, "username").ifEmpty { "（未知用户）" })
    val uid = primInt(item, "uid") ?: 0
    if (uid > 0) sb.append("(uid=").append(uid).append(')')
    val time = isoTime(primText(item, "dateline"))
    if (time.isNotEmpty()) sb.append(" · ").append(time)
    // 字段名两套写法都兼容：接口不同端点混用 is_read / isRead
    val read = primBool(item, "is_read") ?: primBool(item, "isRead")
    if (read == true) sb.append(" · 已读")
    sb.append('\n')
    val title = primText(item, "title")
    // 通知标题同样来自接口字符串，可能带 HTML 标签或实体，先清洗、压单行并封顶
    if (title.isNotEmpty()) sb.append("  标题 ").append(CoolapkFormat.fieldLine(title)).append('\n')
    val body = primText(item, "content").ifEmpty { primText(item, "message") }
    if (body.isNotEmpty()) {
        sb.append("  正文 ").append(CoolapkFormat.fieldLine(body)).append('\n')
    }
    val link = primText(item, "url").ifEmpty { primText(item, "target_url") }
    val feedId = primText(item, "feed_id").ifEmpty { primText(item, "feedId") }.ifEmpty { feedIdOf(link).orEmpty() }
    if (link.isNotEmpty()) sb.append("  链接 ").append(link).append('\n')
    if (feedId.isNotEmpty()) sb.append("  帖子 https://www.coolapk.com/feed/").append(feedId).append('\n')
    return sb.toString()
}

// 通知首行：句式与其它 16 个工具统一 —— 工具名（参数，page=N）：可用 M 条（接口返回 F 条）
private fun notifyHead(ntype: String, page: Int, shown: Int, filled: Int): String {
    val sb = StringBuilder("酷安通知 ").append(ntype)
    sb.append("（page=").append(page).append("）：可用 ").append(shown).append(" 条")
    // 不是对象的元素会被过滤掉：出现差额说明这页混了非消息项，写出来便于定位
    if (shown != filled) {
        sb.append("（接口返回 ").append(filled).append(" 条，已过滤 ").append(filled - shown).append(" 条非消息项）")
    }
    return sb.toString()
}

// 未读统计的键名映射：接口给的是英文枚举，全篇其它字段都是中文标签，这里也翻过来
private val COUNT_LABELS = mapOf(
    "message" to "私信",
    "atMe" to "提到我的",
    "atMeMeFeed" to "动态提到",
    "atComment" to "评论提到",
    "comment" to "评论",
    "reply" to "回复",
    "feedLike" to "点赞",
    "like" to "点赞",
    "contactsFollow" to "新粉丝",
    "follow" to "关注",
    "system" to "系统",
    "total" to "合计",
    "unread" to "未读",
)

// 未读统计拍平成一行 key=value：接口给的是嵌套对象，逐层缩进打印更占地方
private fun countsText(element: JsonElement): String {
    if (element is JsonArray) {
        // 接口理论上回对象；真回数组时按序号展开，别静默当成「没有未读」
        val parts = ArrayList<String>()
        element.forEachIndexed { index, item ->
            if (item is JsonObject) flattenCounts("[" + index + "]", item, parts)
        }
        return if (parts.isEmpty()) "未读统计：结构异常（数组里没有统计对象）" else "未读统计：" + parts.joinToString(" · ")
    }
    if (element !is JsonObject) {
        val flat = primElText(element)
        return if (flat.isEmpty()) "未读统计：结构异常（" + element.javaClass.simpleName + "）" else "未读统计：" + flat
    }
    val parts = ArrayList<String>()
    flattenCounts("", element, parts)
    return if (parts.isEmpty()) "未读统计：无数据" else "未读统计：" + parts.joinToString(" · ")
}

// 递归拍平嵌套统计：接口把各类型的未读数放在子对象或数组里，
// 只拍平一层会把「有未读但结构是嵌套的」误报成「无未读」，比不输出更糟。
// 先按完整路径查（如 data.unread），查不到再按最后一段查（如 unread）
private fun countLabel(path: String): String =
    COUNT_LABELS[path] ?: COUNT_LABELS[path.substringAfterLast('.')] ?: path

private fun flattenCounts(prefix: String, obj: JsonObject, out: ArrayList<String>) {
    for ((key, value) in obj) {
        val path = if (prefix.isEmpty()) key else prefix + "." + key
        when (value) {
            is JsonObject -> flattenCounts(path, value, out)
            is JsonArray -> value.forEachIndexed { index, item ->
                if (item is JsonObject) {
                    flattenCounts(path + "[" + index + "]", item, out)
                } else {
                    val text = primElText(item)
                    if (text.isNotEmpty()) out.add(countLabel(path) + "[" + index + "]=" + text)
                }
            }
            else -> {
                val text = primElText(value)
                if (text.isNotEmpty()) out.add(countLabel(path) + "=" + text)
            }
        }
    }
}

// ---- URL 与图片域名 ----

private fun splitUrls(raw: String): List<String> {
    val text = CRLF_RE.replace(raw, " ")
    val out = ArrayList<String>()
    for (piece in text.trim().split(Regex("""\s+"""))) {
        val token = piece.trim().trimEnd(',')
        if (token.isEmpty()) continue
        if (token.contains(',')) {
            val parts = token.split(',')
            var allHaveScheme = true
            for (part in parts) {
                if (!part.contains("://")) {
                    allHaveScheme = false
                    break
                }
            }
            if (allHaveScheme) {
                for (part in parts) {
                    val value = part.trim()
                    if (value.isNotEmpty()) out.add(value)
                }
                continue
            }
        }
        out.add(token)
    }
    return out
}

private fun hostOf(url: String): String {
    val match = HOST_RE.find(url.trim()) ?: return ""
    val authority = match.groupValues[1]
    val hostPort = authority.substringAfterLast('@')
    val host = if (hostPort.startsWith("[")) hostPort.substringBefore(']') + "]" else hostPort.substringBefore(':')
    return host.lowercase(Locale.US)
}

// 归一化酷安图片地址：补协议、http 升 https、白名单校验，非白名单返回 null
private fun normalizeImageUrl(raw: String): String? {
    var url = raw.trim()
    if (url.isEmpty()) return null
    if (url.startsWith("//")) url = "https:" + url
    if (!url.contains("://")) {
        val bare = url.substringBefore('/').lowercase(Locale.US)
        if (!IMAGE_HOSTS.contains(bare)) return null
        url = "https://" + url
    }
    if (url.startsWith("http://", ignoreCase = true)) {
        url = "https://" + url.substring(7)
    }
    if (!url.startsWith("https://", ignoreCase = true)) return null
    if (!IMAGE_HOSTS.contains(hostOf(url))) return null
    return url
}

private fun feedIdOf(text: String): String? {
    for (regex in FEED_ID_RES) {
        val match = regex.find(text) ?: continue
        return match.groupValues[1]
    }
    return null
}

// ---- 网页抓取（coolapk_get_url 用）：直连，不走酷安开放接口 ----

private data class WebPage(val finalUrl: String, val body: String, val truncated: Boolean)

// 抓取时手写重定向：每一跳的 Location 都重新过白名单，跨站跳转直接拒绝。
// 之前依赖 OkHttp 自动跟跳（最多 20 跳）且只校验用户输入那一次，302 到本机或内网即可绕过白名单。
private suspend fun fetchWebPage(url: String): WebPage {
    return withContext(Dispatchers.IO) {
        var current = url
        var hops = 0
        var page: WebPage? = null
        while (page == null) {
            val request = Request.Builder()
                .url(current)
                .header("User-Agent", WEB_UA)
                .header("Accept", "text/html,application/xhtml+xml,application/json;q=0.9")
                .header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8")
                .get()
                .build()
            awaitResponse(webClient, request).use { resp ->
                val code = resp.code
                if (code in 300..399) {
                    val location = resp.header("Location")
                    if (location.isNullOrEmpty()) {
                        throw CoolapkException("目标站点返回 " + code + " 但没有 Location，无法继续", "network")
                    }
                    if (hops >= WEB_MAX_REDIRECTS) {
                        throw CoolapkException("重定向超过 " + WEB_MAX_REDIRECTS + " 次，已停止抓取", "network")
                    }
                    val next = resolveUrl(current, location.trim())
                        ?: throw CoolapkException("无法解析重定向地址：" + location, "network")
                    // 每一跳都重新过白名单：只校验第一跳的话，这里就是绕过点
                    val reason = rejectReasonOf(next)
                    if (reason != null) {
                        throw CoolapkException("重定向被拒绝：" + reason, "policy")
                    }
                    // 只允许 https，且只允许同站点（apex 与 www 视为同站），跨站一律拒绝
                    if (!next.startsWith("https://", ignoreCase = true)) {
                        throw CoolapkException("重定向到非 https 地址，已停止抓取：" + next, "policy")
                    }
                    if (canonicalHost(hostOf(current)) != canonicalHost(hostOf(next))) {
                        throw CoolapkException(
                            "重定向跨站（" + hostOf(current) + " → " + hostOf(next) + "），已停止抓取",
                            "policy"
                        )
                    }
                    current = next
                    hops++
                } else {
                    if (code < 200 || code > 299) {
                        throw CoolapkException("目标站点返回 HTTP " + code, "network")
                    }
                    val finalUrl = resp.request.url.toString()
                    // 读 body 之前再校验一次最终地址：手写跟跳后 OkHttp 不会再替我们检查任何东西
                    if (!finalUrl.startsWith("https://", ignoreCase = true)) {
                        throw CoolapkException("只允许抓取 https 页面，已停止抓取：" + finalUrl, "policy")
                    }
                    val finalReason = rejectReasonOf(finalUrl)
                    if (finalReason != null) {
                        throw CoolapkException("抓取被拒绝：" + finalReason, "policy")
                    }
                    val contentType = resp.header("Content-Type") ?: ""
                    if (!isTextContentType(contentType)) {
                        throw CoolapkException(
                            "目标返回的不是文本内容（Content-Type: " + contentType.ifEmpty { "未声明" } + "），已停止抓取",
                            "network"
                        )
                    }
                    // Content-Length 能提前拦掉大包；OkHttp 会透明解 gzip，压缩炸弹解压后可能远超声明体积
                    val declared = resp.body.contentLength()
                    if (declared > MAX_PAGE_BYTES) {
                        throw CoolapkException(
                            "页面体积 " + kbOf(declared.toInt()) + "KB 超过上限 " + kbOf(MAX_PAGE_BYTES) + "KB，已停止抓取",
                            "network"
                        )
                    }
                    // 流式读取并封顶：没有 Content-Length 的分块响应也必须能中止，bytes() 会先整包进内存
                    val buffer = ByteArrayOutputStream(minOf(MAX_PAGE_BYTES, 256 * 1024))
                    val chunk = ByteArray(16 * 1024)
                    var total = 0
                    var truncated = false
                    resp.body.byteStream().use { input ->
                        while (true) {
                            val read = input.read(chunk)
                            if (read <= 0) break
                            if (total + read > MAX_PAGE_BYTES) {
                                // 多读一个字节就足以判定超限，剩余内容不再进内存
                                truncated = true
                                break
                            }
                            total += read
                            buffer.write(chunk, 0, read)
                        }
                    }
                    // 编码口径与 Web 抓取一致：Content-Type charset → HTML meta charset → UTF-8；
                    // 截断在字节边界时去掉末尾被切一半的多字节字符（P2-15）。
                    val raw = buffer.toByteArray()
                    val charset = charsetFromContentType(contentType) ?: charsetFromHtmlMeta(raw) ?: Charsets.UTF_8
                    var text = String(raw, charset)
                    if (truncated) text = trimTrailingIncompleteChar(text)
                    page = WebPage(finalUrl, text, truncated)
                }
            }
        }
        page ?: throw CoolapkException("抓取没有拿到任何内容：" + url, "network")
    }
}

private fun extractHtmlTitle(html: String): String {
    val og = META_OG_TITLE_RE.find(html)?.groupValues?.get(1)
    if (!og.isNullOrEmpty()) return unescapeHtml(og).trim()
    val title = TITLE_RE.find(html)?.groupValues?.get(1) ?: ""
    return unescapeHtml(title).trim()
}

// 正文提取：先砍脚本样式与 head，再把块级结束标签换成换行，剥标签后逐行压空白
private fun extractHtmlText(html: String): String {
    var body = html
    val bodyMatch = BODY_RE.find(html)
    if (bodyMatch != null) body = bodyMatch.groupValues[1]
    body = NOISE_RE.replace(body, " ")
    body = BREAK_RE.replace(body, "\n")
    body = BLOCK_END_RE.replace(body, "\n")
    body = TAG_RE.replace(body, " ")
    body = unescapeHtml(body)
    val sb = StringBuilder()
    for (line in body.split("\n")) {
        val text = SPACE_RE.replace(line, " ").trim()
        if (text.isEmpty()) continue
        if (sb.isNotEmpty()) sb.append("\n")
        sb.append(text)
    }
    return MULTI_NEWLINE_RE.replace(sb.toString(), "\n\n").trim()
}

private fun extractHtmlLinks(html: String, baseUrl: String, limit: Int): List<String> {
    val out = ArrayList<String>()
    var totalChars = 0
    for (match in HREF_RE.findAll(html)) {
        val raw = unescapeHtml(match.groupValues[2]).trim()
        if (raw.isEmpty()) continue
        val lowered = raw.lowercase(Locale.US)
        if (lowered.startsWith("#") || lowered.startsWith("javascript:") || lowered.startsWith("mailto:")) continue
        val resolved = resolveUrl(baseUrl, raw) ?: continue
        // 只留 http(s)：data:/file: 拼上站内前缀后只会得到无意义地址
        if (!resolved.startsWith("http://", ignoreCase = true) && !resolved.startsWith("https://", ignoreCase = true)) continue
        // 单条封顶 500 字符、总量封顶 4k：一页目录的链接长度完全由对方决定
        val clipped = if (resolved.length > MAX_LINK_CHARS) resolved.take(MAX_LINK_CHARS) + "…" else resolved
        if (totalChars + clipped.length > LINKS_TOTAL_CHARS) break
        if (!out.contains(clipped)) {
            out.add(clipped)
            totalChars += clipped.length
        }
        if (out.size >= limit) break
    }
    return out
}

private fun resolveUrl(baseUrl: String, href: String): String? {
    if (href.startsWith("//")) return "https:" + href
    if (href.startsWith("http://", ignoreCase = true) || href.startsWith("https://", ignoreCase = true)) return href
    val root = ROOT_RE.find(baseUrl)?.value ?: return null
    if (href.startsWith("/")) return root + href
    val dir = baseUrl.substringBefore('?').substringBefore('#')
    val prefix = if (dir.endsWith("/")) dir else dir.substring(0, dir.lastIndexOf('/') + 1)
    return prefix + href
}

// 网页抓取白名单：只允许酷安三个主域及其子域，防止工具被用来访问本机 MCP 或内网服务
private val WEB_ALLOWED_HOSTS = listOf("coolapk.com", "coolapk.cn", "coolapkmarket.com")
private fun isAllowedWebHost(host: String): Boolean {
    val h = host.lowercase(Locale.US)
    if (h.isEmpty()) return false
    return WEB_ALLOWED_HOSTS.any { h == it || h.endsWith("." + it) }
}

// 抓取前的地址校验：返回 null 表示放行，否则返回中文拒绝原因。
// 白名单主机也要做 DNS 解析复验（P3-34）：解析到内网/回环地址拒绝，解析失败按拒绝处理。
private fun rejectReasonOf(url: String): String? {
    val uri = try {
        URI(url)
    } catch (e: Exception) {
        return "无法解析的地址：" + url + "，请给完整网址（http 或 https 开头）。"
    }
    val scheme = uri.scheme?.lowercase(Locale.US)
    if (scheme != "http" && scheme != "https") {
        return "只支持 http 或 https 地址：" + url
    }
    val host = uri.host?.lowercase(Locale.US)?.trim('[', ']')
    if (host.isNullOrEmpty()) {
        return "地址缺少主机名：" + url
    }
    // 字面量内网/元数据（含十进制/八进制/十六进制 IP 写法）直接拦截。
    if (AiWebUrlGuard.isForbiddenHostname(host)) {
        return "只允许抓取酷安站点：拒绝访问本机或内网地址 " + host + "。"
    }
    if (!isAllowedWebHost(host)) {
        return "只允许抓取酷安站点（coolapk.com / coolapk.cn / coolapkmarket.com 及其子域）：" + host
    }
    // 白名单域名同样可能被解析到内网/回环，这里复验一次；解析不出地址也按拒绝处理。
    val addresses = try {
        InetAddress.getAllByName(host)
    } catch (e: UnknownHostException) {
        return "无法解析目标主机：" + host
    }
    if (addresses.any { AiWebUrlGuard.isForbiddenAddress(it) }) {
        return "只允许抓取酷安站点：该地址解析到了内网，已拒绝 " + host + "。"
    }
    return null
}

// 只解文本类响应：图片/压缩包硬按 charset 解码出来是乱码，还白白占内存
private fun isTextContentType(contentType: String): Boolean {
    val lower = contentType.lowercase(Locale.US)
    // 未声明类型的按文本试一次：HTTP/1.0 的老站点常见
    if (lower.isEmpty()) return true
    return lower.startsWith("text/") ||
        lower.contains("json") ||
        lower.contains("xml") ||
        lower.contains("javascript") ||
        lower.contains("x-www-form-urlencoded")
}

// 重定向判重用的规范化 host：apex 与 www 视为同一站点（coolapk.com ↔ www.coolapk.com 很常见），
// 其余任何 host 变化（含子域）都按跨站处理
private fun canonicalHost(host: String): String {
    val h = host.lowercase(Locale.US)
    return if (h.startsWith("www.")) h.substring(4) else h
}

private fun isCoolapkWebHost(host: String): Boolean {
    val h = host.lowercase(Locale.US)
    if (h.isEmpty()) return false
    return h == "coolapk.com" || h.endsWith(".coolapk.com")
}

// ---- 多行文本拼装 ----


private fun textLines(lines: List<String>): String {
    val sb = StringBuilder()
    for (line in lines) {
        if (sb.isNotEmpty()) sb.append("\n")
        sb.append(line)
    }
    return sb.toString()
}
// ---- 1) 二手市场 ----

internal class CoolapkSecondhandTool(private val client: CoolapkHttpClient) : LocalMcpTool {
    override val name: String = "coolapk_secondhand"

    override val description: String =
        "酷安二手市场行情：按品牌和页码拉取二手交易动态列表，只读。brand 传 0 表示不限品牌，page 从 1 开始。"

    override val inputSchemaJson: String = """
        {"type":"object","properties":{"brand":{"type":"integer","description":"品牌 ID，0 表示不限品牌","default":0},"page":{"type":"integer","description":"页码，从 1 开始","default":1,"minimum":1,"maximum":1000}},"required":[]}
    """.trimIndent()

    override suspend fun call(arguments: JsonObject): LocalMcpToolResult = guarded {
        val brand = primInt(arguments, "brand") ?: 0
        val page = (primInt(arguments, "page") ?: 1).coerceIn(1, COOLAPK_PAGE_MAX)
        val feedUrl = if (brand > 0) {
            "#/feed/ershouList?brand=" + brand + "&dataListType=staggered"
        } else {
            "#/feed/ershouList?dataListType=staggered"
        }
        val raw = client.request(
            method = "GET",
            path = "/v6/page/dataList",
            query = mapOf("url" to feedUrl, "page" to page.toString())
        )
        val payload = payloadOf(CoolapkJson.parse(raw))
        // 一次解析同时拿到明细与原始条数，避免同一份数据走两遍
        val parsedFeeds = CoolapkFormat.parseFeedList(payload)
        val feeds = parsedFeeds.first
        val filled = parsedFeeds.second
        val scope = if (brand > 0) "brand=" + brand else "不限品牌"
        val head = "酷安二手市场（" + scope + "，page=" + page + "）：可用 " +
            feeds.size + " 条（接口返回 " + filled + " 条）"
        val sb = StringBuilder(head).append('\n')
        if (feeds.isEmpty()) {
            sb.append("本页没有数据：可能已到末页，也可能该区间被过滤（接口返回的 ").append(filled)
            sb.append(" 条都是运营卡片或非 feed 实体）；可换 page=1 或换 brand 重试。")
        } else {
            sb.append(CoolapkFormat.feedListText(feeds.map { CoolapkFeedItem.fromApi(it) }, COOLAPK_LIST_CONTENT_MAX))
            if (feeds.size < filled) sb.append('\n').append("（其中 ").append(filled - feeds.size).append(" 条为运营卡片，已剔除）")
            sb.append('\n').append(CoolapkFormat.pagingFooter(page, filled, COOLAPK_PAGE_SIZE))
        }
        LocalMcpToolResult(sb.toString().trimEnd())
    }
}

// ---- 2) 话题详情与帖子 ----

internal class CoolapkTopicTool(private val client: CoolapkHttpClient) : LocalMcpTool {
    override val name: String = "coolapk_topic"

    override val description: String =
        "酷安话题详情与话题下的动态列表，只读。hot_first 为 true 时按 赞 + 评论×3 + 转发×2 在本地重排（服务端不支持这个话题排序）。"

    override val inputSchemaJson: String = """
        {"type":"object","properties":{"tag":{"type":"string","description":"话题标签，例如 鸿蒙"},"with_feeds":{"type":"boolean","description":"是否同时拉取话题下的动态","default":false},"page":{"type":"integer","description":"动态页码，从 1 开始","default":1,"minimum":1,"maximum":1000},"hot_first":{"type":"boolean","description":"按热度本地排序","default":true}},"required":["tag"]}
    """.trimIndent()

    override suspend fun call(arguments: JsonObject): LocalMcpToolResult = guarded {
        val tag = argStr(arguments, "tag")
        if (tag.isEmpty()) {
            return@guarded LocalMcpToolResult.fail("tag 不能为空：请传入话题标签，例如 鸿蒙")
        }
        val withFeeds = primBool(arguments, "with_feeds") ?: false
        val page = (primInt(arguments, "page") ?: 1).coerceIn(1, COOLAPK_PAGE_MAX)
        val hotFirst = primBool(arguments, "hot_first") ?: true

        // 详情与动态分开取：任一侧失败只降级说明，不影响另一侧输出
        var topicItem: JsonObject? = null
        var topicError: String? = null
        try {
            val raw = client.request(
                method = "GET",
                path = "/v6/topic/newTagDetail",
                query = mapOf("tag" to tag)
            )
            val item = firstObject(payloadOf(CoolapkJson.parse(raw)))
            if (item == null) topicError = "接口没有返回话题对象" else topicItem = item
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            topicError = degradeText("话题详情获取", e)
        }

        var feeds: List<JsonObject> = emptyList()
        var feedsFilled = 0
        var feedsError: String? = null
        if (withFeeds) {
            try {
                val raw = client.request(
                    method = "GET",
                    path = "/v6/topic/tagFeedList",
                    query = mapOf("tag" to tag, "page" to page.toString())
                )
                val payload = payloadOf(CoolapkJson.parse(raw))
                val parsedPair = CoolapkFormat.parseFeedList(payload)
                feedsFilled = parsedPair.second
                val parsed = parsedPair.first
                // 热度只算一次：排序比较器会反复求值，避免每条动态重复构造模型
                val scored = parsed.map { it to hotScore(it) }
                feeds = if (hotFirst) scored.sortedByDescending { it.second }.map { it.first } else parsed
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                feedsError = degradeText("话题动态获取", e)
            }
        }

        val sb = StringBuilder("话题 ").append(tag)
        if (withFeeds) sb.append("（page=").append(page).append("）：可用 ").append(feeds.size).append(" 条")
        else sb.append(" 详情")
        sb.append('\n')
        val detail = topicItem
        if (detail != null) {
            sb.append(topicText(detail)).append('\n')
        } else {
            sb.append(topicError ?: "话题详情获取失败：未知原因").append('\n')
        }
        if (withFeeds) {
            if (hotFirst && feeds.size > 1) sb.append("（本页按赞 + 评论×3 + 转发×2 本地重排）\n")
            if (feedsError != null) {
                sb.append(feedsError).append('\n')
            } else if (feeds.isEmpty()) {
                sb.append("本页没有数据：可能已到末页，也可能该区间被过滤（接口返回的 ").append(feedsFilled)
                sb.append(" 条都是运营卡片或非 feed 实体）；可换 page=1 或换话题标签重试。\n")
            } else {
                sb.append(CoolapkFormat.feedListText(feeds.map { CoolapkFeedItem.fromApi(it) }, COOLAPK_LIST_CONTENT_MAX))
                if (feeds.size < feedsFilled) {
                    sb.append("（其中 ").append(feedsFilled - feeds.size).append(" 条为运营卡片，已剔除）\n")
                }
                sb.append(CoolapkFormat.pagingFooter(page, feedsFilled, COOLAPK_PAGE_SIZE))
            }
        }
        LocalMcpToolResult(sb.toString().trimEnd())
    }
}

// ---- 3) 应用详情 ----

internal class CoolapkAppDetailTool(private val client: CoolapkHttpClient) : LocalMcpTool {
    override val name: String = "coolapk_app_detail"

    override val description: String =
        "按应用包名查询酷安应用详情，包含版本、下载量、关注数，只读。"

    override val inputSchemaJson: String = """
        {"type":"object","properties":{"package_name":{"type":"string","description":"应用包名，例如 com.coolapk.market"}},"required":["package_name"]}
    """.trimIndent()

    override suspend fun call(arguments: JsonObject): LocalMcpToolResult = guarded {
        val pkg = argStr(arguments, "package_name")
        if (pkg.isEmpty()) {
            return@guarded LocalMcpToolResult.fail("package_name 不能为空：请传入应用包名，例如 com.coolapk.market")
        }
        val raw = client.request(
            method = "GET",
            path = "/v6/apk/detail",
            query = mapOf("id" to pkg)
        )
        val item = firstObject(payloadOf(CoolapkJson.parse(raw)))
        if (item == null) {
            return@guarded LocalMcpToolResult.fail(
                "未找到应用：" + pkg + "（酷安可能没有收录这个包名）；" +
                    "可先用 coolapk_search 的 type=app 搜应用名确认包名，或换一个包名再试。"
            )
        }
        // appBlock 首行已含应用名与包名，这里不再重复一次
        LocalMcpToolResult(appText(item))
    }
}
// ---- 4) 通知列表 ----

internal class CoolapkNotifyTool(private val client: CoolapkHttpClient) : LocalMcpTool {
    override val name: String = "coolapk_notify"

    override val description: String =
        "读取酷安消息通知列表（只读，不会把消息标记为已读）。ntype 可选 atMe（@我的，默认）/ comment（收到的评论）/ atComment（回复与@）/ feedLike（收到的点赞）/ system（系统通知）/ message（私信会话）。"

    override val inputSchemaJson: String = """
        {"type":"object","properties":{"ntype":{"type":"string","description":"通知类型，默认 atMe（@我的）","default":"atMe"},"page":{"type":"integer","description":"页码，从 1 开始","default":1,"minimum":1,"maximum":1000},"with_count":{"type":"boolean","description":"是否附带各类型未读数统计","default":false}},"required":[]}
    """.trimIndent()

    override suspend fun call(arguments: JsonObject): LocalMcpToolResult = guarded {
        val rawType = argStr(arguments, "ntype").ifEmpty { "atMe" }
        val ntype = NOTIFY_ALIASES[rawType] ?: rawType
        if (!NOTIFY_TYPES.contains(ntype)) {
            return@guarded LocalMcpToolResult.fail(
                "未知通知类型：" + ntype + "（可用：" + NOTIFY_TYPES.joinToString("、") + "）"
            )
        }
        val page = (primInt(arguments, "page") ?: 1).coerceIn(1, COOLAPK_PAGE_MAX)
        val withCount = primBool(arguments, "with_count") ?: false
        val raw = client.request(
            method = "GET",
            path = notifyApiPath(ntype),
            query = mapOf("page" to page.toString())
        )
        val payload = payloadOf(CoolapkJson.parse(raw))
        if (payload !is JsonArray) {
            // 非列表结构通常是 ntype 写错或接口改版，直接说清楚比回空列表有用
            return@guarded LocalMcpToolResult.fail(
                "通知接口返回的不是列表（" + payload.javaClass.simpleName + "）：可能是 ntype 写错或接口改版，" +
                    "先用 ntype=atMe 试一次；仍失败请把这行反馈给开发者。"
            )
        }
        val filled = payload.size
        val items = payload.mapNotNull { it as? JsonObject }

        // 未读统计是附加信息：失败只写一行说明，不影响通知列表本身
        var counts: JsonElement? = null
        var countsError: String? = null
        if (withCount) {
            try {
                val countRaw = client.request(method = "GET", path = "/v6/notification/checkCount")
                counts = payloadOf(CoolapkJson.parse(countRaw))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                countsError = degradeText("未读统计获取", e)
            }
        }

        val sb = StringBuilder(notifyHead(ntype, page, items.size, filled)).append('\n')
        val unread = counts
        if (unread != null) sb.append(countsText(unread)).append('\n')
        if (countsError != null) sb.append(countsError).append('\n')
        if (items.isEmpty()) {
            sb.append("本页没有数据：可能已到末页，也可能该区间被过滤（接口返回的 ").append(filled)
            sb.append(" 条里没有消息实体）；可换 page=1 或换 ntype（当前 ").append(ntype).append("）重试。")
        } else {
            for (i in items.indices) sb.append(notifyBlock(i + 1, items[i]))
            sb.append(CoolapkFormat.pagingFooter(page, filled, COOLAPK_PAGE_SIZE))
        }
        LocalMcpToolResult(sb.toString().trimEnd())
    }
}

// ---- 5) 搜索联想词 ----

internal class CoolapkSuggestTool(private val client: CoolapkHttpClient) : LocalMcpTool {
    override val name: String = "coolapk_suggest"

    override val description: String =
        "酷安搜索联想词：输入一个关键词，返回最多 8 条查询改写建议，适合先把口语需求转成酷安能搜的词。"

    override val inputSchemaJson: String = """
        {"type":"object","properties":{"keyword":{"type":"string","description":"待改写的关键词，例如 手机壳"}},"required":["keyword"]}
    """.trimIndent()

    override suspend fun call(arguments: JsonObject): LocalMcpToolResult = guarded {
        val keyword = argStr(arguments, "keyword")
        if (keyword.isEmpty()) {
            return@guarded LocalMcpToolResult.fail("keyword 不能为空：请传入要改写的关键词")
        }
        val raw = client.request(
            method = "GET",
            path = "/v6/search/suggestSearchWordsNew",
            query = mapOf("searchValue" to keyword)
        )
        val payload = payloadOf(CoolapkJson.parse(raw))
        val words = ArrayList<String>()
        for (card in asArray(payload)) {
            val obj = card as? JsonObject ?: continue
            val title = primText(obj, "title").trim()
            if (title.isEmpty()) continue
            // 以「搜索」开头的是功能入口卡，不是联想词
            if (title.startsWith("搜索")) continue
            if (!words.contains(title)) words.add(title)
            if (words.size >= 8) break
        }
        if (words.isEmpty()) {
            return@guarded LocalMcpToolResult(
                "关键词「" + keyword + "」没有联想词：可能太冷门或需要登录；" +
                    "可直接把它交给 coolapk_search，或换一个更常见的说法。"
            )
        }
        val sb = StringBuilder()
        sb.append("关键词「").append(keyword).append("」的联想词（").append(words.size).append(" 条）：\n")
        for (i in words.indices) sb.append(i + 1).append(". ").append(words[i]).append('\n')
        sb.append("提示：把上面某个词原样传给 coolapk_search 作为 keyword，命中率更高。")
        LocalMcpToolResult(sb.toString())
    }
}
// ---- 6) 登录状态 ----

internal class CoolapkLoginStatusTool(private val client: CoolapkHttpClient) : LocalMcpTool {
    override val name: String = "coolapk_login_status"

    override val description: String =
        "检查当前酷安账号的登录状态：凭据来源、uid 与 token 是否齐全、设备码来源，并联网调用 checkLoginInfo 做一次真实校验（服务端返回账号资料即表示登录态有效；返回「登录信息有误」才算不被认可）。"

    override val inputSchemaJson: String = """
        {"type":"object","properties":{},"required":[]}
    """.trimIndent()

    override suspend fun call(arguments: JsonObject): LocalMcpToolResult = guarded {
        val lines = ArrayList<String>()
        var localUid = ""
        var localName = ""
        var source = ""
        var identityOk = false
        // 本地 prefs 读不到时不要把它报成「未登录」，两者是完全不同的故障
        var localOk = true
        var deviceSource = ""

        try {
            val context = CoolapkRuntime.requireContext()
            val creds = CoolapkCredentialsStore.resolve(context)
            localUid = strOf(creds.uid)
            localName = strOf(creds.username)
            source = strOf(creds.source)
            identityOk = CoolapkCredentialsStore.isLoggedIn(creds)
            val device = strOf(creds.deviceCode)
            deviceSource = if (device.isNotEmpty()) {
                "配置中的设备码（长度 " + device.length + "）"
            } else {
                try {
                    val generated = CoolapkRuntime.deviceCodeOrThrow(context)
                    "本机生成的设备码（长度 " + generated.length + "）"
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    "设备码不可用：" + (e.message ?: "生成失败")
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            localOk = false
            lines.add("本地凭据不可读（不是登录失败）：" + CoolapkFormat.truncate(e.message ?: e.javaClass.simpleName, 160).first)
        }

        var loggedIn = false
        var remoteUid = ""
        var remoteName = ""
        var remoteError: String? = null
        try {
            val raw = client.request(method = "GET", path = "/v6/account/checkLoginInfo")
            val payload = payloadOf(CoolapkJson.parse(raw))
            val obj = payload as? JsonObject
            // 16.x 的 checkLoginInfo 没有 isLogin 字段，而是直接返回 data.uid / data.username / data.token：
            // 拿得到 uid 就说明服务端认了这份登录态（2026-12 实测：三键 Cookie + V3 签名返回完整账号资料）。
            // 以前只认 isLogin，字段不存在被当成 false，把一切正常的账号误报成「服务端不认当前 Cookie」。
            loggedIn = obj != null && isCheckLoginInfoLoggedIn(obj)
            remoteUid = primText(obj, "uid")
            remoteName = primText(obj, "username")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            remoteError = degradeText("服务端校验", e)
        }

        // 三种「说不清」要分开：本地读不到 / 服务端校验失败 / 服务端不认这份 Cookie
        lines.add(
            when {
                !localOk -> "登录状态：无法判定（本地凭据读不到，见上）"
                loggedIn -> "登录状态：已登录（服务端校验通过）"
                remoteError != null -> "登录状态：无法判定（服务端校验失败，见下）"
                else -> "登录状态：服务端不认当前 Cookie（返回里没有账号资料）"
            }
        )
        val shownUid = remoteUid.ifEmpty { localUid }
        val shownName = remoteName.ifEmpty { localName }
        if (shownUid.isNotEmpty()) lines.add("用户 ID：" + CoolapkFormat.maskSecret(shownUid))
        if (shownName.isNotEmpty()) lines.add("用户名：" + shownName)
        if (source.isNotEmpty()) lines.add("凭据来源：" + sourceLabel(source))
        lines.add(
            "登录凭据：" + when {
                !localOk -> "无法判定（本地凭据不可读）"
                identityOk -> "uid 与 token 齐全"
                else -> "缺少 uid 或 token"
            }
        )
        // 酷安 16.x 起偏好文件只写 uid + token，SESSID 不再落盘，说明一句避免被误读成「缺了什么」
        if (localOk && identityOk) {
            lines.add("说明：酷安 16.x 的偏好文件不再写 SESSID，App 登录态以 uid + username + token 三键为准，读写都不受影响。")
        }
        if (localOk && identityOk && remoteError == null && !loggedIn) {
            lines.add(
                "说明：服务端没有返回账号资料，这份凭据当前不被认可；常见原因是酷安 App 里已退出登录或换了账号，" +
                    "重新读取本机酷安登录态即可恢复。"
            )
        }
        if (deviceSource.isNotEmpty()) lines.add("设备码：" + deviceSource)
        // X-App-Token 是每个请求的签名必需品：拿不到时其它工具只会报一句 config，
        // 这里把真实失败原因与剩余冷却摆出来，省掉一次「为什么都用不了」的猜测。
        client.lastTokenFailure()?.let { failure ->
            val cooldown = client.tokenCooldownMillis()
            val suffix = if (cooldown > 0) "（约 " + (cooldown / 1000 + 1) + " 秒后自动重试）" else ""
            lines.add("X-App-Token：获取失败 · " + CoolapkFormat.truncate(failure, 160).first + suffix)
        }
        if (remoteError != null) lines.add(remoteError)
        if (localOk && remoteError == null && !loggedIn) {
            lines.add("")
            lines.add("修复方式：在设置 - AI 助手 - 酷安 MCP 里点「一键就绪」重新读取本机酷安登录态；")
            lines.add("仍失败时，在「手动设置」里粘贴浏览器登录 www.coolapk.com 后的完整 Cookie（需包含 uid 与 token）。")
        }
        LocalMcpToolResult(textLines(lines))
    }
}

/**
 * 判断 checkLoginInfo 的响应体是否代表「服务端认了这份登录态」。
 *
 * 16.x 实测响应形如 {"data":{"uid":"…","username":"…","token":"…","level":4,…}}，没有 isLogin 字段；
 * 登录态不被认可时返回 {"status":-1,"message":"登录信息有误"}（没有 data）。
 * 所以优先认显式的 isLogin / is_login（旧版或个别返回），都没有时以「是否返回了 uid」为准。
 */
internal fun isCheckLoginInfoLoggedIn(obj: JsonObject): Boolean {
    primBool(obj, "isLogin")?.let { return it }
    primBool(obj, "is_login")?.let { return it }
    return primText(obj, "uid").isNotEmpty()
}
// ---- 7) 读图：下载图片并作为图片内容回给模型 ----

internal class CoolapkReadImageTool(private val client: CoolapkHttpClient) : LocalMcpTool {
    override val name: String = "coolapk_read_image"

    override val description: String =
        "把酷安图片真正读进对话（模型自己打不开图片链接，只能靠这个工具看图）：支持 image.coolapk.com / avatar.coolapk.com / static.coolapk.com 的图片地址，可用逗号、空格或换行分隔多张，单次最多返回 4 张（与客户端图片预算对齐），单张原始字节不超过 3MB、单次合计 base64 不超过 4MB。"

    override val inputSchemaJson: String = """
        {"type":"object","properties":{"url":{"type":"string","description":"酷安图片地址，多张用逗号、空格或换行分隔"}},"required":["url"]}
    """.trimIndent()

    override suspend fun call(arguments: JsonObject): LocalMcpToolResult = guarded {
        val tokens = splitUrls(argStr(arguments, "url"))
        if (tokens.isEmpty()) {
            return@guarded LocalMcpToolResult.fail("url 不能为空：请传入酷安图片地址")
        }
        val omitted = if (tokens.size > READ_IMAGE_MAX_ITEMS) tokens.size - READ_IMAGE_MAX_ITEMS else 0
        val accepted = if (omitted > 0) tokens.subList(0, READ_IMAGE_MAX_ITEMS) else tokens

        // 逐张处理：单张失败只记一条说明并跳过，已下到的图片照常返回给模型
        val images = ArrayList<LocalMcpImage>()
        val notes = ArrayList<String>()
        // 已累计的 base64 字符数：客户端按 base64 总量算预算，超了就停止，已读到的图片不丢
        var totalBase64Chars = 0L
        if (omitted > 0) {
            notes.add("注意：客户端单次最多接收 " + READ_IMAGE_MAX_ITEMS + " 张图片，已省略 " + omitted +
                " 张（只处理前 " + READ_IMAGE_MAX_ITEMS + " 张）。")
        }
        for ((index, token) in accepted.withIndex()) {
            val position = (index + 1).toString() + "/" + accepted.size
            val url = normalizeImageUrl(token)
            if (url == null) {
                notes.add("跳过第 " + position + " 张：不在酷安图片白名单（image/avatar/static.coolapk.com）——" + token)
                continue
            }
            val downloaded = try {
                client.downloadImage(url)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                notes.add("跳过第 " + position + " 张：" + url + " " + degradeText("下载", e))
                continue
            }
            val mime = downloaded.first.lowercase(Locale.US)
            val bytes = downloaded.second
            if (!mime.startsWith("image/")) {
                notes.add("跳过第 " + position + " 张：不是图片（Content-Type=" + mime + "）——" + url)
                continue
            }
            val kb = kbOf(bytes.size)
            if (bytes.size > READ_IMAGE_MAX_BYTES) {
                notes.add(
                    "跳过第 " + position + " 张：" + url + " 原始 " + bytes.size + " 字节（" + kb +
                        " KB），超过单张 " + (READ_IMAGE_MAX_BYTES / 1024 / 1024) + "MB 上限（base64 后会超出客户端 4MB 预算）"
                )
                continue
            }
            // base64（NO_WRAP）长度 = 每 3 字节向上取整成 4 字符，和客户端按字符串长度算的预算口径一致。
            val encodedChars = 4L * ((bytes.size + 2L) / 3L)
            if (totalBase64Chars + encodedChars > READ_IMAGE_TOTAL_BASE64_CHARS) {
                notes.add(
                    "已达本次总预算（base64 " + (READ_IMAGE_TOTAL_BASE64_CHARS / 1024 / 1024) + "MB）：剩余 " +
                        (accepted.size - index) + " 张未读，可指定 url 单独读。"
                )
                break
            }
            val base64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
            totalBase64Chars += base64.length
            images.add(LocalMcpImage(mimeType = mime, base64 = base64))
            notes.add("已读取图片 " + position + "：" + url + "（" + kb + " KB，" + mime + "，base64 " + base64.length + " 字符）")
        }

        if (images.isEmpty()) {
            notes.add(0, "没有读到任何图片：" + accepted.size + " 个地址全部被跳过，原因见下；可只传 1 张 image.coolapk.com 直链再试。")
            return@guarded LocalMcpToolResult.fail(textLines(notes))
        }
        notes.add(0, "已读取 " + images.size + " 张图片" + if (omitted > 0) "（另有 " + omitted + " 张因数量上限未处理）" else "")
        LocalMcpToolResult(text = textLines(notes), images = images)
    }
}

// ---- 8) 网页正文抓取 ----

internal class CoolapkGetUrlTool : LocalMcpTool {
    override val name: String = "coolapk_get_url"

    override val description: String =
        "抓取一个酷安网页的正文：返回标题、正文纯文本（截断到 4000 字符）和页面链接。" +
            "只允许 coolapk.com / coolapk.cn / coolapkmarket.com 及其子域，本机与其它域名一律拒绝。"

    override val inputSchemaJson: String = """
        {"type":"object","properties":{"path":{"type":"string","description":"完整网页地址，或酷安站内路径，例如 /feed/12345678"}},"required":["path"]}
    """.trimIndent()

    override suspend fun call(arguments: JsonObject): LocalMcpToolResult = guarded {
        val input = argStr(arguments, "path")
        if (input.isEmpty()) {
            return@guarded LocalMcpToolResult.fail("path 不能为空：请传入网页地址，例如 https://www.coolapk.com/feed/12345678")
        }
        val url = normalizeWebUrl(input)
        if (url == null) {
            return@guarded LocalMcpToolResult.fail(
                "无法识别的地址：" + input + "。请给完整网址（http 或 https 开头），或者酷安站内路径（以 / 开头）。"
            )
        }
        // 只放行酷安三域：此前无 host 限制，能抓 http://127.0.0.1:<port>/mcp 这类本机服务
        val rejected = rejectReasonOf(url)
        if (rejected != null) {
            return@guarded LocalMcpToolResult.fail(rejected)
        }
        val host = hostOf(url)

        val page = try {
            fetchWebPage(url)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val text = StringBuilder()
            text.append(degradeText("抓取 " + url, e))
            text.append("\n说明：手机端只做直连抓取，失败多为登录态、纯脚本渲染或网络问题，")
            text.append("可先调用 coolapk_login_status 检查登录态。")
            return@guarded LocalMcpToolResult.fail(text.toString())
        }

        // 页面标题完全由对方决定：先按正文同一套规则清洗（解实体、剥标签、转义尖括号），再截到 200 字
        val title = truncateText(stripHtml(extractHtmlTitle(page.body)), TITLE_MAX_CHARS).first
        val bodyText = extractHtmlText(page.body)
        val truncated = truncateText(bodyText, MAX_TEXT_CHARS)
        val links = extractHtmlLinks(page.body, page.finalUrl, MAX_LINKS)

        val lines = ArrayList<String>()
        lines.add("标题：" + if (title.isEmpty()) "（无标题）" else title)
        if (isCoolapkWebHost(host)) {
            val feedId = feedIdOf(page.finalUrl) ?: feedIdOf(url)
            if (feedId != null) lines.add("动态 ID：" + feedId)
        }
        if (page.finalUrl != url) lines.add("最终地址：" + page.finalUrl)
        lines.add("")
        lines.add(if (truncated.first.isEmpty()) "（没有提取到正文，可能需要登录或页面是纯脚本渲染）" else truncated.first)
        if (truncated.second) {
            lines.add("")
            lines.add("（正文已按 " + MAX_TEXT_CHARS + " 字符截断）")
        }
        if (page.truncated) {
            lines.add("")
            lines.add("（页面超过 " + kbOf(MAX_PAGE_BYTES) + "KB，只解析了前部）")
        }
        if (links.isNotEmpty()) {
            lines.add("")
            lines.add("页面链接：" + links.size + " 条（单条上限 " + MAX_LINK_CHARS + " 字符）")
            for (link in links) {
                // 站外链接标一下来源 host：拼在站内文案里容易被误读成酷安页面
                val linkHost = hostOf(link)
                if (isCoolapkWebHost(linkHost)) {
                    lines.add("- " + link)
                } else {
                    lines.add("- " + link + "（外链 " + linkHost + "）")
                }
            }
        }
        LocalMcpToolResult(textLines(lines))
    }
}

// 站内路径补全域名；裸域名补 https；其他不认识的返回 null
private fun normalizeWebUrl(input: String): String? {
    val raw = input.trim()
    if (raw.isEmpty()) return null
    if (raw.startsWith("http://", ignoreCase = true) || raw.startsWith("https://", ignoreCase = true)) return raw
    if (raw.startsWith("//")) return "https:" + raw
    if (raw.startsWith("/")) return "https://www.coolapk.com" + raw
    val first = raw.substringBefore('/')
    if (first.contains(".") && !first.contains(" ")) return "https://" + raw
    return null
}