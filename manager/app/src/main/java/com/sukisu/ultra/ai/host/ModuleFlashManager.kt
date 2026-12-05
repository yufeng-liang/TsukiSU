package com.sukisu.ultra.ai.host

import android.net.Uri
import android.util.Log
import com.sukisu.ultra.Natives
import com.sukisu.ultra.ai.api.AiModuleFlashPhase
import com.sukisu.ultra.ai.api.AiModuleFlashRejected
import com.sukisu.ultra.ai.api.AiModuleFlashState
import com.sukisu.ultra.data.model.RepoModule
import com.sukisu.ultra.data.registry.ExpectedFile
import com.sukisu.ultra.data.registry.RegistryUrls
import com.sukisu.ultra.data.repository.ModuleRepoRepositoryImpl
import com.sukisu.ultra.data.repository.isAutoDeleteModuleZipEnabled
import com.sukisu.ultra.data.repository.isKeepModuleZipEnabled
import com.sukisu.ultra.ksuApp
import com.sukisu.ultra.ui.util.DownloadManager
import com.sukisu.ultra.ui.util.download
import com.sukisu.ultra.ui.util.flashModule
import com.sukisu.ultra.ui.util.getRootShell
import com.sukisu.ultra.ui.util.module.ReleaseAssetInfo
import com.sukisu.ultra.ui.util.module.fetchModuleDetail
import com.sukisu.ultra.ui.util.withNewRootShell
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Request
import java.io.BufferedInputStream
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import kotlin.time.Duration.Companion.milliseconds

/**
 * 模块刷入的后台执行器。
 *
 * 放在 :app 是因为 ksud 只有这里能调；:ai 侧通过 [com.sukisu.ultra.ai.api.AiModuleFlashService]
 * 反向调用。这里的状态是进程级单例：用户从聊天页切走、甚至回到桌面，任务都继续跑，
 * 卡片回来时读到的还是同一份快照。
 *
 * 与模块仓库安装（AiModuleController）的区别：那条路是同步等结果再回话，这里必须异步，
 * 因为刷入脚本会停下来等用户按音量键——阻塞在工具调用里会让整个聊天卡死。
 */
object ModuleFlashManager {

    private const val TAG = "ModuleFlashManager"

    /** 直链下载体积上限，与模块仓库安装保持一致。 */
    private const val MAX_MODULE_BYTES = 256L * 1024 * 1024

    private const val STDOUT_LIMIT = 12_000
    private const val STDERR_LIMIT = 6_000

    /** 卡片与浮层只展示尾部这些字符，够看当前在干什么。 */
    private const val VISIBLE_TAIL = 4_000

    private const val DOWNLOAD_TIMEOUT_MS = 10 * 60 * 1000L

    /** 下载成功后回调是主线程 post 的，给它这么长时间追上 download() 的返回。 */
    private const val SUCCESS_CALLBACK_GRACE_MS = 2_000L

    /**
     * 脚本在等用户按音量键时的提示。按键本身由脚本直接读 /dev/input，不经过 App，
     * 这里只能靠输出文本猜它停下来了，猜错也只是多亮个提示，不会影响刷入。
     */
    private val AWAITING_KEY = Regex(
        "(音量|volume|按键|key).{0,16}(上|下|up|down|选择|choose)",
        RegexOption.IGNORE_CASE,
    )

    private val CLOUD_HOSTS = listOf(
        "pan.baidu.com", "eyun.baidu.com",
        "pan.quark.cn", "quark.cn",
        "123pan.com", "123684.com", "123865.com",
        "aliyundrive.com", "alipan.com",
        "lanzou", "lanzt",
        "drive.uc.cn", "weiyun.com",
    )

    private val ALLOWED_CONTENT_TYPES = setOf(
        "application/zip",
        "application/octet-stream",
        "application/x-zip-compressed",
        "application/zip-compressed",
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow<AiModuleFlashState?>(null)
    val state: StateFlow<AiModuleFlashState?> = _state.asStateFlow()

    private val jobs = ConcurrentHashMap<String, Job>()

    /** 只保留最近若干条已完成记录，避免这张表在进程生命周期里只增不减。 */
    private const val MAX_FINISHED = 8

    // ---------- 对外入口 ----------

    suspend fun startLocal(uri: Uri?, rawPath: String?, displayName: String): String {
        requireIdle()
        check(!Natives.isSafeMode) { "Module flashing is disabled in safe mode." }
        val trimmedPath = rawPath?.trim().orEmpty()
        val localUri = when {
            uri != null -> uri
            trimmedPath.isEmpty() -> throw AiModuleFlashRejected(
                "No file was provided. Ask the user for a path or pick one through the file picker."
            )
            else -> rootFileUri(trimmedPath)
        }
        val name = displayName.trim().ifBlank { defaultName(localUri) }
        val moduleId = readModuleId(localUri)
        return startTask(name, moduleId, download = null) { localUri }
    }

    suspend fun startUrl(url: String, displayName: String): String {
        requireIdle()
        check(!Natives.isSafeMode) { "Module flashing is disabled in safe mode." }
        val trimmed = url.trim()
        if (trimmed.isEmpty()) throw AiModuleFlashRejected("No download link was provided.")
        probeDirectLink(trimmed)
        val name = displayName.trim().ifBlank { trimmed.substringAfterLast('/').substringBefore('?').ifBlank { "module.zip" } }
        return startTask(name, moduleId = "", download = true) { onProgress ->
            downloadDirect(trimmed, name, onProgress)
        }
    }

    /**
     * 从「已启用的模块源」里按 id 或名字找到模块，解析出 zip 地址后下载并刷入。
     *
     * 与 [startUrl] 的区别是地址不由用户给：先查索引，再按源自己的详情接口拿 release 资产，
     * 因此 registry（modules.kernelsu.org）与 MMRL 两类源都能覆盖。索引里没有可下载地址、
     * 或者地址指向网盘时抛 [AiModuleFlashRejected]，让模型改走 module_flash_local 让用户自己下。
     */
    suspend fun startRepo(module: String, version: String?, displayName: String): String {
        requireIdle()
        check(!Natives.isSafeMode) { "Module flashing is disabled in safe mode." }
        val query = module.trim()
        if (query.isEmpty()) throw AiModuleFlashRejected("No module id or name was provided.")
        val entry = findRepoModule(query)
        val target = resolveRepoTarget(entry, version)
        val name = displayName.trim().ifBlank { target.displayName }
        return startTask(name, target.moduleId, download = true) { onProgress ->
            downloadRepoAsset(target.asset, name, onProgress)
        }
    }

    /** 一次刷入要用的三样东西：模块 id（用于回报与残留清理）、显示名、以及具体资产。 */
    private class RepoFlashTarget(
        val moduleId: String,
        val displayName: String,
        val asset: ReleaseAssetInfo,
    )

    /**
     * 在已启用的模块源索引里找模块：先认 id，再认完整名字，最后才做包含匹配。
     *
     * 包含匹配命中多条时不替用户挑，直接把候选交给模型去问，避免刷错模块。
     */
    private suspend fun findRepoModule(query: String): RepoModule {
        val fetched = ModuleRepoRepositoryImpl().fetchModules().getOrElse { error ->
            throw AiModuleFlashRejected(
                "Could not read the enabled module sources: " +
                    (error.message ?: error.javaClass.simpleName) +
                    ". Ask the user to check the network and the enabled module sources.",
            )
        }
        val modules = fetched.modules
        if (modules.isEmpty()) {
            val errors = fetched.sourceErrors.entries.take(3)
                .joinToString("; ") { (source, message) -> "$source: $message" }
            throw AiModuleFlashRejected(
                "No module was found because the enabled module sources returned nothing" +
                    (if (errors.isEmpty()) "." else " ($errors).") +
                    " Ask the user to check the module sources in the settings.",
            )
        }
        modules.firstOrNull { it.moduleId.equals(query, ignoreCase = true) }?.let { return it }
        modules.firstOrNull { it.moduleName.equals(query, ignoreCase = true) }?.let { return it }
        val loose = modules.filter {
            it.moduleName.contains(query, ignoreCase = true) ||
                it.moduleId.contains(query, ignoreCase = true)
        }
        if (loose.size == 1) return loose.first()
        if (loose.isEmpty()) {
            throw AiModuleFlashRejected(
                "No module matching \"$query\" exists in the enabled module sources. " +
                    "Run module_search first to get the exact module id.",
            )
        }
        val names = loose.take(8).joinToString(", ") { "${it.moduleName} (${it.moduleId})" }
        throw AiModuleFlashRejected(
            "Several modules match \"$query\": $names. " +
                "Ask the user which one they mean, then call again with the exact module id.",
        )
    }

    /** 解析详情，挑出用户指定版本（不指定就取最新的一个）里第一个带下载地址的资产。 */
    private suspend fun resolveRepoTarget(entry: RepoModule, version: String?): RepoFlashTarget {
        val detail = fetchModuleDetail(entry.toRepoModuleArg())
            ?: throw AiModuleFlashRejected(
                "Could not load the details of " + entry.moduleId + " from its module source. " +
                    "Ask the user to check the network, or download the zip themselves and flash it with module_flash_local.",
            )
        val wanted = version?.trim().orEmpty()
        val releases = if (wanted.isEmpty()) {
            detail.releases
        } else {
            detail.releases.filter {
                it.tagName.equals(wanted, ignoreCase = true) || it.name.equals(wanted, ignoreCase = true)
            }
        }
        if (wanted.isNotEmpty() && releases.isEmpty()) {
            val available = detail.releases.map { it.tagName.ifBlank { it.name } }
                .filter { it.isNotBlank() }
                .take(8)
                .joinToString(", ")
            throw AiModuleFlashRejected(
                "The module source does not list the version " + wanted + " of " + entry.moduleId +
                    (if (available.isEmpty()) "." else " (available: $available).") +
                    " Ask the user which version they want.",
            )
        }
        for (release in releases) {
            val asset = release.assets.firstOrNull { it.downloadUrl.isNotBlank() } ?: continue
            val host = Uri.parse(asset.downloadUrl.trim()).host?.lowercase().orEmpty()
            if (host.isNotEmpty() && CLOUD_HOSTS.any { host.contains(it) }) {
                throw AiModuleFlashRejected(
                    "The download link of " + entry.moduleId + " points at a cloud drive ($host), " +
                        "which needs a signed-in session. Ask the user to download the zip themselves, " +
                        "then flash it with module_flash_local.",
                )
            }
            val label = entry.moduleName.ifBlank { entry.moduleId }
            val suffix = release.tagName.ifBlank { release.name }
            return RepoFlashTarget(
                moduleId = entry.moduleId,
                displayName = if (suffix.isBlank()) "$label.zip" else "$label-$suffix.zip",
                asset = asset,
            )
        }
        throw AiModuleFlashRejected(
            "The module source does not publish a zip download link for " + entry.moduleId + ". " +
                "Ask the user to download it themselves and flash it with module_flash_local.",
        )
    }

    /**
     * 下载索引给出的资产。
     *
     * 走 [download] 而不是 [downloadDirect]：它能按「加速代理 → 直连」换候选、能带备用地址，
     * 还能在地址属于 GitHub Release 白名单时顺带校验大小与 SHA-256。它只在成功时回调
     * onDownloaded、彻底失败时回调 onFailed，所以这里用一个 deferred 把两条路收成一个结果。
     */
    private suspend fun downloadRepoAsset(
        asset: ReleaseAssetInfo,
        fileName: String,
        onProgress: (Int) -> Unit,
    ): Uri {
        val url = asset.downloadUrl.trim()
        if (url.isEmpty()) throw AiModuleFlashRejected("The module source did not publish a download link.")
        // 只有 GitHub Release 白名单里的地址能带哈希：其它 host 带 expected 会被当场判 URL_NOT_ALLOWED。
        val expected = ExpectedFile.parse(asset.size, asset.sha256)
            ?.takeIf { RegistryUrls.isAllowedReleaseDownloadUrl(url) }
        val outcome = CompletableDeferred<Result<Uri>>()
        return coroutineScope {
            launch {
                download(
                    url = url,
                    fileName = sanitizeFileName(fileName),
                    altUrl = asset.downloadUrlFallback,
                    expected = expected,
                    onDownloaded = { uri -> outcome.complete(Result.success(uri)) },
                    onProgress = onProgress,
                    onFailed = { state ->
                        val reason = state.error
                            ?: state.verificationFailure?.name
                            ?: "the download failed"
                        outcome.complete(Result.failure(IllegalStateException(reason)))
                    },
                )
                // 成功回调由主线程 post 出来，可能晚于 download() 的返回，先给它一点宽限再下结论。
                if (!outcome.isCompleted) {
                    withTimeoutOrNull(SUCCESS_CALLBACK_GRACE_MS.milliseconds) { outcome.join() }
                }
                // 一条候选都没能入队时 download() 不会回调任何一方，这里补一个结论，别让等待悬空。
                outcome.complete(
                    Result.failure(IllegalStateException("the download finished without reporting a file")),
                )
            }
            val result = withTimeoutOrNull(DOWNLOAD_TIMEOUT_MS.milliseconds) { outcome.await() }
                ?: throw IllegalStateException("Download timed out: $fileName")
            result.getOrElse { error ->
                throw IllegalStateException(
                    "Download failed: $fileName" + (error.message?.let { "\n$it" } ?: ""),
                )
            }
        }
    }

    fun cancel(id: String): Boolean {
        val snapshot = _state.value ?: return false
        if (snapshot.id != id) return false
        if (snapshot.phase != AiModuleFlashPhase.DOWNLOADING) return false
        val job = jobs[id] ?: return false
        job.cancel()
        return true
    }

    suspend fun await(id: String, timeoutMs: Long = 30 * 60 * 1000L): String {
        val snapshot = withTimeoutOrNull(timeoutMs.milliseconds) {
            state.first { it != null && it.id == id && !it.isRunning }
        } ?: return "Flash task $id is still running. Ask the user to check the card for progress."
        return describe(snapshot)
    }

    suspend fun uninstallResidue(moduleId: String): String = withContext(Dispatchers.IO) {
        val id = moduleId.trim()
        if (id.isEmpty()) return@withContext "No module id was provided."
        val ok = com.sukisu.ultra.ui.util.uninstallModule(id)
        if (ok) "Uninstalled $id. Reboot to fully clean it up." else "Failed to uninstall $id."
    }

    // ---------- 任务编排 ----------

    private fun requireIdle() {
        val snapshot = _state.value
        if (snapshot != null && snapshot.isRunning) {
            throw AiModuleFlashRejected(
                "Another module is being flashed right now (${snapshot.displayName}). " +
                    "Wait for it to finish before starting a new one.",
            )
        }
    }

    /**
     * 启动一次任务。
     *
     * [download] 非 null 表示先下载再刷入：此时 [produce] 负责拿到本地 uri，
     * 并可以用回调上报下载百分比。
     */
    private fun startTask(
        displayName: String,
        moduleId: String,
        download: Boolean?,
        produce: suspend (onProgress: (Int) -> Unit) -> Uri,
    ): String {
        val id = "flash-" + System.currentTimeMillis()
        val isDownload = download == true
        _state.value = AiModuleFlashState(
            id = id,
            phase = if (isDownload) AiModuleFlashPhase.DOWNLOADING else AiModuleFlashPhase.FLASHING,
            displayName = displayName,
            progress = if (isDownload) 0 else 100,
            moduleId = moduleId,
            startedAt = System.currentTimeMillis(),
        )
        ModuleFlashService.start(ksuApp, id)
        val job = scope.launch {
            try {
                val uri = produce { percent ->
                    update(id) { it.copy(progress = percent.coerceIn(0, 100)) }
                }
                runFlash(id, uri, displayName)
            } catch (e: CancellationException) {
                finish(id) { it.copy(phase = AiModuleFlashPhase.CANCELLED, finishedAt = System.currentTimeMillis()) }
                throw e
            } catch (e: Throwable) {
                Log.w(TAG, "flash $id failed", e)
                finish(id) {
                    it.copy(
                        phase = AiModuleFlashPhase.FAILED,
                        error = e.message ?: e.javaClass.simpleName,
                        finishedAt = System.currentTimeMillis(),
                    )
                }
            } finally {
                jobs.remove(id)
                ModuleFlashService.stop(ksuApp)
            }
        }
        jobs[id] = job
        return id
    }

    private suspend fun runFlash(id: String, uri: Uri, displayName: String) {
        update(id) { it.copy(phase = AiModuleFlashPhase.FLASHING, progress = 100, text = "") }
        val stdout = StringBuilder()
        val stderr = StringBuilder()
        val result = flashModule(
            uri = uri,
            onStdout = { line ->
                appendCapped(stdout, line, STDOUT_LIMIT)
                publishTail(id, stdout)
            },
            onStderr = { line ->
                appendCapped(stderr, line, STDERR_LIMIT)
                publishTail(id, stderr)
            },
            // 直链下载下来的包和模块仓库安装一样按设置处理；用户自己挑的本地文件绝不删。
            deleteSourceOnSuccess = false,
            archiveSource = isKeepModuleZipEnabled(),
        )
        val output = stdout.toString().trim()
        val errorText = stderr.toString().trim()
        val succeeded = result.code == 0
        finish(id) {
            it.copy(
                phase = if (succeeded) AiModuleFlashPhase.SUCCESS else AiModuleFlashPhase.FAILED,
                progress = 100,
                exitCode = result.code,
                needsReboot = succeeded && result.showReboot,
                error = if (succeeded) "" else errorText.ifBlank { output }.take(1_200),
                text = output.ifBlank { errorText }.take(VISIBLE_TAIL),
                awaitingKey = false,
                finishedAt = System.currentTimeMillis(),
            )
        }
        if (succeeded) maybeDeleteDownloaded(uri)
    }

    private fun maybeDeleteDownloaded(uri: Uri) {
        if (!isAutoDeleteModuleZipEnabled()) return
        runCatching { com.sukisu.ultra.ui.util.deleteInstalledModuleZip(uri) }
            .onFailure { Log.w(TAG, "downloaded module zip not deleted: ${it.message}") }
    }

    // ---------- 直链判定 ----------

    /**
     * 判定「能不能由助手直接下载」。
     *
     * 四条同时满足才算直链：Content-Type 是 zip、体积在 (0, 256MB)、重定向链上没有网盘域名、
     * 响应体前 4 字节是 PK\x03\x04。判定失败一律抛 [AiModuleFlashRejected]，让模型去引导用户
     * 自己下载——误判成直链会把 HTML 当 zip 装进系统，代价比多问一句大得多。
     */
    private suspend fun probeDirectLink(url: String) = withContext(Dispatchers.IO) {
        val client = ksuApp.okhttpClient
        val head = runCatching {
            client.newCall(Request.Builder().url(url).head().build()).execute().use { response ->
                collectHops(response)
                Triple(
                    response.code,
                    response.header("Content-Type")?.substringBefore(';')?.trim()?.lowercase().orEmpty(),
                    response.header("Content-Length")?.toLongOrNull(),
                )
            }
        }.getOrNull()

        // 有些直链服务不实现 HEAD；这时退回 Range 探测，靠 Content-Range 拿总长度。
        if (head == null || head.first !in 200..299) {
            val ranged = runCatching {
                client.newCall(
                    Request.Builder().url(url).header("Range", "bytes=0-3").get().build(),
                ).execute().use { response ->
                    collectHops(response)
                    val total = response.header("Content-Range")?.substringAfterLast('/')?.toLongOrNull()
                    val magic = response.body?.let { body ->
                        val buffer = ByteArray(4)
                        val read = body.byteStream().let { stream ->
                            var totalRead = 0
                            while (totalRead < 4) {
                                val n = stream.read(buffer, totalRead, 4 - totalRead)
                                if (n <= 0) break
                                totalRead += n
                            }
                            totalRead
                        }
                        read == 4 && buffer[0] == 0x50.toByte() && buffer[1] == 0x4B.toByte() &&
                            buffer[2] == 0x03.toByte() && buffer[3] == 0x04.toByte()
                    } ?: false
                    Triple(
                        response.code,
                        response.header("Content-Type")?.substringBefore(';')?.trim()?.lowercase().orEmpty(),
                        total ?: response.header("Content-Length")?.toLongOrNull(),
                    ) to magic
                }
            }.getOrNull()
            val triple = ranged?.first
            if (triple == null || triple.first !in 200..299) {
                throw AiModuleFlashRejected(
                    "The link did not respond to a download probe: $url. Ask the user to download the file themselves.",
                )
            }
            validateHeaders(url, triple.second, triple.third)
            if (ranged.second != true) {
                throw AiModuleFlashRejected(
                    "The response is not a zip archive (missing the PK signature): $url. " +
                        "Ask the user to download the file themselves.",
                )
            }
            return@withContext
        }

        validateHeaders(url, head.second, head.third)
    }

    private fun validateHeaders(url: String, contentType: String, length: Long?) {
        if (contentType.isNotEmpty() && contentType !in ALLOWED_CONTENT_TYPES) {
            throw AiModuleFlashRejected(
                "The link serves \"$contentType\", not a zip archive: $url. " +
                    "Ask the user to download the file themselves, then hand it over as a local file.",
            )
        }
        if (length != null && (length <= 0 || length > MAX_MODULE_BYTES)) {
            throw AiModuleFlashRejected(
                "The file size reported by the link is $length bytes, which is outside the accepted range: $url.",
            )
        }
    }

    /** 重定向链上任何一跳是网盘就判失败：这些站要登录态，直接下只会拿到登录页 HTML。 */
    private fun collectHops(response: okhttp3.Response) {
        var current: okhttp3.Response? = response
        while (current != null) {
            val host = current.request.url.host.lowercase()
            if (CLOUD_HOSTS.any { host.contains(it) }) {
                throw AiModuleFlashRejected(
                    "The link redirects to a cloud drive ($host), which needs a signed-in session: " +
                        "${response.request.url}. Ask the user to download the file themselves.",
                )
            }
            current = current.priorResponse
        }
    }

    private suspend fun downloadDirect(
        url: String,
        fileName: String,
        onProgress: (Int) -> Unit,
    ): Uri = withContext(Dispatchers.IO) {
        val downloadId = DownloadManager.enqueue(
            context = ksuApp,
            url = url,
            fileName = sanitizeFileName(fileName),
            completionAction = com.sukisu.ultra.ui.util.DownloadCompletionAction.OPEN_FILE,
        )
        if (downloadId == -1) throw IllegalStateException("Could not start the download: $url")
        val finalState = withTimeoutOrNull(DOWNLOAD_TIMEOUT_MS.milliseconds) {
            DownloadManager.downloads.first { map ->
                val status = map[downloadId]?.status
                status == DownloadManager.Status.COMPLETED || status == DownloadManager.Status.FAILED
            }[downloadId]
        } ?: throw IllegalStateException("Download timed out: $fileName")
        if (finalState.status == DownloadManager.Status.FAILED) {
            throw IllegalStateException(
                "Download failed: $fileName" + (finalState.error?.let { "\n$it" } ?: ""),
            )
        }
        onProgress(100)
        finalState.resultUri ?: throw IllegalStateException("Download finished without a file: $fileName")
    }

    // ---------- 本地路径 ----------

    /**
     * 用户给的绝对路径 → file:// uri。
     *
     * 应用没有存储权限，所以先用 root 校验存在性，再用 root 把文件复制进 cacheDir。
     * 路径不存在或不是 zip 时抛 [AiModuleFlashRejected]，让模型改走文件选择器。
     */
    private suspend fun rootFileUri(rawPath: String): Uri = withContext(Dispatchers.IO) {
        val quoted = shellQuote(rawPath)
        val isFile = rootExit("[ -f $quoted ]") == 0
        if (!isFile) {
            throw AiModuleFlashRejected(
                "The path $rawPath does not exist or is not a file. " +
                    "Ask the user to confirm the path, or use the file picker instead.",
            )
        }
        val target = File(ksuApp.cacheDir, "ai-flash-${System.currentTimeMillis()}.zip")
        val copied = rootExit("cp $quoted ${shellQuote(target.absolutePath)}") == 0
        if (!copied || !target.isFile || target.length() == 0L) {
            target.delete()
            throw AiModuleFlashRejected("Could not read $rawPath. Ask the user to copy it somewhere accessible.")
        }
        Uri.fromFile(target)
    }

    private fun rootExit(command: String): Int = runCatching {
        withNewRootShell {
            newJob().add(command).to(mutableListOf<String>(), mutableListOf<String>()).exec().code
        }
    }.getOrDefault(-1)

    private fun shellQuote(path: String): String = "'" + path.replace("'", "'\\''") + "'"

    // ---------- 小工具 ----------

    private fun defaultName(uri: Uri): String =
        uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: "module.zip"

    private fun sanitizeFileName(raw: String): String = raw
        .substringAfterLast('/')
        .replace(Regex("[^A-Za-z0-9._-]"), "_")
        .take(80)
        .ifBlank { "module.zip" }

    private fun readModuleId(uri: Uri): String = runCatching {
        if (uri.scheme == "file") {
            val file = uri.path?.let(::File) ?: return@runCatching ""
            if (!file.isFile) return@runCatching ""
            ZipFile(file).use { archive ->
                val entry = archive.getEntry("module.prop") ?: return@use ""
                archive.getInputStream(entry).bufferedReader().useLines { lines ->
                    lines.map { it.trim() }.firstOrNull { it.startsWith("id=") }
                        ?.substringAfter('=')?.trim().orEmpty()
                }
            }
        } else {
            ksuApp.contentResolver.openInputStream(uri)?.use { input ->
                ZipInputStream(BufferedInputStream(input)).use { zip ->
                    var entry = zip.nextEntry
                    while (entry != null) {
                        if (entry.name == "module.prop") {
                            return@use zip.bufferedReader().useLines { lines ->
                                lines.map { it.trim() }.firstOrNull { it.startsWith("id=") }
                                    ?.substringAfter('=')?.trim().orEmpty()
                            }
                        }
                        entry = zip.nextEntry
                    }
                    ""
                }
            }.orEmpty()
        }
    }.getOrDefault("")

    private fun appendCapped(target: StringBuilder, line: String, limit: Int) {
        if (target.length >= limit) return
        val remaining = limit - target.length
        target.appendLine(if (line.length > remaining) line.take(remaining) else line)
    }

    private fun publishTail(id: String, buffer: StringBuilder) {
        val tail = buffer.toString().takeLast(VISIBLE_TAIL)
        val awaiting = AWAITING_KEY.containsMatchIn(tail)
        // 任务已收尾就只保留日志尾巴，不再回写 awaitingKey：脚本退出前最后几行常常还带着
        // "press VOLUME UP"，否则成功态会一直挂着「等你按键」的提示。
        update(id) { if (!it.isRunning) it else it.copy(text = tail, awaitingKey = awaiting) }
    }

    private fun update(id: String, block: (AiModuleFlashState) -> AiModuleFlashState) {
        _state.update { current -> if (current == null || current.id != id) current else block(current) }
    }

    private fun finish(id: String, block: (AiModuleFlashState) -> AiModuleFlashState) {
        update(id, block)
        pruneFinished()
    }

    private fun pruneFinished() {
        // 状态只有一个槽位，这里只做「别把旧任务当新任务」的收尾：running 期间不许被覆盖。
        val current = _state.value ?: return
        if (current.isRunning) return
        if (jobs.size <= MAX_FINISHED) return
        jobs.entries.removeAll { entry ->
            entry.value.isCompleted && entry.key != current.id
        }
    }

    private fun describe(snapshot: AiModuleFlashState): String = buildString {
        append("Flash task ")
        append(snapshot.displayName)
        append(": ")
        append(snapshot.phase.name)
        if (snapshot.phase == AiModuleFlashPhase.FAILED) {
            append(" (exit ")
            append(snapshot.exitCode)
            append(")")
        }
        append(". ")
        if (snapshot.moduleId.isNotBlank()) {
            append("module_id: ")
            append(snapshot.moduleId)
            append(". ")
        }
        if (snapshot.needsReboot) {
            append("A reboot is required to activate it; the card shows a restart button. ")
        }
        if (snapshot.error.isNotBlank()) {
            append("error: ")
            append(snapshot.error.take(600))
            append(". ")
        }
        val tail = snapshot.text.trim()
        if (tail.isNotEmpty()) {
            append("output tail:\n")
            append(tail.takeLast(1_200))
        }
    }
}
