package com.sukisu.ultra.ai

import com.sukisu.ultra.ai.R
import com.sukisu.ultra.ai.api.AiThemeStoreService
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * 主题商店工具组：把 [AiThemeStoreService] 的十一个动作暴露成模型工具。
 *
 * 这一层只做助手侧的三件事，真正的网络请求与本地包管理都在宿主侧的
 * AiThemeStoreController 里：
 *  1) 能力开关：浏览类走 THEME_STORE_READ，会产生副作用或对外发言的走 THEME_STORE_WRITE，
 *     没开就抛权限卡片，别让模型硬试；
 *  2) 不碰 root：商店是纯网络 + 本机文件操作，和 ksud 无关，所以这里一律不调 requireRoot；
 *  3) 确认卡：五个写操作全部 force = true 且 allowRemember = false。下载会消耗流量、
 *     评论发布后本工具删不掉、关注会改作者动态、下架会让别人下载不到，这些都没有
 *     「一次同意、之后免问」的道理，所以连「记住」都不留。
 *
 * scope 里带上了动作的关键参数（主题 id、版本、作者 hash、关注方向），
 * 换一个对象就是另一次动作，不会被上一次的同意顶替。
 */
internal object ThemeStoreToolGroup : AiToolGroup {

    /** 宿主没有挂载主题商店服务时的统一回话，提示模型别自己编流程。 */
    private const val NO_SERVICE =
        "This manager build does not expose the theme store. Tell the user to update the manager app."

    // 确认卡标题。主题商店这五个动作彼此差别很大（下载 / 删除 / 公开发言 / 关注 / 下架），
    // 共用的 R.string.ai_approval_setting 文案是「修改助手设置」，对它们都是错的描述，
    // 所以按动作各配一条 ai_approval_theme_store_* 资源（双语各一份）；
    // 正文里再引用已有的 ai_risk_body_theme_store_write。

    /** 目录检索的默认排序与分页口径，与数据层保持一致。 */
    private const val DEFAULT_SORT = "latest"
    private const val DEFAULT_LIMIT = 20
    private const val MAX_LIMIT = 50

    override val tools: List<AiToolSpec> = listOf(
        AiToolSpec(
            name = "theme_store_overview",
            description = "Read the theme store state of this device: store address, whether an" +
                " account is signed in, the author name, how many packages are downloaded and how" +
                " many history entries exist. Read-only, needs no root, no arguments. Call it first" +
                " so you know whether a later download or comment is even possible.",
            parameters = AiTools.objectSchema(),
        ),
        AiToolSpec(
            name = "theme_store_search",
            description = "Search the public theme catalog. All arguments are optional: omit query" +
                " to browse, omit tag to search every category. Results are a page of rendered" +
                " lines with theme ids, which the other theme store tools accept. Read-only.",
            parameters = AiTools.objectSchema(
                "query" to AiTools.stringSchema(
                    "Free-text search over theme names, descriptions and authors. Leave it out to" +
                        " list the catalog without a keyword.",
                ),
                "tag" to AiTools.stringSchema(
                    "Category tag to filter by, exactly as the catalog shows it. Leave it out for" +
                        " every category.",
                ),
                "sort" to AiTools.enumSchema(
                    "Ordering of the results. Defaults to latest.",
                    AiThemeStoreService.SORTS,
                ),
                "offset" to intSchema("How many results to skip, for paging. Defaults to 0."),
                "limit" to intSchema(
                    "How many results to return, 1 to " + MAX_LIMIT + ". Defaults to " +
                        DEFAULT_LIMIT + ".",
                ),
            ),
        ),
        AiToolSpec(
            name = "theme_store_downloads",
            description = "List the theme packages already downloaded onto this device, with the" +
                " package ids that theme_store_delete_download takes. Read-only.",
            parameters = AiTools.objectSchema(),
        ),
        AiToolSpec(
            name = "theme_store_history",
            description = "Read the browse and download history of the theme store account on this" +
                " device. Read-only.",
            parameters = AiTools.objectSchema(),
        ),
        AiToolSpec(
            name = "theme_store_comments",
            description = "Read the public comments of one theme, newest first, in pages." +
                " Read-only.",
            parameters = AiTools.objectSchema(
                "theme_id" to AiTools.stringSchema(
                    "Theme id exactly as listed by theme_store_search or theme_store_my_themes.",
                ),
                "offset" to intSchema("How many comments to skip, for paging. Defaults to 0."),
                required = listOf("theme_id"),
            ),
        ),
        AiToolSpec(
            name = "theme_store_my_themes",
            description = "List the themes published by the signed-in account, with the theme ids" +
                " that theme_store_withdraw takes. Read-only.",
            parameters = AiTools.objectSchema(),
        ),
        AiToolSpec(
            name = "theme_store_download",
            description = "Download one theme package from the store onto this device. It uses the" +
                " device network and storage, so a large package on a slow connection takes a while" +
                " and can cost mobile data. Only this device changes: the package lands in the local" +
                " theme list and is applied from the app afterwards, nothing on the store changes." +
                " Ask the user before calling this.",
            parameters = AiTools.objectSchema(
                "theme_id" to AiTools.stringSchema(
                    "Theme id exactly as listed by theme_store_search.",
                ),
                "version" to AiTools.stringSchema(
                    "Version to download. Leave it out for the latest published version.",
                ),
                required = listOf("theme_id"),
            ),
        ),
        AiToolSpec(
            name = "theme_store_delete_download",
            description = "Delete one theme package that was downloaded onto this device. The theme" +
                " on the store is untouched, so it can be downloaded again, but that download uses" +
                " the network once more. A theme currently applied may fall back to the default" +
                " look. There is no undo here. Ask the user before calling this.",
            parameters = AiTools.objectSchema(
                "package_id" to AiTools.stringSchema(
                    "Local package id exactly as listed by theme_store_downloads, not the theme id.",
                ),
                required = listOf("package_id"),
            ),
        ),
        AiToolSpec(
            name = "theme_store_post_comment",
            description = "Publish a comment on a theme as the signed-in account. The comment is" +
                " public and visible to everyone, and this tool cannot edit or delete it afterwards;" +
                " only the user can remove it from the app. Quote the exact text in the chat before" +
                " calling this and let the user approve it.",
            parameters = AiTools.objectSchema(
                "theme_id" to AiTools.stringSchema(
                    "Theme id exactly as listed by theme_store_search.",
                ),
                "body" to AiTools.stringSchema(
                    "The comment text to publish, as the user wrote it. Keep it short and never" +
                        " invent opinions the user did not express.",
                ),
                required = listOf("theme_id", "body"),
            ),
        ),
        AiToolSpec(
            name = "theme_store_follow",
            description = "Follow or unfollow a theme author as the signed-in account. This changes" +
                " the author feed and the recommendations of the store account on this device; it" +
                " is reversible by calling again with the opposite value. Ask the user before" +
                " calling this.",
            parameters = AiTools.objectSchema(
                "author_hash" to AiTools.stringSchema(
                    "Author hash exactly as the store shows it, for example next to a theme in" +
                        " theme_store_search.",
                ),
                "follow" to AiTools.boolSchema(
                    "true to follow the author, false to unfollow.",
                ),
                required = listOf("author_hash", "follow"),
            ),
        ),
        AiToolSpec(
            name = "theme_store_withdraw",
            description = "Withdraw one theme that the signed-in account published. After this other" +
                " users can no longer find or download it, and this tool cannot republish it." +
                " Only works for a theme listed by theme_store_my_themes. Ask the user before" +
                " calling this.",
            parameters = AiTools.objectSchema(
                "theme_id" to AiTools.stringSchema(
                    "Theme id exactly as listed by theme_store_my_themes.",
                ),
                required = listOf("theme_id"),
            ),
        ),
    )

    override suspend fun run(context: AiToolContext): String = when (context.name) {
        "theme_store_overview" -> overview(context)
        "theme_store_search" -> search(context)
        "theme_store_downloads" -> downloads(context)
        "theme_store_history" -> history(context)
        "theme_store_comments" -> comments(context)
        "theme_store_my_themes" -> myThemes(context)
        "theme_store_download" -> download(context)
        "theme_store_delete_download" -> deleteDownload(context)
        "theme_store_post_comment" -> postComment(context)
        "theme_store_follow" -> follow(context)
        "theme_store_withdraw" -> withdraw(context)
        else -> error("ThemeStoreToolGroup does not handle the tool " + context.name)
    }

    // ---------- 只读：只要 THEME_STORE_READ，不碰 root、不弹确认卡 ----------

    private suspend fun overview(context: AiToolContext): String {
        context.requireCapability(AiCapability.THEME_STORE_READ)
        val service = context.host.themeStore ?: return NO_SERVICE
        return service.overview()
    }

    private suspend fun search(context: AiToolContext): String {
        context.requireCapability(AiCapability.THEME_STORE_READ)
        val service = context.host.themeStore ?: return NO_SERVICE
        val query = context.args.string("query")?.trim().orEmpty()
        val tag = context.args.string("tag")?.trim().orEmpty()
        val sort = context.args.string("sort")?.trim()?.lowercase() ?: DEFAULT_SORT
        if (sort !in AiThemeStoreService.SORTS) {
            return "Error: sort must be one of " + AiThemeStoreService.SORTS.joinToString(", ") + "."
        }
        val offset = (context.args.int("offset") ?: 0).coerceAtLeast(0)
        val limit = (context.args.int("limit") ?: DEFAULT_LIMIT).coerceIn(1, MAX_LIMIT)
        return service.catalog(query, tag, sort, offset, limit)
    }

    private suspend fun downloads(context: AiToolContext): String {
        context.requireCapability(AiCapability.THEME_STORE_READ)
        val service = context.host.themeStore ?: return NO_SERVICE
        return service.downloads()
    }

    private suspend fun history(context: AiToolContext): String {
        context.requireCapability(AiCapability.THEME_STORE_READ)
        val service = context.host.themeStore ?: return NO_SERVICE
        return service.history()
    }

    private suspend fun comments(context: AiToolContext): String {
        context.requireCapability(AiCapability.THEME_STORE_READ)
        val service = context.host.themeStore ?: return NO_SERVICE
        val themeId = context.args.requiredString("theme_id").trim()
        if (themeId.isEmpty()) return "Error: theme_id is empty."
        val offset = (context.args.int("offset") ?: 0).coerceAtLeast(0)
        return service.comments(themeId, offset)
    }

    private suspend fun myThemes(context: AiToolContext): String {
        context.requireCapability(AiCapability.THEME_STORE_READ)
        val service = context.host.themeStore ?: return NO_SERVICE
        return service.myThemes()
    }

    // ---------- 写：要 THEME_STORE_WRITE，不要 root（商店是网络操作），一律 force + 不记同意 ----------

    private suspend fun download(context: AiToolContext): String {
        context.requireCapability(AiCapability.THEME_STORE_WRITE)
        val service = context.host.themeStore ?: return NO_SERVICE
        val themeId = context.args.requiredString("theme_id").trim()
        if (themeId.isEmpty()) return "Error: theme_id is empty."
        val version = context.args.string("version")?.trim().orEmpty()

        val detail = buildList {
            add("theme: " + themeId)
            add("version: " + (if (version.isEmpty()) "latest" else version))
            add("action: download this theme package from the store onto this device")
            add("the download uses the device network and storage and can be large on a slow connection")
            add("it only affects this device: the package appears in the local theme list and is applied from the app")
            add(aiContext.getString(R.string.ai_risk_body_theme_store_write))
        }.joinToString("\n")

        val approved = context.confirm(
            title = aiContext.getString(R.string.ai_approval_theme_store_download),
            detail = detail,
            // 写操作一律 force：不依赖「免确认」设置。
            force = true,
            // 下载会消耗流量，不允许把这次同意存下来复用。
            allowRemember = false,
            scope = "theme_store_download:" + themeId + ":" + version,
        )
        if (!approved) return context.denied()
        return service.download(themeId, version, context.onProgress)
    }

    private suspend fun deleteDownload(context: AiToolContext): String {
        context.requireCapability(AiCapability.THEME_STORE_WRITE)
        val service = context.host.themeStore ?: return NO_SERVICE
        val packageId = context.args.requiredString("package_id").trim()
        if (packageId.isEmpty()) return "Error: package_id is empty."

        val detail = buildList {
            add("local package: " + packageId)
            add("action: delete this downloaded theme package from this device")
            add("the theme on the store is not touched, so downloading it again is possible but uses the network once more")
            add("a theme that is currently applied may fall back to the default look")
            add(aiContext.getString(R.string.ai_risk_body_theme_store_write))
        }.joinToString("\n")

        val approved = context.confirm(
            title = aiContext.getString(R.string.ai_approval_theme_store_delete_download),
            detail = detail,
            force = true,
            // 本机包删掉后没有撤销路径，不允许记住这次同意。
            allowRemember = false,
            scope = "theme_store_delete_download:" + packageId,
        )
        if (!approved) return context.denied()
        return service.deleteDownload(packageId)
    }

    private suspend fun postComment(context: AiToolContext): String {
        context.requireCapability(AiCapability.THEME_STORE_WRITE)
        val service = context.host.themeStore ?: return NO_SERVICE
        val themeId = context.args.requiredString("theme_id").trim()
        if (themeId.isEmpty()) return "Error: theme_id is empty."
        val body = context.args.requiredString("body").trim()
        if (body.isEmpty()) return "Error: body is empty."

        val detail = buildList {
            add("theme: " + themeId)
            add("comment: " + body)
            add("action: publish this comment publicly as the signed-in account")
            add("after it is posted this tool cannot edit or delete it; only the user can remove it from the app")
            add(aiContext.getString(R.string.ai_risk_body_theme_store_write))
        }.joinToString("\n")

        val approved = context.confirm(
            title = aiContext.getString(R.string.ai_approval_theme_store_post_comment),
            detail = detail,
            force = true,
            // 公开发言且本工具删不掉，不允许记住这次同意。
            allowRemember = false,
            scope = "theme_store_post_comment:" + themeId,
        )
        if (!approved) return context.denied()
        return service.postComment(themeId, body)
    }

    private suspend fun follow(context: AiToolContext): String {
        context.requireCapability(AiCapability.THEME_STORE_WRITE)
        val service = context.host.themeStore ?: return NO_SERVICE
        val authorHash = context.args.requiredString("author_hash").trim()
        if (authorHash.isEmpty()) return "Error: author_hash is empty."
        val follow = context.args.requiredBoolean("follow")

        val detail = buildList {
            add("author: " + authorHash)
            add("change: " + (if (follow) "follow" else "unfollow"))
            add("action: change the follow state of this author for the signed-in account")
            add("it changes the author feed and the recommendations the store shows on this device")
            add(aiContext.getString(R.string.ai_risk_body_theme_store_write))
        }.joinToString("\n")

        val approved = context.confirm(
            title = aiContext.getString(R.string.ai_approval_theme_store_follow),
            detail = detail,
            force = true,
            // 关注虽然可逆，但它改的是账号在商店里的社交状态，不提供「记住」。
            allowRemember = false,
            scope = "theme_store_follow:" + authorHash + ":" + follow,
        )
        if (!approved) return context.denied()
        return service.follow(authorHash, follow)
    }

    private suspend fun withdraw(context: AiToolContext): String {
        context.requireCapability(AiCapability.THEME_STORE_WRITE)
        val service = context.host.themeStore ?: return NO_SERVICE
        val themeId = context.args.requiredString("theme_id").trim()
        if (themeId.isEmpty()) return "Error: theme_id is empty."

        val detail = buildList {
            add("theme: " + themeId)
            add("action: withdraw this theme that the signed-in account published")
            add("after that other users can no longer find or download it")
            add("this tool cannot republish it")
            add(aiContext.getString(R.string.ai_risk_body_theme_store_write))
        }.joinToString("\n")

        val approved = context.confirm(
            title = aiContext.getString(R.string.ai_approval_theme_store_withdraw),
            detail = detail,
            force = true,
            // 下架影响其他用户，且本工具不能重新上架，不允许记住这次同意。
            allowRemember = false,
            scope = "theme_store_withdraw:" + themeId,
        )
        if (!approved) return context.denied()
        return service.withdraw(themeId)
    }

    /** 整型参数 schema：AiTools.intSchema 是 private，这里按同一口径手拼一份。 */
    private fun intSchema(description: String): JsonObject = buildJsonObject {
        put("type", "integer")
        put("description", description)
    }
}
