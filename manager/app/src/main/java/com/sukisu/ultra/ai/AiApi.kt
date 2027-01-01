package com.sukisu.ultra.ai

import com.sukisu.ultra.ui.util.sharedOkHttpBuilder
import android.util.Log
import java.io.ByteArrayInputStream
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URI
import java.security.KeyStore
import java.security.cert.CertificateException
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.Base64
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.util.concurrent.TimeUnit

@kotlinx.serialization.Serializable
data class AiToolCall(
    val id: String = "",
    val name: String = "",
    /** JSON object encoded as a string, provider-neutral. */
    val arguments: String = "{}",
)

/** Provider-neutral chat message used while building a request. */
data class AiApiMessage(
    val role: String,
    val content: String = "",
    /**
     * 仅 `role == "user"` 的消息会真正带图；assistant / tool / system 的图片会被忽略，
     * 因为 OpenAI 不接受 assistant 消息里混图片。
     */
    val images: List<AiImage> = emptyList(),
    /** 任意文件附件；Anthropic 用 document block，其他供应商降级为文本 data URI。 */
    val files: List<AiFileAttachment> = emptyList(),
    val toolCalls: List<AiToolCall> = emptyList(),
    val toolCallId: String? = null,
    val toolName: String? = null,
)

/** One inline image attached to a user message. Encoded as base64 without the data-URL prefix. */
data class AiImage(val mimeType: String, val base64: String)

/** One arbitrary file attached to a user message. Base64 has no data-URL prefix. */
data class AiFileAttachment(
    val name: String,
    val mimeType: String,
    val base64: String,
    /** 解码后的原始字节数，用来和 UI 的 10 MB 上限统一口径；旧调用方默认 0。 */
    val sizeBytes: Long = 0,
)

data class AiToolSpec(
    val name: String,
    val description: String,
    val parameters: JsonObject,
)

data class AiCompletion(
    val text: String,
    val toolCalls: List<AiToolCall> = emptyList(),
    val finishReason: String? = null,
    /** Provider reasoning/thinking stream, when the model exposes one. */
    val reasoning: String = "",
    /** Token accounting reported by the provider. Null when it sent none. */
    val usage: AiUsage? = null,
    /**
     * 是否真的按流式逐帧解析（SSE / NDJSON）。
     * 非流式响应会一次性把整段正文交给 onDelta，那一刻不是首 token，
     * 不能拿它当起点去算生成速度（否则会得到几十万 tok/s 的假速度）。
     */
    val streamed: Boolean = false,
    /**
     * 流式响应是否正常收到结束标记（OpenAI `[DONE]` 或 finish_reason、Anthropic `message_stop`、
     * Ollama `done: true`）。连接中途断开、响应提前结束时为 false；非流式响应恒为 true。
     * 上下文压缩依赖它判断摘要是否完整，避免把半截摘要当成完整历史。
     */
    val streamComplete: Boolean = true,
)

/** Normalised token accounting across OpenAI, Anthropic and Ollama. */
@Serializable
data class AiUsage(
    val inputTokens: Int = 0,
    val outputTokens: Int = 0,
    val cachedTokens: Int = 0,
    /**
     * 服务端是否真的上报了缓存命中字段：true=上报了（哪怕值是 0），false=完全没报，null=旧版本记录未保存。
     *
     * 有些渠道只返回 prompt/completion/total（例如经 MagPie 转发的 mclaw），完全不报
     * cached 字段；这时不能当成「命中率 0%」，只能显示未上报。
     * 会话 JSON 开了 encodeDefaults，新记录一定会写入这个字段；旧记录缺省为 null，
     * 由 [cacheHitKnown] 按 cachedTokens > 0 兜底判断。
     */
    val cacheReported: Boolean? = null,
    val reasoningTokens: Int = 0,
    val totalTokens: Int = 0,
    /** 最后一次请求的实际 prompt token；多轮工具调用时它不等于累计 inputTokens。 */
    val contextInputTokens: Int = 0,
    /** 最后一次请求的上下文构成，按字符数估算后归一化到 contextInputTokens。 */
    val contextParts: AiContextParts? = null,
) {
    /** 缓存命中率是否可信：服务端上报过缓存字段，或旧记录里已经记到了大于 0 的命中数。 */
    val cacheHitKnown: Boolean get() = cacheReported ?: (cachedTokens > 0)
}

/**
 * 一次请求的上下文构成。API 只给 prompt 总 token，细分项由本地按字符数估算，
 * 再按真实总 token 归一化，所以各项之和等于 contextInputTokens。
 */
@Serializable
data class AiContextParts(
    val system: Int = 0,
    val tools: Int = 0,
    val history: Int = 0,
    val toolResults: Int = 0,
    val user: Int = 0,
) {
    val total: Int get() = system + tools + history + toolResults + user

    /**
     * 按目标 token 数等比缩放。历史会话可能只存了字符估算值，或某轮请求没有
     * 真实 prompt token，展示时统一压到当前上下文总量，避免图例之和大于总数。
     */
    fun scaledTo(target: Int): AiContextParts {
        if (target <= 0 || total <= 0 || total == target) return this
        val values = listOf(system, tools, history, toolResults, user)
        var assigned = 0
        val scaled = values.mapIndexed { index, value ->
            if (index == values.lastIndex) {
                (target - assigned).coerceAtLeast(0)
            } else {
                (value.toLong() * target / total).toInt().coerceAtLeast(0).also { assigned += it }
            }
        }
        return AiContextParts(scaled[0], scaled[1], scaled[2], scaled[3], scaled[4])
    }
}

class AiApiException(message: String, val statusCode: Int? = null) : Exception(message)

/**
 * One client for the three wire formats local models commonly expose. Requests
 * are built provider-neutral and serialized into:
 *
 * - OpenAI chat completions (`/v1/chat/completions`)
 * - Ollama chat (`/api/chat`)
 * - Anthropic messages (`/v1/messages`)
 *
 * A full endpoint may be entered instead of a base address; see
 * [AiConfig.resolvedEndpoint].
 */
object AiApiClient {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val mediaType = "application/json; charset=utf-8".toMediaType()

    private const val LOG_TAG = "AiApi"

    /** 单条消息最多携带的图片数量（超出部分丢弃）。 */
    private const val MAX_IMAGES_PER_MESSAGE = 5

    /** 单张图片 base64 的长度上限；base64 全是 ASCII，字符数即字节数。 */
    private const val MAX_IMAGE_BASE64_BYTES = 4 * 1024 * 1024

    /** 单条消息最多携带的文件数量；原始文件上限与 UI 保持一致。 */
    private const val MAX_FILES_PER_MESSAGE = 5
    private const val MAX_FILE_BYTES = 10 * 1024 * 1024
    private const val MAX_FILE_BASE64_BYTES = 4 * ((MAX_FILE_BYTES + 2) / 3)
    /** 工具不可用时文本附件的兜底内联上限（字符）；避免把长文本整个塞进 prompt。 */
    private const val MAX_TEXT_FILE_CHARS = 8 * 1024

    private val defaultClient = sharedOkHttpBuilder()
        .connectTimeout(20, TimeUnit.SECONDS)
        // Local models can think for a long time before the first token. Do not
        // abort a valid generation on an arbitrary read timeout; Stop still
        // cancels the underlying OkHttp call.
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .callTimeout(0, TimeUnit.MILLISECONDS)
        .build()

    /** Expert mode timeouts produce one client per distinct combination. */
    private val clientCache = ConcurrentHashMap<String, OkHttpClient>()

    suspend fun complete(
        config: AiConfig,
        messages: List<AiApiMessage>,
        tools: List<AiToolSpec> = emptyList(),
        useTools: Boolean = tools.isNotEmpty(),
        maxTokens: Int = 4096,
        onDelta: (String) -> Unit = {},
        onReasoning: (String) -> Unit = {},
        modelIdOverride: String? = null,
        /**
         * 流式过程中第一次收到工具调用增量（OpenAI 的 tool_calls / function_call、
         * Anthropic 的 tool_use 块、Ollama 的 tool_calls）时回调。
         * 只用来给「首 token」打点：只回工具调用、不输出正文的轮次，
         * 否则拿不到首字时刻，TTFT 会被记成整轮耗时、速度也会缺分母。
         */
        onToolCallDelta: () -> Unit = {},
    ): AiCompletion {
        // 所有请求统一从多供应商配置里解析当前生效的 endpoint/key/model，
        // 不再直接读 config.endpoint/config.model（否则切换供应商后仍打旧地址）。
        val resolved = AiSettings.resolveActiveProvider(config, modelIdOverride)
        require(resolved.endpoint.isNotBlank()) { "API address is empty" }
        require(resolved.modelId.isNotBlank()) { "Model name is empty" }
        val url = AiSettings.chatEndpointOf(resolved)
        require(url.isNotBlank()) { "API address is invalid" }
        val options = config.advancedOptions()
        // 记录本轮是否已经产出过增量文本/推理内容：流读取阶段出错时，
        // 只有尚未产出任何增量才允许重试，避免把同一段内容重复拼接。
        val progress = RunProgress()
        val trackedDelta: (String) -> Unit = { progress.mark(); onDelta(it) }
        val trackedReasoning: (String) -> Unit = { progress.mark(); onReasoning(it) }
        return when (resolved.format) {
            AiProviderFormat.OLLAMA ->
                ollama(config, resolved, options, url, messages, tools, useTools, maxTokens, trackedDelta, trackedReasoning, onToolCallDelta, progress)
            AiProviderFormat.ANTHROPIC ->
                anthropic(config, resolved, options, url, messages, tools, useTools, maxTokens, trackedDelta, trackedReasoning, onToolCallDelta, progress)
            AiProviderFormat.OPENAI, AiProviderFormat.AUTO ->
                openAi(config, resolved, options, url, messages, tools, useTools, maxTokens, trackedDelta, trackedReasoning, onToolCallDelta, progress)
        }
    }

    /** Sends a tiny request so the user can validate the address/key/model. */
    suspend fun test(config: AiConfig): String {
        val probe = config.copy(
            streaming = false,
            toolCalling = false,
            thinkingMode = AiThinkingMode.AUTO,
        )
        val completion = complete(
            config = probe,
            messages = listOf(AiApiMessage("user", "Reply with the single word OK.")),
            tools = emptyList(),
            useTools = false,
            maxTokens = 64,
        )
        return completion.text.trim().take(160).ifBlank { "OK" }
    }

    /**
     * Fetches model ids from the configured endpoint. Supports OpenAI-compatible
     * `/models`, Ollama `/api/tags`, and Anthropic `/v1/models`.
     */
    suspend fun fetchModels(config: AiConfig): List<AiModelInfo> {
        val resolved = AiSettings.resolveActiveProvider(config)
        require(resolved.endpoint.isNotBlank()) { "API address is empty" }
        val format = resolved.format
        val chatUrl = AiSettings.chatEndpointOf(resolved)
        val url = when (format) {
            AiProviderFormat.OPENAI, AiProviderFormat.AUTO ->
                chatUrl.removeSuffix("/chat/completions") + "/models"
            AiProviderFormat.OLLAMA ->
                chatUrl.removeSuffix("/api/chat") + "/api/tags"
            AiProviderFormat.ANTHROPIC ->
                chatUrl.removeSuffix("/messages") + "/models"
        }
        val builder = Request.Builder().url(url).get()
        val key = resolved.apiKey
        if (key.isNotEmpty()) {
            when (format) {
                AiProviderFormat.ANTHROPIC -> builder.header("x-api-key", key)
                AiProviderFormat.OPENAI, AiProviderFormat.AUTO ->
                    if (url.contains("openai.azure.com", true)) {
                        builder.header("api-key", key)
                    } else {
                        builder.header("Authorization", "Bearer $key")
                    }
                AiProviderFormat.OLLAMA -> builder.header("Authorization", "Bearer $key")
            }
        }
        if (format == AiProviderFormat.ANTHROPIC) {
            builder.header("anthropic-version", "2023-06-01")
        }
        applyCustomHeaders(builder, config)
        return withCall(builder.build(), config, RunProgress()) { response ->
            val root = runCatching {
                json.parseToJsonElement(response.readBodyText()) as? JsonObject
            }.getOrNull() ?: throw AiApiException("Unexpected model list response")
            root["error"]?.let { throw AiApiException(it.errorText(), it.errorStatusCode()) }
            val array = when (format) {
                AiProviderFormat.OLLAMA -> root.arr("models")
                else -> root.arr("data")
            } ?: throw AiApiException("Model list has no data")
            array.mapNotNull { element -> parseModelInfo(element, format) }
                .distinctBy { it.id }
                .sortedBy { it.id }
        }
    }

    /** 解析单个模型条目，尽量保留 /v1/models 已给出的能力字段。 */
    private fun parseModelInfo(element: JsonElement, format: AiProviderFormat): AiModelInfo? {
        if (element is JsonPrimitive) {
            val id = element.contentOrNull?.trim().orEmpty()
            return AiModelInfo(id = id).takeIf { it.id.isNotEmpty() }
        }
        val obj = element as? JsonObject ?: return null
        val id = (obj.str("id") ?: obj.str("name") ?: obj.str("model")
            ?: obj.str("model_id"))?.takeIf { it.isNotBlank() } ?: return null
        // owned_by 是新网关给出的真实服务来源；magpie_label 只在带来源后缀时兜底。
        val magpieLabel = obj.str("magpie_label")
        val labelProvider = magpieLabel?.takeIf { it.contains(" · ") }
            ?.substringAfterLast(" · ")
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
        val modelProvider = obj.str("owned_by")?.trim()?.takeIf { it.isNotEmpty() }
            ?: labelProvider.orEmpty()
        if (format != AiProviderFormat.OPENAI && format != AiProviderFormat.AUTO) {
            return AiModelInfo(id = id, name = obj.str("displayName") ?: id, provider = modelProvider)
        }
        val modalities = obj.obj("modalities")
        val inputModalities = modalities?.arr("input")
            ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
            ?: emptyList()
        val levelsFromObjects = obj.arr("supported_reasoning_levels")
            ?.mapNotNull { level -> (level as? JsonObject)?.str("effort") }
            ?: emptyList()
        val levelsFromStrings = obj.arr("reasoning_levels")
            ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
            ?: emptyList()
        val levels = (levelsFromObjects + levelsFromStrings)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
        val supportedParameters = obj.arr("supported_parameters")
            ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
            ?: emptyList()
        val explicitReasoning = obj.bool("reasoning")
        val reasoningParam = supportedParameters.any {
            it.equals("reasoning", ignoreCase = true) || it.equals("reasoning_effort", ignoreCase = true)
        }
        val reasoningFlag = explicitReasoning ?: reasoningParam
        val options = levels.takeIf { it.isNotEmpty() }
            ?.let { listOf(AiReasoningOption(type = "effort", values = it)) }
            ?: emptyList()
        return AiModelInfo(
            id = id,
            name = obj.str("display_name") ?: obj.str("magpie_label")
                ?: obj.str("displayName") ?: obj.str("name") ?: id,
            provider = modelProvider,
            contextWindow = listOf("context_window", "context_length", "max_input_tokens")
                .mapNotNull { key -> obj.int(key) }
                .firstOrNull { it > 0 } ?: 0,
            maxOutput = obj.int("max_output_tokens")?.takeIf { it > 0 } ?: 0,
            reasoning = reasoningFlag,
            reasoningKnown = explicitReasoning != null || reasoningParam,
            supportsImages = inputModalities.any { it.equals("image", ignoreCase = true) },
            imagesKnown = modalities?.arr("input") != null,
            reasoningOptions = options,
        )
    }

    /**
     * OpenAI 兼容接口在「自动」档下的服务商补充参数（参考 RikkaHub 的适配）。
     * 默认不写字段，让模型/服务端用自己的默认推理策略；只有确实需要显式
     * 开启思考开关的服务商才补充对应字段。返回 null 表示保持不发送。
     */
    internal fun openAiAutoReasoningPatch(host: String): JsonObject? {
        val h = host.trim().lowercase()
        return when {
            h == "openrouter.ai" || h.endsWith(".openrouter.ai") -> buildJsonObject {
                putJsonObject("reasoning") { put("enabled", true) }
            }

            h == "api.deepseek.com" || h.endsWith(".deepseek.com") -> buildJsonObject {
                putJsonObject("thinking") { put("type", "enabled") }
            }

            h == "ark.cn-beijing.volces.com" || (h.startsWith("ark.") && h.endsWith(".volces.com")) ->
                buildJsonObject { putJsonObject("thinking") { put("type", "enabled") } }

            h == "api.moonshot.cn" || h == "api.moonshot.ai" ->
                buildJsonObject { putJsonObject("thinking") { put("type", "enabled") } }

            h == "open.bigmodel.cn" ->
                buildJsonObject { putJsonObject("thinking") { put("type", "enabled") } }

            h == "api.xiaomimimo.com" || h == "token-plan-cn.xiaomimimo.com" ->
                buildJsonObject { putJsonObject("thinking") { put("type", "enabled") } }

            h == "chat.intern-ai.org.cn" ->
                buildJsonObject { put("thinking_mode", true) }

            h == "api.siliconflow.cn" || h == "aiping.cn" || h.endsWith(".aiping.cn") ->
                buildJsonObject { put("enable_thinking", true) }

            else -> null
        }
    }

    // ------------------------------------------------------------------ OpenAI

    private suspend fun openAi(
        config: AiConfig,
        resolved: ResolvedProvider,
        options: AiAdvancedOptions,
        url: String,
        messages: List<AiApiMessage>,
        tools: List<AiToolSpec>,
        useTools: Boolean,
        maxTokens: Int,
        onDelta: (String) -> Unit,
        onReasoning: (String) -> Unit,
        onToolCallDelta: () -> Unit,
        progress: RunProgress,
    ): AiCompletion {
        // 模型明确不支持推理时不带 reasoning_effort，避免网关 400。
        val thinkingMode = if (resolved.supportsReasoning) config.thinkingMode else AiThinkingMode.AUTO
        // 只有本次请求真的带上 read_attachment 工具时，长文本附件才用「预览 + 工具提示」；
        // 否则模型看得到工具提示却无法调用，只能拿到 1000 字预览（比旧版 8K 截断还少）。
        val canReadAttachments = useTools && tools.any { it.name == AiAttachmentReader.TOOL_NAME }
        val payload = buildJsonObject {
            put("model", resolved.modelId)
            put("messages", openAiMessages(messages, canReadAttachments))
            put("stream", config.streaming)
            // 流式请求要让服务端在最后一帧带上 usage，否则气泡下方没有 token 用量可显示。
            if (config.streaming) {
                putJsonObject("stream_options") { put("include_usage", true) }
            }
            put("temperature", if (config.advancedMode) options.temperature else config.temperature)
            // o1/o3/o4 等推理模型只接受 max_completion_tokens；其余模型保持 max_tokens。
            put(if (isOSeriesModel(resolved.modelId)) "max_completion_tokens" else "max_tokens", maxTokens)
            // 优先使用模型声明的真实档位名，保留 xhigh 等别名。
            // 只有模型没有声明任何 effort 档位时才使用通用映射，避免向只有 xhigh 的网关发送 none。
            val effortOption = resolved.model?.reasoningOptions
                ?.firstOrNull { it.type.equals("effort", ignoreCase = true) }
            val resolvedEffort = effortOption?.resolveEffort(thinkingMode)
                ?: if (effortOption?.values.isNullOrEmpty()) thinkingMode.wireEffort() else null
            if (resolvedEffort != null) {
                put("reasoning_effort", resolvedEffort)
            }
            // 自动档在部分服务商需要显式打开思考开关（对齐 RikkaHub）；仅在
            // 模型已知支持推理时发送，避免给普通聊天模型带上不认识的参数。
            if (resolved.supportsReasoning && config.thinkingMode == AiThinkingMode.AUTO &&
                resolved.model?.reasoning == true
            ) {
                val host = runCatching { URI(url).host }.getOrNull().orEmpty().lowercase()
                openAiAutoReasoningPatch(host)?.forEach { (key, value) -> put(key, value) }
            }
            if (config.advancedMode) {
                put("top_p", options.topP)
                put("frequency_penalty", options.frequencyPenalty)
                put("presence_penalty", options.presencePenalty)
                if (options.seed >= 0) put("seed", options.seed)
                if (options.stop.isNotEmpty()) {
                    putJsonArray("stop") { options.stop.forEach { add(it) } }
                }
            }
            if (useTools) {
                putJsonArray("tools") { tools.forEach { add(it.toOpenAiJson()) } }
                put("tool_choice", "auto")
                if (config.advancedMode) put("parallel_tool_calls", options.parallelToolCalls)
            }
        }.mergeExtraBody(config, options)
        val request = request(url, config, resolved, payload)
        return withCall(request, config, progress) { response ->
            val contentType = response.header("Content-Type").orEmpty()
            val readLine = response.readLineSupplier()
            if (config.streaming && contentType.contains("event-stream", ignoreCase = true)) {
                parseOpenAiStream(readLine, onDelta, onReasoning, onToolCallDelta)
            } else if (config.streaming && contentType.contains("ndjson", ignoreCase = true)) {
                // Some gateways stream plain JSON objects one per line.
                parseOpenAiNdjson(readLine, onDelta, onReasoning, onToolCallDelta)
            } else {
                val body = response.readBodyText()
                if (config.streaming && body.trimStart().startsWith("data:")) {
                    // Some proxies omit or mislabel the SSE content type.
                    // 整段 body 已经一次读完，逐行解析只是补拆帧，不是真的边收边吐，
                    // 所以标记为非流式，避免把解析耗时的几毫秒当成生成耗时算出假速度。
                    parseOpenAiStream(body.lineSupplier(), onDelta, onReasoning, onToolCallDelta)
                        .copy(streamed = false)
                } else {
                    parseOpenAiBody(body, onDelta, onReasoning)
                }
            }
        }
    }

    private fun parseOpenAiStream(
        readLine: () -> String?,
        onDelta: (String) -> Unit,
        onReasoning: (String) -> Unit,
        onToolCallDelta: () -> Unit = {},
    ): AiCompletion {
        val text = StringBuilder()
        val reasoning = StringBuilder()
        val calls = sortedMapOf<Int, MutableToolCall>()
        var finishReason: String? = null
        var usage: AiUsage? = null
        val faults = SseFaults()
        val accumulator = SseAccumulator()
        var sawDone = false
        var line = readLine()
        while (line != null) {
            accumulator.feed(line) { payload ->
                when {
                    payload.isEmpty() -> Unit
                    payload == "[DONE]" -> sawDone = true
                    else -> parseOpenAiChunk(payload, text, calls, onDelta, reasoning, onReasoning, faults, onToolCallDelta) {
                        usage = it
                    }?.let { finishReason = it }
                }
            }
            line = readLine()
        }
        return AiCompletion(
            text = text.toString(),
            toolCalls = calls.values.map { it.toToolCall() },
            finishReason = finishReason,
            reasoning = reasoning.toString(),
            usage = usage,
            streamed = true,
            // 部分网关只发 `[DONE]` 不带 finish_reason，收到 `[DONE]` 也算正常结束；
            // 两者都没见到就是响应提前断了。
            streamComplete = sawDone || finishReason != null,
        )
    }

    private fun parseOpenAiNdjson(
        readLine: () -> String?,
        onDelta: (String) -> Unit,
        onReasoning: (String) -> Unit,
        onToolCallDelta: () -> Unit = {},
    ): AiCompletion {
        val text = StringBuilder()
        val reasoning = StringBuilder()
        val calls = sortedMapOf<Int, MutableToolCall>()
        var finishReason: String? = null
        var usage: AiUsage? = null
        val faults = SseFaults()
        var line = readLine()
        while (line != null) {
            if (line.isNotBlank()) {
                parseOpenAiChunk(line.trim(), text, calls, onDelta, reasoning, onReasoning, faults, onToolCallDelta) {
                    usage = it
                }?.let { finishReason = it }
            }
            line = readLine()
        }
        return AiCompletion(
            text = text.toString(),
            toolCalls = calls.values.map { it.toToolCall() },
            finishReason = finishReason,
            reasoning = reasoning.toString(),
            usage = usage,
            streamed = true,
            streamComplete = finishReason != null,
        )
    }

    private fun parseOpenAiChunk(
        raw: String,
        text: StringBuilder,
        calls: MutableMap<Int, MutableToolCall>,
        onDelta: (String) -> Unit,
        reasoning: StringBuilder,
        onReasoning: (String) -> Unit,
        faults: SseFaults,
        onToolCallDelta: () -> Unit = {},
        onUsage: (AiUsage) -> Unit,
    ): String? {
        val root = runCatching { json.parseToJsonElement(raw) as? JsonObject }.getOrNull() ?: run {
            faults.record(raw)
            return null
        }
        root["error"]?.let { throw AiApiException(it.errorText(), it.errorStatusCode()) }
        root.obj("usage")?.toOpenAiUsage()?.let(onUsage)
        val choice = root.arr("choices")?.firstOrNull() as? JsonObject ?: return null
        val delta = (choice["delta"] as? JsonObject) ?: (choice["message"] as? JsonObject)
        if (delta != null) {
            val content = delta["content"]
            if (content != null && content !is JsonNull) {
                val chunk = content.textContent()
                if (chunk.isNotEmpty()) {
                    text.append(chunk)
                    onDelta(chunk)
                }
            }
            // OpenAI o-series / DeepSeek / vLLM gateways use one of these two keys.
            val reasoningChunk = delta.str("reasoning_content") ?: delta.str("reasoning")
            if (!reasoningChunk.isNullOrEmpty()) {
                reasoning.append(reasoningChunk)
                onReasoning(reasoningChunk)
            }
            delta.arr("tool_calls")?.takeIf { it.isNotEmpty() }?.let { toolCalls ->
                // 只回工具调用、没有正文的轮次，第一帧 tool_calls 就是首 token。
                onToolCallDelta()
                toolCalls.forEach { element ->
                    val call = element as? JsonObject ?: return@forEach
                    val index = call.int("index") ?: 0
                    val acc = calls.getOrPut(index) { MutableToolCall() }
                    call.str("id")?.takeIf { it.isNotBlank() }?.let { acc.id = it }
                    (call["function"] as? JsonObject)?.let { fn ->
                        fn.str("name")?.takeIf { it.isNotBlank() }?.let { name ->
                            if (acc.name.isBlank()) acc.name = name
                        }
                        val argsChunk = when (val args = fn["arguments"]) {
                            null, is JsonNull -> ""
                            is JsonPrimitive -> args.contentOrNull.orEmpty()
                            else -> args.toString()
                        }
                        if (argsChunk.isNotEmpty()) acc.arguments.append(argsChunk)
                    }
                }
            }
            // Legacy single function_call shape.
            (delta["function_call"] as? JsonObject)?.let { fn ->
                onToolCallDelta()
                val acc = calls.getOrPut(0) { MutableToolCall() }
                fn.str("name")?.takeIf { it.isNotBlank() }?.let { if (acc.name.isBlank()) acc.name = it }
                val argsChunk = when (val args = fn["arguments"]) {
                    null, is JsonNull -> ""
                    is JsonPrimitive -> args.contentOrNull.orEmpty()
                    else -> args.toString()
                }
                if (argsChunk.isNotEmpty()) acc.arguments.append(argsChunk)
            }
        }
        return choice.str("finish_reason")
    }

    private fun parseOpenAiBody(
        body: String,
        onDelta: (String) -> Unit,
        onReasoning: (String) -> Unit,
    ): AiCompletion {
        if (body.isBlank()) return AiCompletion("")
        val root = runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull()
            ?: throw AiApiException("Unexpected response: ${body.take(300)}")
        root["error"]?.let { throw AiApiException(it.errorText(), it.errorStatusCode()) }
        val choice = root.arr("choices")?.firstOrNull() as? JsonObject
            ?: throw AiApiException("No choices in response: ${body.take(300)}")
        val message = choice["message"] as? JsonObject
        val text = message?.get("content")?.textContent().orEmpty()
        if (text.isNotEmpty()) onDelta(text)
        val reasoning = message?.str("reasoning_content") ?: message?.str("reasoning").orEmpty()
        if (reasoning.isNotEmpty()) onReasoning(reasoning)
        val calls = mutableListOf<AiToolCall>()
        message?.arr("tool_calls")?.forEachIndexed { index, element ->
            val call = element as? JsonObject ?: return@forEachIndexed
            val fn = call["function"] as? JsonObject
            calls += AiToolCall(
                id = call.str("id")?.takeIf { it.isNotBlank() } ?: "call_$index",
                name = fn?.str("name").orEmpty(),
                arguments = fn?.argumentsString() ?: "{}",
            )
        }
        message?.obj("function_call")?.let { fn ->
            calls += AiToolCall(
                id = "call_0",
                name = fn.str("name").orEmpty(),
                arguments = fn.argumentsString(),
            )
        }
        return AiCompletion(
            text = text,
            toolCalls = calls.filter { it.name.isNotBlank() },
            finishReason = choice.str("finish_reason"),
            reasoning = reasoning,
            usage = root.obj("usage")?.toOpenAiUsage(),
        )
    }

    private fun openAiMessages(
        messages: List<AiApiMessage>,
        readAttachmentToolAvailable: Boolean,
    ): JsonArray = buildJsonArray {
        messages.forEach { message ->
            addJsonObject {
                put("role", message.role)
                when {
                    message.role == "tool" -> {
                        put("tool_call_id", message.toolCallId.orEmpty())
                        put("content", message.content)
                    }

                    message.toolCalls.isNotEmpty() -> {
                        if (message.content.isBlank()) put("content", JsonNull) else put("content", message.content)
                        putJsonArray("tool_calls") {
                            message.toolCalls.forEach { call ->
                                addJsonObject {
                                    put("id", call.id)
                                    put("type", "function")
                                    putJsonObject("function") {
                                        put("name", call.name)
                                        put("arguments", call.arguments)
                                    }
                                }
                            }
                        }
                    }

                    else -> {
                        val images = message.usableImages()
                        val files = message.usableFiles()
                        val text = buildString {
                            append(message.content)
                            if (files.isNotEmpty()) {
                                append("\n\n")
                                append(files.fileDataUriText(readAttachmentToolAvailable))
                            }
                        }
                        if (images.isEmpty() && files.isEmpty()) {
                            put("content", message.content)
                        } else {
                            put("content", openAiContentParts(text, images))
                        }
                    }
                }
            }
        }
    }

    /** OpenAI 多模态 content 数组：`[{"type":"text",...},{"type":"image_url",...}]`。 */
    private fun openAiContentParts(content: String, images: List<AiImage>): JsonArray = buildJsonArray {
        if (content.isNotEmpty()) {
            addJsonObject {
                put("type", "text")
                put("text", content)
            }
        }
        images.forEach { image ->
            addJsonObject {
                put("type", "image_url")
                putJsonObject("image_url") {
                    put("url", "data:${image.mimeType};base64,${image.base64}")
                }
            }
        }
    }

    // ------------------------------------------------------------------ Ollama

    private suspend fun ollama(
        config: AiConfig,
        resolved: ResolvedProvider,
        options: AiAdvancedOptions,
        url: String,
        messages: List<AiApiMessage>,
        tools: List<AiToolSpec>,
        useTools: Boolean,
        maxTokens: Int,
        onDelta: (String) -> Unit,
        onReasoning: (String) -> Unit,
        onToolCallDelta: () -> Unit,
        progress: RunProgress,
    ): AiCompletion {
        val thinkingMode = if (resolved.supportsReasoning) config.thinkingMode else AiThinkingMode.AUTO
        val canReadAttachments = useTools && tools.any { it.name == AiAttachmentReader.TOOL_NAME }
        val payload = buildJsonObject {
            put("model", resolved.modelId)
            put("messages", buildJsonArray {
                messages.forEach { message ->
                    addJsonObject {
                        put("role", message.role)
                        val files = message.usableFiles()
                        put(
                            "content",
                            if (files.isEmpty()) message.content else buildString {
                                append(message.content)
                                append("\n\n")
                                append(files.fileDataUriText(canReadAttachments))
                            },
                        )
                        // Ollama 的 images 只接受裸 base64：不带 data: 前缀、也不带 mime，
                        // 且只对 user 消息生效。
                        val images = message.usableImages()
                        if (images.isNotEmpty()) {
                            putJsonArray("images") { images.forEach { add(it.base64) } }
                        }
                        if (!message.toolName.isNullOrBlank()) put("tool_name", message.toolName)
                        if (message.toolCalls.isNotEmpty()) {
                            putJsonArray("tool_calls") {
                                message.toolCalls.forEach { call ->
                                    addJsonObject {
                                        putJsonObject("function") {
                                            put("name", call.name)
                                            put("arguments", parseArguments(call.arguments))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            })
            put("stream", config.streaming)
            putJsonObject("options") {
                put("temperature", if (config.advancedMode) options.temperature else config.temperature)
                put("num_predict", maxTokens)
                if (config.advancedMode) {
                    put("top_p", options.topP)
                    put("frequency_penalty", options.frequencyPenalty)
                    put("presence_penalty", options.presencePenalty)
                    if (options.seed >= 0) put("seed", options.seed)
                    if (options.stop.isNotEmpty()) {
                        putJsonArray("stop") { options.stop.forEach { add(it) } }
                    }
                }
            }
            when (thinkingMode) {
                AiThinkingMode.OFF -> put("think", false)
                AiThinkingMode.LOW -> put("think", "low")
                AiThinkingMode.MEDIUM -> put("think", "medium")
                AiThinkingMode.HIGH -> put("think", "high")
                AiThinkingMode.AUTO -> Unit
            }
            if (useTools) {
                putJsonArray("tools") { tools.forEach { add(it.toOllamaJson()) } }
            }
        }.mergeExtraBody(config, options)
        val request = request(url, config, resolved, payload)
        return withCall(request, config, progress) { response ->
            val readLine = response.readLineSupplier()
            if (config.streaming) {
                parseOllamaStream(readLine, onDelta, onReasoning, onToolCallDelta)
            } else {
                parseOllamaBody(response.readBodyText(), onDelta, onReasoning)
            }
        }
    }

    private fun parseOllamaStream(
        readLine: () -> String?,
        onDelta: (String) -> Unit,
        onReasoning: (String) -> Unit,
        onToolCallDelta: () -> Unit = {},
    ): AiCompletion {
        val text = StringBuilder()
        val reasoning = StringBuilder()
        val calls = sortedMapOf<Int, MutableToolCall>()
        var usage: AiUsage? = null
        var sawDone = false
        var doneReason: String? = null
        var line = readLine()
        while (line != null) {
            if (line.isNotBlank()) {
                val root = runCatching { json.parseToJsonElement(line) as? JsonObject }.getOrNull()
                if (root != null) {
                    root["error"]?.let { throw AiApiException(it.errorText(), it.errorStatusCode()) }
                    val message = root["message"] as? JsonObject
                    val chunk = message?.str("content").orEmpty()
                    if (chunk.isNotEmpty()) {
                        text.append(chunk)
                        onDelta(chunk)
                    }
                    val thinking = message?.str("thinking").orEmpty()
                    if (thinking.isNotEmpty()) {
                        reasoning.append(thinking)
                        onReasoning(thinking)
                    }
                    message?.arr("tool_calls")?.takeIf { it.isNotEmpty() }?.let { toolCalls ->
                        onToolCallDelta()
                        toolCalls.forEach { element ->
                            val call = element as? JsonObject ?: return@forEach
                            val fn = call["function"] as? JsonObject ?: return@forEach
                            // 与 OpenAI/Anthropic 路径对齐：按 index（缺失时用工具 id 哈希）累加，
                            // 参数分片用 StringBuilder 拼接，避免残缺/重复调用。
                            val index = call.int("index")
                                ?: call.str("id")?.takeIf { it.isNotBlank() }?.hashCode()
                                ?: 0
                            val acc = calls.getOrPut(index) { MutableToolCall() }
                            call.str("id")?.takeIf { it.isNotBlank() }?.let { acc.id = it }
                            fn.str("name")?.takeIf { it.isNotBlank() }?.let { name ->
                                if (acc.name.isBlank()) acc.name = name
                            }
                            val argsChunk = when (val args = fn["arguments"]) {
                                null, is JsonNull -> ""
                                is JsonPrimitive -> args.contentOrNull.orEmpty()
                                else -> args.toString()
                            }
                            if (argsChunk.isNotEmpty()) acc.arguments.append(argsChunk)
                        }
                    }
                    root.toOllamaUsage()?.let { usage = it }
                    if (root.bool("done") == true) {
                        sawDone = true
                        doneReason = root.str("done_reason")
                        break
                    }
                }
            }
            line = readLine()
        }
        return AiCompletion(
            text = text.toString(),
            toolCalls = calls.values.map { it.toToolCall() }.filter { it.name.isNotBlank() },
            finishReason = doneReason,
            reasoning = reasoning.toString(),
            usage = usage,
            streamed = true,
            streamComplete = sawDone,
        )
    }

    private fun parseOllamaBody(
        body: String,
        onDelta: (String) -> Unit,
        onReasoning: (String) -> Unit,
    ): AiCompletion {
        val root = runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull()
            ?: throw AiApiException("Unexpected response: ${body.take(300)}")
        root["error"]?.let { throw AiApiException(it.errorText(), it.errorStatusCode()) }
        val message = root["message"] as? JsonObject
            ?: throw AiApiException("No message in response: ${body.take(300)}")
        val text = message.str("content").orEmpty()
        if (text.isNotEmpty()) onDelta(text)
        val reasoning = message.str("thinking").orEmpty()
        if (reasoning.isNotEmpty()) onReasoning(reasoning)
        val calls = mutableListOf<AiToolCall>()
        message.arr("tool_calls")?.forEachIndexed { index, element ->
            val call = element as? JsonObject ?: return@forEachIndexed
            val fn = call.obj("function") ?: return@forEachIndexed
            val name = fn.str("name").orEmpty()
            if (name.isNotBlank()) {
                calls += AiToolCall(
                    id = call.str("id")?.takeIf { it.isNotBlank() } ?: "tool_$index",
                    name = name,
                    arguments = fn["arguments"]?.toString() ?: "{}",
                )
            }
        }
        return AiCompletion(
            text = text,
            toolCalls = calls,
            finishReason = root.str("done_reason"),
            reasoning = reasoning,
            usage = root.toOllamaUsage(),
        )
    }

    // --------------------------------------------------------------- Anthropic

    private suspend fun anthropic(
        config: AiConfig,
        resolved: ResolvedProvider,
        options: AiAdvancedOptions,
        url: String,
        messages: List<AiApiMessage>,
        tools: List<AiToolSpec>,
        useTools: Boolean,
        maxTokens: Int,
        onDelta: (String) -> Unit,
        onReasoning: (String) -> Unit,
        onToolCallDelta: () -> Unit,
        progress: RunProgress,
    ): AiCompletion {
        val system = messages.filter { it.role == "system" }
            .joinToString("\n\n") { it.content }
            .ifBlank { null }
        val supportsReasoning = resolved.supportsReasoning
        val thinkingMode = config.thinkingMode
        val canReadAttachments = useTools && tools.any { it.name == AiAttachmentReader.TOOL_NAME }
        val payload = buildJsonObject {
            put("model", resolved.modelId)
            put("max_tokens", maxTokens)
            put("temperature", if (config.advancedMode) options.temperature else config.temperature)
            if (system != null) put("system", system)
            put("messages", anthropicMessages(messages, canReadAttachments))
            if (supportsReasoning) {
                if (supportsAdaptiveClaudeThinking(resolved.modelId)) {
                    // 新 Claude：AUTO 开启 adaptive（由模型按难度决定是否/思考多深），
                    // 低/中/高通过 output_config.effort 控制，不再使用已废弃的 budget_tokens。
                    when (thinkingMode) {
                        AiThinkingMode.OFF -> putJsonObject("thinking") {
                            put("type", "disabled")
                        }

                        AiThinkingMode.AUTO -> putJsonObject("thinking") {
                            put("type", "adaptive")
                            put("display", "summarized")
                        }

                        AiThinkingMode.LOW, AiThinkingMode.MEDIUM, AiThinkingMode.HIGH -> {
                            putJsonObject("thinking") {
                                put("type", "adaptive")
                                put("display", "summarized")
                            }
                            putJsonObject("output_config") {
                                put("effort", thinkingMode.wireEffort().orEmpty())
                            }
                        }
                    }
                } else {
                    // 旧 Claude（4.5 及更早）只支持手动思考与 budget_tokens。
                    when (thinkingMode) {
                        AiThinkingMode.LOW -> putJsonObject("thinking") {
                            put("type", "enabled")
                            put("budget_tokens", 1024)
                        }

                        AiThinkingMode.MEDIUM -> putJsonObject("thinking") {
                            put("type", "enabled")
                            put("budget_tokens", 2048)
                        }

                        AiThinkingMode.HIGH -> putJsonObject("thinking") {
                            put("type", "enabled")
                            put("budget_tokens", 3072)
                        }

                        // 旧接口没有自适应档，AUTO/OFF 都不发送 thinking，按模型默认。
                        AiThinkingMode.AUTO, AiThinkingMode.OFF -> Unit
                    }
                }
            }
            if (config.streaming) put("stream", true)
            if (config.advancedMode) {
                put("top_p", options.topP)
                if (options.stop.isNotEmpty()) {
                    putJsonArray("stop_sequences") { options.stop.forEach { add(it) } }
                }
            }
            if (useTools) {
                putJsonArray("tools") { tools.forEach { add(it.toAnthropicJson()) } }
            }
        }.mergeExtraBody(config, options)
        val request = request(url, config, resolved, payload).newBuilder()
            .header("anthropic-version", "2023-06-01")
            .build()
        return withCall(request, config, progress) { response ->
            val contentType = response.header("Content-Type").orEmpty()
            if (config.streaming && contentType.contains("event-stream", ignoreCase = true)) {
                parseAnthropicStream(response.readLineSupplier(), onDelta, onReasoning, onToolCallDelta)
            } else {
                val body = response.readBodyText()
                if (config.streaming && (
                        body.trimStart().startsWith("event:") ||
                            body.trimStart().startsWith("data:")
                        )
                ) {
                    // 与 OpenAI 分支一致：整段 body 一次读完再补拆 SSE 帧，不是真流式。
                    parseAnthropicStream(body.lineSupplier(), onDelta, onReasoning, onToolCallDelta)
                        .copy(streamed = false)
                } else {
                    parseAnthropicBody(body, onDelta, onReasoning)
                }
            }
        }
    }

    private fun anthropicMessages(
        messages: List<AiApiMessage>,
        readAttachmentToolAvailable: Boolean,
    ): JsonArray {
        val grouped = mutableListOf<Pair<String, MutableList<JsonObject>>>()
        // 上一条分组是否“封口”：带图消息必须单独成条，既不能并进上一条同 role 消息，
        // 也不再吸收后面同 role 消息的 block。
        var mergeLocked = false
        fun append(role: String, block: JsonObject) {
            val last = grouped.lastOrNull()
            if (!mergeLocked && last != null && last.first == role) {
                last.second.add(block)
            } else {
                grouped.add(role to mutableListOf(block))
            }
            mergeLocked = false
        }
        messages.forEach { message ->
            when (message.role) {
                "system" -> Unit
                "tool" -> append(
                    "user",
                    buildJsonObject {
                        put("type", "tool_result")
                        put("tool_use_id", message.toolCallId.orEmpty())
                        if (message.content.isNotBlank()) put("content", message.content)
                        else put("content", "(no output)")
                    },
                )

                "assistant" -> {
                    if (message.content.isNotBlank()) append("assistant", textBlock(message.content))
                    message.toolCalls.forEach { call ->
                        append(
                            "assistant",
                            buildJsonObject {
                                put("type", "tool_use")
                                put("id", call.id)
                                put("name", call.name)
                                put("input", parseArguments(call.arguments))
                            },
                        )
                    }
                }

                else -> {
                    val images = message.usableImages()
                    val files = message.usableFiles()
                    if (images.isEmpty() && files.isEmpty()) {
                        append("user", textBlock(message.content))
                    } else {
                        // 带附件消息不参与合并，避免附件块和文本块被拆散。
                        val blocks = buildList {
                            images.forEach { add(anthropicImageBlock(it)) }
                            files.forEach { add(anthropicFileBlock(it, readAttachmentToolAvailable)) }
                            if (message.content.isNotBlank()) add(textBlock(message.content))
                        }
                        grouped.add("user" to blocks.toMutableList())
                        mergeLocked = true
                    }
                }
            }
        }
        return buildJsonArray {
            grouped.forEach { (role, blocks) ->
                addJsonObject {
                    put("role", role)
                    put("content", buildJsonArray { blocks.forEach { add(it) } })
                }
            }
        }
    }

    private fun textBlock(text: String): JsonObject = buildJsonObject {
        put("type", "text")
        put("text", text)
    }

    /** Anthropic 图片块：`{"type":"image","source":{"type":"base64",...}}`。 */
    private fun anthropicImageBlock(image: AiImage): JsonObject = buildJsonObject {
        put("type", "image")
        putJsonObject("source") {
            put("type", "base64")
            put("media_type", image.mimeType)
            put("data", image.base64)
        }
    }

    /**
     * Anthropic 按内容分流：图片走 image，PDF 走 document；
     * 文本附件超过内联上限时只发预览 + 工具标记（模型可用 read_attachment 按需读取），
     * 其余文本走 document block（媒体类型统一规范为 text/plain，Anthropic 不接受 application/json 等）；
     * 二进制无法解析为文本时降级为说明文字。
     */
    private fun anthropicFileBlock(file: AiFileAttachment, readAttachmentToolAvailable: Boolean): JsonObject {
        if (file.mimeType.startsWith("image/", ignoreCase = true)) {
            return anthropicImageBlock(AiImage(file.mimeType, file.base64))
        }
        if (file.mimeType.equals("application/pdf", ignoreCase = true)) return anthropicDocumentBlock(file)
        val text = AiTextAttachmentSniffer.decodeText(file.base64)
            ?: return textBlock("Attached file: " + file.name + " (" + file.mimeType + "). Binary preview omitted.")
        if (text.length > AiAttachmentReader.MAX_INLINE_TEXT_CHARS) {
            if (readAttachmentToolAvailable) {
                return textBlock("Attached file: " + AiAttachmentReader.previewBlock(file, text))
            }
            // 本次请求没有 read_attachment 工具：不能只给 1000 字预览并让模型调用不存在的工具。
            return textBlock(
                "Attached file: " + file.name + " (" + file.mimeType + ")\n" +
                    text.take(MAX_TEXT_FILE_CHARS) + "\n[truncated]",
            )
        }
        // 嗅探可能识别出 UTF-16 等非 UTF-8 文本；Anthropic 的 text/plain document 必须发送
        // 解码后的 UTF-8 字节，不能直接复用原始 base64（否则会带 BOM/NUL 被乱码或拒收）。
        val utf8Base64 = Base64.getEncoder().encodeToString(text.toByteArray(Charsets.UTF_8))
        return anthropicDocumentBlock(
            file,
            mediaTypeOverride = "text/plain",
            base64Override = utf8Base64,
        )
    }

    /** Anthropic 文件块，source 使用 base64，并带文件名便于模型引用。 */
    private fun anthropicDocumentBlock(
        file: AiFileAttachment,
        mediaTypeOverride: String? = null,
        base64Override: String? = null,
    ): JsonObject = buildJsonObject {
        put("type", "document")
        put("title", file.name)
        putJsonObject("source") {
            put("type", "base64")
            put("media_type", mediaTypeOverride ?: file.mimeType)
            put("data", base64Override ?: file.base64)
        }
    }

    private fun parseAnthropicStream(
        readLine: () -> String?,
        onDelta: (String) -> Unit,
        onReasoning: (String) -> Unit,
        onToolCallDelta: () -> Unit = {},
    ): AiCompletion {
        val text = StringBuilder()
        val reasoning = StringBuilder()
        val toolBlocks = mutableMapOf<Int, MutableToolCall>()
        var stopReason: String? = null
        var usage: AiUsage? = null
        val faults = SseFaults()
        val accumulator = SseAccumulator()
        var stopped = false
        var line = readLine()
        while (line != null && !stopped) {
            accumulator.feed(line) { data ->
                if (data.isEmpty()) return@feed
                val root = runCatching { json.parseToJsonElement(data) as? JsonObject }.getOrNull() ?: run {
                    faults.record(data)
                    return@feed
                }
                when (root.str("type")) {
                    "error" -> throw AiApiException(
                        root["error"].errorText(),
                        root["error"].errorStatusCode() ?: root.errorStatusCode(),
                    )
                    "message_start" -> {
                        (root["message"] as? JsonObject)?.obj("usage")?.toAnthropicUsage()
                            ?.let { usage = it }
                    }
                    "content_block_start" -> {
                        val index = root.int("index") ?: 0
                        val block = root["content_block"] as? JsonObject
                        if (block?.str("type") == "tool_use") {
                            // tool_use 块一开就是工具调用的首个 token（只回工具调用的轮次靠它打点）。
                            onToolCallDelta()
                            toolBlocks[index] = MutableToolCall(
                                id = block.str("id").orEmpty(),
                                name = block.str("name").orEmpty(),
                                initialInput = block["input"]?.takeUnless { it is JsonNull }?.toString(),
                            )
                        } else if (block?.str("type") == "thinking") {
                            val chunk = block.str("thinking").orEmpty()
                            if (chunk.isNotEmpty()) {
                                reasoning.append(chunk)
                                onReasoning(chunk)
                            }
                        }
                    }

                    "content_block_delta" -> {
                        val index = root.int("index") ?: 0
                        val delta = root["delta"] as? JsonObject
                        when (delta?.str("type")) {
                            "text_delta" -> {
                                val chunk = delta.str("text").orEmpty()
                                if (chunk.isNotEmpty()) {
                                    text.append(chunk)
                                    onDelta(chunk)
                                }
                            }

                            "input_json_delta" -> {
                                onToolCallDelta()
                                toolBlocks.getOrPut(index) { MutableToolCall() }.arguments
                                    .append(delta.str("partial_json").orEmpty())
                            }

                            "thinking_delta" -> {
                                val chunk = delta.str("thinking").orEmpty()
                                if (chunk.isNotEmpty()) {
                                    reasoning.append(chunk)
                                    onReasoning(chunk)
                                }
                            }
                        }
                    }

                    "message_delta" -> {
                        stopReason = (root["delta"] as? JsonObject)?.str("stop_reason") ?: stopReason
                        root.obj("usage")?.toAnthropicUsage()?.let { next ->
                            val base = usage
                            val input = base?.inputTokens ?: next.inputTokens
                            val output = next.outputTokens.takeIf { it > 0 } ?: base?.outputTokens ?: 0
                            usage = AiUsage(
                                inputTokens = input,
                                outputTokens = output,
                                // message_start 没带缓存数时是 0，不能拿 0 挡住 message_delta 里的真实值。
                                cachedTokens = base?.cachedTokens?.takeIf { it > 0 } ?: next.cachedTokens,
                                // 任一条事件里出现过缓存字段就算上报过（包括显式报 0）。
                                cacheReported = (base?.cacheReported == true) ||
                                    (next.cacheReported == true) ||
                                    (base?.cachedTokens ?: 0) > 0,
                                reasoningTokens = base?.reasoningTokens?.takeIf { it > 0 }
                                    ?: next.reasoningTokens,
                                totalTokens = input + output,
                            )
                        }
                    }

                    "message_stop" -> stopped = true
                }
            }
            line = readLine()
        }
        return AiCompletion(
            text = text.toString(),
            toolCalls = toolBlocks.entries.sortedBy { it.key }.map { (_, block) -> block.toToolCall() },
            finishReason = stopReason,
            reasoning = reasoning.toString(),
            usage = usage,
            streamed = true,
            // 只有真正收到 message_stop 才算流完整；只收到 stop_reason 就断线仍算提前结束。
            streamComplete = stopped,
        )
    }

    private fun parseAnthropicBody(
        body: String,
        onDelta: (String) -> Unit,
        onReasoning: (String) -> Unit,
    ): AiCompletion {
        val root = runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull()
            ?: throw AiApiException("Unexpected response: ${body.take(300)}")
        root["error"]?.let { throw AiApiException(it.errorText(), it.errorStatusCode()) }
        val text = StringBuilder()
        val reasoning = StringBuilder()
        val calls = mutableListOf<AiToolCall>()
        root.arr("content")?.forEachIndexed { index, element ->
            val block = element as? JsonObject ?: return@forEachIndexed
            when (block.str("type")) {
                "text" -> text.append(block.str("text").orEmpty())
                "thinking" -> reasoning.append(block.str("thinking").orEmpty())
                "tool_use" -> calls += AiToolCall(
                    id = block.str("id")?.takeIf { it.isNotBlank() } ?: "tool_$index",
                    name = block.str("name").orEmpty(),
                    arguments = block["input"]?.toString() ?: "{}",
                )
            }
        }
        val result = text.toString()
        if (result.isNotEmpty()) onDelta(result)
        val reasoningText = reasoning.toString()
        if (reasoningText.isNotEmpty()) onReasoning(reasoningText)
        return AiCompletion(
            text = result,
            toolCalls = calls.filter { it.name.isNotBlank() },
            finishReason = root.str("stop_reason"),
            reasoning = reasoningText,
            usage = root.obj("usage")?.toAnthropicUsage(),
        )
    }

    // ----------------------------------------------------------------- helpers

    private fun Response.readLineSupplier(): () -> String? {
        val source = body.source()
        return { source.readUtf8Line() }
    }

    /** 读取响应体；body 为空时抛可读错误，避免平台类型裸取造成理论 NPE。 */
    private fun Response.readBodyText(): String =
        body?.string() ?: throw AiApiException("empty response body")

    private fun String.lineSupplier(): () -> String? {
        val lines = lineSequence().iterator()
        return { if (lines.hasNext()) lines.next() else null }
    }

    /**
     * SSE 事件缓冲：按规范在空行边界派发。同一事件允许携带多个 `data:` 字段，
     * 字段之间用 `\n` 拼成一个 payload；`event:`/`id:`/`retry:`/注释行不重置 data 缓冲，
     * 留到空行一起派发，避免把一条被拆到多行的 JSON 当成两帧各自解析失败。
     */
    internal class SseAccumulator {
        private val dataLines = mutableListOf<String>()

        fun feed(line: String, onEvent: (String) -> Unit) {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) {
                dispatch(onEvent)
                return
            }
            if (trimmed.startsWith("data:")) {
                dataLines.add(trimmed.removePrefix("data:").trim())
            }
            // 其余字段（event/id/retry/注释/未知字段）按规范忽略，不动 data 缓冲。
        }

        private fun dispatch(onEvent: (String) -> Unit) {
            if (dataLines.isNotEmpty()) onEvent(dataLines.joinToString("\n"))
            dataLines.clear()
        }
    }

    /** 流式坏帧计数与日志：解析失败的帧不静默丢弃，计入次数并打日志便于排障。 */
    internal class SseFaults {
        var count = 0
            private set

        fun record(raw: String) {
            count++
            Log.w(LOG_TAG, "丢弃无法解析的流式帧 #$count（长度 ${raw.length}，前缀 ${raw.take(60)}）")
        }
    }

    private fun request(url: String, config: AiConfig, resolved: ResolvedProvider, body: JsonElement): Request {
        // 请求体流式编码，避免长对话 + 图片 base64 时字符串 / 字节数组多份拷贝（见 toJsonRequestBody）。
        val builder = Request.Builder().url(url).post(body.toJsonRequestBody(json, mediaType))
        val key = resolved.apiKey
        if (key.isNotEmpty()) {
            if (resolved.format == AiProviderFormat.ANTHROPIC) {
                builder.header("x-api-key", key)
            } else if (url.contains("openai.azure.com", ignoreCase = true)) {
                builder.header("api-key", key)
            } else {
                builder.header("Authorization", "Bearer $key")
            }
        }
        applyCustomHeaders(builder, config)
        return builder.build()
    }

    private suspend fun <T> withCall(
        request: Request,
        config: AiConfig,
        progress: RunProgress,
        block: (Response) -> T,
    ): T = withContext(Dispatchers.IO) {
        val options = config.advancedOptions()
        // 非高级模式也保留默认重试预算（默认 1 次），覆盖偶发网络抖动；高级模式用用户配置值。
        val retries = if (config.advancedMode) options.retryCount else AiAdvancedOptions.DEFAULT.retryCount
        var attempt = 0
        while (true) {
            val call = clientFor(config).newCall(request)
            // 协程取消必须立即映射到 call.cancel()。不能用 Job.invokeOnCompletion：它要等协程体
            // 真正结束才回调，而协程体此刻正阻塞在 execute()/readUtf8Line() 里，要等这次 cancel
            // 才能结束——结果就是点了停止，请求没断，模型继续输出并写进已经停止的消息。
            val cancelWatcher = cancelCallOnCancel(call)
            try {
                val candidate = call.execute()
                currentCoroutineContext().ensureActive()
                if (!candidate.isSuccessful && candidate.code in RETRYABLE_STATUS && attempt < retries) {
                    // 429/503 优先遵循响应头 Retry-After（秒数或 HTTP 日期），缺省再用固定退避。
                    val backoff = retryAfterMillis(candidate.header("Retry-After")) ?: (400L * (attempt + 1))
                    candidate.close()
                    attempt++
                    delay(backoff.coerceIn(100, 30_000))
                    continue
                }
                candidate.use { result ->
                    if (!result.isSuccessful) {
                        throw AiApiException(result.readError(), result.code)
                    }
                    return@withContext block(result)
                }
            } catch (error: IOException) {
                // call.cancel() 触发的 SocketException 属于取消，不能当网络抖动重试。
                currentCoroutineContext().ensureActive()
                // 流/body 读取阶段出错：只有尚未产出任何增量时才在预算内重试，避免重复拼接。
                if (attempt < retries && !progress.emittedAny) {
                    attempt++
                    delay(400L * attempt)
                    continue
                }
                throw error
            } finally {
                cancelWatcher.cancel()
            }
        }
        @Suppress("UNREACHABLE_CODE")
        throw IllegalStateException("withCall exited unexpectedly")
    }

    private fun clientFor(config: AiConfig): OkHttpClient {
        if (!config.advancedMode) return defaultClient
        val options = config.advancedOptions()
        val key = listOf(
            options.connectTimeoutSeconds,
            options.readTimeoutSeconds,
            options.writeTimeoutSeconds,
            options.callTimeoutSeconds,
            options.proxy,
            options.extraCaPem,
        ).joinToString(":")
        return clientCache.getOrPut(key) {
            defaultClient.newBuilder()
                .connectTimeout(options.connectTimeoutSeconds.toLong(), TimeUnit.SECONDS)
                .readTimeout(options.readTimeoutSeconds.toLong(), TimeUnit.SECONDS)
                .writeTimeout(options.writeTimeoutSeconds.toLong(), TimeUnit.SECONDS)
                .callTimeout(options.callTimeoutSeconds.toLong(), TimeUnit.SECONDS)
                .applyProxyAndTrust(options)
                .build()
        }
    }

    /** 内置鉴权头：由供应商 Key 统一写入，自定义头不得覆盖或丢弃。 */
    private val PROTECTED_AUTH_HEADERS = setOf("authorization", "x-api-key", "api-key")

    private fun applyCustomHeaders(builder: Request.Builder, config: AiConfig) {
        if (!config.advancedMode) return
        config.advancedOptions().headers.forEach { (name, value) ->
            if (name.isBlank()) return@forEach
            if (name.lowercase() in PROTECTED_AUTH_HEADERS) {
                // 内置 Bearer/x-api-key/api-key 来自供应商配置的 Key；自定义头覆盖它会把
                // 已填的 Key 静默替换掉，这里直接忽略并记日志，不参与请求组装。
                Log.w(LOG_TAG, "忽略自定义鉴权头 $name：内置 Authorization/x-api-key/api-key 优先")
                return@forEach
            }
            builder.header(name, value)
        }
    }

    private fun JsonObject.mergeExtraBody(
        config: AiConfig,
        options: AiAdvancedOptions,
    ): JsonObject {
        if (!config.advancedMode || options.extraBody.isEmpty()) return this
        val merged = toMutableMap()
        merged.putAll(options.extraBody)
        return JsonObject(merged)
    }

    private fun Response.readError(): String {
        val raw = runCatching { body.string() }.getOrDefault("")
        val parsed = runCatching { json.parseToJsonElement(raw) as? JsonObject }.getOrNull()
        val errorMessage = parsed?.get("error")?.errorText()
            ?: parsed?.str("message")
            ?: raw.take(500)
        return "HTTP $code ${errorMessage.ifBlank { message }}".trim()
    }

    /**
     * 判断模型是否为 o-series（o1 / o3 / o4 及其变体，如 o1-mini、o3-mini）。
     * 按模型 id 前缀归一化匹配；模型目录若后续提供显式能力标记，应优先用能力标记。
     */
    private fun isOSeriesModel(modelId: String): Boolean {
        val id = modelId.trim().lowercase()
        if (id.isEmpty()) return false
        val dash = id.indexOf('-')
        val prefix = if (dash >= 0) id.substring(0, dash) else id
        return prefix == "o1" || prefix == "o3" || prefix == "o4"
    }

    private val RETRYABLE_STATUS = setOf(408, 425, 429, 500, 502, 503, 504)

    /**
     * 解析 `Retry-After` 响应头：支持「延迟秒数」和「HTTP 日期」两种写法；
     * 解析不到返回 null，调用方回落到固定退避。
     */
    private fun retryAfterMillis(header: String?): Long? {
        if (header.isNullOrBlank()) return null
        val trimmed = header.trim()
        trimmed.toLongOrNull()?.let { return (it * 1000L).coerceAtLeast(0) }
        return runCatching {
            val parser = SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss z", Locale.US)
            parser.isLenient = false
            val date = parser.parse(trimmed) ?: return@runCatching null
            (date.time - System.currentTimeMillis()).coerceAtLeast(0)
        }.getOrNull()
    }

    private fun JsonElement?.errorText(): String = when (this) {
        null, is JsonNull -> ""
        is JsonObject -> str("message") ?: str("error") ?: toString()
        is JsonArray -> toString()
        is JsonPrimitive -> contentOrNull ?: toString()
    }

    /**
     * 从错误 JSON 里解析 HTTP 状态码：优先 `status`，其次 `code`；
     * 两者都可能是数值或数字字符串。解析不到返回 null（交给 UI 兜底文案）。
     */
    private fun JsonElement?.errorStatusCode(): Int? {
        val obj = this as? JsonObject ?: return null
        listOf("status", "code").forEach { key ->
            val primitive = obj[key] as? JsonPrimitive ?: return@forEach
            primitive.intOrNull?.let { return it }
            primitive.contentOrNull?.trim()?.toIntOrNull()?.let { return it }
        }
        return null
    }

    private fun JsonObject.str(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull

    private fun JsonObject.int(key: String): Int? =
        (this[key] as? JsonPrimitive)?.intOrNull

    private fun JsonObject.bool(key: String): Boolean? =
        (this[key] as? JsonPrimitive)?.booleanOrNull

    private fun JsonObject.arr(key: String): JsonArray? = this[key] as? JsonArray

    private fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject

    private fun JsonObject.toOpenAiUsage(): AiUsage? {
        val prompt = int("prompt_tokens") ?: 0
        val completion = int("completion_tokens") ?: 0
        val total = int("total_tokens") ?: (prompt + completion)
        // OpenAI 官方与多数网关用 prompt_tokens_details.cached_tokens；
        // DeepSeek 自家接口只保证顶层 prompt_cache_hit_tokens，个别中转站只给顶层 cached_tokens。
        // 只认第一种的话，这些服务的缓存命中率会永远显示 0%。
        // 三个字段含义相同，取最大值：有的中转站会给 prompt_tokens_details 填默认的 0，
        // 真实命中数却只写在顶层字段里，只认第一个非空会把命中率算成 0%。
        // 三个字段一个都没有（例如 mclaw 这类渠道）说明服务端根本没上报缓存，标成未知而不是 0%。
        val cachedCandidates = listOf(
            obj("prompt_tokens_details")?.int("cached_tokens"),
            int("prompt_cache_hit_tokens"),
            int("cached_tokens"),
        )
        val cached = cachedCandidates.filterNotNull().maxOrNull() ?: 0
        val reasoning = obj("completion_tokens_details")?.int("reasoning_tokens") ?: 0
        if (prompt == 0 && completion == 0 && total == 0) return null
        return AiUsage(
            inputTokens = prompt,
            outputTokens = completion,
            // 个别网关会把 cached 报得比 prompt 还大，先夹回输入总数内，命中率不会超过 100%。
            cachedTokens = cached.coerceIn(0, prompt.coerceAtLeast(0)),
            cacheReported = cachedCandidates.any { it != null },
            reasoningTokens = reasoning,
            totalTokens = total,
        )
    }

    private fun JsonObject.toOllamaUsage(): AiUsage? {
        val prompt = int("prompt_eval_count") ?: 0
        val completion = int("eval_count") ?: 0
        if (prompt == 0 && completion == 0) return null
        return AiUsage(
            inputTokens = prompt,
            outputTokens = completion,
            totalTokens = prompt + completion,
        )
    }

    private fun JsonObject.toAnthropicUsage(): AiUsage? {
        val input = int("input_tokens") ?: 0
        val output = int("output_tokens") ?: 0
        val cachedRead = int("cache_read_input_tokens")
        val cachedWrite = int("cache_creation_input_tokens")
        val cached = cachedRead ?: 0
        val cacheWrite = cachedWrite ?: 0
        if (input == 0 && output == 0 && cached == 0 && cacheWrite == 0) return null
        val totalInput = input + cached + cacheWrite
        return AiUsage(
            inputTokens = totalInput,
            outputTokens = output,
            cachedTokens = cached,
            // Anthropic 只在启用缓存时才会带 cache_* 字段；两个字段都没有说明未上报。
            cacheReported = cachedRead != null || cachedWrite != null,
            totalTokens = totalInput + output,
        )
    }

    private fun JsonObject.argumentsString(): String = when (val value = this["arguments"]) {
        null, is JsonNull -> "{}"
        is JsonPrimitive -> value.contentOrNull ?: value.toString()
        else -> value.toString()
    }

    private fun JsonElement.textContent(): String = when (this) {
        is JsonPrimitive -> contentOrNull.orEmpty()
        is JsonArray -> joinToString("") { element ->
            val block = element as? JsonObject
            if (block?.str("type") == "text") block.str("text").orEmpty() else ""
        }

        else -> ""
    }

    private fun parseArguments(raw: String): JsonObject =
        runCatching { json.parseToJsonElement(raw.ifBlank { "{}" }) as? JsonObject }.getOrNull()
            ?: buildJsonObject { }

    /**
     * 过滤出真正要发送的图片：只有 user 消息会带图，单条最多 [MAX_IMAGES_PER_MESSAGE] 张；
     * 空 base64、或单张超过 [MAX_IMAGE_BASE64_BYTES] 的图直接丢弃并打 warning，
     * 一张坏图不该让整个请求失败（base64 被截断后本身已是坏数据，发给服务端只会 400）。
     */
    private fun AiApiMessage.usableImages(): List<AiImage> {
        if (role != "user" || images.isEmpty()) return emptyList()
        if (images.size > MAX_IMAGES_PER_MESSAGE) {
            Log.w(
                LOG_TAG,
                "Dropping ${images.size - MAX_IMAGES_PER_MESSAGE} image(s): at most " +
                    "$MAX_IMAGES_PER_MESSAGE per message",
            )
        }
        val accepted = ArrayList<AiImage>(minOf(images.size, MAX_IMAGES_PER_MESSAGE))
        images.forEachIndexed { index, image ->
            when {
                index >= MAX_IMAGES_PER_MESSAGE -> Unit
                image.base64.isBlank() ->
                    Log.w(LOG_TAG, "Dropping image #$index: empty base64 payload")

                image.base64.length > MAX_IMAGE_BASE64_BYTES ->
                    Log.w(
                        LOG_TAG,
                        "Dropping image #$index (${image.mimeType}): ${image.base64.length} chars " +
                            "exceeds $MAX_IMAGE_BASE64_BYTES",
                    )

                else -> accepted += image
            }
        }
        return accepted
    }

    /**
     * 文件附件兜底格式：按内容嗅探文本（不再只看 MIME 白名单）。
     * - 短文本整段内联；
     * - 长文本（超过 [AiAttachmentReader.MAX_INLINE_TEXT_CHARS]）只给 `<UploadFile>` 标记、
     *   开头预览和 read_attachment 工具提示，让模型按需读取（见 [AiAttachmentReader]）；
     * - 二进制只给元数据，避免浪费 token。
     */
    private fun List<AiFileAttachment>.fileDataUriText(readAttachmentToolAvailable: Boolean): String = buildString {
        this@fileDataUriText.forEachIndexed { index, file ->
            if (isNotEmpty()) append("\n\n")
            append("File ").append(index + 1).append(": ").append(file.name)
            append(" (").append(file.mimeType).append(")")
            val text = AiTextAttachmentSniffer.decodeText(file.base64)
            if (text != null) {
                append("\n")
                if (text.length > AiAttachmentReader.MAX_INLINE_TEXT_CHARS) {
                    if (readAttachmentToolAvailable) {
                        append(AiAttachmentReader.previewBlock(file, text))
                    } else {
                        // 没有工具可用时不能只给预览并提示调用 read_attachment：回退到旧的 8K 截断。
                        append(text.take(MAX_TEXT_FILE_CHARS)).append("\n[truncated]")
                    }
                } else {
                    append(text)
                }
            } else {
                append("\nBinary attachment omitted from text payload; ask the model to use a document-capable provider.")
            }
        }
    }

    /** 过滤出真正要发送的文件：只有 user 消息会带文件，单条最多 5 个。 */
    private fun AiApiMessage.usableFiles(): List<AiFileAttachment> {
        if (role != "user" || files.isEmpty()) return emptyList()
        if (files.size > MAX_FILES_PER_MESSAGE) {
            Log.w(
                LOG_TAG,
                "Dropping " + (files.size - MAX_FILES_PER_MESSAGE) + " file(s): at most " +
                    MAX_FILES_PER_MESSAGE + " per message",
            )
        }
        val accepted = ArrayList<AiFileAttachment>(minOf(files.size, MAX_FILES_PER_MESSAGE))
        files.forEachIndexed { index, file ->
            when {
                index >= MAX_FILES_PER_MESSAGE -> Unit
                file.base64.isBlank() -> Log.w(LOG_TAG, "Dropping file #" + index + ": empty base64 payload")
                file.sizeBytes > MAX_FILE_BYTES -> Log.w(
                    LOG_TAG,
                    "Dropping file #" + index + " (" + file.name + "): " + file.sizeBytes +
                        " raw bytes exceeds " + MAX_FILE_BYTES,
                )
                file.sizeBytes <= 0L && file.base64.length > MAX_FILE_BASE64_BYTES -> Log.w(
                    LOG_TAG,
                    "Dropping file #" + index + " (" + file.name + "): " + file.base64.length +
                        " chars exceeds " + MAX_FILE_BASE64_BYTES,
                )
                else -> accepted += file
            }
        }
        return accepted
    }

    private fun AiToolSpec.toOpenAiJson(): JsonObject = buildJsonObject {
        put("type", "function")
        putJsonObject("function") {
            put("name", name)
            put("description", description)
            put("parameters", parameters)
        }
    }

    private fun AiToolSpec.toOllamaJson(): JsonObject = buildJsonObject {
        put("type", "function")
        putJsonObject("function") {
            put("name", name)
            put("description", description)
            put("parameters", parameters)
        }
    }

    private fun AiToolSpec.toAnthropicJson(): JsonObject = buildJsonObject {
        put("name", name)
        put("description", description)
        put("input_schema", parameters)
    }

    /** 记录本轮请求是否已经向 UI 产出过增量内容，供读取阶段重试判断使用。 */
    private class RunProgress {
        @Volatile
        var emittedAny: Boolean = false

        fun mark() {
            emittedAny = true
        }
    }

    private class MutableToolCall(
        var id: String = "",
        var name: String = "",
        val arguments: StringBuilder = StringBuilder(),
        var initialInput: String? = null,
    ) {
        fun toToolCall(): AiToolCall {
            val args = arguments.toString().ifBlank { initialInput ?: "{}" }
            return AiToolCall(
                id = id.ifBlank {
                    // Anthropic ids are assigned by the server; synthesize only when absent.
                    "tool_${name.ifBlank { "call" }}_${args.hashCode()}"
                },
                name = name,
                arguments = args,
            )
        }
    }
}

/**
 * 把高级选项里的代理与额外 CA 证书应用到客户端构建器。
 * 校验失败时保持系统默认代理与系统信任；证书校验永不关闭（禁止 ALLOW_ALL）。
 * 聊天客户端与图片控制器共用同一套口径。
 */
internal fun OkHttpClient.Builder.applyProxyAndTrust(options: AiAdvancedOptions): OkHttpClient.Builder {
    buildProxy(options.proxy)?.let { proxy(it) }
    if (options.extraCaPem.isNotBlank()) {
        val trustManagers = buildTrustManagers(options.extraCaPem)
        val sslContext = SSLContext.getInstance("TLS").apply {
            init(null, trustManagers, null)
        }
        val trustManager = trustManagers.filterIsInstance<X509TrustManager>().first()
        sslSocketFactory(sslContext.socketFactory, trustManager)
    }
    return this
}

private fun buildProxy(raw: String): Proxy? {
    // 解析口径与设置归一化收敛到 [AiAdvancedOptions.parseProxySpec]，支持 IPv6 字面量。
    val spec = AiAdvancedOptions.parseProxySpec(raw) ?: return null
    return Proxy(Proxy.Type.HTTP, InetSocketAddress(spec.host, spec.port))
}

/**
 * 构建信任管理器：系统默认信任集合 + 额外 CA 证书。校验链路先过系统信任，
 * 失败再用额外 CA 校验；不会接受任意证书。
 */
private fun buildTrustManagers(extraCaPem: String): Array<TrustManager> {
    val defaultFactory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
    defaultFactory.init(null as KeyStore?)
    val defaultManagers = defaultFactory.trustManagers
    val extraCerts = parsePemCertificates(extraCaPem)
    if (extraCerts.isEmpty()) return defaultManagers
    val extraStore = KeyStore.getInstance(KeyStore.getDefaultType())
    extraStore.load(null)
    extraCerts.forEachIndexed { index, certificate ->
        extraStore.setCertificateEntry("extra-ca-$index", certificate)
    }
    val extraFactory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
    extraFactory.init(extraStore)
    val extraManager = extraFactory.trustManagers.filterIsInstance<X509TrustManager>().first()
    val defaultManager = defaultManagers.filterIsInstance<X509TrustManager>().first()
    return arrayOf(object : X509TrustManager {
        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {
            defaultManager.checkClientTrusted(chain, authType)
        }

        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
            try {
                defaultManager.checkServerTrusted(chain, authType)
            } catch (e: CertificateException) {
                extraManager.checkServerTrusted(chain, authType)
            }
        }

        override fun getAcceptedIssuers(): Array<X509Certificate> =
            defaultManager.acceptedIssuers + extraManager.acceptedIssuers
    })
}

/** 从 PEM 文本里解析每张 CA 证书；坏证书被跳过，全部失败时返回空列表。 */
private fun parsePemCertificates(pem: String): List<X509Certificate> {
    val factory = CertificateFactory.getInstance("X.509")
    val certificates = mutableListOf<X509Certificate>()
    var inBlock = false
    val base64 = StringBuilder()
    pem.lineSequence().forEach { line ->
        when {
            "-----BEGIN CERTIFICATE-----" in line -> {
                inBlock = true
                base64.clear()
            }
            "-----END CERTIFICATE-----" in line -> {
                inBlock = false
                runCatching {
                    val bytes = Base64.getDecoder().decode(base64.toString().trim())
                    certificates += factory.generateCertificate(
                        ByteArrayInputStream(bytes),
                    ) as X509Certificate
                }
            }
            inBlock -> base64.append(line.trim()).append("\n")
        }
    }
    return certificates
}

/**
 * 给阻塞中的 OkHttp 调用挂一个「协程取消就 call.cancel()」的观察者。
 *
 * 用 Unconfined + UNDISPATCHED 是为了让取消时的 finally 在当前取消线程上立刻执行，
 * 不等下一次调度；call.cancel() 会关闭底层 socket，把卡在 execute()/readUtf8Line()
 * 的 IO 线程踢出来。
 */
internal fun CoroutineScope.cancelCallOnCancel(call: Call): Job =
    launch(Dispatchers.Unconfined, start = CoroutineStart.UNDISPATCHED) {
        try {
            awaitCancellation()
        } finally {
            call.cancel()
        }
    }
