package com.sukisu.ultra.ai
import com.sukisu.ultra.R

/*
 * 设置页的纯逻辑层：Miuix 与 Material3 两套外壳共用同一份实现。
 *
 * 这里只放「不碰 Composable」的决定性代码：字符串/配置的解析与拼装、列表增删改、
 * 开关语义。这样两套外壳的界面可以长得不一样，行为却不会各改一套各自跑偏。
 */

// ---------------------------------------------------------------- MCP 认证

/**
 * MCP 服务器的认证方式。绝大多数远程 MCP 服务只要一个密钥：
 * Bearer 走 `Authorization: Bearer <key>`，ApiKey 走 `X-API-Key: <key>`；
 * 两者都不合适时才退回「自定义」，让用户手写完整的请求头。
 */
internal enum class McpAuthMode {
    Bearer,
    ApiKey,
    Custom,
}

internal fun McpAuthMode.labelRes(): Int = when (this) {
    McpAuthMode.Bearer -> R.string.ai_mcp_auth_bearer
    McpAuthMode.ApiKey -> R.string.ai_mcp_auth_api_key
    McpAuthMode.Custom -> R.string.ai_mcp_auth_custom
}

internal fun McpAuthMode.keyHintRes(): Int = when (this) {
    McpAuthMode.Bearer -> R.string.ai_mcp_key_hint_bearer
    McpAuthMode.ApiKey -> R.string.ai_mcp_key_hint_api_key
    McpAuthMode.Custom -> R.string.ai_mcp_custom_hint
}

/** 弹窗里的认证输入：认证方式 + 密钥 + 其他请求头（原样文本，每行一条）。 */
internal data class McpAuthInput(
    val mode: McpAuthMode,
    val key: String,
    val extraHeaders: String,
)

/**
 * 从已保存的请求头反推出认证方式：能认出 Bearer / X-API-Key 就把密钥单独拿出来，
 * 让用户在详情里还能「只改密钥」；认不出（或没有认证头）就整段落进自定义文本。
 */
internal fun detectMcpAuth(headers: Map<String, String>): McpAuthInput {
    val auth = headers.entries.firstOrNull { it.key.equals("Authorization", ignoreCase = true) }
    val bearer = auth?.value?.trim()?.takeIf { it.startsWith("Bearer ", ignoreCase = true) }
    if (auth != null && bearer != null) {
        return McpAuthInput(
            mode = McpAuthMode.Bearer,
            key = bearer.substring("Bearer ".length).trim(),
            extraHeaders = headersWithout(headers, auth.key),
        )
    }
    val apiKey = headers.entries.firstOrNull { it.key.equals("X-API-Key", ignoreCase = true) }
    if (apiKey != null) {
        return McpAuthInput(
            mode = McpAuthMode.ApiKey,
            key = apiKey.value.trim(),
            extraHeaders = headersWithout(headers, apiKey.key),
        )
    }
    return McpAuthInput(
        mode = McpAuthMode.Custom,
        key = "",
        extraHeaders = headers.entries.joinToString("\n") { "${it.key}: ${it.value}" },
    )
}

private fun headersWithout(headers: Map<String, String>, name: String): String = headers.entries
    .filterNot { it.key.equals(name, ignoreCase = true) }
    .joinToString("\n") { "${it.key}: ${it.value}" }

/** 把「认证方式 + 密钥 + 其他请求头」拼回请求头表；密钥为空时不写认证头。 */
internal fun buildMcpHeaders(mode: McpAuthMode, key: String, extraHeaders: String): Map<String, String> {
    if (mode == McpAuthMode.Custom) return parseHeaders(extraHeaders)
    val result = parseHeaders(extraHeaders).toMutableMap()
    val trimmed = key.trim()
    if (trimmed.isEmpty()) return result
    when (mode) {
        McpAuthMode.Bearer -> {
            result["Authorization"] = if (trimmed.startsWith("Bearer ", ignoreCase = true)) {
                trimmed
            } else {
                "Bearer $trimmed"
            }
        }
        McpAuthMode.ApiKey -> result["X-API-Key"] = trimmed
        McpAuthMode.Custom -> Unit
    }
    return result
}

// ------------------------------------------------------------ 联网搜索开关

/**
 * 点某个搜索服务开关后的新配置。
 *
 * 三条语义都是同一件事：总闸（[AiSearchConfig.searchEnabled]）不该在没有服务时还开着，
 * 也不该在用户明确点开某个服务时继续关着——
 * - 关掉最后一个服务 → 总闸跟随关闭；
 * - 总闸关着时点开某个服务 → 总闸自动打开；
 * - 其余情况保持总闸原样。
 */
internal fun toggleSearchProvider(
    config: AiSearchConfig,
    provider: AiSearchProvider,
    enabled: Boolean,
): AiSearchConfig {
    val nextEnabled = if (enabled) config.enabled + provider else config.enabled - provider
    val nextSearchEnabled = when {
        nextEnabled.isEmpty() -> false
        !config.searchEnabled && enabled -> true
        else -> config.searchEnabled
    }
    return config.copy(enabled = nextEnabled, searchEnabled = nextSearchEnabled)
}

/** 拖拽排序后的新顺序；下标越界时原样返回。 */
internal fun reorderSearchProviders(
    config: AiSearchConfig,
    from: Int,
    to: Int,
): AiSearchConfig {
    val next = config.order.toMutableList()
    if (from !in next.indices || to !in next.indices) return config
    next.add(to, next.removeAt(from))
    return config.copy(order = next)
}

// ------------------------------------------------------------- 提供商列表

/**
 * 新增条目统一带序号：把 template 里的 %1$d 换成第一个没被占用的序号。
 * 提供商「提供商 1/2/3」和会话「会话 1/2/3」共用这一条规则，用户一眼能分清谁是谁。
 */
internal fun nextNumberedName(existing: Collection<String>, template: String): String {
    val used = existing.map { it.trim() }.toSet()
    var index = 1
    while (true) {
        val candidate = String.format(template, index)
        if (candidate !in used) return candidate
        index++
    }
}

/** 保存编辑结果：已存在就原地更新，新增则追加到末尾。 */
internal fun upsertProvider(providers: List<AiProvider>, provider: AiProvider): List<AiProvider> =
    if (providers.any { it.id == provider.id }) {
        providers.map { if (it.id == provider.id) provider else it }
    } else {
        providers + provider
    }

/** 按 id 删除；允许删到空列表（最后一个提供商也能删）。 */
internal fun removeProvider(providers: List<AiProvider>, id: String): List<AiProvider> =
    providers.filterNot { it.id == id }

/**
 * 按 id 删除提供商，返回删除后的新配置（两套外壳共用，保证行为一致）。
 *
 * - 删掉的正好是当前提供商：回落到第一个剩下的，同步它的模型与推理档位；
 * - 删掉最后一个：清空旧的单配置字段（endpoint / apiKey / model 等），
 *   否则下次 [AiSettings.load] 会把残留的旧字段迁移成 legacy 提供商，看起来像“删了又回来”；
 * - id 不存在时原样返回（调用方可用结果是否变化判断是否命中）。
 */
internal fun removeProviderFromConfig(config: AiConfig, id: String): AiConfig {
    val remaining = removeProvider(config.providers, id)
    if (remaining.size == config.providers.size) return config
    if (remaining.isEmpty()) {
        return config.copy(
            providers = remaining,
            currentProviderId = "",
            currentModelId = "",
            endpoint = "",
            apiKey = "",
            model = "",
            fastModel = "",
            imageModel = "",
            format = AiProviderFormat.AUTO,
            thinkingMode = AiThinkingMode.AUTO,
        )
    }
    if (AiSettings.activeProvider(config)?.id == id) {
        val next = fallbackProvider(remaining, null) ?: return config
        return config.copy(
            providers = remaining,
            currentProviderId = next.id,
            currentModelId = next.modelId.ifBlank { next.models.firstOrNull()?.id.orEmpty() },
            thinkingMode = next.thinkingMode,
        )
    }
    return config.copy(providers = remaining)
}

// ------------------------------------------------------------- 会话列表

/**
 * 会话列表该展示哪些。
 *
 * 只列有内容的会话，免得空会话在弹窗里堆成一片「新对话」；当前会话即使还是空
 * 也留着，否则用户找不到自己正待着的那一个。
 */
internal fun visibleSessions(all: List<AiSession>, activeId: String): List<AiSession> =
    all.filter { it.turns.isNotEmpty() || it.id == activeId }

/** 选中的提供商没了之后该回落到谁：优先第一个剩下的。 */
internal fun fallbackProvider(providers: List<AiProvider>, currentId: String?): AiProvider? =
    providers.firstOrNull { it.id == currentId } ?: providers.firstOrNull()

// ------------------------------------------------------------ 自定义指令

/** 自定义指令的预设模板；填入后用户仍可继续修改。 */
internal enum class AiSystemPromptPreset(val labelRes: Int, val textRes: Int) {
    Humorous(R.string.ai_prompt_preset_humorous, R.string.ai_prompt_preset_humorous_text),
    Friendly(R.string.ai_prompt_preset_friendly, R.string.ai_prompt_preset_friendly_text),
    Plain(R.string.ai_prompt_preset_plain, R.string.ai_prompt_preset_plain_text),
    Teacher(R.string.ai_prompt_preset_teacher, R.string.ai_prompt_preset_teacher_text),
    Rigorous(R.string.ai_prompt_preset_rigorous, R.string.ai_prompt_preset_rigorous_text),
    Concise(R.string.ai_prompt_preset_concise, R.string.ai_prompt_preset_concise_text),
}

/** 把模板并入已有指令：已有内容就换行追加，重复的模板不重复添加。 */
internal fun mergePromptPreset(current: String, preset: String): String {
    val trimmed = current.trimEnd()
    if (trimmed.isBlank()) return preset
    if (trimmed.contains(preset)) return current
    return trimmed + "\n" + preset
}

/** 模板当前是否已填入指令：芯片据此显示选中态。 */
internal fun hasPromptPreset(current: String, preset: String): Boolean = current.contains(preset)

/** 从指令里摘掉模板：连同它带进来的那个换行一起删，避免留下空行。 */
internal fun removePromptPreset(current: String, preset: String): String {
    val index = current.indexOf(preset)
    if (index < 0) return current
    val before = current.substring(0, index).trimEnd()
    val after = current.substring(index + preset.length).trimStart()
    return when {
        before.isEmpty() -> after
        after.isEmpty() -> before
        else -> before + "\n" + after
    }
}

/** 点一下填入模板，再点一下连内容一起撤掉——芯片的选中态与输入框内容始终一致。 */
internal fun togglePromptPreset(current: String, preset: String): String =
    if (hasPromptPreset(current, preset)) removePromptPreset(current, preset) else mergePromptPreset(current, preset)

// ---------------------------------------------------------------- 连接测试

/**
 * 连接测试结果的归属键：地址、密钥、模型或请求格式任一发生变化，旧的测试结果就不该再显示。
 * 设置页拿它当 testState 的 remember key——切到别的模型后，按钮会自动回到「测试连接」，
 * 而不是继续显示上一个模型测出来的 OK。
 */
internal fun connectionTestKey(config: AiConfig): String {
    val resolved = AiSettings.resolveActiveProvider(config)
    return buildString {
        append(resolved.endpoint).append('\u0000')
        append(resolved.apiKey).append('\u0000')
        append(resolved.modelId).append('\u0000')
        append(resolved.format.name).append('\u0000')
        append(config.advancedMode).append('\u0000')
        append(config.advancedOptionsJson)
    }
}

// ---------------------------------------------------------------- 设置页顶部警告

/**
 * 设置页顶部要展示的警告条目。
 *
 * 判定集中在共享层 [aiSettingsWarnings]，两套外壳（Material / Miuix）只负责把同一份列表画出来，
 * 不在各自界面里重复判断 `secureStoreUnavailable` / `isUndecryptable()`，避免一侧漏掉或口径漂移。
 */
internal enum class AiSettingsWarning {
    /** Keystore 不可用：保存密钥会硬失败，界面需要说明「没存上」。 */
    SecureStoreUnavailable,

    /** 主设置（API Key / 供应商）里有密文但解不开（典型是换机后 Keystore 密钥缺失）。 */
    MainConfigUndecryptable,

    /** 联网搜索配置里有密文但解不开。 */
    SearchConfigUndecryptable,

    /** MCP 服务器请求头里有密文但解不开。 */
    McpConfigUndecryptable,
}

/** 纯函数：由四个运行时标记算警告列表；顺序固定，界面按序渲染。 */
internal fun aiSettingsWarnings(
    secureStoreUnavailable: Boolean,
    mainUndecryptable: Boolean,
    searchUndecryptable: Boolean,
    mcpUndecryptable: Boolean,
): List<AiSettingsWarning> = buildList {
    if (secureStoreUnavailable) add(AiSettingsWarning.SecureStoreUnavailable)
    if (mainUndecryptable) add(AiSettingsWarning.MainConfigUndecryptable)
    if (searchUndecryptable) add(AiSettingsWarning.SearchConfigUndecryptable)
    if (mcpUndecryptable) add(AiSettingsWarning.McpConfigUndecryptable)
}

/** 读当前运行时标记（调用方负责在进入设置页时先让三个域各 load 一次，让标记反映磁盘状态）。 */
internal fun currentAiSettingsWarnings(): List<AiSettingsWarning> = aiSettingsWarnings(
    secureStoreUnavailable = AiSettings.secureStoreUnavailable,
    mainUndecryptable = AiSettings.isUndecryptable(),
    searchUndecryptable = AiSearchSettings.isUndecryptable(),
    mcpUndecryptable = AiMcpSettings.isUndecryptable(),
)

/** 每条警告对应的文案资源（中英两份 strings_ai.xml 同步维护）。 */
internal fun AiSettingsWarning.messageRes(): Int = when (this) {
    AiSettingsWarning.SecureStoreUnavailable -> R.string.ai_secure_store_unavailable
    AiSettingsWarning.MainConfigUndecryptable -> R.string.ai_settings_undecryptable_main
    AiSettingsWarning.SearchConfigUndecryptable -> R.string.ai_settings_undecryptable_search
    AiSettingsWarning.McpConfigUndecryptable -> R.string.ai_settings_undecryptable_mcp
}