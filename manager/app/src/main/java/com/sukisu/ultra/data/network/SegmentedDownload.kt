package com.sukisu.ultra.data.network

import com.sukisu.ultra.data.registry.ExpectedFile
import com.sukisu.ultra.data.registry.verifyFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.ArrayDeque
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.coroutineContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.max

/**
 * 分片多线程下载请求。
 *
 * [taskKey] 决定断点续传目录：同一个任务 key（原始 URL + 版本/预期哈希）暂停或失败后
 * 再次调用会接着已有分片继续下，换了内容（版本号/哈希变了）就得换 key。
 * [candidates] 是按优先级排好的候选地址（原始 GitHub 地址或代理地址），慢/失败时按顺序切换。
 * [destination] 是最终合并并校验通过后的文件路径，必须位于 [cacheDir] 之外。
 */
data class SegmentedDownloadRequest(
    val taskKey: String,
    val cacheDir: File,
    val candidates: List<String>,
    val destination: File,
    val expectedSha256: String? = null,
    val maxBytes: Long? = null,
    /** 期望并发线程数；小文件会自动减到 1～2，已有分片布局的任务沿用上次布局。 */
    val threads: Int = DEFAULT_THREADS,
    /** 连续 [lowSpeedWindowMs] 的平均速度低于该值则判定为低速。 */
    val lowSpeedThresholdBytesPerSec: Long = DEFAULT_LOW_SPEED_BYTES_PER_SEC,
    val lowSpeedWindowMs: Long = DEFAULT_LOW_SPEED_WINDOW_MS,
    /** 连续这么久没有新字节落盘视为卡死。 */
    val stallTimeoutMs: Long = DEFAULT_STALL_TIMEOUT_MS,
    /** 是否允许因低速/卡死自动切换候选；关闭后仍会检测卡死并作为普通失败换线。 */
    val allowLowSpeedSwitch: Boolean = true,
    /** 一次下载最多因低速自动切换几次线路（硬失败换线不计入这个预算）。 */
    val maxAutoSwitches: Int = DEFAULT_MAX_AUTO_SWITCHES,
    val onProgress: (downloadedBytes: Long, totalBytes: Long, bytesPerSecond: Long) -> Unit = { _, _, _ -> },
    /** 当前生效的候选地址变化时回调；[automaticSwitch] 为 true 表示是低速自动切换触发的。 */
    val onChannel: (url: String, automaticSwitch: Boolean) -> Unit = { _, _ -> },
) {
    companion object {
        const val DEFAULT_THREADS = 4
        const val MAX_THREADS = 6
        const val DEFAULT_LOW_SPEED_BYTES_PER_SEC = 50L * 1024
        const val DEFAULT_LOW_SPEED_WINDOW_MS = 5_000L
        const val DEFAULT_STALL_TIMEOUT_MS = 8_000L
        const val DEFAULT_MAX_AUTO_SWITCHES = 2
    }
}

data class SegmentedDownloadResult(
    val file: File,
    val totalBytes: Long,
    val finalUrl: String,
    val automaticSwitches: Int,
)

/** 下载任务状态（给 UI 恢复暂停卡片用）。 */
data class SegmentedTaskInfo(
    val totalBytes: Long,
    val downloadedBytes: Long,
    val expectedSha256: String,
)

class SegmentedChecksumException(message: String) : IOException(message)

private class LowSpeedException(message: String) : IOException(message)

/** 连接在 stallTimeoutMs 内没有新字节，按普通失败处理，不再因低速预算循环重试同一候选。 */
private class StallException(message: String) : IOException(message)

/**
 * 分片多线程 + 断点续传 + 低速自动换线的通用下载引擎。
 *
 * 设计要点：
 * - 先用 `Range: bytes=0-0` 探测是否支持分段与总大小；不支持就降级单连接（ResumableDownload）；
 * - 每个分片一个 `seg-N.part` 文件，文件长度就是该分片已下载的字节数，进程被杀/暂停后天然可续传；
 * - 速度按最近 5 秒滑动窗口计算（不是累计平均），连续 5 秒平均低于 50 KB/s 或 8 秒无新数据视为慢线；
 * - 慢线/失败只取消当前连接、保留分片文件，换下一个候选继续；单次最多自动切 [SegmentedDownloadRequest.maxAutoSwitches] 次；
 * - 所有分片完成按序拼接，边拼边算 sha256；校验失败丢弃全部分片换下一个候选从 0 重下。
 */
object SegmentedDownload {

    private const val SEGMENT_SUFFIX = ".part"
    private const val META_FILE = "meta.txt"
    private const val SINGLE_PART = "single.part"
    private const val SINGLE_META = "single.meta"
    private const val MERGE_TEMP = "merge.tmp"
    private const val BUFFER_SIZE = 64 * 1024
    private const val SMALL_FILE_SINGLE_THREAD = 4L * 1024 * 1024
    private const val SMALL_FILE_TWO_THREADS = 16L * 1024 * 1024
    private const val MONITOR_INTERVAL_MS = 250L

    private val CONTENT_RANGE = Regex("^bytes\\s+(\\d+)-(\\d+)/(\\d+|\\*)$", RegexOption.IGNORE_CASE)

    private data class Segment(val start: Long, val length: Long) {
        val endInclusive: Long get() = start + length - 1
    }

    private data class Meta(val total: Long, val sha256: String, val segments: List<Segment>)

    /** 计算任务目录（[taskKey] 的 SHA-256 前 32 位十六进制作为目录名）。 */
    fun taskDir(cacheDir: File, taskKey: String): File =
        File(cacheDir, sha256Hex(taskKey.toByteArray(Charsets.UTF_8)).take(32))

    /** 任务是否还留着可续传的分片（用于进程重启后恢复「已暂停」卡片）。 */
    fun taskInfo(cacheDir: File, taskKey: String): SegmentedTaskInfo? {
        val dir = taskDir(cacheDir, taskKey)
        readMeta(dir)?.let { meta ->
            val downloaded = meta.segments.mapIndexed { index, seg ->
                val f = File(dir, "seg-$index$SEGMENT_SUFFIX")
                if (f.isFile) f.length().coerceIn(0L, seg.length) else 0L
            }.sum()
            if (downloaded <= 0L || downloaded >= meta.total) return null
            return SegmentedTaskInfo(meta.total, downloaded, meta.sha256)
        }
        // 服务端不支持 Range 时走单连接续传，没有分片 meta，但仍识别 single.part + single.meta。
        val part = File(dir, SINGLE_PART)
        if (!part.isFile) return null
        val downloaded = part.length()
        if (downloaded <= 0L) return null
        val single = readSingleMeta(dir)
        val total = single.total
        if (total > 0L && downloaded >= total) return null
        return SegmentedTaskInfo(total.coerceAtLeast(0L), downloaded, single.sha256)
    }

    /** 删除任务目录（用户点「删除」或任务完成后清理）。 */
    fun clearTask(cacheDir: File, taskKey: String) {
        runCatching { taskDir(cacheDir, taskKey).deleteRecursively() }
    }

    /** 清理超过 [maxAgeMillis] 的旧任务目录；仍活跃/暂停不久的任务由调用方先判断。 */
    fun cleanupStale(cacheDir: File, maxAgeMillis: Long, now: Long = System.currentTimeMillis()) {
        cacheDir.listFiles()?.forEach { dir ->
            if (dir.isDirectory && now - dir.lastModified() > maxAgeMillis) {
                runCatching { dir.deleteRecursively() }
            }
        }
    }

    suspend fun download(
        request: SegmentedDownloadRequest,
        clientFor: (String) -> OkHttpClient,
        checkActive: suspend () -> Unit = {},
    ): SegmentedDownloadResult = withContext(Dispatchers.IO) {
        if (request.candidates.isEmpty()) throw IOException("No download candidates")
        val dir = taskDir(request.cacheDir, request.taskKey)
        var lastError: Throwable? = null
        var index = 0
        var autoSwitches = 0
        var allowAutoSwitch = request.allowLowSpeedSwitch
        var reportedUrl = ""
        while (index < request.candidates.size) {
            checkActive()
            val url = request.candidates[index]
            if (url != reportedUrl) {
                reportedUrl = url
                request.onChannel(url, autoSwitches > 0)
            }
            try {
                val file = attempt(
                    request = request,
                    dir = dir,
                    url = url,
                    client = clientFor(url),
                    allowAutoSwitch = allowAutoSwitch,
                    checkActive = checkActive,
                )
                return@withContext SegmentedDownloadResult(
                    file = file,
                    totalBytes = file.length(),
                    finalUrl = url,
                    automaticSwitches = autoSwitches,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: LowSpeedException) {
                lastError = e
                if (allowAutoSwitch && autoSwitches < request.maxAutoSwitches && index + 1 < request.candidates.size) {
                    index++
                    autoSwitches++
                } else {
                    // 自动切换预算用完或没有下一条：停在这条继续下，不再因低速取消。
                    // 卡死检测仍会生效，避免在这里干等。
                    allowAutoSwitch = false
                }
            } catch (e: SegmentedChecksumException) {
                lastError = e
                runCatching { dir.deleteRecursively() }
                index++
            } catch (e: IOException) {
                lastError = e
                // 卡死与硬失败一样换下一条候选，避免停在同一个坏连接上反复重试。
                index++
            }
        }
        if (lastError != null) throw lastError
        throw IOException("Download failed")
    }

    private suspend fun attempt(
        request: SegmentedDownloadRequest,
        dir: File,
        url: String,
        client: OkHttpClient,
        allowAutoSwitch: Boolean,
        checkActive: suspend () -> Unit,
    ): File {
        val probe = probe(client, url, request.maxBytes)
        if (!probe.rangeSupported) {
            // 不支持 Range：无法分段，只能单连接。
            return singleStream(request, dir, url, client, checkActive, allowAutoSwitch, probe.total)
        }
        val total = probe.total
        if (request.maxBytes != null && total > request.maxBytes) {
            throw DownloadLimitExceededException(request.maxBytes)
        }
        val expectedSha = request.expectedSha256?.trim()?.lowercase().orEmpty()
        var meta = readMeta(dir)?.takeIf { it.total == total && it.sha256 == expectedSha }
        if (meta == null) {
            if (dir.exists()) runCatching { dir.deleteRecursively() }
            if (!dir.mkdirs() && !dir.isDirectory) throw IOException("Cannot create download directory")
            val count = chooseThreadCount(total, request.threads)
            meta = Meta(total, expectedSha, planSegments(total, count))
            writeMeta(dir, meta)
        }
        val activeMeta = meta
        downloadSegments(request, dir, url, client, activeMeta, allowAutoSwitch, checkActive)
        return mergeAndVerify(request, dir, activeMeta, checkActive)
    }

    private data class ProbeResult(val rangeSupported: Boolean, val total: Long)

    private fun probe(client: OkHttpClient, url: String, maxBytes: Long?): ProbeResult {
        val request = Request.Builder().url(url).header("Range", "bytes=0-0").build()
        client.newCall(request).execute().use { resp ->
            if (resp.code == 206) {
                val range = parseContentRange(resp.header("Content-Range"))
                    ?: throw IOException("Missing Content-Range from $url")
                val totalSize = range.third
                if (totalSize == null || totalSize <= 0L) throw IOException("Unknown total size from $url")
                if (maxBytes != null && totalSize > maxBytes) {
                    throw DownloadLimitExceededException(maxBytes)
                }
                return ProbeResult(rangeSupported = true, total = totalSize)
            }
            if (resp.code == 200) {
                val length = resp.header("Content-Length")?.toLongOrNull() ?: -1L
                if (length > 0L && maxBytes != null && length > maxBytes) {
                    throw DownloadLimitExceededException(maxBytes)
                }
                return ProbeResult(rangeSupported = false, total = length)
            }
            throw IOException("HTTP ${resp.code}")
        }
    }

    private fun chooseThreadCount(total: Long, requested: Int): Int {
        val wanted = requested.coerceIn(1, SegmentedDownloadRequest.MAX_THREADS)
        if (wanted <= 1) return 1
        return when {
            total < SMALL_FILE_SINGLE_THREAD -> 1
            total < SMALL_FILE_TWO_THREADS -> wanted.coerceAtMost(2)
            else -> wanted
        }
    }

    private fun planSegments(total: Long, count: Int): List<Segment> {
        val n = count.coerceIn(1, SegmentedDownloadRequest.MAX_THREADS).toLong()
        val base = total / n
        val remainder = total % n
        val out = ArrayList<Segment>(n.toInt())
        var start = 0L
        for (i in 0 until n) {
            val length = base + if (i < remainder) 1L else 0L
            if (length > 0L) out.add(Segment(start, length))
            start += length
        }
        return out
    }

    private suspend fun downloadSegments(
        request: SegmentedDownloadRequest,
        dir: File,
        url: String,
        client: OkHttpClient,
        meta: Meta,
        allowAutoSwitch: Boolean,
        checkActive: suspend () -> Unit,
    ) = coroutineScope {
        val downloaded = AtomicLong(existingSegmentBytes(dir, meta))
        val activeCalls = ConcurrentHashMap.newKeySet<Call>()
        val slowTriggered = AtomicBoolean(false)
        val stallTriggered = AtomicBoolean(false)

        val workers = meta.segments.mapIndexed { index, segment ->
            async(Dispatchers.IO) {
                val file = File(dir, "seg-$index$SEGMENT_SUFFIX")
                try {
                    downloadSegment(
                        client = client,
                        url = url,
                        segment = segment,
                        file = file,
                        total = meta.total,
                        downloaded = downloaded,
                        activeCalls = activeCalls,
                        checkActive = checkActive,
                    )
                    null
                } catch (e: CancellationException) {
                    // 低速换线/卡死会先取消底层 Call 再取消协程；此时网络回调可能抛 Canceled，
                    // 统一吞成 null，由 slowTriggered / stallTriggered 决定如何处理。
                    if (slowTriggered.get() || stallTriggered.get()) null else throw e
                } catch (e: Throwable) {
                    e
                }
            }
        }
        fun abortCurrent(isStall: Boolean) {
            if (isStall) {
                if (!stallTriggered.compareAndSet(false, true)) return
            } else {
                if (!slowTriggered.compareAndSet(false, true)) return
            }
            activeCalls.forEach { runCatching { it.cancel() } }
            workers.forEach { it.cancel() }
        }
        val monitor = launch(Dispatchers.IO) {
            val startAt = System.currentTimeMillis()
            var lastChangeAt = startAt
            var lastDownloaded = downloaded.get()
            val samples = ArrayDeque<Pair<Long, Long>>()
            while (true) {
                delay(MONITOR_INTERVAL_MS)
                checkActive()
                val now = System.currentTimeMillis()
                val current = downloaded.get()
                if (current != lastDownloaded) {
                    lastDownloaded = current
                    lastChangeAt = now
                }
                samples.addLast(now to current)
                while (samples.isNotEmpty() && now - samples.first().first > request.lowSpeedWindowMs) {
                    samples.removeFirst()
                }
                val oldest = samples.firstOrNull() ?: (now to current)
                val spanMs = now - oldest.first
                val delta = current - oldest.second
                val speed = if (spanMs > 0L) delta * 1000L / spanMs else 0L
                request.onProgress(current.coerceAtMost(meta.total), meta.total, speed.coerceAtLeast(0L))
                if (current >= meta.total) continue
                // 卡死检测独立于低速自动切换开关：用户关掉低速换线后，卡住的连接仍应尽快失败。
                if (now - lastChangeAt >= request.stallTimeoutMs) {
                    abortCurrent(isStall = true)
                    cancel()
                    return@launch
                }
                if (!allowAutoSwitch) continue
                // 至少跑满一个完整观察窗口才判低速，避免连接刚建立时的首包延迟被误判。
                if (now - startAt >= request.lowSpeedWindowMs && spanMs >= request.lowSpeedWindowMs / 2) {
                    val windowBytes = delta
                    val thresholdForSpan = request.lowSpeedThresholdBytesPerSec * spanMs / 1000L
                    if (windowBytes < thresholdForSpan) {
                        abortCurrent(isStall = false)
                        cancel()
                        return@launch
                    }
                }
            }
        }
        try {
            workers.forEach { it.join() }
        } finally {
            monitor.cancel()
            activeCalls.forEach { runCatching { it.cancel() } }
        }
        if (stallTriggered.get()) {
            throw StallException("Download stalled on $url")
        }
        if (slowTriggered.get()) {
            throw LowSpeedException("Download speed too low on $url")
        }
        workers.forEach { it.await()?.let { e -> throw e } }
    }

    private suspend fun downloadSegment(
        client: OkHttpClient,
        url: String,
        segment: Segment,
        file: File,
        total: Long,
        downloaded: AtomicLong,
        activeCalls: MutableSet<Call>,
        checkActive: suspend () -> Unit,
    ) {
        val existing = if (file.isFile) file.length() else 0L
        if (existing > segment.length) {
            file.delete()
        }
        val have = if (file.isFile) file.length() else 0L
        if (have >= segment.length) return
        val from = segment.start + have
        val request = Request.Builder()
            .url(url)
            .header("Range", "bytes=$from-${segment.endInclusive}")
            .build()
        val call = client.newCall(request)
        activeCalls.add(call)
        val cancelHook = coroutineContext.job.invokeOnCompletion { runCatching { call.cancel() } }
        try {
            val response = executeCall(call)
            response.use { resp ->
                if (resp.code != 206) throw IOException("HTTP ${resp.code} for segment")
                val range = parseContentRange(resp.header("Content-Range"))
                    ?: throw IOException("Missing Content-Range for segment")
                if (range.first != from || range.third != total) {
                    throw IOException("Content-Range mismatch: got $range")
                }
                val body = resp.body ?: throw IOException("Empty response body")
                var remaining = segment.length - have
                FileOutputStream(file, true).use { out ->
                    body.byteStream().use { input ->
                        val buffer = ByteArray(BUFFER_SIZE)
                        while (remaining > 0L) {
                            checkActive()
                            val read = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
                            if (read < 0) break
                            out.write(buffer, 0, read)
                            remaining -= read
                            downloaded.addAndGet(read.toLong())
                        }
                    }
                    out.flush()
                    out.fd.sync()
                }
                if (remaining > 0L) {
                    throw IOException("Truncated segment: $remaining bytes missing")
                }
            }
        } finally {
            cancelHook.dispose()
            activeCalls.remove(call)
        }
    }

    /**
     * 单连接下载（服务端不支持 Range 或总大小未知）。
     * 复用 [ResumableDownload] 的续传与校验头逻辑，并在外层监控低速/卡死以便换线。
     */
    private suspend fun singleStream(
        request: SegmentedDownloadRequest,
        dir: File,
        url: String,
        client: OkHttpClient,
        checkActive: suspend () -> Unit,
        allowAutoSwitch: Boolean,
        knownTotal: Long,
    ): File {
        if (!dir.isDirectory && !dir.mkdirs()) throw IOException("Cannot create download directory")
        val part = File(dir, SINGLE_PART)
        val expectedSha = request.expectedSha256?.trim()?.lowercase().orEmpty()
        var storedTotal = knownTotal.coerceAtLeast(0L)
        writeSingleMeta(dir, storedTotal, expectedSha)
        val progress = AtomicLong(if (part.isFile) part.length() else 0L)
        val currentCall = java.util.concurrent.atomic.AtomicReference<Call?>(null)
        val slowTriggered = AtomicBoolean(false)
        val stallTriggered = AtomicBoolean(false)
        val resultFile: File = coroutineScope {
            val monitor = launch(Dispatchers.IO) {
                val startAt = System.currentTimeMillis()
                var lastChangeAt = startAt
                var lastBytes = progress.get()
                val samples = ArrayDeque<Pair<Long, Long>>()
                while (true) {
                    delay(MONITOR_INTERVAL_MS)
                    val now = System.currentTimeMillis()
                    val bytes = progress.get()
                    if (bytes != lastBytes) {
                        lastBytes = bytes
                        lastChangeAt = now
                    }
                    samples.addLast(now to bytes)
                    while (samples.isNotEmpty() && now - samples.first().first > request.lowSpeedWindowMs) {
                        samples.removeFirst()
                    }
                    val oldest = samples.firstOrNull() ?: continue
                    val span = now - oldest.first
                    // 卡死检测始终生效；低速换线才受 allowAutoSwitch 控制。
                    if (now - lastChangeAt >= request.stallTimeoutMs) {
                        stallTriggered.set(true)
                        runCatching { currentCall.get()?.cancel() }
                        return@launch
                    }
                    if (!allowAutoSwitch) continue
                    if (now - startAt >= request.lowSpeedWindowMs && span >= request.lowSpeedWindowMs / 2) {
                        val delta = bytes - oldest.second
                        if (delta < request.lowSpeedThresholdBytesPerSec * span / 1000L) {
                            slowTriggered.set(true)
                            runCatching { currentCall.get()?.cancel() }
                            return@launch
                        }
                    }
                }
            }
            try {
                val result = try {
                    ResumableDownload.downloadToPart(
                        client = client,
                        partFile = part,
                        maxBytes = request.maxBytes,
                        requestBuilder = { Request.Builder().url(url).build() },
                        onProgress = { soFar, total ->
                            progress.set(soFar)
                            if (total > 0L) {
                                if (total != storedTotal) {
                                    storedTotal = total
                                    runCatching { writeSingleMeta(dir, total, expectedSha) }
                                }
                                request.onProgress(soFar, total, 0L)
                            }
                        },
                        checkActive = { checkActive(); coroutineContext.ensureActive() },
                        onCall = { currentCall.set(it) },
                        onNonSuccess = { code, _ -> IOException("HTTP $code") },
                    )
                } catch (e: IOException) {
                    if (stallTriggered.get()) throw StallException("Single stream stalled on $url")
                    if (slowTriggered.get()) throw LowSpeedException("Single stream too slow on $url")
                    throw e
                }
                val file = result.file
                verifyChecksumIfNeeded(request.expectedSha256, file) {
                    file.delete()
                    throw SegmentedChecksumException("Checksum mismatch")
                }
                val destination = request.destination
                destination.parentFile?.mkdirs()
                destination.delete()
                if (!file.renameTo(destination)) {
                    file.inputStream().use { input ->
                        destination.outputStream().use { output -> input.copyTo(output) }
                    }
                    file.delete()
                }
                runCatching { dir.deleteRecursively() }
                destination
            } finally {
                monitor.cancel()
            }
        }
        return resultFile
    }

    private suspend fun mergeAndVerify(
        request: SegmentedDownloadRequest,
        dir: File,
        meta: Meta,
        checkActive: suspend () -> Unit,
    ): File = withContext(Dispatchers.IO) {
        val temp = File(dir, MERGE_TEMP)
        temp.delete()
        val digest = MessageDigest.getInstance("SHA-256")
        val expected = request.expectedSha256?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
            ?: meta.sha256.takeIf { it.isNotEmpty() }
        FileOutputStream(temp).use { out ->
            val buffer = ByteArray(BUFFER_SIZE)
            meta.segments.forEachIndexed { index, segment ->
                val segFile = File(dir, "seg-$index$SEGMENT_SUFFIX")
                if (!segFile.isFile || segFile.length() != segment.length) {
                    temp.delete()
                    throw IOException("Missing segment $index")
                }
                segFile.inputStream().use { input ->
                    while (true) {
                        checkActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        out.write(buffer, 0, read)
                        if (expected != null) digest.update(buffer, 0, read)
                    }
                }
            }
            out.flush()
            out.fd.sync()
        }
        if (expected != null) {
            val actual = digest.digest().joinToString("") { "%02x".format(it) }
            if (!MessageDigest.isEqual(actual.toByteArray(), expected.toByteArray())) {
                temp.delete()
                runCatching { dir.deleteRecursively() }
                throw SegmentedChecksumException("SHA-256 mismatch")
            }
        }
        val destination = request.destination
        destination.parentFile?.mkdirs()
        if (destination.exists()) destination.delete()
        if (!temp.renameTo(destination)) {
            try {
                temp.inputStream().use { input ->
                    destination.outputStream().use { output -> input.copyTo(output) }
                }
                temp.delete()
            } catch (e: IOException) {
                destination.delete()
                throw e
            }
        }
        runCatching { dir.deleteRecursively() }
        destination
    }

    private suspend fun verifyChecksumIfNeeded(
        expectedSha256: String?,
        file: File,
        onMismatch: suspend () -> Unit,
    ) {
        val expected = expectedSha256?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return
        val actual = sha256Hex(file)
        if (!MessageDigest.isEqual(actual.toByteArray(), expected.toByteArray())) {
            onMismatch()
        }
    }

    private suspend fun executeCall(call: Call): Response = suspendCancellableCoroutine { continuation ->
        continuation.invokeOnCancellation { runCatching { call.cancel() } }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (continuation.isActive) continuation.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                if (continuation.isActive) continuation.resume(response) else response.close()
            }
        })
    }

    private fun existingSegmentBytes(dir: File, meta: Meta): Long =
        meta.segments.mapIndexed { index, segment ->
            val f = File(dir, "seg-$index$SEGMENT_SUFFIX")
            if (f.isFile) f.length().coerceIn(0L, segment.length) else 0L
        }.sum()

    private fun parseContentRange(header: String?): Triple<Long, Long, Long?>? {
        val match = CONTENT_RANGE.matchEntire(header?.trim().orEmpty()) ?: return null
        val start = match.groupValues[1].toLongOrNull() ?: return null
        val end = match.groupValues[2].toLongOrNull() ?: return null
        if (end < start) return null
        val total = match.groupValues[3].takeIf { it != "*" }?.toLongOrNull()
        return Triple(start, end, total)
    }

    private fun writeMeta(dir: File, meta: Meta) {
        val text = buildString {
            appendLine("v=1")
            appendLine("total=${meta.total}")
            appendLine("sha=${meta.sha256}")
            appendLine("segments=" + meta.segments.joinToString(",") { "${it.start}:${it.length}" })
        }
        File(dir, META_FILE).writeText(text)
    }

    private fun writeSingleMeta(dir: File, total: Long, sha256: String) {
        runCatching {
            File(dir, SINGLE_META).writeText("total=${total.coerceAtLeast(0L)}\nsha=$sha256\n")
        }
    }

    private data class SingleMeta(val total: Long, val sha256: String)

    private fun readSingleMeta(dir: File): SingleMeta {
        val file = File(dir, SINGLE_META)
        if (!file.isFile) return SingleMeta(0L, "")
        return runCatching {
            var total = 0L
            var sha = ""
            file.readLines().forEach { line ->
                when {
                    line.startsWith("total=") -> total = line.substringAfter('=').toLongOrNull() ?: 0L
                    line.startsWith("sha=") -> sha = line.substringAfter('=')
                }
            }
            SingleMeta(total.coerceAtLeast(0L), sha)
        }.getOrDefault(SingleMeta(0L, ""))
    }

    private fun readMeta(dir: File): Meta? {
        val file = File(dir, META_FILE)
        if (!file.isFile) return null
        return runCatching {
            var total = -1L
            var sha = ""
            var segments: List<Segment> = emptyList()
            file.readLines().forEach { line ->
                when {
                    line.startsWith("total=") -> total = line.substringAfter('=').toLong()
                    line.startsWith("sha=") -> sha = line.substringAfter('=')
                    line.startsWith("segments=") -> segments = line.substringAfter('=')
                        .split(',')
                        .filter { it.isNotBlank() }
                        .map { item ->
                            val parts = item.split(':')
                            Segment(parts[0].toLong(), parts[1].toLong())
                        }
                }
            }
            if (total <= 0L || segments.isEmpty()) return null
            if (segments.sumOf { it.length } != total) return null
            Meta(total, sha, segments)
        }.getOrNull()
    }

    private fun sha256Hex(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256")
        .digest(bytes)
        .joinToString("") { "%02x".format(it) }

    private fun sha256Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(BUFFER_SIZE)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}