package com.sukisu.ultra.ai

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.floatOrNull
import kotlin.math.roundToInt

/** 自动上下文压缩设置：独立于专家模式是否开启，避免普通用户改了开关不生效。 */
internal data class AiContextCompressionSettings(
    val enabled: Boolean = true,
    val threshold: Float = DEFAULT_THRESHOLD,
) {
    fun normalized(): AiContextCompressionSettings = copy(
        threshold = normalizeThreshold(threshold),
    )

    companion object {
        const val DEFAULT_THRESHOLD = 0.8f
        const val THRESHOLD_MIN = 0.5f
        const val THRESHOLD_MAX = 0.95f
        const val THRESHOLD_STEP = 0.05f

        fun normalizeThreshold(value: Float): Float {
            if (!value.isFinite()) return DEFAULT_THRESHOLD
            val clamped = value.coerceIn(THRESHOLD_MIN, THRESHOLD_MAX)
            val steps = ((clamped - THRESHOLD_MIN) / THRESHOLD_STEP).roundToInt()
            return (THRESHOLD_MIN + steps * THRESHOLD_STEP).coerceIn(THRESHOLD_MIN, THRESHOLD_MAX)
        }
    }
}

/**
 * 读取自动上下文压缩设置。
 *
 * 兼容专家 JSON 里的 `autoCompressContext`，并支持新字段 `autoCompressThreshold`；
 * 这两个键即使没打开专家模式也会生效（加号面板的上下文页会直接读写它们）。
 */
internal fun AiConfig.contextCompressionSettings(): AiContextCompressionSettings {
    if (advancedOptionsJson.isBlank()) return AiContextCompressionSettings()
    val root = runCatching {
        Json { isLenient = false }.parseToJsonElement(advancedOptionsJson) as? JsonObject
    }.getOrNull() ?: return AiContextCompressionSettings()
    val enabled = (root["autoCompressContext"] as? JsonPrimitive)?.booleanOrNull ?: true
    val threshold = (root["autoCompressThreshold"] as? JsonPrimitive)?.floatOrNull
        ?: AiContextCompressionSettings.DEFAULT_THRESHOLD
    return AiContextCompressionSettings(enabled = enabled, threshold = threshold).normalized()
}

/** 写回自动上下文压缩设置：合并到现有专家 JSON 对象里，保留其他专家字段不动。 */
internal fun AiConfig.withContextCompressionSettings(
    settings: AiContextCompressionSettings,
): AiConfig {
    val normalized = settings.normalized()
    val existing = if (advancedOptionsJson.isBlank()) {
        JsonObject(emptyMap())
    } else {
        runCatching {
            Json { isLenient = false }.parseToJsonElement(advancedOptionsJson) as? JsonObject
        }.getOrNull() ?: JsonObject(emptyMap())
    }
    val merged = existing.toMutableMap().apply {
        put("autoCompressContext", JsonPrimitive(normalized.enabled))
        put("autoCompressThreshold", JsonPrimitive(normalized.threshold))
    }
    val encoded = Json {
        prettyPrint = true
        encodeDefaults = true
    }.encodeToString(JsonObject(merged))
    return copy(advancedOptionsJson = encoded)
}

/** 归一化后的代理地址：scheme/主机/端口，供设置归一化与 OkHttp 客户端构建共用。 */
internal data class ProxySpec(val scheme: String, val host: String, val port: Int)

/**
 * Expert-only API request options. They are stored as JSON so new provider
 * knobs can be added without another settings screen, and they are only applied
 * while [AiConfig.advancedMode] is enabled.
 */
@Serializable
data class AiAdvancedOptions(
    /** Upper bound for one completion; providers may clamp it further. */
    val maxOutputTokens: Int = 4096,
    /** Sampling temperature; 0-2. */
    val temperature: Float = 0.7f,
    /** OpenAI/Anthropic top_p; Ollama options.top_p. */
    val topP: Float = 1.0f,
    val frequencyPenalty: Float = 0.0f,
    val presencePenalty: Float = 0.0f,
    /** -1 leaves the provider default. */
    val seed: Int = -1,
    val stop: List<String> = emptyList(),
    /** Chat loop safety limits. */
    val maxToolRounds: Int = 24,
    // 发请求时带入的历史预算：60 条对话轮次（约 30 轮问答）、正文合计 32000 字符。
    // 以前是 40 / 24000，恢复较长的旧会话接着聊时上下文丢得偏多。
    val maxHistoryTurns: Int = 60,
    val maxHistoryChars: Int = 32_000,
    /**
     * 历史超出上面两个预算、本来要直接丢弃更早轮次时，先用当前模型把被丢弃的旧对话
     * 压缩成摘要再继续对话（摘要随会话落盘，之后的请求用摘要 + 最近轮次）。
     * 关闭后退回原来的硬裁剪行为，同时也会关闭「回复结束后按上下文占比自动压缩」。
     */
    val autoCompressContext: Boolean = true,
    /**
     * 回复结束后，上一次回复的上下文占用（输入 + 输出 token）达到模型窗口的这个比例时，
     * 自动压缩较早的对话。取值 0.5–0.95，默认 0.8（80%）。
     */
    val autoCompressThreshold: Float = 0.8f,
    /** OkHttp timeouts. 0 means no timeout for read/call. */
    val connectTimeoutSeconds: Int = 20,
    val readTimeoutSeconds: Int = 0,
    val writeTimeoutSeconds: Int = 60,
    val callTimeoutSeconds: Int = 0,
    /** Retries only for connection failures and retryable HTTP statuses. */
    val retryCount: Int = 1,
    val parallelToolCalls: Boolean = true,
    /** Extra HTTP headers. Header names and values are validated. */
    val headers: Map<String, String> = emptyMap(),
    /** Merged into the provider request body; advanced keys win. */
    val extraBody: Map<String, JsonElement> = emptyMap(),
    /**
     * Optional proxy in `http://host:port` / `https://host:port` / `host:port` form.
     * Blank keeps the system default proxy; invalid input is dropped on parse.
     */
    val proxy: String = "",
    /**
     * Optional extra PEM-encoded CA certificate (e.g. a corporate self-signed gateway).
     * Blank keeps system trust; certificate validation is never disabled.
     */
    val extraCaPem: String = "",
) {
    fun normalized(): AiAdvancedOptions = copy(
        maxOutputTokens = maxOutputTokens.coerceIn(64, 131_072),
        temperature = temperature.coerceIn(0f, 2f),
        topP = topP.coerceIn(0f, 1f),
        frequencyPenalty = frequencyPenalty.coerceIn(-2f, 2f),
        presencePenalty = presencePenalty.coerceIn(-2f, 2f),
        seed = if (seed < 0) -1 else seed,
        stop = stop.asSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && it.length <= 256 }
            .distinct()
            .take(8)
            .toList(),
        maxToolRounds = maxToolRounds.coerceIn(1, 64),
        maxHistoryTurns = maxHistoryTurns.coerceIn(0, 200),
        maxHistoryChars = maxHistoryChars.coerceIn(1_000, 200_000),
        autoCompressThreshold = AiContextCompressionSettings.normalizeThreshold(autoCompressThreshold),
        connectTimeoutSeconds = connectTimeoutSeconds.coerceIn(1, 300),
        readTimeoutSeconds = readTimeoutSeconds.coerceIn(0, 3_600),
        writeTimeoutSeconds = writeTimeoutSeconds.coerceIn(1, 300),
        callTimeoutSeconds = callTimeoutSeconds.coerceIn(0, 7_200),
        retryCount = retryCount.coerceIn(0, 5),
        headers = headers.entries.asSequence()
            .filter { (name, value) -> isValidHeader(name, value) }
            .take(32)
            .associate { it.key to it.value },
        extraBody = extraBody.entries.asSequence()
            .filter { (name, _) -> name.isNotBlank() && name.length <= 128 }
            .take(64)
            .associate { it.key to it.value },
        proxy = normalizeProxy(proxy),
        extraCaPem = normalizeExtraCaPem(extraCaPem),
    )

    fun extraBodyJson(): JsonObject = JsonObject(extraBody)

    companion object {
        val DEFAULT = AiAdvancedOptions()

        private val json = Json {
            // Unknown keys usually mean a typo in an expert option; surface it.
            ignoreUnknownKeys = false
            isLenient = false
            prettyPrint = true
            encodeDefaults = true
        }

        fun parse(raw: String): Result<AiAdvancedOptions> = runCatching {
            if (raw.isBlank()) return@runCatching DEFAULT
            json.decodeFromString<AiAdvancedOptions>(raw).normalized()
        }

        fun exampleJson(): String = json.encodeToString(serializer(), DEFAULT)

        /**
         * 判断一个 JSON 字段名是否像凭据（Authorization / API Key / Cookie 等）。
         *
         * 规则与归档脱敏保持一致：宁可多判，不可漏判。自定义请求头名字可能任意起，
         * 所以 headers 里任意非空值也算敏感（不是只按名字筛）。
         */
        fun isCredentialName(name: String): Boolean {
            val lower = name.lowercase()
            return CREDENTIAL_MARKERS.any { lower.contains(it) }
        }

        /**
         * 专家选项 JSON 里是否含凭据类内容（自定义请求头值、名字像凭据的字段）。
         *
         * 解析不出来的 JSON 无法保证不含凭据，按「有」处理。用于 Keystore 不可用时决定
         * 能不能降级明文落盘：非敏感选项可以保留兼容，含凭据的必须失败关闭。
         */
        fun containsSensitiveData(raw: String): Boolean {
            if (raw.isBlank()) return false
            val root = runCatching { json.parseToJsonElement(raw) as? JsonObject }.getOrNull() ?: return true
            return elementHasSensitiveData(root)
        }

        /** 专家选项 JSON 里的自定义请求头名字（只取名字，不返回值；用于恢复确认页展示）。 */
        fun headerNames(raw: String): List<String> {
            if (raw.isBlank()) return emptyList()
            val root = runCatching { json.parseToJsonElement(raw) as? JsonObject }.getOrNull() ?: return emptyList()
            val headers = root["headers"] as? JsonObject ?: return emptyList()
            return headers.keys.toList()
        }

        private fun elementHasSensitiveData(element: JsonElement): Boolean = when (element) {
            is JsonObject -> element.entries.any { (name, value) ->
                when {
                    isCredentialName(name) -> true
                    // headers 的键名可以任意起，不能靠名字筛：任意非空值都按凭据处理。
                    name == "headers" && value is JsonObject ->
                        value.values.any { (it as? JsonPrimitive)?.contentOrNull?.isNotBlank() == true }
                    else -> elementHasSensitiveData(value)
                }
            }
            is JsonArray -> element.any(::elementHasSensitiveData)
            else -> false
        }

        private val CREDENTIAL_MARKERS = listOf(
            "key", "token", "secret", "auth", "password", "passwd", "credential", "cookie", "session",
        )

        private fun isValidHeader(name: String, value: String): Boolean {
            if (name.isEmpty() || name.length > 64) return false
            if (value.length > 4_096 || '\r' in value || '\n' in value) return false
            return name.all { char ->
                char.isLetterOrDigit() || char in "!#$%&'*+-.^_`|~"
            }
        }

        private const val MAX_PROXY_LENGTH = 256
        private const val MAX_CA_PEM_LENGTH = 16_384

        /**
         * 归一化代理配置；格式不合法时回落到空串（走系统默认代理），不抛错。
         * 支持 `http://host:port`、`https://host:port`、`host:port` 三种写法，
         * IPv6 字面量按 `[::1]:7890` 解析。
         */
        private fun normalizeProxy(raw: String): String {
            val spec = parseProxySpec(raw) ?: return ""
            return buildString {
                append(spec.scheme)
                append("://")
                // IPv6 字面量必须带方括号，否则 `http://::1:7890` 的端口切分是歧义的。
                append(if (spec.host.contains(':')) "[${spec.host}]" else spec.host)
                append(':')
                append(spec.port)
            }
        }

        /**
         * 代理地址解析的唯一口径（设置归一化与 OkHttp 客户端构建共用，避免两份规则分叉）。
         * 支持 IPv4 主机、IPv6 字面量 `[::1]:port`；scheme 白名单 http/https，端口 1..65535。
         * 格式不合法返回 null，调用方回落系统默认代理，不抛错。
         */
        internal fun parseProxySpec(raw: String): ProxySpec? {
            val value = raw.trim()
            if (value.isEmpty() || value.length > MAX_PROXY_LENGTH) return null
            if ('\r' in value || '\n' in value) return null
            val scheme: String
            val hostPort: String
            if (value.contains("://")) {
                scheme = value.substringBefore("://").trim()
                hostPort = value.substringAfter("://").trim()
                if (scheme !in setOf("http", "https")) return null
            } else {
                scheme = "http"
                hostPort = value
            }
            val host: String
            val portPart: String
            if (hostPort.startsWith("[")) {
                // IPv6 字面量：[::1]:7890，括号内整段是地址，不能用冒号切分。
                val close = hostPort.indexOf(']')
                if (close < 0) return null
                host = hostPort.substring(1, close)
                val after = hostPort.substring(close + 1)
                if (!after.startsWith(":")) return null
                portPart = after.substring(1)
            } else {
                val separator = hostPort.lastIndexOf(':')
                if (separator <= 0 || separator == hostPort.length - 1) return null
                host = hostPort.substring(0, separator).trim()
                portPart = hostPort.substring(separator + 1)
            }
            val port = portPart.toIntOrNull() ?: return null
            if (host.isEmpty() || host.length > 253 || port !in 1..65535) return null
            return ProxySpec(scheme.lowercase(), host, port)
        }

        /** 额外 CA PEM 必须成对包含 BEGIN/END 标记；否则丢弃，保持系统信任。 */
        private fun normalizeExtraCaPem(raw: String): String {
            val value = raw.trim()
            if (value.isEmpty() || value.length > MAX_CA_PEM_LENGTH) return ""
            if ("-----BEGIN CERTIFICATE-----" !in value || "-----END CERTIFICATE-----" !in value) return ""
            return value
        }
    }
}
