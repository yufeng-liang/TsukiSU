package com.sukisu.ultra.data.repository

import com.sukisu.ultra.data.model.Author
import com.sukisu.ultra.data.model.AuthorLinks
import com.sukisu.ultra.data.model.AutoCheckInfo
import com.sukisu.ultra.data.model.GitHubRepoAddress
import com.sukisu.ultra.data.model.MmrlModuleInfo
import com.sukisu.ultra.data.model.MmrlVersion
import com.sukisu.ultra.data.model.RepoModule
import com.sukisu.ultra.data.model.RegistryModuleInfo
import com.sukisu.ultra.data.model.ReleaseAsset
import com.sukisu.ultra.data.model.readableReleaseAssetName
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class RepoFormat {
    KERNELSU,
    KERNELSU_V1,
    MMRL,
}

/**
 * Parses the module repository index formats:
 *  - KERNELSU: a top-level JSON array of modules (legacy modules.kernelsu.org format)
 *  - KERNELSU_V1: a top-level JSON object with a "modules" array whose entries carry a `stable`
 *    version and a `detail` document (the registry at modules.kernelsu.org)
 *  - MMRL: a top-level JSON object with a "modules" array (MMRL repository format)
 */
object RepoModuleParser {

    private val ISO_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss'Z'").withZone(ZoneOffset.UTC)

    fun sniffFormat(body: String): RepoFormat? {
        val trimmed = body.trimStart('\uFEFF', ' ', '\n', '\r', '\t')
        return when {
            trimmed.startsWith("[") -> RepoFormat.KERNELSU
            !trimmed.startsWith("{") -> null
            !trimmed.contains("\"modules\"") -> null
            isRegistryV1(trimmed) -> RepoFormat.KERNELSU_V1
            else -> RepoFormat.MMRL
        }
    }

    /**
     * Whether an object that mentions `modules` is a registry index rather than an MMRL one.
     *
     * The two are told apart by the fields MMRL does not have: a `schemaVersion` on the document
     * (present on both the registry's list and its pointer document) or a `detail` path on the
     * entries. An MMRL entry carries its versions inline instead.
     */
    private fun isRegistryV1(trimmed: String): Boolean = runCatching {
        val root = JSONObject(trimmed)
        if (root.opt("schemaVersion") is Number) return@runCatching true
        val modules = root.optJSONArray("modules") ?: return@runCatching false
        val first = modules.optJSONObject(0) ?: return@runCatching false
        first.has("detail") || first.has("stable")
    }.getOrDefault(false)

    /**
     * The module list a registry index document points at, or null when [body] is not one.
     *
     * `api/v1/index.json` carries the registry's build stamp and the name of the file that holds
     * the modules instead of the modules themselves. The path is relative to the site root.
     */
    fun registryIndexPointer(body: String): String? = runCatching {
        val modules = JSONObject(body).opt("modules")
        // 只认字符串：MMRL 文档的 modules 是数组，optString 会把数组序列化成文本交回来。
        (modules as? String)?.trim()?.takeIf { it.isNotEmpty() }
    }.getOrNull()

    fun parse(
        body: String,
        sourceId: String,
        sourceName: String,
        indexUrl: String = "",
    ): List<RepoModule> {
        return when (sniffFormat(body)) {
            RepoFormat.KERNELSU -> parseKsu(body, sourceId, sourceName, indexUrl)
            RepoFormat.KERNELSU_V1 -> parseKsuV1(body, sourceId, sourceName, indexUrl)
            RepoFormat.MMRL -> parseMmrl(body, sourceId, sourceName, indexUrl)
            null -> throw IllegalArgumentException("Unrecognized repository format")
        }
    }

    fun parseKsu(
        body: String,
        sourceId: String = "",
        sourceName: String = "",
        indexUrl: String = "",
    ): List<RepoModule> {
        val json = JSONArray(body)
        return (0 until json.length()).mapNotNull { idx ->
            val item = json.optJSONObject(idx) ?: return@mapNotNull null
            parseKsuModule(item, sourceId, sourceName, indexUrl)
        }
    }

    fun parseMmrl(
        body: String,
        sourceId: String,
        sourceName: String,
        indexUrl: String = "",
    ): List<RepoModule> {
        val root = JSONObject(body)
        val modules = root.optJSONArray("modules") ?: return emptyList()
        return (0 until modules.length()).mapNotNull { idx ->
            val item = modules.optJSONObject(idx) ?: return@mapNotNull null
            parseMmrlModule(item, sourceId, sourceName, indexUrl)
        }
    }

    fun parseKsuV1(
        body: String,
        sourceId: String = "",
        sourceName: String = "",
        indexUrl: String = "",
    ): List<RepoModule> {
        val root = JSONObject(body)
        val modules = root.optJSONArray("modules") ?: return emptyList()
        val baseUrl = registryBaseUrl(indexUrl)
        return (0 until modules.length()).mapNotNull { idx ->
            val item = modules.optJSONObject(idx) ?: return@mapNotNull null
            parseKsuV1Module(item, sourceId, sourceName, baseUrl, indexUrl)
        }
    }

    /**
     * A registry entry carries its newest version and nothing else; its releases are read from
     * [RegistryModuleInfo.detailUrl] when the module is opened, which is why the asset is left
     * unset here.
     */
    private fun parseKsuV1Module(
        item: JSONObject,
        sourceId: String,
        sourceName: String,
        baseUrl: String?,
        indexUrl: String,
    ): RepoModule? {
        val moduleId = optStringSafe(item, "id").trim()
        if (moduleId.isEmpty()) return null
        val authorsArray = item.optJSONArray("authors")
        val authorList = if (authorsArray != null) {
            (0 until authorsArray.length()).mapNotNull { idx ->
                val authorObj = authorsArray.optJSONObject(idx) ?: return@mapNotNull null
                val name = optStringSafe(authorObj, "name")
                if (name.isEmpty()) null else Author(name = name, link = optStringSafe(authorObj, "url"))
            }
        } else {
            emptyList()
        }
        val stable = item.optJSONObject("stable")
        val detailPath = optStringSafe(item, "detail").trim()
        // A registry's paths are relative to its site root, so without one there is nothing to
        // resolve the document against.
        val registry = if (detailPath.isNotEmpty() && baseUrl != null) {
            RegistryModuleInfo(baseUrl = baseUrl, detailUrl = registryDocumentUrl(baseUrl, detailPath))
        } else {
            null
        }

        return RepoModule(
            moduleId = moduleId,
            moduleName = item.optString("name", "").ifBlank { moduleId },
            authors = authorList.joinToString(", ") { it.name },
            authorList = authorList,
            summary = optStringSafe(item, "summary"),
            metamodule = item.optBoolean("metamodule", false),
            stargazerCount = item.optInt("stars", 0),
            likes = item.optInt("likes", 0),
            updatedAt = item.optString("updatedAt", ""),
            createdAt = "",
            latestRelease = stable?.optString("version", "").orEmpty(),
            latestReleaseTime = stable?.optString("publishedAt", "").orEmpty(),
            latestVersionCode = stable?.let { optLongValue(it, "versionCode") } ?: 0L,
            latestAsset = null,
            sourceId = sourceId,
            sourceName = sourceName,
            registry = registry,
            iconUrl = registryIconUrlOf(item, baseUrl, indexUrl),
        )
    }

    private fun parseKsuModule(
        item: JSONObject,
        sourceId: String,
        sourceName: String,
        indexUrl: String,
    ): RepoModule? {
        val moduleId = optStringSafe(item, "moduleId")
        if (moduleId.isEmpty()) return null
        val moduleName = optStringSafe(item, "moduleName")
        val authorsArray = item.optJSONArray("authors")
        val authorList = if (authorsArray != null) {
            (0 until authorsArray.length())
                .mapNotNull { idx ->
                    val authorObj = authorsArray.optJSONObject(idx) ?: return@mapNotNull null
                    val name = optStringSafe(authorObj, "name")
                    var link = optStringSafe(authorObj, "link")
                    if (link.startsWith("`") && link.endsWith("`") && link.length >= 2) {
                        link = link.substring(1, link.length - 1)
                    }
                    if (name.isEmpty()) null else Author(name = name, link = link)
                }
        } else {
            emptyList()
        }
        val authors = if (authorList.isNotEmpty()) authorList.joinToString(", ") { it.name } else optStringSafe(item, "authors")
        val summary = optStringSafe(item, "summary")
        val metamodule = item.optBoolean("metamodule", false)
        val zygisk = item.optBoolean("zygisk", false)
        val stargazerCount = item.optInt("stargazerCount", 0)
        val updatedAt = item.optString("updatedAt", "")
        val createdAt = item.optString("createdAt", "")

        var latestRelease = ""
        var latestReleaseTime = ""
        var latestVersionCode = 0L
        var latestAsset: ReleaseAsset? = null
        val lr = item.optJSONObject("latestRelease")
        if (lr != null) {
            val lrName = optStringSafe(lr, "name").ifBlank { optStringSafe(lr, "version") }
            // `time` 与 `timestamp` 双键读取；秒/毫秒按数量级归一到毫秒，再渲染成 ISO。
            val lrTime = epochToIso(optEpochMillis(lr, "time", "timestamp"))
            val lrUrl = stripTicks(optStringSafe(lr, "downloadUrl")).trim()

            latestVersionCode = optLongValue(lr, "versionCode")
            latestRelease = lrName
            latestReleaseTime = lrTime
            if (lrUrl.isNotEmpty()) {
                val fileName = readableReleaseAssetName(
                    lrUrl.substringAfterLast('/'),
                    moduleName,
                    lrName,
                )
                latestAsset = ReleaseAsset(name = fileName, downloadUrl = lrUrl, size = 0L)
            }
        }

        return RepoModule(
            moduleId = moduleId,
            moduleName = moduleName,
            authors = authors,
            authorList = authorList,
            summary = summary,
            metamodule = metamodule,
            zygisk = zygisk,
            stargazerCount = stargazerCount,
            likes = item.optInt("likes", 0),
            updatedAt = updatedAt,
            createdAt = createdAt,
            latestRelease = latestRelease,
            latestReleaseTime = latestReleaseTime,
            latestVersionCode = latestVersionCode,
            latestAsset = latestAsset,
            sourceId = sourceId,
            sourceName = sourceName,
            iconUrl = iconUrlOf(item, indexUrl),
        )
    }

    private fun parseMmrlModule(
        item: JSONObject,
        sourceId: String,
        sourceName: String,
        indexUrl: String,
    ): RepoModule? {
        val moduleId = optStringSafe(item, "id").trim()
        if (moduleId.isEmpty()) return null
        val moduleName = optStringSafe(item, "name").ifBlank { moduleId }
        val summary = optStringSafe(item, "description")
        val author = optStringSafe(item, "author")

        val versionsJson = item.optJSONArray("versions") ?: JSONArray()
        val versions = (0 until versionsJson.length()).mapNotNull { idx ->
            val v = versionsJson.optJSONObject(idx) ?: return@mapNotNull null
            val zipUrl = stripTicks(optStringSafe(v, "zipUrl")).trim()
            if (zipUrl.isEmpty()) return@mapNotNull null
            // 官方索引新版本带 `publishedAt`（真实上架时间），优先用它；老索引/其它源没有这一格，
            // 仍按 `time`（社区索引旧语义是提交时间，历史行为）→ `timestamp`（旧 MMRL 写法）兜底。
            val timestamp = optEpochMillis(v, "publishedAt", "time", "timestamp")
            val auto = v.optBoolean("auto", false)
            MmrlVersion(
                version = optStringSafe(v, "version"),
                versionCode = optLongValue(v, "versionCode"),
                timestamp = timestamp,
                time = epochToIso(timestamp),
                zipUrl = zipUrl,
                zipUrlFallback = sameOriginAssetFallback(zipUrl, indexUrl),
                changelogUrl = stripTicks(optStringSafe(v, "changelog")).trim().ifEmpty { null },
                size = optLongValue(v, "size"),
                // 版本级证据：缺了就留空，不猜。tag 与 digest 是「这版能不能被核对」的唯一凭据。
                repoTag = stripTicks(optStringSafe(v, "repoTag")).trim(),
                repoDigest = repoDigestOf(v),
                // 手投版本直接登记的整包摘要（裸 64 位 hex）；与 repoDigest 互补。
                sha256 = normalizePackageHash(v, "sha256"),
                auto = auto,
                autoVia = if (auto) {
                    stripTicks(optStringSafe(v, "autoVia")).trim()
                        .takeIf { it == "repo" || it == "update-json" } ?: ""
                } else {
                    ""
                },
                prerelease = v.optBoolean("prerelease", false),
            )
        }.sortedWith(compareByDescending<MmrlVersion> { it.versionCode }.thenByDescending { it.timestamp })

        // 默认最新版取正式版；只有模块全是预发布时才退回预发布（详情页会把该行标成「预发布」）。
        val latest = versions.firstOrNull { !it.prerelease } ?: versions.firstOrNull()
        val latestTime = epochToIso(latest?.timestamp ?: 0L).ifEmpty {
            epochToIso(optEpochMillis(item, "time", "timestamp"))
        }

        return RepoModule(
            moduleId = moduleId,
            moduleName = moduleName,
            authors = author,
            authorList = if (author.isEmpty()) emptyList() else listOf(Author(name = author, link = "")),
            summary = summary,
            metamodule = false,
            zygisk = false,
            stargazerCount = 0,
            likes = item.optInt("likes", 0),
            updatedAt = latestTime,
            createdAt = "",
            latestRelease = latest?.version ?: "",
            latestReleaseTime = latestTime,
            latestVersionCode = latest?.versionCode ?: 0L,
            latestPrerelease = latest?.prerelease == true,
            latestAsset = latest?.let {
                ReleaseAsset(
                    name = readableReleaseAssetName(
                        it.zipUrl.substringAfterLast('/'),
                        moduleName,
                        it.version,
                    ),
                    downloadUrl = it.zipUrl,
                    size = it.size,
                    sha256 = it.sha256.ifBlank { it.repoDigest },
                )
            },
            sourceId = sourceId,
            sourceName = sourceName,
            // 酷安社区索引额外带的出处四字段；其它 MMRL 仓库没有这些键，读完就是空。
            source = stripTicks(optStringSafe(item, "source")).trim(),
            uploader = stripTicks(optStringSafe(item, "uploader")).trim(),
            coolapkUid = stripTicks(optStringSafe(item, "coolapkUid")).trim(),
            // 提交时间：秒/毫秒按数量级归一到毫秒。
            submittedAt = optEpochMillis(item, "submittedAt"),
            // 作者主页（不是上传者）：由上传者填写。归一化失败的链接按「没填」处理，
            // 不让一条坏链接把整条模块从列表里踢掉——老索引里这两键本来就不存在。
            authorCoolapkUrl = AuthorLinks.normalizeCoolapk(
                stripTicks(optStringSafe(item, "authorCoolapkUrl")),
            ) ?: "",
            authorGithubUrl = AuthorLinks.normalizeGithub(
                stripTicks(optStringSafe(item, "authorGithubUrl")),
            ) ?: "",
            // 源码仓库：归一化失败的地址按「没填」处理，界面据此显示「作者未提供公开源码」。
            repoUrl = GitHubRepoAddress.normalize(stripTicks(optStringSafe(item, "repoUrl"))) ?: "",
            // 更新地址只做「投稿时推断源码仓库」的线索，原样保留字符串，不要求能解析成 URL。
            updateJson = stripTicks(optStringSafe(item, "updateJson")).trim(),
            repoVerified = item.optBoolean("repoVerified", false),
            // 投稿者自报布尔，不是复核标记；界面不得据此打「已认证」绿标。
            verified = item.optBoolean("verified", false),
            repoCheckedAt = optEpochMillis(item, "repoCheckedAt"),
            repoLicense = stripTicks(optStringSafe(item, "repoLicense")).trim(),
            // 索引显式给了布尔就按它；没给时按「最新版有没有 repoTag」派生，
            // 免得旧索引只有仓库地址、却被列表说成「最新版未覆盖」。
            repoCoversLatest = repoCoversLatestOf(item, versions.firstOrNull()),
            // 自动检查摘要：只认官方约定的 schema / 风险枚举，读不懂就当索引没给。
            autoCheck = autoCheckOf(item),
            mmrl = MmrlModuleInfo(
                readmeUrl = stripTicks(optStringSafe(item, "readme")).trim().ifEmpty { null },
                supportUrl = stripTicks(optStringSafe(item, "support")).trim().ifEmpty { null },
                versions = versions,
            ),
            iconUrl = iconUrlOf(item, indexUrl),
        )
    }

    /**
     * MMRL / 社区索引的图标字段：`iconUrl` 与 `icon` 两种写法都认（前者优先）。
     * 地址交给 [RepoIconUrls.resolve] 过同源 / 白名单门禁，不合法就按「没给图标」处理，
     * 不踢掉整条模块。
     */
    private fun iconUrlOf(item: JSONObject, indexUrl: String): String? =
        RepoIconUrls.resolve(optStringSafe(item, "iconUrl"), indexUrl)
            ?: RepoIconUrls.resolve(optStringSafe(item, "icon"), indexUrl)

    /**
     * 注册表 v1 条目的图标：常规写法是站点根相对路径 `assets/<hash>.<ext>`；
     * 少数实现可能直接给绝对地址，按同源 / 白名单口径兜底。
     */
    private fun registryIconUrlOf(item: JSONObject, baseUrl: String?, indexUrl: String): String? {
        val raw = optStringSafe(item, "icon").ifEmpty { optStringSafe(item, "iconUrl") }
        if (raw.isEmpty()) return null
        RepoIconUrls.resolveRegistryPath(raw, baseUrl)?.let { return it }
        return RepoIconUrls.resolve(raw, indexUrl)
    }

    /** `sha256:` + 64 位小写十六进制；其它形状（大写、短哈希、别的前缀）一律当没有。 */
    private fun repoDigestOf(obj: JSONObject): String {
        val raw = stripTicks(obj.optString("repoDigest", "")).trim().lowercase(Locale.ROOT)
        return if (REPO_DIGEST_RE.matches(raw)) raw else ""
    }

    /**
     * 校验时刻统一成毫秒：索引可能给秒也可能给毫秒，按数量级判断。
     * 1e11 毫秒约等于 1973 年，比它小的数只可能是秒。多个键按顺序取第一个有值的。
     */
    private fun optEpochMillis(obj: JSONObject, vararg keys: String): Long {
        for (key in keys) {
            val value = optSecondsValue(obj, key)
            if (value <= 0L) continue
            return if (value < 100_000_000_000L) value * 1000L else value
        }
        return 0L
    }

    /**
     * 最新版是否被仓库证据覆盖。显式布尔优先；缺省时按「最新版带不带 repoTag」派生。
     * 旧索引连接口都没有时，派生结果也是 false——但那类条目根本没有 repoUrl，
     * 界面不会显示这一条，所以不会出现「没仓库却提示未覆盖」。
     */
    private fun repoCoversLatestOf(item: JSONObject, latest: MmrlVersion?): Boolean {
        val explicit = item.opt("repoCoversLatest")
        if (explicit is Boolean) return explicit
        return latest?.repoTag?.isNotEmpty() == true
    }

    /**
     * 解析索引里的 autoCheck 摘要。只认官方 schema 与 low/medium/high 三档；
     * 形状读不懂就返回 null（界面整块不画），不猜、不把未知字符串当风险等级。
     */
    private fun autoCheckOf(item: JSONObject): AutoCheckInfo? {
        val raw = item.optJSONObject("autoCheck") ?: return null
        if (optStringSafe(raw, "schema") != AUTO_CHECK_SCHEMA) return null
        val risk = optStringSafe(raw, "risk").lowercase(Locale.ROOT)
        if (risk !in AutoCheckInfo.RISKS) return null
        val checkedAt = optEpochMillis(raw, "checkedAt")
        if (checkedAt <= 0L) return null
        val features = LinkedHashSet<String>()
        val arr = raw.optJSONArray("features")
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val key = (arr.opt(i) as? String)?.trim().orEmpty()
                if (key in AutoCheckInfo.FEATURE_KEYS) features.add(key)
            }
        }
        return AutoCheckInfo(
            risk = risk,
            // 保持与索引约定的固定顺序，避免同一组标签因数组顺序变化而抖动。
            features = AutoCheckInfo.FEATURE_KEYS.filter { it in features },
            checkedAt = checkedAt,
        )
    }

    private val AUTO_CHECK_SCHEMA = "sukisu-auto-check-v1"

    private val REPO_DIGEST_RE = Regex("^sha256:[0-9a-f]{64}$")
    private val SHA256_HEX_RE = Regex("^[0-9a-f]{64}$")

    private fun stripTicks(s: String): String {
        val t = s.trim()
        return if (t.startsWith("`") && t.endsWith("`") && t.length >= 2) t.substring(1, t.length - 1) else t
    }

    /**
     * 只在 JSON 类型确实是字符串时取值；object/array 被 `optString` 序列化成原始 JSON 文本，
     * 那不是给人看的文案，一律按空串处理。
     */
    private fun optStringSafe(obj: JSONObject, key: String): String {
        val value = obj.opt(key) ?: return ""
        return (value as? String)?.trim().orEmpty()
    }

    /**
     * 归一化版本整包哈希：认裸 64 位小写十六进制与 `sha256:` 前缀两种形状，统一成裸 hex；
     * 其它形状（大写、短哈希、非法字符）按没给处理，交下载侧决定是否只走直连。
     */
    private fun normalizePackageHash(obj: JSONObject, key: String): String {
        val raw = stripTicks(optStringSafe(obj, key)).lowercase(Locale.ROOT)
        val hex = raw.removePrefix("sha256:")
        return if (SHA256_HEX_RE.matches(hex)) hex else ""
    }

    private fun optLongValue(obj: JSONObject, key: String): Long {
        val value = obj.opt(key) ?: return 0L
        return when (value) {
            is Number -> value.toLong()
            is String -> value.trim().toLongOrNull() ?: 0L
            else -> 0L
        }
    }

    private fun optSecondsValue(obj: JSONObject, key: String): Long {
        val value = obj.opt(key) ?: return 0L
        return when (value) {
            is Number -> value.toDouble().toLong()
            is String -> value.trim().toDoubleOrNull()?.toLong() ?: 0L
            else -> 0L
        }
    }

    /** [timestamp] 为 epoch 毫秒；0 或负数返回空串。 */
    private fun epochToIso(ms: Long): String {
        if (ms <= 0L) return ""
        return ISO_FORMAT.format(Instant.ofEpochMilli(ms))
    }
}

/**
 * The site root of [url] — scheme, host and port, with a trailing slash — or null when it is not
 * an http(s) address with a host.
 *
 * A registry document names its own paths relative to the site root (`api/v1/modules/X.json`)
 * rather than to the document that named them, so the root has to be kept and not the directory.
 */
internal fun registryBaseUrl(url: String): String? {
    val uri = runCatching { java.net.URI(url) }.getOrNull() ?: return null
    val scheme = uri.scheme?.takeIf { it.equals("https", true) || it.equals("http", true) } ?: return null
    val host = uri.host ?: return null
    val port = if (uri.port == -1) "" else ":${uri.port}"
    return "$scheme://$host$port/"
}

/** Resolves a site-root-relative [path] from a registry against its [baseUrl]. */
internal fun registryDocumentUrl(baseUrl: String, path: String): String =
    baseUrl + path.removePrefix("/")
