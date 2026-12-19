package com.sukisu.ultra.ai

import androidx.annotation.StringRes
import com.sukisu.ultra.R
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * 内置提问卡的 emoji 语义分类。
 *
 * 界面保持 emoji 风格；内置卡片从这里拿语义 emoji，模型生成的卡片由模型直接返回语义 emoji，
 * 解析时校验必须是单个 emoji，不合法再按 [key] 回落或使用 [SPARKLE]。
 */
enum class AiPromptIcon(val key: String, val emoji: String) {
    DEVICE("device", "\uD83D\uDCF1"),
    DETECTOR("detector", "\uD83D\uDD0D"),
    UPDATE("update", "\uD83D\uDD04"),
    FLASH("flash", "\uD83D\uDCE6"),
    SHIELD("shield", "\uD83D\uDEE1\uFE0F"),
    MARKET("market", "\uD83E\uDDE9"),
    COMMUNITY("community", "\uD83D\uDCAC"),
    BACKUP("backup", "\uD83D\uDCBE"),
    THEME("theme", "\uD83C\uDFA8"),
    ROOT("root", "\uD83D\uDC51"),
    LOG("log", "\uD83E\uDDF0"),
    EXTENSION("extension", "\u2699\uFE0F"),
    SPARKLE("sparkle", "\u2728");

    companion object {
        fun fromKey(raw: String?): AiPromptIcon {
            val normalized = raw?.trim()?.lowercase().orEmpty()
            return entries.firstOrNull { it.key == normalized } ?: SPARKLE
        }
    }
}

/** 欢迎页上一张可点击的提问卡片；本地预置与模型生成的卡片最终都转成这个结构。 */
data class AiStarterCard(
    val title: String,
    val prompt: String,
    val emoji: String,
)

/**
 * 本地内置的一张欢迎页提问卡。
 *
 * 标题只用于卡片展示和未配置模型时的兜底建议，[promptRes] 才是真正发给助手的文本。
 * 每张卡都对应一项助手真正具备的本地能力（设备巡检、Detector 排查、模块刷入、备份等），
 * 避免模板把用户引到助手做不到或只能泛泛而谈的话题；对应回复策略见
 * AiTools.buildSystemPrompt 的「Starter-task playbooks」。
 */
internal data class AiWelcomePrompt(
    @StringRes val titleRes: Int,
    @StringRes val promptRes: Int,
    val icon: AiPromptIcon,
)

/**
 * 欢迎页三套内置卡片的唯一数据源。Material 与 Miuix 两套聊天页都从这里取，
 * 不再各自维护一份，防止一边改了另一边漏改。
 */
internal object AiWelcomePrompts {
    val pages: List<List<AiWelcomePrompt>> = listOf(
        // 第一页：常用巡检与模块操作
        listOf(
            AiWelcomePrompt(R.string.ai_starter_device_title, R.string.ai_starter_device_prompt, AiPromptIcon.DEVICE),
            AiWelcomePrompt(R.string.ai_starter_red_title, R.string.ai_starter_red_prompt, AiPromptIcon.DETECTOR),
            AiWelcomePrompt(R.string.ai_starter_update_title, R.string.ai_starter_update_prompt, AiPromptIcon.UPDATE),
            AiWelcomePrompt(R.string.ai_starter_flash_title, R.string.ai_starter_flash_prompt, AiPromptIcon.FLASH),
        ),
        // 第二页：隐藏环境与进阶能力
        listOf(
            AiWelcomePrompt(R.string.ai_starter_hide_title, R.string.ai_starter_hide_prompt, AiPromptIcon.SHIELD),
            AiWelcomePrompt(R.string.ai_starter_pick_title, R.string.ai_starter_pick_prompt, AiPromptIcon.MARKET),
            AiWelcomePrompt(R.string.ai_starter_coolapk_title, R.string.ai_starter_coolapk_prompt, AiPromptIcon.COMMUNITY),
            AiWelcomePrompt(R.string.ai_starter_backup_title, R.string.ai_starter_backup_prompt, AiPromptIcon.BACKUP),
        ),
        // 第三页：个性化与系统体检
        listOf(
            AiWelcomePrompt(R.string.ai_starter_theme_title, R.string.ai_starter_theme_prompt, AiPromptIcon.THEME),
            AiWelcomePrompt(R.string.ai_starter_su_title, R.string.ai_starter_su_prompt, AiPromptIcon.ROOT),
            AiWelcomePrompt(R.string.ai_starter_log_title, R.string.ai_starter_log_prompt, AiPromptIcon.LOG),
            AiWelcomePrompt(R.string.ai_starter_ext_title, R.string.ai_starter_ext_prompt, AiPromptIcon.EXTENSION),
        ),
    )
}

/**
 * Models sometimes wrap suggestions in Markdown, bullets, numbering or
 * control characters; chips must contain clean plain text. Long strings are
 * cut at a word boundary instead of being dropped, so a model that ignores
 * the length limit still produces usable chips.
 */
internal fun sanitizeAiSuggestion(raw: String): String? =
    sanitizeAiPlainText(raw, maxLength = 90)?.takeIf { it.length in 2..90 }

private fun sanitizeAiPlainText(raw: String, maxLength: Int): String? {
    var text = raw
        .replace(Regex("```[A-Za-z0-9_-]*"), " ")
        .replace("```", " ")
        .replace("`", "")
        .replace(Regex("""\[([^]]+)]\([^)]*\)"""), "$1")
        .replace(Regex("""[*_#>~]"""), "")
        .replace(Regex("[\\u0000-\\u001F\\u007F]"), "")
        .replace(Regex("[\\u200B-\\u200D\\uFE0E\\uFE0F\\uFEFF]"), "")
        .replace('\uFFFD', ' ')
        .replace(Regex("\\s+"), " ")
        .trim()
        .trim('"', '\'', ' ', '-', '•', '·')
        .trim()
    text = text.replace(Regex("^\\s*(?:\\d+[.)、]|[-•·])\\s*"), "").trim()
    if (text.isEmpty() || text.startsWith("{") || text.startsWith("[")) return null
    if (text.length > maxLength) {
        val cut = text.take(maxLength)
        val lastSpace = cut.lastIndexOf(' ')
        text = if (lastSpace >= maxLength / 3) cut.substring(0, lastSpace).trimEnd() else cut
    }
    return text.takeIf { it.isNotEmpty() }
}

/**
 * 解析模型为欢迎页生成的卡片列表。
 *
 * 要求模型返回 `{"cards":[{"title","prompt","emoji"}]}`，也兼容直接返回数组和旧的 `icon` 字段；
 * 任何字段不合法的条目单独丢弃，不会让整批失败。标题与提示词都做去 Markdown、去控制字符和长度
 * 限制；emoji 必须是单个 emoji，不合法时按 `icon` 分类回落或使用 ✨。与 [excludedTitles] 重复
 * （忽略大小写与空白）的卡片会被过滤掉，保证「换一批」真的换内容。
 */
internal fun parseAiStarterCards(
    raw: String,
    excludedTitles: Set<String> = emptySet(),
    maxCards: Int = 8,
): List<AiStarterCard> {
    val cleaned = raw.trim()
        .removePrefix("```json")
        .removePrefix("```JSON")
        .removePrefix("```")
        .removeSuffix("```")
        .trim()
    val element = runCatching { Json.parseToJsonElement(cleaned) }.getOrNull() ?: return emptyList()
    val array: JsonArray = when (element) {
        is JsonArray -> element
        is JsonObject -> element["cards"] as? JsonArray ?: return emptyList()
        else -> return emptyList()
    }
    val excluded = excludedTitles
        .map { normalizeStarterKey(it) }
        .filter { it.isNotEmpty() }
        .toSet()
    val seenTitles = excluded.toMutableSet()
    val seenPrompts = mutableSetOf<String>()
    val result = mutableListOf<AiStarterCard>()
    for (item in array) {
        if (result.size >= maxCards) break
        val obj = item as? JsonObject ?: continue
        val title = sanitizeAiStarterField(obj.stringField("title"), maxLength = 24) ?: continue
        val prompt = sanitizeAiStarterField(obj.stringField("prompt"), maxLength = 140) ?: continue
        if (title.length < 2 || prompt.length < 6) continue
        val titleKey = normalizeStarterKey(title)
        val promptKey = normalizeStarterKey(prompt)
        if (titleKey in seenTitles || promptKey in seenPrompts) continue
        seenTitles += titleKey
        seenPrompts += promptKey
        val iconField = obj.stringField("icon")
        val emoji = sanitizeStarterEmoji(obj.stringField("emoji"))
            ?: sanitizeStarterEmoji(iconField)
            ?: AiPromptIcon.fromKey(iconField).emoji
        result += AiStarterCard(
            title = title,
            prompt = prompt,
            emoji = emoji,
        )
    }
    return result
}

/**
 * 只接受单个语义 emoji：拒绝字母、数字、中文、标点和多字符文字，也拒绝两个并排的 emoji
 * 或只有变体选择符的空白值。ZWJ 连接的组合 emoji（如 👨‍💻）和肤色修饰视为一个整体。
 */
internal fun sanitizeStarterEmoji(raw: String?): String? {
    val value = raw?.trim().orEmpty()
    if (value.isEmpty()) return null
    val codePoints = value.codePoints().toArray()
    if (codePoints.size > 12) return null
    var sawBase = false
    var baseCount = 0
    var afterJoiner = false
    var regionalCount = 0
    for (cp in codePoints) {
        when {
            cp == 0x200D -> {
                if (!sawBase || afterJoiner) return null
                afterJoiner = true
            }
            cp == 0xFE0F || cp == 0xFE0E || cp == 0x20E3 ||
                cp in 0x1F3FB..0x1F3FF -> {
                if (!sawBase) return null
                afterJoiner = false
            }
            isEmojiBaseCodePoint(cp) -> {
                if (cp in 0x1F1E6..0x1F1FF) {
                    // 国旗由两个区域指示符组成，算一个 emoji。
                    if (!afterJoiner) {
                        if (regionalCount == 0) baseCount++
                        else if (regionalCount >= 2) return null
                    }
                    regionalCount++
                } else if (!afterJoiner) {
                    baseCount++
                }
                sawBase = true
                afterJoiner = false
            }
            else -> return null
        }
    }
    if (!sawBase || afterJoiner || baseCount != 1) return null
    return value
}

private fun isEmojiBaseCodePoint(cp: Int): Boolean =
    (cp in 0x1F000..0x1FAFF) ||
        (cp in 0x2300..0x23FF) ||
        (cp in 0x2600..0x27BF) ||
        (cp in 0x2B00..0x2BFF) ||
        cp == 0x203C || cp == 0x2049 || cp == 0x2122 || cp == 0x2139

private fun JsonObject.stringField(name: String): String? =
    (this[name] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull

private fun normalizeStarterKey(value: String): String =
    value.filterNot { it.isWhitespace() || it in "，。,.!！?？:：;；\"'“”‘’" }.lowercase()

private fun sanitizeAiStarterField(raw: String?, maxLength: Int): String? {
    val value = raw?.trim().orEmpty()
    if (value.isEmpty()) return null
    // 模型偶尔会把整段 JSON 再塞进字段；出现花括号/方括号的一律不当正常卡片文案。
    if (value.startsWith("{") || value.startsWith("[") || value.contains("```")) return null
    return sanitizeAiPlainText(value, maxLength)
}