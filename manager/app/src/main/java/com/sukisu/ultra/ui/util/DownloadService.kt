@file:Suppress("RETURN_VALUE_NOT_USED")

package com.sukisu.ultra.ui.util

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.provider.MediaStore
import android.util.Log
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import com.sukisu.ultra.R
import com.sukisu.ultra.data.network.DownloadLimitExceededException
import com.sukisu.ultra.data.network.ResumableDownload
import com.sukisu.ultra.data.proxy.ProxyUrl
import com.sukisu.ultra.data.registry.DownloadVerificationException
import com.sukisu.ultra.data.registry.ExpectedFile
import com.sukisu.ultra.data.registry.RegistryDownloadStore
import com.sukisu.ultra.data.registry.RegistryUrls
import com.sukisu.ultra.data.repository.SettingsRepositoryImpl
import com.sukisu.ultra.ksuApp
import com.sukisu.ultra.ui.MainActivity
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.net.URLConnection
import java.util.concurrent.ConcurrentHashMap

enum class DownloadCompletionAction {
    INSTALL_MODULE,
    OPEN_FILE,
}

internal fun resolveDownloadMimeType(fileName: String, providedMimeType: String?): String =
    providedMimeType?.trim()?.takeIf { it.isNotEmpty() }
        ?: URLConnection.guessContentTypeFromName(fileName)
        ?: "application/octet-stream"

private const val HTTP_PARTIAL_CONTENT = 206
private const val HTTP_RANGE_NOT_SATISFIABLE = 416

/**
 * 内部信号：服务端拒绝了我们的 Range（416），本地这份 `.part` 已经不可信。
 * 只在 [DownloadService] 内部用来「丢掉前缀、从 0 再来一次」，不会冒泡给调用方。
 */
private class HttpRetryWithoutResume : IOException()

class DownloadService : Service() {

    companion object {
        const val CHANNEL_ID = "download_channel"
        const val ACTION_DOWNLOAD = "com.sukisu.ultra.action.DOWNLOAD"
        const val ACTION_CANCEL = "com.sukisu.ultra.action.CANCEL_DOWNLOAD"
        const val ACTION_DISMISS_DOWNLOAD = "com.sukisu.ultra.action.DISMISS_DOWNLOAD"
        const val ACTION_INSTALL_MODULE = "com.sukisu.ultra.action.INSTALL_MODULE"
        const val EXTRA_URL = "url"
        const val EXTRA_TOKEN = "token"
        const val EXTRA_FILE_NAME = "fileName"
        const val EXTRA_DOWNLOAD_ID = "downloadId"
        const val EXTRA_MODULE_URI = "moduleUri"
        const val EXTRA_EXPECTED_SIZE = "expectedSize"
        const val EXTRA_EXPECTED_SHA256 = "expectedSha256"
        const val EXTRA_RESUME_KEY = "resumeKey"

        /**
         * 本次下载允许的最大字节数，-1 表示不限。
         *
         * 没有哈希的下载（例如助手刷模块时的直链）拿不到 ExpectedFile，
         * 只能靠这个上限兜住「服务器返回一个超大流把存储写满」。
         */
        const val EXTRA_MAX_BYTES = "maxBytes"
        const val EXTRA_TARGET_PATH = "targetPath"
        const val EXTRA_MIME_TYPE = "mimeType"
        const val EXTRA_COOKIE = "cookie"
        const val EXTRA_USER_AGENT = "userAgent"
        const val EXTRA_COMPLETION_ACTION = "completionAction"
        const val EXTRA_DELETE_FILE_ON_DISMISS = "deleteFileOnDismiss"
        const val EXTRA_PROXY_BASE = "proxyBase"
        const val EXTRA_NOTIFY_ON_FAILURE = "notifyOnFailure"

        private const val COMPLETION_NOTIFICATION_ID_BASE = 100000
        private const val REGISTRY_DOWNLOAD_MAX_AGE_MS = 24L * 60 * 60 * 1000
        private const val UNVERIFIED_DOWNLOAD_DIR_NAME = "download_resume"

        /** 拿不到 Content-Length 时的落盘空间下限：至少留 128 MB 可用再写。 */
        private const val MIN_FALLBACK_FREE_BYTES = 128L * 1024 * 1024

        /**
         * 索引缺体积、且服务端也不给 Content-Length 时的硬上限：512 MB。
         * 模块包正常远小于此；超过即中止并删除半成品，防止无限流写满存储。
         */
        private const val DEFAULT_MAX_BYTES = 512L * 1024 * 1024

        /** WakeLock 最长持有时间兜底：超时后系统自动释放，防止泄漏。 */
        private const val WAKE_LOCK_TIMEOUT_MS = 10L * 60 * 60 * 1000

        /**
         * 取消一条下载。
         *
         * 调用方（候选链）等超时后必须主动收尾：服务被杀时它不会再发任何回调，而这条
         * 记录会一直占着通知栏。
         */
        fun cancel(context: Context, downloadId: Int) {
            runCatching {
                context.startService(Intent(context, DownloadService::class.java).apply {
                    action = ACTION_CANCEL
                    putExtra(EXTRA_DOWNLOAD_ID, downloadId)
                })
            }
        }
    }

    private fun sanitizeFileName(raw: String): String {
        val base = raw.substringAfterLast('/').substringAfterLast('\\')
            // 控制字符与 Windows 非法文件名字符 `: * ? " < > |` 替换成下划线；剥掉首尾点与空格。
            .replace(Regex("[\\x00-\\x1F:*?\"<>|]"), "_")
            .trim()
            .trim('.')
            .trim()
        return base.ifBlank { "download.bin" }
    }

    private val activeJobs = ConcurrentHashMap<Int, Job>()
    private val activeCalls = ConcurrentHashMap<Int, Call>()
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var notificationManager: NotificationManager

    /** 下载期间持有的 PARTIAL_WAKE_LOCK：息屏后台下载不让 CPU 休眠拖住 socket 读。 */
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        notificationManager = getSystemService(NotificationManager::class.java)
        createNotificationChannel()
        // 服务启动时清一遍上一轮被杀残留：registry 私有目录里超过 24h 的 .part / 空目录，
        // 以及 MediaStore 里 IS_PENDING=1 的半截行（best-effort，失败只记日志）。
        runCatching { RegistryDownloadStore.cleanup(registryStoreRoot(), REGISTRY_DOWNLOAD_MAX_AGE_MS) }
            .onFailure { Log.w("DownloadService", "registry cleanup failed", it) }
        runCatching {
            ResumableDownload.cleanupStale(
                File(cacheDir, UNVERIFIED_DOWNLOAD_DIR_NAME),
                REGISTRY_DOWNLOAD_MAX_AGE_MS,
            )
        }.onFailure { Log.w("DownloadService", "unverified resume cleanup failed", it) }
        sweepStalePendingMediaStore()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_DOWNLOAD -> {
                val url = intent.getStringExtra(EXTRA_URL) ?: return START_NOT_STICKY
                val fileName = intent.getStringExtra(EXTRA_FILE_NAME) ?: return START_NOT_STICKY
                val downloadId = intent.getIntExtra(EXTRA_DOWNLOAD_ID, -1)
                val mimeType = intent.getStringExtra(EXTRA_MIME_TYPE)
                val cookie = intent.getStringExtra(EXTRA_COOKIE)
                val userAgent = intent.getStringExtra(EXTRA_USER_AGENT)
                val completionAction = intent.getStringExtra(EXTRA_COMPLETION_ACTION)
                    ?.let { runCatching { DownloadCompletionAction.valueOf(it) }.getOrNull() }
                    ?: DownloadCompletionAction.INSTALL_MODULE
                if (downloadId == -1) return START_NOT_STICKY

                // 同一 downloadId 重复投递：旧任务的收尾钩子会按 id 摘除条目，直接跳过，
                // 不让二次投递覆盖新任务的 activeJobs/activeCalls。
                if (activeJobs.containsKey(downloadId)) {
                    Log.w("DownloadService", "duplicate ACTION_DOWNLOAD for $downloadId, skip")
                    return START_NOT_STICKY
                }
                acquireWakeLock()

                val notification = buildProgressNotification(downloadId, fileName, 0)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    startForeground(
                        downloadId, notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                    )
                } else {
                    startForeground(downloadId, notification)
                }

                val expectedSha256 = intent.getStringExtra(EXTRA_EXPECTED_SHA256)
                val expectedSize = intent.getLongExtra(EXTRA_EXPECTED_SIZE, -1L)
                val expected = expectedSha256?.let { ExpectedFile(expectedSize, it) }
                val maxBytes = intent.getLongExtra(EXTRA_MAX_BYTES, -1L).takeIf { it > 0 }
                // 代理前缀是入队那一刻的快照，服务端不再重新读远程清单；中间候选失败不弹通知。
                val proxyBase = intent.getStringExtra(EXTRA_PROXY_BASE)
                val notifyOnFailure = intent.getBooleanExtra(EXTRA_NOTIFY_ON_FAILURE, true)
                val resumeKey = intent.getStringExtra(EXTRA_RESUME_KEY)
                startDownload(
                    downloadId, url, fileName, mimeType, cookie, userAgent,
                    completionAction, expected, proxyBase, silentFailure = !notifyOnFailure,
                    maxBytes = maxBytes, resumeKey = resumeKey,
                )
            }

            ACTION_CANCEL -> {
                val downloadId = intent.getIntExtra(EXTRA_DOWNLOAD_ID, -1)
                if (downloadId != -1) {
                    activeJobs[downloadId]?.cancel()
                    activeCalls[downloadId]?.cancel()
                }
            }

            ACTION_DISMISS_DOWNLOAD -> {
                val downloadId = intent.getIntExtra(EXTRA_DOWNLOAD_ID, -1)
                val uri = intent.getStringExtra(EXTRA_MODULE_URI)?.let(Uri::parse)
                val deleteFileOnDismiss = intent.getBooleanExtra(EXTRA_DELETE_FILE_ON_DISMISS, true)
                if (downloadId != -1) {
                    notificationManager.cancel(COMPLETION_NOTIFICATION_ID_BASE + downloadId)
                }
                serviceScope.launch {
                    if (deleteFileOnDismiss && uri != null) deleteDownload(uri)
                    stopForegroundIfIdle()
                }
            }
        }
        return START_NOT_STICKY
    }

    /**
     * Verified downloads ([expected] != null) may only come from accelerable GitHub download URLs
     * and their CDN redirect targets; every hop is checked.
     *
     * 走加速时代理本身就是被请求的主机，它不在 GitHub 的域名表里，所以额外放行
     * 「[proxyBase] + 白名单内层地址」这种形状，见 [proxiedInnerGithubUrl]。
     */
    private fun registryClient(proxyBase: String?): OkHttpClient = hopCheckedClient(proxyBase, ::isAllowedRegistryHop)

    /**
     * 未校验 / 非 GitHub 白名单链路的客户端：逐跳只做 https、无 userinfo、非私网的宽口径校验。
     * 代理前缀仍走 `proxiedInnerGithubUrl` 闸门，不会借宽口径变成任意 URL 转发器。
     */
    private fun unverifiedClient(proxyBase: String?): OkHttpClient = hopCheckedClient(proxyBase) { url, base ->
        RegistryUrls.isAllowedUnverifiedHop(url) || proxiedInnerGithubUrl(url, base) != null
    }

    private fun hopCheckedClient(
        proxyBase: String?,
        hopAllowed: (String, String?) -> Boolean,
    ): OkHttpClient = ksuApp.okhttpClient.newBuilder()
        .followSslRedirects(false)
        .addNetworkInterceptor { chain ->
            val requestUrl = chain.request().url
            if (!hopAllowed(requestUrl.toString(), proxyBase)) {
                throw DownloadVerificationException(
                    DownloadVerificationException.Reason.URL_NOT_ALLOWED,
                    "Download host not allowed: ${requestUrl.host}"
                )
            }
            chain.proceed(chain.request())
        }
        .build()

    /** 单跳放行：白名单域名，或「入队时记下的代理前缀 + 白名单内层地址」。 */
    private fun isAllowedRegistryHop(url: String, proxyBase: String?): Boolean {
        if (RegistryUrls.isAllowedDownloadHop(url)) return true
        return proxiedInnerGithubUrl(url, proxyBase) != null
    }

    /**
     * 「代理前缀 + 白名单内层地址」→ 内层地址；不成立返回 null。
     *
     * 前缀取自入队时的候选快照：下载途中远程清单被刷新、过期、甚至暂时读不出来，都不该让一个
     * 已经排到队首的候选当场失效（旧实现每次下载都重新 load 一遍，最长还要等 15 秒网络）。
     * 前缀必须是无路径的 https 基址，内层必须通过 [RegistryUrls.isAccelerableGithubUrl]，
     * 所以放行代理域名不会变成放行任意 host。
     */
    private fun proxiedInnerGithubUrl(url: String, proxyBase: String?): String? {
        val base = proxyBase?.trim()?.trimEnd('/')?.takeIf { it.isNotEmpty() } ?: return null
        if (!ProxyUrl.isValidBaseUrl(base)) return null
        if (!url.startsWith("$base/", ignoreCase = true)) return null
        return url.substring(base.length + 1)
            .takeIf { RegistryUrls.isAccelerableGithubUrl(it) }
    }

    private fun startDownload(
        id: Int,
        url: String,
        fileName: String,
        mimeType: String?,
        cookie: String?,
        userAgent: String?,
        completionAction: DownloadCompletionAction,
        expected: ExpectedFile?,
        proxyBase: String?,
        silentFailure: Boolean,
        maxBytes: Long? = null,
        resumeKey: String? = null,
    ) {
        val job = serviceScope.launch(start = CoroutineStart.LAZY) {
            var pendingUri: Uri? = null
            var displayName = fileName
            var transferred = 0L
            val startedAt = System.currentTimeMillis()
            try {
                val uri = if (expected != null) {
                    // 带哈希的下载：GitHub 白名单地址走流式校验；其它 https 主机落盘后补算哈希。
                    val isGithubWhitelist = RegistryUrls.isAccelerableGithubUrl(url) ||
                        proxiedInnerGithubUrl(url, proxyBase) != null
                    if (isGithubWhitelist) {
                        // Already stored under its final name: delete it if cancelled before completion.
                        downloadVerified(id, url, fileName, expected, proxyBase).also {
                            pendingUri = it
                            transferred = expected.size
                        }
                    } else {
                        if (!RegistryUrls.isHttpsUrl(url)) {
                            throw DownloadVerificationException(
                                DownloadVerificationException.Reason.URL_NOT_ALLOWED,
                                "Download URL must be https"
                            )
                        }
                        downloadHashVerifiedRemote(id, url, fileName, expected, proxyBase).also {
                            pendingUri = it
                            transferred = expected.size
                        }
                    }
                } else {
                    // 未校验分支：硬性 https 闸门；代理前缀仍必须配 GitHub 内层，不能当任意转发器。
                    if (!RegistryUrls.isHttpsUrl(url)) {
                        throw DownloadVerificationException(
                            DownloadVerificationException.Reason.URL_NOT_ALLOWED,
                            "Download URL must be https"
                        )
                    }
                    if (ProxyUrl.looksLikeProxied(url) && proxiedInnerGithubUrl(url, proxyBase) == null) {
                        throw DownloadVerificationException(
                            DownloadVerificationException.Reason.URL_NOT_ALLOWED,
                            "Download URL not allowed"
                        )
                    }
                    // 索引/服务端都给不出体积时，用 512 MB 硬上限兜底，避免无限流写满存储。
                    val effectiveMaxBytes = maxBytes ?: DEFAULT_MAX_BYTES
                    var liveReporter: ProgressReporter? = null
                    val resumePart = ResumableDownload.partFile(
                        File(cacheDir, UNVERIFIED_DOWNLOAD_DIR_NAME),
                        resumeKey?.takeIf { it.isNotBlank() } ?: "$url|$fileName",
                    )
                    val result = try {
                        ResumableDownload.downloadToPart(
                            client = unverifiedClient(proxyBase),
                            partFile = resumePart,
                            maxBytes = effectiveMaxBytes,
                            requestBuilder = { Request.Builder().url(url).apply {
                                cookie?.takeIf { it.isNotEmpty() }?.let { addHeader("Cookie", it) }
                                userAgent?.takeIf { it.isNotEmpty() }?.let { addHeader("User-Agent", it) }
                            }.build() },
                            onProgress = { soFar, total ->
                                if (total > 0L) {
                                    val reporter = liveReporter
                                        ?: ProgressReporter(id, fileName, total).also { liveReporter = it }
                                    if (soFar < total) reporter.report(soFar)
                                }
                            },
                            checkActive = { ensureActive() },
                            beforeWrite = { _, remainingBytes ->
                                // 恢复落盘前预检：先看内部缓存能否装下剩余字节（已知按 1.2 倍余量，
                                // 未知大小给一个下限），不足就在创建/截断 `.part` 前失败。
                                val requiredBytes = if (remainingBytes > 0L) {
                                    (remainingBytes * 12 / 10).coerceAtLeast(remainingBytes)
                                } else {
                                    MIN_FALLBACK_FREE_BYTES
                                }
                                val free = cacheDir.usableSpace
                                if (free < requiredBytes) {
                                    throw IOException(
                                        "Not enough free space for $requiredBytes bytes on ${cacheDir.absolutePath}",
                                    )
                                }
                            },
                            onCall = { activeCalls[id] = it },
                            onNonSuccess = { code, _ -> IOException("HTTP $code") },
                        )
                    } catch (e: DownloadLimitExceededException) {
                        throw DownloadVerificationException(
                            DownloadVerificationException.Reason.SIZE_MISMATCH,
                            "Download is larger than the $effectiveMaxBytes byte limit",
                        )
                    }
                    ensureActive()
                    val downloaded = result.file
                    val total = if (result.totalBytes > 0L) result.totalBytes else downloaded.length()
                    // 先落到私有 `.part` 续传，完整后再写入系统下载目录；写公共目录失败时保留 `.part` 供重试。
                    val requiredBytes = (total * 12 / 10).coerceAtLeast(total)
                    val destination = DownloadDestination.create(
                        this@DownloadService,
                        fileName,
                        mimeType,
                        requiredBytes = requiredBytes,
                    )
                    pendingUri = destination.uri
                    displayName = destination.displayName
                    // 续传阶段已经按网络字节报过进度了；复制阶段不要新建 0% 的进度器，
                    // 否则进度条会从网络下载的百分比突然跳回 0%。
                    val reporter = liveReporter ?: ProgressReporter(id, displayName, total)
                    var copied = 0L
                    destination.openOutputStream().use { fos ->
                        downloaded.inputStream().use { input ->
                            val buf = ByteArray(64 * 1024)
                            while (true) {
                                ensureActive()
                                val read = input.read(buf)
                                if (read == -1) break
                                fos.write(buf, 0, read)
                                copied += read
                                if (liveReporter == null) reporter.report(copied)
                            }
                            fos.flush()
                        }
                    }
                    ensureActive()
                    destination.publish()
                    transferred = copied
                    reporter.report(total)
                    downloaded.delete()
                    destination.uri
                }
                ensureActive()
                pendingUri = null
                DownloadManager.markCompleted(id, uri, transferred, System.currentTimeMillis() - startedAt)

                notificationManager.cancel(id)
                notificationManager.notify(
                    COMPLETION_NOTIFICATION_ID_BASE + id,
                    buildCompletionNotification(id, displayName, uri, mimeType, completionAction)
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ensureActive()
                val verificationFailure = (e as? DownloadVerificationException)?.reason
                if (verificationFailure != null) {
                    Log.w("DownloadService", "Rejected download $url: ${e.message}")
                }
                DownloadManager.markFailed(id, e.message ?: "Unknown error", verificationFailure)

                notificationManager.cancel(id)
                // 只让链上最后一个候选报错：中间候选的失败对用户没有信息量。
                if (!silentFailure) {
                    notificationManager.notify(
                        COMPLETION_NOTIFICATION_ID_BASE + id,
                        buildFailureNotification(displayName, verificationFailure, e.message)
                    )
                }
            } finally {
                pendingUri?.let { deleteDownload(it) }
            }
        }
        activeJobs[id] = job
        job.invokeOnCompletion { cause ->
            val status = DownloadManager.downloads.value[id]?.status
            if (cause is CancellationException &&
                status != DownloadManager.Status.COMPLETED &&
                status != DownloadManager.Status.FAILED
            ) {
                DownloadManager.markFailed(id, "Cancelled")
                notificationManager.cancel(id)
            }
            activeCalls.remove(id)?.cancel()
            activeJobs.remove(id)
            stopForegroundIfIdle()
        }
        job.start()
    }

    private inner class ProgressReporter(private val id: Int, private val displayName: String, private val total: Long) {
        private var lastNotifiedProgress = -1
        private var lastReportedPercent = -1
        private var lastUiReportAt = 0L

        fun report(soFar: Long) {
            if (total <= 0) return
            val percent = ((soFar * 100L) / total).toInt().coerceIn(0, 100)
            if (percent == lastReportedPercent) return
            val now = SystemClock.elapsedRealtime()
            // 百分比本身最多变 100 次；再限制最短刷新间隔，避免高速下载瞬间刷爆全局状态与通知。
            if (percent < 100 && lastUiReportAt != 0L && now - lastUiReportAt < 120L) return
            lastReportedPercent = percent
            lastUiReportAt = now
            DownloadManager.updateProgress(id, percent)
            if (percent - lastNotifiedProgress >= 2 || percent == 100) {
                notificationManager.notify(id, buildProgressNotification(id, displayName, percent))
                lastNotifiedProgress = percent
            }
        }
    }

    private fun registryStoreRoot(): File = File(filesDir, RegistryDownloadStore.DIR_NAME)

    /**
     * Verified GitHub asset: only accelerable GitHub download URLs (and their CDN redirect
     * targets), streamed into app-private storage while size + SHA-256 are checked. A mismatching
     * file is deleted and never published; the flash step re-verifies the stored bytes before installing.
     *
     * 允许的地址有两类：直连的 GitHub 下载地址，以及「已知加速代理 + 白名单内层地址」。
     * 后者只是换一条到同一个下载资产的路，sha256 仍然由直连拿到的登记值把关，
     * 所以代理看到/改写内容也骗不过校验。
     */
    private suspend fun CoroutineScope.downloadVerified(
        id: Int,
        url: String,
        fileName: String,
        expected: ExpectedFile,
        proxyBase: String?,
    ): Uri {
        // 直连只放行 GitHub 下载域名；加速地址只认「入队快照里的代理 + 白名单内层」，不接受任意 host。
        val direct = RegistryUrls.isAccelerableGithubUrl(url)
        if (!direct && proxiedInnerGithubUrl(url, proxyBase) == null) {
            throw DownloadVerificationException(
                DownloadVerificationException.Reason.URL_NOT_ALLOWED,
                "Download URL not allowed"
            )
        }
        return downloadToRegistryStore(id, url, fileName, expected, proxyBase, registryClient(proxyBase))
    }

    /**
     * 非 GitHub 白名单但索引带了合法 size + sha256 的下载：地址已过 https 闸门，
     * 逐跳走宽口径校验；落盘进私有目录后由 [RegistryDownloadStore.download] 比对大小与哈希，
     * 不符即删、不进入安装步骤。
     */
    private suspend fun CoroutineScope.downloadHashVerifiedRemote(
        id: Int,
        url: String,
        fileName: String,
        expected: ExpectedFile,
        proxyBase: String?,
    ): Uri = downloadToRegistryStore(
        id, url, fileName, expected, proxyBase, unverifiedClient(proxyBase)
    )

    private suspend fun CoroutineScope.downloadToRegistryStore(
        id: Int,
        url: String,
        fileName: String,
        expected: ExpectedFile,
        proxyBase: String?,
        client: OkHttpClient,
    ): Uri {
        val root = registryStoreRoot()
        runCatching { RegistryDownloadStore.cleanup(root, REGISTRY_DOWNLOAD_MAX_AGE_MS) }
        val progress = ProgressReporter(id, fileName, expected.size)

        // 断点续传：上一轮（可能是别的进程、别的页面）留下的半成品还能用就带 Range 接着下。
        // 只有长度落在 (0, expected.size) 之间的才算候选；等于目标长度说明已经下完但没来得及改名，
        // 大于目标长度说明之前那次是错的，两种情况都清掉重下。
        val part = RegistryDownloadStore.partFileFor(root, expected)
        var resume = runCatching { part.takeIf { it.isFile && it.length() in 1 until expected.size } }.getOrNull()
        if (resume == null) runCatching { part.delete() }

        var attempt = 0
        while (true) {
            attempt++
            val offset = resume?.length() ?: 0L
            val request = Request.Builder().url(url).apply {
                if (offset > 0) header("Range", "bytes=$offset-")
            }.build()
            val call = client.newCall(request)
            activeCalls[id] = call
            ensureActive()
            try {
                val file = call.execute().use { resp ->
                    if (resp.code == HTTP_RANGE_NOT_SATISFIABLE) {
                        // 服务端认为这个 Range 越界：本地这份前缀不可用，丢掉后从 0 再来一次
                        runCatching { part.delete() }
                        throw HttpRetryWithoutResume()
                    }
                    if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
                    val accepted = resp.code == HTTP_PARTIAL_CONTENT
                    if (offset > 0 && !accepted) {
                        // 200 表示服务端/代理没吃 Range，只能整份重下（此时 part 会被从头覆盖）
                        Log.w("DownloadService", "range ignored by $url, restarting from zero")
                    }
                    RegistryDownloadStore.download(
                        input = resp.body.byteStream(),
                        root = root,
                        expected = expected,
                        fileName = fileName,
                        onProgress = progress::report,
                        checkActive = { ensureActive() },
                        resumeFrom = if (offset > 0 && accepted) resume else null,
                    )
                }
                return Uri.fromFile(file)
            } catch (e: HttpRetryWithoutResume) {
                if (attempt >= 2) throw IOException("HTTP $HTTP_RANGE_NOT_SATISFIABLE")
                resume = null
            } catch (e: IOException) {
                // 传输中断：保留 .part，下一次重试（或用户重试）能接着下，不白费已下的字节
                if (e !is DownloadVerificationException) {
                    Log.w("DownloadService", "download interrupted at ${resume?.length() ?: 0} bytes", e)
                }
                throw e
            }
        }
    }

    private fun deleteDownload(uri: Uri) {
        if (LegacyDownloadFiles.delete(uri)) return
        runCatching {
            if (uri.scheme == "file") {
                uri.path?.let { RegistryDownloadStore.delete(registryStoreRoot(), File(it)) }
                return@runCatching
            }
            contentResolver.delete(uri, null, null)
        }.onFailure {
            Log.w("DownloadService", "Failed to delete download: $uri", it)
        }
    }

    private fun acquireWakeLock() {
        wakeLock?.let { if (it.isHeld) return }
        runCatching {
            val pm = getSystemService(PowerManager::class.java)
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "TsukiSU:Download").apply {
                setReferenceCounted(false)
                acquire(WAKE_LOCK_TIMEOUT_MS)
            }
        }.onFailure { Log.w("DownloadService", "wakeLock acquire failed", it) }
    }

    private fun releaseWakeLock() {
        wakeLock?.let { runCatching { if (it.isHeld) it.release() } }
        wakeLock = null
    }

    /**
     * 清掉上一轮进程/服务被杀残留在 MediaStore 里的 IS_PENDING=1 半截行：scoped storage 下
     * 查询天然只返回本包自己的 Downloads 行，这里再只删修改时间早于 24h 的记录。
     * best-effort，任何查询/删除失败都只记日志，不影响下载。
     */
    private fun sweepStalePendingMediaStore() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        runCatching {
            val uri = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val cutoff = System.currentTimeMillis() - REGISTRY_DOWNLOAD_MAX_AGE_MS
            contentResolver.query(
                uri,
                arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.IS_PENDING, MediaStore.MediaColumns.DATE_MODIFIED),
                null, null, null,
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndex(MediaStore.MediaColumns._ID)
                val pendingIdx = cursor.getColumnIndex(MediaStore.MediaColumns.IS_PENDING)
                val dateIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED)
                while (cursor.moveToNext()) {
                    if (cursor.getInt(pendingIdx) != 1) continue
                    val dateMod = cursor.getLong(dateIdx) * 1000
                    if (dateMod >= cutoff) continue
                    val rowId = cursor.getLong(idIdx)
                    contentResolver.delete(uri, "${MediaStore.MediaColumns._ID}=?", arrayOf(rowId.toString()))
                }
            }
        }.onFailure { Log.w("DownloadService", "pending MediaStore sweep failed", it) }
    }

    private fun buildProgressNotification(
        id: Int,
        fileName: String,
        progress: Int
    ) = NotificationCompat.Builder(this, CHANNEL_ID)
        .setContentTitle(getString(R.string.download_progress_title, fileName))
        .setContentText("$progress%")
        .setSmallIcon(android.R.drawable.stat_sys_download)
        .setProgress(100, progress, progress == 0)
        .setOngoing(true)
        .setSilent(true)
        .addAction(
            android.R.drawable.ic_menu_close_clear_cancel,
            getString(R.string.download_cancel),
            createCancelPendingIntent(id)
        )
        .build()

    private fun buildCompletionNotification(
        id: Int,
        fileName: String,
        uri: Uri,
        mimeType: String?,
        completionAction: DownloadCompletionAction,
    ): android.app.Notification {
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.download_complete_title))
            .setContentText(getString(R.string.download_complete_content, fileName))
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setAutoCancel(true)

        val primaryPendingIntent = when (completionAction) {
            DownloadCompletionAction.INSTALL_MODULE -> PendingIntent.getActivity(
                this, id, Intent(this, MainActivity::class.java).apply {
                    action = ACTION_INSTALL_MODULE
                    putExtra(EXTRA_MODULE_URI, uri.toString())
                    putExtra(EXTRA_DOWNLOAD_ID, id)
                    putExtra(EXTRA_TOKEN, SettingsRepositoryImpl().intentToken)
                    addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK)
                }, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            ).also { builder.addAction(android.R.drawable.ic_menu_save, getString(R.string.download_install), it) }
            DownloadCompletionAction.OPEN_FILE -> PendingIntent.getActivity(
                this, id, Intent.createChooser(Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, resolveDownloadMimeType(fileName, mimeType))
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                }, getString(R.string.open)), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            ).also { builder.addAction(android.R.drawable.ic_menu_view, getString(R.string.open), it) }
        }
        builder.setContentIntent(primaryPendingIntent)

        // Add "Cancel" action button
        val dismissIntent = Intent(this, DownloadService::class.java).apply {
            action = ACTION_DISMISS_DOWNLOAD
            putExtra(EXTRA_DOWNLOAD_ID, id)
            putExtra(EXTRA_MODULE_URI, uri.toString())
            putExtra(EXTRA_DELETE_FILE_ON_DISMISS, completionAction == DownloadCompletionAction.INSTALL_MODULE)
        }
        val dismissPendingIntent = PendingIntent.getService(
            this,
            COMPLETION_NOTIFICATION_ID_BASE + id,
            dismissIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        builder.addAction(
            android.R.drawable.ic_menu_close_clear_cancel,
            getString(R.string.download_cancel),
            dismissPendingIntent
        )

        return builder.build()
    }

    private fun buildFailureNotification(
        fileName: String,
        verificationFailure: DownloadVerificationException.Reason? = null,
        error: String? = null,
    ) = NotificationCompat.Builder(this, CHANNEL_ID)
        .setContentTitle(getString(R.string.download_failed_title))
        .setContentText(
            when (verificationFailure) {
                null -> if (error?.startsWith("Not enough free space") == true) {
                    getString(R.string.mo_dl_no_space)
                } else {
                    getString(R.string.download_failed_content, fileName)
                }
                DownloadVerificationException.Reason.URL_NOT_ALLOWED -> getString(R.string.module_repo_download_url_blocked)
                DownloadVerificationException.Reason.SIZE_MISMATCH,
                DownloadVerificationException.Reason.SHA256_MISMATCH ->
                    getString(R.string.module_repo_download_verify_failed, fileName)
            }
        )
        .setSmallIcon(android.R.drawable.stat_notify_error)
        .setAutoCancel(true)
        .build()

    private fun createCancelPendingIntent(downloadId: Int): PendingIntent {
        val intent = Intent(this, DownloadService::class.java).apply {
            action = ACTION_CANCEL
            putExtra(EXTRA_DOWNLOAD_ID, downloadId)
        }
        return PendingIntent.getService(
            this,
            downloadId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.download_channel_name),
            NotificationManager.IMPORTANCE_LOW
        )
        notificationManager.createNotificationChannel(channel)
    }

    private fun stopForegroundIfIdle() {
        if (activeJobs.isEmpty()) {
            releaseWakeLock()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    override fun onDestroy() {
        // 服务被系统杀掉时协程也会被取消，invokeOnCompletion 未必来得及跑：这里主动把还挂着
        // 的任务标成失败，免得调用方永远等一个 PENDING（下载器的等待超时是最后一道保险）。
        activeJobs.keys.forEach { id ->
            val status = DownloadManager.downloads.value[id]?.status
            if (status != DownloadManager.Status.COMPLETED && status != DownloadManager.Status.FAILED) {
                DownloadManager.markFailed(id, "Service destroyed")
            }
        }
        serviceScope.cancel()
        activeCalls.values.forEach { it.cancel() }
        releaseWakeLock()
        super.onDestroy()
    }
}
