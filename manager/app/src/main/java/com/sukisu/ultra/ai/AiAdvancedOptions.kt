package com.sukisu.ultra.ai

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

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
         * 支持 `http://host:port`、`https://host:port`、`host:port` 三种写法。
         */
        private fun normalizeProxy(raw: String): String {
            val value = raw.trim()
            if (value.isEmpty() || value.length > MAX_PROXY_LENGTH) return ""
            if ('\r' in value || '\n' in value) return ""
            val scheme: String
            val hostPort: String
            if (value.contains("://")) {
                scheme = value.substringBefore("://").trim()
                hostPort = value.substringAfter("://").trim()
                if (scheme !in setOf("http", "https")) return ""
            } else {
                scheme = "http"
                hostPort = value
            }
            val separator = hostPort.lastIndexOf(':')
            if (separator <= 0 || separator == hostPort.length - 1) return ""
            val host = hostPort.substring(0, separator).trim()
            val port = hostPort.substring(separator + 1).toIntOrNull() ?: return ""
            if (host.isEmpty() || host.length > 253 || port !in 1..65535) return ""
            return buildString {
                append(scheme.lowercase())
                append("://")
                append(host)
                append(':')
                append(port)
            }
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
