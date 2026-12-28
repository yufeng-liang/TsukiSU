package com.sukisu.ultra.ui.screen.home

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import com.sukisu.ultra.R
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
 * 管理器自更新的唯一状态源：下载、校验、安装、运行包重试和系统安装器结果回调
 * 都集中在这里，首页卡片、全局横幅和广播接收器共用同一份 [progress]。
 */
object ManagerUpdateController {
    private const val TAG = "ManagerUpdateController"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _progress = MutableStateFlow<UpdateProgress?>(null)
    val progress: StateFlow<UpdateProgress?> = _progress.asStateFlow()

    private var attempt = 0
    private var job: Job? = null

    fun startUpdate(info: LatestVersionInfo, keepApk: Boolean) {
        if (info.versionCode <= 0L || info.downloadUrl.isBlank()) return
        val current = _progress.value
        // 下载/校验/安装中、等待系统确认或已完成时不允许重复触发；失败态可以重新下载。
        if (current?.isBlocking == true) return
        if (info.sha256.isBlank()) {
            Log.w(TAG, "Self-update asset has no sha256 digest; only direct HTTPS download will be used")
        }
        val id = ++attempt
        job?.cancel()
        _progress.value = UpdateProgress(
            isCi = false,
            stage = UpdateStage.DOWNLOADING,
            targetVersionCode = info.versionCode,
            expectedSha256 = info.sha256,
        )
        job = scope.launch {
            try {
                val outcome = withContext(Dispatchers.IO) {
                    CiManagerUpdater(ksuApp).updateAndInstall(
                        update = info,
                        keepApk = keepApk,
                        onStage = { stage -> updateFor(id) { it.copy(stage = stage.toUiStage()) } },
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
                        onApkReady = { apkPath -> updateFor(id) { it.copy(apkPath = apkPath) } },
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

    /** 用户主动关闭进度条/失败横幅，同时清理私有缓存里的待安装包。 */
    fun dismiss() {
        attempt++
        job?.cancel()
        _progress.value = null
        CiManagerUpdater.deletePendingApk(ksuApp)
    }

    /** 系统安装器确认成功（通常进程很快会被系统杀掉，这里只做状态收尾）。 */
    fun onSystemInstallSuccess() {
        attempt++
        job?.cancel()
        _progress.value = null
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
        if (current.isRunning) return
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

    /** 进程重启或空闲启动时清理中断的 root 安装/下载留下的缓存文件。 */
    fun cleanupStaleCacheIfIdle() {
        if (_progress.value != null) return
        scope.launch(Dispatchers.IO) {
            if (_progress.value == null) CiManagerUpdater.cleanupStaleCache(ksuApp)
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
                Toast.makeText(ksuApp, R.string.ci_update_install_success, Toast.LENGTH_LONG).show()
            }

            CiManagerUpdater.InstallOutcome.ALREADY_INSTALLED -> {
                attempt++
                _progress.value = null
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