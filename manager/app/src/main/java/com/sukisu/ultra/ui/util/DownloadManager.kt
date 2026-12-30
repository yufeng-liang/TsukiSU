package com.sukisu.ultra.ui.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import com.sukisu.ultra.data.registry.DownloadVerificationException
import com.sukisu.ultra.data.registry.ExpectedFile
import com.sukisu.ultra.data.registry.canShareDownload
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

object DownloadManager {

    enum class Status { PENDING, DOWNLOADING, COMPLETED, FAILED }

    data class DownloadState(
        val id: Int,
        val fileName: String,
        val url: String,
        val targetPath: String? = null,
        val mimeType: String? = null,
        val completionAction: DownloadCompletionAction = DownloadCompletionAction.INSTALL_MODULE,
        val progress: Int = 0,
        val status: Status = Status.PENDING,
        val resultUri: Uri? = null,
        val error: String? = null,
        
        val verificationFailure: DownloadVerificationException.Reason? = null,
        
        val expected: ExpectedFile? = null,
        /** 下载完成时落地的字节数；未完成或旧记录为 null。 */
        val bytes: Long? = null,
        /** 从开始到完成的耗时（毫秒）；未完成时 null。 */
        val elapsedMs: Long? = null,
        /** 完成/失败的时间戳，只用于清理旧记录。 */
        val finishedAt: Long? = null,
        /** 实际成功下载所用通道的 URL（多线路切换后用于记录粘性代理）。 */
        val finalUrl: String? = null,
        /** 失败前最后一次实际尝试的通道 URL，用于只对真正失败的代理记黑账。 */
        val failedUrl: String? = null,
    ) {
        /** 实际下载速度（字节/秒）；拿不到字节或耗时就记 0，不编数字。 */
        val speedBytesPerSec: Long
            get() {
                val size = bytes ?: return 0L
                val elapsed = elapsedMs?.takeIf { it > 0 } ?: return 0L
                return size * 1000 / elapsed
            }
    }

    private val idCounter = AtomicInteger(0)
    private val _downloads = MutableStateFlow<Map<Int, DownloadState>>(emptyMap())
    val downloads: StateFlow<Map<Int, DownloadState>> = _downloads.asStateFlow()

    private val completionCallbacks = ConcurrentHashMap<Int, (Uri) -> Unit>()
    /** 失败回调，与 [completionCallbacks] 并列：markFailed 时把终态投给注册方，不再静默丢弃。 */
    private val failureCallbacks = ConcurrentHashMap<Int, (DownloadState) -> Unit>()
    private val mainHandler = Handler(Looper.getMainLooper())

    internal fun registerLocalSave(
        fileName: String,
        targetPath: String? = null,
        mimeType: String? = null,
        completionAction: DownloadCompletionAction = DownloadCompletionAction.OPEN_FILE,
    ): Int {
        val id = idCounter.incrementAndGet()
        val state = DownloadState(
            id = id,
            fileName = fileName,
            url = targetPath ?: fileName,
            targetPath = targetPath,
            mimeType = mimeType,
            completionAction = completionAction,
        )
        _downloads.update { it + (id to state) }
        return id
    }

    fun enqueue(
        context: Context,
        url: String,
        fileName: String,
        targetPath: String? = null,
        mimeType: String? = null,
        cookie: String? = null,
        userAgent: String? = null,
        completionAction: DownloadCompletionAction = DownloadCompletionAction.INSTALL_MODULE,
        onCompleted: ((Uri) -> Unit)? = null,
        onFailed: ((DownloadState) -> Unit)? = null,
        expected: ExpectedFile? = null,
        /** 未校验下载的续传标识：候选代理变化时保持同一份 `.part` 能接着下。 */
        resumeKey: String? = null,
        /** 这个候选所属的代理基址（直连为 null）；服务层据此授权，不再重新读远程清单。 */
        proxyBase: String? = null,
        /** 失败时是否弹通知。一条候选链只有最后一条该弹。 */
        notifyOnFailure: Boolean = true,
        /** 本次下载允许的最大字节数，null 表示不限（有 expected 时以 expected.size 为准）。 */
        maxBytes: Long? = null,
        /** 按优先级排好的候选地址链（原始地址/代理地址）；空表示由服务层按代理设置自动展开。 */
        candidates: List<String>? = null,
        /** 与 [candidates] 一一对应的代理基址（直连为 null）。 */
        candidateProxyBases: List<String?>? = null,
        /** 与 [candidates] 一一对应的代理条目 id（直连为 null），用于记录成功/失败记忆。 */
        candidateEntryIds: List<String?>? = null,
    ): Int {
        // Only share an in-flight download that is verified exactly like this request.
        val existing = _downloads.value.values.find {
            it.fileName == fileName &&
                it.targetPath == targetPath &&
                it.completionAction == completionAction &&
                (it.status == Status.PENDING || it.status == Status.DOWNLOADING) &&
                canShareDownload(url, expected, it.url, it.expected)
        }
        if (existing != null) {
            if (onCompleted != null) {
                completionCallbacks.merge(existing.id, onCompleted) { a, b -> { uri -> a(uri); b(uri) } }
                // It may have finished in between; markCompleted / markFailed already drained the
                // callbacks then, so run (completed) or drop (failed) what was merged afterwards.
                val now = _downloads.value[existing.id]
                if (now?.status == Status.COMPLETED && now.resultUri != null) {
                    completionCallbacks.remove(existing.id)?.let { cb -> mainHandler.post { cb(now.resultUri) } }
                } else if (now == null || now.status == Status.FAILED) {
                    completionCallbacks.remove(existing.id)
                }
            }
            if (onFailed != null) {
                failureCallbacks.merge(existing.id, onFailed) { a, b -> { state -> a(state); b(state) } }
                // 已终态（失败）的记录：补投失败回调，随后清掉，避免重复触发。
                val now = _downloads.value[existing.id]
                if (now == null || now.status == Status.FAILED) {
                    failureCallbacks.remove(existing.id)?.let { cb ->
                        if (now != null) mainHandler.post { cb(now) }
                    }
                }
            }
            return existing.id
        }

        val id = idCounter.incrementAndGet()
        val state = DownloadState(
            id = id,
            fileName = fileName,
            url = url,
            targetPath = targetPath,
            mimeType = mimeType,
            completionAction = completionAction,
            expected = expected,
        )
        _downloads.update { it + (id to state) }

        // 地址白名单校验已后移到 DownloadService.downloadVerified：这里的入队早于候选展开，
        // 而「GitHub 下载加速」会把 release 地址套成 https://<代理>/https://github.com/...，
        // 在这一层判白名单会把所有代理候选当场判失败（带 expected 的模块安装正好全走这条）。
        // 后移不降低安全性：DownloadService 仍要求「内层是合法 release 地址」并逐跳校验。

        if (onCompleted != null) {
            completionCallbacks[id] = onCompleted
        }
        if (onFailed != null) {
            failureCallbacks[id] = onFailed
        }

        val intent = Intent(context, DownloadService::class.java).apply {
            action = DownloadService.ACTION_DOWNLOAD
            putExtra(DownloadService.EXTRA_DOWNLOAD_ID, id)
            putExtra(DownloadService.EXTRA_URL, url)
            putExtra(DownloadService.EXTRA_FILE_NAME, fileName)
            if (expected != null) {
                putExtra(DownloadService.EXTRA_EXPECTED_SIZE, expected.size)
                putExtra(DownloadService.EXTRA_EXPECTED_SHA256, expected.sha256)
            }
            if (!resumeKey.isNullOrBlank()) {
                putExtra(DownloadService.EXTRA_RESUME_KEY, resumeKey)
            }
            if (maxBytes != null) {
                putExtra(DownloadService.EXTRA_MAX_BYTES, maxBytes)
            }
            putExtra(DownloadService.EXTRA_TARGET_PATH, targetPath)
            putExtra(DownloadService.EXTRA_MIME_TYPE, mimeType)
            putExtra(DownloadService.EXTRA_COOKIE, cookie)
            putExtra(DownloadService.EXTRA_USER_AGENT, userAgent)
            putExtra(DownloadService.EXTRA_COMPLETION_ACTION, completionAction.name)
            putExtra(DownloadService.EXTRA_PROXY_BASE, proxyBase)
            putExtra(DownloadService.EXTRA_NOTIFY_ON_FAILURE, notifyOnFailure)
            if (!candidates.isNullOrEmpty()) {
                putStringArrayListExtra(DownloadService.EXTRA_CANDIDATES, ArrayList(candidates))
                putStringArrayListExtra(
                    DownloadService.EXTRA_CANDIDATE_PROXY_BASES,
                    ArrayList(candidateProxyBases.orEmpty().map { it ?: "" }.let { list ->
                        if (list.size == candidates.size) list else List(candidates.size) { "" }
                    }),
                )
                putStringArrayListExtra(
                    DownloadService.EXTRA_CANDIDATE_ENTRY_IDS,
                    ArrayList(candidateEntryIds.orEmpty().map { it ?: "" }.let { list ->
                        if (list.size == candidates.size) list else List(candidates.size) { "" }
                    }),
                )
            }
        }
        // 后台启动前台服务在部分 ROM 上会被拒（后台限制 / 省电策略）。这里必须兜住：
        // 异常抛出去会让整条候选链断掉，而调用方连 downloadId 都拿不到。
        val started = runCatching { ContextCompat.startForegroundService(context, intent) }
        if (started.isFailure) {
            Log.w("DownloadManager", "无法启动下载服务: $url", started.exceptionOrNull())
            markFailed(id, started.exceptionOrNull()?.message ?: "startForegroundService failed")
            return -1
        }

        return id
    }

    internal fun updateProgress(id: Int, progress: Int) {
        _downloads.update { map ->
            val state = map[id] ?: return@update map
            map + (id to state.copy(progress = progress, status = Status.DOWNLOADING))
        }
    }

    internal fun markCompleted(
        id: Int,
        uri: Uri,
        bytes: Long? = null,
        elapsedMs: Long? = null,
        finalUrl: String? = null,
    ) {
        _downloads.update { map ->
            val state = map[id] ?: return@update map
            prune(
                map + (id to state.copy(
                    status = Status.COMPLETED,
                    progress = 100,
                    resultUri = uri,
                    bytes = bytes,
                    elapsedMs = elapsedMs,
                    finishedAt = System.currentTimeMillis(),
                    finalUrl = finalUrl,
                ))
            )
        }

        val callback = completionCallbacks.remove(id)
        if (callback != null) {
            mainHandler.post { callback(uri) }
        }
        // 成功路径清掉可能残留的失败回调，避免后续失败误投。
        failureCallbacks.remove(id)
    }

    internal fun markFailed(
        id: Int,
        error: String,
        verificationFailure: DownloadVerificationException.Reason? = null,
        failedUrl: String? = null,
    ) {
        _downloads.update { map ->
            val state = map[id] ?: return@update map
            prune(
                map + (id to state.copy(
                    status = Status.FAILED,
                    error = error,
                    verificationFailure = verificationFailure,
                    failedUrl = failedUrl,
                    finishedAt = System.currentTimeMillis(),
                ))
            )
        }
        // 回投已注册的失败回调：原先这里直接 remove，基于回调的联动（刷新列表/解锁按钮）收不到失败。
        completionCallbacks.remove(id)
        failureCallbacks.remove(id)?.let { callback ->
            _downloads.value[id]?.let { state -> mainHandler.post { callback(state) } }
        }
    }

    /**
     * 状态表只保留最近 [MAX_FINISHED_STATES] 条已结束记录。
     *
     * 这张表是进程级单例，原先只增不减：一次更新会串行试掉好几个候选代理，每个候选一条
     * 失败记录，越积越多，而每次进度回调都要复制整张 Map。未结束的记录永远保留。
     */
    private fun prune(map: Map<Int, DownloadState>): Map<Int, DownloadState> {
        val finished = map.values.filter { it.status == Status.COMPLETED || it.status == Status.FAILED }
        if (finished.size <= MAX_FINISHED_STATES) return map
        val keep = finished.sortedByDescending { it.finishedAt ?: 0L }
            .take(MAX_FINISHED_STATES)
            .map { it.id }
            .toSet()
        return map.filter { (id, state) ->
            state.status == Status.PENDING || state.status == Status.DOWNLOADING || id in keep
        }
    }

    private const val MAX_FINISHED_STATES = 24
}
