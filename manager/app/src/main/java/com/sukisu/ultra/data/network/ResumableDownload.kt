package com.sukisu.ultra.data.network

import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** 服务端返回了非成功状态码；[body] 只保留有限长度的错误正文供上层解析。 */
class DownloadHttpStatusException(val code: Int, val body: String = "") :
    IOException("HTTP $code")

/** 下载体积超过调用方给出的硬上限。 */
class DownloadLimitExceededException(val limitBytes: Long) :
    IOException("Download exceeds $limitBytes byte limit")

/**
 * 把网络响应流式写入一个可复用的 `.part` 文件，支持 HTTP Range 断点续传。
 *
 * 续传规则：
 * - 已有 `.part` 时带 `Range: bytes=已下载长度-`；服务端回 `206` 才追加并校验 `Content-Range`；
 * - 服务端忽略 Range 回 `200` 时自动截断 `.part`，从 0 重写；
 * - 服务端回 `416` 或返回不匹配的 `Content-Range` 时，删掉旧分片后从 0 重试一次；
 * - 首次收到的 `ETag` / `Last-Modified` 存在 `.part.meta`，后续续传带 `If-Range`，
 *   资源已变化时让服务端直接回 `200`，避免把两个版本拼在一起；
 * - 网络中断、流截断、协程取消都保留 `.part`，下次同一 key 还能接着下；
 * - 超限、校验失败等调用方明确丢弃时由调用方删除 `.part`。
 */
object ResumableDownload {

    data class Result(
        val file: File,
        val totalBytes: Long,
        val resumedFrom: Long,
    )

    private class RestartFromZero : Exception()

    private data class ContentRange(val start: Long, val endExclusive: Long, val total: Long?)

    private val CONTENT_RANGE = Regex("^bytes\\s+(\\d+)-(\\d+)/(\\d+|\\*)$", RegexOption.IGNORE_CASE)
    private const val ERROR_BODY_LIMIT = 64 * 1024

    /**
     * 用稳定的 [key] 生成续传文件路径。
     *
     * 文件名取 SHA-256，既避免 URL 里的特殊字符进入路径，也防止不同来源撞名。
     */
    fun partFile(dir: File, key: String): File {
        val hash = MessageDigest.getInstance("SHA-256")
            .digest(key.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        dir.mkdirs()
        return File(dir, "$hash.part")
    }

    fun cleanupStale(dir: File, maxAgeMillis: Long, now: Long = System.currentTimeMillis()) {
        dir.listFiles()?.forEach { file ->
            val resumable = file.name.endsWith(".part") || file.name.endsWith(".part.meta")
            if (file.isFile && resumable && now - file.lastModified() > maxAgeMillis) {
                file.delete()
            }
        }
    }

    private fun metaFile(partFile: File): File = File(partFile.parentFile, partFile.name + ".meta")

    private fun readValidator(meta: File): String? =
        runCatching { meta.takeIf { it.isFile }?.readText()?.trim() }
            .getOrNull()
            ?.takeIf { it.isNotEmpty() }

    private fun validatorOf(response: Response): String? {
        val etag = response.header("ETag")
            ?.trim()
            ?.takeIf { it.isNotEmpty() && !it.startsWith("W/", ignoreCase = true) }
        return etag ?: response.header("Last-Modified")?.trim()?.takeIf { it.isNotEmpty() }
    }

    private fun writeValidator(meta: File, response: Response) {
        val validator = validatorOf(response)
        if (validator == null) {
            meta.delete()
        } else {
            runCatching {
                meta.parentFile?.mkdirs()
                meta.writeText(validator)
            }
        }
    }

    private fun parseContentRange(header: String?): ContentRange? {
        val match = CONTENT_RANGE.matchEntire(header?.trim().orEmpty()) ?: return null
        val start = match.groupValues[1].toLongOrNull() ?: return null
        val endInclusive = match.groupValues[2].toLongOrNull() ?: return null
        if (endInclusive < start) return null
        val total = match.groupValues[3].takeIf { it != "*" }?.toLongOrNull()
        return ContentRange(start, endInclusive + 1, total)
    }

    private suspend fun awaitResponse(
        client: OkHttpClient,
        request: Request,
        onCall: (Call) -> Unit,
    ): Response = suspendCancellableCoroutine { continuation ->
        val call = client.newCall(request)
        onCall(call)
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (continuation.isActive) continuation.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                if (continuation.isActive) {
                    continuation.resume(response)
                } else {
                    response.close()
                }
            }
        })
    }

    suspend fun downloadToPart(
        client: OkHttpClient,
        partFile: File,
        requestBuilder: (offset: Long) -> Request,
        maxBytes: Long? = null,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> },
        checkActive: suspend () -> Unit = {},
        beforeWrite: (totalBytes: Long, remainingBytes: Long) -> Unit = { _, _ -> },
        onCall: (Call) -> Unit = {},
        validateResponse: (Response) -> Unit = {},
        onNonSuccess: (code: Int, body: String) -> Throwable = { code, body ->
            DownloadHttpStatusException(code, body)
        },
    ): Result {
        partFile.parentFile?.mkdirs()
        val meta = metaFile(partFile)
        var restartsWithZero = 0

        while (true) {
            checkActive()
            if (maxBytes != null && partFile.isFile && partFile.length() > maxBytes) {
                partFile.delete()
                meta.delete()
            }
            val offset = partFile.takeIf { it.isFile }?.length()?.coerceAtLeast(0L) ?: 0L
            val validator = if (offset > 0L) readValidator(meta) else null

            val request = requestBuilder(offset).newBuilder().apply {
                if (offset > 0L) header("Range", "bytes=$offset-")
                if (offset > 0L && validator != null) header("If-Range", validator)
            }.build()

            try {
                val response = awaitResponse(client, request, onCall)
                response.use { resp ->
                    if (resp.code == 416 && offset > 0L) {
                        throw RestartFromZero()
                    }
                    if (!resp.isSuccessful) {
                        val body = runCatching {
                            resp.peekBody(ERROR_BODY_LIMIT.toLong()).string()
                        }.getOrDefault("")
                        throw onNonSuccess(resp.code, body)
                    }
                    if (resp.code != 200 && resp.code != 206) {
                        throw IOException("Unexpected HTTP ${resp.code}")
                    }
                    validateResponse(resp)

                    val acceptedResume = offset > 0L && resp.code == 206
                    val range = if (acceptedResume) parseContentRange(resp.header("Content-Range")) else null
                    if (acceptedResume &&
                        (range == null || range.start != offset || (range.total != null && range.total < offset))
                    ) {
                        throw RestartFromZero()
                    }
                    if (acceptedResume && (!partFile.isFile || partFile.length() != offset)) {
                        throw RestartFromZero()
                    }

                    val body = resp.body ?: throw IOException("Empty response body")
                    val declaredLength = body.contentLength()
                    val total = when {
                        acceptedResume -> range?.total
                            ?: declaredLength.takeIf { it >= 0L }?.let { offset + it }
                            ?: -1L
                        else -> declaredLength.takeIf { it >= 0L } ?: -1L
                    }
                    if (maxBytes != null && total > maxBytes) {
                        throw DownloadLimitExceededException(maxBytes)
                    }

                    val baseOffset = if (acceptedResume) offset else 0L
                    val remainingBytes = if (total >= 0L) {
                        (total - baseOffset).coerceAtLeast(0L)
                    } else {
                        -1L
                    }
                    // 写盘前预检（如剩余空间）：在截断/创建 .part 之前失败，避免把磁盘写满才报错。
                    beforeWrite(total, remainingBytes)
                    if (acceptedResume) {
                        if (validator == null) writeValidator(meta, resp)
                    } else {
                        // 从头写（200 或首次下载）：旧分片的校验器作废，按本次响应重建。
                        writeValidator(meta, resp)
                    }

                    var downloaded = baseOffset
                    var bytesInResponse = 0L
                    onProgress(downloaded, total)


                    FileOutputStream(partFile, acceptedResume).use { output ->
                        body.byteStream().use { input ->
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                checkActive()
                                val read = input.read(buffer)
                                if (read < 0) break
                                if (maxBytes != null && read > maxBytes - downloaded) {
                                    throw DownloadLimitExceededException(maxBytes)
                                }
                                output.write(buffer, 0, read)
                                bytesInResponse += read
                                downloaded += read
                                onProgress(downloaded, total)
                            }
                        }
                        output.flush()
                        output.fd.sync()
                    }

                    if (declaredLength >= 0L && bytesInResponse != declaredLength) {
                        // 服务端/网络把流截断了：保留已落盘的前缀，下次能续传。
                        throw IOException(
                            "Truncated response: expected $declaredLength bytes, got $bytesInResponse"
                        )
                    }
                    if (total >= 0L && downloaded != total) {
                        throw IOException("Incomplete download: expected $total bytes, got $downloaded")
                    }
                    onProgress(downloaded, total)
                    meta.delete()
                    return Result(
                        file = partFile,
                        totalBytes = downloaded,
                        resumedFrom = if (acceptedResume) offset else 0L,
                    )
                }
            } catch (e: RestartFromZero) {
                restartsWithZero++
                partFile.delete()
                meta.delete()
                if (restartsWithZero > 1) {
                    throw IOException("Server rejected the resumed download")
                }
            } catch (e: DownloadLimitExceededException) {
                partFile.delete()
                meta.delete()
                throw e
            }
        }
    }
}
