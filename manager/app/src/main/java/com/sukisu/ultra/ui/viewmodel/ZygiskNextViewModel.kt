package com.sukisu.ultra.ui.viewmodel

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.sukisu.ultra.data.model.Module
import com.sukisu.ultra.data.proxy.ProxyMode
import com.sukisu.ultra.data.proxy.ProxyRuntime
import com.sukisu.ultra.data.proxy.ProxyUrl
import com.sukisu.ultra.data.registry.ExpectedFile
import com.sukisu.ultra.data.repository.ModuleRepositoryImpl
import com.sukisu.ultra.ksuApp
import com.sukisu.ultra.ui.screen.settings.zygisknext.ZYGISK_NEXT_API_URL
import com.sukisu.ultra.ui.screen.settings.zygisknext.ZYGISK_NEXT_MODULE_ID
import com.sukisu.ultra.ui.screen.settings.zygisknext.ZygiskNextRelease
import com.sukisu.ultra.ui.screen.settings.zygisknext.ZygiskNextReleaseError
import com.sukisu.ultra.ui.screen.settings.zygisknext.ZygiskNextStage
import com.sukisu.ultra.ui.screen.settings.zygisknext.ZygiskProviderInfo
import com.sukisu.ultra.ui.screen.settings.zygisknext.classifyReleaseError
import com.sukisu.ultra.ui.screen.settings.zygisknext.expectedSizeWhenDigestUnverified
import com.sukisu.ultra.ui.screen.settings.zygisknext.isZygiskProviderModule
import com.sukisu.ultra.ui.screen.settings.zygisknext.orderedReleaseApiUrls
import com.sukisu.ultra.ui.screen.settings.zygisknext.parseZygiskNextRelease
import com.sukisu.ultra.ui.screen.settings.zygisknext.resolveZygiskNextStage
import com.sukisu.ultra.ui.util.DownloadManager
import com.sukisu.ultra.ui.util.DownloadService
import com.sukisu.ultra.ui.util.deleteInstalledModuleZip
import com.sukisu.ultra.ui.util.download
import com.sukisu.ultra.ui.util.getRootShell
import com.sukisu.ultra.ui.util.isDownloadAvailable
import com.sukisu.ultra.ui.util.isNetworkAvailable
import com.topjohnwu.superuser.ShellUtils
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Request
import java.util.concurrent.TimeUnit

/** Zygisk Next 推荐下载栏的界面状态。 */
data class ZygiskNextUiState(
    val stage: ZygiskNextStage = ZygiskNextStage.Recommended,
    val providers: List<ZygiskProviderInfo> = emptyList(),
    val release: ZygiskNextRelease? = null,
    val releaseLoading: Boolean = false,
    val releaseError: ZygiskNextReleaseError? = null,
    val downloading: Boolean = false,
    val downloadProgress: Int = 0,
    val downloadedUri: String? = null,
    val downloadedVersion: String? = null,
    val downloadError: Boolean = false,
    val showInstallPrompt: Boolean = false,
    val deviceChecked: Boolean = false,
)

/**
 * Zygisk Next 推荐栏状态机。
 *
 * 状态来源全部落在真实设备事实上：
 * - 已安装但尚未重启的 Zygisk Next：/data/adb/modules_update/zygisksu 目录存在（闪刷完成后的落点）；
 * - 已生效 / 已安装类似模块：模块列表的 zygisk_provider / zygisk_running 标记；
 * - 已下载未安装：SharedPreferences 记住的下载 Uri，每次进页面/恢复时校验文件是否还在。
 * 因此页面重建、切后台、返回设置页或重启后都能恢复，不靠内存里的临时标记。
 *
 * release 元数据缓存 24 小时，进入页面只在无缓存或过期时请求一次 GitHub；失败保留缓存并允许手动重试。
 */
class ZygiskNextViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = application.getSharedPreferences(PREFS_NAME, android.content.Context.MODE_PRIVATE)
    private val moduleRepository = ModuleRepositoryImpl()

    private val _uiState = MutableStateFlow(ZygiskNextUiState())
    val uiState: StateFlow<ZygiskNextUiState> = _uiState.asStateFlow()

    private var pendingRestart = false
    private var refreshJob: Job? = null
    private var releaseJob: Job? = null
    private var downloadJob: Job? = null

    /** 当前在途下载的 DownloadManager id；-1 表示服务尚未入队（取消窗口内拿不到 id）。 */
    @Volatile
    private var currentDownloadId = -1

    /** 用户主动取消标记：取消后的终态回调不得再误报为下载失败。 */
    @Volatile
    private var cancelRequested = false

    init {
        loadCachedRelease()
        loadDownloadedUri()
        refreshDeviceState()
    }

    private fun loadCachedRelease() {
        val cached = prefs.getString(KEY_RELEASE, null)?.let { ZygiskNextRelease.fromJson(it) }
        if (cached != null) {
            _uiState.update { it.copy(release = cached) }
        }
    }

    private fun loadDownloadedUri() {
        val uri = prefs.getString(KEY_DOWNLOADED_URI, null)?.takeIf { it.isNotBlank() } ?: return
        val version = prefs.getString(KEY_DOWNLOADED_VERSION, null)?.takeIf { it.isNotBlank() }
        viewModelScope.launch {
            val available = runCatching { isDownloadAvailable(Uri.parse(uri)) }.getOrDefault(false)
            if (available) {
                _uiState.update { it.copy(downloadedUri = uri, downloadedVersion = version) }
            } else {
                clearDownloadedUri()
            }
            updateStage()
        }
    }

    private fun updateStage() {
        _uiState.update { state ->
            state.copy(
                stage = resolveZygiskNextStage(
                    providers = state.providers,
                    pendingRestart = pendingRestart,
                    downloading = state.downloading,
                    hasDownloadedFile = state.downloadedUri != null,
                ),
            )
        }
    }

    /**
     * 重新读取已安装模块与待重启目录。返回设置页、从刷入页返回、应用回前台时调用；
     * 同样在页面首次进入时调用。失败时保留上一次结果，不把用户已有的模块误判成未安装。
     */
    fun refreshDeviceState() {
        if (refreshJob?.isActive == true) return
        refreshJob = viewModelScope.launch {
            val modules: List<Module>? = withContext(Dispatchers.IO) {
                moduleRepository.getModules().getOrNull()
            }
            val pendingDir = withContext(Dispatchers.IO) { hasPendingUpdateDir() }
            if (modules != null) {
                val providers = modules
                    .filter { module ->
                        isZygiskProviderModule(
                            zygiskProvider = module.zygiskProvider,
                            id = module.id,
                            name = module.name,
                            description = module.description,
                        )
                    }
                    .map { module ->
                        ZygiskProviderInfo(
                            id = module.id,
                            name = module.name.ifBlank { module.id },
                            version = module.version,
                            enabled = module.enabled,
                            running = module.zygiskRunning,
                            pendingUpdate = module.update,
                            remove = module.remove,
                        )
                    }
                pendingRestart = pendingDir || modules.any {
                    it.id.equals(ZYGISK_NEXT_MODULE_ID, ignoreCase = true) && it.update && it.enabled && !it.remove
                }
                _uiState.update { it.copy(providers = providers, deviceChecked = true) }
            } else {
                // 模块列表暂时读不到时仍用待重启目录兜底，至少不把「已刷入」误显示成可下载。
                pendingRestart = pendingDir
            }
            updateStage()
            // 只有真正处于「可推荐下载」时才需要去 GitHub 取版本；已安装/已生效/待重启都不打扰网络。
            if (_uiState.value.stage == ZygiskNextStage.Recommended) {
                refreshReleaseIfNeeded(force = false)
            }
        }
    }

    private suspend fun hasPendingUpdateDir(): Boolean = runCatching {
        ShellUtils.fastCmdResult(
            getRootShell(),
            "[ -d /data/adb/modules_update/$ZYGISK_NEXT_MODULE_ID ]",
        )
    }.getOrDefault(false)

    // ---------------- release 元数据 ----------------

    private fun refreshReleaseIfNeeded(force: Boolean) {
        if (releaseJob?.isActive == true) return
        val cached = _uiState.value.release
        val fetchedAt = prefs.getLong(KEY_RELEASE_FETCHED_AT, 0L)
        val fresh = cached != null && System.currentTimeMillis() - fetchedAt < RELEASE_CACHE_MS
        if (!force && fresh) return
        _uiState.update { it.copy(releaseLoading = true, releaseError = null) }
        releaseJob = viewModelScope.launch {
            val outcome = fetchLatestRelease()
            val release = outcome.first
            if (release != null) {
                prefs.edit()
                    .putString(KEY_RELEASE, release.toJson())
                    .putLong(KEY_RELEASE_FETCHED_AT, System.currentTimeMillis())
                    .apply()
                _uiState.update {
                    it.copy(
                        release = release,
                        releaseLoading = false,
                        releaseError = null,
                    )
                }
            } else {
                _uiState.update {
                    it.copy(
                        releaseLoading = false,
                        releaseError = outcome.second ?: ZygiskNextReleaseError.NETWORK,
                    )
                }
            }
        }
    }

    fun retryRelease() {
        refreshReleaseIfNeeded(force = true)
    }

    private suspend fun fetchLatestRelease(): Pair<ZygiskNextRelease?, ZygiskNextReleaseError?> {
        val networkAvailable = runCatching { isNetworkAvailable(ksuApp) }.getOrDefault(false)
        if (!networkAvailable) {
            return null to ZygiskNextReleaseError.NETWORK
        }
        var rateLimited = false
        var sawHttpFailure = false
        val urls = releaseApiUrls()
        for (url in urls) {
            val response = runCatching {
                withContext(Dispatchers.IO) {
                    val call = ksuApp.okhttpClient.newCall(
                        Request.Builder()
                            .url(url)
                            .header("User-Agent", "TsukiSU-Ultra-Manager")
                            .header("Accept", "application/vnd.github+json")
                            .build(),
                    )
                    call.timeout().timeout(RELEASE_API_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                    call.execute().use { resp ->
                        if (!resp.isSuccessful) {
                            if (resp.code == 403 || resp.code == 429) rateLimited = true
                            sawHttpFailure = true
                            null
                        } else {
                            parseZygiskNextRelease(resp.body.string())
                        }
                    }
                }
            }.getOrNull()
            if (response != null) return response to null
        }
        return null to classifyReleaseError(networkAvailable, rateLimited, sawHttpFailure)
    }

    /**
     * 查 release 的地址：与全局 GitHub 加速设置保持一致。
     * OFFICIAL 只直连；AUTO/PINNED 先走用户当前代理（上次成功/固定代理），再直连，
     * 最后用实测可转发 api.github.com 的 gh-proxy 镜像兜底。
     */
    private suspend fun releaseApiUrls(): List<String> = withContext(Dispatchers.IO) {
        val api = ZYGISK_NEXT_API_URL
        val mode = runCatching { ProxyRuntime.prefs.mode() }.getOrDefault(ProxyMode.AUTO)
        if (mode == ProxyMode.OFFICIAL) return@withContext listOf(api)
        val entries = runCatching { ProxyRuntime.list.load() }.getOrDefault(emptyList())
        val proxyCandidate = when (mode) {
            ProxyMode.PINNED -> entries.firstOrNull {
                it.id == ProxyRuntime.prefs.pinnedId() && ProxyUrl.isValidBaseUrl(it.baseUrl)
            }?.let { ProxyUrl.build(it, api) }
            ProxyMode.AUTO -> entries.firstOrNull {
                it.id == ProxyRuntime.prefs.lastGoodId() && ProxyUrl.isValidBaseUrl(it.baseUrl)
            }?.let { ProxyUrl.build(it, api) }
            ProxyMode.OFFICIAL -> null
        }
        orderedReleaseApiUrls(api, proxyCandidate)
    }

    // ---------------- 下载 ----------------

    fun onDownloadClick() {
        val state = _uiState.value
        if (state.stage != ZygiskNextStage.Recommended || state.downloading) return
        if (state.downloadedUri != null) {
            updateStage()
            return
        }
        viewModelScope.launch {
            val release = _uiState.value.release ?: run {
                _uiState.update { it.copy(releaseLoading = true, releaseError = null) }
                val outcome = fetchLatestRelease()
                val fetched = outcome.first
                if (fetched == null) {
                    _uiState.update {
                        it.copy(
                            releaseLoading = false,
                            releaseError = outcome.second ?: ZygiskNextReleaseError.NETWORK,
                        )
                    }
                    null
                } else {
                    prefs.edit()
                        .putString(KEY_RELEASE, fetched.toJson())
                        .putLong(KEY_RELEASE_FETCHED_AT, System.currentTimeMillis())
                        .apply()
                    _uiState.update {
                        it.copy(release = fetched, releaseLoading = false, releaseError = null)
                    }
                    fetched
                }
            } ?: return@launch
            startDownload(release)
        }
    }

    private fun startDownload(release: ZygiskNextRelease) {
        if (downloadJob?.isActive == true) return
        cancelRequested = false
        currentDownloadId = -1
        _uiState.update {
            it.copy(
                downloading = true,
                downloadProgress = 0,
                downloadError = false,
                showInstallPrompt = false,
            )
        }
        updateStage()
        downloadJob = viewModelScope.launch {
            val outcome = CompletableDeferred<Result<Uri>>()
            val worker = launch {
                try {
                    val expected = ExpectedFile.parse(release.size ?: 0L, release.sha256.orEmpty())
                    download(
                        url = release.downloadUrl,
                        fileName = release.assetName,
                        expected = expected,
                        maxBytes = MAX_ZYGISK_NEXT_BYTES,
                        timeoutMs = DOWNLOAD_TIMEOUT_MS,
                        onDownloading = {
                            _uiState.update { it.copy(downloading = true) }
                        },
                        onProgress = { progress ->
                            _uiState.update { it.copy(downloadProgress = progress.coerceIn(0, 100)) }
                        },
                        onEnqueued = { downloadId -> currentDownloadId = downloadId },
                        onDownloaded = { uri -> outcome.complete(Result.success(uri)) },
                        onFailed = { failed ->
                            val reason = failed.error
                                ?: failed.verificationFailure?.name
                                ?: "download failed"
                            outcome.complete(Result.failure(IllegalStateException(reason)))
                        },
                        onTimeout = {
                            outcome.complete(Result.failure(IllegalStateException("download timed out")))
                        },
                    )
                } catch (t: Throwable) {
                    outcome.complete(Result.failure(t))
                }
                // 成功回调由主线程 post，可能晚于 download() 返回：给一点宽限，再直接读下载状态兜底。
                if (!outcome.isCompleted) {
                    withTimeoutOrNull(SUCCESS_CALLBACK_GRACE_MS) { outcome.join() }
                }
                if (!outcome.isCompleted) {
                    val state = DownloadManager.downloads.value[currentDownloadId]
                    if (state?.status == DownloadManager.Status.COMPLETED) {
                        state.resultUri?.let { uri -> outcome.complete(Result.success(uri)) }
                    }
                }
                outcome.complete(Result.failure(IllegalStateException("download finished without a file")))
            }
            val result = outcome.await()
            worker.cancel()
            result.onSuccess { uri ->
                // 缺合法哈希时的兜底：release 声明了体积就再核对一次已下载文件大小，
                // 对不上说明是截断/被替换的半截包，删除后进入下载失败态，不留给刷入流程。
                val expectedSize = expectedSizeWhenDigestUnverified(release.size, release.sha256)
                if (expectedSize != null) {
                    val actualSize = withContext(Dispatchers.IO) { queryDownloadedSize(uri) }
                    if (actualSize == null || actualSize != expectedSize) {
                        runCatching { deleteInstalledModuleZip(uri) }
                        _uiState.update {
                            it.copy(
                                downloading = false,
                                downloadProgress = 0,
                                downloadError = true,
                                showInstallPrompt = false,
                            )
                        }
                        updateStage()
                        return@launch
                    }
                }
                val uriText = uri.toString()
                prefs.edit()
                    .putString(KEY_DOWNLOADED_URI, uriText)
                    .putString(KEY_DOWNLOADED_VERSION, release.version)
                    .apply()
                _uiState.update {
                    it.copy(
                        downloading = false,
                        downloadProgress = 100,
                        downloadError = false,
                        downloadedUri = uriText,
                        downloadedVersion = release.version,
                        showInstallPrompt = true,
                    )
                }
            }.onFailure {
                // 用户主动取消不算下载失败：回到可重新下载的非下载态，不误报错误。
                _uiState.update {
                    it.copy(
                        downloading = false,
                        downloadProgress = 0,
                        downloadError = !cancelRequested,
                        showInstallPrompt = false,
                    )
                }
            }
            updateStage()
        }
    }

    /** 取消当前在途下载：撤掉协程与 DownloadService 任务，回到可重新下载的非下载态。 */
    fun cancelDownload() {
        if (!_uiState.value.downloading) return
        cancelRequested = true
        downloadJob?.cancel()
        val downloadId = currentDownloadId
        if (downloadId >= 0) {
            runCatching { DownloadService.cancel(ksuApp, downloadId) }
        }
        _uiState.update {
            it.copy(
                downloading = false,
                downloadProgress = 0,
                downloadError = false,
                showInstallPrompt = false,
            )
        }
        updateStage()
    }

    /** 查询已下载文件的字节数；先读 MediaStore 的 SIZE 列，拿不到时退回文件描述符 statSize；都读不到返回 null，按大小核对失败处理。 */
    private fun queryDownloadedSize(uri: Uri): Long? = runCatching {
        ksuApp.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.SIZE),
            null,
            null,
            null,
        )?.use { cursor ->
            val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
            if (idx != -1 && cursor.moveToFirst()) {
                cursor.getLong(idx).takeIf { it > 0L }
            } else null
        } ?: ksuApp.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize }
    }.getOrNull()

    // ---------------- 安装与确认弹窗 ----------------

    /** 用户点击「立即安装」或「安装」时取出已校验存在的下载 Uri；没有可安装文件返回 null。 */
    fun consumeInstallUri(): String? {
        val state = _uiState.value
        if (state.stage != ZygiskNextStage.Downloaded) return null
        val uri = state.downloadedUri ?: return null
        _uiState.update { it.copy(showInstallPrompt = false) }
        return uri
    }

    /** 关闭「是否立即安装」弹窗：保留已下载文件，按钮变为「安装」。 */
    fun dismissInstallPrompt() {
        _uiState.update { it.copy(showInstallPrompt = false) }
    }

    private fun clearDownloadedUri() {
        prefs.edit()
            .remove(KEY_DOWNLOADED_URI)
            .remove(KEY_DOWNLOADED_VERSION)
            .apply()
        _uiState.update { it.copy(downloadedUri = null, downloadedVersion = null) }
    }

    private companion object {
        const val PREFS_NAME = "zygisk_next_recommendation"
        const val KEY_RELEASE = "release_json"
        const val KEY_RELEASE_FETCHED_AT = "release_fetched_at"
        const val KEY_DOWNLOADED_URI = "downloaded_uri"
        const val KEY_DOWNLOADED_VERSION = "downloaded_version"
        const val RELEASE_CACHE_MS = 24L * 60L * 60L * 1000L
        const val RELEASE_API_TIMEOUT_MS = 8_000L
        const val MAX_ZYGISK_NEXT_BYTES = 128L * 1024L * 1024L
        const val DOWNLOAD_TIMEOUT_MS = 15L * 60L * 1000L
        const val SUCCESS_CALLBACK_GRACE_MS = 2_000L
    }
}