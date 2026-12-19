package com.sukisu.ultra.ai

import com.sukisu.ultra.ui.util.sharedOkHttpBuilder
import android.util.Log
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * 模型目录：先拉 provider 自己的模型列表，再按 models.dev 补全上下文体量、
 * 最大输出、推理与图片能力。
 *
 * 设计取舍：
 * - 网络请求都是「尽力而为」：任何失败都退回空列表 / 原列表，不阻塞设置页；
 * - models.dev 目录约 6 MB，本地缓存 24 小时，下载成功后原子写缓存文件；
 * - `:ai` 是独立 library，不依赖 `:app`，Context 统一从 [aiContext] 取。
 */
internal object ModelCatalog {

    private const val TAG = "ModelCatalog"

    private const val MODELS_DEV_URL = "https://models.dev/api.json"
    private const val CACHE_FILE_NAME = "models_dev_catalog.json"

    /** models.dev 目录缓存有效期：24 小时。 */
    private const val CACHE_TTL_MS = 24L * 60 * 60 * 1000

    /** 解析后的 models.dev 目录，按 provider 分组，进程内只加载一次。 */
    private var catalogCache: Map<String, Map<String, ModelCapabilities>> = emptyMap()

    private const val LIST_TIMEOUT_SECONDS = 20L
    private const val CATALOG_TIMEOUT_SECONDS = 60L
    private const val CONNECT_TIMEOUT_SECONDS = 15L
    private const val READ_TIMEOUT_SECONDS = 30L

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    /**
     * 模块内共享的 OkHttp 客户端，并复用全局连接池和调度线程池，
     * 每次请求只覆盖 callTimeout，不额外创建连接资源。
     */
    private val httpClient: OkHttpClient by lazy {
        sharedOkHttpBuilder()
            .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .build()
    }

    /** 避免多个页面同时补全时重复下载 6 MB 目录。 */
    private val catalogMutex = Mutex()

    /**
     * 从 provider 自己的模型接口拉模型列表；失败返回空列表（不抛异常）。
     *
     * 支持 OpenAI 兼容 `/v1/models`、Ollama `/api/tags`、Google
     * `/v1beta/models`；Anthropic 没有标准模型列表接口，直接返回空。
     */
    suspend fun listModels(provider: AiProvider): List<AiModelInfo> = withContext(Dispatchers.IO) {
        try {
            val endpoint = provider.endpoint.trim()
            if (endpoint.isEmpty()) return@withContext emptyList()
            when {
                // GOOGLE 枚举值可能由设置层按版本引入，这里同时兼容显式值。
                isGoogleProvider(provider) -> fetchGoogleModels(endpoint, provider.apiKey)
                provider.format == AiProviderFormat.ANTHROPIC -> emptyList()
                provider.format == AiProviderFormat.OLLAMA -> fetchOllamaModels(endpoint)
                else -> fetchOpenAiModels(endpoint, provider.apiKey)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "拉取模型列表失败：${provider.id}", e)
            emptyList()
        }
    }

    /**
     * 对拿到的模型按 models.dev 补全上下文 / 最大输出 / 推理 / 图片能力；
     * 已有非零值不覆盖。失败返回原列表，不抛异常。
     */
    suspend fun enrich(
        models: List<AiModelInfo>,
        providerId: String = "",
        providerKey: String = "",
        force: Boolean = false,
    ): List<AiModelInfo> {
        if (models.isEmpty()) return models
        return withContext(Dispatchers.IO) {
            try {
                val catalog = loadCatalog(force)
                if (catalog.isEmpty()) return@withContext models
                models.map { model -> fillFromCatalog(model, catalog, providerId, providerKey) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "models.dev 补全失败", e)
                models
            }
        }
    }

    /**
     * 只查本地已缓存的能力，不发起网络请求；供 UI 初值和发送前硬校验使用。
     * 旧配置没有 imagesResolved 时，只把 supportsImages=true 当作正向证据，
     * false 仍视为未知，避免把历史目录数据误判成“不支持”。
     */
    internal fun cachedImageInputSupport(provider: AiProvider?, modelId: String): AiImageInputSupport {
        if (provider == null || modelId.isBlank()) return AiImageInputSupport.Unknown
        return modelImageInputSupport(provider.models.firstOrNull { it.id == modelId })
    }

    /** 判断指定模型的图片输入能力：provider 模态字段优先，其次 models.dev；两边都查不到时返回 Unknown。 */
    suspend fun imageInputSupport(provider: AiProvider?, modelId: String): AiImageInputSupport {
        if (provider == null || modelId.isBlank()) return AiImageInputSupport.Unknown
        val cached = cachedImageInputSupport(provider, modelId)
        if (cached != AiImageInputSupport.Unknown) return cached
        val fromProvider = listModels(provider).firstOrNull { it.id == modelId }
        val fromProviderSupport = modelImageInputSupport(fromProvider)
        if (fromProviderSupport != AiImageInputSupport.Unknown) return fromProviderSupport
        return withContext(Dispatchers.IO) {
            try {
                val catalog = loadCatalog()
                resolve(modelId, provider.id, catalog, provider.modelsDevProviderKey)?.imageSupport
                    ?: AiImageInputSupport.Unknown
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "判断模型图片能力失败", e)
                AiImageInputSupport.Unknown
            }
        }
    }

    private fun modelImageInputSupport(model: AiModelInfo?): AiImageInputSupport {
        if (model == null) return AiImageInputSupport.Unknown
        if (model.imagesKnown || model.imagesResolved) {
            return if (model.supportsImages) AiImageInputSupport.Supported else AiImageInputSupport.Unsupported
        }
        return if (model.supportsImages) AiImageInputSupport.Supported else AiImageInputSupport.Unknown
    }

    // ---------------------------------------------------------------------
    // listModels：各格式的请求与解析
    // ---------------------------------------------------------------------

    private fun isGoogleProvider(provider: AiProvider): Boolean {
        if (provider.format.name == "GOOGLE") return true
        if (provider.format != AiProviderFormat.AUTO) return false
        return isGoogleEndpoint(provider.endpoint)
    }

    private fun isGoogleEndpoint(endpoint: String): Boolean {
        val lower = endpoint.lowercase()
        return "googleapis" in lower || "generativelanguage" in lower
    }

    /** OpenAI 兼容：`GET {base}/models`，base 已带 `/v1` 时不再重复补。 */
    private fun fetchOpenAiModels(endpoint: String, apiKey: String): List<AiModelInfo> {
        // 设置页允许直接填完整的 chat 地址，这里兼容两种写法。
        val base = normalizeEndpoint(endpoint).removeSuffixIgnoreCase("/chat/completions")
        val url = if (base.endsWith("/v1", ignoreCase = true)) {
            "$base/models"
        } else {
            "$base/v1/models"
        }
        val builder = Request.Builder().url(url).get()
        if (apiKey.isNotBlank()) {
            builder.header("Authorization", "Bearer $apiKey")
        }
        val body = executeForBody(builder.build(), LIST_TIMEOUT_SECONDS) ?: return emptyList()
        return parseOpenAiModels(body)
    }

    /** Ollama：`GET {base}/api/tags`，返回的 name 即为模型 id。 */
    private fun fetchOllamaModels(endpoint: String): List<AiModelInfo> {
        var base = normalizeEndpoint(endpoint)
            .removeSuffixIgnoreCase("/api/chat")
            .removeSuffixIgnoreCase("/api/generate")
        // 用户也可能只填到 Ollama 的 API 根（.../api）。
        if (base.endsWith("/api", ignoreCase = true)) {
            base = base.dropLast("/api".length)
        }
        val url = "$base/api/tags"
        val body = executeForBody(Request.Builder().url(url).get().build(), LIST_TIMEOUT_SECONDS)
            ?: return emptyList()
        return parseOllamaModels(body)
    }

    /** Google：`GET {base}/v1beta/models?key={apiKey}`。 */
    private fun fetchGoogleModels(endpoint: String, apiKey: String): List<AiModelInfo> {
        val base = googleApiBase(endpoint)
        val url = "$base/v1beta/models".toHttpUrlOrNull()
            ?.newBuilder()
            ?.addQueryParameter("key", apiKey)
            ?.build()
            ?: return emptyList()
        val body = executeForBody(Request.Builder().url(url).get().build(), LIST_TIMEOUT_SECONDS)
            ?: return emptyList()
        return parseGoogleModels(body)
    }

    internal fun parseOpenAiModels(body: String): List<AiModelInfo> {
        val root = parseJsonObject(body) ?: return emptyList()
        // 标准 OpenAI 是 data；部分兼容实现直接返回 models。
        val array = (root["data"] as? JsonArray) ?: (root["models"] as? JsonArray)
            ?: return emptyList()
        return array.mapNotNull { element ->
            if (element is JsonPrimitive) {
                val id = element.contentOrNull?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                return@mapNotNull AiModelInfo(id = id)
            }
            val obj = element as? JsonObject ?: return@mapNotNull null
            val id = (obj.string("id") ?: obj.string("name") ?: obj.string("model"))
                ?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val modalities = obj["modalities"] as? JsonObject
            val input = (modalities?.get("input") as? JsonArray)
                ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
                ?: emptyList()
            val levels = ((obj["supported_reasoning_levels"] as? JsonArray)
                ?.mapNotNull { (it as? JsonObject)?.string("effort") } ?: emptyList()) +
                ((obj["reasoning_levels"] as? JsonArray)
                    ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull } ?: emptyList())
            val options = levels.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
                .takeIf { it.isNotEmpty() }
                ?.let { listOf(AiReasoningOption(type = "effort", values = it)) }
                ?: emptyList()
            val explicitReasoning = (obj["reasoning"] as? JsonPrimitive)?.contentOrNull
                ?.equals("true", ignoreCase = true)
            val supportedParameters = (obj["supported_parameters"] as? JsonArray)
                ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
                ?: emptyList()
            val reasoningParam = supportedParameters.any {
                it.equals("reasoning", ignoreCase = true) || it.equals("reasoning_effort", ignoreCase = true)
            }
            AiModelInfo(
                id = id,
                name = obj.string("display_name") ?: obj.string("magpie_label")
                    ?: obj.string("displayName") ?: obj.string("name") ?: id,
                contextWindow = listOf("context_window", "context_length", "max_input_tokens")
                    .mapNotNull { key -> obj.int(key) }
                    .firstOrNull { it > 0 } ?: 0,
                maxOutput = obj.int("max_output_tokens").takeIf { it > 0 } ?: 0,
                reasoning = explicitReasoning ?: reasoningParam,
                reasoningKnown = explicitReasoning != null || reasoningParam,
                supportsImages = input.any { it.equals("image", ignoreCase = true) },
                imagesKnown = modalities?.get("input") is JsonArray,
                reasoningOptions = options,
            )
        }.distinctBy { it.id }
    }

    private fun parseOllamaModels(body: String): List<AiModelInfo> {
        val root = parseJsonObject(body) ?: return emptyList()
        val array = root["models"] as? JsonArray ?: return emptyList()
        return array.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val id = (obj.string("name") ?: obj.string("model"))?.takeIf { it.isNotBlank() }
                ?: return@mapNotNull null
            AiModelInfo(id = id, name = obj.string("displayName") ?: id)
        }.distinctBy { it.id }
    }

    private fun parseGoogleModels(body: String): List<AiModelInfo> {
        val root = parseJsonObject(body) ?: return emptyList()
        val array = root["models"] as? JsonArray ?: return emptyList()
        return array.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val rawName = obj.string("name") ?: return@mapNotNull null
            val id = rawName.removePrefix("models/").takeIf { it.isNotBlank() }
                ?: return@mapNotNull null
            AiModelInfo(
                id = id,
                name = obj.string("displayName") ?: id,
                contextWindow = obj.int("inputTokenLimit"),
                maxOutput = obj.int("outputTokenLimit"),
            )
        }.distinctBy { it.id }
    }

    // ---------------------------------------------------------------------
    // enrich：models.dev 缓存、解析与字段填充
    // ---------------------------------------------------------------------

    internal fun fillFromCatalog(
        model: AiModelInfo,
        catalog: Map<String, Map<String, ModelCapabilities>>,
        providerId: String,
        providerKey: String = "",
    ): AiModelInfo {
        val fromCatalog = resolve(model.id, providerId, catalog, providerKey) ?: return model
        val merged = ModelCapabilities(
            contextWindow = maxOf(model.contextWindow, fromCatalog.contextWindow),
            maxOutput = maxOf(model.maxOutput, fromCatalog.maxOutput),
            reasoning = model.reasoning || fromCatalog.reasoning,
            reasoningOptions = model.reasoningOptions.ifEmpty { fromCatalog.reasoningOptions },
        )
        // provider 显式给出的布尔值优先；未知时才让 models.dev 补全。
        val reasoning = if (model.reasoningKnown) model.reasoning else merged.reasoning
        val imageSupport = if (model.imagesKnown) {
            if (model.supportsImages) AiImageInputSupport.Supported else AiImageInputSupport.Unsupported
        } else {
            fromCatalog.imageSupport
        }
        return model.copy(
            contextWindow = merged.contextWindow,
            maxOutput = merged.maxOutput,
            reasoning = reasoning,
            supportsImages = imageSupport == AiImageInputSupport.Supported,
            imagesResolved = imageSupport != AiImageInputSupport.Unknown,
            // 明确不支持推理时不继承目录里的档位，否则 UI 会显示假的可选项。
            reasoningOptions = if (reasoning) merged.reasoningOptions else emptyList(),
        )
    }

    private suspend fun loadCatalog(force: Boolean = false): Map<String, Map<String, ModelCapabilities>> =
        catalogMutex.withLock {
        // 手动刷新必须绕过进程内缓存和磁盘缓存，重新拉取 models.dev。
        if (force) catalogCache = emptyMap()
        if (catalogCache.isNotEmpty()) return@withLock catalogCache
        val cacheFile = File(aiContext.cacheDir, CACHE_FILE_NAME)
        val age = System.currentTimeMillis() - cacheFile.lastModified()
        if (!force && cacheFile.isFile && age in 0L until CACHE_TTL_MS) {
            val cached = runCatching { parseCatalog(cacheFile.readText()) }.getOrNull()
            if (cached != null) {
                catalogCache = indexCatalog(cached)
                return@withLock catalogCache
            }
            // 文件损坏：删掉后按未命中处理，重新下载。
            cacheFile.delete()
        }

        val body = downloadCatalog() ?: return@withLock emptyMap()
        val parsed = runCatching { parseCatalog(body) }.getOrNull()
            ?: return@withLock emptyMap()
        catalogCache = indexCatalog(parsed)
        runCatching { writeCacheAtomically(cacheFile, body) }
            .onFailure { Log.w(TAG, "写入 models.dev 缓存失败", it) }
        catalogCache
    }

    private fun downloadCatalog(): String? {
        val request = Request.Builder().url(MODELS_DEV_URL).get().build()
        return executeForBody(request, CATALOG_TIMEOUT_SECONDS)
    }

    /**
     * 解析 models.dev 顶层结构：
     * `{ "<provider>": { "models": { "<modelId>": { reasoning, modalities, limit } } } }`。
     *
     * 同一个 model id 会出现在多个 provider 下，取能力字段的并集：
     * context/output 取最大值，布尔值取或。
     */
    private fun parseCatalog(body: String): Map<String, ModelsDevProvider> =
        json.decodeFromString(body)

    private fun indexCatalog(
        providers: Map<String, ModelsDevProvider>,
    ): Map<String, Map<String, ModelCapabilities>> = providers
        .mapKeys { (providerId, _) -> normalizeCatalogKey(providerId) }
        .mapValues { (_, provider) ->
        provider.models.mapKeys { (modelId, _) -> normalizeCatalogKey(modelId) }
            .mapValues { (_, model) ->
            val inputModalities = model.modalities?.input
            ModelCapabilities(
                contextWindow = model.limit?.context.toTokenCount(),
                maxOutput = model.limit?.output.toTokenCount(),
                reasoning = model.reasoning == true,
                imageSupport = when {
                    inputModalities == null -> AiImageInputSupport.Unknown
                    inputModalities.any { it.equals("image", ignoreCase = true) } ->
                        AiImageInputSupport.Supported
                    else -> AiImageInputSupport.Unsupported
                },
                reasoningOptions = model.reasoningOptions.map { option ->
                    AiReasoningOption(
                        type = option.type.orEmpty(),
                        values = option.values,
                        min = (option.min ?: 0L).coerceAtLeast(0L).toInt(),
                        max = (option.max ?: 0L).coerceAtLeast(0L).toInt(),
                    )
                },
            )
        }
    }

    /** provider key / 模型 id 统一小写并把下划线、空格归一成连字符，匹配 models.dev 的 key 风格。 */
    internal fun normalizeCatalogKey(value: String): String =
        value.trim().lowercase().replace('_', '-').replace(' ', '-')

    /** 手填 id、短 id、下划线别名都尝试匹配，避免 models.dev 的 key 风格差异。 */
    internal fun catalogCandidates(
        id: String,
        providerId: String,
        providerKey: String = "",
    ): List<String> {
        val short = id.substringAfterLast('/', id)
        val normalizedId = normalizeCatalogKey(short)
        val preferredProvider = providerKey.takeIf { it.isNotBlank() } ?: providerId
        val normalizedProvider = normalizeCatalogKey(preferredProvider)
        return listOf(
            "$preferredProvider/$id", "$normalizedProvider/$normalizedId",
            id, short, normalizedId,
        ).distinct()
    }

    internal fun resolve(
        id: String,
        providerId: String,
        catalog: Map<String, Map<String, ModelCapabilities>>,
        providerKey: String = "",
    ): ModelCapabilities? {
        val keys = catalogCandidates(id, providerId, providerKey)
        // 优先用显式 provider key，其次用供应商 id；两者都按归一化 key 查。
        val preferredKeys = listOf(providerKey, providerId).map(::normalizeCatalogKey).distinct()
        preferredKeys.firstNotNullOfOrNull { catalog[it] }?.let { providerModels ->
            keys.firstNotNullOfOrNull { key ->
                providerModels[normalizeCatalogKey(key.substringAfterLast('/', key))]
            }?.let { return it }
        }
        // 候选里带 provider 前缀时，按前缀精确匹配目录。
        keys.firstNotNullOfOrNull { key ->
            val parts = key.split('/', limit = 2)
            if (parts.size == 2) {
                catalog[normalizeCatalogKey(parts[0])]?.get(normalizeCatalogKey(parts[1]))
            } else {
                null
            }
        }?.let { return it }
        // 跨 provider 兜底：同一个 id 可能出现在多个目录，把匹配项的能力全部合并。
        val idCandidates = listOf(id, id.substringAfterLast('/', id), normalizeCatalogKey(id)).distinct()
        val matches = catalog.values.flatMap { models ->
            idCandidates.mapNotNull { key -> models[normalizeCatalogKey(key)] }
        }
        return matches.reduceOrNull { acc, capabilities -> acc.merge(capabilities) }
    }

    private fun writeCacheAtomically(target: File, content: String) {
        val dir = target.parentFile ?: return
        if (!dir.exists() && !dir.mkdirs()) return
        val temp = File.createTempFile("models_dev_catalog", ".tmp", dir)
        try {
            temp.writeText(content)
            if (!temp.renameTo(target)) {
                // Windows/部分文件系统不允许 rename 覆盖已有文件。
                if (target.exists() && !target.delete()) {
                    Log.w(TAG, "无法删除旧的 models.dev 缓存")
                }
                if (!temp.renameTo(target)) {
                    temp.copyTo(target, overwrite = true)
                }
            }
        } finally {
            if (temp.exists()) temp.delete()
        }
    }

    // ---------------------------------------------------------------------
    // 通用 HTTP / JSON 工具
    // ---------------------------------------------------------------------

    private fun executeForBody(request: Request, timeoutSeconds: Long): String? {
        val client = httpClient.newBuilder()
            .callTimeout(timeoutSeconds, TimeUnit.SECONDS)
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                Log.w(TAG, "模型接口返回 HTTP ${response.code}：${request.url}")
                return null
            }
            return response.body?.string() ?: return null
        }
    }

    /**
     * endpoint 允许省略 scheme：本地 Ollama 常见 `192.168.x.x:11434` 写法。
     *
     * 缺省 scheme 一律补 `https://`，不再悄悄落到明文 http；只有用户**显式**写了 `http://` 才保留
     * 明文（本地回环/局域网调试场景），界面据此给出「不加密」提示。是否允许明文 http 的校验在
     * 网络层，这里只负责补全 scheme。
     */
    private fun normalizeEndpoint(endpoint: String): String {
        val trimmed = endpoint.trim().trimEnd('/')
        if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            return trimmed
        }
        return "https://$trimmed"
    }

    private fun String.removeSuffixIgnoreCase(suffix: String): String =
        if (endsWith(suffix, ignoreCase = true)) dropLast(suffix.length) else this

    /**
     * Google 的 endpoint 既可能是 API 根地址，也可能是完整的
     * `/v1beta/models/{model}:generateContent` 地址；统一截到版本段之前。
     */
    private fun googleApiBase(endpoint: String): String {
        val normalized = normalizeEndpoint(endpoint)
            .removeSuffixIgnoreCase("/v1beta")
            .removeSuffixIgnoreCase("/v1")
        val lower = normalized.lowercase()
        val versionIndex = listOf("/v1beta/", "/v1/")
            .map { lower.indexOf(it) }
            .filter { it >= 0 }
            .minOrNull()
        return if (versionIndex != null) normalized.substring(0, versionIndex) else normalized
    }

    private fun parseJsonObject(body: String): JsonObject? =
        runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull()

    private fun JsonObject.string(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }

    private fun JsonObject.int(key: String): Int =
        (this[key] as? JsonPrimitive)?.intOrNull?.coerceAtLeast(0) ?: 0

    private fun Long?.toTokenCount(): Int =
        this?.coerceIn(0L, Int.MAX_VALUE.toLong())?.toInt() ?: 0
}

/** models.dev 的 provider 对象；只声明用到的字段，其余由 ignoreUnknownKeys 跳过。 */
@Serializable
private data class ModelsDevProvider(
    val models: Map<String, ModelsDevModel> = emptyMap(),
)

@Serializable
private data class ModelsDevModel(
    val reasoning: Boolean? = null,
    @SerialName("reasoning_options")
    val reasoningOptions: List<ModelsDevReasoningOption> = emptyList(),
    val modalities: ModelsDevModalities? = null,
    val limit: ModelsDevLimit? = null,
)

@Serializable
private data class ModelsDevReasoningOption(
    val type: String? = null,
    val values: List<String> = emptyList(),
    val min: Long? = null,
    val max: Long? = null,
)

@Serializable
private data class ModelsDevModalities(
    val input: List<String> = emptyList(),
)

@Serializable
private data class ModelsDevLimit(
    val context: Long? = null,
    val output: Long? = null,
)

/** 一个 model id 在 models.dev 里的能力摘要。 */
internal data class ModelCapabilities(
    val contextWindow: Int = 0,
    val maxOutput: Int = 0,
    val reasoning: Boolean = false,
    val imageSupport: AiImageInputSupport = AiImageInputSupport.Unknown,
    val reasoningOptions: List<AiReasoningOption> = emptyList(),
) {
    fun merge(other: ModelCapabilities): ModelCapabilities = ModelCapabilities(
        contextWindow = maxOf(contextWindow, other.contextWindow),
        maxOutput = maxOf(maxOutput, other.maxOutput),
        reasoning = reasoning || other.reasoning,
        imageSupport = when {
            imageSupport == AiImageInputSupport.Unsupported ||
                other.imageSupport == AiImageInputSupport.Unsupported ->
                AiImageInputSupport.Unsupported
            imageSupport == AiImageInputSupport.Supported &&
                other.imageSupport == AiImageInputSupport.Supported ->
                AiImageInputSupport.Supported
            else -> AiImageInputSupport.Unknown
        },
        reasoningOptions = if (reasoningOptions.isNotEmpty()) reasoningOptions else other.reasoningOptions,
    )
}
