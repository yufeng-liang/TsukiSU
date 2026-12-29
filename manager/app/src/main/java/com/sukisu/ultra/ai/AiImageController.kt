package com.sukisu.ultra.ai

import com.sukisu.ultra.data.network.DownloadLimitExceededException
import com.sukisu.ultra.data.network.ResumableDownload
import com.sukisu.ultra.ui.util.sharedOkHttpBuilder
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * OpenAI-compatible image generation/editing. Theme storage stays in the host
 * behind [com.sukisu.ultra.ai.api.AiThemeImageService].
 */
object AiImageController {

    private const val MAX_IMAGE_BYTES = 32L * 1024 * 1024
    private const val MAX_RESPONSE_BYTES = 64L * 1024 * 1024
    private const val MAX_EDIT_SOURCE_DIMENSION = 2048
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    private val clientCache = ConcurrentHashMap<String, OkHttpClient>()

    private fun clientFor(config: AiConfig): OkHttpClient {
        val options = config.advancedOptions()
        val key = options.proxy + "|" + options.extraCaPem
        return clientCache.getOrPut(key) {
            sharedOkHttpBuilder()
                .connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(180, TimeUnit.SECONDS)
                .writeTimeout(60, TimeUnit.SECONDS)
                .applyProxyAndTrust(options)
                .build()
        }
    }

    suspend fun generate(config: AiConfig, prompt: String, size: String?): File =
        withContext(Dispatchers.IO) {
            requireConfigured(config)
            val cleanedPrompt = requirePrompt(prompt)
            val payload = buildJsonObject {
                put("model", config.imageModel)
                put("prompt", cleanedPrompt)
                put("n", 1)
                put("size", normalizeSize(size))
                put("response_format", "b64_json")
            }
            val request = Request.Builder()
                .url(config.resolvedImageEndpoint())
                .post(payload.toString().toRequestBody(jsonMedia))
                .applyAuth(config)
                .applyAdvancedHeaders(config)
                .build()
            executeImageRequest(config, request, "image generation")
        }

    suspend fun edit(
        config: AiConfig,
        prompt: String,
        size: String?,
        source: File,
    ): File = withContext(Dispatchers.IO) {
        requireConfigured(config)
        val cleanedPrompt = requirePrompt(prompt)
        check(source.isFile) { "Source image not found" }
        val png = normalizeForEdit(source)
        try {
            val body = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("model", config.imageModel)
                .addFormDataPart("prompt", cleanedPrompt)
                .addFormDataPart("n", "1")
                .addFormDataPart("size", normalizeSize(size))
                .addFormDataPart("response_format", "b64_json")
                .addFormDataPart(
                    "image",
                    "source.png",
                    png.readBytes().toRequestBody("image/png".toMediaType()),
                )
                .build()
            val request = Request.Builder()
                .url(config.resolvedImageEditEndpoint())
                .post(body)
                .applyAuth(config)
                .applyAdvancedHeaders(config)
                .build()
            executeImageRequest(config, request, "image editing")
        } finally {
            png.delete()
        }
    }

    private fun requireConfigured(config: AiConfig) {
        check(config.effectiveFormat() == AiProviderFormat.OPENAI) {
            "Image generation requires an OpenAI-compatible endpoint; the current format is ${config.effectiveFormat().name}. Set the image model in assistant settings."
        }
        check(config.imageModel.isNotBlank()) {
            "Image generation is not configured. Set an image model in assistant settings first."
        }
        check(config.endpoint.isNotBlank()) { "API address is empty" }
    }

    private fun requirePrompt(prompt: String): String {
        val cleaned = prompt.trim()
        require(cleaned.isNotEmpty()) { "prompt is required" }
        require(cleaned.length <= 1200) { "prompt is too long" }
        return cleaned
    }

    private fun normalizeSize(size: String?): String {
        val value = size?.trim().orEmpty()
        if (value.isEmpty()) return "1024x1024"
        require(Regex("""^\d{2,4}x\d{2,4}$""").matches(value)) {
            "size must look like 1024x1024"
        }
        return value
    }

    private fun Request.Builder.applyAdvancedHeaders(config: AiConfig): Request.Builder {
        if (config.advancedMode) {
            config.advancedOptions().headers.forEach { (name, value) ->
                if (name.isNotBlank()) header(name, value)
            }
        }
        return this
    }

    private fun Request.Builder.applyAuth(config: AiConfig): Request.Builder {
        val key = config.apiKey.trim()
        if (key.isNotEmpty()) {
            if (config.resolvedImageEndpoint().contains("openai.azure.com", true)) {
                header("api-key", key)
            } else {
                header("Authorization", "Bearer $key")
            }
        }
        return this
    }

    private suspend fun executeImageRequest(config: AiConfig, request: Request, operation: String): File {
        clientFor(config).newCall(request).execute().use { response ->
            val source = response.body.source()
            check(!source.request(MAX_RESPONSE_BYTES + 1)) { "Image response is too large" }
            val body = source.readUtf8()
            if (!response.isSuccessful) {
                val message = runCatching {
                    val root = json.parseToJsonElement(body) as? JsonObject
                    root?.get("error")?.let { error ->
                        if (error is JsonObject) {
                            (error["message"] as? JsonPrimitive)?.contentOrNull
                        } else {
                            (error as? JsonPrimitive)?.contentOrNull
                        }
                    }
                }.getOrNull()
                throw IllegalStateException(
                    "HTTP ${response.code} during $operation: ${message?.take(400) ?: body.take(400)}"
                )
            }
            val root = runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull()
                ?: throw IllegalStateException("Unexpected image response")
            root["error"]?.let { error ->
                val message = if (error is JsonObject) {
                    (error["message"] as? JsonPrimitive)?.contentOrNull
                } else {
                    (error as? JsonPrimitive)?.contentOrNull
                }
                throw IllegalStateException(message ?: "Image request rejected")
            }
            val data = root["data"] as? JsonArray
            val first = data?.firstOrNull() as? JsonObject
                ?: throw IllegalStateException("Image response has no data")
            val base64 = (first["b64_json"] as? JsonPrimitive)?.contentOrNull
            if (!base64.isNullOrBlank()) {
                return writeBase64Image(base64)
            }
            val url = (first["url"] as? JsonPrimitive)?.contentOrNull
                ?: throw IllegalStateException("Image response has neither b64_json nor url")
            return downloadImage(url, config)
        }
    }

    private fun writeBase64Image(value: String): File {
        // 解码前先按长度估算字节数，超上限直接拦下，避免超长 base64 解码期 OOM。
        check(base64WithinDecodeLimit(value, MAX_IMAGE_BYTES)) { "Generated image is too large" }
        val bytes = Base64.decode(value, Base64.DEFAULT)
        check(bytes.size <= MAX_IMAGE_BYTES) { "Generated image is too large" }
        return writeImage(bytes)
    }

    private suspend fun downloadImage(url: String, config: AiConfig): File {
        // scheme 与内网口径跟随 provider 端点：provider 是 https 时只允许 https 图片；
        // provider 本身明文 http 时允许其返回 http 图片；provider 在内网时放行内网图片地址。
        val providerEndpoint = config.resolvedEndpoint()
        val guarded = AiImageUrlGuard.validate(
            url,
            AiImageUrlGuard.Policy.GENERATION,
            providerEndpoint,
        ) ?: throw IllegalStateException("Image URL must use HTTPS")
        val allowPrivate = AiImageUrlGuard.providerAllowsPrivate(providerEndpoint)
        val client = clientFor(config).newBuilder()
            .dns(AiImageUrlGuard.verifyingDns(allowPrivate))
            .addNetworkInterceptor(
                AiImageUrlGuard.redirectGuardInterceptor(
                    AiImageUrlGuard.Policy.GENERATION,
                    providerEndpoint,
                ),
            )
            .build()
        val resumeDir = File(aiContext.cacheDir, "ai_image_resume")
        ResumableDownload.cleanupStale(resumeDir, 7L * 24 * 60 * 60 * 1000)
        val part = ResumableDownload.partFile(resumeDir, "ai-image|$guarded")
        val result = try {
            ResumableDownload.downloadToPart(
                client = client,
                partFile = part,
                maxBytes = MAX_IMAGE_BYTES,
                requestBuilder = { Request.Builder().url(guarded).build() },
                checkActive = { currentCoroutineContext().ensureActive() },
                onNonSuccess = { code, _ -> IllegalStateException("HTTP $code downloading image") },
            )
        } catch (e: DownloadLimitExceededException) {
            throw IllegalStateException("Generated image is too large")
        }
        val bytes = result.file.readBytes()
        result.file.delete()
        check(bytes.size <= MAX_IMAGE_BYTES) { "Generated image is too large" }
        return writeImage(bytes)
    }

    private fun writeImage(bytes: ByteArray): File {
        // 按魔数识别真实编码选扩展名，避免 jpeg/webp/gif 落盘仍被命名成 .png。
        val file = File(aiContext.cacheDir, "ai-generated-${System.currentTimeMillis()}.${imageExtension(bytes)}")
        file.writeBytes(bytes)
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, options)
        if (options.outWidth <= 0 || options.outHeight <= 0) {
            file.delete()
            throw IllegalStateException("Provider returned data that is not a decodable image")
        }
        // 会话/消息删除链路没有 session → 生成图的映射（跨持久化域），这里改用容量上限淘汰：
        // 只保留最新 KEEP_GENERATED_IMAGES 个生成图，同时清掉崩溃遗留的编辑源图。
        pruneAiGeneratedImages(aiContext.cacheDir, KEEP_GENERATED_IMAGES)
        return file
    }

    private fun normalizeForEdit(source: File): File {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(source.absolutePath, bounds)
        check(bounds.outWidth > 0 && bounds.outHeight > 0) { "Source is not a decodable image" }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > MAX_EDIT_SOURCE_DIMENSION) {
            sample *= 2
        }
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val bitmap = BitmapFactory.decodeFile(source.absolutePath, options)
            ?: throw IOException("Cannot decode the source image")
        val output = File(aiContext.cacheDir, "ai-edit-source-${System.currentTimeMillis()}.png")
        try {
            output.outputStream().use { stream ->
                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)) {
                    "Cannot encode the source image"
                }
            }
        } finally {
            bitmap.recycle()
        }
        return output
    }
}

/** 生成图缓存保留的最新数量；超出后按修改时间淘汰更旧的，避免 cacheDir 无界增长。 */
internal const val KEEP_GENERATED_IMAGES = 30

/** 按图片魔数判定真实编码，返回扩展名（jpg/png/gif/webp）；识别不出兜底 png。 */
internal fun imageExtension(bytes: ByteArray): String {
    return when {
        bytes.size >= 3 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() -> "jpg"
        bytes.size >= 4 && bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() -> "png"
        bytes.size >= 6 && bytes[0] == 'G'.code.toByte() && bytes[1] == 'I'.code.toByte() -> "gif"
        bytes.size >= 12 && bytes[0] == 'R'.code.toByte() && bytes[8] == 'W'.code.toByte() -> "webp"
        else -> "png"
    }
}

/**
 * 淘汰目录里超出保留数量的 `ai-generated-*`（保留最新 [keep] 个），并清理崩溃遗留的
 * `ai-edit-source-*`。纯文件操作，可在临时目录上单测。
 */
internal fun pruneAiGeneratedImages(dir: File, keep: Int) {
    val files = dir.listFiles() ?: return
    files.filter { it.isFile && it.name.startsWith("ai-generated-") }
        .sortedByDescending { it.lastModified() }
        .drop(keep)
        .forEach { runCatching { it.delete() } }
    files.filter { it.isFile && it.name.startsWith("ai-edit-source-") }
        .forEach { runCatching { it.delete() } }
}

/** 工具图（MCP / 截图）在 cacheDir 下的子目录名，与 [com.sukisu.ultra.ai.AiChatViewModel] 写盘路径共用一处规则。 */
internal const val MCP_IMAGE_DIR = "mcp_images"

/**
 * 选图入口允许读取的最大图片字节数（20 MB）。
 *
 * 对用户足够宽松（手机原图一般在 5–15 MB），又能挡住超大文件/异常 ContentProvider
 * 把整个文件一次性读进内存导致 OOM；真正发给模型前还会缩到 1568px 并重编码为 JPEG。
 */
internal const val MAX_IMAGE_PICK_BYTES = 20L * 1024 * 1024

/** 选中的图片超过 [MAX_IMAGE_PICK_BYTES] 时抛出，供界面区分「太大」和「读不出来」。 */
internal class AiImageTooLargeException : Exception("image exceeds ${MAX_IMAGE_PICK_BYTES} bytes")

/**
 * 有界读取：最多读 [limit] 字节，超过时立刻返回 null（不会把整个流读进内存）。
 * 纯 IO 函数，可在单测里用 ByteArrayInputStream 验证。
 */
internal fun readBoundedBytes(input: InputStream, limit: Long): ByteArray? {
    if (limit < 0) return null
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(64 * 1024)
    var total = 0L
    while (true) {
        val read = input.read(buffer)
        if (read < 0) break
        total += read
        if (total > limit) return null
        out.write(buffer, 0, read)
    }
    return out.toByteArray()
}

/** 收集消息列表里引用到的生成图 / 工具图缓存路径（单张 imagePath + 批量 imagePaths），去空去重。 */
internal fun collectMessageImagePaths(messages: List<AiChatMessage>): List<String> {
    val paths = LinkedHashSet<String>()
    for (message in messages) {
        message.imagePath?.takeIf { it.isNotBlank() }?.let { paths.add(it) }
        message.imagePaths.forEach { if (it.isNotBlank()) paths.add(it) }
    }
    return paths.toList()
}

/**
 * 判断消息引用的图片缓存路径是否落在允许删除的白名单内（与 [deleteMessageImageCache] 同一套规则）。
 *
 * 合法路径：cacheDir 根目录下 `ai-generated-*` / `ai-edit-source-*`，或 `mcp_images/` 子目录内的文件；
 * 非法/异常路径、`..` 穿越、外部目录文件，以及 cacheDir canonical 失败时一律返回 false。纯函数，
 * 可在临时目录上单测。
 */
internal fun isAllowedMessageImageCachePath(cacheDir: File, path: String): Boolean {
    val root = runCatching { cacheDir.canonicalFile }.getOrNull() ?: return false
    val mcpDir = File(root, MCP_IMAGE_DIR).canonicalFile
    val file = runCatching { File(path).canonicalFile }.getOrNull() ?: return false
    val name = file.name
    val generatedInRoot = file.parentFile == root &&
        (name.startsWith("ai-generated-") || name.startsWith("ai-edit-source-"))
    val toolImage = file.parentFile == mcpDir && name.isNotEmpty()
    return generatedInRoot || toolImage
}

/**
 * 删除消息引用的缓存图片（纯文件操作，可在临时目录上单测）。
 *
 * 只允许删 [cacheDir] 下的白名单文件：根目录里 `ai-generated-*` / `ai-edit-source-*`
 * 与 `mcp_images/` 子目录内的文件。任何越界路径（用户相册、外部目录、`..` 穿越）
 * 一律忽略，避免消息里的路径异常时误删用户文件。返回实际删掉的文件数。
 */
internal fun deleteMessageImageCache(cacheDir: File, paths: Collection<String>): Int {
    var deleted = 0
    for (path in paths) {
        if (!isAllowedMessageImageCachePath(cacheDir, path)) continue
        val file = runCatching { File(path).canonicalFile }.getOrNull() ?: continue
        if (runCatching { file.delete() }.getOrDefault(false)) deleted++
    }
    return deleted
}