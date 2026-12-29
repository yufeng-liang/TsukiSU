package com.sukisu.ultra.data.repository

import android.annotation.SuppressLint
import android.content.ContentValues
import android.os.Environment
import android.provider.MediaStore
import android.media.MediaScannerConnection
import androidx.core.net.toUri
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import com.sukisu.ultra.R
import com.sukisu.ultra.data.network.DownloadLimitExceededException
import com.sukisu.ultra.data.network.ResumableDownload
import com.sukisu.ultra.data.proxy.GithubProxyRouter
import com.sukisu.ultra.data.proxy.ProxyEntry
import com.sukisu.ultra.data.proxy.ProxyMode
import com.sukisu.ultra.data.proxy.ProxyRuntime
import com.sukisu.ultra.data.proxy.ProxyUrl
import com.sukisu.ultra.data.registry.RegistryUrls
import com.sukisu.ultra.ksuApp
import com.sukisu.ultra.ui.util.module.LatestVersionInfo
import com.sukisu.ultra.ui.util.getRootShell
import com.sukisu.ultra.ui.util.shellQuote
import com.sukisu.ultra.ui.util.withNewRootShell
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import android.os.SystemClock
import com.sukisu.ultra.BuildConfig
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.zip.ZipFile


class CiManagerUpdater(private val context: Context) {
    enum class Stage {
        DOWNLOADING,
        VERIFYING,
        INSTALLING,
    }

    enum class InstallOutcome {
        /** root 静默安装成功。 */
        INSTALLED,

        /** 已提交系统安装器，等待用户确认。 */
        SUBMITTED,

        /** 已安装版本不低于目标版本，无需再次安装。 */
        ALREADY_INSTALLED,
    }

    /** 缓存 APK 缺失/损坏/校验失败，不应继续保留“安装”重试入口。 */
    class InvalidApkException(message: String, cause: Throwable? = null) : IOException(message, cause)

    /** root 安装失败且没有“安装未知应用”权限，需要跳系统授权页。 */
    class InstallPermissionRequiredException(message: String) : IOException(message)

    /**
     * [keepApk] false installs straight from the private cache copy and never
     * writes the APK to Downloads, so nothing is left behind after the update.
     *
     * The downloaded APK is kept in the private cache even when installation fails
     * or is handed off to the system installer, so [installDownloaded] can retry
     * the installation without downloading again.
     *
     * [onProgress], [onApkReady] and [onStage] are invoked on the calling (IO)
     * thread. Progress is throttled to a few updates per second; the final
     * callback reports 100%.
     */
    fun updateAndInstall(
        update: LatestVersionInfo,
        keepApk: Boolean = true,
        onStage: (Stage) -> Unit = {},
        onProgress: (downloadedBytes: Long, totalBytes: Long, bytesPerSecond: Long) -> Unit = { _, _, _ -> },
        onApkReady: (apkPath: String) -> Unit = {},
    ): InstallOutcome {
        // 传进来的地址可能已经被上一跳套了代理前缀（下载链路会做候选展开）。前缀校验必须针对
        // 还原后的原始 GitHub 地址，否则被代理包过的地址永远通不过 startsWith，更新直接判成「地址无效」。
        // 还原不出来（代理列表加载失败/不是已知代理）时保留原样，交给下面的校验去拒绝。
        val entries = proxyEntries()
        val originalUrl = ProxyUrl.unwrap(update.downloadUrl, entries) ?: update.downloadUrl
        if (!isAllowedReleaseAsset(originalUrl)) {
            throw IOException(context.getString(R.string.ci_update_request_failed))
        }
        val abi = supportedAbi()
        val pending = pendingApkFile(context)
        val apk = File.createTempFile("manager-ci-", ".apk", context.cacheDir)
        try {
            // 新一轮下载开始前先丢弃旧的待安装缓存，避免把上一版的 APK 当成本次结果。
            pending.delete()
            // 候选通道都基于原始地址展开，所以把归一化后的地址连同 sha256 一起往下传。
            onStage(Stage.DOWNLOADING)
            download(update.copy(downloadUrl = originalUrl), apk, entries, onProgress)
            onStage(Stage.VERIFYING)
            if (!verifyApk(apk, abi, update.versionCode)) {
                throw IOException(context.getString(R.string.ci_update_not_newer))
            }
            if (!apk.renameTo(pending)) {
                try {
                    apk.inputStream().use { input -> pending.outputStream().use { input.copyTo(it) } }
                } catch (e: Exception) {
                    pending.delete()
                    throw e
                }
            }
            // 先告诉调用方缓存包已就绪，再尽力另存一份到 Downloads：归档失败不能阻断安装或丢掉重试入口。
            onApkReady(pending.absolutePath)
            if (keepApk) {
                try {
                    // 文件名从原始地址取：别把代理域名带进 Downloads。
                    saveToDownloads(pending, originalUrl)
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to keep a copy of the update APK in Downloads", e)
                }
            }
            onStage(Stage.INSTALLING)
            val outcome = installPrepared(pending)
            if (outcome == InstallOutcome.INSTALLED) pending.delete()
            return outcome
        } finally {
            apk.delete()
        }
    }

    /**
     * 不重新下载，直接安装上次已下载并校验过的缓存 APK（供更新横幅的「安装」按钮重试）。
     * 安装前重新校验文件存在、sha256（有值时）、包名/版本号/ABI 和签名（release 构建）。
     */
    fun installDownloaded(
        apkPath: String,
        expectedVersionCode: Long,
        expectedSha256: String = "",
        onStage: (Stage) -> Unit = {},
    ): InstallOutcome {
        val apk = File(apkPath)
        if (!apk.isFile || apk.length() <= 0L) {
            apk.delete()
            throw InvalidApkException(context.getString(R.string.ci_update_invalid_apk))
        }
        val expectedHash = expectedSha256Of(expectedSha256)
        if (expectedHash != null) {
            val actual = sha256Of(apk)
            if (!MessageDigest.isEqual(actual.toByteArray(), expectedHash.toByteArray())) {
                apk.delete()
                throw InvalidApkException(context.getString(R.string.ci_update_invalid_apk))
            }
        } else {
            Log.w(TAG, "Cached update APK has no sha256 digest; skipping hash re-check")
        }
        val abi = supportedAbi()
        val isNewer = try {
            verifyApk(apk, abi, expectedVersionCode)
        } catch (e: InvalidApkException) {
            apk.delete()
            throw e
        }
        if (!isNewer) {
            apk.delete()
            return InstallOutcome.ALREADY_INSTALLED
        }
        onStage(Stage.INSTALLING)
        val outcome = installPrepared(apk)
        if (outcome == InstallOutcome.INSTALLED) apk.delete()
        return outcome
    }

    /**
     * 优先 root 静默安装：成功就结束；失败（无 root、pm 报错、命令异常）继续走系统安装器。
     */
    private fun installPrepared(apk: File): InstallOutcome {
        if (getRootShell().isRoot) {
            val rootFailure = try {
                val result = withNewRootShell {
                    if (!isRoot) throw IOException(context.getString(R.string.ci_update_install_failed))
                    // Stream via stdin: system_server cannot open an app-private cache path on SELinux devices.
                    newJob().add("cat ${apk.absolutePath.shellQuote()} | pm install -r -S ${apk.length()}").exec()
                }
                val output = (result.out + result.err).joinToString("\n")
                if (result.isSuccess && !output.contains("Failure", ignoreCase = true)) {
                    return InstallOutcome.INSTALLED
                }
                output.ifBlank { context.getString(R.string.ci_update_install_failed) }
            } catch (e: Exception) {
                e.message ?: e.javaClass.simpleName
            }
            Log.w(TAG, "Root silent install failed; falling back to system installer: $rootFailure")
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            throw InstallPermissionRequiredException(context.getString(R.string.ci_update_install_permission))
        }
        submitInstall(apk)
        return InstallOutcome.SUBMITTED
    }

    private fun supportedAbi(): String =
        Build.SUPPORTED_ABIS.firstOrNull()?.takeIf { it in SUPPORTED_ABIS }
            ?: throw IOException(context.getString(R.string.ci_update_unsupported_arch))

    private fun saveToDownloads(apk: File, url: String) {
        val name = url.toUri().lastPathSegment
            ?.substringAfterLast('/')?.substringAfterLast('\\')
            ?.takeIf { it.endsWith(".apk") } ?: "SukiSU-update.apk"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, name)
                put(MediaStore.Downloads.MIME_TYPE, "application/vnd.android.package-archive")
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IOException("Cannot create APK in Downloads")
            try {
                val output = resolver.openOutputStream(uri) ?: throw IOException("Cannot write APK to Downloads")
                output.use { out -> apk.inputStream().use { it.copyTo(out) } }
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                if (resolver.update(uri, values, null, null) != 1) throw IOException("Cannot publish APK in Downloads")
            } catch (e: Exception) {
                resolver.delete(uri, null, null)
                throw e
            }
        } else {
            @Suppress("DEPRECATION")
            val directory = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            if (!directory.isDirectory && !directory.mkdirs()) throw IOException("Cannot create Downloads directory")
            // Never overwrite another user's download; an incomplete copy is deleted on failure.
            var destination = File(directory, name)
            var index = 1
            while (!destination.createNewFile()) {
                destination = File(directory, "${name.removeSuffix(".apk")} (${index++}).apk")
            }
            try {
                apk.inputStream().use { input -> destination.outputStream().use { input.copyTo(it) } }
            } catch (e: Exception) {
                destination.delete()
                throw e
            }
            MediaScannerConnection.scanFile(context, arrayOf(destination.absolutePath),
                arrayOf("application/vnd.android.package-archive"), null)
        }
    }

    /**
     * 下载 [update] 到 [destination]：按路由展开候选通道、逐个尝试，并按 [LatestVersionInfo.sha256]
     * 校验内容。
     *
     * 安全底线（这是唯一一条会把 APK 装进系统的链路，不能容忍内容被中间人改写）：
     * - 代理是 TLS 终点，能看见也能改下载内容，所以**拿不到 sha256 时只许直连**，一个代理都不套；
     * - 有 sha256 才展开代理候选，每个候选下完立刻比对，不匹配就丢弃并换下一个；
     * - 直连同样会比对 sha256（发布端换了包却没改版本时能提前发现）。
     */
    private fun download(
        update: LatestVersionInfo,
        destination: File,
        entries: List<ProxyEntry>,
        onProgress: (downloadedBytes: Long, totalBytes: Long, bytesPerSecond: Long) -> Unit,
    ) {
        val expectedSha256 = expectedSha256Of(update.sha256)
        val originalUrl = update.downloadUrl
        // sha256 为空 = 没有校验依据：候选列表只有直连，绝不套代理（代理能改包，改完也无从发现）。
        // 用户选了「官方直连」时同理：不竞速、不把请求打到第三方。
        val mode = ProxyRuntime.prefs.mode()
        val candidates = if (expectedSha256 == null || mode == ProxyMode.OFFICIAL) {
            listOf(originalUrl)
        } else {
            // 竞速排序（含直连）可能为空：拿不到就交给路由的保守默认顺序。
            // 先触发测速再最多软等 2s，和 Downloader 一致 —— 别让首次更新白等满竞速的 8s。
            ProxyRuntime.prober.warmRanking(originalUrl)
            val ranking = runBlocking {
                withTimeoutOrNull(RANKING_SOFT_WAIT_MS) {
                    runCatching { ProxyRuntime.prober.ranking(originalUrl) }.getOrDefault(emptyList())
                }
            } ?: emptyList()
            GithubProxyRouter.candidates(
                originalUrl = originalUrl,
                mode = mode,
                entries = entries,
                pinnedId = ProxyRuntime.prefs.pinnedId(),
                lastGoodId = ProxyRuntime.prefs.lastGoodId(),
                ranking = ranking,
            )
        }

        val partFile = ResumableDownload.partFile(
            File(context.cacheDir, "manager-update"),
            "manager-update|${originalUrl}|${update.versionCode}|${update.sha256}",
        )
        var lastError: IOException? = null
        for (candidate in candidates) {
            val startedAt = System.nanoTime()
            try {
                val bytes = downloadOne(candidate, destination, expectedSha256, partFile, onProgress)
                if (expectedSha256 != null) {
                    // 粘性记忆只记代理通道；直连没有 id 可记。
                    ProxyUrl.entryOf(candidate, entries)?.let { entry ->
                        val elapsedMs = (System.nanoTime() - startedAt) / 1_000_000
                        val speed = if (elapsedMs > 0) bytes * 1000 / elapsedMs else 0L
                        ProxyRuntime.prefs.recordSuccess(entry, speed)
                    }
                }
                return
            } catch (e: IOException) {
                // 只清掉本轮完整输出文件；`.part` 由统一下载助手保留，换通道或下次重试继续续传。
                destination.delete()
                ProxyUrl.entryOf(candidate, entries)?.let { ProxyRuntime.prefs.recordFailure(it.id) }
                if (candidates.size > 1) {
                    Log.w(TAG, "update asset failed on channel, trying next: $candidate", e)
                }
                lastError = e
            }
        }
        throw lastError ?: IOException(context.getString(R.string.ci_update_download_failed))
    }

    /**
     * 单通道流式下载到 [destination]，边写边算 sha256。
     *
     * 绝不把整包读进内存：上限 [MAX_APK_BYTES] 是 512MB，整包读取在低端机上必 OOM。
     * 大小上限查两次（Content-Length + 实际累计），避免服务端不报长度时无限写盘。
     *
     * @return 实际写入的字节数。
     */
    private fun downloadOne(
        url: String,
        destination: File,
        expectedSha256: String?,
        partFile: File,
        onProgress: (downloadedBytes: Long, totalBytes: Long, bytesPerSecond: Long) -> Unit,
    ): Long {
        // 进度采样：速度按「本次单通道下载」的起点算，节流到 200ms 一次，末尾再补报一次。
        val startedAt = SystemClock.elapsedRealtime()
        var lastReportAt = 0L
        val result = try {
            runBlocking {
                ResumableDownload.downloadToPart(
                    client = ksuApp.okhttpClient,
                    partFile = partFile,
                    maxBytes = MAX_APK_BYTES,
                    requestBuilder = { Request.Builder().url(url).build() },
                    onProgress = { downloaded, total ->
                        val now = SystemClock.elapsedRealtime()
                        if (now - lastReportAt >= 200L || downloaded == total) {
                            lastReportAt = now
                            val elapsed = (now - startedAt).coerceAtLeast(1L)
                            onProgress(downloaded, total, downloaded * 1000 / elapsed)
                        }
                    },
                    onNonSuccess = { code, _ ->
                        IOException(context.getString(R.string.ci_update_http_error, code))
                    },
                )
            }
        } catch (e: DownloadLimitExceededException) {
            throw IOException(context.getString(R.string.ci_update_archive_too_large))
        }
        val part = result.file
        if (expectedSha256 != null) {
            val actual = sha256Of(part)
            // 常量时间比较：哈希比对不需要防时序，但和仓库里其它校验保持一致。
            if (!MessageDigest.isEqual(actual.toByteArray(), expectedSha256.toByteArray())) {
                Log.w(TAG, "sha256 mismatch: expected=$expectedSha256 actual=$actual url=$url")
                part.delete()
                throw IOException(context.getString(R.string.ci_update_download_failed))
            }
        }
        if (destination.exists() && !destination.delete()) {
            throw IOException(context.getString(R.string.ci_update_download_failed))
        }
        if (!part.renameTo(destination)) {
            try {
                part.inputStream().use { input ->
                    destination.outputStream().use { output -> input.copyTo(output) }
                }
                part.delete()
            } catch (e: IOException) {
                destination.delete()
                throw e
            }
        }
        val bytes = destination.length()
        val elapsed = (SystemClock.elapsedRealtime() - startedAt).coerceAtLeast(1L)
        onProgress(bytes, bytes, bytes * 1000 / elapsed)
        return bytes
    }

    /**
     * 读当前可用的代理列表（失败按「没有代理」处理，只会退回直连，不会放行未校验的代理）。
     *
     * [ProxyRuntime.list.load] 是 suspend 的，而 [updateAndInstall] 是非 suspend 的旧接口；
     * 调用点 `HomeViewModel.installUpdate` 已经把它包在 `Dispatchers.IO` 上，所以这里的
     * `runBlocking` 只阻塞 IO 线程，不会卡主线程、也不会 ANR。
     * 将来若出现主线程调用方，应当把整条链路改成 suspend，而不是在主线程 runBlocking。
     */
    private fun proxyEntries(): List<ProxyEntry> = runBlocking {
        runCatching { ProxyRuntime.list.load() }.getOrDefault(emptyList())
    }

    /**
     * 把 GitHub API 的 `digest`（形如 `sha256:<64 位 hex>`）归一化成裸小写 hex。
     *
     * 返回 null 表示「没有可用的校验值」，调用方据此**禁止走代理**。
     * 长度/字符不合法也返回 null：发布端字段写错时宁可退回直连，也不要拿一个半截值去比对。
     */
    private fun expectedSha256Of(raw: String): String? {
        val trimmed = raw.trim()
        val hex = (if (trimmed.startsWith(SHA256_PREFIX, ignoreCase = true)) {
            trimmed.substring(SHA256_PREFIX.length)
        } else {
            trimmed
        }).trim().lowercase()
        return hex.takeIf { candidate ->
            candidate.length == SHA256_HEX_LENGTH &&
                candidate.all { it in '0'..'9' || it in 'a'..'f' }
        }
    }

    /**
     * 校验包名、目标版本号、ABI 与（release 构建的）签名。
     * @return true 表示目标版本比已安装版本新；false 表示已安装版本不低于目标版本。
     */
    private fun verifyApk(apk: File, abi: String, expectedVersionCode: Long): Boolean {
        val candidate = archivePackageInfo(apk)
            ?: throw InvalidApkException(context.getString(R.string.ci_update_invalid_apk))
        if (candidate.packageName != context.packageName ||
            candidate.longVersionCodeCompat() != expectedVersionCode) {
            throw InvalidApkException(context.getString(R.string.ci_update_invalid_apk))
        }
        val apkAbis = try {
            apkAbis(apk)
        } catch (e: Exception) {
            throw InvalidApkException(context.getString(R.string.ci_update_invalid_apk), e)
        }
        if (abi !in apkAbis) {
            throw InvalidApkException(context.getString(R.string.ci_update_invalid_apk))
        }
        val installed = try {
            context.packageManager.getPackageInfo(context.packageName, packageInfoFlags())
        } catch (e: Exception) {
            throw InvalidApkException(context.getString(R.string.ci_update_invalid_apk), e)
        }
        if (candidate.longVersionCodeCompat() <= installed.longVersionCodeCompat()) {
            return false
        }
        // debug 包经常用来接收 release APK（签名必然不同），靠核心破解覆盖安装；
        // release 构建仍校验签名，避免正式版用户失去同签名保护。
        if (!BuildConfig.DEBUG && !sameSignature(candidate, installed)) {
            throw InvalidApkException(context.getString(R.string.ci_update_signature_mismatch))
        }
        return true
    }

    private fun archivePackageInfo(apk: File): PackageInfo? =
        context.packageManager.getPackageArchiveInfo(apk.absolutePath, packageInfoFlags())

    private fun packageInfoFlags(): Int = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        PackageManager.GET_SIGNING_CERTIFICATES
    } else {
        @Suppress("DEPRECATION") PackageManager.GET_SIGNATURES
    }

    @Suppress("DEPRECATION")
    private fun sameSignature(candidate: PackageInfo, installed: PackageInfo): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signers = candidate.signingInfo?.apkContentsSigners ?: return false
            return signers.isNotEmpty() && signers.all { signer ->
                context.packageManager.hasSigningCertificate(
                    context.packageName,
                    signer.toByteArray(),
                    PackageManager.CERT_INPUT_RAW_X509,
                )
            }
        }
        val candidateSignatures = candidate.signatures ?: return false
        val installedSignatures = installed.signatures ?: return false
        return candidateSignatures.isNotEmpty() && candidateSignatures.all { signature ->
            installedSignatures.any { it == signature }
        }
    }

    private fun sha256Of(apk: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        apk.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun apkAbis(apk: File): Set<String> = ZipFile(apk).use { zip ->
        val entries = zip.entries()
        buildSet {
            while (entries.hasMoreElements()) {
                val parts = entries.nextElement().name.split('/')
                if (parts.size >= 3 && parts[0] == "lib" && parts[1] in SUPPORTED_ABIS) add(parts[1])
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun PackageInfo.longVersionCodeCompat(): Long =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) longVersionCode else versionCode.toLong()

    @SuppressLint("RequestInstallPackagesPolicy")
    private fun submitInstall(apk: File) {
        val installer = context.packageManager.packageInstaller
        abandonActiveInstallSession(installer)
        val sessionId = installer.createSession(
            PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(context.packageName)
                setSize(apk.length())
            }
        )
        activeInstallSessionId = sessionId
        var committed = false
        try {
            installer.openSession(sessionId).use { session ->
                apk.inputStream().use { input ->
                    session.openWrite("manager.apk", 0, apk.length()).use { output ->
                        input.copyTo(output)
                        session.fsync(output)
                    }
                }
                val callback = Intent(context, CiPackageInstallReceiver::class.java)
                    .setAction(CiPackageInstallReceiver.ACTION_INSTALL_RESULT)
                val mutable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    android.app.PendingIntent.FLAG_MUTABLE
                } else 0
                val pending = android.app.PendingIntent.getBroadcast(
                    context,
                    sessionId,
                    callback,
                    android.app.PendingIntent.FLAG_UPDATE_CURRENT or mutable,
                )
                session.commit(pending.intentSender)
                committed = true
            }
        } finally {
            if (!committed) {
                activeInstallSessionId = null
                try {
                    installer.abandonSession(sessionId)
                } catch (_: Exception) {
                }
            }
        }
    }

    /**
     * 判定一个地址能否作为自更新资产。
     *
     * 上游用 `startsWith("https://github.com/<owner>/<repo>/releases/download/")` 校验，但仓库
     * 改名（SukiSU-Ultra → TsukiSU）后 GitHub 返回的 browser_download_url 会换成新名，写死仓库名的
     * 前缀立刻失效，每次更新都被判成「地址无效」。这里改成：结构交给
     * [RegistryUrls.isAllowedReleaseDownloadUrl]（https + github.com + /releases/download/ + 分段合法），
     * 再按 owner 收敛到本 fork 的账号 —— 仓库再改名也不会失效。
     */
    private fun isAllowedReleaseAsset(url: String): Boolean = isAllowedSelfUpdateAsset(url)

    companion object {
        /** 竞速结果的软等待上限，与 Downloader 的 RANKING_SOFT_WAIT_MS 保持一致。 */
        private const val RANKING_SOFT_WAIT_MS = 2_000L

        private const val MAX_APK_BYTES = 512L * 1024 * 1024
        private const val PROGRESS_SAMPLE_INTERVAL_MS = 400L
        private val SUPPORTED_ABIS = setOf("arm64-v8a", "armeabi-v7a", "x86_64", "riscv64")

        private const val TAG = "CiManagerUpdater"

        @Volatile
        private var activeInstallSessionId: Int? = null

        internal fun clearActiveInstallSession() {
            activeInstallSessionId = null
        }

        private fun abandonActiveInstallSession(installer: PackageInstaller) {
            val previous = activeInstallSessionId ?: return
            activeInstallSessionId = null
            // 已经结束/提交过的 session 再 abandon 会抛异常，忽略即可。
            try {
                installer.abandonSession(previous)
            } catch (_: Exception) {
            }
        }

        /** 私有缓存里保留的待安装 APK，安装失败或转交系统安装器后可用于手动重试。 */
        internal fun pendingApkFile(context: Context, ensureDirectory: Boolean = true): File {
            val directory = File(context.cacheDir, "manager-update")
            if (ensureDirectory && !directory.isDirectory && !directory.mkdirs()) {
                throw IOException("Cannot create update cache directory")
            }
            return File(directory, "manager-update.apk")
        }

        internal fun deletePendingApk(context: Context) {
            try {
                pendingApkFile(context, ensureDirectory = false).delete()
            } catch (_: Exception) {
            }
        }

        /** 清理中断的下载临时文件与上次未完成安装留下的缓存 APK。 */
        internal fun cleanupStaleCache(context: Context) {
            deletePendingApk(context)
            try {
                context.cacheDir.listFiles { file ->
                    file.isFile && file.name.startsWith("manager-ci-") && file.name.endsWith(".apk")
                }?.forEach { it.delete() }
            } catch (_: Exception) {
            }
            // 更新包续传分片保留 7 天；只清过期残留，避免每次回首页/重启就把可续传进度删掉。
            runCatching {
                ResumableDownload.cleanupStale(
                    File(context.cacheDir, "manager-update"),
                    7L * 24 * 60 * 60 * 1000,
                )
            }
        }

        /** GitHub digest 的算法前缀（`sha256:<hex>`），归一化时剥掉。 */
        private const val SHA256_PREFIX = "sha256:"

        /** sha256 的十六进制长度。 */
        private const val SHA256_HEX_LENGTH = 64
    }
}

/** 允许作为自更新资产的 GitHub 账号：仓库改过名，所以只认 owner，不认仓库名。 */
private val SELF_UPDATE_ASSET_OWNERS = setOf("yufeng-liang")

/**
 * 判定一个地址能否作为自更新资产。
 *
 * 上游用 `startsWith("https://github.com/<owner>/<repo>/releases/download/")` 校验，但仓库改名
 * （SukiSU-Ultra → TsukiSU）后 GitHub 返回的 browser_download_url 会换成新名，写死仓库名的前缀
 * 立刻失效，每次更新都被判成「地址无效」。这里分两步：结构交给
 * [RegistryUrls.isAllowedReleaseDownloadUrl]（https + github.com + /releases/download/ + 分段合法），
 * 再按 owner 收敛到本 fork 的账号 —— 仓库再改名也不会失效。
 */
internal fun isAllowedSelfUpdateAsset(url: String): Boolean {
    if (!RegistryUrls.isAllowedReleaseDownloadUrl(url)) return false
    val path = runCatching { java.net.URI(url) }.getOrNull()?.rawPath ?: return false
    val owner = path.trimStart('/').substringBefore('/').lowercase()
    return owner in SELF_UPDATE_ASSET_OWNERS
}
