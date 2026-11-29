package com.sukisu.ultra.ai.local.tools

import com.sukisu.ultra.ai.local.CoolapkHttpClient
import com.sukisu.ultra.ai.local.CoolapkJson
import com.sukisu.ultra.ai.local.LocalMcpTool
import com.sukisu.ultra.ai.local.LocalMcpToolResult
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

// 搜索与浏览类工具（8 个）：search / feed_detail / user_profile / user_feeds /
// author / author_digest / home / board。
// 每个类只做三件事：声明 schema、按 Python 版端点取数、把数据渲染成面向模型的文本。
// 取数与渲染的公共部分都在 CoolapkFormat.kt，这里不重复实现。

// 早退失败（参数缺失、目标不存在）用它抛出：runTool 统一转成 isError=true 的结果。
// 直接 return@runTool 文本会被当成正常结果，客户端看不出这次调用其实失败了。
private class ToolFailure(message: String) : Exception(message)

// 统一的结果包装：异常在工具内部吃掉并转成中文文案。
// 协议层虽然会兜底成 isError，但模型拿到“调用失败：auth — 需要重新登录”比拿到堆栈有用得多。
// 协程取消必须原样抛出，否则退出协程时会被当成一次普通失败吞掉。
private suspend fun runTool(block: suspend () -> String): LocalMcpToolResult =
    try {
        LocalMcpToolResult.of(block())
    } catch (e: kotlin.coroutines.cancellation.CancellationException) {
        throw e
    } catch (e: ToolFailure) {
        LocalMcpToolResult.fail(e.message ?: "调用失败：参数不合法或目标不存在。")
    } catch (e: Exception) {
        LocalMcpToolResult.fail(CoolapkFormat.failText(e))
    }

// 列表正文统一压到 400 字：一页 20 条按 2000 字渲染，一次调用就能吃掉上万字上下文。
// 单条详情（coolapk_feed_detail）不走这里，仍然保留 2000 字。
private fun listTrimHint(): String =
    "说明：列表正文只保留前 " + COOLAPK_LIST_CONTENT_MAX + " 字，看全文请调 coolapk_feed_detail。"

// 分页脚注：唯一实现已并入 CoolapkFormat.pagingFooter（搜索与杂项工具共用一套判定），
// 这里只保留同签名薄壳，调用点不用逐处改名。
private fun listPagingFooter(
    page: Int,
    filled: Int,
    size: Int,
    hasMore: Boolean?,
    argName: String = "page",
): String = CoolapkFormat.pagingFooter(page, filled, size, hasMore, argName)

// 应用类实体的 entityType 取值：搜索卡片里历史上用过 apk 与 app，也可能直接留空
private val APP_ENTITY_TYPES = setOf("apk", "app", "")

// 取实体类型；酷安有 camelCase 与 snake_case 两种写法，统一小写比较
private fun entityTypeOf(o: JsonObject): String =
    CoolapkJson.str(o, "entityType").orEmpty().ifEmpty { CoolapkJson.str(o, "entity_type").orEmpty() }.lowercase()

// 从接口原文里找分页信号：不同端点的字段名不一样，这里统一试探。
// 返回 null 表示接口没给，调用方只能如实报告条数，不能断言末页。
private fun moreFromRaw(raw: String): Boolean? {
    val root = (runCatching { CoolapkJson.parse(raw) }.getOrNull() as? JsonObject) ?: return null
    val data = root["data"] as? JsonObject
    val objects = listOf(root, data).filterNotNull()
    for (o in objects) {
        for (key in listOf("hasMore", "has_more", "hasNext", "has_next")) {
            val text = CoolapkJson.str(o, key)?.trim()?.lowercase() ?: continue
            if (text == "true" || text == "1") return true
            if (text == "false" || text == "0") return false
        }
        for (key in listOf("isEnd", "is_end", "end")) {
            val text = CoolapkJson.str(o, key)?.trim()?.lowercase() ?: continue
            if (text == "true" || text == "1") return false
            if (text == "false" || text == "0") return true
        }
        for (key in listOf("nextPage", "next_page", "nextpage")) {
            val next = CoolapkJson.int(o, key) ?: continue
            return next > 0
        }
    }
    return null
}

// 空结果要分清三种原因：被关键词过滤掉、只剩卡片/广告位、接口确实返回 0 条。
// 第三种原因不明（真的没有 / 登录态失效 / 风控空响应），不能一律提示换关键词。
private fun searchEmptyText(
    rawCount: Int,
    keywordFiltered: Int,
    keyword: String,
    type: String,
    page: Int,
): String {
    if (keywordFiltered > 0) {
        return "本次原始 " + rawCount + " 条里有 " + keywordFiltered + " 条被关键词「" + keyword +
            "」严格匹配剔除：属于过滤太严，可设 strict=false 看原始结果，或把关键词拆短。"
    }
    if (rawCount > 0) {
        return "接口返回 " + rawCount + " 条但没有可展示条目（多为卡片或广告位）：与关键词严不严无关；" +
            "换 page 或换 type（feed / user / feedTopic / app）再看。"
    }
    return "接口在 type=" + type + "、page=" + page + " 上返回 0 条：可能确实没有匹配内容，" +
        "也可能是登录态失效或风控返回空；请先确认登录态，再换 page 或放宽关键词。"
}

// uid 解析：允许纯数字、主页链接、以及带别的文字的分享文案。
private fun parseUid(input: String): Long? {
    val text = input.trim()
    if (text.isEmpty()) return null
    text.toLongOrNull()?.let { if (it > 0L) return it }
    val fromPath = Regex("/u/([0-9]{2,})").find(text)
    if (fromPath != null) {
        fromPath.groupValues[1].toLongOrNull()?.let { return it }
    }
    val any = Regex("[0-9]{2,}").find(text)
    return any?.value?.toLongOrNull()
}

// 关键词条件的公共实现：user_feeds 与 author_digest 共用。
// 匹配源必须是原始 message/title，不能用已截断的正文——长文的关键词常在末尾。
private object CoolapkKeyword {

    fun terms(keyword: String): List<String> =
        keyword.split(' ', '\t', '\n')
            .map { CoolapkFormat.normalizeKey(it) }
            .filter { it.isNotEmpty() }

    fun matches(row: JsonObject, terms: List<String>, requireAll: Boolean): Boolean {
        if (terms.isEmpty()) return true
        // 匹配前先清洗：原始 HTML 里的标签名、&lt; 这类实体会让关键词命中判定失真
        // （正文里明明写了关键词，却因为夹了 <b> 标签而搜不到）
        val text = CoolapkFormat.normalizeKey(
            CoolapkFormat.stripHtml(
                CoolapkFormat.str(row, "messageTitle") + " " +
                    CoolapkFormat.str(row, "title") + " " +
                    CoolapkFormat.str(row, "message"),
            ),
        )
        return if (requireAll) terms.all { text.contains(it) } else terms.any { text.contains(it) }
    }
}

// 取一个用户的资料；取不到时返回只知道 uid 的空壳，让上层仍能渲染出可读结果。
private suspend fun fetchUser(client: CoolapkHttpClient, uid: Long): CoolapkUserItem {
    val raw = client.request("GET", "/v6/user/space", mapOf("uid" to uid.toString()))
    val root = CoolapkFormat.obj(CoolapkFormat.dataOf(raw)) ?: return CoolapkUserItem(uid = uid)
    val userObj = CoolapkFormat.obj(root["userInfo"]) ?: root
    val user = CoolapkUserItem.fromApi(userObj)
    return if (user.uid == 0L) user.copy(uid = uid) else user
}

// 一页用户动态：rows 是展开运营卡片后的真实动态，filled 是接口原始条数，
// hasMore 是接口给的分页标记（null 表示没给，不能拿“不满一页”当末页）。
private data class UserFeedPage(
    val rows: List<JsonObject>,
    val filled: Int,
    val hasMore: Boolean?,
)

private suspend fun fetchUserFeeds(
    client: CoolapkHttpClient,
    uid: Long,
    page: Int,
): UserFeedPage {
    val raw = client.request(
        "GET",
        "/v6/user/feedList",
        linkedMapOf(
            "uid" to uid.toString(),
            "page" to page.toString(),
            "isIncludeTop" to "1",
        ),
    )
    val parsed = CoolapkFormat.parseFeedList(CoolapkFormat.dataOf(raw))
    return UserFeedPage(parsed.first, parsed.second, moreFromRaw(raw))
}

// 板块表：id、中文名、dataList 的 url 参数。与 Python 版 BOARD_URLS 一一对应。
// 顺序即错误提示里列出的顺序，先热榜后垂直频道，便于模型先挑常用板块。
internal data class CoolapkBoardEntry(val id: String, val name: String, val url: String)

internal object CoolapkBoards {

    val all: List<CoolapkBoardEntry> = listOf(
        CoolapkBoardEntry("hot", "热榜", "/page?url=V9_HOME_TAB_RANKING"),
        CoolapkBoardEntry("news", "快讯", "/page?url=V11_HOME_TAB_NEWS"),
        CoolapkBoardEntry("headline", "头条", "/main/headline"),
        CoolapkBoardEntry("topic", "话题", "/page?url=V9_HOME_TAB_TOPIC"),
        CoolapkBoardEntry("video", "视频", "/page?url=V9_HOME_TAB_SHIPIN"),
        CoolapkBoardEntry("wenda", "问答", "/page?url=V9_HOME_TAB_WENDA"),
        CoolapkBoardEntry("xianliao", "闲聊", "/page?url=V8_HUODONG_XIANLIAO_20210523"),
        CoolapkBoardEntry("secondhand", "二手交易", "#/feed/ershouList?dataListType=staggered"),
        CoolapkBoardEntry("secondhand_apple", "二手苹果", "#/feed/ershouList?brand=1005&dataListType=staggered"),
        CoolapkBoardEntry("digital", "数码", "/page?url=V10_DIGITAL_HOME"),
        CoolapkBoardEntry("phone", "手机", "/page?url=V10_CHANNEL_SJB"),
        CoolapkBoardEntry("computer", "电脑", "/page?url=V8_ZHUANTI_COMPUTER_20230413"),
        CoolapkBoardEntry("system", "系统ROM", "/page?url=V13_DIGITAL_ROM"),
        CoolapkBoardEntry("sheying", "摄影", "/page?url=V13_HOME_SHEYING"),
        CoolapkBoardEntry("meihua", "美化", "/page?url=V11_HOME_MEIHUA"),
        CoolapkBoardEntry("kaixiang", "开箱", "/page?url=V13_IOSHOME_OPENSHOW"),
        CoolapkBoardEntry("car", "汽车", "/page?url=V11_HOME_CAR"),
        CoolapkBoardEntry("waishe", "外设", "/page?url=V14_WAISHE"),
        CoolapkBoardEntry("coolpic", "酷图", "/page?url=V11_FIND_COOLPIC"),
        CoolapkBoardEntry("goods", "好物", "/page?url=V11_FIND_GOOD_GOODS_HOME"),
        CoolapkBoardEntry("newphone", "新机", "/page?url=V11_HOME_NEW"),
    )

    // 解析顺序：板块 id、中文名精确匹配、url= 之后的 page_name、含 / 或 # 的整串直接透传。
    // 透传是为了让模型能用任何没收录的新板块，代价是要自己保证 url 合法。
    fun resolve(input: String): CoolapkBoardEntry? {
        val text = input.trim()
        if (text.isEmpty()) return null
        all.firstOrNull { it.id.equals(text, ignoreCase = true) }?.let { return it }
        all.firstOrNull { it.name == text }?.let { return it }
        if (text.contains("url=")) {
            val page = text.substringAfter("url=").substringBefore('&')
            if (page.isNotEmpty()) {
                all.firstOrNull { it.url.contains(page) }?.let { return it }
            }
        }
        if (text.contains('/') || text.contains('#')) {
            return CoolapkBoardEntry("custom", text, text)
        }
        return null
    }

    fun idList(): String = all.joinToString("、") { it.id + "(" + it.name + ")" }
}

internal class CoolapkSearchTool(private val client: CoolapkHttpClient) : LocalMcpTool {

    override val name: String = "coolapk_search"

    override val description: String =
        "搜索酷安：动态(feed)、用户(user)、话题(feedTopic)、应用(app)。返回标题、作者、点赞/回复/转发数、发布时间与链接，" +
            "并给出下一页页码。默认按热度排序并开启严格关键词匹配（全文必须包含每个词）。"

    override val inputSchemaJson: String = """
        {
          "type": "object",
          "properties": {
            "keyword": {
              "type": "string",
              "description": "搜索关键词，支持中文；多个词用空格分隔"
            },
            "type": {
              "type": "string",
              "enum": ["feed", "user", "feedTopic", "app"],
              "default": "feed",
              "description": "搜索类型：feed 动态、user 用户、feedTopic 话题、app 应用"
            },
            "page": {
              "type": "integer",
              "default": 1,
              "minimum": 1,
              "maximum": 1000,
              "description": "页码，从 1 开始"
            },
            "strict": {
              "type": "boolean",
              "default": true,
              "description": "严格关键词匹配：全文必须包含每个词，用于滤掉蹭热度的无关动态"
            },
            "sort": {
              "type": "string",
              "enum": ["hot", "reply", "default"],
              "default": "hot",
              "description": "仅 type=feed 生效：hot 热度优先、reply 回复数优先、default 酷安默认排序"
            }
          },
          "required": ["keyword"],
          "additionalProperties": false
        }
    """.trimIndent()

    override suspend fun call(arguments: JsonObject): LocalMcpToolResult = runTool {
        val keyword = CoolapkArgs.str(arguments, "keyword").trim()
        if (keyword.isEmpty()) {
            throw ToolFailure("coolapk_search 缺少 keyword：请给出要搜索的词（中文或英文都行，多个词用空格分开）。")
        }
        val rawType = CoolapkArgs.str(arguments, "type", "feed").trim()
        val lowerType = rawType.lowercase()
        val type = when (lowerType) {
            "feed", "" -> "feed"
            "user" -> "user"
            "feedtopic" -> "feedTopic"
            "app" -> "app"
            else -> "feed"
        }
        val typeHint = if (type == "feed" && lowerType.isNotEmpty() && lowerType != "feed") {
            "type=「" + rawType + "」不在支持范围，已按 feed 搜索；可选 feed / user / feedTopic / app。\n"
        } else {
            ""
        }
        val page = CoolapkArgs.int(arguments, "page", 1).coerceIn(1, COOLAPK_PAGE_MAX)
        val strict = CoolapkArgs.bool(arguments, "strict", true)
        val sortRaw = CoolapkArgs.str(arguments, "sort", "hot").trim().lowercase()
        val sort = if (sortRaw == "reply" || sortRaw == "default") sortRaw else "hot"

        val query = linkedMapOf(
            "type" to type,
            "searchValue" to keyword,
            "page" to page.toString(),
            "showAnonymous" to "-1",
        )
        if (type == "feed") {
            query["sort"] = sort
        }
        val raw = client.request("GET", "/v6/search", query)
        val nodes = CoolapkFormat.arr(CoolapkFormat.dataOf(raw))
            ?.mapNotNull { it as? JsonObject }
            ?: emptyList()

        val hasMore = moreFromRaw(raw)
        val sb = StringBuilder()
        sb.append(typeHint)
        sb.append("搜索「").append(keyword).append("」 type=").append(type).append(" page=").append(page)
        if (type == "feed") sb.append(" sort=").append(sort).append(" strict=").append(strict)
        sb.append('\n')

        when (type) {
            "user" -> {
                val users = nodes.map { CoolapkUserItem.fromApi(it) }
                    .filter { it.uid != 0L || it.username.isNotEmpty() }
                sb.append("命中 ").append(users.size).append(" 个用户\n\n")
                if (users.isEmpty()) {
                    sb.append(searchEmptyText(nodes.size, 0, keyword, type, page)).append('\n')
                } else {
                    users.forEach { sb.append(CoolapkFormat.userBlock(it)).append('\n') }
                }
                sb.append(listPagingFooter(page, nodes.size, COOLAPK_SEARCH_PAGE_SIZE, hasMore))
            }
            "feedTopic" -> {
                val topics = nodes.map { CoolapkTopicItem.fromApi(it) }
                sb.append("命中 ").append(topics.size).append(" 个话题\n\n")
                if (topics.isEmpty()) {
                    sb.append(searchEmptyText(nodes.size, 0, keyword, type, page)).append('\n')
                } else {
                    topics.forEach { sb.append(CoolapkFormat.topicBlock(it)).append('\n') }
                }
                sb.append(listPagingFooter(page, nodes.size, COOLAPK_SEARCH_PAGE_SIZE, hasMore))
            }
            "app" -> {
                // 应用搜索的结果整体包在运营卡片里（entityType=card），真正的应用实体放在 entities 数组，
                // 不展开就会把它们当卡片全丢掉（此前 type=app 恒返回 0 条）
                val flat = ArrayList<JsonObject>(nodes.size)
                for (n in nodes) {
                    if (CoolapkJson.str(n, "entityType") == "card") {
                        CoolapkFormat.arr(n["entities"])?.forEach { sub -> (sub as? JsonObject)?.let { flat.add(it) } }
                    } else {
                        flat.add(n)
                    }
                }
                val apps = flat
                    .filter { entityTypeOf(it) in APP_ENTITY_TYPES }
                    .map { CoolapkAppItem.fromApi(it) }
                    .filter { it.packageName.isNotEmpty() || it.title.isNotEmpty() }
                sb.append("命中 ").append(apps.size).append(" 个应用\n\n")
                if (apps.isEmpty()) {
                    // 实测酷安搜索接口对 type=app 返回的是话题/商品聚合卡片，展开后没有 apk 实体，如实说明
                    val kinds = flat.groupingBy { entityTypeOf(it).ifEmpty { "unknown" } }.eachCount()
                    if (kinds.isEmpty()) {
                        sb.append(searchEmptyText(flat.size, 0, keyword, type, page)).append('\n')
                    } else {
                        sb.append("没有应用实体：酷安搜索接口对 type=app 返回的是聚合卡片（")
                        sb.append(kinds.entries.joinToString("、") { it.key + " " + it.value })
                        sb.append(" 条），不含 apk 包。查具体应用请用 coolapk_app_detail 并传包名。\n")
                    }
                } else {
                    apps.forEach { sb.append(CoolapkFormat.appBlock(it)).append('\n') }
                }
                sb.append(listPagingFooter(page, flat.size, COOLAPK_SEARCH_PAGE_SIZE, hasMore))
            }
            else -> {
                val outcome = CoolapkSearchFilter.filter(nodes, keyword, strict)
                val meta = outcome.meta
                val items = outcome.items.map { CoolapkFeedItem.fromApi(it) }
                sb.append("结果 ").append(items.size).append(" 条（原始 ").append(meta.rawCount)
                sb.append("，剔除卡片 ").append(meta.cardsRemoved)
                sb.append("，去重 ").append(meta.duplicatesRemoved)
                sb.append("，关键词过滤 ").append(meta.keywordFiltered)
                sb.append("，疑似广告 ").append(meta.suspectedAds).append("）\n\n")
                if (items.isEmpty()) {
                    sb.append(searchEmptyText(meta.rawCount, meta.keywordFiltered, keyword, type, page))
                    sb.append('\n')
                } else {
                    sb.append(listTrimHint()).append('\n')
                    sb.append(CoolapkFormat.feedListText(items, COOLAPK_LIST_CONTENT_MAX))
                }
                sb.append(listPagingFooter(page, meta.rawCount, COOLAPK_SEARCH_PAGE_SIZE, hasMore))
            }
        }
        sb.toString()
    }
}

// 全量扫描的页数上限：远程版在服务端批量抓，30 页没有压力；手机端每页都是一次真实请求，
// 页数一多就容易撞上风控冷却（RISK_COOLDOWN_SECONDS = 120 秒），30 页几乎必然顶穿工具超时。
private const val MAX_SCAN_PAGES = 12

// 单次工具调用总超时 90 秒，翻页给 45 秒预算：到点就把已取到的交回去，
// 不能等客户端把整次调用判超时，连已经拿到的评论一起丢掉。
private const val REPLY_SCAN_BUDGET_MS = 45_000L

// 单次工具调用的总预算：客户端整体超时 90 秒，这里只给 60 秒，
// 留 30 秒余量给网络往返与结果渲染——被客户端判超时的话，已拼好的内容全都拿不到。
private const val TOOL_BUDGET_MS = 60_000L

// 剩余预算低于这个值时跳过“锦上添花”的附加请求（楼中楼展开、修改历史）：
// 它们只补充细节，抢走时间会导致主体内容都来不及拼。
private const val EXTRA_BUDGET_MS = 12_000L

// 进工具时算一次截止时间；所有循环与附加请求前都用 remainingMs 检查
private fun deadlineFromNow(): Long = System.currentTimeMillis() + TOOL_BUDGET_MS

private fun remainingMs(deadline: Long): Long = deadline - System.currentTimeMillis()

// 一次批量翻页的结果：取到的评论 + 实际翻了几页 + 提前结束的原因（null 表示正常到底）
private data class ReplyScan(
    val rows: List<JsonObject>,
    val pages: Int,
    val stopReason: String?,
)

internal class CoolapkFeedDetailTool(private val client: CoolapkHttpClient) : LocalMcpTool {

    override val name: String = "coolapk_feed_detail"

    override val description: String =
        "读取单条酷安动态的完整内容与评论：正文、作者、点赞/回复/转发数、图片、发布时间与链接。" +
            "可取全部评论、只看楼主、只看热门，或按关键词在评论区检索；也可读正文修改历史。"

    override val inputSchemaJson: String = """
        {
          "type": "object",
          "properties": {
            "feed_id": {
              "type": "string",
              "description": "动态 id，可以是纯数字，也可以直接贴 https://www.coolapk.com/feed/123456 链接或整段分享文案"
            },
            "with_replies": {
              "type": "boolean",
              "default": true,
              "description": "是否返回评论"
            },
            "reply_page": {
              "type": "integer",
              "default": 1,
              "minimum": 1,
              "maximum": 1000,
              "description": "评论页码，从 1 开始（默认只取这一页）"
            },
            "all_replies": {
              "type": "boolean",
              "default": false,
              "description": "自动翻页取回更多评论（最多 12 页，且受本地 45 秒预算限制；中途失败会返回已取到的部分）"
            },
            "comment_keyword": {
              "type": "string",
              "description": "只保留正文或楼中楼包含该关键词的评论；设置后会自动翻页扫描"
            },
            "comments_focus": {
              "type": "string",
              "enum": ["default", "smart", "author", "hot", "all"],
              "default": "default",
              "description": "取评论的口径：default 时间序、smart 楼主回复加热门、author 只看楼主、hot 只看热门、all 全部"
            },
            "with_history": {
              "type": "boolean",
              "default": false,
              "description": "是否附带正文修改历史"
            },
            "expand_sub_replies": {
              "type": "boolean",
              "default": false,
              "description": "是否逐条拉取楼中楼（最多 5 条主评论，避免请求过多）"
            },
            "focus_page": {
              "type": "integer",
              "default": 1,
              "minimum": 1,
              "maximum": 1000,
              "description": "focus 模式下起始页码"
            }
          },
          "required": ["feed_id"],
          "additionalProperties": false
        }
    """.trimIndent()

    // 拉一页主评论。三种口径靠参数区分：
    // 时间序=lastupdate_desc（default/all 用）、热门=popular、只看楼主=fromFeedAuthor=1 且 listType 留空。
    // 主评论一页：hasMore 是接口给的分页标记，null 表示没给。
    // fromFeedAuthor / popular 口径下接口恒定少给，不能用“不满一页”判末页。
    private data class ReplyPage(
        val rows: List<JsonObject>,
        val hasMore: Boolean?,
    )

    private suspend fun replyPage(
        feedId: Long,
        page: Int,
        authorOnly: Boolean,
        popular: Boolean,
    ): ReplyPage {
        val listType = when {
            authorOnly -> ""
            popular -> "popular"
            else -> "lastupdate_desc"
        }
        val query = linkedMapOf(
            "id" to feedId.toString(),
            "listType" to listType,
            "page" to page.toString(),
            "discussMode" to "1",
            "feedType" to "feed",
            "blockStatus" to "0",
            "fromFeedAuthor" to if (authorOnly) "1" else "0",
        )
        val raw = client.request("GET", "/v6/feed/replyList", query)
        val rows = CoolapkFormat.arr(CoolapkFormat.dataOf(raw))
            ?.mapNotNull { it as? JsonObject }
            ?: emptyList()
        return ReplyPage(rows, moreFromRaw(raw))
    }

    // 连续翻页：优先按接口的 hasMore 判断；接口没给标记时只在本页为空时停，
    // 不能因为这一页不满 10 条就当成到底（那会把后面的数据整页漏掉）。
    // 中途失败或时间预算用尽时返回已取部分：远程版这一趟在服务端跑，少几页无所谓；
    // 本地失败一次就整批丢掉，用户连已经拿到的评论都看不到。
    private suspend fun collectReplies(
        feedId: Long,
        startPage: Int,
        maxPages: Int,
        authorOnly: Boolean,
        popular: Boolean,
        deadline: Long,
    ): ReplyScan {
        val out = ArrayList<JsonObject>()
        val budgetPages = maxPages.coerceIn(1, MAX_SCAN_PAGES)
        val startedAt = System.currentTimeMillis()
        var page = startPage
        var fetched = 0
        var stopReason: String? = null
        // 记最后一次 hasMore：翻满页数上限时要能说清「不是没有了，是到上限了」
        var lastHasMore: Boolean? = null
        while (fetched < budgetPages) {
            // 两级预算：翻页自己的 45 秒上限，以及整个工具调用的 60 秒总预算，先到先用
            val left = minOf(startedAt + REPLY_SCAN_BUDGET_MS, deadline) - System.currentTimeMillis()
            if (left <= 0) {
                stopReason = "本地时间预算用尽（本次调用上限 " + (TOOL_BUDGET_MS / 1000) + " 秒）"
                break
            }
            val batch = try {
                replyPage(feedId, page, authorOnly, popular)
            } catch (e: kotlin.coroutines.cancellation.CancellationException) {
                throw e
            } catch (e: Exception) {
                stopReason = e.message ?: e.javaClass.simpleName
                break
            }
            out.addAll(batch.rows)
            fetched++
            lastHasMore = batch.hasMore
            if (batch.hasMore == false) break
            if (batch.rows.isEmpty()) break
            page++
        }
        if (stopReason == null && fetched >= budgetPages && lastHasMore != false) {
            stopReason = "达到页数上限 " + budgetPages + " 页"
        }
        return ReplyScan(out, fetched, stopReason)
    }

    // 楼中楼：feedType=feed_reply 且 id 传主评论 id。
    private suspend fun subReplyPage(replyId: Long): List<JsonObject> {
        val query = linkedMapOf(
            "id" to replyId.toString(),
            "listType" to "",
            "page" to "1",
            "discussMode" to "1",
            "feedType" to "feed_reply",
            "blockStatus" to "0",
            "fromFeedAuthor" to "0",
        )
        val raw = client.request("GET", "/v6/feed/replyList", query)
        return CoolapkFormat.arr(CoolapkFormat.dataOf(raw))
            ?.mapNotNull { it as? JsonObject }
            ?: emptyList()
    }

    override suspend fun call(arguments: JsonObject): LocalMcpToolResult = runTool {
        val rawId = CoolapkArgs.str(arguments, "feed_id")
        val feedId = CoolapkFormat.extractFeedId(rawId)
            ?: throw ToolFailure("coolapk_feed_detail 需要 feed_id：可以是动态数字 id，也可以是 feed 链接或分享文案。收到的是「" + rawId + "」。")

        val withReplies = CoolapkArgs.bool(arguments, "with_replies", true)
        val allReplies = CoolapkArgs.bool(arguments, "all_replies", false)
        val replyPageArg = CoolapkArgs.int(arguments, "reply_page", 1).coerceIn(1, COOLAPK_PAGE_MAX)
        val focusPage = CoolapkArgs.int(arguments, "focus_page", 1).coerceIn(1, COOLAPK_PAGE_MAX)
        val commentKeyword = CoolapkArgs.str(arguments, "comment_keyword").trim()
        val focusRaw = CoolapkArgs.str(arguments, "comments_focus", "default").trim().lowercase()
        val focus = when (focusRaw) {
            "smart", "author", "hot", "all" -> focusRaw
            else -> "default"
        }
        val withHistory = CoolapkArgs.bool(arguments, "with_history", false)
        val expandSub = CoolapkArgs.bool(arguments, "expand_sub_replies", false)
        val needScan = allReplies || focus == "all" || commentKeyword.isNotEmpty()
        // 整个调用共用一个截止时间：翻页、楼中楼、修改历史都从这里扣
        val deadline = deadlineFromNow()

        val detailRaw = client.request("GET", "/v6/feed/detail", mapOf("id" to feedId.toString()))
        val detailEl = CoolapkFormat.dataOf(detailRaw)
        val feedObj = when (detailEl) {
            is JsonArray -> detailEl.firstOrNull() as? JsonObject
            is JsonObject -> CoolapkFormat.obj(detailEl["feed"]) ?: detailEl
            else -> null
        } ?: throw ToolFailure("没有取到动态 " + feedId + "：返回内容里没有可识别的动态对象（可能已删除、仅粉丝可见，或登录态失效）。")

        val feed = CoolapkFeedItem.fromApi(feedObj)
        val sb = StringBuilder()
        sb.append("动态 ").append(feedId).append('\n')
        sb.append("标题 ").append(CoolapkFormat.oneLine(feed.title.ifEmpty { "（无标题）" })).append('\n')
        sb.append("作者 ").append(feed.username.ifEmpty { "匿名" }).append("(uid=").append(feed.uid).append(')')
        if (feed.userLevel > 0) sb.append(" Lv").append(feed.userLevel)
        sb.append('\n')
        sb.append("发布 ").append(feed.dateline.ifEmpty { "未知" })
        if (feed.device.isNotEmpty()) sb.append(" · ").append(feed.device)
        if (feed.ipLocation.isNotEmpty()) sb.append(" · IP ").append(feed.ipLocation)
        sb.append('\n')
        sb.append("赞 ").append(feed.likeNum)
        sb.append(" 评 ").append(feed.replyNum)
        sb.append(" 转 ").append(feed.forwardNum)
        sb.append(" 热度 ").append(feed.postScore)
        sb.append(" 讨论比 ").append(feed.discussionRatio).append('\n')
        if (feed.tag.isNotEmpty()) sb.append("话题 #").append(feed.tag).append("#\n")
        if (feed.suspectedAd) sb.append("提示 正文命中疑似广告话术，判断价值时留个心眼\n")
        sb.append("链接 ").append(CoolapkFormat.feedUrl(if (feed.id != 0L) feed.id else feedId)).append('\n')

        sb.append("\n【正文】\n")
        sb.append(if (feed.content.isEmpty()) "（正文为空，内容可能全在图片里）" else feed.content).append('\n')
        if (feed.contentTruncated) {
            sb.append("（正文超过 ").append(COOLAPK_FEED_CONTENT_MAX).append(" 字，已截断）\n")
        }
        if (feed.images.isNotEmpty()) {
            sb.append("\n【图片】").append(feed.images.size).append(" 张\n")
            feed.images.take(5).forEachIndexed { index, url ->
                sb.append("  ").append(index + 1).append(". ").append(url).append('\n')
            }
            if (feed.images.size > 5) {
                sb.append("  …其余 ").append(feed.images.size - 5).append(" 张省略\n")
            }
        }

        if (withReplies) {
            val scans = ArrayList<ReplyScan>()
            when (focus) {
                "all" -> scans.add(collectReplies(feedId, 1, MAX_SCAN_PAGES, false, false, deadline))
                "author" -> scans.add(collectReplies(feedId, focusPage, if (needScan) MAX_SCAN_PAGES else 1, true, false, deadline))
                "hot" -> scans.add(collectReplies(feedId, focusPage, if (needScan) MAX_SCAN_PAGES else 1, false, true, deadline))
                "smart" -> {
                    val authorScan = collectReplies(feedId, 1, 5, true, false, deadline)
                    // smart 的第二轮只在还有余量时发：两轮各 5 页很容易吃满 60 秒
                    val hotScan = if (remainingMs(deadline) > 0) {
                        collectReplies(feedId, 1, 5, false, true, deadline)
                    } else {
                        ReplyScan(emptyList(), 0, "时间预算用完，已跳过热门口径")
                    }
                    if (authorScan.rows.isEmpty() && hotScan.rows.isEmpty()) {
                        scans.add(collectReplies(feedId, 1, 1, false, false, deadline))
                    } else {
                        scans.add(authorScan)
                        scans.add(hotScan)
                    }
                }
                else -> {
                    if (needScan) {
                        scans.add(collectReplies(feedId, 1, MAX_SCAN_PAGES, false, false, deadline))
                    } else {
                        scans.add(collectReplies(feedId, replyPageArg, 1, false, false, deadline))
                    }
                }
            }
            val rows = ArrayList<JsonObject>()
            var scannedPages = 0
            val stops = ArrayList<String>()
            for (scan in scans) {
                rows.addAll(scan.rows)
                scannedPages += scan.pages
                val reason = scan.stopReason ?: continue
                if (!stops.contains(reason)) stops.add(reason)
            }

            val seen = HashSet<Long>()
            val merged = ArrayList<CoolapkReplyItem>()
            for (row in rows) {
                val item = CoolapkReplyItem.fromApi(row)
                if (item.id != 0L && !seen.add(item.id)) continue
                merged.add(item)
            }

            var hits = 0
            if (commentKeyword.isNotEmpty()) {
                val key = CoolapkFormat.normalizeKey(commentKeyword)
                val filtered = ArrayList<CoolapkReplyItem>()
                for (item in merged) {
                    val directHit = key.isNotEmpty() && CoolapkFormat.normalizeKey(item.content).contains(key)
                    if (directHit) {
                        filtered.add(item.copy(matchKind = "comment"))
                        hits++
                        continue
                    }
                    val subHits = item.subReplies.filter {
                        key.isNotEmpty() && CoolapkFormat.normalizeKey(it.content).contains(key)
                    }
                    if (subHits.isNotEmpty()) {
                        filtered.add(item.copy(subReplies = subHits, matchKind = "sub_reply"))
                        hits++
                    }
                }
                merged.clear()
                merged.addAll(filtered)
            }

            // 楼中楼是附加信息：单条失败只记一行，预算不够就跳过，不能拖死整次调用
            val subFailures = ArrayList<String>()
            var subNote: String? = null
            if (expandSub) {
                if (remainingMs(deadline) < EXTRA_BUDGET_MS) {
                    subNote = "时间预算不足，已跳过楼中楼展开（可单独再调一次）。"
                } else {
                    var budget = 5
                    for (i in merged.indices) {
                        if (budget <= 0) break
                        if (remainingMs(deadline) <= 0) {
                            subNote = "时间预算用完，楼中楼只展开了部分（其余未展开）。"
                            break
                        }
                        val item = merged[i]
                        if (item.subReplies.isNotEmpty()) continue
                        if (item.replyCount <= 0) continue
                        val subRows = try {
                            subReplyPage(item.id)
                        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            subFailures.add("第 " + (i + 1) + " 条楼中楼获取失败：" +
                                (e.message ?: e.javaClass.simpleName))
                            budget--
                            continue
                        }
                        if (subRows.isEmpty()) continue
                        budget--
                        merged[i] = item.copy(subReplies = subRows.map { CoolapkReplyItem.fromApi(it) })
                    }
                }
            }

            sb.append("\n【评论】").append(merged.size).append(" 条")
            if (focus != "default") sb.append("（focus=").append(focus).append("）")
            if (commentKeyword.isNotEmpty()) {
                sb.append("（关键词「").append(commentKeyword).append("」命中 ").append(hits).append(" 条）")
            }
            sb.append('\n')
            // 远程版这一趟在服务端跑完，本地翻页可能被风控或时间预算打断，说明白给了多少
            if (stops.isNotEmpty()) {
                sb.append("翻页说明：取了 ").append(scannedPages).append(" 页后停下（")
                sb.append(stops.joinToString("；")).append("），以上是已取到的部分。\n")
            }
            val shown = merged.take(COOLAPK_REPLY_MAX_ITEMS)
            if (shown.isEmpty()) {
                sb.append("  （没有符合条件的评论）\n")
            } else {
                sb.append(CoolapkFormat.replyListText(shown, COOLAPK_REPLY_TOTAL_MAX))
            }
            if (merged.size > shown.size) {
                sb.append("  …其余 ").append(merged.size - shown.size)
                sb.append(" 条未输出（单次上限 ").append(COOLAPK_REPLY_MAX_ITEMS)
                sb.append(" 条）；可关掉 all_replies 或换 reply_page 分页看。\n")
            }
            for (note in subFailures) sb.append("  ").append(note).append('\n')
            if (subNote != null) sb.append("  ").append(subNote).append('\n')
        }

        if (withHistory) {
            // 修改历史只是补充信息：请求失败只掉这一段，不连累正文与评论
            if (remainingMs(deadline) < EXTRA_BUDGET_MS) {
                sb.append("\n【修改历史】时间预算不足，已跳过（可去掉其它附加项后再试）。\n")
            } else {
                try {
                    val histRaw = client.request(
                        "GET",
                        "/v6/feed/changeHistoryList",
                        mapOf("id" to feedId.toString(), "page" to "1"),
                    )
                    val hist = CoolapkFormat.arr(CoolapkFormat.dataOf(histRaw))
                        ?.mapNotNull { it as? JsonObject }
                        ?: emptyList()
                    sb.append("\n【修改历史】").append(hist.size).append(" 条\n")
                    if (hist.isEmpty()) {
                        sb.append("  （没有修改记录）\n")
                    } else {
                        hist.take(10).forEachIndexed { index, row ->
                            sb.append("  ").append(index + 1).append(". ")
                            sb.append(CoolapkFormat.formatTime(CoolapkFormat.long(row, "dateline")))
                            val message = CoolapkFormat.oneLine(
                                CoolapkFormat.stripHtml(CoolapkFormat.str(row, "message")),
                            )
                            if (message.isNotEmpty()) sb.append(" · ").append(message.take(120))
                            sb.append('\n')
                        }
                    }
                } catch (e: kotlin.coroutines.cancellation.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    sb.append("\n【修改历史】获取失败：")
                    sb.append(e.message ?: e.javaClass.simpleName).append('\n')
                }
            }
        }
        sb.toString()
    }
}

internal class CoolapkUserProfileTool(private val client: CoolapkHttpClient) : LocalMcpTool {

    override val name: String = "coolapk_user_profile"

    override val description: String =
        "读取酷安用户资料：昵称、uid、等级、粉丝/关注/动态数、认证、注册时间、城市、简介与主页链接。"

    override val inputSchemaJson: String = """
        {
          "type": "object",
          "properties": {
            "uid": {
              "type": "string",
              "description": "用户 uid（纯数字），也可直接贴主页链接 https://www.coolapk.com/u/12345"
            }
          },
          "required": ["uid"],
          "additionalProperties": false
        }
    """.trimIndent()

    override suspend fun call(arguments: JsonObject): LocalMcpToolResult = runTool {
        val rawUid = CoolapkArgs.str(arguments, "uid").trim()
        val uid = parseUid(rawUid)
            ?: throw ToolFailure("coolapk_user_profile 需要 uid：纯数字或主页链接。收到的是「" + rawUid + "」。")
        val user = fetchUser(client, uid)
        val sb = StringBuilder()
        sb.append(CoolapkFormat.userBlock(user))
        sb.append("\n想看他的动态用 coolapk_user_feeds(uid=").append(uid).append(")，")
        sb.append("想看创作者画像与代表作用 coolapk_author(uid=").append(uid).append(")。\n")
        sb.toString()
    }
}

internal class CoolapkUserFeedsTool(private val client: CoolapkHttpClient) : LocalMcpTool {

    override val name: String = "coolapk_user_feeds"

    override val description: String =
        "读取某个酷安用户的动态列表，支持连续多页、关键词过滤（任一命中或全部命中）与按热度/时间排序。" +
            "返回标题、作者、点赞/回复数、发布时间与链接。"

    override val inputSchemaJson: String = """
        {
          "type": "object",
          "properties": {
            "uid": {
              "type": "string",
              "description": "用户 uid（纯数字）或主页链接"
            },
            "page": {
              "type": "integer",
              "default": 1,
              "minimum": 1,
              "maximum": 1000,
              "description": "起始页码，从 1 开始"
            },
            "pages": {
              "type": "integer",
              "default": 1,
              "minimum": 1,
              "maximum": 10,
              "description": "连续抓取多少页（每页 10 条）"
            },
            "keyword": {
              "type": "string",
              "description": "只保留标题或正文包含该关键词的动态；多个词用空格分隔"
            },
            "sort": {
              "type": "string",
              "enum": ["default", "hot", "latest"],
              "default": "default",
              "description": "排序：default 接口原序、hot 按热度、latest 按时间倒序"
            },
            "keyword_mode": {
              "type": "string",
              "enum": ["any", "all"],
              "default": "any",
              "description": "关键词匹配模式：any 任一命中、all 全部命中"
            }
          },
          "required": ["uid"],
          "additionalProperties": false
        }
    """.trimIndent()

    override suspend fun call(arguments: JsonObject): LocalMcpToolResult = runTool {
        val rawUid = CoolapkArgs.str(arguments, "uid").trim()
        val uid = parseUid(rawUid)
            ?: throw ToolFailure("coolapk_user_feeds 需要 uid：纯数字或主页链接。收到的是「" + rawUid + "」。")
        val startPage = CoolapkArgs.int(arguments, "page", 1).coerceIn(1, COOLAPK_PAGE_MAX)
        val pages = CoolapkArgs.int(arguments, "pages", 1).coerceIn(1, 10)
        val keyword = CoolapkArgs.str(arguments, "keyword").trim()
        val sortRaw = CoolapkArgs.str(arguments, "sort", "default").trim().lowercase()
        val sort = when (sortRaw) {
            "hot" -> "hot"
            "latest" -> "latest"
            else -> "default"
        }
        val modeRaw = CoolapkArgs.str(arguments, "keyword_mode", "any").trim().lowercase()
        val requireAll = modeRaw == "all"
        val terms = CoolapkKeyword.terms(keyword)

        val collected = ArrayList<JsonObject>()
        var rawSeen = 0
        var page = startPage
        var fetched = 0
        var lastFill = 0
        var lastPage = startPage
        var lastHasMore: Boolean? = null
        // 整个调用共用一个截止时间：首屏至少取一页，之后每页发请求前先看预算
        val deadline = deadlineFromNow()
        var stopNote: String? = null
        while (fetched < pages) {
            if (fetched > 0 && remainingMs(deadline) <= 0) {
                stopNote = "时间预算 " + (TOOL_BUDGET_MS / 1000) + " 秒用尽，只抓了 " + fetched + " 页"
                break
            }
            val result = fetchUserFeeds(client, uid, page)
            lastPage = page
            lastFill = result.filled
            lastHasMore = result.hasMore
            rawSeen += lastFill
            for (row in result.rows) {
                if (CoolapkKeyword.matches(row, terms, requireAll)) collected.add(row)
            }
            fetched++
            // 优先用接口标记；没给标记时只在本页完全没有数据时停，不能拿“不满一页”当末页。
            if (lastHasMore == false || result.rows.isEmpty()) break
            page++
        }

        val seen = HashSet<Long>()
        val unique = collected.filter { row ->
            val id = CoolapkFormat.long(row, "id")
            id == 0L || seen.add(id)
        }
        val items = unique.map { CoolapkFeedItem.fromApi(it) }
        val sorted = when (sort) {
            "hot" -> items.sortedByDescending { it.postScore }
            "latest" -> items.sortedByDescending { it.dateline }
            else -> items
        }

        val sb = StringBuilder()
        sb.append("用户 ").append(uid).append(" 的动态：抓取 ").append(fetched).append(" 页（第 ")
        sb.append(startPage).append(" 页起），接口原始 ").append(rawSeen).append(" 条，可用 ")
        sb.append(unique.size).append(" 条")
        if (keyword.isNotEmpty()) {
            sb.append("（关键词「").append(keyword).append("」")
            sb.append(if (requireAll) "全部命中" else "任一命中").append("）")
        }
        if (sort != "default") sb.append("，按 ").append(sort).append(" 排序")
        sb.append('\n')
        if (stopNote != null) sb.append("注意：").append(stopNote).append("。\n")
        sb.append("\n")
        if (sorted.isEmpty()) {
            if (keyword.isNotEmpty() && rawSeen > 0) {
                sb.append("这些页里没有命中「").append(keyword).append("」的动态：把 keyword_mode 设成 any、")
                sb.append("或换更短的词、或加大 pages 再试。\n")
            } else {
                sb.append("这个用户在这几页没有公开动态（可能只发图文、设了私密，或 uid 不是本人）。\n")
            }
        } else {
            sb.append(listTrimHint()).append('\n')
            // 累计字符上限：10 页 × 10 条 × 400 字能到 5 万字符，超了就停并明说还有多少条
            val rendered = CoolapkFormat.feedListTextLimited(sorted, COOLAPK_LIST_CONTENT_MAX, COOLAPK_LIST_TOTAL_MAX)
            sb.append(rendered.first)
            // 条数与“未输出”已在 feedListTextLimited 里写明，这里只补翻页动作
            if (rendered.second < sorted.size) {
                sb.append("分页说明：可用 page 翻页或减小 pages 再取剩余条目。\n")
            }
        }
        sb.append(listPagingFooter(lastPage, lastFill, COOLAPK_PAGE_SIZE, lastHasMore))
        sb.toString()
    }
}

internal class CoolapkAuthorTool(private val client: CoolapkHttpClient) : LocalMcpTool {

    override val name: String = "coolapk_author"

    override val description: String =
        "查看酷安创作者的画像：等级、粉丝数、精发度（粉丝/动态数）、分级（领域顶流/大佬/活跃/普通）、" +
            "专长领域，以及最近的代表动态。"

    override val inputSchemaJson: String = """
        {
          "type": "object",
          "properties": {
            "uid": {
              "type": "string",
              "description": "用户 uid（纯数字）或主页链接"
            }
          },
          "required": ["uid"],
          "additionalProperties": false
        }
    """.trimIndent()

    override suspend fun call(arguments: JsonObject): LocalMcpToolResult = runTool {
        val rawUid = CoolapkArgs.str(arguments, "uid").trim()
        val uid = parseUid(rawUid)
            ?: throw ToolFailure("coolapk_author 需要 uid：纯数字或主页链接。收到的是「" + rawUid + "」。")
        val user = fetchUser(client, uid)
        val result = fetchUserFeeds(client, uid, 1)
        val items = result.rows.map { CoolapkFeedItem.fromApi(it) }
            .sortedByDescending { it.postScore }
        val texts = items.map { it.title + " " + it.content }

        val sb = StringBuilder()
        sb.append(CoolapkFormat.authorTierText(user, texts))
        sb.append('\n')
        sb.append("近期动态 ").append(items.size).append(" 条（第 1 页）\n")
        if (items.isEmpty()) {
            sb.append("  （没有公开动态）\n")
        } else {
            sb.append(listTrimHint()).append('\n')
            sb.append(CoolapkFormat.feedListText(items.take(5), COOLAPK_LIST_CONTENT_MAX))
        }
        if (result.hasMore == true || result.filled >= COOLAPK_PAGE_SIZE) {
            sb.append("要看全部历史动态用 coolapk_user_feeds(uid=").append(uid).append(")；")
        }
        sb.append("要按关键词做主题摘要用 coolapk_author_digest(uid=").append(uid).append(")。\n")
        sb.toString()
    }
}

internal class CoolapkAuthorDigestTool(private val client: CoolapkHttpClient) : LocalMcpTool {

    override val name: String = "coolapk_author_digest"

    override val description: String =
        "按关键词对酷安作者的多页动态做主题摘要：统计命中量、平均互动、热度最高的若干条代表动态，" +
            "并给出作者分级与专长推断。适合判断“这个人在某个话题上是否靠谱”。"

    override val inputSchemaJson: String = """
        {
          "type": "object",
          "properties": {
            "uid": {
              "type": "string",
              "description": "用户 uid（纯数字）或主页链接"
            },
            "keyword": {
              "type": "string",
              "description": "主题关键词，多个词用空格分隔；留空表示不过滤，直接对最近动态做摘要"
            },
            "pages": {
              "type": "integer",
              "default": 2,
              "minimum": 1,
              "maximum": 10,
              "description": "抓取页数（每页 10 条）"
            },
            "top": {
              "type": "integer",
              "default": 10,
              "minimum": 1,
              "maximum": 30,
              "description": "输出多少条代表动态（按热度排序后取前 N）"
            },
            "keyword_mode": {
              "type": "string",
              "enum": ["any", "all"],
              "default": "any",
              "description": "关键词匹配模式：any 任一命中、all 全部命中"
            }
          },
          "required": ["uid"],
          "additionalProperties": false
        }
    """.trimIndent()

    override suspend fun call(arguments: JsonObject): LocalMcpToolResult = runTool {
        val rawUid = CoolapkArgs.str(arguments, "uid").trim()
        val uid = parseUid(rawUid)
            ?: throw ToolFailure("coolapk_author_digest 需要 uid：纯数字或主页链接。收到的是「" + rawUid + "」。")
        val keyword = CoolapkArgs.str(arguments, "keyword").trim()
        val pages = CoolapkArgs.int(arguments, "pages", 2).coerceIn(1, 10)
        val top = CoolapkArgs.int(arguments, "top", 10).coerceIn(1, 30)
        val modeRaw = CoolapkArgs.str(arguments, "keyword_mode", "any").trim().lowercase()
        val requireAll = modeRaw == "all"
        val terms = CoolapkKeyword.terms(keyword)

        val collected = ArrayList<JsonObject>()
        var rawSeen = 0
        var page = 1
        var fetched = 0
        // 与 user_feeds 同口径：首屏至少取一页，之后每页前检查总预算
        val deadline = deadlineFromNow()
        var stopNote: String? = null
        while (fetched < pages) {
            if (fetched > 0 && remainingMs(deadline) <= 0) {
                stopNote = "时间预算 " + (TOOL_BUDGET_MS / 1000) + " 秒用尽，只抓了 " + fetched + " 页"
                break
            }
            val result = fetchUserFeeds(client, uid, page)
            rawSeen += result.filled
            for (row in result.rows) {
                if (CoolapkKeyword.matches(row, terms, requireAll)) collected.add(row)
            }
            fetched++
            // 与 user_feeds 同口径：接口标记优先，没有标记时只有空页才算到底。
            if (result.hasMore == false || result.rows.isEmpty()) break
            page++
        }

        val seen = HashSet<Long>()
        val unique = collected.filter { row ->
            val id = CoolapkFormat.long(row, "id")
            id == 0L || seen.add(id)
        }
        val all = unique.map { CoolapkFeedItem.fromApi(it) }
            .sortedByDescending { it.postScore }
        val picked = all.take(top)

        // 作者资料是补充信息：预算不足或请求失败都不能拖垮摘要，退化成只有 uid 的空壳继续
        var user = CoolapkUserItem(uid = uid)
        var userNote: String? = null
        if (remainingMs(deadline) < EXTRA_BUDGET_MS) {
            userNote = "时间预算不足，未取作者资料（等级/粉丝/认证缺失）"
        } else {
            try {
                user = fetchUser(client, uid)
            } catch (e: kotlin.coroutines.cancellation.CancellationException) {
                throw e
            } catch (e: Exception) {
                userNote = "作者资料获取失败（" + (e.message ?: e.javaClass.simpleName) + "）"
            }
        }
        val sb = StringBuilder()
        sb.append(CoolapkFormat.authorTierText(user, all.map { it.title + " " + it.content }))
        sb.append('\n')
        sb.append("摘要范围：抓取 ").append(fetched).append(" 页，原始 ").append(rawSeen)
        sb.append(" 条，可用 ").append(unique.size).append(" 条")
        if (keyword.isNotEmpty()) {
            sb.append("（关键词「").append(keyword).append("」")
            sb.append(if (requireAll) "全部命中" else "任一命中").append("）")
        }
        sb.append('\n')
        if (stopNote != null) sb.append("注意：").append(stopNote).append("。\n")
        if (userNote != null) sb.append("注意：").append(userNote).append("\n")

        if (all.isEmpty()) {
            sb.append("没有可用动态：这个作者在抓取范围内没有相关内容。可以加大 pages，")
            sb.append("或把 keyword_mode 改成 any、把关键词拆短。\n")
            return@runTool sb.toString()
        }

        val totalLike = all.sumOf { it.likeNum }
        val totalReply = all.sumOf { it.replyNum }
        val totalForward = all.sumOf { it.forwardNum }
        val maxScore = all.first().postScore
        sb.append("统计：平均赞 ").append(totalLike / all.size)
        sb.append("，平均回复 ").append(totalReply / all.size)
        sb.append("，平均转发 ").append(totalForward / all.size)
        sb.append("，最高热度 ").append(maxScore)
        val times = all.map { it.dateline }.filter { it.isNotEmpty() }
        if (times.isNotEmpty()) {
            sb.append("，时间跨度 ").append(times.minOrNull() ?: "").append(" ~ ").append(times.maxOrNull() ?: "")
        }
        sb.append('\n')

        sb.append("\n【代表动态 top ").append(picked.size).append("】\n")
        sb.append(listTrimHint()).append('\n')
        val rendered = CoolapkFormat.feedListTextLimited(picked, COOLAPK_LIST_CONTENT_MAX, COOLAPK_LIST_TOTAL_MAX)
        sb.append(rendered.first)
        if (all.size > picked.size) {
            sb.append("另有 ").append(all.size - picked.size).append(" 条命中未列出，可调大 top 或用 coolapk_user_feeds 翻页。\n")
        }
        sb.toString()
    }
}

internal class CoolapkHomeTool(private val client: CoolapkHttpClient) : LocalMcpTool {

    override val name: String = "coolapk_home"

    override val description: String =
        "读取酷安首页各条信息流：推荐、关注、动态、热门、最新。返回标题、作者、互动数、发布时间与链接，并给出下一页页码。"

    override val inputSchemaJson: String = """
        {
          "type": "object",
          "properties": {
            "tab": {
              "type": "string",
              "enum": ["recommend", "follow", "dynamic", "hot", "latest"],
              "default": "recommend",
              "description": "信息流：recommend 推荐、follow/dynamic 关注、hot 热门、latest 最新；也接受中文 推荐/关注/动态/热门/最新"
            },
            "page": {
              "type": "integer",
              "default": 1,
              "minimum": 1,
              "maximum": 1000,
              "description": "页码，从 1 开始"
            }
          },
          "additionalProperties": false
        }
    """.trimIndent()

    override suspend fun call(arguments: JsonObject): LocalMcpToolResult = runTool {
        val tabRaw = CoolapkArgs.str(arguments, "tab", "recommend").trim()
        val page = CoolapkArgs.int(arguments, "page", 1).coerceIn(1, COOLAPK_PAGE_MAX)
        val lower = tabRaw.lowercase()
        val tab = when (lower) {
            "recommend", "推荐" -> "recommend"
            "follow", "关注" -> "follow"
            "dynamic", "动态" -> "dynamic"
            "hot", "热门" -> "hot"
            "latest", "最新" -> "latest"
            else -> "recommend"
        }
        val recognized = lower == "recommend" || lower == "推荐" ||
            lower == "follow" || lower == "关注" ||
            lower == "dynamic" || lower == "动态" ||
            lower == "hot" || lower == "热门" ||
            lower == "latest" || lower == "最新"
        val fallbackHint = if (tabRaw.isNotEmpty() && !recognized) {
            "tab=「" + tabRaw + "」不认识，已回落到推荐流；可用 recommend / follow / dynamic / hot / latest。\n"
        } else {
            ""
        }

        val query = linkedMapOf("page" to page.toString())
        val path = when (tab) {
            "recommend" -> "/v6/main/indexV8"
            "follow", "dynamic" -> {
                query["url"] = "/page?url=V9_HOME_TAB_FOLLOW"
                "/v6/page/dataList"
            }
            "hot" -> {
                query["url"] = "/feed/hotList"
                "/v6/page/dataList"
            }
            else -> {
                query["url"] = "/feed/newestList"
                "/v6/page/dataList"
            }
        }
        val raw = client.request("GET", path, query)
        val result = CoolapkFormat.parseFeedList(CoolapkFormat.dataOf(raw))
        val items = result.first.map { CoolapkFeedItem.fromApi(it) }

        val sb = StringBuilder()
        sb.append(fallbackHint)
        sb.append("首页 ").append(tab).append(" 流 page=").append(page)
        sb.append("：接口返回 ").append(result.second).append(" 条，可用动态 ").append(items.size).append(" 条\n\n")
        if (items.isEmpty()) {
            sb.append("这一页没有动态：推荐流在未登录时经常返回空，关注流需要有效登录态；")
            sb.append("可以换 page，或改用 coolapk_home(tab=\"hot\") / coolapk_board(board=\"hot\")。\n")
        } else {
            sb.append(listTrimHint()).append('\n')
            sb.append(CoolapkFormat.feedListText(items, COOLAPK_LIST_CONTENT_MAX))
        }
        sb.append(listPagingFooter(page, result.second, COOLAPK_PAGE_SIZE, moreFromRaw(raw)))
        sb.toString()
    }
}

internal class CoolapkBoardTool(private val client: CoolapkHttpClient) : LocalMcpTool {

    override val name: String = "coolapk_board"

    override val description: String =
        "读取酷安某个板块（频道）的动态列表：热榜、快讯、头条、话题、视频、问答、二手、数码、手机、电脑、" +
            "系统ROM、摄影、美化、开箱、汽车、外设、酷图、好物、新机等。返回标题、作者、互动数、时间与链接。"

    override val inputSchemaJson: String = """
        {
          "type": "object",
          "properties": {
            "board": {
              "type": "string",
              "description": "板块：可传 id（如 hot、phone、secondhand）、中文名（如 热榜、手机、二手交易），或带 / 与 # 的 dataList url"
            },
            "page": {
              "type": "integer",
              "default": 1,
              "minimum": 1,
              "maximum": 1000,
              "description": "页码，从 1 开始"
            }
          },
          "required": ["board"],
          "additionalProperties": false
        }
    """.trimIndent()

    override suspend fun call(arguments: JsonObject): LocalMcpToolResult = runTool {
        val rawBoard = CoolapkArgs.str(arguments, "board").trim()
        if (rawBoard.isEmpty()) {
            throw ToolFailure("coolapk_board 需要 board：可用板块 id 有 " + CoolapkBoards.idList() + "。")
        }
        val entry = CoolapkBoards.resolve(rawBoard)
            ?: throw ToolFailure("未知板块「" + rawBoard + "」：可用 id 有 " + CoolapkBoards.idList() +
                "；也可以直接传中文名，或传带 / 或 # 的 dataList url。")
        val page = CoolapkArgs.int(arguments, "page", 1).coerceIn(1, COOLAPK_PAGE_MAX)
        val raw = client.request(
            "GET",
            "/v6/page/dataList",
            linkedMapOf("url" to entry.url, "page" to page.toString()),
        )
        val result = CoolapkFormat.parseFeedList(CoolapkFormat.dataOf(raw))
        val items = result.first.map { CoolapkFeedItem.fromApi(it) }

        val sb = StringBuilder()
        sb.append("板块 ").append(entry.name).append("（").append(entry.id).append("） page=").append(page)
        sb.append("：接口返回 ").append(result.second).append(" 条，可用动态 ").append(items.size).append(" 条\n\n")
        if (items.isEmpty()) {
            sb.append("这个板块这一页没有动态：可能空板块、需要登录，或页码越界；换 page 或换板块再试。\n")
        } else {
            sb.append(listTrimHint()).append('\n')
            sb.append(CoolapkFormat.feedListText(items, COOLAPK_LIST_CONTENT_MAX))
        }
        sb.append(listPagingFooter(page, result.second, COOLAPK_PAGE_SIZE, moreFromRaw(raw)))
        sb.toString()
    }
}
