package com.sukisu.ultra.ai.host

import android.content.Context
import com.sukisu.ultra.R
import com.sukisu.ultra.ai.api.AiThemeStoreService
import com.sukisu.ultra.data.model.AccountHistoryItem
import com.sukisu.ultra.data.model.AccountSession
import com.sukisu.ultra.data.model.AccountThemeSummary
import com.sukisu.ultra.data.model.ThemeComment
import com.sukisu.ultra.data.model.ThemeStoreEntry
import com.sukisu.ultra.data.repository.AccountRepository
import com.sukisu.ultra.data.repository.SettingsRepository
import com.sukisu.ultra.data.repository.SettingsRepositoryImpl
import com.sukisu.ultra.data.repository.ThemeDownloadInput
import com.sukisu.ultra.data.repository.ThemeDownloadStore
import com.sukisu.ultra.data.repository.ThemeStoreDefaults
import com.sukisu.ultra.data.repository.ThemeStoreRepository
import com.sukisu.ultra.ksuApp
import com.sukisu.ultra.ui.util.formatFileSize
import java.io.IOException
import java.net.URI
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 主题商店域的 AI 侧数据层入口：把 [ThemeStoreRepository]、[AccountRepository]、[ThemeDownloadStore]
 * 的结果翻译成模型能直接读的多行英文文本。
 *
 * 这一层只做四件事：解析参数、调数据层、按固定字段格式渲染、把异常折成一句英文。
 * 授权（能力开关、确认卡）在助手侧的工具组里做，这里不做拦截。
 *
 * 硬约束：返回体里绝不出现 themeStoreToken、账号密码、Cookie 或原始 JSON。
 * 商店地址一律经 [maskUrl] 只保留 scheme://host[:port]。
 */
object AiThemeStoreController : AiThemeStoreService {

    /** 目录页大小上限，与工具组的 MAX_LIMIT 对齐。 */
    private const val MAX_LIMIT = 50

    /** 评论正文长度上限：与评论输入框的 2000 字符限制保持一致。 */
    private const val MAX_COMMENT_LENGTH = 2000

    /** 评论本地分页的页大小：数据层不提供 offset，只能在本地切页。 */
    private const val COMMENT_PAGE_SIZE = 20

    /** 评论正文在输出里截断到 300 字，避免单条评论撑爆上下文。 */
    private const val COMMENT_PREVIEW_LENGTH = 300

    /** 与数据层同口径的主题 id 校验，用于在请求前挡掉明显非法的 id。 */
    private val THEME_ID_PATTERN = Regex("^[a-z0-9][a-z0-9-]{0,63}$")

    /** 作者哈希只放行安全字符：服务端哈希是不透明串，这里只挡空白/引号/控制字符。 */
    private val AUTHOR_HASH_PATTERN = Regex("^[A-Za-z0-9_-]{1,128}$")

    /** 目录/评论里第三方文本的截断长度上限。 */
    private const val NAME_CHARS = 60
    private const val AUTHOR_CHARS = 40
    private const val TAG_CHARS = 24
    private const val STATUS_CHARS = 40

    // ---------------------------------------------------------------- 概览

    override suspend fun overview(): String = ioCall("Failed to read the theme store overview") {
        val settings = settings()
        val base = currentBase(settings)
        val repository = themeStoreRepository()
        val account = accountRepository()
        val session = account.sessionFor(base)
        val records = downloadStore().list()
        val totalBytes = records.sumOf { it.size.coerceAtLeast(0L) }

        val builder = StringBuilder()
        builder.appendLine("Theme store overview")
        builder.appendLine("- Store: " + maskUrl(base))
        builder.appendLine("- Signed in: " + describeSignIn(session))
        if (session != null) {
            builder.appendLine("- Account: " + describeUser(session))
            builder.appendLine("- Active author: " + describeActiveAuthor(session))
        }
        builder.appendLine("- Author name on this device: " + settings.themeStoreAuthorName.trim().ifBlank { "not set" })
        builder.appendLine("- Downloaded packages: " + records.size + " (" + formatFileSize(totalBytes) + ")")
        builder.appendLine("- History entries: " + describeHistoryCount(account, base, session))
        builder.appendLine("- Candidate mirrors: " + describeMirrors(settings))
        builder.appendLine("- Sort options: " + AiThemeStoreService.SORTS.joinToString(", "))

        // 目录能否读到直接决定后面所有工具能不能用，所以顺手报一句，失败不影响概览本身。
        val cached = repository.cachedCatalog(base)
        builder.appendLine(
            "- Cached catalog: " + when {
                cached == null -> "none on this device"
                else -> cached.catalog.themes.size.toString() + " themes, generated " +
                    (cached.catalog.generatedAt?.takeIf { it.isNotBlank() } ?: "unknown")
            },
        )
        builder.toString().trimEnd()
    }

    // ---------------------------------------------------------------- 目录

    override suspend fun catalog(
        query: String,
        tag: String,
        sort: String,
        offset: Int,
        limit: Int,
    ): String = ioCall("Failed to load the theme store catalog") {
        val settings = settings()
        val base = currentBase(settings)
        val requested = sort.trim().lowercase(Locale.ROOT)
        val effective = if (requested in AiThemeStoreService.SORTS) requested else "latest"
        val start = offset.coerceAtLeast(0)
        val size = limit.coerceIn(1, MAX_LIMIT)
        val needle = query.trim()
        val wantedTag = tag.trim()

        val loaded = themeStoreRepository().loadCatalog(base, settings.themeStoreToken).getOrThrow()
        val all = loaded.catalog.themes
        val filtered = all.asSequence()
            .filter { matchesQuery(it, needle) }
            .filter { matchesTag(it, wantedTag) }
            .toList()
        val sorted = sortEntries(filtered, effective)
        val page = sorted.drop(start).take(size)

        val builder = StringBuilder()
        builder.appendLine("Theme store catalog")
        builder.appendLine("- Store: " + maskUrl(base))
        builder.appendLine("- Filter: query=" + (needle.ifBlank { "(none)" }) + ", tag=" + (wantedTag.ifBlank { "(none)" }))
        if (requested.isNotEmpty() && requested != effective) {
            builder.appendLine(
                "- Sort: " + effective + " (requested \"" + sort.trim() + "\" is not supported; fell back to " + effective +
                    ". Valid values: " + AiThemeStoreService.SORTS.joinToString(", ") + ")",
            )
        } else {
            builder.appendLine("- Sort: " + effective)
        }
        builder.appendLine(
            "- Page: offset=" + start + "/limit=" + size + "/total=" + sorted.size +
                " (matched " + sorted.size + " of " + all.size + " themes in the catalog)",
        )
        builder.appendLine("- Source: " + if (loaded.fromCache) "cached copy" else "live store")
        if (loaded.catalog.maintenance) {
            builder.appendLine("- Notice: the store reports maintenance mode; downloads may fail.")
        }
        builder.appendLine()
        if (page.isEmpty()) {
            builder.appendLine("No themes on this page.")
        } else {
            builder.appendLine("id | name | author | version | size | downloads | tags | updated")
            page.forEach { entry -> builder.appendLine(describeEntry(entry)) }
        }
        val next = start + page.size
        if (next < sorted.size) {
            builder.appendLine()
            builder.appendLine("More results: call this tool again with offset=" + next + ".")
        }
        builder.toString().trimEnd()
    }

    // ---------------------------------------------------------------- 本地下载

    override suspend fun downloads(): String = ioCall("Failed to list downloaded theme packages") {
        val records = downloadStore().list()
        val builder = StringBuilder()
        builder.appendLine("Downloaded theme packages")
        if (records.isEmpty()) {
            builder.appendLine("No theme package has been downloaded on this device yet.")
            return@ioCall builder.toString().trimEnd()
        }
        val totalBytes = records.sumOf { it.size.coerceAtLeast(0L) }
        builder.appendLine("- Count: " + records.size + " (" + formatFileSize(totalBytes) + ")")
        builder.appendLine("- Package ids below are local ids; pass them to the delete tool.")
        builder.appendLine()
        builder.appendLine("package_id | theme | author | version | size | downloaded")
        records.forEach { record ->
            builder.appendLine(
                record.key + " | " + record.name.ifBlank { record.themeId } + " | " +
                    record.author.ifBlank { "unknown" } + " | v" + record.version + " | " +
                    formatFileSize(record.size.coerceAtLeast(0L)) + " | " + formatEpoch(record.downloadedAt),
            )
        }
        builder.toString().trimEnd()
    }

    // ---------------------------------------------------------------- 浏览历史

    override suspend fun history(): String = ioCall("Failed to read the theme store history") {
        val settings = settings()
        val base = currentBase(settings)
        val account = accountRepository()
        val session = account.sessionFor(base) ?: throw notSignedIn()
        val viewed = account.themeHistory(base, "view").getOrThrow()
        val downloaded = account.themeHistory(base, "download").getOrThrow()
        val merged = (viewed + downloaded).sortedByDescending { it.createdAt }

        val builder = StringBuilder()
        builder.appendLine("Theme store history")
        builder.appendLine("- Account: " + describeUser(session))
        builder.appendLine("- Entries: " + merged.size + " (view=" + viewed.size + ", download=" + downloaded.size + ")")
        if (merged.isEmpty()) {
            builder.appendLine("No theme has been viewed or downloaded by this account yet.")
            return@ioCall builder.toString().trimEnd()
        }
        builder.appendLine()
        builder.appendLine("time | kind | theme | author | version | theme_id")
        merged.take(100).forEach { item -> builder.appendLine(describeHistoryItem(item)) }
        if (merged.size > 100) {
            builder.appendLine()
            builder.appendLine("- Truncated to the newest 100 entries.")
        }
        builder.toString().trimEnd()
    }

    // ---------------------------------------------------------------- 下载

    override suspend fun download(
        themeId: String,
        version: String,
        onProgress: (String) -> Unit,
    ): String = ioCall("Failed to download the theme package") {
        val id = themeId.trim()
        if (!THEME_ID_PATTERN.matches(id)) {
            return@ioCall "Error: \"" + themeId + "\" is not a valid theme id (lowercase letters, digits and dashes)."
        }
        val settings = settings()
        val base = currentBase(settings)
        val token = settings.themeStoreToken
        val repository = themeStoreRepository()
        // 必须强制拉最新目录：缓存里的 version/sha256 可能已经过期，照旧值下载会拿到不匹配的包。
        val loaded = repository.loadCatalog(base, token).getOrThrow()
        val entry = loaded.catalog.themes.firstOrNull { it.id == id }
            ?: return@ioCall "Error: theme \"" + id + "\" is not in the catalog. Call the catalog tool first to get a valid id."
        val wantedVersion = version.trim()
        // 目录条目只携带单一版本（entry.version 为单值、包路径 entry.path 也只有一个），
        // 服务端不保留旧版本：请求的版本对不上时在下载前明确拒绝，而不是下载完再提示。
        if (wantedVersion.isNotEmpty() && wantedVersion != entry.version.toString()) {
            return@ioCall "Error: the catalog exposes only v" + entry.version + " for \"" + id +
                "\"; requested version \"" + wantedVersion + "\" is not available. The store does not keep older versions."
        }

        onProgress("Starting download of " + entry.name + " v" + entry.version)
        val packageFile = repository.downloadTheme(
            entry = entry,
            baseUrl = base,
            token = token,
            onProgress = { fraction ->
                val percent = (fraction * 100f).toInt().coerceIn(0, 100)
                onProgress("Downloading " + percent + "%")
            },
            onTransferred = { done, total ->
                if (total > 0L) {
                    onProgress("Downloading " + formatFileSize(done) + " of " + formatFileSize(total))
                }
            },
        ).getOrThrow()

        val sourceId = "default"
        val record = downloadStore().save(
            ThemeDownloadInput(
                key = sourceId + "#" + entry.id,
                themeId = entry.id,
                sourceId = sourceId,
                baseUrl = base,
                name = entry.name,
                author = entry.author,
                version = entry.version,
                formatVersion = entry.formatVersion,
                size = entry.size,
                sha256 = entry.sha256,
                adaptive = entry.adaptive,
                dynamic = entry.dynamic,
                r18 = entry.r18,
                updatedAt = entry.updatedAt,
                tags = entry.tags,
                previewPath = entry.previewPath,
            ),
            packageFile,
        )

        val builder = StringBuilder()
        builder.appendLine("Download finished")
        builder.appendLine("- Theme: " + cleanDisplay(entry.name, NAME_CHARS) + " (" + entry.id + ")")
        builder.appendLine("- Author: " + cleanDisplay(entry.author.ifBlank { "unknown" }, AUTHOR_CHARS))
        builder.appendLine("- Version: v" + entry.version)
        builder.appendLine("- Bytes: " + formatFileSize(packageFile.length()) + " (" + packageFile.length() + " bytes)")
        // 只回文件名：沙盒私有目录的绝对路径模型用不上，回过去只会被原样念给用户。
        builder.appendLine("- Stored file: " + packageFile.name)
        if (record != null) {
            builder.appendLine("- Package id: " + record.key + " (use it with the delete tool)")
        } else {
            builder.appendLine("- Package id: unavailable; the package was fetched but the local index rejected it.")
        }
        builder.toString().trimEnd()
    }

    // ---------------------------------------------------------------- 删除本地包

    override suspend fun deleteDownload(packageId: String): String =
        ioCall("Failed to delete the downloaded theme package") {
            val wanted = packageId.trim()
            if (wanted.isEmpty()) {
                return@ioCall "Error: no downloaded theme package with id \"\". Call the downloads tool first."
            }
            val store = downloadStore()
            val records = store.list()
            // 先按包 id（sourceId#themeId）精确匹配；模型常把 themeId 当包 id 传进来，再退一步按 themeId 找。
            // 同一主题可能留了多个版本的包，回退匹配时把同 themeId 的记录一并删掉。
            val matched = when {
                records.any { it.key == wanted } -> records.filter { it.key == wanted }
                else -> records.filter { it.themeId == wanted }
            }
            if (matched.isEmpty()) {
                return@ioCall "Error: no downloaded theme package with id " + wanted +
                    ". Call the downloads tool first."
            }
            val keys = matched.map { it.key }.toSet()
            val freedBytes = matched.sumOf {
                runCatching { store.fileFor(it).length() }.getOrDefault(it.size.coerceAtLeast(0L))
            }
            val remaining = store.delete(keys)
            val names = matched.joinToString(", ") {
                it.name.ifBlank { it.themeId } + " v" + it.version
            }
            "Deleted " + matched.size + " package(s): " + names +
                ". Freed " + formatFileSize(freedBytes) +
                "; " + remaining.size + " package(s) left."
        }

    // ---------------------------------------------------------------- 评论

    override suspend fun comments(themeId: String, offset: Int): String =
        ioCall("Failed to read theme comments") {
            val id = themeId.trim()
            themeIdError(id)?.let { return@ioCall it }
            val settings = settings()
            val base = currentBase(settings)
            val response = accountRepository().comments(base, id).getOrThrow()
            val start = offset.coerceAtLeast(0)
            val all = response.comments
            val page = all.drop(start).take(COMMENT_PAGE_SIZE)

            val builder = StringBuilder()
            builder.appendLine("Theme comments")
            builder.appendLine(
                "- Theme: " + (response.theme?.name?.takeIf { it.isNotBlank() }
                    ?.let { cleanDisplay(it, NAME_CHARS) } ?: id),
            )
            // 与设置页一致：回复也算评论，否则用户看到的数字对不上。
            val totalComments = all.sumOf { 1 + it.replies.size }
            builder.appendLine(
                "- Total: " + totalComments + " comments (" + all.size + " top-level, " +
                    (totalComments - all.size) + " replies)",
            )
            builder.appendLine(
                "- Page: offset=" + start + "/limit=" + COMMENT_PAGE_SIZE +
                    " (the account API returns every comment at once, so paging happens on this device)",
            )
            if (response.retentionDays > 0L) {
                builder.appendLine("- Retention: comments are kept for " + response.retentionDays + " days.")
            }
            if (page.isEmpty()) {
                builder.appendLine("No comments on this page.")
                return@ioCall builder.toString().trimEnd()
            }
            builder.appendLine()
            builder.appendLine("author | time | visibility | replies | content")
            page.forEach { comment -> builder.appendLine(describeComment(comment)) }
            val next = start + page.size
            if (next < all.size) {
                builder.appendLine()
                builder.appendLine("More comments: call this tool again with offset=" + next + ".")
            }
            builder.toString().trimEnd()
        }

    override suspend fun postComment(themeId: String, body: String): String =
        ioCall("Failed to post the theme comment") {
            val id = themeId.trim()
            themeIdError(id)?.let { return@ioCall it }
            val content = body.trim()
            if (content.isEmpty()) {
                return@ioCall "Error: the comment body is empty; nothing was posted."
            }
            if (content.length > MAX_COMMENT_LENGTH) {
                return@ioCall "Error: the comment body is " + content.length + " characters, over the " +
                    MAX_COMMENT_LENGTH + " character limit. Shorten it and try again."
            }
            val settings = settings()
            val base = currentBase(settings)
            val comment = accountRepository()
                .postComment(base, id, content = content, visibility = "public", parentId = null)
                .getOrThrow()
            "Comment posted on " + id + ".\n" +
                "- Comment id: " + comment.id + "\n" +
                "- Author: " + describeCommentAuthor(comment) + "\n" +
                "- Time: " + comment.createdAt.ifBlank { "unknown" } + "\n" +
                "- Visibility: " + comment.visibility + " (everyone can read it)"
        }

    // ---------------------------------------------------------------- 关注作者

    override suspend fun follow(authorHash: String, follow: Boolean): String =
        ioCall("Failed to change the follow state") {
            val hash = authorHash.trim()
            authorHashError(hash)?.let { return@ioCall it }
            val settings = settings()
            val base = currentBase(settings)
            val result = accountRepository().setFollow(base, hash, follow).getOrThrow()
            if (result.following) {
                "Now following author " + hash + " (followers: " + result.followers + ")."
            } else {
                "Unfollowed author " + hash + " (followers: " + result.followers + ")."
            }
        }

    // ---------------------------------------------------------------- 我的主题

    override suspend fun myThemes(): String = ioCall("Failed to read the account themes") {
        val settings = settings()
        val base = currentBase(settings)
        val account = accountRepository()
        val session = account.sessionFor(base) ?: throw notSignedIn()
        val themes = account.myThemes(base).getOrThrow()

        val builder = StringBuilder()
        builder.appendLine("My themes")
        builder.appendLine("- Account: " + describeUser(session))
        if (themes.isEmpty()) {
            builder.appendLine("This account has not published any theme yet.")
            return@ioCall builder.toString().trimEnd()
        }
        builder.appendLine("- Count: " + themes.size)
        builder.appendLine()
        builder.appendLine("id | name | version | status | updated | editable")
        themes.forEach { theme -> builder.appendLine(describeMyTheme(theme)) }
        val pending = themes.count { it.status.equals("pending", ignoreCase = true) }
        if (pending > 0) {
            builder.appendLine()
            builder.appendLine("- " + pending + " theme(s) are still waiting for review.")
        }
        builder.toString().trimEnd()
    }

    // ---------------------------------------------------------------- 下架

    override suspend fun withdraw(themeId: String): String = ioCall("Failed to withdraw the theme") {
        val id = themeId.trim()
        themeIdError(id)?.let { return@ioCall it }
        val settings = settings()
        val base = currentBase(settings)
        val message = accountRepository().withdrawTheme(id, base).getOrThrow()
        "Theme " + id + " was withdrawn from the store.\n" +
            "- Server message: " + message.ifBlank { "(no message)" } + "\n" +
            "- It no longer appears in the public catalog; the local package stays on this device."
    }

    // ---------------------------------------------------------------- 渲染细节

    private fun describeEntry(entry: ThemeStoreEntry): String {
        val tags = if (entry.tags.isEmpty()) "-" else
            entry.tags.joinToString(",") { cleanDisplay(it, TAG_CHARS) }
        val flags = buildList {
            if (entry.adaptive) add("adaptive")
            if (entry.dynamic) add("dynamic")
            if (entry.r18) add("r18")
        }
        val tagText = if (flags.isEmpty()) tags else tags + " [" + flags.joinToString(",") + "]"
        return entry.id + " | " + cleanDisplay(entry.name, NAME_CHARS) + " | " +
            cleanDisplay(entry.author, AUTHOR_CHARS) + " | v" + entry.version + " | " +
            formatFileSize(entry.size.coerceAtLeast(0L)) + " | " + entry.downloads + " | " + tagText + " | " +
            entry.updatedAt.ifBlank { "unknown" }
    }

    private fun describeHistoryItem(item: AccountHistoryItem): String {
        val kind = when (item.kind) {
            "view" -> "view"
            "download" -> "download"
            else -> item.kind.ifBlank { "unknown" }
        }
        val name = cleanDisplay(item.themeName.ifBlank { item.themeId }, NAME_CHARS)
        val author = cleanDisplay(item.themeAuthor.ifBlank { "unknown" }, AUTHOR_CHARS)
        return item.createdAt.ifBlank { "unknown" } + " | " + kind + " | " + name + " | " + author +
            " | v" + item.themeVersion + " | " + item.themeId
    }

    private fun describeComment(comment: ThemeComment): String {
        val body = truncate(comment.content.replace('\n', ' '), COMMENT_PREVIEW_LENGTH)
        return describeCommentAuthor(comment) + " | " + comment.createdAt.ifBlank { "unknown" } + " | " +
            comment.visibility.ifBlank { "public" } + " | " + comment.replies.size + " | " + body
    }

    private fun describeCommentAuthor(comment: ThemeComment): String {
        val name = cleanDisplay(
            comment.displayName.ifBlank { comment.username.ifBlank { "unknown" } },
            NAME_CHARS,
        )
        val badges = buildList {
            if (comment.isThemeAuthor) add("author")
            if (comment.isAdmin) add("admin")
            if (comment.mine) add("me")
        }
        return if (badges.isEmpty()) name else name + " (" + badges.joinToString(",") + ")"
    }

    private fun describeMyTheme(theme: AccountThemeSummary): String {
        val status = cleanDisplay(statusLabel(theme.status), STATUS_CHARS)
        val extra = buildList {
            if (theme.withdrawnAt?.isNotBlank() == true) add("withdrawn " + theme.withdrawnAt)
            if (theme.expiresAt?.isNotBlank() == true) add("expires " + theme.expiresAt)
        }
        val suffix = if (extra.isEmpty()) "" else " (" + extra.joinToString("; ") + ")"
        return theme.id + " | " + cleanDisplay(theme.name, NAME_CHARS) + " | v" + theme.version + " | " +
            status + suffix + " | " +
            (theme.updatedAt?.takeIf { it.isNotBlank() } ?: "unknown") + " | " +
            if (theme.editable) "yes" else "no (license revoked)"
    }

    /** 服务端状态码翻成人话：审核中 / 已上架 / 已驳回 / 已下架。 */
    private fun statusLabel(status: String): String = when (status.trim().lowercase(Locale.ROOT)) {
        "pending" -> appContext().getString(R.string.theme_store_upload_status_pending)
        "approved" -> appContext().getString(R.string.theme_store_upload_status_approved)
        "rejected" -> appContext().getString(R.string.theme_store_upload_status_rejected)
        "withdrawn" -> appContext().getString(R.string.theme_store_upload_status_withdrawn)
        else -> status.trim().ifBlank { "unknown" }
    }

    private fun describeSignIn(session: AccountSession?): String =
        if (session == null) {
            "no (the user has to sign in on the Theme Store screen first)"
        } else {
            "yes"
        }

    private fun describeUser(session: AccountSession): String {
        val user = session.user
        val name = user.displayName.ifBlank { user.username.ifBlank { "unknown" } }
        return name + " (role=" + user.role.ifBlank { "user" } + ", status=" + user.status.ifBlank { "unknown" } + ")"
    }

    private fun describeActiveAuthor(session: AccountSession): String {
        val author = session.activeAuthor ?: return "none selected"
        val name = author.displayName?.takeIf { it.isNotBlank() } ?: "unnamed"
        return name + " (hash=" + author.hash + ", status=" + author.status.ifBlank { "unknown" } + ")"
    }

    /** 历史条数：两种类型各取最近 100 条，够用且只多两次请求。 */
    private suspend fun describeHistoryCount(
        account: AccountRepository,
        base: String,
        session: AccountSession?,
    ): String {
        if (session == null) return "unavailable until the user signs in"
        val viewed = account.themeHistory(base, "view").getOrNull()?.size
        val downloaded = account.themeHistory(base, "download").getOrNull()?.size
        if (viewed == null || downloaded == null) return "unavailable (history request failed)"
        return (viewed + downloaded).toString() + " (view=" + viewed + ", download=" + downloaded +
            ", newest 100 per kind)"
    }

    /** 候选镜像数：默认源 1 个 + 用户额外源，另附内置故障转移镜像数。 */
    private fun describeMirrors(settings: SettingsRepository): String {
        val extra = settings.themeStoreExtraSources.count {
            ThemeStoreRepository.normalizeBaseUrl(it.baseUrl) != null
        }
        return (extra + 1).toString() + " configured (" + extra + " extra source(s) plus the default) and " +
            ThemeStoreDefaults.BASE_URLS.size + " built-in failover mirror(s)"
    }

    // ---------------------------------------------------------------- 目录筛选与排序

    private fun matchesQuery(entry: ThemeStoreEntry, needle: String): Boolean {
        if (needle.isEmpty()) return true
        val text = listOf(entry.id, entry.name, entry.author, entry.description)
        if (text.any { it.contains(needle, ignoreCase = true) }) return true
        return entry.tags.any { it.contains(needle, ignoreCase = true) }
    }

    private fun matchesTag(entry: ThemeStoreEntry, tag: String): Boolean {
        if (tag.isEmpty()) return true
        return entry.tags.any { it.equals(tag, ignoreCase = true) }
    }

    /** latest 按更新时间、hot 按热度、downloads 按下载量，都是降序；同分时用 id 保证稳定。 */
    private fun sortEntries(entries: List<ThemeStoreEntry>, sort: String): List<ThemeStoreEntry> =
        when (sort) {
            "hot" -> entries.sortedWith(compareByDescending<ThemeStoreEntry> { it.heat }.thenBy { it.id })
            "downloads" -> entries.sortedWith(compareByDescending<ThemeStoreEntry> { it.downloads }.thenBy { it.id })
            else -> entries.sortedWith(
                compareByDescending<ThemeStoreEntry> { it.updatedAt.ifBlank { "" } }.thenBy { it.id },
            )
        }

    // ---------------------------------------------------------------- 基础设施

    private fun settings(): SettingsRepository = SettingsRepositoryImpl()

    private fun accountRepository(): AccountRepository = AccountRepository(ksuApp)

    private fun themeStoreRepository(): ThemeStoreRepository = ThemeStoreRepository(ksuApp)

    private fun downloadStore(): ThemeDownloadStore = ThemeDownloadStore(ksuApp)

    private fun appContext(): Context = ksuApp.applicationContext

    /** 当前生效的商店地址：设置里的默认源经区域/手动覆盖解析后归一化。 */
    private fun currentBase(settings: SettingsRepository): String {
        val configured = ThemeStoreDefaults.resolveConfiguredBaseUrl(settings.themeStoreBaseUrl)
        return ThemeStoreRepository.normalizeBaseUrl(configured)
            ?: throw IOException(appContext().getString(R.string.theme_store_invalid_url))
    }

    /**
     * 账号层的异常文案取自 app 模块的本地化资源（中文环境下是「请先登录」）。
     * 工具回执统一用英文，这里把已知的登录/会话错误换成固定英文，其余原文透传。
     */
    private fun englishMessage(error: Exception): String {
        val message = error.message?.takeIf { it.isNotBlank() } ?: return error.javaClass.simpleName
        val login = appContext().getString(R.string.account_login_required)
        val expired = appContext().getString(R.string.account_session_expired)
        return when {
            message.startsWith(login) -> message.replaceFirst(login, "Please sign in first")
            message.contains(expired) -> message.replace(expired, "Account session expired. Please sign in again.")
            else -> message
        }
    }

    private fun notSignedIn(): IOException = IOException(
        appContext().getString(R.string.account_login_required) +
            " The user needs to sign in on the Theme Store screen (Theme Store -> account) before this tool can be used.",
    )

    /** 主题 id 入参校验：返回错误文案；null 表示通过。 */
    private fun themeIdError(id: String): String? = when {
        id.isEmpty() -> "Error: theme id is empty."
        !THEME_ID_PATTERN.matches(id) ->
            "Error: \"" + id + "\" is not a valid theme id (lowercase letters, digits and dashes)."
        else -> null
    }

    /** 作者哈希入参校验：返回错误文案；null 表示通过。 */
    private fun authorHashError(hash: String): String? = when {
        hash.isEmpty() -> "Error: author hash is empty. Author hashes are listed in the catalog output."
        !AUTHOR_HASH_PATTERN.matches(hash) -> "Error: \"" + hash + "\" is not a valid author hash."
        else -> null
    }

    /** 只保留 scheme://host[:port]，永不把路径、查询串或凭据带到模型侧。 */
    private fun maskUrl(url: String): String {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return "(not configured)"
        return runCatching {
            val uri = URI(trimmed)
            val scheme = uri.scheme ?: return@runCatching trimmed.substringBefore("://")
            val host = uri.host ?: return@runCatching scheme + "://(unknown host)"
            val port = uri.port
            if (port > 0 && port != defaultPort(scheme)) scheme + "://" + host + ":" + port else scheme + "://" + host
        }.getOrDefault("(unparsable store url)")
    }

    private fun defaultPort(scheme: String): Int = when (scheme.lowercase(Locale.ROOT)) {
        "https" -> 443
        "http" -> 80
        else -> -1
    }

    private fun formatEpoch(value: Long): String {
        if (value <= 0L) return "unknown"
        return runCatching {
            // 带上时区：不带的话同一份备份在不同设备上显示的时间会对不上。
            SimpleDateFormat("yyyy-MM-dd HH:mm Z", Locale.ROOT)
                .apply { timeZone = TimeZone.getDefault() }
                .format(Date(value))
        }.getOrDefault("unknown")
    }

    private fun truncate(text: String, max: Int): String {
        val clean = text.trim()
        return if (clean.length <= max) clean else clean.take(max) + "..."
    }

    /**
     * 不可信远端文本清洗：去掉控制字符、把连续空白并成一个空格、再截断加省略号。
     * 与专栏 [AiColumnController] 的 clamp 同口径，避免目录条目里的换行/伪指令段落
     * 被拼进模型上下文。
     */
    internal fun cleanDisplay(text: String, limit: Int): String {
        val flat = text.replace(Regex("[\u0000-\u001f\u007f]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        return if (flat.length <= limit) flat else flat.take(limit) + "…"
    }

    /**
     * 统一的失败口径：取消原样抛出，其余异常折成一句英文，前面带上失败场景。
     * 与 [AiMaintenanceController] 的 ioCall 同构，避免每个方法各写一套 try/catch。
     */
    private suspend fun ioCall(failure: String, block: suspend () -> String): String =
        withContext(Dispatchers.IO) {
            try {
                block()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                failure + ": " + englishMessage(error)
            }
        }
}
