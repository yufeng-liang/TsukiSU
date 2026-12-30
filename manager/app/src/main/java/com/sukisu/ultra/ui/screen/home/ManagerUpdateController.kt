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
    private const val KEY_CHANGELOG = "changelog"
    private const val KEY_KEEP_APK = "keep_apk"
    private const val KEY_DOWNLOADED = "downloaded"
    private const val KEY_TOTAL = "total"
    private const val KEY_CHANNEL = "channel"
    private const val KEY_SWITCHES = "switches"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _progress = MutableStateFlow<UpdateProgress?>(null)
    val progress: StateFlow<UpdateProgress?> = _progress.asStateFlow()

    private var attempt = 0
    private var job: Job? = null
    private var activeInfo: LatestVersionInfo? = null
    private var activeKeepApk: Boolean = true
    private var activeOriginalUrl: String = ""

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

    /** 暂停下载：取消当前连接但保留分片文件与进度，卡片切换到「已暂停」。 */
    fun pause() {
        val current = _progress.value ?: return
        if (!current.canPause) return
        attempt++
        job?.cancel()
        job = null
        val paused = current.copy(stage = UpdateStage.PAUSED, bytesPerSecond = 0L)
        _progress.value = paused
        persistPaused(paused)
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
        _progress.value = null
        activeInfo = null
        clearPersisted()
        CiManagerUpdater.deletePendingApk(ksuApp)
        if (url.isNotBlank()) {
            val original = runCatching {
                CiManagerUpdater(ksuApp).normalizedOriginalUrl(
                    LatestVersionInfo(versionCode = version, downloadUrl = url, sha256 = sha)
                )
            }.getOrDefault(url)
            val key = CiManagerUpdater.updateTaskKey(original, version, sha)
            SegmentedDownload.clearTask(CiManagerUpdater.managerUpdateCacheDir(ksuApp), key)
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
        attempt++
        job?.cancel()
        job = null
        _progress.value = null
        activeInfo = null
        clearPersisted()
        CiManagerUpdater.deletePendingApk(ksuApp)
        cleanupTempApks()
    }

    /** 系统安装器确认成功（通常进程很快会被系统杀掉，这里只做状态收尾）。 */
    fun onSystemInstallSuccess() {
        attempt++
        job?.cancel()
        _progress.value = null
        activeInfo = null
        clearPersisted()
    }

    /** 系统安装器返回取消或失败：把「等待确认」转换成可手动重试的失败态，并恢复更新提示。 */
    fun onSystemInstallFailed(message: String? = null) {
        val current = _progress.value ?: return
        if (current.isRunning) return
        val usableApk = current.apkPath?.takeIf { isUsableApk(it) }
        _progress.value = current.copy(
            stage = UpdateStage.FAILED,
            bytesPerSecond = 0L,
            error = message?.takeIf { it.isNotBlank() }
                ?: ksuApp.getString(R.string.ci_update_install_failed),
            apkPath = usableApk,
        )
    }

    /** 回到前台：系统安装器已经关闭，若还停在等待态则转成可重试失败态；顺手校验缓存包还在。 */
    fun onAppResumed() {
        val current = _progress.value ?: return
        if (current.isRunning || current.stage == UpdateStage.PAUSED) return
        if (current.stage == UpdateStage.AWAITING_USER) {
            val usableApk = current.apkPath?.takeIf { isUsableApk(it) }
            _progress.value = current.copy(
                stage = UpdateStage.FAILED,
                bytesPerSecond = 0L,
                error = ksuApp.getString(R.string.ci_update_install_failed),
                apkPath = usableApk,
            )
        } else if (!current.apkPath.isNullOrBlank() && !isUsableApk(current.apkPath)) {
            _progress.value = current.copy(
                apkPath = null,
                error = current.error ?: ksuApp.getString(R.string.ci_update_invalid_apk),
            )
        }
    }

    /**
     * 进程重启或空闲启动时：若上次处于暂停态且分片还在，恢复出「已暂停」卡片；
     * 否则清理中断的 root 安装/下载留下的缓存文件。
     */
    fun cleanupStaleCacheIfIdle() {
        if (_progress.value != null) return
        val restored = restorePausedCardIfAny()
        if (restored) return
        scope.launch(Dispatchers.IO) {
            if (_progress.value == null) CiManagerUpdater.cleanupStaleCache(ksuApp)
        }
    }

    private fun launchDownload(id: Int, info: LatestVersionInfo, keepApk: Boolean) {
        job = scope.launch {
            val updater = CiManagerUpdater(ksuApp)
            val temp = File(ksuApp.cacheDir, "manager-ci-${System.currentTimeMillis()}-$id.apk")
            try {
                val outcome = withContext(Dispatchers.IO) {
                    val originalUrl = updater.normalizedOriginalUrl(info)
                    activeOriginalUrl = originalUrl
                    val prefs = ProxyRuntime.prefs
                    val threads = if (prefs.segmentedDownloadEnabled()) prefs.segmentThreads() else 1
                    val allowLowSpeedSwitch = ProxyRuntime.prefs.mode() == ProxyMode.AUTO &&
                        prefs.lowSpeedAutoSwitchEnabled()
                    updater.downloadUpdate(
                        update = info,
                        destination = temp,
                        threads = threads,
                        allowLowSpeedSwitch = allowLowSpeedSwitch,
                        onProgress = { downloaded, total, speed ->
                            updateFor(id) {
                                it.copy(
                                    stage = UpdateStage.DOWNLOADING,
                                    downloadedBytes = downloaded,
                                    totalBytes = total,
                                    bytesPerSecond = speed,
                                )
                            }
                        },
                        onChannel = { label, automaticSwitch ->
                            updateFor(id) {
                                it.copy(
                                    channelLabel = label,
                                    autoSwitched = if (automaticSwitch) it.autoSwitched + 1 else it.autoSwitched,
                                )
                            }
                        },
                        checkActive = {},
                    )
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

    private fun persistPaused(progress: UpdateProgress) {
        val info = activeInfo ?: return
        prefs.edit()
            .putLong(KEY_VERSION, info.versionCode)
            .putString(KEY_URL, activeOriginalUrl.ifBlank { info.downloadUrl })
            .putString(KEY_SHA, info.sha256)
            .putString(KEY_CHANGELOG, info.changelog)
            .putBoolean(KEY_KEEP_APK, activeKeepApk)
            .putLong(KEY_DOWNLOADED, progress.downloadedBytes)
            .putLong(KEY_TOTAL, progress.totalBytes)
            .putString(KEY_CHANNEL, progress.channelLabel)
            .putInt(KEY_SWITCHES, progress.autoSwitched)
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
        )
        activeInfo = info
        activeKeepApk = prefs.getBoolean(KEY_KEEP_APK, true)
        activeOriginalUrl = url
        return info
    }

    private fun restorePausedCardIfAny(): Boolean {
        val info = restoreInfoFromPrefs() ?: return false
        val original = runCatching {
            CiManagerUpdater(ksuApp).normalizedOriginalUrl(info)
        }.getOrDefault(info.downloadUrl)
        activeOriginalUrl = original
        val key = CiManagerUpdater.updateTaskKey(original, info.versionCode, info.sha256)
        val task = SegmentedDownload.taskInfo(CiManagerUpdater.managerUpdateCacheDir(ksuApp), key)
        if (task == null) {
            clearPersisted()
            activeInfo = null
            return false
        }
        val downloaded = prefs.getLong(KEY_DOWNLOADED, task.downloadedBytes).coerceAtMost(task.totalBytes)
        _progress.value = UpdateProgress(
            isCi = false,
            stage = UpdateStage.PAUSED,
            downloadedBytes = maxOf(downloaded, task.downloadedBytes),
            totalBytes = if (task.totalBytes > 0L) task.totalBytes else prefs.getLong(KEY_TOTAL, 0L),
            bytesPerSecond = 0L,
            targetVersionCode = info.versionCode,
            expectedSha256 = info.sha256,
            targetChangelog = info.changelog,
            channelLabel = prefs.getString(KEY_CHANNEL, "").orEmpty(),
            autoSwitched = prefs.getInt(KEY_SWITCHES, 0),
        )
        return true
    }

    private fun cleanupTempApks() {
        runCatching {
            ksuApp.cacheDir.listFiles { file ->
                file.isFile && file.name.startsWith("manager-ci-") && file.name.endsWith(".apk")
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