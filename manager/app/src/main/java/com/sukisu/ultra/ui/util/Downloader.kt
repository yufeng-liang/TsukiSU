package com.sukisu.ultra.ui.util

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.withTimeoutOrNull
import android.util.Log
import android.os.Build
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import com.sukisu.ultra.data.proxy.GithubProxyRouter
import com.sukisu.ultra.data.proxy.ProxyEntry
import com.sukisu.ultra.data.proxy.ProxyMode
import com.sukisu.ultra.data.proxy.ProxyRuntime
import com.sukisu.ultra.data.proxy.ProxyUrl
import com.sukisu.ultra.data.registry.DownloadVerificationException
import com.sukisu.ultra.data.registry.ExpectedFile
import com.sukisu.ultra.data.repository.CiManagerUpdater
import com.sukisu.ultra.ksuApp
import com.sukisu.ultra.ui.screen.home.getManagerVersion
import com.sukisu.ultra.ui.util.module.IncrementalPatchInfo
import com.sukisu.ultra.ui.util.module.LatestVersionInfo
import com.sukisu.ultra.data.repository.SettingsRepositoryImpl
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Request
import okhttp3.Response
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

/**
 * @author weishu
 * @date 2023/6/22.
 *
 * [altUrl] is tried once when [url] fails, which lets a repository whose declared asset
 * host has moved still install: the index keeps the old host while the files follow the
 * project to its new one.
 *
 * [expected] is the size + SHA-256 a registry release declared; [onFailed] reports the last
 * failed state (including a verification failure) instead of returning silently.
 *
 * 每个地址都会先按「GitHub 下载加速」展开成候选列表（粘性代理 → 其余代理 → 直连），
 * 逐个交给 [DownloadManager] 尝试。带 [expected] 时哈希仍由服务层兜底；没有哈希也照样走加速，
 * 这是「尽可能快」优先于「可校验」的取舍（updateJson 不保证给 sha256）。
 */
suspend fun download(
    url: String,
    fileName: String,
    altUrl: String? = null,
    onDownloaded: (Uri) -> Unit = {},
    onDownloading: () -> Unit = {},
    onProgress: (Int) -> Unit = {},
    expected: ExpectedFile? = null,
    onFailed: (DownloadManager.DownloadState) -> Unit = {},
    /** 整条候选链在等待窗口内全部超时（无终态回调）时回调；与 onFailed 分开以便区分提示。 */
    onTimeout: () -> Unit = {},
    onEnqueued: (Int) -> Unit = {},
    /**
     * 单文件体积上限，原样透传给 [DownloadManager]。
     *
     * 模块源那条路以前不传，服务层 [DownloadService] 的两道体积拦截对它就失效了：
     * 源索引给出的地址可以先写满磁盘，再在落盘后被判非法。
     */
    maxBytes: Long? = null,
    /**
     * 覆盖「按体积估算」的等待上限。
     *
     * 调用方自己有总预算时必须传：内外两层各算一套，先到的那层永远赢，
     * 另一层的上限等于写了不算数。
     */
    timeoutMs: Long? = null,
) {
    onDownloading()

    // 主地址在前、备用地址在后，各自展开；代理全挂才会轮到备用地址，直连是每条链路最后的兜底。
    // 没有哈希也照样展开：模块 updateJson 不保证给 sha256，而用户要的是尽量走加速。
    val origins = listOfNotNull(url, altUrl?.takeIf { it.isNotBlank() && it != url })
    val (candidates, proxies) = expandCandidates(origins)

    val proxyBases = candidates.map { ProxyUrl.entryOf(it, proxies)?.baseUrl }
    val entryIds = candidates.map { ProxyUrl.entryOf(it, proxies)?.id }
    // 整条候选链一次交给服务层：由分片下载引擎在链内完成断点续传、失败重试与低速自动换线，
    // 不再由调用方串行 enqueue 多个候选、每个候选都起一次前台服务与通知。
    val downloadId = DownloadManager.enqueue(
        context = ksuApp,
        url = candidates.first(),
        fileName = fileName,
        onCompleted = onDownloaded,
        expected = expected,
        resumeKey = buildString {
            append("download|").append(fileName)
            origins.forEach { append('|').append(it) }
        },
        proxyBase = proxyBases.firstOrNull(),
        notifyOnFailure = true,
        maxBytes = maxBytes,
        candidates = candidates,
        candidateProxyBases = proxyBases,
        candidateEntryIds = entryIds,
    )
    if (downloadId >= 0) {
        onEnqueued(downloadId)
    } else {
        withContext(Dispatchers.Main) { onTimeout() }
        return
    }

    val state = withTimeoutOrNull(timeoutMs ?: downloadWaitTimeoutMs(expected)) {
        DownloadManager.downloads
            .onEach { map -> map[downloadId]?.let { onProgress(it.progress) } }
            .first { map ->
                val status = map[downloadId]?.status
                status == DownloadManager.Status.COMPLETED ||
                    status == DownloadManager.Status.FAILED
            }[downloadId]
    }

    if (state == null) {
        // 服务被杀 / 再也不会回调：主动取消这一条，别让它继续占着通知栏和网络。
        DownloadService.cancel(ksuApp, downloadId)
        Log.w("Downloader", "download timed out for $downloadId")
        withContext(Dispatchers.Main) { onTimeout() }
        return
    }

    if (state.status == DownloadManager.Status.COMPLETED) {
        val finalUrl = state.finalUrl ?: candidates.first()
        ProxyUrl.entryOf(finalUrl, proxies)?.let { ProxyRuntime.prefs.recordSuccess(it, state.speedBytesPerSec) }
        return
    }
    val failed = state
    val rejectedBeforeNetwork =
        failed.verificationFailure == DownloadVerificationException.Reason.URL_NOT_ALLOWED
    // 分片引擎会在候选链内换线：失败时只把最后一次实际尝试过的通道记失败，
    // 不再把整条候选链（包括没试过的代理）一锅端。
    if (!rejectedBeforeNetwork) {
        failed.failedUrl?.let { url ->
            ProxyUrl.entryOf(url, proxies)?.let { ProxyRuntime.prefs.recordFailure(it.id) }
        }
    }
    Log.w("Downloader", "download failed for ${candidates.size} candidates: ${failed.error}")
    withContext(Dispatchers.Main) { onFailed(failed) }
}
/**
 * 把 [origins] 展开成按优先级排列的候选地址，并带回代理条目，便于事后记成功/失败。
 *
 * 不同原始地址之间也会去重（主地址与备用地址可能指向同一个资产）。代理配置读不到时
 * 退回「只下原始地址」：加速是锦上添花，不能因为它把正常下载挡死。
 */
private suspend fun expandCandidates(
    origins: List<String>,
): Pair<List<String>, List<ProxyEntry>> {
    val proxies = runCatching { ProxyRuntime.list.load() }.getOrDefault(emptyList())
    val expanded = runCatching {
        val mode = ProxyRuntime.prefs.mode()
        // 官方直连就是直连：不读排序、不竞速，也不产生任何测速流量。
        if (mode == ProxyMode.OFFICIAL) return@runCatching origins
        val pinnedId = ProxyRuntime.prefs.pinnedId()
        val lastGoodId = ProxyRuntime.prefs.lastGoodId()
        buildList {
            for (origin in origins) {
                val ranking = if (mode == ProxyMode.AUTO) rankingFor(origin) else emptyList()
                GithubProxyRouter.candidates(origin, mode, proxies, pinnedId, lastGoodId, ranking)
                    .filterNot { it in this }
                    .forEach { add(it) }
            }
        }
    }.getOrElse {
        Log.w("Downloader", "代理路由不可用，退回直连", it)
        origins
    }
    return (if (expanded.isEmpty()) origins else expanded) to proxies
}

/**
 * 竞速排序，最多软等 [RANKING_SOFT_WAIT_MS]。
 *
 * 首次竞速要跑满 8 秒；让用户盯着「正在准备下载」8 秒不值得。超时就按现有（可能为空的）
 * 顺序开跑，同时让 [ProxyProber.warmRanking] 在后台把结果写完，下一次下载直接命中缓存。
 */
private suspend fun rankingFor(origin: String): List<String> {
    ProxyRuntime.prober.warmRanking(origin)
    val measured = withTimeoutOrNull(RANKING_SOFT_WAIT_MS) {
        runCatching { ProxyRuntime.prober.ranking(origin) }.getOrDefault(emptyList())
    }
    return measured ?: emptyList()
}

/**
 * 单条候选的等待上限。
 *
 * 没有上限时，服务被杀、通知栏任务被清掉都会让 [download] 永远停在 first 等待上，整个更新
 * 流程卡死。按期望大小估一个宽松上限（64 KB/s 的龟速也够用），小文件有固定下限，大文件封顶。
 */
private fun downloadWaitTimeoutMs(expected: ExpectedFile?): Long {
    val size = expected?.size?.takeIf { it > 0 } ?: 0L
    val estimated = size / 64 * 1000 / 1024
    return (estimated + DOWNLOAD_WAIT_MIN_MS).coerceAtMost(DOWNLOAD_WAIT_MAX_MS)
}

private const val RANKING_SOFT_WAIT_MS = 2_000L
private const val DOWNLOAD_WAIT_MIN_MS = 5 * 60 * 1000L
private const val DOWNLOAD_WAIT_MAX_MS = 30 * 60 * 1000L

internal suspend fun isDownloadAvailable(uri: Uri): Boolean = withContext(Dispatchers.IO) {
    runCatching {
        ksuApp.contentResolver.openFileDescriptor(uri, "r").use { it != null }
    }.getOrDefault(false)
}

/**
 * 管理器自身更新的检查地址。
 *
 * 上游原实现写死的是官方仓库 SukiSU-Ultra/SukiSU-Ultra，但本机 APK 是 fork 版本：
 * versionCode 走 fork 自己的提交数（manager/build.gradle.kts 的 getVersionCode），
 * 与官方不同源，两者不可比。官方版本号一旦反超，用户会被引导去下载官方 APK——
 * 签名与本机不同，Android 不允许覆盖安装，只能卸载重装（仓库源配置会丢）。
 * 所以这里改成查本 fork 的最新 release。
 */
internal const val SELF_UPDATE_REPO = "yufeng-liang/SukiSU-Ultra"

/**
 * 代理测速样本：固定指向本仓库一个真实的 Release 二进制资产，而不是 `releases/latest` 页面。
 *
 * 原因：HTML 页面只有一百多 KB，而且部分加速线路只转发 `/releases/download/` 资产、不转发
 * release 页面（实测 ghproxy.monkeyray.net 对页面返回 550，对资产返回正常 206）。资产支持
 * Range，可以稳定读最多 1 MB / 2 秒来测真实下载速度；选 `ksud`（约 7 MB）是因为它比整个
 * APK 小，又足够大、不会在慢网测速结束前就下完。若将来清理了 v42033 这个 Release，需要同步
 * 把这个常量换到仍在的归档 Release 资产地址。
 */
internal const val PROXY_TEST_SAMPLE_URL =
    // 跟随 latest release，避免写死某个版本资产路径在旧 Release 被删后测速样本 404。
    "https://github.com/$SELF_UPDATE_REPO/releases/latest/download/ksud-aarch64-linux-android"

/**
 * 从 release 资产名里认出管理器 APK 并抽出 versionCode。
 *
 * 本 fork 的 APK 形如 `TsukiSU_mod_41749-release.apk`（versionName 是品牌标识 mod，
 * 版本号只在文件名末尾出现一次）；release 里同一批还躺着 8 个 `.ko`，以及可选
 * 的随机包名变体 `…-release-spoofed.apk`（不是给用户常规升级用的，排除掉）。
 * 仓库改名前的老资产用 `SukiSU_` 前缀，改名后用 `TsukiSU_` 前缀，两种都要认。
 * 认不出就返回 null，调用方按“没有更新”处理。
 */
internal fun matchSelfUpdateApk(name: String): Long? {
    if (!name.endsWith("-release.apk")) return null
    if (name.endsWith("-release-spoofed.apk")) return null
    // 上游用 SukiSU_v4.2.1_40994-release.apk 这套命名。本 fork 的 versionName 是
    // mod，绝不会以 v 开头；这里显式挡掉，是防「某次 release 误传了
    // 官方 APK」——那种情况下把用户引导去装它是覆盖安装不了的。
    if (name.startsWith("SukiSU_v") || name.startsWith("TsukiSU_v")) return null
    val match = Regex("""^(?:SukiSU|TsukiSU)_.+_(\d+)-release\.apk$""").find(name) ?: return null
    return match.groupValues[1].toLongOrNull()
}

/**
 * 检查管理器更新。
 *
 * [includePrerelease] 为 false 时只看正式版（`/releases/latest`）；为 true 时把
 * manager-ci 滚动预发布也拉进来和正式版比，取 versionCode 更大的那条。是否提示更新
 * 仍由调用方按「versionCode 大于当前已安装版本」判断，所以低版本号的预发布不会弹卡。
 */
suspend fun checkNewVersion(includePrerelease: Boolean = false): LatestVersionInfo {
    val stable = checkLatestRelease()
    if (!includePrerelease) return stable
    val prerelease = checkManagerCiRelease()
    return when {
        prerelease.versionCode <= 0L -> stable
        stable.versionCode <= 0L -> prerelease
        prerelease.versionCode > stable.versionCode -> prerelease
        // 版本号相同优先正式版，避免把与正式版等价的滚动构建标成预发布。
        else -> stable
    }
}

/**
 * 检查更新的接口地址，按顺序尝试：直连优先，失败后走能转发 `api.github.com` 的镜像。
 *
 * 国内直连 api.github.com 常被 RST，只走直连时首页永远看不到更新卡。实测 gh-proxy.org /
 * gh-proxy.com 支持把整个 api 地址拼在路径后面（200），ghproxy.net 会 403 —— 所以只列这两个。
 */
internal fun updateCheckUrls(): List<String> = githubApiUrls("releases/latest")

/** 预发布通道查 `manager-ci` 滚动 release 的 tag 接口（它永远不是 `/releases/latest`）。 */
internal fun prereleaseCheckUrls(): List<String> = githubApiUrls("releases/tags/$PRERELEASE_TAG")

private fun githubApiUrls(path: String): List<String> {
    val api = "https://api.github.com/repos/$SELF_UPDATE_REPO/$path"
    return listOf(
        api,
        "https://gh-proxy.org/$api",
        "https://gh-proxy.com/$api",
    )
}

/** 预发布通道只认这个 tag：滚动 CI 构建每次推送覆盖同一个 release。 */
internal const val PRERELEASE_TAG = "manager-ci"

/** 单次检查的超时；三个地址串行试，最坏约 20s。 */
private const val UPDATE_CHECK_TIMEOUT_MS = 8_000L

/** 直连 api.github.com 在国内经常被 RST/丢包，超时更短，尽快切到镜像。 */
private const val UPDATE_CHECK_DIRECT_TIMEOUT_MS = 4_000L

/** 成功检查结果缓存时长（内存 + 落盘）：避免首页每次刷新、冷启动都打 GitHub。 */
internal const val UPDATE_CHECK_CACHE_MS = 15 * 60 * 1000L

/** 所有通道都失败后短暂记住失败，避免每次刷新首页都重新等一轮超时。 */
private const val UPDATE_CHECK_FAILURE_TTL_MS = 2 * 60 * 1000L

/** 落盘缓存文件；与 settings 分开，避免更新缓存混进用户设置备份。 */
private const val UPDATE_CHECK_PREFS = "manager_update_check_cache"
private const val UPDATE_CHECK_SCHEMA = 1
private const val KEY_CACHE_PREFIX = "cache_"

/**
 * 一种检查口径的缓存与通道记忆。正式版与「正式版 + 预发布」必须分开缓存：
 * 否则先开开关查过一次预发布，关掉开关后 15 分钟内还会命中带预发布的结果。
 */
private class UpdateCheckMemo(val channel: String) {
    @Volatile var cache: Pair<Long, LatestVersionInfo>? = null
    @Volatile var failedAt: Long = 0L
    /** 上次成功的检查通道下标，下次优先走它，避免又先撞直连超时。 */
    @Volatile var lastWorkingIndex: Int = -1
    @Volatile var loadedFromDisk: Boolean = false
}

private val stableUpdateMemo = UpdateCheckMemo("stable")
private val prereleaseUpdateMemo = UpdateCheckMemo("prerelease")

/** 检查结果落盘封装；`appVersionCode` 对不上说明应用已覆盖安装，旧缓存连同补丁信息一起作废。 */
internal data class PersistedUpdateCheck(
    val checkedAt: Long,
    val info: LatestVersionInfo,
    val lastWorkingIndex: Int,
)

private fun updateCheckPrefs() =
    ksuApp.getSharedPreferences(UPDATE_CHECK_PREFS, Context.MODE_PRIVATE)

private fun installedManagerVersionCode(): Long =
    runCatching { getManagerVersion(ksuApp).versionCode }.getOrDefault(0L)

/**
 * 丢掉两种口径的缓存（例如用户切换了「检测预发布版本」开关），让下一次检查立刻按新口径请求。
 */
fun invalidateUpdateCheckCache() {
    listOf(stableUpdateMemo, prereleaseUpdateMemo).forEach { memo ->
        memo.cache = null
        memo.failedAt = 0L
        memo.loadedFromDisk = true
        try {
            updateCheckPrefs().edit().remove(KEY_CACHE_PREFIX + memo.channel).apply()
        } catch (_: Exception) {
        }
    }
}

private fun UpdateCheckMemo.loadPersistedIfNeeded(now: Long, appVersionCode: Long) {
    if (loadedFromDisk) return
    loadedFromDisk = true
    val raw = runCatching {
        updateCheckPrefs().getString(KEY_CACHE_PREFIX + channel, null)
    }.getOrNull() ?: return
    val persisted = decodeUpdateCheckCache(raw, now, appVersionCode) ?: return
    cache = persisted.checkedAt to persisted.info
    lastWorkingIndex = persisted.lastWorkingIndex
}

private fun UpdateCheckMemo.persist(checkedAt: Long, appVersionCode: Long, info: LatestVersionInfo) {
    val raw = encodeUpdateCheckCache(
        checkedAt = checkedAt,
        appVersionCode = appVersionCode,
        lastWorkingIndex = lastWorkingIndex,
        info = info,
    )
    try {
        updateCheckPrefs().edit().putString(KEY_CACHE_PREFIX + channel, raw).apply()
    } catch (_: Exception) {
    }
}

private fun encodeLatestVersionInfo(info: LatestVersionInfo): JSONObject = JSONObject().apply {
    put("versionCode", info.versionCode)
    put("downloadUrl", info.downloadUrl)
    put("changelog", info.changelog)
    put("sha256", info.sha256)
    put("assetSizeBytes", info.assetSizeBytes)
    put("publishedAt", info.publishedAt)
    put("isPrerelease", info.isPrerelease)
    put("patchManifestUrl", info.patchManifestUrl)
    info.incrementalPatch?.let { patch ->
        put("incrementalPatch", JSONObject().apply {
            put("baseApkPath", patch.baseApkPath)
            put("baseVersionCode", patch.baseVersionCode)
            put("patchUrl", patch.patchUrl)
            put("patchSha256", patch.patchSha256)
            put("patchSizeBytes", patch.patchSizeBytes)
        })
    }
}

private fun decodeLatestVersionInfo(obj: JSONObject): LatestVersionInfo? {
    val versionCode = obj.optLong("versionCode", 0L)
    val downloadUrl = obj.optString("downloadUrl", "")
    if (versionCode <= 0L || downloadUrl.isBlank()) return null
    val patch = obj.optJSONObject("incrementalPatch")?.let { p ->
        val patchUrl = p.optString("patchUrl", "")
        val patchSha = p.optString("patchSha256", "")
        val basePath = p.optString("baseApkPath", "")
        val patchSize = p.optLong("patchSizeBytes", 0L)
        if (patchUrl.isNotBlank() && patchSha.length == 64 && basePath.isNotBlank() && patchSize > 0L) {
            IncrementalPatchInfo(
                baseApkPath = basePath,
                baseVersionCode = p.optLong("baseVersionCode", 0L),
                patchUrl = patchUrl,
                patchSha256 = patchSha,
                patchSizeBytes = patchSize,
            )
        } else {
            null
        }
    }
    return LatestVersionInfo(
        versionCode = versionCode,
        downloadUrl = downloadUrl,
        changelog = obj.optString("changelog", ""),
        sha256 = obj.optString("sha256", ""),
        assetSizeBytes = obj.optLong("assetSizeBytes", 0L),
        publishedAt = obj.optString("publishedAt", ""),
        isPrerelease = obj.optBoolean("isPrerelease", false),
        patchManifestUrl = obj.optString("patchManifestUrl", ""),
        incrementalPatch = patch,
    )
}

internal fun encodeUpdateCheckCache(
    checkedAt: Long,
    appVersionCode: Long,
    lastWorkingIndex: Int,
    info: LatestVersionInfo,
): String = JSONObject()
    .put("schema", UPDATE_CHECK_SCHEMA)
    .put("at", checkedAt)
    .put("appVersionCode", appVersionCode)
    .put("lastWorkingIndex", lastWorkingIndex)
    .put("info", encodeLatestVersionInfo(info))
    .toString()

internal fun decodeUpdateCheckCache(raw: String?, now: Long, appVersionCode: Long): PersistedUpdateCheck? {
    if (raw.isNullOrBlank()) return null
    val root = runCatching { JSONObject(raw) }.getOrNull() ?: return null
    if (root.optInt("schema", 0) != UPDATE_CHECK_SCHEMA) return null
    if (root.optLong("appVersionCode", -1L) != appVersionCode) return null
    val checkedAt = root.optLong("at", 0L)
    if (now - checkedAt !in 0L until UPDATE_CHECK_CACHE_MS) return null
    val info = root.optJSONObject("info")?.let(::decodeLatestVersionInfo) ?: return null
    return PersistedUpdateCheck(
        checkedAt = checkedAt,
        info = info,
        lastWorkingIndex = root.optInt("lastWorkingIndex", -1),
    )
}

private suspend fun checkLatestRelease(): LatestVersionInfo =
    checkReleaseChannel(stableUpdateMemo, updateCheckUrls(), ::parseLatestRelease)

private suspend fun checkManagerCiRelease(): LatestVersionInfo =
    checkReleaseChannel(prereleaseUpdateMemo, prereleaseCheckUrls(), ::parseManagerCiRelease)

private suspend fun checkReleaseChannel(
    memo: UpdateCheckMemo,
    urls: List<String>,
    parse: (String, Boolean) -> LatestVersionInfo,
): LatestVersionInfo {
    if (!isNetworkAvailable(ksuApp)) return LatestVersionInfo()
    val now = System.currentTimeMillis()
    val appVersionCode = installedManagerVersionCode()
    memo.loadPersistedIfNeeded(now, appVersionCode)
    memo.cache?.takeIf { now - it.first in 0L until UPDATE_CHECK_CACHE_MS }?.let { return it.second }
    if (now - memo.failedAt in 0L until UPDATE_CHECK_FAILURE_TTL_MS) return LatestVersionInfo()
    val order = if (memo.lastWorkingIndex in urls.indices) {
        listOf(memo.lastWorkingIndex) + urls.indices.filterNot { it == memo.lastWorkingIndex }
    } else {
        urls.indices.toList()
    }
    for (index in order) {
        val fetched = fetchRelease(
            url = urls[index],
            viaMirror = index > 0,
            timeoutMs = if (index == 0) UPDATE_CHECK_DIRECT_TIMEOUT_MS else UPDATE_CHECK_TIMEOUT_MS,
            parse = parse,
        ) ?: continue
        val info = enrichWithIncrementalPatch(fetched, appVersionCode)
        memo.cache = now to info
        memo.failedAt = 0L
        memo.lastWorkingIndex = index
        memo.persist(now, appVersionCode, info)
        return info
    }
    memo.failedAt = now
    Log.w("UpdateCheck", "release: 直连与镜像都没能取到发布信息（${urls.firstOrNull()}）")
    return LatestVersionInfo()
}

/**
 * 发现新版时顺便核对增量清单：仅当目标版本比本机新、且带目标 APK sha256 与清单 URL 时解析。
 * 清单拉取/解析失败不阻断更新检查，直接保持完整包大小展示与整包下载回退。
 */
private suspend fun enrichWithIncrementalPatch(
    info: LatestVersionInfo,
    appVersionCode: Long,
): LatestVersionInfo {
    if (info.versionCode <= 0L || info.versionCode <= appVersionCode) return info
    if (info.patchManifestUrl.isBlank() || info.sha256.isBlank()) return info
    val patch = try {
        CiManagerUpdater(ksuApp).resolveIncrementalPatch(info)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (e: Exception) {
        Log.w("UpdateCheck", "incremental patch probe failed", e)
        null
    } ?: return info
    return info.copy(
        incrementalPatch = IncrementalPatchInfo(
            baseApkPath = patch.baseApkPath,
            baseVersionCode = patch.baseVersionCode,
            patchUrl = patch.patchUrl,
            patchSha256 = patch.patchSha256,
            patchSizeBytes = patch.patchSize,
        )
    )
}

/**
 * 拉一次 release JSON；网络或解析失败返回 null，交给调用方继续试下一个地址。
 *
 * [parse] 返回空 [LatestVersionInfo] 表示「查到了但目前没有可用的 APK 资产」，属于成功结果，会被缓存。
 */
private fun fetchRelease(
    url: String,
    viaMirror: Boolean,
    timeoutMs: Long,
    parse: (String, Boolean) -> LatestVersionInfo,
): LatestVersionInfo? = runCatching {
    val call = ksuApp.okhttpClient.newCall(Request.Builder().url(url).build())
    call.timeout().timeout(timeoutMs, TimeUnit.MILLISECONDS)
    call.execute().use { response ->
        if (!response.isSuccessful) {
            Log.w("UpdateCheck", "release: HTTP ${response.code} via ${if (viaMirror) "mirror" else "direct"}")
            null
        } else {
            parse(response.body.string(), viaMirror)
        }
    }
}.onFailure {
    Log.w("UpdateCheck", "release: check failed via $url", it)
}.getOrNull()

/** 解析 latest release 的 JSON；认得出版本号就返回更新信息，否则返回空结果。 */
private fun parseLatestRelease(body: String, viaMirror: Boolean): LatestVersionInfo {
    val json = org.json.JSONObject(body)
    val changelog = json.optString("body")
    val publishedAt = json.optString("published_at").trim()
    val assets = json.getJSONArray("assets")
    val assetObjects = (0 until assets.length()).mapNotNull { assets.optJSONObject(it) }
    val apkAsset = assetObjects.firstOrNull { matchSelfUpdateApk(it.optString("name")) != null }
    val versionCode = apkAsset?.let { matchSelfUpdateApk(it.optString("name")) }
    if (apkAsset == null || versionCode == null) {
        if (viaMirror) Log.i("UpdateCheck", "latest: 直连不可用，已通过镜像获取")
        return LatestVersionInfo()
    }
    // 管理器 APK 的哈希只能来自这条查询：走代理下载时它就是唯一的校验依据，
    // 拿不到就留空，下载侧会因此拒绝走代理（宁可直接下，也不能让代理决定装什么）。
    val digest = sha256DigestOf(apkAsset)
    if (digest == null) {
        Log.w("UpdateCheck", "latest: ${apkAsset.getString("name")} 没有 sha256，只能直连下载")
    }
    if (viaMirror) Log.i("UpdateCheck", "latest: 直连不可用，已通过镜像获取")
    val manifestUrl = assetObjects
        .firstOrNull { it.optString("name") == MANAGER_UPDATE_MANIFEST_ASSET }
        ?.optString("browser_download_url")
        .orEmpty()
    return LatestVersionInfo(
        versionCode = versionCode,
        downloadUrl = apkAsset.getString("browser_download_url"),
        changelog = changelog,
        sha256 = digest ?: "",
        assetSizeBytes = apkAsset.optLong("size", 0L),
        publishedAt = publishedAt,
        // 没有目标 APK 的 sha256 时无法校验补丁产物，直接当作没有增量清单。
        patchManifestUrl = if (digest != null) manifestUrl else "",
    )
}

/** manager-ci 预发布里按 ABI 拆分的 APK 资产信息。 */
internal data class ManagerCiApk(
    val name: String,
    val versionCode: Long,
    val abi: String,
)

/** 匹配形如 `TsukiSU_mod_42033-arm64-v8a-release.apk` 的拆分 APK 名。 */
private val MANAGER_CI_APK_REGEX = Regex("""^(?:SukiSU|TsukiSU)_.+_(\d+)-([a-z0-9_-]+)-release\.apk$""")

internal fun parseManagerCiApk(name: String): ManagerCiApk? {
    // 与 matchSelfUpdateApk 同一条防线：上游官方命名（TsukiSU_v4.2.1_...）即使误传也不认领，
    // 签名不同，覆盖安装会被系统拒绝。
    if (name.startsWith("SukiSU_v") || name.startsWith("TsukiSU_v")) return null
    val match = MANAGER_CI_APK_REGEX.matchEntire(name) ?: return null
    val versionCode = match.groupValues[1].toLongOrNull() ?: return null
    val abi = match.groupValues[2].lowercase()
    return ManagerCiApk(name, versionCode, abi)
}

/**
 * 从 manager-ci 的资产里挑本机架构对应的 APK。
 *
 * [supportedAbis] 按优先级排列（设备首选架构在前）；只在资产里找第一个命中的架构，
 * 都不命中返回 null —— 宁可不提示更新，也不能装错架构的包。
 */
internal fun selectManagerCiApk(names: List<String>, supportedAbis: List<String>): ManagerCiApk? {
    val candidates = names.mapNotNull(::parseManagerCiApk)
    if (candidates.isEmpty() || supportedAbis.isEmpty()) return null
    for (abi in supportedAbis) {
        val hit = candidates.firstOrNull { it.abi == abi.lowercase() }
        if (hit != null) return hit
    }
    return null
}

/** manager-ci 选中的发布资产：通用包（新）或旧的按 ABI 拆分包（兼容）。 */
internal data class ManagerCiSelection(
    val name: String,
    val versionCode: Long,
)

/** 当前 CI / 正式版通用包实际包含的 ABI（见 build-manager.yml 的 repack `-a` 参数）。 */
private val MANAGER_UNIVERSAL_ABIS = setOf("arm64-v8a", "armeabi-v7a")

/**
 * 从 manager-ci 的资产名里选本次更新要用的 APK。
 *
 * 新流程每次发布单个通用 APK（`TsukiSU_mod_<versionCode>-release.apk`，与正式版同命名），
 * 由 ARM 两套 ABI 共用，也才能和正式版共用同一套增量补丁流程；旧 Release 仍可能是按 ABI 拆分的
 * 资产，选不到通用包时回退旧逻辑，保证老客户端/历史资产兼容。
 *
 * 通用包只包含 ARM 库：设备 ABI 与之没有交集（如纯 x86_64 / riscv64）时不选它，
 * 否则会提示更新、下载完整包后又在 [CiManagerUpdater] 校验阶段失败。
 */
internal fun selectManagerCiAsset(names: List<String>, supportedAbis: List<String>): ManagerCiSelection? {
    if (supportedAbis.any { it.lowercase() in MANAGER_UNIVERSAL_ABIS }) {
        names.forEach { name ->
            val versionCode = matchSelfUpdateApk(name) ?: return@forEach
            return ManagerCiSelection(name = name, versionCode = versionCode)
        }
    }
    val split = selectManagerCiApk(names, supportedAbis) ?: return null
    return ManagerCiSelection(name = split.name, versionCode = split.versionCode)
}

/** 解析 manager-ci 滚动预发布的 JSON；只认带本机架构 APK 且确实处于预发布状态的 release。 */
private fun parseManagerCiRelease(body: String, viaMirror: Boolean): LatestVersionInfo {
    val json = JSONObject(body)
    if (json.optBoolean("draft", false) || !json.optBoolean("prerelease", false)) {
        return LatestVersionInfo()
    }
    val assets = json.optJSONArray("assets") ?: return LatestVersionInfo()
    val assetObjects = (0 until assets.length()).mapNotNull { assets.optJSONObject(it) }
    val selected = selectManagerCiAsset(
        names = assetObjects.map { it.optString("name") },
        supportedAbis = Build.SUPPORTED_ABIS.orEmpty().toList(),
    ) ?: return LatestVersionInfo()
    val asset = assetObjects.firstOrNull { it.optString("name") == selected.name } ?: return LatestVersionInfo()
    val changelog = json.optString("body")
    val publishedAt = json.optString("published_at").trim()
    val digest = sha256DigestOf(asset)
    if (digest == null) {
        Log.w("UpdateCheck", "prerelease: ${asset.getString("name")} 没有 sha256，只能直连下载")
    }
    if (viaMirror) Log.i("UpdateCheck", "prerelease: 直连不可用，已通过镜像获取")
    val manifestUrl = assetObjects
        .firstOrNull { it.optString("name") == MANAGER_UPDATE_MANIFEST_ASSET }
        ?.optString("browser_download_url")
        .orEmpty()
    return LatestVersionInfo(
        versionCode = selected.versionCode,
        downloadUrl = asset.getString("browser_download_url"),
        changelog = changelog,
        sha256 = digest ?: "",
        assetSizeBytes = asset.optLong("size", 0L),
        publishedAt = publishedAt,
        isPrerelease = true,
        patchManifestUrl = if (digest != null) manifestUrl else "",
    )
}

/**
 * 从 release 资产里取 sha256 摘要。
 *
 * GitHub 的 release 接口给的是 `"digest": "sha256:<64 位十六进制>"`；老接口没有这个字段，
 * 或者算法不是 sha256，一律返回 null —— 调用方按「没有哈希」处理，绝不能拿未知内容去装。
 */
private fun sha256DigestOf(asset: org.json.JSONObject): String? {
    val digest = asset.optString("digest").trim()
    if (!digest.startsWith("sha256:", ignoreCase = true)) return null
    val hex = digest.substringAfter("sha256:", "").trim()
    if (hex.length != 64 || !hex.all { it in "0123456789abcdefABCDEF" }) return null
    return hex.lowercase()
}
