package com.sukisu.ultra.ai

/**
 * AI 助手「错误体验增强」独占模块（实施计划模块④ D）。
 *
 * 本文件只做纯逻辑：错误分类、可重试判定、恢复动作（action）、以及多条 ERROR 消息的清理。
 * 不依赖任何尚未存在的新字段，只读取 [AiChatMessage.id] / [AiChatMessage.role] / [AiChatMessage.content]。
 *
 * 分类口径与 [mapAiErrorMessage] 保持一致：横幅错误仍来自 state.error，ERROR 消息仍入时间线；
 * 这里只是把上屏文案翻译成「用户能看懂标题 + 可执行动作」，不改变现有数据流。
 */

/** 错误分类。 */
enum class AiErrorKind {
    /** 网络不可达：离线 / DNS 解析失败 / 连接被拒。 */
    NETWORK,

    /** 请求超时：读超时 / 连接超时。 */
    TIMEOUT,

    /** 认证失败：401 / 403、密钥无效或缺失。 */
    AUTH,

    /** 被限流：429 / rate limit。 */
    RATE_LIMIT,

    /** 配置有误：端点 / 模型未填、400 / 404 / 413 / 422 等客户端错误。 */
    CONFIG,

    /** 应用缺少必要权限：读 / 写 scope、授权被拒。 */
    PERMISSION,

    /** 内容被拦截：内容过滤、上下文长度超限等。 */
    CONTENT,

    /** 服务端错误：5xx。 */
    SERVER,

    /** 局域网本地网络权限（Android 17 ACCESS_LOCAL_NETWORK 一类）。 */
    LOCAL_NETWORK,

    /** 无法归类的未知错误。 */
    UNKNOWN,
}

/**
 * 错误恢复动作可跳转的目标。
 *
 * 取值对齐现有 [com.sukisu.ultra.ai.api.AiSettingsTarget]：
 * - [OPEN_AI_SETTINGS] → 落到 AI 设置（端点 / 密钥 / 模型分组）；
 * - [OPEN_SEARCH_SETTINGS] → 搜索分组；
 * - [OPEN_WRITE_PERMISSIONS] → 写入权限分组；
 * - [OPEN_NETWORK_SETTINGS] → 项目当前没有系统网络设置跳转能力，集成层若未提供则按 [NONE] 处理，不编造 URL；
 * - [RETRY] → 重新发送上一条；
 * - [NONE] → 不提供跳转动作。
 */
enum class AiErrorRecoveryTarget {
    OPEN_AI_SETTINGS,
    OPEN_NETWORK_SETTINGS,
    OPEN_WRITE_PERMISSIONS,
    OPEN_SEARCH_SETTINGS,
    RETRY,
    NONE,
}

/** 一条可执行的恢复动作。[url] 仅在项目已有官方帮助 / GitHub 链接时填，否则为 null。 */
data class AiErrorAction(
    val label: String,
    val target: AiErrorRecoveryTarget,
    val url: String? = null,
)

/** 错误上屏的完整呈现：分类标题、原始消息、动作列表、是否可重试、是否允许复制。 */
data class AiErrorPresentation(
    val kind: AiErrorKind,
    val title: String,
    val message: String,
    val actions: List<AiErrorAction>,
    val retryable: Boolean,
    val canCopy: Boolean = true,
)

/** 瞬态错误集合：只有这一类才允许提示「重试」，避免把配置 / 权限 / 内容类错误误导成点一下就好。 */
private val RETRYABLE_KINDS = setOf(
    AiErrorKind.NETWORK,
    AiErrorKind.TIMEOUT,
    AiErrorKind.RATE_LIMIT,
    AiErrorKind.SERVER,
)

/** 中英文关键词匹配（大小写不敏感）。 */
private fun containsAny(lower: String, vararg keys: String): Boolean =
    keys.any { lower.contains(it) }

/** 从错误文案里抽出三位 HTTP 状态码；抽不到返回 null。 */
private fun httpStatusCode(lower: String): Int? {
    val match = Regex("""\b([45]\d{2})\b""").find(lower) ?: return null
    return match.value.toIntOrNull()
}

/**
 * 把原始错误文案稳定分类成 [AiErrorPresentation]。
 *
 * 判定顺序：先看 HTTP 状态码（401/403、429、4xx、5xx），再按关键词优先级匹配
 * （超时 → 局域网 → 网络不可达 → 认证 → 限流 → 内容拦截 → 权限 → 配置 → 服务端），
 * 都没命中落到 [AiErrorKind.UNKNOWN]。
 */
fun classifyAiError(raw: String?): AiErrorPresentation {
    val text = raw?.trim().orEmpty()
    if (text.isEmpty()) {
        return AiErrorPresentation(
            kind = AiErrorKind.UNKNOWN,
            title = DEFAULT_TITLE,
            message = "",
            actions = emptyList(),
            retryable = false,
        )
    }
    val lower = text.lowercase()

    val code = httpStatusCode(lower)
    val kind = when (code) {
        401, 403 -> AiErrorKind.AUTH
        429 -> AiErrorKind.RATE_LIMIT
        in 500..599 -> AiErrorKind.SERVER
        in 400..499 -> AiErrorKind.CONFIG
        else -> null
    } ?: when {
        containsAny(lower, "timeout", "timed out", "超时", "sockettimeout", "interruptedioexception") ->
            AiErrorKind.TIMEOUT

        containsAny(
            lower,
            "local network", "局域网", "内网", "access_local_network",
            "192.168.", "10.0.", "172.16.", "172.17.", "172.18.", "172.19.",
            "172.20.", "172.21.", "172.22.", "172.23.", "172.24.", "172.25.",
            "172.26.", "172.27.", "172.28.", "172.29.", "172.30.", "172.31.",
        ) -> AiErrorKind.LOCAL_NETWORK

        containsAny(
            lower,
            "offline", "no network", "network unreachable", "unable to resolve",
            "unknownhost", "connectexception", "connection refused", "connection failed",
            "无法连接", "未连接到网络", "网络不可用", "not connected to network",
        ) -> AiErrorKind.NETWORK

        containsAny(
            lower,
            "unauthorized", "invalid api key", "api key", "api-key", "密钥",
            "missing key", "invalid token", "forbidden", "认证失败",
            "token 无效", "invalid credentials",
        ) -> AiErrorKind.AUTH

        containsAny(
            lower,
            "rate limit", "rate limited", "too many requests", "频繁", "限流", "throttl",
        ) -> AiErrorKind.RATE_LIMIT

        containsAny(
            lower,
            "context length", "context window", "maximum context", "context window exceeded",
            "token limit", "content filter", "content_filter", "policy violation",
            "sensitive content", "blocked by content", "上下文", "内容被过滤", "上下文超长",
        ) -> AiErrorKind.CONTENT

        containsAny(
            lower,
            "permission", "scope", "授权", "denied", "write permission", "write scope",
            "权限", "权限被拒绝", "权限不足",
        ) -> AiErrorKind.PERMISSION

        containsAny(
            lower,
            "endpoint", "address required", "model required", "地址未配置", "模型未配置",
            "未配置", "configuration", "bad request", "not found", "payload too large",
            "unprocessable",
        ) -> AiErrorKind.CONFIG

        containsAny(
            lower,
            "server error", "internal server", "upstream", "服务器错误", "服务端错误",
        ) -> AiErrorKind.SERVER

        else -> AiErrorKind.UNKNOWN
    }

    return presentationFor(kind, text)
}

/** 按分类组装标题 / 动作 / 可重试标记；原始消息原样保留在 [AiErrorPresentation.message]。 */
private fun presentationFor(kind: AiErrorKind, text: String): AiErrorPresentation {
    val (title, actions) = when (kind) {
        AiErrorKind.NETWORK -> TITLE_NETWORK to listOf(RETRY_ACTION)
        AiErrorKind.TIMEOUT -> TITLE_TIMEOUT to listOf(RETRY_ACTION)
        AiErrorKind.AUTH -> TITLE_AUTH to listOf(OPEN_AI_SETTINGS_ACTION)
        AiErrorKind.RATE_LIMIT -> TITLE_RATE_LIMIT to listOf(RETRY_ACTION)
        AiErrorKind.CONFIG -> TITLE_CONFIG to listOf(OPEN_AI_SETTINGS_ACTION)
        AiErrorKind.PERMISSION -> TITLE_PERMISSION to listOf(OPEN_WRITE_PERMISSIONS_ACTION)
        AiErrorKind.CONTENT -> TITLE_CONTENT to emptyList()
        AiErrorKind.SERVER -> TITLE_SERVER to listOf(RETRY_ACTION)
        AiErrorKind.LOCAL_NETWORK -> TITLE_LOCAL_NETWORK to listOf(OPEN_AI_SETTINGS_ACTION)
        AiErrorKind.UNKNOWN -> DEFAULT_TITLE to emptyList()
    }
    return AiErrorPresentation(
        kind = kind,
        title = title,
        message = text,
        actions = actions,
        retryable = kind in RETRYABLE_KINDS,
    )
}

/** 便捷判定：该错误是否属于瞬态、允许提示重试。 */
fun isRetryableAiError(raw: String?): Boolean = classifyAiError(raw).retryable

/** 空串 / null 兜底的对外入口，语义同 [classifyAiError]。 */
fun presentAiError(raw: String?): AiErrorPresentation = classifyAiError(raw)

// ---- 多条 ERROR 消息清理纯函数（只操作 role / content / id） ----

/** 移除时间线里全部 ERROR 消息；非错误消息原样保留顺序。 */
fun clearAllErrorMessages(messages: List<AiChatMessage>): List<AiChatMessage> =
    messages.filterNot { it.role == AiMessageRole.ERROR }

/** 关闭一条指定 id 的 ERROR 消息；非错误消息与其他错误消息原样保留。 */
fun dismissErrorMessage(messages: List<AiChatMessage>, id: String): List<AiChatMessage> =
    messages.filterNot { it.role == AiMessageRole.ERROR && it.id == id }

/**
 * 对内容相同的 ERROR 消息去重，保留原始时间线位置。
 *
 * @param keepLast true 时保留每组重复里的最后一条（横幅 / 时间线里最新的一次错误）；
 *   false 时保留第一条。非 ERROR 消息不参与去重。
 */
fun dedupeErrorMessages(
    messages: List<AiChatMessage>,
    keepLast: Boolean = true,
): List<AiChatMessage> {
    val errors = messages.withIndex().filter { it.value.role == AiMessageRole.ERROR }
    if (errors.isEmpty()) return messages
    val keepIndexes: Set<Int> = errors
        .groupBy({ it.value.content }) { it.index }
        .mapValues { entry -> if (keepLast) entry.value.last() else entry.value.first() }
        .values
        .toSet()
    return messages.withIndex()
        .filter { it.value.role != AiMessageRole.ERROR || it.index in keepIndexes }
        .map { it.value }
}

// ---- 展示常量（暂不入 strings，集成负责人后续接多语言） ----

private const val DEFAULT_TITLE = "未知错误 · Unknown error"
private const val TITLE_NETWORK = "网络不可达 · Network unreachable"
private const val TITLE_TIMEOUT = "请求超时 · Request timed out"
private const val TITLE_AUTH = "密钥或认证无效 · Invalid credentials"
private const val TITLE_RATE_LIMIT = "请求过于频繁 · Rate limited"
private const val TITLE_CONFIG = "配置有误 · Configuration issue"
private const val TITLE_PERMISSION = "缺少必要权限 · Permission required"
private const val TITLE_CONTENT = "内容被拦截 · Content filtered"
private const val TITLE_SERVER = "服务端错误 · Server error"
private const val TITLE_LOCAL_NETWORK = "局域网网络权限 · Local network"

private val RETRY_ACTION = AiErrorAction("重试", AiErrorRecoveryTarget.RETRY)
private val OPEN_AI_SETTINGS_ACTION =
    AiErrorAction("检查 AI 设置", AiErrorRecoveryTarget.OPEN_AI_SETTINGS)
private val OPEN_WRITE_PERMISSIONS_ACTION =
    AiErrorAction("查看写入权限", AiErrorRecoveryTarget.OPEN_WRITE_PERMISSIONS)
