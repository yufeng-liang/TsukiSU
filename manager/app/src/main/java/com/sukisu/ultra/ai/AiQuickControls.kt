package com.sukisu.ultra.ai

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.sukisu.ultra.R

/**
 * 聊天输入框上方快捷控制需要的最小数据：当前模型、可选模型、推理档位、搜索服务商状态。
 *
 * 这些计算两个外壳（Miuix / Material3）都要用，所以放这里，UI 文件只负责画。
 */

/** 可切换的模型条目。 */
internal data class AiQuickModel(
    val id: String,
    val label: String,
)

/** 联网搜索里一个服务商的当前状态。 */
internal data class AiQuickSearchProvider(
    val provider: AiSearchProvider,
    val enabled: Boolean,
    val configured: Boolean,
)

/** 当前供应商下能聊天的模型；图片模型不参与对话，不出现在切换列表里。 */
internal fun AiConfig.quickModels(): List<AiQuickModel> {
    val resolved = AiSettings.resolveActiveProvider(this)
    return resolved.provider?.models.orEmpty()
        .filterNot { it.looksLikeImageModel() }
        .map { AiQuickModel(it.id, it.displayLabel()) }
}

/** 输入框上的模型名与列表选中口径统一，走 [displayLabel]。 */
internal fun AiConfig.quickModelLabel(): String {
    val resolved = AiSettings.resolveActiveProvider(this)
    val model = resolved.model ?: resolved.provider?.models?.firstOrNull { it.id == resolved.modelId }
    return model?.displayLabel()?.takeIf { it.isNotBlank() }
        ?: resolved.modelId.ifBlank { model?.id.orEmpty() }
}

/**
 * 模型显示标签：display_name + 从 id 前缀自动派生的短分组（如 "GLM-5.3-Flash · qwenwork"）。
 *
 * 规则：
 * - id 形如 "前缀/模型"，取第一个 "/" 前的前缀作为分组；auto、group 等前缀也照常显示，
 *   以便区分大量同名的 display_name；
 * - display_name 为空时直接回退 id（此时 id 已含前缀，不再重复追加）；
 * - 少数只有中文名的条目补上产品名，避免裸「标准 / 高级」。
 */
internal fun AiModelInfo.displayLabel(): String {
    val base = name.trim().takeIf { it.isNotBlank() } ?: return id
    val cleaned = CLEAN_MODEL_NAMES[base] ?: base
    val group = id.substringBefore("/", missingDelimiterValue = "").trim()
    return if (group.isEmpty()) cleaned else "$cleaned · $group"
}

private val CLEAN_MODEL_NAMES = mapOf(
    "标准" to "QwenWork 标准",
    "高级" to "QwenWork 高级",
)

/** 该模型支持的推理档位；模型未知或明确不支持推理时只有「自动」。 */
internal fun AiConfig.quickThinkingModes(): List<AiThinkingMode> {
    val modes = AiSettings.activeModel(this).supportedReasoningModes()
    if (modes.isEmpty()) return listOf(AiThinkingMode.AUTO)
    // 与设置页口径对齐：只要模型支持推理，「关闭」就必须可选，
    // 否则聊天页无法临时关掉推理（模型能力枚举里本来没有 OFF 这一项）。
    if (AiThinkingMode.OFF in modes) return modes
    val autoIndex = modes.indexOf(AiThinkingMode.AUTO)
    if (autoIndex < 0) return listOf(AiThinkingMode.AUTO, AiThinkingMode.OFF) + modes
    return modes.toMutableList().apply { add(autoIndex + 1, AiThinkingMode.OFF) }
}

/** 当前档位：不在支持列表里就显示「自动」，和请求侧的回落口径一致。 */
internal fun AiConfig.quickThinkingMode(): AiThinkingMode {
    val modes = quickThinkingModes()
    return if (thinkingMode in modes) thinkingMode else AiThinkingMode.AUTO
}

/** 联网搜索的服务商状态，按自动链顺序排列。 */
internal fun AiSearchConfig.quickSearchProviders(): List<AiQuickSearchProvider> =
    order.distinct().map {
        AiQuickSearchProvider(
            provider = it,
            enabled = isEnabled(it),
            configured = isConfigured(it),
        )
    }

/**
 * 模型展示名本地化：[displayLabel] 里少量内置产品名（「QwenWork 标准 / 高级」）先按兜底映射
 * 生成中文串，真正渲染时在组合层把这两个固定串替换成当前语言文案；逻辑枚举与 id 不变。
 */
@Composable
internal fun String.localizedModelLabel(): String {
    // displayLabel 可能带「 · 分组」后缀，产品名在「 · 」前，先按前缀替换、再把后缀拼回。
    val parts = split(" · ", limit = 2)
    val head = parts[0].trim()
    val localized = when (head) {
        "QwenWork 标准" -> stringResource(R.string.ai_fix_ui_model_group_qwenwork_standard)
        "QwenWork 高级" -> stringResource(R.string.ai_fix_ui_model_group_qwenwork_advanced)
        else -> head
    }
    return if (parts.size == 2) "$localized · ${parts[1]}" else localized
}
