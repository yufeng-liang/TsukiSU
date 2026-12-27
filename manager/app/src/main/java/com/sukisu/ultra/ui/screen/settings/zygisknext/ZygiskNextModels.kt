package com.sukisu.ultra.ui.screen.settings.zygisknext

import com.sukisu.ultra.data.registry.ExpectedFile
import org.json.JSONObject
import java.util.Locale

/** Zygisk Next 官方仓库与推荐页固定地址。 */
const val ZYGISK_NEXT_REPO_URL = "https://github.com/Dr-TSNG/ZygiskNext"
const val ZYGISK_NEXT_API_URL = "https://api.github.com/repos/Dr-TSNG/ZygiskNext/releases/latest"
const val ZYGISK_NEXT_MODULE_ID = "zygisksu"

/** 最近一次 release 查询结果；只保留下载/刷入真正需要的字段。 */
data class ZygiskNextRelease(
    val version: String,
    val tag: String,
    val assetName: String,
    val downloadUrl: String,
    val size: Long?,
    val sha256: String?,
) {
    fun toJson(): String = JSONObject()
        .put("version", version)
        .put("tag", tag)
        .put("assetName", assetName)
        .put("downloadUrl", downloadUrl)
        .put("size", size ?: JSONObject.NULL)
        .put("sha256", sha256 ?: JSONObject.NULL)
        .toString()

    companion object {
        fun fromJson(text: String): ZygiskNextRelease? = runCatching {
            val json = JSONObject(text)
            val version = json.optString("version").trim()
            val assetName = json.optString("assetName").trim()
            val downloadUrl = json.optString("downloadUrl").trim()
            if (version.isEmpty() || assetName.isEmpty() || downloadUrl.isEmpty()) return null
            ZygiskNextRelease(
                version = version,
                tag = json.optString("tag").trim(),
                assetName = assetName,
                downloadUrl = downloadUrl,
                size = json.optLong("size", 0L).takeIf { json.has("size") && !json.isNull("size") && it > 0L },
                sha256 = json.optString("sha256").trim().takeIf { it.isNotEmpty() },
            )
        }.getOrNull()
    }
}

/** 已安装的 Zygisk 提供者（Zygisk Next / ReZygisk / NeoZygisk 等）摘要。 */
data class ZygiskProviderInfo(
    val id: String,
    val name: String,
    val version: String,
    val enabled: Boolean,
    val running: Boolean,
    val pendingUpdate: Boolean,
    val remove: Boolean,
)

/** 推荐栏当前所处的状态；由已安装模块、待重启目录和本地下载文件共同推导，不依赖内存临时标记。 */
enum class ZygiskNextStage {
    Recommended,
    Downloading,
    Downloaded,
    PendingRestart,
    Active,
    SimilarInstalled,
}

/** 推荐栏的交互回调集合，双主题卡片与 Root 与安全页共用，避免逐项透传签名膨胀。 */
data class ZygiskNextCallbacks(
    val onDownload: () -> Unit = {},
    val onRetryRelease: () -> Unit = {},
    val onInstall: () -> Unit = {},
    val onDismissInstallPrompt: () -> Unit = {},
    val onReboot: () -> Unit = {},
    val onCancelDownload: () -> Unit = {},
)

enum class ZygiskNextReleaseError {
    NETWORK,
    RATE_LIMITED,
    INVALID,
}

/**
 * 判定一个模块是否为 Zygisk 提供者。
 *
 * 优先相信 ksud 返回的 `zygisk_provider` 标记（它只对真正提供 Zygisk 运行时的模块置位，
 * 不会把 LSPosed、Zygisk Assistant 这类「使用 Zygisk」的普通模块算进来）；
 * 个别旧版 ksud 没有这个字段时才回退到已知模块 id / 名称 / 描述，且只认明确的提供者。
 * 管理器自身与普通模块不会被误判。
 */
fun isZygiskProviderModule(
    zygiskProvider: Boolean,
    id: String,
    name: String,
    description: String,
): Boolean {
    if (zygiskProvider) return true
    val lowerId = id.trim().lowercase(Locale.ROOT)
    if (lowerId in KNOWN_PROVIDER_IDS) return true
    // 只按明确的提供者名字匹配；不因为名字里泛泛带 "zygisk" 就命中，
    // 否则 "Zygisk - LSPosed"、"Zygisk Assistant" 这类插件会被误当成运行时。
    val lowerName = name.trim().lowercase(Locale.ROOT)
    if (KNOWN_NAME_PATTERNS.any { it.containsMatchIn(lowerName) }) return true
    val lowerDescription = description.trim().lowercase(Locale.ROOT)
    return DESCRIPTION_MARKERS.any { lowerDescription.contains(it) }
}

/** Zygisk Next 自身可能出现的模块目录 id（不含 ReZygisk/NeoZygisk 等替代提供者）。 */
private val ZYGISK_NEXT_MODULE_IDS = setOf(
    "zygisksu",
    "zygisk_next",
    "zygisk-next",
)

private val KNOWN_PROVIDER_IDS = ZYGISK_NEXT_MODULE_IDS + setOf(
    "rezygisk",
    "re-zygisk",
    "neozygisk",
    "neo_zygisk",
    "neo-zygisk",
)

private val KNOWN_NAME_PATTERNS = listOf(
    Regex("""(^|[^a-z])zygisk\s*next([^a-z]|$)"""),
    Regex("""(^|[^a-z])rezygisk([^a-z]|$)"""),
    Regex("""(^|[^a-z])neo\s*zygisk([^a-z]|$)"""),
)

private val DESCRIPTION_MARKERS = listOf(
    "standalone implementation of zygisk",
    "zygisk implementation for kernelsu",
    "provides zygisk support",
    "zygisk runtime",
    "zygisk 独立实现",
    "为 kernelsu 提供 zygisk",
    "zygisk 运行时",
)

/** 从已安装模块与待重启目录/本地下载状态推导推荐栏状态。 */
fun resolveZygiskNextStage(
    providers: List<ZygiskProviderInfo>,
    pendingRestart: Boolean,
    downloading: Boolean,
    hasDownloadedFile: Boolean,
): ZygiskNextStage {
    if (pendingRestart) return ZygiskNextStage.PendingRestart
    if (providers.any { it.id.trim().lowercase(Locale.ROOT) in ZYGISK_NEXT_MODULE_IDS && it.enabled && it.running && !it.remove && !it.pendingUpdate }) {
        return ZygiskNextStage.Active
    }
    if (providers.isNotEmpty()) return ZygiskNextStage.SimilarInstalled
    if (downloading) return ZygiskNextStage.Downloading
    if (hasDownloadedFile) return ZygiskNextStage.Downloaded
    return ZygiskNextStage.Recommended
}

/**
 * 从 GitHub latest release JSON 选正确的可刷入 zip 并抽出元数据。
 *
 * Zygisk Next 的真实发布资产形如 `Zygisk-Next-1.5.3-880-22a1bf5-release.zip`：
 * 只取 `.zip`，优先带 `release` 的正式包、Zygisk-Next 前缀和 zygisk 关键字；
 * 明确排除 debug 包与校验文件。找不到合格 zip 返回 null，不拿其它资产凑数。
 */
fun parseZygiskNextRelease(body: String): ZygiskNextRelease? = runCatching {
    val json = JSONObject(body)
    val tag = json.optString("tag_name").trim().ifEmpty { json.optString("name").trim() }
    val version = tag.removePrefix("v").ifEmpty { tag }
    val assets = json.optJSONArray("assets") ?: return null

    var bestScore = Int.MIN_VALUE
    var best: ZygiskNextRelease? = null
    for (index in 0 until assets.length()) {
        val asset = assets.optJSONObject(index) ?: continue
        val name = asset.optString("name").trim()
        val url = asset.optString("browser_download_url").trim()
        if (name.isEmpty() || url.isEmpty()) continue
        val lower = name.lowercase(Locale.ROOT)
        if (!lower.endsWith(".zip")) continue
        if (lower.contains("debug")) continue
        if (!lower.contains("zygisk") && !lower.startsWith("zygisk-next")) continue
        if (!url.startsWith("https://github.com/Dr-TSNG/ZygiskNext/releases/download/", ignoreCase = true)) continue

        var score = 0
        if (lower.contains("release")) score += 4
        if (lower.startsWith("zygisk-next")) score += 2
        if (lower.contains("zygisk")) score += 1
        if (lower.contains("sha256")) score -= 10
        if (score <= bestScore) continue
        val size = asset.optLong("size", 0L).takeIf { it > 0L }
        val sha256 = parseSha256Digest(asset.optString("digest"))
        bestScore = score
        best = ZygiskNextRelease(
            version = version,
            tag = tag,
            assetName = name,
            downloadUrl = url,
            size = size,
            sha256 = sha256,
        )
    }
    best
}.getOrNull()

internal fun parseSha256Digest(digest: String): String? {
    val value = digest.trim()
    if (!value.startsWith("sha256:", ignoreCase = true)) return null
    val hex = value.substringAfter("sha256:", "").trim()
    if (hex.length != 64 || !hex.all { it in "0123456789abcdefABCDEF" }) return null
    return hex.lowercase(Locale.ROOT)
}

/**
 * 缺少合法 SHA-256 摘要时的兜底体积核对：返回仍需比对的期望字节数；无需兜底核对返回 null。
 *
 * - 有合法哈希：交给 ExpectedFile 做「大小 + 哈希」完整校验，这里不重复；
 * - 无哈希但声明了正数体积：下载完成后仍比对一次文件大小，截断/损坏的半截包丢弃；
 * - 体积未知：保留 maxBytes 上限拦截，不做大小比对。
 *
 * 摘要合法性直接复用 [ExpectedFile.parse]：release 解析落盘的 `sha256` 是裸 64 位十六进制，
 * 旧缓存里也可能带 `sha256:` 前缀，与下载校验认的形状保持同一口径。
 */
fun expectedSizeWhenDigestUnverified(size: Long?, sha256: String?): Long? {
    val declared = size ?: return null
    if (declared <= 0L) return null
    if (ExpectedFile.parse(declared, sha256.orEmpty()) != null) return null
    return declared
}

/**
 * 把 release 查询的失败现场归类为可展示的错误类型。纯函数，便于单测：
 * - 设备完全没网：NETWORK；
 * - 命中 403/429：RATE_LIMITED；
 * - 其它 HTTP 失败：NETWORK；
 * - 能联通但解析不出合格资产：INVALID。
 */
fun classifyReleaseError(
    networkAvailable: Boolean,
    rateLimited: Boolean,
    sawHttpFailure: Boolean,
): ZygiskNextReleaseError = when {
    !networkAvailable -> ZygiskNextReleaseError.NETWORK
    rateLimited -> ZygiskNextReleaseError.RATE_LIMITED
    sawHttpFailure -> ZygiskNextReleaseError.NETWORK
    else -> ZygiskNextReleaseError.INVALID
}

/**
 * release 元数据候选地址顺序：粘性/上次成功代理优先，其次官方直连，最后两个可转发
 * api.github.com 的镜像兜底。纯拼接逻辑，代理条目是否有效由调用方判断；这里只负责顺序与去重。
 */
fun orderedReleaseApiUrls(api: String, proxyCandidate: String?): List<String> =
    listOfNotNull(
        proxyCandidate?.takeIf { it.isNotBlank() },
        api,
        "https://gh-proxy.org/$api",
        "https://gh-proxy.com/$api",
    ).distinct()

/** 模块页空态是否展示推荐卡：加载完成、本机模块列表为空，且不是已生效/已装类似模块。Material/Miuix 两侧共用同一判断。 */
fun shouldShowZygiskNextCard(
    hasLoaded: Boolean,
    moduleListEmpty: Boolean,
    stage: ZygiskNextStage,
): Boolean =
    hasLoaded && moduleListEmpty &&
        stage != ZygiskNextStage.Active && stage != ZygiskNextStage.SimilarInstalled