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
import com.sukisu.ultra.data.network.SegmentedChecksumException
import com.sukisu.ultra.data.network.SegmentedDownload
import com.sukisu.ultra.data.network.SegmentedDownloadRequest
import com.sukisu.ultra.data.proxy.GithubProxyRouter
import com.sukisu.ultra.data.proxy.ProxyEntry
import com.sukisu.ultra.data.proxy.ProxyMode
import com.sukisu.ultra.data.proxy.ProxyRuntime
import com.sukisu.ultra.data.proxy.ProxyUrl
import com.sukisu.ultra.data.registry.RegistryUrls
import com.sukisu.ultra.ksuApp
import com.sukisu.ultra.ui.util.matchPatchForBase
import com.sukisu.ultra.ui.util.module.LatestVersionInfo
import com.sukisu.ultra.ui.util.parseManagerUpdateManifest
import com.sukisu.ultra.ui.util.resolvePatchDownloadUrl
import com.sukisu.ultra.ui.util.getRootShell
import com.sukisu.ultra.ui.util.shellQuote
import com.sukisu.ultra.ui.util.withNewRootShell
import com.github.sisong.ApkPatch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Request
import android.os.SystemClock
import com.sukisu.ultra.BuildConfig
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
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

    /** 下载阶段结果：临时 APK 文件、归一化后的原始地址与目标 ABI。 */
    data class DownloadOutcome(
        val file: File,
        val originalUrl: String,
        val abi: String,
        val automaticSwitches: Int,
    )

    /** 命中清单并校验过地址的增量补丁信息。 */
    data class ResolvedPatch(
        /** 本机已安装 APK 的路径（`applicationInfo.sourceDir`），作为补丁的旧版基线。 */
        val baseApkPath: String,
        /** 基线 APK 对应的发布版本号（仅日志用途）。 */
        val baseVersionCode: Long,
        /** 补丁资产的原始 GitHub 下载地址（已剥掉代理前缀）。 */
        val patchUrl: String,
        val patchSha256: String,
        val patchSize: Long,
    )

    /** 把下载好的临时 APK 校验并挪到私有缓存待安装位置；[keepApk] 时另存一份到 Downloads。 */
    fun preparePendingApk(
        outcome: DownloadOutcome,
        update: LatestVersionInfo,
        keepApk: Boolean,
        onStage: (Stage) -> Unit = {},
        onApkReady: (apkPath: String) -> Unit = {},
    ): File {
        val abi = outcome.abi
        val pending = pendingApkFile(context)
        val apk = outcome.file
        try {
            // 新一轮下载开始前先丢弃旧的待安装缓存，避免把上一版的 APK 当成本次结果。
            pending.delete()
            onStage(Stage.VERIFYING)
            if (!verifyApk(apk, abi, update.versionCode)) {
                throw IOException(context.getString(R.string.ci_update_not_newer))
            }
            if (!apk.renameTo(pending)) {
                try {
                    apk.inputStream().use { input -> pending.outputStream().use { input.copyTo(it) } }
                    apk.delete()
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
                    saveToDownloads(pending, outcome.originalUrl)
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to keep a copy of the update APK in Downloads", e)
                }
            }
            return pending
        } catch (e: Throwable) {
            apk.delete()
            throw e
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

    /** 把传入地址还原成原始 GitHub 下载地址（剥掉上一跳可能套上的代理前缀）。 */
    fun normalizedOriginalUrl(update: LatestVersionInfo): String {
        val entries = proxyEntries()
        return ProxyUrl.unwrap(update.downloadUrl, entries) ?: update.downloadUrl
    }

    /**
     * 提前预热管理器自更新的线路排序（只做竞速、不发起下载任务）。
     *
     * 与 [downloadUpdate] 使用同一套前提：仅在自动选优模式、有合法 sha256 且原始地址是可加速
     * GitHub 下载地址时触发；已有新鲜排序缓存时 [ProxyRuntime.prober.warmRanking] 会直接返回。
     * 预热由后台协程完成并写回排序缓存，之后用户确认更新时即可直接按最优线路开跑。
     */
    suspend fun prewarmDownload(update: LatestVersionInfo) {
        if (ProxyRuntime.prefs.mode() != ProxyMode.AUTO) return
        if (expectedSha256Of(update.sha256) == null) return
        val entries = runCatching { ProxyRuntime.list.load() }.getOrDefault(emptyList())
        val originalUrl = ProxyUrl.unwrap(update.downloadUrl, entries) ?: update.downloadUrl
        if (!RegistryUrls.isAccelerableGithubUrl(originalUrl)) return
        ProxyRuntime.prober.warmRanking(originalUrl)
    }

    /**
     * 可暂停的下载段：按路由展开候选通道，交给分片多线程引擎下载到 [destination]。
     *
     * 安全底线（这条链路会把 APK 装进系统，不能容忍内容被中间人改写）：
     * - 代理是 TLS 终点，能看见也能改下载内容，所以**拿不到 sha256 时只许直连**，一个代理都不套；
     * - 有 sha256 才展开代理候选，引擎合并后比对 sha256，不匹配就丢弃分片换下一个；
     * - 用户选了「官方直连」时只走原始地址，不把请求打到第三方。
     */
    suspend fun downloadUpdate(
        update: LatestVersionInfo,
        destination: File,
        threads: Int,
        allowLowSpeedSwitch: Boolean,
        onProgress: (downloadedBytes: Long, totalBytes: Long, bytesPerSecond: Long) -> Unit,
        onChannel: (label: String, automaticSwitch: Boolean) -> Unit,
        checkActive: suspend () -> Unit,
    ): DownloadOutcome {
        // 传进来的地址可能已经被上一跳套了代理前缀，前缀校验必须针对还原后的原始 GitHub 地址。
        val entries = proxyEntriesSuspending()
        val originalUrl = ProxyUrl.unwrap(update.downloadUrl, entries) ?: update.downloadUrl
        if (!isAllowedReleaseAsset(originalUrl)) {
            throw IOException(context.getString(R.string.ci_update_request_failed))
        }
        val abi = supportedAbi()
        val expectedSha256 = expectedSha256Of(update.sha256)
        val candidates = candidatesFor(originalUrl, expectedSha256 != null, entries)
        var lastSpeed = 0L
        val request = SegmentedDownloadRequest(
            taskKey = updateTaskKey(originalUrl, update.versionCode, update.sha256),
            cacheDir = managerUpdateCacheDir(context),
            candidates = candidates,
            destination = destination,
            expectedSha256 = expectedSha256,
            maxBytes = MAX_APK_BYTES,
            threads = threads.coerceAtLeast(1),
            allowLowSpeedSwitch = allowLowSpeedSwitch,
            maxAutoSwitches = if (allowLowSpeedSwitch) SegmentedDownloadRequest.DEFAULT_MAX_AUTO_SWITCHES else 0,
            onProgress = { downloaded, total, speed ->
                lastSpeed = speed
                onProgress(downloaded, total, speed)
            },
            onChannel = { url, automatic ->
                val label = ProxyUrl.entryOf(url, entries)?.name
                    ?: context.getString(R.string.update_channel_direct)
                onChannel(label, automatic)
            },
        )
        val result = try {
            SegmentedDownload.download(
                request = request,
                clientFor = { ksuApp.okhttpClient },
                checkActive = checkActive,
            )
        } catch (e: DownloadLimitExceededException) {
            throw IOException(context.getString(R.string.ci_update_archive_too_large), e)
        } catch (e: SegmentedChecksumException) {
            throw IOException(context.getString(R.string.ci_update_download_failed), e)
        }
        if (expectedSha256 != null) {
            ProxyUrl.entryOf(result.finalUrl, entries)?.let { entry ->
                ProxyRuntime.prefs.recordSuccess(entry, lastSpeed)
            }
        }
        return DownloadOutcome(result.file, originalUrl, abi, result.automaticSwitches)
    }

    /**
     * 按更新清单与「已安装 APK 的 sha256」尝试解析增量补丁。
     *
     * 任何环节不满足都返回 null（调用方回退完整 APK 下载）：没有清单、清单拉取/解析失败、
     * 目标哈希与更新 APK 不一致、本机安装包不在任何一条基线上。只读网络与本地文件，不改状态。
     */
    suspend fun resolveIncrementalPatch(update: LatestVersionInfo): ResolvedPatch? {
        val targetSha = expectedSha256Of(update.sha256) ?: return null
        val manifestUrl = update.patchManifestUrl.trim()
        if (manifestUrl.isBlank()) return null
        val baseApk = installedBaseApk()
        val baseSha = installedBaseSha256() ?: return null
        val body = fetchManifestText(manifestUrl) ?: return null
        val manifest = parseManagerUpdateManifest(body) ?: return null
        val entry = matchPatchForBase(manifest, targetSha, baseSha) ?: return null
        val entries = proxyEntriesSuspending()
        val originalManifestUrl = ProxyUrl.unwrap(manifestUrl, entries) ?: manifestUrl
        val patchUrl = resolvePatchDownloadUrl(originalManifestUrl, entry.patchAsset) ?: return null
        if (!isAllowedReleaseAsset(patchUrl)) return null
        if (entry.patchSize > PATCH_MAX_BYTES) return null
        Log.i(
            TAG,
            "Incremental patch available: base=${entry.baseVersionCode} " +
                "patchSize=${entry.patchSize} url=$patchUrl",
        )
        return ResolvedPatch(
            baseApkPath = baseApk.absolutePath,
            baseVersionCode = entry.baseVersionCode,
            patchUrl = patchUrl,
            patchSha256 = entry.patchSha256,
            patchSize = entry.patchSize,
        )
    }

    /**
     * 复用更新检查阶段预解析好的增量补丁信息，避免用户点更新时重新拉清单、重算基线 APK 哈希。
     *
     * 仍会复核当前传入更新目标的 sha256、补丁地址/哈希格式、基线路径仍等于当前安装包，以及补丁大小上限；
     * 任何一项不满足都返回 null，由调用方回退正常解析或整包下载。
     */
    fun resolvedPatchFromInfo(update: LatestVersionInfo): ResolvedPatch? {
        val cached = update.incrementalPatch ?: return null
        expectedSha256Of(update.sha256) ?: return null
        val patchUrl = cached.patchUrl.trim()
        if (!isAllowedReleaseAsset(patchUrl)) return null
        val patchSha = expectedSha256Of(cached.patchSha256) ?: return null
        val installed = installedBaseApk()
        if (File(cached.baseApkPath).absolutePath != installed.absolutePath) return null
        if (cached.patchSizeBytes <= 0L || cached.patchSizeBytes > PATCH_MAX_BYTES) return null
        return ResolvedPatch(
            baseApkPath = cached.baseApkPath,
            baseVersionCode = cached.baseVersionCode,
            patchUrl = patchUrl,
            patchSha256 = patchSha,
            patchSize = cached.patchSizeBytes,
        )
    }

    /** 下载增量补丁（可断点续传/自动换线，校验补丁自身的 sha256）。 */
    suspend fun downloadPatch(
        update: LatestVersionInfo,
        patch: ResolvedPatch,
        destination: File,
        threads: Int,
        allowLowSpeedSwitch: Boolean,
        onProgress: (downloadedBytes: Long, totalBytes: Long, bytesPerSecond: Long) -> Unit,
        onChannel: (label: String, automaticSwitch: Boolean) -> Unit,
        checkActive: suspend () -> Unit,
    ): DownloadOutcome {
        val originalUrl = patch.patchUrl
        if (!isAllowedReleaseAsset(originalUrl)) {
            throw IOException(context.getString(R.string.ci_update_request_failed))
        }
        val expectedSha256 = expectedSha256Of(patch.patchSha256)
            ?: throw IOException(context.getString(R.string.ci_update_invalid_apk))
        val entries = proxyEntriesSuspending()
        val candidates = candidatesFor(originalUrl, true, entries)
        var lastSpeed = 0L
        val request = SegmentedDownloadRequest(
            taskKey = updateTaskKey(originalUrl, update.versionCode, patch.patchSha256),
            cacheDir = managerUpdateCacheDir(context),
            candidates = candidates,
            destination = destination,
            expectedSha256 = expectedSha256,
            maxBytes = PATCH_MAX_BYTES,
            threads = threads.coerceAtLeast(1),
            allowLowSpeedSwitch = allowLowSpeedSwitch,
            maxAutoSwitches = if (allowLowSpeedSwitch) SegmentedDownloadRequest.DEFAULT_MAX_AUTO_SWITCHES else 0,
            onProgress = { downloaded, total, speed ->
                lastSpeed = speed
                onProgress(downloaded, total, speed)
            },
            onChannel = { url, automatic ->
                val label = ProxyUrl.entryOf(url, entries)?.name
                    ?: context.getString(R.string.update_channel_direct)
                onChannel(label, automatic)
            },
        )
        val result = try {
            SegmentedDownload.download(
                request = request,
                clientFor = { ksuApp.okhttpClient },
                checkActive = checkActive,
            )
        } catch (e: DownloadLimitExceededException) {
            throw IOException(context.getString(R.string.ci_update_archive_too_large), e)
        } catch (e: SegmentedChecksumException) {
            throw IOException(context.getString(R.string.ci_update_download_failed), e)
        }
        ProxyUrl.entryOf(result.finalUrl, entries)?.let { entry ->
            ProxyRuntime.prefs.recordSuccess(entry, lastSpeed)
        }
        // originalUrl 保持为目标 APK 的 GitHub 地址：另存到 Downloads 时按它取文件名。
        val apkUrl = normalizedOriginalUrl(update)
        return DownloadOutcome(result.file, apkUrl, supportedAbi(), result.automaticSwitches)
    }

    /**
     * 用本机已安装的 APK + 补丁还原出目标版本的完整 APK，并核对目标 APK 的 sha256。
     *
     * 还原出来的 APK 必须与发布资产逐字节一致（sha256 相等），才交给后续的
     * 包名/版本/签名校验与安装流程；任何不一致都抛异常，由上层回退完整下载。
     */
    fun applyIncrementalPatch(
        update: LatestVersionInfo,
        patch: ResolvedPatch,
        patchFile: File,
        outApk: File,
        threadNum: Int,
    ): File {
        val baseApk = File(patch.baseApkPath)
        if (!baseApk.isFile) throw IOException("Installed APK not found for patch")
        if (!patchFile.isFile || patchFile.length() <= 0L) throw IOException("Patch file missing")
        outApk.delete()
        val tempFile = File(managerUpdateCacheDir(context), "apkpatch-temp.bin")
        tempFile.parentFile?.let { dir -> if (!dir.isDirectory) dir.mkdirs() }
        tempFile.delete()
        val result = try {
            System.loadLibrary("apkpatch")
            ApkPatch.patch(
                baseApk.absolutePath,
                patchFile.absolutePath,
                outApk.absolutePath,
                PATCH_UNCOMPRESS_MEMORY,
                tempFile.absolutePath,
                threadNum.coerceIn(1, 3),
            )
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to invoke apkpatch native library", t)
            -1
        } finally {
            tempFile.delete()
        }
        if (result != 0) {
            outApk.delete()
            throw IOException("APK patch failed (code $result)")
        }
        val expected = expectedSha256Of(update.sha256)
            ?: throw IOException(context.getString(R.string.ci_update_invalid_apk))
        val actual = sha256Of(outApk)
        if (!MessageDigest.isEqual(actual.toByteArray(), expected.toByteArray())) {
            outApk.delete()
            throw IOException(context.getString(R.string.ci_update_invalid_apk))
        }
        return outApk
    }

    /** 把补丁还原出来的临时 APK 包装成与完整下载相同的 [DownloadOutcome]。 */
    fun patchedOutcome(file: File, originalUrl: String, automaticSwitches: Int): DownloadOutcome =
        DownloadOutcome(file, originalUrl, supportedAbi(), automaticSwitches)

    /** 展开一次下载/清单请求的候选地址：没有可信 sha256 或用户选官方直连时只走直连。 */
    private suspend fun candidatesFor(
        originalUrl: String,
        trusted: Boolean,
        entries: List<ProxyEntry>,
    ): List<String> {
        val mode = ProxyRuntime.prefs.mode()
        if (!trusted || mode == ProxyMode.OFFICIAL) return listOf(originalUrl)
        ProxyRuntime.prober.warmRanking(originalUrl)
        val ranking = withTimeoutOrNull(RANKING_SOFT_WAIT_MS) {
            runCatching { ProxyRuntime.prober.ranking(originalUrl) }.getOrDefault(emptyList())
        } ?: emptyList()
        return GithubProxyRouter.candidates(
            originalUrl = originalUrl,
            mode = mode,
            entries = entries,
            pinnedId = ProxyRuntime.prefs.pinnedId(),
            lastGoodId = ProxyRuntime.prefs.lastGoodId(),
            ranking = ranking,
        )
    }

    /** 拉取 `manager-update-manifest.json` 文本（很小，直连失败按代理排序依次尝试）。 */
    private suspend fun fetchManifestText(manifestUrl: String): String? {
        val entries = proxyEntriesSuspending()
        val originalUrl = ProxyUrl.unwrap(manifestUrl, entries) ?: manifestUrl
        if (!isAllowedReleaseAsset(originalUrl)) return null
        val candidates = candidatesFor(originalUrl, trusted = true, entries = entries)
        val client = ksuApp.okhttpClient
        for (candidate in candidates) {
            val text = try {
                val call = client.newCall(Request.Builder().url(candidate).build())
                call.timeout().timeout(MANIFEST_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                call.execute().use { response ->
                    if (!response.isSuccessful) return@use null
                    val body = response.body
                    if (body.contentLength() > MANIFEST_MAX_BYTES) return@use null
                    val limit = MANIFEST_MAX_BYTES.toInt()
                    val out = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(8 * 1024)
                    run {
                        body.byteStream().use { input ->
                            while (true) {
                                val count = input.read(buffer)
                                if (count < 0) break
                                if (out.size() + count > limit) return@run null
                                out.write(buffer, 0, count)
                            }
                        }
                        out.toString("UTF-8")
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Patch manifest fetch failed via candidate", e)
                null
            }
            if (text != null) return text
        }
        return null
    }

    private fun installedBaseApk(): File = File(context.applicationInfo.sourceDir)

    /** 已安装 APK 的 sha256（按路径/大小/修改时间缓存，避免每次更新/恢复都重读 20MB）。 */
    private fun installedBaseSha256(): String? {
        val apk = installedBaseApk()
        if (!apk.isFile) return null
        val stamp = "${apk.absolutePath}|${apk.length()}|${apk.lastModified()}"
        cachedBaseSha?.let { cached -> if (cached.first == stamp) return cached.second }
        val sha = runCatching { sha256Of(apk) }.getOrNull() ?: return null
        cachedBaseSha = stamp to sha
        return sha
    }

    private suspend fun proxyEntriesSuspending(): List<ProxyEntry> =
        runCatching { ProxyRuntime.list.load() }.getOrDefault(emptyList())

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
        /** 增量补丁大小上限（防止清单里的异常大小把缓存撑爆；正常补丁约 5 MB）。 */
        private const val PATCH_MAX_BYTES = 64L * 1024 * 1024
        /** 清单 JSON 很小（约 1 KB），给足余量但不允许被灌大文件。 */
        private const val MANIFEST_MAX_BYTES = 512L * 1024
        private const val MANIFEST_TIMEOUT_MS = 8_000L
        /** 打补丁时允许在内存里解压的单个条目上限，超出部分落到临时文件。 */
        private const val PATCH_UNCOMPRESS_MEMORY = 8L * 1024 * 1024
        private const val PROGRESS_SAMPLE_INTERVAL_MS = 400L
        private val SUPPORTED_ABIS = setOf("arm64-v8a", "armeabi-v7a", "x86_64", "riscv64")

        @Volatile
        private var cachedBaseSha: Pair<String, String>? = null

        /** 管理器更新包的续传/分片根目录。 */
        internal fun managerUpdateCacheDir(context: Context): File =
            File(context.cacheDir, "manager-update")

        /** 一次更新任务的断点续传 key：版本或哈希变了就是新任务，不会把旧分片拼进来。 */
        internal fun updateTaskKey(originalUrl: String, versionCode: Long, sha256: String): String =
            "manager-update|$originalUrl|$versionCode|$sha256"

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
                    file.isFile && file.name.startsWith("manager-ci-") &&
                        (file.name.endsWith(".apk") || file.name.endsWith(".apkpatch"))
                }?.forEach { it.delete() }
            } catch (_: Exception) {
            }
            runCatching {
                File(managerUpdateCacheDir(context), "apkpatch-temp.bin").delete()
            }
            // 更新包续传分片保留 7 天；只清过期残留，避免每次回首页/重启就把可续传进度删掉。
            runCatching {
                SegmentedDownload.cleanupStale(
                    managerUpdateCacheDir(context),
                    7L * 24 * 60 * 60 * 1000,
                )
            }
            runCatching {
                ResumableDownload.cleanupStale(
                    managerUpdateCacheDir(context),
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
