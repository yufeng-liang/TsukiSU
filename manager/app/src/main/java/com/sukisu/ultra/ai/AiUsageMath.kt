package com.sukisu.ultra.ai

/**
 * Token 用量展示用到的纯计算。
 *
 * 抽成 internal 顶层函数而不是留在 Composable / ViewModel 里，一是 Material 与 Miuix
 * 两套用量卡共用同一套口径，二是这些公式可以直接跑 JVM 单测。
 */

/** 整轮平均生成速度（tok/s）：累计输出 token ÷ 各轮真正在吐字的时间之和。 */
internal fun aiTokenSpeed(outputTokens: Int, streamMs: Long): Int =
    if (outputTokens > 0 && streamMs > 0) (outputTokens * 1000L / streamMs).toInt() else 0

/**
 * 上下文占用百分比，四舍五入到整数。
 *
 * 以前用整数除法直接截断，26.6k / 1.0M = 2.66% 会显示成 2%，看起来像少算了一截。
 * 乘法用 Long，避免 contextTokens 很大（>21M）时 Int 溢出。
 */
internal fun aiContextPercent(contextTokens: Int, contextWindow: Int): Int {
    if (contextWindow <= 0 || contextTokens <= 0) return 0
    val percent = (contextTokens.toLong() * 100 + contextWindow / 2) / contextWindow
    return percent.toInt().coerceIn(0, 999)
}

/** 提示词缓存命中率（0~100），四舍五入；分母为整轮累计输入 token。 */
internal fun aiCacheHitPercent(cachedTokens: Int, inputTokens: Int): Int {
    if (inputTokens <= 0 || cachedTokens <= 0) return 0
    val percent = (cachedTokens.coerceAtMost(inputTokens).toLong() * 100 + inputTokens / 2) / inputTokens
    return percent.toInt().coerceIn(0, 100)
}

/**
 * 上下文占用快照：以上一次回复实际返回的输入 token + 输出 token 表示。
 *
 * 注意不能用整轮累计的 outputTokens（多轮工具调用会累加），优先使用最后一次请求的
 * [AiUsage.roundUsage]，没有时再退回合并后的 usage。
 */
data class AiContextUsage(
    val promptTokens: Int,
    val outputTokens: Int,
    val parts: AiContextParts? = null,
) {
    val totalTokens: Int get() = promptTokens + outputTokens
}

/** 把一次请求的 usage 转成上下文占用快照；没有有效输入 token 时返回 null。 */
internal fun AiUsage.toContextUsage(): AiContextUsage? {
    val prompt = contextInputTokens.takeIf { it > 0 } ?: inputTokens.takeIf { it > 0 } ?: return null
    return AiContextUsage(
        promptTokens = prompt,
        outputTokens = outputTokens.coerceAtLeast(0),
        parts = contextParts,
    )
}

/** 会话最近一条带有效用量的助手消息对应的上下文占用；没有数据返回 null。 */
internal fun latestContextUsage(messages: List<AiChatMessage>): AiContextUsage? {
    if (messages.isEmpty()) return null
    for (i in messages.lastIndex downTo 0) {
        val message = messages[i]
        if (message.role != AiMessageRole.ASSISTANT) continue
        val usage = message.roundUsage?.toContextUsage()
            ?: message.usage?.toContextUsage()
        if (usage != null) return usage
    }
    return null
}

/**
 * 载入会话时恢复上下文占用：摘要覆盖的前 [coveredTurns] 个可落盘轮次属于压缩前的旧上下文，
 * 即使其中最后一条回复带有 usage，也不代表当前发送窗口的占用；只在剩余轮次里找最近一次有效用量。
 */
internal fun contextUsageAfterCovered(
    messages: List<AiChatMessage>,
    coveredTurns: Int,
): AiContextUsage? {
    if (coveredTurns <= 0) return latestContextUsage(messages)
    var remaining = coveredTurns
    val suffix = ArrayList<AiChatMessage>(messages.size)
    for (message in messages) {
        if (remaining > 0 && message.isPersistedTurn()) {
            remaining--
            continue
        }
        suffix += message
    }
    return latestContextUsage(suffix)
}

/** 粗略估算一段文本的 token 数（与上下文构成估算同一口径：CJK 约 1 字 1 token，ASCII 约 4 字符 1 token）。 */
internal fun estimateTextTokens(text: String): Int {
    if (text.isEmpty()) return 0
    var units = 0L
    for (ch in text) {
        units += if (ch.code >= 0x2E80) 4L else 1L
    }
    return ((units + 3L) / 4L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
}

/**
 * 上下文构成估算（系统提示 / 工具定义 / 历史对话 / 工具结果 / 当前请求）。
 *
 * API 只返回 prompt 总 token，不会给分段明细，所以先按文本长度估算各段相对权重，
 * 再整体缩放到真实的 inputTokens，保证各项之和恰好等于总输入。
 *
 * 权重不能用统一的「4 字符 = 1 token」：那是英文/ASCII 的经验值，而系统提示基本是中文。
 * 多数分词器里一个汉字约 1 token（DeepSeek/Qwen 约 0.6，GPT 系约 1~2），
 * 统一按 4 字符 1 token 会把中文段压到实际权重的四分之一左右，
 * 归一化后「系统提示」被明显低估、「工具定义」（英文 JSON）被高估。
 * 这里以「四分之一 token」为整数单位：ASCII 字符 1 单位，CJK/全角字符 4 单位。
 */
internal fun estimateContextParts(
    messages: List<AiApiMessage>,
    tools: List<AiToolSpec>,
    actualInput: Int,
): AiContextParts {
    fun units(text: String): Long {
        var total = 0L
        for (ch in text) {
            total += if (ch.code >= 0x2E80) 4L else 1L
        }
        return total
    }

    // 每个工具的固定结构开销（字段名、引号、花括号等），按旧口径 24 字符折算；
    // 整张工具表再留 80 字符的请求包裹开销。
    val systemUnits = messages.filter { it.role == "system" }.sumOf { units(it.content) }
    val toolUnits = tools.sumOf {
        units(it.name) + units(it.description) + units(it.parameters.toString()) + 24L
    } + 80L
    val lastUserIndex = messages.indexOfLast { it.role == "user" }
    var historyUnits = 0L
    var toolResultUnits = 0L
    var userUnits = 0L
    messages.forEachIndexed { index, message ->
        when {
            message.role == "system" -> Unit
            message.role == "tool" -> toolResultUnits += units(message.content) + 16L
            index == lastUserIndex && message.role == "user" -> {
                // 图片没有公开的计费口径，沿用旧的 512 字符/张占位（约 128 token）。
                userUnits += units(message.content) + message.images.size * 512L
            }
            else -> {
                val calls = message.toolCalls.sumOf {
                    units(it.name) + units(it.arguments) + 16L
                }
                historyUnits += units(message.content) + calls + 8L
            }
        }
    }
    val raw = listOf(systemUnits, toolUnits, historyUnits, toolResultUnits, userUnits)
    val rawTotal = raw.sum()
    if (rawTotal <= 0L) return AiContextParts()
    if (actualInput <= 0) {
        // 没有真实总输入时按 4 单位 = 1 token 粗略折算，仅作兜底（正常调用不会走到）。
        fun quarterToTokens(value: Long): Int = (value / 4L).toInt().coerceAtLeast(0)
        return AiContextParts(
            quarterToTokens(raw[0]),
            quarterToTokens(raw[1]),
            quarterToTokens(raw[2]),
            quarterToTokens(raw[3]),
            quarterToTokens(raw[4]),
        )
    }
    var assigned = 0L
    val scaled = raw.mapIndexed { index, value ->
        if (index == raw.lastIndex) {
            (actualInput - assigned).coerceAtLeast(0L)
        } else {
            (value * actualInput / rawTotal).coerceAtLeast(0L).also { assigned += it }
        }
    }
    return AiContextParts(
        system = scaled[0].toInt(),
        tools = scaled[1].toInt(),
        history = scaled[2].toInt(),
        toolResults = scaled[3].toInt(),
        user = scaled[4].toInt(),
    )
}