package com.sukisu.ultra.ui.util.module

import com.sukisu.ultra.data.repository.COOLAPK_COMMUNITY_SOURCE_ID
import com.sukisu.ultra.data.repository.KERNELSU_REGISTRY_BASE
import com.sukisu.ultra.data.repository.registryDocumentUrl
import com.sukisu.ultra.data.model.GitHubRepoAddress
import com.sukisu.ultra.data.model.isContentAddressedAssetName
import com.sukisu.ultra.data.model.normalizeSha256Digest
import com.sukisu.ultra.data.model.readableReleaseAssetName
import com.sukisu.ultra.data.registry.RegistryUrls
import com.sukisu.ultra.ksuApp
import com.sukisu.ultra.ui.screen.modulerepo.RepoModuleArg
import com.sukisu.ultra.ui.util.isNetworkAvailable
import com.sukisu.ultra.ui.util.isoToEpochMillis
import com.sukisu.ultra.ui.util.hasAnyNetwork
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class ModuleDetail(
    val readme: String,
    val readmeHtml: String,
    val latestTag: String,
    val latestTime: String,
    val latestAssetName: String?,
    val latestAssetUrl: String?,
    val releases: List<ReleaseInfo>,
    val homepageUrl: String,
    val sourceUrl: String,
    val url: String,
    /**
     * README 相对图片/链接的解析基地址。
     *
     * GitHub README 用实际命中的 raw 分支目录（`.../HEAD/`），相对路径图片才能指到原图；
     * 注册表模块用站点根。null 表示没有可用的基地址。
     */
    val readmeBaseUrl: String? = null,
)

data class ReleaseInfo(
    val name: String,
    val tagName: String,
    val publishedAt: String,
    val descriptionHTML: String,
    /**
     * 索引里 changelog 文件的地址；非空说明正文是 markdown，渲染层要按 markdown 画。
     * 注册表条目由服务端预先渲染成 HTML，没有这个概念，恒为 null。
     */
    val changelogUrl: String? = null,
    val assets: List<ReleaseAssetInfo>,
    /** 注册表给的 versionCode；数值比较用，0 表示索引没带这个键。 */
    val versionCode: Long = 0L,
    /** 索引登记的源码仓库 Release tag，用于匹配 GitHub Releases。 */
    val repoTag: String = "",
    /** 这一版是仓库的 Pre-release（pre-release 标记），界面据此标注「预发布」。 */
    val prerelease: Boolean = false,
)

data class ReleaseAssetInfo(
    val name: String,
    val downloadUrl: String,
    val size: Long,
    val downloadCount: Int,
    val downloadUrlFallback: String? = null,
    /** 整包哈希，形如 `sha256:<64 hex>`；空表示来源没给。 */
    val sha256: String = "",
)

private const val MAX_CHANGELOG_FETCHES = 30

/**
 * 酷安社区模块的 README / Releases 静态快照（与网页端同一份 Cloudflare Pages 静态文件）。
 *
 * 由 modules-site 的 `sync-module-extras` 每 6 小时生成：README 走 `/data/readmes/<id>.json`，
 * Releases 走 `/data/releases/<id>.json`。它们是纯静态资源，不经过 Worker、不消耗 Worker 额度，
 * 也不占 GitHub API 的匿名限额；国内访问 Cloudflare Pages 比直连 GitHub 稳。静态文件缺失、
 * 格式不对或过期时，仍回退现有的 GitHub raw / API 链路，不影响详情页可用性。
 *
 * 只对 `COOLAPK_COMMUNITY_SOURCE_ID` 生效：其它索引源（MMRL 等）也可能有同名模块，
 * 按 id 套用社区站点的快照会串到别人的 README / Release。
 */
internal const val COMMUNITY_STATIC_BASE_URL = "https://cool-module.pages.dev"
private const val COMMUNITY_STATIC_README_MAX_BYTES = 2L * 1024 * 1024
private const val COMMUNITY_STATIC_RELEASES_MAX_BYTES = 4L * 1024 * 1024
private const val COMMUNITY_STATIC_TIMEOUT_MS = 4_000L
private const val COMMUNITY_STATIC_CACHE_TTL_MS = 10 * 60 * 1000L
private const val COMMUNITY_STATIC_CACHE_MAX_ENTRIES = 64
/** sync-module-extras 的静态 Releases 从 schema 2 起带 zip 资产；旧文件没有 assets 时不冒险使用。 */
private const val COMMUNITY_STATIC_RELEASES_SCHEMA = 2
private val COMMUNITY_STATIC_MODULE_ID = Regex("^[A-Za-z0-9][A-Za-z0-9._-]{0,99}$")

private data class CachedStatic<T>(val value: T, val at: Long)
private val staticReadmeCache = ConcurrentHashMap<String, CachedStatic<FetchedReadme>>()
private val staticReleasesCache = ConcurrentHashMap<String, CachedStatic<List<ReleaseInfo>>>()

/** 测试用：清空静态快照的进程内缓存，避免测试之间互相影响。 */
internal fun clearCommunityStaticCache() {
    staticReadmeCache.clear()
    staticReleasesCache.clear()
}

private fun canUseCommunityStatic(module: RepoModuleArg): Boolean =
    module.sourceId == COOLAPK_COMMUNITY_SOURCE_ID && module.moduleId.isNotBlank()

private fun <T> readStaticCache(
    cache: ConcurrentHashMap<String, CachedStatic<T>>,
    key: String,
    now: Long,
): T? {
    val hit = cache[key] ?: return null
    if (hit.at <= 0L || now - hit.at >= COMMUNITY_STATIC_CACHE_TTL_MS) {
        cache.remove(key, hit)
        return null
    }
    return hit.value
}

private fun <T> writeStaticCache(
    cache: ConcurrentHashMap<String, CachedStatic<T>>,
    key: String,
    value: T,
    now: Long,
) {
    if (!cache.containsKey(key) && cache.size >= COMMUNITY_STATIC_CACHE_MAX_ENTRIES) {
        cache.entries.minByOrNull { it.value.at }?.let { cache.remove(it.key, it.value) }
    }
    cache[key] = CachedStatic(value, now)
}

fun sanitizeVersionString(version: String): String {
    return version.replace(Regex("[^a-zA-Z0-9.\\-_]"), "_")
}

/**
 * 纯 Kotlin 的语义化版本号片段比较：按 `.` / 非数字切出数字段逐段比，
 * 缺段按 0 补；非数字段（alpha/beta 等）不参与先后。返回 -1/0/1。
 */
fun compareSemver(a: String, b: String): Int {
    val pa = a.parseVersionSegments()
    val pb = b.parseVersionSegments()
    for (i in 0 until maxOf(pa.size, pb.size)) {
        val x = pa.getOrElse(i) { 0L }
        val y = pb.getOrElse(i) { 0L }
        if (x != y) return x.compareTo(y)
    }
    return 0
}

private fun String.parseVersionSegments(): List<Long> =
    split(Regex("[^0-9]+")).filter { it.isNotEmpty() }.map { it.toLongOrNull() ?: 0L }

fun stripTicks(s: String): String {
    val t = s.trim()
    return if (t.startsWith("`") && t.endsWith("`") && t.length >= 2) t.substring(1, t.length - 1) else t
}

fun fetchReleaseDescriptionHtml(moduleId: String, latestTag: String): String? {
    if (!isNetworkAvailable(ksuApp)) return null
    val url = registryDocumentUrl(KERNELSU_REGISTRY_BASE, "api/v1/modules/$moduleId.json")
    return runCatching {
        ksuApp.okhttpClient.newCall(Request.Builder().url(url).build()).execute().use { resp ->
            if (!resp.isSuccessful) null else {
                val body = readLimitedText(resp) ?: return@use null
                val obj = JSONObject(body)
                val releasesArray = obj.optJSONArray("releases") ?: return@use null
                var fallbackHtml: String? = null
                for (i in 0 until releasesArray.length()) {
                    val r = releasesArray.optJSONObject(i) ?: continue
                    val descHtml = r.optString("changelogHtml", "")
                    if (fallbackHtml == null && descHtml.isNotBlank()) {
                        fallbackHtml = descHtml
                    }
                    val rname = r.optString("tag", r.optString("name", r.optString("version", "")))
                    if (rname == latestTag && descHtml.isNotBlank()) {
                        return@use descHtml
                    }
                }
                fallbackHtml
            }
        }
    }.getOrNull()
}


suspend fun fetchModuleDetail(module: RepoModuleArg): ModuleDetail? {
    if (!hasAnyNetwork(ksuApp)) return null
    module.registryDetailUrl?.let { return fetchRegistryModuleDetail(module, it) }
    // 下面的 if/else 在当前数据形状下恒走 MMRL 分支：isMmrl 只要 sourceId 非空且没有 registry
    // 详情地址就为 true，而走到这里的 module 必然带着非空 sourceId、registryDetailUrl 又已被上面
    // 拦截，所以 else 分支（fetchModuleDetailById）当前不可达。
    // 这个分支是有意保留的协议兼容 / 防御性兜底，不要当死代码删掉：未来若接入非 MMRL 注册表
    // （详情按模块 id 拉取），或上游索引字段形状变化使 isMmrl 判定翻转，else 分支仍能按 id 取详情。
    return if (module.isMmrl) {
        fetchMmrlModuleDetail(module)
    } else {
        fetchModuleDetailById(module.moduleId)
    }
}

/** MMRL modules carry all metadata in the repository index; only the markdown files are fetched here. */
private suspend fun fetchMmrlModuleDetail(module: RepoModuleArg): ModuleDetail? {
    val (readme, releases) = coroutineScope {
        // 索引没给 readme 地址、或者那个地址抓不到时，再从公开仓库根目录兜底一次；
        // 两处都失败就留空，信息页会把索引里的简介摆出来。
        val readmeDeferred = async { fetchModuleReadme(module) }
        val releasesDeferred = async {
            // 作者填了源码仓库且通过校验时，和索引 changelog 并发拉仓库的 GitHub Releases：
            // 既补上索引没收录的历史版本，也给每一版补上 Release 正文作为更新日志。
            // 失败了静默退回索引版本，不影响详情页打开。
            val githubDeferred = if (module.repoEvidence.repoVerified) {
                async { fetchReleaseMetadata(module) }
            } else {
                null
            }
            val indexed = module.releases.take(MAX_CHANGELOG_FETCHES).map { rel ->
                async {
                    val changelog = rel.changelogUrl?.let { fetchText(it) } ?: ""
                    ReleaseInfo(
                        name = rel.name,
                        tagName = rel.tagName,
                        publishedAt = rel.publishedAt,
                        descriptionHTML = changelog,
                        changelogUrl = rel.changelogUrl,
                        assets = rel.assets.map { a ->
                            ReleaseAssetInfo(
                                a.name,
                                a.downloadUrl,
                                a.size,
                                a.downloadCount,
                                a.downloadUrlFallback,
                                a.sha256,
                            )
                        },
                        versionCode = rel.versionCode,
                        repoTag = rel.repoTag,
                        prerelease = rel.prerelease,
                    )
                }
            }.awaitAll()

            val merged = mergeGithubReleases(indexed, githubDeferred?.await().orEmpty())
            // 索引镜像按 sha256 命名上传包；对齐不到 GitHub 原始资产名时，至少用模块名 + 版本号兜底，
            // 不让版本页和下载提示直接显示一串哈希。
            merged.map { release ->
                val releaseVersion = release.tagName.ifBlank { release.name }
                release.copy(
                    assets = release.assets.map { asset ->
                        asset.copy(
                            name = readableReleaseAssetName(
                                asset.name,
                                module.moduleName,
                                releaseVersion,
                            )
                        )
                    }
                )
            }
        }
        readmeDeferred.await() to releasesDeferred.await()
    }
    val readmeText = readme?.text.orEmpty()
    return ModuleDetail(
        readme = readmeText,
        readmeHtml = readmeText,
        latestTag = module.latestRelease,
        latestTime = module.latestReleaseTime,
        latestAssetName = null,
        latestAssetUrl = null,
        releases = releases,
        homepageUrl = "",
        sourceUrl = module.webUrl ?: "",
        url = module.webUrl ?: "",
        readmeBaseUrl = readme?.baseUrl,
    )
}

private const val MAX_GITHUB_RELEASES_BYTES = 2 * 1024 * 1024
private const val GITHUB_RELEASES_PER_PAGE = 100
private const val GITHUB_DIRECT_TIMEOUT_MS = 3_000L
private const val GITHUB_MIRROR_TIMEOUT_MS = 5_000L

/**
 * 拉取作者源码仓库的 GitHub Releases（最多 100 条），解析成与索引版本同构的 [ReleaseInfo]。
 *
 * 带 `Accept: application/vnd.github+json` 与 User-Agent（GitHub API 强制要求后者）。
 * 直连 api.github.com 在国内经常被 RST，失败后按与检查更新相同的镜像顺序重试；
 * 全部失败、仓库地址不合法或返回格式异常时返回空列表，由调用方保留索引已有版本。
 */
internal suspend fun fetchGithubReleases(repoUrl: String): List<ReleaseInfo> = withContext(Dispatchers.IO) {
    val ownerRepo = GitHubRepoAddress.ownerRepo(repoUrl) ?: return@withContext emptyList()
    val api = "https://api.github.com/repos/$ownerRepo/releases?per_page=$GITHUB_RELEASES_PER_PAGE"
    val candidates = listOf(
        api to GITHUB_DIRECT_TIMEOUT_MS,
        "https://gh-proxy.org/$api" to GITHUB_MIRROR_TIMEOUT_MS,
        "https://gh-proxy.com/$api" to GITHUB_MIRROR_TIMEOUT_MS,
    )
    var parsed: List<ReleaseInfo>? = null
    for ((url, timeoutMs) in candidates) {
        val body = fetchGithubText(url, timeoutMs) ?: continue
        val result = runCatching { parseGithubReleases(body) }.getOrNull() ?: continue
        parsed = result
        break
    }
    parsed.orEmpty()
}

private fun fetchGithubText(url: String, timeoutMs: Long): String? {
    return try {
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "TsukiSU-Manager")
            .build()
        ksuApp.okhttpClient.newCall(request).also { call ->
            call.timeout().timeout(timeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS)
        }.execute().use { resp ->
            if (!resp.isSuccessful) null else readLimitedText(resp, MAX_GITHUB_RELEASES_BYTES)
        }
    } catch (e: kotlin.coroutines.cancellation.CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }
}

internal fun parseGithubReleases(body: String): List<ReleaseInfo> = parseReleaseArray(JSONArray(body))

/** GitHub `/releases` 与社区静态 Releases 共用的数组解析：只留非 draft、有 tag 的条目，资产只留 .zip。 */
private fun parseReleaseArray(array: JSONArray): List<ReleaseInfo> {
    return buildList {
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            if (obj.optBoolean("draft", false)) continue
            val tag = obj.optText("tag_name")
            if (tag.isEmpty()) continue
            val assets = buildList {
                val assetsArray = obj.optJSONArray("assets") ?: return@buildList
                for (j in 0 until assetsArray.length()) {
                    val a = assetsArray.optJSONObject(j) ?: continue
                    val name = a.optText("name")
                    val downloadUrl = a.optText("browser_download_url")
                    if (!name.lowercase().endsWith(".zip") || downloadUrl.isEmpty()) continue
                    add(
                        ReleaseAssetInfo(
                            name = name,
                            downloadUrl = downloadUrl,
                            size = a.optLong("size", 0L),
                            downloadCount = a.optInt("download_count", 0),
                            sha256 = a.optText("digest"),
                        )
                    )
                }
            }
            val htmlUrl = obj.optText("html_url")
            val notes = obj.optText("body")
            add(
                ReleaseInfo(
                    name = obj.optText("name").ifEmpty { tag },
                    tagName = tag,
                    publishedAt = obj.optText("published_at").ifEmpty {
                        obj.optText("created_at")
                    },
                    descriptionHTML = notes,
                    changelogUrl = htmlUrl.takeIf { it.isNotEmpty() && notes.isNotEmpty() },
                    assets = assets,
                    versionCode = 0L,
                    repoTag = tag,
                    prerelease = obj.optBoolean("prerelease", false),
                )
            )
        }
    }.toList()
}

/** 解析静态 Releases JSON（schema 2）；供 JVM 单测直接验证，运行时从 [fetchCommunityStaticJson] 读取。 */
internal fun parseCommunityStaticReleasesJson(body: String): List<ReleaseInfo>? =
    parseCommunityStaticReleases(JSONObject(body))

/**
 * Android 的 `JSONObject.optString(key, fallback)` 在字段值为 JSON `null` 时返回字面量
 * `"null"` 而不是 fallback（`JSONObject.NULL` 的 `toString()` 是 `"null"`）。
 * GitHub Release API 的 `name` / `body` / `digest` / `published_at` 都允许为 `null`，
 * 不先判 `isNull` 会把标题、日志、哈希写成错误的 `"null"`。
 */
private fun JSONObject.optText(name: String): String =
    if (isNull(name)) "" else optString(name, "").trim()

/**
 * 把 GitHub Releases 合并进索引已有版本：
 * - tag 对得上的索引版本：保留索引里的版本号、资产与已拉到的 changelog，用 GitHub 正文替换更新日志
 *   （置 [ReleaseInfo.changelogUrl] 让渲染层按 markdown 画）。
 * - 仓库里存在但索引没收录的 Release：作为额外版本追加（versionCode=0，资产取 Release 里的 zip）。
 * - 合并后按发布时间倒序，保证新版本在最上面；时间缺失时回退到 versionCode。
 */
internal fun mergeGithubReleases(
    indexed: List<ReleaseInfo>,
    github: List<ReleaseInfo>,
): List<ReleaseInfo> {
    if (github.isEmpty()) return indexed
    val byTag = github.associateBy { normalizeReleaseTag(it.tagName) }
    val used = mutableSetOf<String>()
    val enriched = indexed.map { rel ->
        val repoTagKey = normalizeReleaseTag(rel.repoTag)
        val gh = repoTagKey.takeIf { it.isNotEmpty() }?.let { byTag[it] }
            ?: byTag[normalizeReleaseTag(rel.tagName)]
        if (gh == null) {
            rel
        } else {
            used += normalizeReleaseTag(gh.tagName)
            rel.copy(
                descriptionHTML = gh.descriptionHTML.takeIf { it.isNotBlank() } ?: rel.descriptionHTML,
                changelogUrl = gh.changelogUrl ?: rel.changelogUrl,
                // GitHub 的 Release 当前标记为预发布时也要带上：索引版本可能是旧数据或手工投稿，
                // 没有 prerelease 字段，合并后不能把 GitHub 的预发布状态丢掉。
                prerelease = rel.prerelease || gh.prerelease,
                assets = restoreIndexedAssetNames(rel.assets, gh.assets),
            )
        }
    }
    val extras = github.filter { normalizeReleaseTag(it.tagName) !in used }
    val merged = enriched + extras
    return merged.sortedWith(
        compareByDescending<ReleaseInfo> { isoToEpochMillis(it.publishedAt) }
            .thenByDescending { it.versionCode }
    )
}

private fun normalizeReleaseTag(raw: String): String = raw.trim().lowercase()

/**
 * 索引里的下载地址被镜像成内容寻址文件名（`<sha256>.zip`）时，用同一摘要的 GitHub 原始资产名替换展示名。
 * 只改名称，下载地址、大小与校验摘要保持索引原值，避免破坏镜像地址和完整性校验。
 */
private fun restoreIndexedAssetNames(
    indexedAssets: List<ReleaseAssetInfo>,
    githubAssets: List<ReleaseAssetInfo>,
): List<ReleaseAssetInfo> = indexedAssets.map { asset ->
    if (!isContentAddressedAssetName(asset.name)) return@map asset
    val digest = normalizeSha256Digest(asset.sha256)
    if (digest.isEmpty()) return@map asset
    val matchedName = githubAssets.firstOrNull { candidate ->
        normalizeSha256Digest(candidate.sha256) == digest &&
            candidate.name.isNotBlank() &&
            !isContentAddressedAssetName(candidate.name)
    }?.name?.trim()
    if (matchedName.isNullOrEmpty()) asset else asset.copy(name = matchedName)
}

/**
 * 索引没给 README 地址时的兜底：公开仓库的 README 通常在默认分支根目录。
 *
 * 与网页端保持一致，按 HEAD（仓库真正的默认分支）→ main → master 的顺序试。
 * HEAD 能正确覆盖 LSPosed/LSPosed 这类默认分支不是 main/master 的仓库，避免读到旧分支的过期 README。
 * 不调用 GitHub API；详情页打开时才走这里，能少一次请求就少一次。
 */
internal fun repoReadmeRawUrls(ownerRepo: String): List<String> =
    listOf("HEAD", "main", "master").map { branch ->
        "https://raw.githubusercontent.com/$ownerRepo/$branch/README.md"
    }

/** 把 README 文件地址还原成同目录基地址，并保留结尾 `/` 供相对图片/链接解析。 */
internal fun readmeBaseUrlOf(url: String): String? =
    url.trim().substringBeforeLast('/', missingDelimiterValue = "")
        .takeIf { it.isNotEmpty() }
        ?.let { "$it/" }

private data class FetchedReadme(val text: String, val baseUrl: String?)

/** README 回退时单次请求的超时；每个阶段另受总预算约束，避免多候选无限串行等待。 */
private const val README_FETCH_TIMEOUT_MS = 4_000L
/** 显式 readmeUrl 的独立预算；耗尽后仍会另起预算回退到仓库根目录 README。 */
private const val README_EXPLICIT_BUDGET_MS = 8_000L
private const val README_FALLBACK_BUDGET_MS = 12_000L
private val README_MIRROR_PREFIXES = listOf("https://gh-proxy.org/", "https://gh-proxy.com/")

internal fun readmeRequestUrls(original: String, allowMirror: Boolean = true): List<String> = buildList {
    add(original)
    if (allowMirror && RegistryUrls.isAccelerableGithubUrl(original)) {
        README_MIRROR_PREFIXES.forEach { prefix -> add(prefix + original) }
    }
}

private data class TextFetchResult(
    val text: String?,
    /** 404/410 表示该地址确实不存在，再换镜像重试只会白耗预算。 */
    val definitivelyMissing: Boolean = false,
)

/**
 * 尝试一个 README 地址：先直连，确认是网络/服务失败后再依次试镜像。
 * 直连或镜像明确返回 404/410 时立即结束这一分支，不把预算浪费在注定不存在的地址上。
 */
private suspend fun fetchReadmeFromUrl(
    originalUrl: String,
    baseUrl: String?,
    deadlineNanos: Long,
    allowMirror: Boolean = true,
): FetchedReadme? {
    for (url in readmeRequestUrls(originalUrl, allowMirror)) {
        val remainingMs = (deadlineNanos - System.nanoTime()) / 1_000_000L
        if (remainingMs <= 0L) return null
        val result = fetchTextResult(url, minOf(README_FETCH_TIMEOUT_MS, remainingMs))
        val text = result.text?.takeIf { it.isNotBlank() }
        if (text != null) return FetchedReadme(text, baseUrl)
        if (result.definitivelyMissing) return null
    }
    return null
}

private suspend fun fetchModuleReadme(module: RepoModuleArg): FetchedReadme? {
    // 酷安社区源：优先读网页端同一份静态 README 快照（国内更稳、不碰 GitHub raw）。
    if (canUseCommunityStatic(module)) {
        fetchCommunityStaticReadme(module.moduleId)?.let { return it }
    }
    val explicit = module.readmeUrl?.trim()?.takeIf { it.isNotEmpty() }
    if (explicit != null) {
        val explicitDeadline = System.nanoTime() + README_EXPLICIT_BUDGET_MS * 1_000_000L
        fetchReadmeFromUrl(explicit, readmeBaseUrlOf(explicit), explicitDeadline)?.let { return it }
    }
    // 显式地址失败后重新计时，保证仓库根目录 README 一定有机会被尝试。
    return fetchRepoReadme(module)
}

private suspend fun fetchCommunityStaticReadme(moduleId: String): FetchedReadme? {
    val id = moduleId.trim()
    if (!COMMUNITY_STATIC_MODULE_ID.matches(id)) return null
    val now = System.currentTimeMillis()
    readStaticCache(staticReadmeCache, id, now)?.let { return it }
    val obj = fetchCommunityStaticJson(id, "readmes", COMMUNITY_STATIC_README_MAX_BYTES) ?: return null
    val parsed = parseCommunityStaticReadme(obj) ?: return null
    val result = FetchedReadme(parsed.first, parsed.second)
    writeStaticCache(staticReadmeCache, id, result, now)
    return result
}

/** 解析静态 README JSON（ok + 非空 text + 可选 http(s) baseUrl）；格式不对返回 null 交给 fallback。 */
internal fun parseCommunityStaticReadmeJson(body: String): Pair<String, String?>? =
    runCatching { parseCommunityStaticReadme(JSONObject(body)) }.getOrNull()

private fun parseCommunityStaticReadme(obj: JSONObject): Pair<String, String?>? {
    if (!obj.optBoolean("ok", false)) return null
    val text = if (obj.isNull("text")) "" else obj.optString("text", "")
    if (text.isBlank()) return null
    val rawBase = if (obj.isNull("baseUrl")) "" else obj.optString("baseUrl", "").trim()
    val base = rawBase.takeIf { it.startsWith("https://") || it.startsWith("http://") }
    return text to base
}

/**
 * 拉取社区模块的 GitHub Releases 元数据：静态快照优先，缺失或旧 schema 时回退 GitHub API。
 *
 * 静态快照由与网页端相同的 sync-module-extras 生成；schema 2 起带 zip 资产，所以这里拿到的
 * Release 和 GitHub API 一样有下载地址，版本页的额外历史版本不会变成「有日志没包」。
 */
private suspend fun fetchReleaseMetadata(module: RepoModuleArg): List<ReleaseInfo> {
    if (canUseCommunityStatic(module)) {
        fetchCommunityStaticReleases(module.moduleId)?.let { return it }
    }
    return fetchGithubReleases(module.repoEvidence.repoUrl)
}

private suspend fun fetchCommunityStaticReleases(moduleId: String): List<ReleaseInfo>? {
    val id = moduleId.trim()
    if (!COMMUNITY_STATIC_MODULE_ID.matches(id)) return null
    val now = System.currentTimeMillis()
    readStaticCache(staticReleasesCache, id, now)?.let { return it }
    val obj = fetchCommunityStaticJson(id, "releases", COMMUNITY_STATIC_RELEASES_MAX_BYTES) ?: return null
    val releases = try {
        parseCommunityStaticReleases(obj)
    } catch (e: Exception) {
        null
    } ?: return null
    writeStaticCache(staticReleasesCache, id, releases, now)
    return releases
}

private suspend fun fetchCommunityStaticJson(
    moduleId: String,
    kind: String,
    limitBytes: Long,
): JSONObject? = withContext(Dispatchers.IO) {
    val url = "$COMMUNITY_STATIC_BASE_URL/data/$kind/$moduleId.json"
    try {
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .build()
        ksuApp.okhttpClient.newCall(request).also { call ->
            call.timeout().timeout(COMMUNITY_STATIC_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        }.execute().use { resp ->
            if (!resp.isSuccessful) return@use null
            val body = resp.peekBody(limitBytes + 1L).string()
            if (body.length.toLong() > limitBytes) null else JSONObject(body)
        }
    } catch (e: kotlin.coroutines.cancellation.CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }
}

/** 解析静态 Releases JSON；只接受 ok + schema 2（带 zip assets）的结果，否则返回 null 交给调用方回退。 */
private fun parseCommunityStaticReleases(obj: JSONObject): List<ReleaseInfo>? {
    if (!obj.optBoolean("ok", false)) return null
    if (obj.optInt("schema", 0) < COMMUNITY_STATIC_RELEASES_SCHEMA) return null
    val array = obj.optJSONArray("releases") ?: return null
    return parseReleaseArray(array)
}

private suspend fun fetchRepoReadme(module: RepoModuleArg): FetchedReadme? {
    val repoUrl = module.repoEvidence.repoUrl.takeIf { it.isNotBlank() }
        ?: module.webUrl.orEmpty()
    val ownerRepo = GitHubRepoAddress.ownerRepo(repoUrl) ?: return null
    val deadlineNanos = System.nanoTime() + README_FALLBACK_BUDGET_MS * 1_000_000L
    for (url in repoReadmeRawUrls(ownerRepo)) {
        val baseUrl = readmeBaseUrlOf(url) ?: continue
        fetchReadmeFromUrl(url, baseUrl, deadlineNanos)?.let { return it }
    }
    return null
}

/**
 * KernelSU registry detail document, keyed by module id.
 *
 * The old `/module/<id>.json` this used to read has been gone since the registry was rebuilt in
 * October 2026; the document now lives under `api/v1` and carries the same things under different
 * names.
 */
suspend fun fetchModuleDetailById(moduleId: String): ModuleDetail? {
    if (!isNetworkAvailable(ksuApp)) return null
    val url = registryDocumentUrl(KERNELSU_REGISTRY_BASE, "api/v1/modules/$moduleId.json")
    return fetchRegistryModuleDetail(
        detailUrl = url,
        baseUrl = KERNELSU_REGISTRY_BASE,
        moduleId = moduleId,
        moduleName = moduleId,
    )
}

/** A registry module opened from a repository source, whose detail address the index supplied. */
private suspend fun fetchRegistryModuleDetail(module: RepoModuleArg, detailUrl: String): ModuleDetail? =
    fetchRegistryModuleDetail(
        detailUrl = detailUrl,
        baseUrl = module.registryBaseUrl ?: KERNELSU_REGISTRY_BASE,
        moduleId = module.moduleId,
        moduleName = module.moduleName,
    )

private suspend fun fetchRegistryModuleDetail(
    detailUrl: String,
    baseUrl: String,
    moduleId: String,
    moduleName: String,
): ModuleDetail? {
    val body = fetchText(detailUrl) ?: return null
    val parsed = runCatching { parseRegistryDetail(body, baseUrl, moduleId, moduleName) }.getOrNull() ?: return null
    // The readme is a path on the registry, served as HTML, and only worth a request when the
    // document names one.
    val readme = parsed.readmeUrl?.let { fetchText(it) }?.let { absolutizeSitePaths(it, baseUrl) }.orEmpty()
    return parsed.detail.copy(readme = readme, readmeHtml = readme)
}

/**
 * 注册表的 readme 与更新日志里，图片和链接写的是**站点根相对**路径（`/assets/…`）。
 *
 * 这些内容在应用自己的 WebView 里渲染，而那里 `/assets/` 这个路径被资源加载器认领了（markdown
 * 渲染器自带的样式就走那条路）。资源加载器先比 authority 再比路径，所以只要把地址补成绝对的，
 * 请求的 authority 不再是它认的那个域名，WebView 才会真的去网上取——否则注册表的图片会全部被
 * 当成应用资源去找，一张都加载不出来。
 */
internal fun absolutizeSitePaths(html: String, baseUrl: String): String {
    if (html.isEmpty()) return html
    return SITE_RELATIVE_ATTRIBUTE.replace(html) { match -> match.groupValues[1] + baseUrl }
}

/** 只认真正的站点根相对路径：`//host/…` 这种协议相对地址不能碰。 */
private val SITE_RELATIVE_ATTRIBUTE = Regex("""((?:src|href)=")/(?!/)""")

/**
 * The detail document of a registry module, split from its readme so the network fetch of that
 * readme stays out of the parsing.
 */
internal data class RegistryDetail(
    val readmeUrl: String?,
    val detail: ModuleDetail,
)

/**
 * Reads a registry detail document. Every path in it — the readme, the module's page on the site —
 * is relative to the site root, which is why [baseUrl] is needed and the document's own address is
 * not.
 */
internal fun parseRegistryDetail(
    body: String,
    baseUrl: String,
    moduleId: String,
    moduleName: String = "",
): RegistryDetail {
    val obj = JSONObject(body)
    val readmePath = obj.optString("readme", "").trim()
    val readmeUrl = readmePath.takeIf { it.isNotEmpty() }?.let { registryDocumentUrl(baseUrl, it) }

    val stable = obj.optJSONObject("stable")
    val releasesArray = obj.optJSONArray("releases") ?: JSONArray()
    val unsorted = (0 until releasesArray.length()).mapNotNull { rIdx ->
        val r = releasesArray.optJSONObject(rIdx) ?: return@mapNotNull null
        val zip = r.optJSONObject("zip")
        val zipUrl = stripTicks(zip?.optString("url", "") ?: "").trim()
        val tagName = r.optString("tag", "").trim().ifEmpty { r.optString("version", "").trim() }
        val releaseName = r.optString("name", "").trim().ifEmpty { tagName }
        val assets = if (zip == null || zipUrl.isEmpty()) {
            emptyList()
        } else {
            val rawAssetName = zip.optString("name", "").trim().ifEmpty { zipUrl.substringAfterLast('/') }
            listOf(
                ReleaseAssetInfo(
                    name = readableReleaseAssetName(
                        rawAssetName,
                        moduleName.ifBlank { moduleId },
                        tagName.ifEmpty { releaseName },
                    ),
                    downloadUrl = zipUrl,
                    size = zip.optLong("size", 0L),
                    downloadCount = 0,
                    sha256 = zip.optString("sha256", "").trim()
                        .ifEmpty { r.optString("digest", "").trim() },
                )
            )
        }
        ReleaseInfo(
            name = releaseName,
            tagName = tagName,
            publishedAt = r.optString("publishedAt", ""),
            // The registry renders the changelog to HTML for us, like the module page it sits on.
            descriptionHTML = absolutizeSitePaths(r.optString("changelogHtml", ""), baseUrl),
            assets = assets,
            versionCode = r.optLong("versionCode", 0L),
        )
    }
    // 版本序与 MMRL 的 RepoModuleParser 同一口径：versionCode 数值降序，并列时按发布时间降序。
    // 不按版本名字符串排（字典序会把 "2.10" 排到 "2.9" 前面）。
    val releases = unsorted.sortedWith(
        compareByDescending<ReleaseInfo> { it.versionCode }
            .thenByDescending { isoToEpochMillis(it.publishedAt) }
    )

    val newest = releases.firstOrNull()
    val source = obj.optJSONObject("source")
    return RegistryDetail(
        readmeUrl = readmeUrl,
        detail = ModuleDetail(
            readme = "",
            readmeHtml = "",
            latestTag = stable?.optString("version", "").orEmpty().ifEmpty { newest?.tagName.orEmpty() },
            latestTime = stable?.optString("publishedAt", "").orEmpty().ifEmpty { newest?.publishedAt.orEmpty() },
            latestAssetName = newest?.assets?.firstOrNull()?.name,
            latestAssetUrl = newest?.assets?.firstOrNull()?.downloadUrl,
            releases = releases,
            homepageUrl = obj.optString("homepage", "").trim(),
            sourceUrl = source?.optString("url", "").orEmpty().trim(),
            url = registrySiteUrl(baseUrl, moduleId),
            readmeBaseUrl = baseUrl,
        ),
    )
}

/**
 * The module's page on the registry's own site, which is what the detail screen links to. The site
 * is published in English and Simplified Chinese; a Chinese device gets the latter unless the
 * region implies Traditional script, for which there is no page.
 */
private fun registrySiteUrl(baseUrl: String, moduleId: String): String {
    if (moduleId.isEmpty()) return ""
    val locale = Locale.getDefault()
    val traditional = locale.country in setOf("TW", "HK", "MO")
    val siteLocale = if (locale.language == "zh" && !traditional) "zh-CN" else "en"
    return "${baseUrl}$siteLocale/modules/$moduleId/"
}

private suspend fun fetchText(
    url: String,
    timeoutMs: Long? = null,
): String? = fetchTextResult(url, timeoutMs).text

/**
 * 普通文本请求统一入口。只有调用方显式传 timeoutMs 时才设置整次调用上限，
 * 不改注册表明细等原有链路的默认超时；404/410 单独标记给 README 回退做判断。
 */
private suspend fun fetchTextResult(
    url: String,
    timeoutMs: Long? = null,
): TextFetchResult = withContext(Dispatchers.IO) {
    try {
        val request = Request.Builder().url(url).build()
        val call = ksuApp.okhttpClient.newCall(request)
        if (timeoutMs != null) {
            call.timeout().timeout(timeoutMs.coerceAtLeast(250L), TimeUnit.MILLISECONDS)
        }
        call.execute().use { resp ->
            if (resp.isSuccessful) {
                TextFetchResult(readLimitedText(resp))
            } else {
                TextFetchResult(
                    text = null,
                    definitivelyMissing = resp.code == 404 || resp.code == 410,
                )
            }
        }
    } catch (e: kotlin.coroutines.cancellation.CancellationException) {
        throw e
    } catch (e: Exception) {
        TextFetchResult(null)
    }
}

/**
 * 限量读取响应体：先 `peekBody(limit + 1)` 再解析，超限直接按失败处理，
 * 不在整段读进内存之后再截断（避免异常大的响应把内存压垮）。
 */
private fun readLimitedText(resp: okhttp3.Response, limitBytes: Int = MAX_TEXT_BYTES): String? {
    val text = resp.peekBody((limitBytes + 1).toLong()).string()
    return if (text.length > limitBytes) null else text
}

private const val MAX_TEXT_BYTES = 512 * 1024
