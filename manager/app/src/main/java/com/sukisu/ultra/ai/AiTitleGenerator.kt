package com.sukisu.ultra.ai

/**
 * 会话标题生成器：复用主对话的 endpoint 发一次最小请求，让模型把首轮问答
 * 概括成简短标题。
 *
 * 标题只是锦上添花，任何失败（网络、鉴权、解析、空结果）都返回 null，
 * 绝不能影响主对话。
 */
object AiTitleGenerator {

    /** 固定的中文标题提示词。 */
    private const val SYSTEM_PROMPT =
        "你是标题生成器。用 8 到 14 个汉字概括下面这段对话的主题，只输出标题本身：" +
            "不要引号、不要句号、不要解释、不要换行。"

    /** 首条用户消息与首条回复各自最多截取的字数。 */
    private const val MAX_INPUT_CHARS = 1000

    /** 清洗后的标题最长字数。 */
    private const val MAX_TITLE_CHARS = 24

    /**
     * 标题请求的最大 token 数。必须大于 Anthropic 高推理档的 budget_tokens(3072)，
     * 否则接口会直接报 400；正常标题远用不到这么多。
     */
    private const val MAX_TITLE_TOKENS = 4096

    /** 需要从标题首尾去掉的引号/书名号；空白由 isWhitespace 处理。 */
    private val TITLE_TRIM_CHARS = charArrayOf(
        '"', '\'', '“', '”', '‘', '’', '「', '」', '『', '』', '《', '》',
    )

    /** 会话进行中更新标题：允许沿用旧标题，只有主题变了才换。 */
    private const val REFRESH_PROMPT =
        "你是会话标题生成器。根据下面正在进行的对话，用 8 到 14 个汉字概括当前会话的主题。" +
            "如果已有标题仍然准确可以沿用；对话主题已经变化时，必须换成更贴切的新标题。" +
            "只输出标题本身：不要引号、不要句号、不要解释、不要换行。"

    /** 更新标题时最多回看的对话条数。 */
    private const val MAX_CONTEXT_TURNS = 8

    /** 更新标题时每条消息最多截取的字数。 */
    private const val MAX_CONTEXT_CHARS = 600

    /**
     * 首轮生成会话标题。保留给首轮使用，行为与旧版一致。
     */
    suspend fun generate(config: AiConfig, firstUser: String, firstReply: String): String? {
        val content = buildString {
            append(firstUser.trim().take(MAX_INPUT_CHARS))
            val reply = firstReply.trim().take(MAX_INPUT_CHARS)
            if (reply.isNotEmpty()) {
                append("\n---\n")
                append(reply)
            }
        }
        return request(config, SYSTEM_PROMPT, content)
    }

    /**
     * 根据当前会话内容刷新标题；[previousTitle] 会一并交给模型，让它决定沿用还是改写。
     *
     * 传进来的 [turns] 应只包含 user/assistant 文本，tool 消息不参与概括。
     */
    suspend fun refresh(config: AiConfig, previousTitle: String, turns: List<AiTurn>): String? {
        val context = turns
            .filter { it.role == "user" || it.role == "assistant" }
            .filter { it.content.isNotBlank() }
            .takeLast(MAX_CONTEXT_TURNS)
            .joinToString("\n\n") { turn ->
                val label = if (turn.role == "user") "用户" else "助手"
                label + "：" + turn.content.trim().take(MAX_CONTEXT_CHARS)
            }
        if (context.isBlank()) return null
        val content = buildString {
            if (previousTitle.isNotBlank()) {
                append("当前标题：")
                append(previousTitle.trim())
                append("\n\n")
            }
            append(context)
        }
        return request(config, REFRESH_PROMPT, content)
    }

    /** 真正发请求：标题失败一律返回 null，绝不外抛。 */
    private suspend fun request(config: AiConfig, systemPrompt: String, userContent: String): String? =
        runCatching {
            if (!config.isConfigured) return@runCatching null
            if (userContent.isBlank()) return@runCatching null

            // 标题走快速模型；endpoint 与鉴权沿用主配置。
            // 注意：高级模式下 AiApi 以 advancedOptions.temperature 为准，
            // 这里仍保留高级模式的 headers/extraBody，避免破坏自定义网关。
            // 快速任务不需要推理：默认关；如果该模型不接受「关」，回落到最低档重试一次。
            val task = AiSettings.fastTask(config, temperature = 0.2f)
            val titleConfig = task.config
            val titleModel = task.modelId
            val messages = listOf(
                AiApiMessage("system", systemPrompt),
                AiApiMessage("user", userContent),
            )
            val completion = try {
                AiApiClient.complete(
                    config = titleConfig,
                    messages = messages,
                    tools = emptyList(),
                    useTools = false,
                    maxTokens = MAX_TITLE_TOKENS,
                    modelIdOverride = titleModel,
                )
            } catch (error: Exception) {
                if (titleConfig.thinkingMode != AiThinkingMode.OFF) throw error
                // 不支持「关闭推理」的网关：退到最低档再试一次。
                AiApiClient.complete(
                    config = titleConfig.copy(thinkingMode = AiThinkingMode.LOW),
                    messages = messages,
                    tools = emptyList(),
                    useTools = false,
                    maxTokens = MAX_TITLE_TOKENS,
                    modelIdOverride = titleModel,
                )
            }
            sanitize(completion.text)
        }.getOrNull()

    /** 去掉首尾空白/引号/书名号，只保留第一行，并截断到 [MAX_TITLE_CHARS]。 */
    private fun sanitize(raw: String): String? {
        val firstLine = raw.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
        val cleaned = firstLine
            .trim { it.isWhitespace() || it in TITLE_TRIM_CHARS }
            .take(MAX_TITLE_CHARS)
            .trim { it.isWhitespace() || it in TITLE_TRIM_CHARS }
        return cleaned.ifBlank { null }
    }
}
