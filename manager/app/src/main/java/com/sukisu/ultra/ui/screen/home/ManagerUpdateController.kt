package com.sukisu.ultra.ui.screen.home

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import com.sukisu.ultra.R
import com.sukisu.ultra.data.network.SegmentedDownload
import com.sukisu.ultra.data.proxy.ProxyMode
import com.sukisu.ultra.data.proxy.ProxyRuntime
import com.sukisu.ultra.data.repository.CiManagerUpdater
import com.sukisu.ultra.ksuApp
import com.sukisu.ultra.ui.util.module.LatestVersionInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 管理器自更新的唯一状态源：下载（可暂停/继续/删除）、校验、安装、运行包重试和系统安装器
 * 结果回调都集中在这里，首页卡片、通知栏前台服务和广播接收器共用同一份 [progress]。
 */
object ManagerUpdateController {
    private const val TAG = "ManagerUpdateController"
    private const val PREFS_NAME = "manager_update_state"
    private const val KEY_VERSION = "version"
    private const val KEY_URL = "url"
    private const val KEY_SHA = "sha"
    /** 当前实际在传的文件地址/校验值：可能是完整 APK，也可能是增量补丁（[KEY_URL]/[KEY_SHA] 始终是目标 APK）。 */
    private const val KEY_TRANSFER_URL = "transfer_url"
    private const val KEY_TRANSFER_SHA = "transfer_sha"
    private const val KEY_CHANGELOG = "changelog"
    private const val KEY_KEEP_APK = "keep_apk"
    private const val KEY_DOWNLOADED = "downloaded"
    private const val KEY_TOTAL = "total"
    private const val KEY_CHANNEL = "channel"
    private const val KEY_SWITCHES = "switches"
    private const val KEY_STAGE = "stage"
    private const val KEY_ERROR = "error"
    private const val KEY_APK_PATH = "apk_path"
    private const val KEY_PATCH_MANIFEST = "patch_manifest_url"
    private const val KEY_IS_INCREMENTAL = "is_incremental"
    private const val KEY_PATCH_URL = "patch_url"
    private const val KEY_PATCH_SHA = "patch_sha"
    private const val KEY_PATCH_BASE_PATH = "patch_base_path"
    private const val KEY_PATCH_BASE_VERSION = "patch_base_version"
    private const val KEY_PATCH_SIZE = "patch_size"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _progress = MutableStateFlow<UpdateProgress?>(null)
    val progress: StateFlow<UpdateProgress?> = _progress.asStateFlow()

    private var attempt = 0
    private var job: Job? = null
    private var activeInfo: LatestVersionInfo? = null
    private var activeKeepApk: Boolean = true
    private var activeOriginalUrl: String = ""
    @Volatile
    private var activeTransferUrl: String = ""
    @Volatile
    private var activeTransferSha: String = ""
    /** 当前下载是否为增量补丁；完整包下载/补丁失败回退时复位。 */
    @Volatile
    private var activeIncremental: Boolean = false
    /** 已解析出的补丁信息：暂停/重启恢复后直接复用，避免重新请求补丁清单。 */
    @Volatile
    private var activePatch: CiManagerUpdater.ResolvedPatch? = null

    private val prefs get() = ksuApp.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun startUpdate(info: LatestVersionInfo, keepApk: Boolean) {
        if (info.versionCode <= 0L || info.downloadUrl.isBlank()) return
        val current = _progress.value
        // 下载/校验/安装中、等待系统确认或已完成时不允许重复触发；失败态可以重新下载。
        if (current?.isBlocking == true) return
        if (info.sha256.isBlank()) {
            Log.w(TAG, "Self-update asset has no sha256 digest; only direct HTTPS download will be used")
        }
        activeInfo = info
        activeKeepApk = keepApk
        activeOriginalUrl = info.downloadUrl
        activeTransferUrl = info.downloadUrl
        activeTransferSha = info.sha256
        activeIncremental = false
        activePatch = null
        clearPersisted()
        val id = ++attempt
        job?.cancel()
        _progress.value = UpdateProgress(
            isCi = false,
            stage = UpdateStage.DOWNLOADING,
            targetVersionCode = info.versionCode,
            expectedSha256 = info.sha256,
            targetChangelog = info.changelog,
            channelLabel = "",
            autoSwitched = 0,
        )
        ManagerUpdateService.start(ksuApp)
        launchDownload(id, info, keepApk)
    }

    /**
     * 用户停留在更新日志弹窗期间，提前预热自更新下载的线路排序。
     *
     * 仅作为后台优化：不改变当前进度状态、不阻塞点击、失败静默；真正的下载仍由 [startUpdate] 启动。
     */
    fun prewarmUpdate(info: LatestVersionInfo) {
        if (info.versionCode <= 0L || info.downloadUrl.isBlank()) return
        if (_progress.value?.isBlocking == true) return
        scope.launch(Dispatchers.IO) {
            runCatching { CiManagerUpdater(ksuApp).prewarmDownload(info) }
                .onFailure { Log.w(TAG, "Prewarm update ranking failed", it) }
        }
    }

    /** 暂停下载：取消当前连接但保留分片文件与进度，卡片切换到「已暂停」。 */
    fun pause() {
        val current = _progress.value ?: return
        if (!current.canPause) return
        attempt++
        job?.cancel()
        job = null
        val paused = current.copy(stage = UpdateStage.PAUSED, bytesPerSecond = 0L)
        _progress.value = paused
        persistState(paused)
    }

    /** 从暂停态继续：引擎会按 meta 里的分片清单接着已有字节下。 */
    fun resume() {
        val current = _progress.value ?: return
        if (!current.canResume) return
        val info = activeInfo ?: restoreInfoFromPrefs() ?: return
        val keepApk = activeKeepApk
        clearPersisted()
        val id = ++attempt
        job?.cancel()
        _progress.value = current.copy(stage = UpdateStage.DOWNLOADING, bytesPerSecond = 0L, error = null)
        ManagerUpdateService.start(ksuApp)
        launchDownload(id, info, keepApk)
    }

    /** 删除下载任务：取消协程、清掉分片与待安装包、收起卡片。 */
    fun delete() {
        attempt++
        job?.cancel()
        job = null
        val info = activeInfo
        val url = activeOriginalUrl.ifBlank { info?.downloadUrl.orEmpty() }
        val version = _progress.value?.targetVersionCode ?: info?.versionCode ?: 0L
        val sha = _progress.value?.expectedSha256 ?: info?.sha256.orEmpty()
        val transferUrl = activeTransferUrl
        val transferSha = activeTransferSha
        _progress.value = null
        activeInfo = null
        activeTransferUrl = ""
        activeTransferSha = ""
        activeIncremental = false
        activePatch = null
        clearPersisted()
        CiManagerUpdater.deletePendingApk(ksuApp)
        if (url.isNotBlank()) clearDownloadTask(url, version, sha)
        if (transferUrl.isNotBlank() && (transferUrl != url || transferSha != sha)) {
            clearDownloadTask(transferUrl, version, transferSha)
        }
        cleanupTempApks()
    }

    /** 不重新下载，用缓存里已校验过的 APK 重试安装；失败时仍保留缓存供再次尝试。 */
    fun retryInstall() {
        val current = _progress.value ?: return
        if (!current.canInstallManually || current.isRunning) return
        val apkPath = current.apkPath?.takeIf { it.isNotBlank() } ?: return
        if (!isUsableApk(apkPath)) {
            attempt++
            job?.cancel()
            _progress.value = current.copy(
                stage = UpdateStage.FAILED,
                bytesPerSecond = 0L,
                error = ksuApp.getString(R.string.ci_update_invalid_apk),
                apkPath = null,
            )
            _progress.value?.let { persistState(it) }
            CiManagerUpdater.deletePendingApk(ksuApp)
            Toast.makeText(ksuApp, R.string.ci_update_invalid_apk, Toast.LENGTH_LONG).show()
            return
        }
        val id = ++attempt
        job?.cancel()
        val targetVersionCode = current.targetVersionCode
        val expectedSha256 = current.expectedSha256
        _progress.update { progress ->
            progress?.copy(
                stage = UpdateStage.INSTALLING,
                bytesPerSecond = 0L,
                error = null,
            ) ?: progress
        }
        job = scope.launch {
            try {
                val outcome = withContext(Dispatchers.IO) {
                    CiManagerUpdater(ksuApp).installDownloaded(
                        apkPath = apkPath,
                        expectedVersionCode = targetVersionCode,
                        expectedSha256 = expectedSha256,
                        onStage = { stage -> updateFor(id) { it.copy(stage = stage.toUiStage()) } },
                    )
                }
                handleOutcome(id, outcome)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFailure(id, e)
            }
        }
    }

    /** 用户主动关闭进度条/失败横幅，同时清理私有缓存里的待安装包与下载分片。 */
    fun dismiss() {
        val progress = _progress.value
        val info = activeInfo
        val url = activeOriginalUrl.ifBlank { info?.downloadUrl.orEmpty() }
        val version = progress?.targetVersionCode ?: info?.versionCode ?: 0L
        val sha = progress?.expectedSha256 ?: info?.sha256.orEmpty()
        val transferUrl = activeTransferUrl
        val transferSha = activeTransferSha
        attempt++
        job?.cancel()
        job = null
        _progress.value = null
        activeInfo = null
        activeTransferUrl = ""
        activeTransferSha = ""
        activeIncremental = false
        activePatch = null
        clearPersisted()
        CiManagerUpdater.deletePendingApk(ksuApp)
        if (url.isNotBlank()) clearDownloadTask(url, version, sha)
        if (transferUrl.isNotBlank() && (transferUrl != url || transferSha != sha)) {
            clearDownloadTask(transferUrl, version, transferSha)
        }
        cleanupTempApks()
    }

    /** 系统安装器确认成功（通常进程很快会被系统杀掉，这里只做状态收尾）。 */
    fun onSystemInstallSuccess() {
        attempt++
        job?.cancel()
        _progress.value = null
        activeInfo = null
        activeIncremental = false
        activePatch = null
        clearPersisted()
        CiManagerUpdater.deletePendingApk(ksuApp)
        cleanupTempApks()
    }

    /** 系统安装器返回取消或失败：把「等待确认」转换成可手动重试的失败态，并恢复更新提示。 */
    fun onSystemInstallFailed(message: String? = null) {
        val current = _progress.value ?: return
        if (current.isRunning) return
        val usableApk = current.apkPath?.takeIf { isUsableApk(it) }
        val failed = current.copy(
            stage = UpdateStage.FAILED,
            bytesPerSecond = 0L,
            error = message?.takeIf { it.isNotBlank() }
                ?: ksuApp.getString(R.string.ci_update_install_failed),
            apkPath = usableApk,
        )
        _progress.value = failed
        persistState(failed)
    }

    /** 回到前台：系统安装器已经关闭，若还停在等待态则转成可重试失败态；顺手校验缓存包还在。 */
    fun onAppResumed() {
        val current = _progress.value ?: return
        if (current.isRunning || current.stage == UpdateStage.PAUSED) return
        if (current.stage == UpdateStage.AWAITING_USER) {
            val usableApk = current.apkPath?.takeIf { isUsableApk(it) }
            val failed = current.copy(
                stage = UpdateStage.FAILED,
                bytesPerSecond = 0L,
                error = ksuApp.getString(R.string.ci_update_install_failed),
                apkPath = usableApk,
            )
            _progress.value = failed
            persistState(failed)
        } else if (!current.apkPath.isNullOrBlank() && !isUsableApk(current.apkPath)) {
            val updated = current.copy(
                apkPath = null,
                error = current.error ?: ksuApp.getString(R.string.ci_update_invalid_apk),
            )
            _progress.value = updated
            persistState(updated)
        }
    }

    /**
     * 进程重启或空闲启动时：若上次处于暂停态且分片还在，恢复出「已暂停」卡片；
     * 否则清理中断的 root 安装/下载留下的缓存文件。
     */
    fun cleanupStaleCacheIfIdle() {
        if (_progress.value != null) return
        scope.launch {
            val restored = withContext(Dispatchers.IO) { restorePersistedState() }
            if (!restored && _progress.value == null) {
                withContext(Dispatchers.IO) { CiManagerUpdater.cleanupStaleCache(ksuApp) }
            }
        }
    }

    /**
     * 通知栏动作在进程重启后由 Service 直接触发时，先把持久化的暂停/待安装状态恢复进内存，
     * 否则 resume/delete/retryInstall/dismiss 都会因为 `_progress == null` 直接返回。
     */
    suspend fun restoreStateIfNeeded(): Boolean {
        if (_progress.value != null) return true
        return withContext(Dispatchers.IO) { restorePersistedState() } || _progress.value != null
    }

    private fun launchDownload(id: Int, info: LatestVersionInfo, keepApk: Boolean) {
        job = scope.launch {
            val updater = CiManagerUpdater(ksuApp)
            val temp = File(ksuApp.cacheDir, "manager-ci-${System.currentTimeMillis()}-$id.apk")
            val patchTemp = File(ksuApp.cacheDir, "manager-ci-${System.currentTimeMillis()}-$id.apkpatch")
            try {
                val outcome = withContext(Dispatchers.IO) {
                    val originalUrl = updater.normalizedOriginalUrl(info)
                    activeOriginalUrl = originalUrl
                    val prefs = ProxyRuntime.prefs
                    val threads = if (prefs.segmentedDownloadEnabled()) prefs.segmentThreads() else 1
                    val allowLowSpeedSwitch = ProxyRuntime.prefs.mode() == ProxyMode.AUTO &&
                        prefs.lowSpeedAutoSwitchEnabled()
                    val onProgress: (Long, Long, Long) -> Unit = { downloaded, total, speed ->
                        updateFor(id) {
                            it.copy(
                                stage = UpdateStage.DOWNLOADING,
                                downloadedBytes = downloaded,
                                totalBytes = total,
                                bytesPerSecond = speed,
                            )
                        }
                    }
                    val onChannel: (String, Boolean) -> Unit = { label, automaticSwitch ->
                        updateFor(id) {
                            it.copy(
                                channelLabel = label,
                                autoSwitched = if (automaticSwitch) it.autoSwitched + 1 else it.autoSwitched,
                            )
                        }
                    }

                    // 第一步：若更新清单里有以「本机已安装 APK」为基线的补丁，先尝试增量更新。
                    // 暂停恢复时优先复用上次已解析的补丁，避免再拉一次清单；清单不可达也能续传补丁。
                    // 解析失败/没命中/下载或打补丁失败都静默回退完整 APK 下载，不影响正常升级。
                    val cachedPatch = activePatch?.takeIf {
                        it.patchUrl == activeTransferUrl && it.patchSha256 == activeTransferSha
                    }
                    // 更新检查阶段已确认本机基线命中补丁时直接复用，省去再次拉清单与重算 APK 哈希。
                    val prefetchedPatch = runCatching { updater.resolvedPatchFromInfo(info) }.getOrNull()
                    val patched: CiManagerUpdater.DownloadOutcome? = if (
                        (info.patchManifestUrl.isNotBlank() || cachedPatch != null || prefetchedPatch != null) &&
                        info.sha256.isNotBlank()
                    ) {
                        val resolved = cachedPatch ?: prefetchedPatch ?: try {
                            updater.resolveIncrementalPatch(info)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Log.w(TAG, "Resolve incremental patch failed", e)
                            null
                        }
                        if (resolved != null) {
                            try {
                                activePatch = resolved
                                activeIncremental = true
                                activeTransferUrl = resolved.patchUrl
                                activeTransferSha = resolved.patchSha256
                                updateFor(id) {
                                    it.copy(
                                        stage = UpdateStage.DOWNLOADING,
                                        bytesPerSecond = 0L,
                                        isIncremental = true,
                                    )
                                }
                                val patchResult = updater.downloadPatch(
                                    update = info,
                                    patch = resolved,
                                    destination = patchTemp,
                                    threads = threads,
                                    allowLowSpeedSwitch = allowLowSpeedSwitch,
                                    onProgress = onProgress,
                                    onChannel = onChannel,
                                    checkActive = {},
                                )
                                updateFor(id) { it.copy(stage = UpdateStage.VERIFYING, bytesPerSecond = 0L) }
                                updater.applyIncrementalPatch(
                                    update = info,
                                    patch = resolved,
                                    patchFile = patchTemp,
                                    outApk = temp,
                                    threadNum = threads.coerceAtMost(2),
                                )
                                updater.patchedOutcome(temp, originalUrl, patchResult.automaticSwitches)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                Log.w(TAG, "Incremental patch failed, falling back to full APK download", e)
                                temp.delete()
                                patchTemp.delete()
                                try {
                                    SegmentedDownload.clearTask(
                                        CiManagerUpdater.managerUpdateCacheDir(ksuApp),
                                        CiManagerUpdater.updateTaskKey(
                                            resolved.patchUrl,
                                            info.versionCode,
                                            resolved.patchSha256,
                                        ),
                                    )
                                } catch (_: Exception) {
                                }
                                activePatch = null
                                activeIncremental = false
                                activeTransferUrl = originalUrl
                                activeTransferSha = info.sha256
                                updateFor(id) {
                                    it.copy(
                                        stage = UpdateStage.DOWNLOADING,
                                        isIncremental = false,
                                        downloadedBytes = 0L,
                                        totalBytes = 0L,
                                        bytesPerSecond = 0L,
                                        error = null,
                                        channelLabel = "",
                                        autoSwitched = 0,
                                    )
                                }
                                null
                            }
                        } else null
                    } else null

                    patched ?: run {
                        activePatch = null
                        activeIncremental = false
                        activeTransferUrl = originalUrl
                        activeTransferSha = info.sha256
                        updateFor(id) { it.copy(isIncremental = false) }
                        updater.downloadUpdate(
                            update = info,
                            destination = temp,
                            threads = threads,
                            allowLowSpeedSwitch = allowLowSpeedSwitch,
                            onProgress = onProgress,
                            onChannel = onChannel,
                            checkActive = {},
                        )
                    }
                }
                if (id != attempt) return@launch
                updateFor(id) { it.copy(stage = UpdateStage.VERIFYING, bytesPerSecond = 0L) }
                val pending = withContext(Dispatchers.IO) {
                    updater.preparePendingApk(
                        outcome = outcome,
                        update = info,
                        keepApk = keepApk,
                        onStage = { stage -> updateFor(id) { it.copy(stage = stage.toUiStage()) } },
                        onApkReady = { apkPath -> updateFor(id) { it.copy(apkPath = apkPath) } },
                    )
                }
                updateFor(id) { it.copy(stage = UpdateStage.INSTALLING, bytesPerSecond = 0L) }
                val installOutcome = withContext(Dispatchers.IO) {
                    updater.installDownloaded(
                        apkPath = pending.absolutePath,
                        expectedVersionCode = info.versionCode,
                        expectedSha256 = info.sha256,
                        onStage = { stage -> updateFor(id) { it.copy(stage = stage.toUiStage()) } },
                    )
                }
                handleOutcome(id, installOutcome)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFailure(id, e)
            } finally {
                temp.delete()
                patchTemp.delete()
            }
        }
    }

    private fun handleOutcome(id: Int, outcome: CiManagerUpdater.InstallOutcome) {
        when (outcome) {
            CiManagerUpdater.InstallOutcome.INSTALLED -> {
                updateFor(id) {
                    it.copy(
                        stage = UpdateStage.COMPLETED,
                        bytesPerSecond = 0L,
                        error = null,
                        apkPath = null,
                    )
                }
                clearPersisted()
                Toast.makeText(ksuApp, R.string.ci_update_install_success, Toast.LENGTH_LONG).show()
            }

            CiManagerUpdater.InstallOutcome.ALREADY_INSTALLED -> {
                attempt++
                _progress.value = null
                activeInfo = null
                activeIncremental = false
                activePatch = null
                clearPersisted()
                CiManagerUpdater.deletePendingApk(ksuApp)
                Toast.makeText(ksuApp, R.string.ci_update_install_success, Toast.LENGTH_LONG).show()
            }

            CiManagerUpdater.InstallOutcome.SUBMITTED -> {
                updateFor(id) {
                    it.copy(
                        stage = UpdateStage.AWAITING_USER,
                        bytesPerSecond = 0L,
                        error = null,
                    )
                }
                _progress.value?.let { persistState(it) }
                Toast.makeText(ksuApp, R.string.ci_update_install_submitted, Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun handleFailure(id: Int, error: Exception) {
        val invalidApk = error is CiManagerUpdater.InvalidApkException
        val permissionRequired = error is CiManagerUpdater.InstallPermissionRequiredException
        val message = error.message ?: ksuApp.getString(R.string.ci_update_download_failed)
        updateFor(id) {
            val apkPath = when {
                invalidApk -> null
                else -> it.apkPath?.takeIf { path -> isUsableApk(path) }
            }
            it.copy(
                stage = UpdateStage.FAILED,
                bytesPerSecond = 0L,
                error = message,
                apkPath = apkPath,
            )
        }
        _progress.value?.let { persistState(it) }
        if (invalidApk) CiManagerUpdater.deletePendingApk(ksuApp)
        if (permissionRequired) openUnknownSourcesSettings()
        Toast.makeText(ksuApp, message, Toast.LENGTH_LONG).show()
    }

    private fun openUnknownSourcesSettings() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${ksuApp.packageName}"),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { ksuApp.startActivity(intent) }
            .onFailure { Log.w(TAG, "Cannot open unknown-sources settings", it) }
    }

    private fun updateFor(id: Int, transform: (UpdateProgress) -> UpdateProgress) {
        if (id != attempt) return
        _progress.update { current ->
            if (id != attempt || current == null) current else transform(current)
        }
    }

    private fun persistState(progress: UpdateProgress) {
        val info = activeInfo ?: return
        val patch = activePatch
        prefs.edit()
            .putString(KEY_STAGE, progress.stage.name)
            .putLong(KEY_VERSION, info.versionCode)
            .putString(KEY_URL, activeOriginalUrl.ifBlank { info.downloadUrl })
            // 注：KEY_URL 可能尚未经过归一化（例如刚点开始就暂停）；恢复任务 key 时会重新归一化。
            .putString(KEY_SHA, info.sha256)
            .putString(KEY_TRANSFER_URL, activeTransferUrl.ifBlank { activeOriginalUrl.ifBlank { info.downloadUrl } })
            .putString(KEY_TRANSFER_SHA, activeTransferSha.ifBlank { info.sha256 })
            .putString(KEY_PATCH_MANIFEST, info.patchManifestUrl)
            .putBoolean(KEY_IS_INCREMENTAL, activeIncremental)
            .putString(KEY_PATCH_URL, patch?.patchUrl.orEmpty())
            .putString(KEY_PATCH_SHA, patch?.patchSha256.orEmpty())
            .putString(KEY_PATCH_BASE_PATH, patch?.baseApkPath.orEmpty())
            .putLong(KEY_PATCH_BASE_VERSION, patch?.baseVersionCode ?: 0L)
            .putLong(KEY_PATCH_SIZE, patch?.patchSize ?: 0L)
            .putString(KEY_CHANGELOG, info.changelog)
            .putBoolean(KEY_KEEP_APK, activeKeepApk)
            .putLong(KEY_DOWNLOADED, progress.downloadedBytes)
            .putLong(KEY_TOTAL, progress.totalBytes)
            .putString(KEY_CHANNEL, progress.channelLabel)
            .putInt(KEY_SWITCHES, progress.autoSwitched)
            .putString(KEY_ERROR, progress.error)
            .putString(KEY_APK_PATH, progress.apkPath)
            .apply()
    }

    private fun clearPersisted() {
        prefs.edit().clear().apply()
    }

    private fun restoreInfoFromPrefs(): LatestVersionInfo? {
        val version = prefs.getLong(KEY_VERSION, 0L)
        val url = prefs.getString(KEY_URL, null).orEmpty()
        if (version <= 0L || url.isBlank()) return null
        val info = LatestVersionInfo(
            versionCode = version,
            downloadUrl = url,
            changelog = prefs.getString(KEY_CHANGELOG, "").orEmpty(),
            sha256 = prefs.getString(KEY_SHA, "").orEmpty(),
            patchManifestUrl = prefs.getString(KEY_PATCH_MANIFEST, "").orEmpty(),
        )
        activeInfo = info
        activeKeepApk = prefs.getBoolean(KEY_KEEP_APK, true)
        // KEY_URL 可能仍是带代理前缀的地址；下载任务 key 的计算和清理会在 IO 上重新归一化。
        activeOriginalUrl = url
        activeTransferUrl = prefs.getString(KEY_TRANSFER_URL, null)?.takeIf { it.isNotBlank() } ?: url
        activeTransferSha = prefs.getString(KEY_TRANSFER_SHA, null)?.takeIf { it.isNotBlank() } ?: info.sha256
        activeIncremental = prefs.getBoolean(KEY_IS_INCREMENTAL, false)
        activePatch = restorePersistedPatch()
        return info
    }

    /** 恢复暂停时正在使用的补丁解析结果；基线路径已变化（如覆盖安装）时放弃，重新解析或回退整包。 */
    private fun restorePersistedPatch(): CiManagerUpdater.ResolvedPatch? {
        if (!activeIncremental) return null
        val patchUrl = prefs.getString(KEY_PATCH_URL, null)?.takeIf { it.isNotBlank() } ?: return null
        val patchSha = prefs.getString(KEY_PATCH_SHA, null)?.takeIf { it.isNotBlank() } ?: return null
        if (patchUrl != activeTransferUrl || patchSha != activeTransferSha) return null
        val basePath = prefs.getString(KEY_PATCH_BASE_PATH, null)?.takeIf { it.isNotBlank() } ?: return null
        if (File(basePath).absolutePath != File(ksuApp.applicationInfo.sourceDir).absolutePath) return null
        val patchSize = prefs.getLong(KEY_PATCH_SIZE, 0L)
        if (patchSize <= 0L) return null
        return CiManagerUpdater.ResolvedPatch(
            baseApkPath = basePath,
            baseVersionCode = prefs.getLong(KEY_PATCH_BASE_VERSION, 0L),
            patchUrl = patchUrl,
            patchSha256 = patchSha,
            patchSize = patchSize,
        )
    }

    /**
     * 恢复上次非运行态：暂停任务需要分片/单连接缓存还在，失败/等待安装任务需要缓存 APK 还在。
     * 由 IO 协程调用，不在主线程读取缓存目录。
     */
    private fun restorePersistedState(): Boolean {
        if (_progress.value != null) return true
        val info = restoreInfoFromPrefs()
        if (info == null) {
            clearPersisted()
            activeInfo = null
            return false
        }
        val stage = prefs.getString(KEY_STAGE, null)
            ?.let { raw -> runCatching { UpdateStage.valueOf(raw) }.getOrNull() }
            ?: UpdateStage.PAUSED
        return when (stage) {
            UpdateStage.PAUSED -> {
                // 任务 key 始终按归一化后的原始地址计算；KEY_URL 可能是带代理前缀的地址，
                // 这里已在 IO 协程中，可以安全读取代理配置后还原。暂停的可能是一次增量补丁下载，
                // 所以优先使用实际传输地址/哈希（KEY_TRANSFER_*），没有时回退目标 APK 的地址/哈希。
                val transferRaw = prefs.getString(KEY_TRANSFER_URL, null)?.takeIf { it.isNotBlank() }
                    ?: info.downloadUrl
                val transferSha = prefs.getString(KEY_TRANSFER_SHA, null)?.takeIf { it.isNotBlank() }
                    ?: info.sha256
                val original = runCatching {
                    CiManagerUpdater(ksuApp).normalizedOriginalUrl(info)
                }.getOrDefault(info.downloadUrl)
                activeOriginalUrl = original
                val originalTransfer = if (transferRaw == info.downloadUrl) {
                    original
                } else {
                    runCatching {
                        CiManagerUpdater(ksuApp).normalizedOriginalUrl(
                            LatestVersionInfo(downloadUrl = transferRaw)
                        )
                    }.getOrDefault(transferRaw)
                }
                activeTransferUrl = originalTransfer
                activeTransferSha = transferSha
                val key = CiManagerUpdater.updateTaskKey(originalTransfer, info.versionCode, transferSha)
                val task = SegmentedDownload.taskInfo(CiManagerUpdater.managerUpdateCacheDir(ksuApp), key)
                if (task == null) {
                    clearPersisted()
                    activeInfo = null
                    activeIncremental = false
                    activePatch = null
                    false
                } else {
                    val savedDownloaded = prefs.getLong(KEY_DOWNLOADED, task.downloadedBytes)
                    val total = if (task.totalBytes > 0L) task.totalBytes else prefs.getLong(KEY_TOTAL, 0L)
                    val downloaded = maxOf(savedDownloaded, task.downloadedBytes)
                        .let { bytes -> if (total > 0L) bytes.coerceAtMost(total) else bytes }
                    _progress.value = UpdateProgress(
                        isCi = false,
                        stage = UpdateStage.PAUSED,
                        isIncremental = activeIncremental,
                        downloadedBytes = downloaded,
                        totalBytes = total,
                        bytesPerSecond = 0L,
                        targetVersionCode = info.versionCode,
                        expectedSha256 = info.sha256,
                        targetChangelog = info.changelog,
                        channelLabel = prefs.getString(KEY_CHANNEL, "").orEmpty(),
                        autoSwitched = prefs.getInt(KEY_SWITCHES, 0),
                    )
                    true
                }
            }

            UpdateStage.FAILED, UpdateStage.AWAITING_USER -> {
                // 只信任持久化时记录的 apkPath，不回退到目录里可能属于上一轮的遗留待安装包。
                val apkPath = prefs.getString(KEY_APK_PATH, null)?.takeIf { isUsableApk(it) }
                val restoredStage = if (stage == UpdateStage.AWAITING_USER && apkPath == null) {
                    UpdateStage.FAILED
                } else {
                    stage
                }
                val error = prefs.getString(KEY_ERROR, null)?.takeIf { it.isNotBlank() }
                    ?: if (restoredStage == UpdateStage.FAILED) {
                        ksuApp.getString(R.string.ci_update_invalid_apk)
                    } else {
                        null
                    }
                _progress.value = UpdateProgress(
                    isCi = false,
                    stage = restoredStage,
                    isIncremental = activeIncremental,
                    downloadedBytes = prefs.getLong(KEY_DOWNLOADED, 0L),
                    totalBytes = prefs.getLong(KEY_TOTAL, 0L),
                    bytesPerSecond = 0L,
                    error = error,
                    apkPath = apkPath,
                    targetVersionCode = info.versionCode,
                    expectedSha256 = info.sha256,
                    targetChangelog = info.changelog,
                    channelLabel = prefs.getString(KEY_CHANNEL, "").orEmpty(),
                    autoSwitched = prefs.getInt(KEY_SWITCHES, 0),
                )
                true
            }

            else -> {
                clearPersisted()
                activeInfo = null
                activeIncremental = false
                activePatch = null
                false
            }
        }
    }

    private fun clearDownloadTask(url: String, version: Long, sha: String) {
        if (url.isBlank()) return
        // 删除/关闭发生在主线程，归一化 URL 需要读取代理配置，放到 IO 协程执行；
        // 这样即使点击删除时下载协程还没来得及写出归一化地址，也能清掉正确的分片目录。
        scope.launch(Dispatchers.IO) {
            val original = runCatching {
                CiManagerUpdater(ksuApp).normalizedOriginalUrl(
                    LatestVersionInfo(versionCode = version, downloadUrl = url, sha256 = sha)
                )
            }.getOrDefault(url)
            val key = CiManagerUpdater.updateTaskKey(original, version, sha)
            SegmentedDownload.clearTask(CiManagerUpdater.managerUpdateCacheDir(ksuApp), key)
        }
    }

    private fun cleanupTempApks() {
        runCatching {
            ksuApp.cacheDir.listFiles { file ->
                file.isFile && file.name.startsWith("manager-ci-") &&
                    (file.name.endsWith(".apk") || file.name.endsWith(".apkpatch"))
            }?.forEach { it.delete() }
        }
    }

    private fun isUsableApk(path: String): Boolean {
        val file = File(path)
        return file.isFile && file.length() > 0L
    }

    private fun CiManagerUpdater.Stage.toUiStage(): UpdateStage = when (this) {
        CiManagerUpdater.Stage.DOWNLOADING -> UpdateStage.DOWNLOADING
        CiManagerUpdater.Stage.VERIFYING -> UpdateStage.VERIFYING
        CiManagerUpdater.Stage.INSTALLING -> UpdateStage.INSTALLING
    }
}