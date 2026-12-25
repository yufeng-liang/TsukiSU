package com.sukisu.ultra.ai

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import java.net.URI
import androidx.compose.runtime.Immutable
import com.sukisu.ultra.R
import com.sukisu.ultra.ai.api.AiModuleFlashPhase
import com.sukisu.ultra.ai.api.AiModuleFlashState
import com.sukisu.ultra.ai.host.ModuleFlashGuards
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Wire format spoken by the configured endpoint. [AUTO] picks a format from the
 * address: Ollama ports/routes, Anthropic routes, everything else OpenAI-compatible.
 */
@Serializable
enum class AiThinkingMode {
    AUTO,
    OFF,
    LOW,
    MEDIUM,
    HIGH;

    companion object {
        fun fromStored(value: String?): AiThinkingMode =
            entries.firstOrNull { it.name == value } ?: AUTO
    }
}

/**
 * 发送后滚动模式：发送消息后视口停在哪里。
 * - [PIN_MESSAGE]：把最后一条用户消息尽量置顶，流式期间不自动跟随；
 * - [FOLLOW_REPLY]：始终跟随回复滚动到底部。
 */
@Serializable
enum class AiChatScrollMode {
    PIN_MESSAGE,
    FOLLOW_REPLY,
}

/**
 * 该模型可选的推理强度档位：「自动」永远可选；模型明确不支持推理时返回空列表。
 * models.dev 的 reasoning_options 有三种形态：
 * - effort：直接给出档位名（none/low/medium/high/max），按它裁刻度；
 * - toggle：只有开/关，用「自动 / 关闭 / 开」；
 * - budget_tokens：给最小/最大预算，用「自动 / 关闭 / 低 / 中 / 高」三档估算。
 */
fun AiModelInfo?.supportedReasoningModes(): List<AiThinkingMode> {
    if (this == null) return AiThinkingMode.entries.toList()
    // 只有模型明确声明“不支持推理”时才裁掉档位；能力未知时保留全部档位。
    if (reasoningKnown && !reasoning) return emptyList()
    val options = reasoningOptions
    val effort = options.firstOrNull { it.type.equals("effort", ignoreCase = true) }
    if (effort != null && effort.values.isNotEmpty()) {
        // AUTO 是通用开关；OFF 只有在 provider 确实提供 none/off/disabled 别名时才显示。
        // xhigh 等未知别名归到 HIGH，避免档位凭空消失。
        return buildList {
            add(AiThinkingMode.AUTO)
            if (effort.values.any { it.toThinkingMode() == AiThinkingMode.OFF }) {
                add(AiThinkingMode.OFF)
            }
            effort.values.mapNotNullTo(this) { raw ->
                raw.trim().takeIf {
                    it.isNotBlank() && !it.equals("auto", ignoreCase = true)
                }?.let { it.toThinkingMode() ?: AiThinkingMode.HIGH }
            }
        }.distinct()
    }
    if (options.any { it.type.equals("toggle", ignoreCase = true) }) {
        return listOf(AiThinkingMode.AUTO, AiThinkingMode.OFF, AiThinkingMode.LOW)
    }
    if (options.any { it.type.equals("budget_tokens", ignoreCase = true) }) {
        return listOf(
            AiThinkingMode.AUTO, AiThinkingMode.OFF, AiThinkingMode.LOW,
            AiThinkingMode.MEDIUM, AiThinkingMode.HIGH,
        )
    }
    return AiThinkingMode.entries.toList()
}

/** 把 models.dev 的 effort 名称映射到本项目的能力枚举；未知值返回 null（调用方丢弃）。 */
fun String.toThinkingMode(): AiThinkingMode? = when (trim().lowercase()) {
    "none", "off", "disabled" -> AiThinkingMode.OFF
    "minimal", "low" -> AiThinkingMode.LOW
    "medium", "mid" -> AiThinkingMode.MEDIUM
    "high", "xhigh", "max", "highest" -> AiThinkingMode.HIGH
    else -> null
}

/** 把推理强度还原成 provider 真正接受的 effort 字符串；AUTO 不发送该字段。 */
fun AiThinkingMode.wireEffort(): String? = when (this) {
    AiThinkingMode.AUTO -> null
    AiThinkingMode.OFF -> "none"
    AiThinkingMode.LOW -> "low"
    AiThinkingMode.MEDIUM -> "medium"
    AiThinkingMode.HIGH -> "high"
}

/** 用模型声明的真实档位名还原 effort，优先保留 xhigh 这类别名。 */
fun AiReasoningOption.resolveEffort(mode: AiThinkingMode): String? {
    // 原值透传：xhigh/max/highest 以及未知别名都按 provider 声明的字符串发送。
    val raw = values.map { it.trim() }.filter { it.isNotBlank() }
    return when (mode) {
        AiThinkingMode.AUTO -> null
        AiThinkingMode.OFF -> raw.firstOrNull { it.toThinkingMode() == AiThinkingMode.OFF }
        AiThinkingMode.LOW -> raw.firstOrNull { it.toThinkingMode() == AiThinkingMode.LOW }
        AiThinkingMode.MEDIUM -> raw.firstOrNull { it.toThinkingMode() == AiThinkingMode.MEDIUM }
        AiThinkingMode.HIGH -> raw.firstOrNull { it.toThinkingMode() == AiThinkingMode.HIGH }
            ?: raw.firstOrNull { it.toThinkingMode() == null }
    }
}

/**
 * Claude 4.6 及之后的模型使用 adaptive 思考（由模型自行决定思考深度），
 * 4.5 及更早版本仍使用 type=enabled + budget_tokens。
 * 无法从 id 解析版本的模型按新接口处理，与 RikkaHub 的做法一致。
 */
internal fun supportsAdaptiveClaudeThinking(modelId: String): Boolean {
    val id = modelId.trim().lowercase()
    if (!id.contains("claude")) return true
    val match = Regex("""claude-(?:[a-z]+-)?(\d+)(?:[-.](\d{1,2})(?=-|$))?""").find(id)
        ?: return true
    val major = match.groupValues[1].toIntOrNull() ?: return true
    val minor = match.groupValues[2].toIntOrNull()
    return major > 4 || (major == 4 && (minor ?: 0) >= 6)
}

@Serializable
enum class AiProviderFormat {
    AUTO,
    OPENAI,
    OLLAMA,
    ANTHROPIC;

    companion object {
        fun fromStored(value: String?): AiProviderFormat =
            entries.firstOrNull { it.name == value } ?: AUTO

        /** Never returns [AUTO]; used to build the request. */
        fun detect(endpoint: String): AiProviderFormat {
            val lower = endpoint.lowercase()
            return when {
                lower.contains("anthropic") || lower.contains("/messages") -> ANTHROPIC
                lower.contains("/api/chat") || lower.contains("/api/generate") -> OLLAMA
                // Ollama's OpenAI-compatible endpoint lives under /v1 on the same port.
                lower.contains("/v1") -> OPENAI
                lower.contains(":11434") -> OLLAMA
                lower.contains("ollama") -> OLLAMA
                else -> OPENAI
            }
        }
    }
}

/** models.dev 给出的“可调推理档位”描述，UI 据此裁剪滑杆刻度。 */
@Serializable
data class AiReasoningOption(
    /** effort / toggle / budget_tokens */
    val type: String = "",
    /** type=effort 时的档位名（none/low/medium/high/max…）。 */
    val values: List<String> = emptyList(),
    /** type=budget_tokens 时的最小/最大预算。 */
    val min: Int = 0,
    val max: Int = 0,
)

/** 模型对图片/视觉输入的支持情况；Unknown 表示 provider 与目录都没有可信结论。 */
enum class AiImageInputSupport {
    Supported,
    Unsupported,
    Unknown,
}

/**
 * 单个模型的能力信息。id 是请求里使用的模型标识，name 是界面展示名。
 */
@Serializable
data class AiModelInfo(
    val id: String,
    val name: String = "",
    /** 模型所属服务来源（如 owned_by）；为空时回落到供应商名。 */
    val provider: String = "",
    /** 上下文窗口（token），0 表示未知/不限制。 */
    val contextWindow: Int = 0,
    /** 单次最大输出（token），0 表示未知/不限制。 */
    val maxOutput: Int = 0,
    /** 是否支持推理（reasoning）能力。 */
    val reasoning: Boolean = false,
    /** provider 是否明确给出推理字段；false 表示未知，允许 models.dev 补全。 */
    val reasoningKnown: Boolean = false,
    /** 是否支持图片输入。 */
    val supportsImages: Boolean = false,
    /** provider 是否明确给出模态字段；false 表示未知，允许 models.dev 补全。 */
    val imagesKnown: Boolean = false,
    /** provider 或 models.dev 已给出可信的图片能力；false 表示仍未知。 */
    val imagesResolved: Boolean = false,
    /** 模型支持的推理档位；空表示未知（按兼容档位回退）。 */
    val reasoningOptions: List<AiReasoningOption> = emptyList(),
)

/**
 * 一个模型供应商及其模型目录。endpoint/apiKey 为空时回落到 [AiConfig] 的旧字段。
 */
@Immutable
@Serializable
data class AiProvider(
    val id: String,
    val name: String = "",
    val format: AiProviderFormat = AiProviderFormat.AUTO,
    val endpoint: String = "",
    val apiKey: String = "",
    val models: List<AiModelInfo> = emptyList(),
    /** 上次成功拉取模型目录的时间戳；0 表示从未拉取，用于模型列表缓存。 */
    val modelsFetchedAt: Long = 0L,
    /** 该供应商下已选中的模型 id（多供应商各自记住自己的选择）。 */
    val modelId: String = "",
    /** models.dev 目录里的 provider key；为空时按 id / 归一化名称兜底查找。 */
    val modelsDevProviderKey: String = "",
    /** 该供应商当前选中的推理强度。 */
    val thinkingMode: AiThinkingMode = AiThinkingMode.AUTO,
)

/**
 * 运行时解析后的当前供应商快照。所有请求（聊天、标题、连接测试、拉模型）
 * 都从这里取值，避免各调用点直接读 [AiConfig.endpoint]/[AiConfig.model]
 * 而漏掉多供应商配置。
 */
data class ResolvedProvider(
    val provider: AiProvider?,
    val model: AiModelInfo?,
    val endpoint: String,
    val apiKey: String,
    val modelId: String,
    val format: AiProviderFormat,
) {
    /** 模型是否支持推理；模型能力未知时按兼容处理，只有明确不支持才跳过推理参数。 */
    val supportsReasoning: Boolean
        get() = model?.supportedReasoningModes()?.isNotEmpty() ?: true
}

/**
 * Everything the assistant needs to talk to a model. Endpoint is the only field
 * without a usable default; a local Ollama server works with just the address
 * and model name.
 */
@Immutable
@Serializable
data class AiConfig(
    val endpoint: String = "",
    val apiKey: String = "",
    val model: String = "",
    /** 快速模型：会话标题与聊天建议等后台小任务使用。空 = 跟随主模型。 */
    val fastModel: String = "",
    /** 快速任务的推理强度；默认关，模型不支持时回落到最低档。 */
    val titleEffort: AiThinkingMode = AiThinkingMode.OFF,
    /** Optional OpenAI-compatible image model. Blank disables image generation/editing. */
    val imageModel: String = "",
    val format: AiProviderFormat = AiProviderFormat.AUTO,
    val enabled: Boolean = true,
    val thinkingMode: AiThinkingMode = AiThinkingMode.AUTO,
    /** Let the assistant run root-backed tools. Off by default; one request can be granted inline. */
    val allowRootAccess: Boolean = false,
    /** Read granted apps / superuser data. */
    val allowSuperuserAccess: Boolean = false,
    /** Read installed modules and search module sources. */
    val allowModuleAccess: Boolean = false,
    /** Read extension/KPM/SuSFS/version-spoof state. */
    val allowExtensionAccess: Boolean = false,
    /** Search the public web and GitHub. On by default; the switch is hidden in settings. */
    val allowWebAccess: Boolean = true,
    /** Read appearance/theme settings. On by default because it is read-only. */
    val allowThemeRead: Boolean = true,
    /** Master switch for appearance/theme writes. */
    val allowThemeWrite: Boolean = false,
    /** Fine-grained theme write scopes; only consulted when [allowThemeWrite] is on. */
    val themeWriteFeatures: Set<String> = AiThemeFeature.ALL_IDS,
    /** Permit the assistant to change extension state (version/CPU spoof, umount, dynamic manager, KPM). */
    val allowExtensionWrite: Boolean = false,
    /** Fine-grained extension write scopes; only consulted when [allowExtensionWrite] is on. */
    val extensionWriteFeatures: Set<String> = AiExtensionFeature.ALL_IDS,
    /** Permit permanent root grants/revocations for a specified app. */
    val allowSuperuserRootControl: Boolean = false,
    /** Permit temporary root grants/revocations (with a duration) for a specified app. */
    val allowSuperuserTemporaryRoot: Boolean = false,
    /** Permit switching the global su compatibility mode. */
    val allowSuperuserSwitch: Boolean = false,
    /** Permit the assistant to download and install modules from the module registry. */
    val allowModuleInstall: Boolean = false,
    /** Permit the assistant to create, restore and delete backups (module archives, partition snapshots, repo config). */
    val allowBackupWrite: Boolean = false,
    /** Read the theme store catalog, downloads, history and account state. On by default because it is read-only. */
    val allowThemeStoreRead: Boolean = true,
    /** Publish to the theme store: download packages, comment, follow, withdraw. Off by default. */
    val allowThemeStoreWrite: Boolean = false,
    /** Change the GitHub proxy mode and pinned node. Off by default. */
    val allowProxyWrite: Boolean = false,
    /** Enable/disable, uninstall and run action scripts on installed modules, and check module updates. */
    val allowModuleOps: Boolean = false,
    /** Change manager settings beyond appearance (language, behaviour toggles, retention, wallpaper). */
    val allowSettingsWrite: Boolean = false,
    /** SU log clean/delete, bugreport export, SELinux mode, kernel module blocklist. */
    val allowMaintenanceWrite: Boolean = false,
    /** Rename the manager package. The riskiest switch here: a wrong name can orphan the install. */
    val allowPackageRename: Boolean = false,
    /** Flash module zips from a local file or a direct link, with live progress in chat. */
    val allowModuleFlash: Boolean = false,
    val requireConfirmation: Boolean = true,
    /** Show a Run action on shell code blocks (manual, confirmed). */
    val allowCodeExecution: Boolean = false,
    val includeContext: Boolean = true,
    val streaming: Boolean = true,
    val toolCalling: Boolean = true,
    val keepHistory: Boolean = true,
    /** 回答完成后是否继续推荐几条可追问的内容。 */
    val continueAsking: Boolean = false,
    /** 是否显示思考过程正文；关闭后只保留「思考了 N 秒」标题。 */
    val showThinkingContent: Boolean = true,
    /** 思考结束后是否自动折叠思考链。 */
    val autoCloseThinking: Boolean = true,
    /** 是否在助手消息下方显示 token 用量。 */
    val showTokenUsage: Boolean = true,
    /** 发送后滚动模式：优先「跟随回复」，可选「置顶我的消息」。 */
    val chatScrollMode: AiChatScrollMode = AiChatScrollMode.FOLLOW_REPLY,
    /** 旧版自动滚动开关，仅用于配置迁移；UI 真值以 [chatScrollMode] 为准。 */
    val enableAutoScroll: Boolean = true,
    val temperature: Float = 0.7f,
    val systemPrompt: String = "",
    /** Expert mode; advanced fields are ignored until this is enabled. */
    val advancedMode: Boolean = false,
    /** JSON object of [AiAdvancedOptions]; parsed only in advanced mode. */
    val advancedOptionsJson: String = "",
    /** 多供应商列表；为空时使用旧的 endpoint/apiKey/model 单配置字段。 */
    val providers: List<AiProvider> = emptyList(),
    /** 当前选中的供应商 id；空 = 取第一个供应商。 */
    val currentProviderId: String = "",
    /** 当前选中的模型 id；空 = 取第一个模型。 */
    val currentModelId: String = "",
) {
    val isConfigured: Boolean
        get() = AiSettings.resolveActiveProvider(this).let {
            it.endpoint.isNotBlank() && it.modelId.isNotBlank()
        }

    fun effectiveFormat(): AiProviderFormat = AiSettings.resolveActiveProvider(this).format

    val isImageConfigured: Boolean
        get() = imageModel.isNotBlank() && effectiveFormat() == AiProviderFormat.OPENAI

    fun themeFeatureEnabled(feature: AiThemeFeature): Boolean =
        allowThemeWrite && feature.id in themeWriteFeatures

    fun extensionFeatureEnabled(feature: AiExtensionFeature): Boolean =
        allowExtensionWrite && feature.id in extensionWriteFeatures

    fun disabledThemeFeatures(): List<String> =
        AiThemeFeature.entries.filterNot { it.id in themeWriteFeatures }.map { it.id }

    fun disabledExtensionFeatures(): List<String> =
        AiExtensionFeature.entries.filterNot { it.id in extensionWriteFeatures }.map { it.id }

    /** Validated expert options, or safe defaults when disabled/invalid. */
    fun advancedOptions(): AiAdvancedOptions =
        if (!advancedMode) {
            AiAdvancedOptions.DEFAULT
        } else {
            AiAdvancedOptions.parse(advancedOptionsJson).getOrDefault(AiAdvancedOptions.DEFAULT)
        }

    /** OpenAI-compatible image endpoints derived from the chat endpoint. */
    fun resolvedImageEndpoint(): String = resolvedEndpoint()
        .removeSuffix("/chat/completions") + "/images/generations"

    fun resolvedImageEditEndpoint(): String = resolvedEndpoint()
        .removeSuffix("/chat/completions") + "/images/edits"

    /**
     * Accepts a base address or a complete endpoint. Missing schemes default to
     * plain HTTP because local inference servers rarely have TLS.
     */
    fun resolvedEndpoint(): String =
        AiSettings.chatEndpointOf(AiSettings.resolveActiveProvider(this))
}

/** 快速任务（会话标题、聊天建议）解析出的模型 id 与请求配置。 */
@Immutable
data class AiFastTask(
    val modelId: String,
    val config: AiConfig,
)

/**
 * 一条落盘的聊天消息。
 *
 * 除了正文，助手消息还要保留思考过程、工具名和用量；否则重进会话只剩正文，
 * 思考卡与工具卡会整段消失。新字段都有默认值，旧版 JSON 仍能解码。
 */
@Serializable
data class AiTurn(
    val role: String,
    val content: String,
    /**
     * 助手消息内部按事件顺序记录的内容分段（思考/正文可交错）。
     *
     * 对齐 rikkahub 的 UIMessagePart 顺序；旧会话没有该字段时保持空列表，
     * 恢复后由 [AiChatMessage.effectiveParts] 按旧 reasoning/content 字段推导顺序。
     */
    val parts: List<AiMessagePart> = emptyList(),
    val reasoning: String = "",
    val reasoningMs: Long = 0,
    val generationMs: Long = 0,
    val firstTokenMs: Long = 0,
    val toolName: String? = null,
    val turnId: String = "",
    val stopped: Boolean = false,
    val usage: AiUsage? = null,
    val roundUsage: AiUsage? = null,
    /** 整轮各次请求真正吐字的时间之和（毫秒）；旧数据缺省 -1 表示未记录，按旧口径回退。 */
    val turnStreamMs: Long = -1,
    val startedAt: Long = 0,
    val finishedAt: Long = 0,
    val toolArguments: String = "",
    /** 工具卡片相对回复正文的位置（after_text / before_text）；旧数据缺省 after_text。 */
    val cardPlacement: String = AiCardPlacement.AFTER_TEXT.wireValue,
    /** 工具卡片的稳定 id；模型在回复中写 `[[ui_card:<id>]]` 即可把卡片插到任意段落位置。 */
    val cardId: String? = null,
    /** 导航卡恢复所需的快照；旧数据缺省 null（部分旧 search_app_help 可从正文兜底解析）。 */
    val navigation: AiNavigationSnapshot? = null,
    val navigationTitle: String? = null,
    /** 能力卡（开关/权限申请）恢复所需的能力名。 */
    val capability: String? = null,
    /** 工具生成/选中的单张图片路径；工具消息用，重启后据此恢复图片展示。 */
    val imagePath: String? = null,
    /** 工具返回的图片落盘路径（MCP 工具可返回多张）；重启后据此恢复图片展示。 */
    val imagePaths: List<String> = emptyList(),
    /** 搜索工具的结构化来源；旧会话缺省空列表，恢复时可按工具正文回退解析。 */
    val sources: List<AiCitationSource> = emptyList(),
    /** 模块刷入任务 id；只有刷入类工具消息会带。 */
    val flashId: String? = null,
    /**
     * 刷入终态快照；工具返回时由 ViewModel 从宿主状态抄一份落盘。
     *
     * 卡片原先只认宿主进程内的单槽位状态，进程被回收后重进会话就找不到这条任务，
     * 卡片整块消失（正文和工具行还在）。把终态跟着消息存下来，历史会话才画得回来。
     */
    val flash: AiFlashSnapshot? = null,
)

/**
 * 一条已结束的刷入结果，随聊天消息一起落盘。
 *
 * 只保存终态：运行中的进度由宿主实时推给界面，不需要落盘；这里要解决的是
 * 「进程重启后还能把卡片原样画回来」。
 */
@Serializable
data class AiFlashSnapshot(
    val id: String,
    val phase: String,
    val displayName: String = "",
    val text: String = "",
    val exitCode: Int = 0,
    val error: String = "",
    val needsReboot: Boolean = false,
    val moduleId: String = "",
    val startedAt: Long = 0,
    val finishedAt: Long = 0,
    /** 残留是否已经清理过：历史卡片要据此把「卸载残留」画成不可点的「已清理」。 */
    val cleaned: Boolean = false,
)

/** 快照 → 宿主状态：历史卡片与浮层按同一套字段渲染。 */
fun AiFlashSnapshot.toFlashState(): AiModuleFlashState = AiModuleFlashState(
    id = id,
    phase = resolvedPhase(),
    displayName = displayName,
    // 快照只存终态，进度按已完成画；运行中状态另由宿主实时推送。
    progress = 100,
    text = text,
    awaitingKey = false,
    exitCode = exitCode,
    error = error,
    needsReboot = needsReboot,
    moduleId = moduleId,
    startedAt = startedAt,
    finishedAt = finishedAt,
)

/**
 * 快照里的阶段还原成枚举。
 *
 * 两条兜底都不能省：未知阶段说明是更早/更新的版本写的，宁可按失败展示也不能伪装成
 * 绿色「已完成」；运行中的阶段落盘本身就是异常（快照只该存终态），按已取消展示，
 * 免得卡片永远停在「下载中 100%」。
 */
private fun AiFlashSnapshot.resolvedPhase(): AiModuleFlashPhase {
    val parsed = AiModuleFlashPhase.entries.firstOrNull { it.name == phase } ?: return AiModuleFlashPhase.FAILED
    return if (parsed == AiModuleFlashPhase.DOWNLOADING || parsed == AiModuleFlashPhase.FLASHING) {
        AiModuleFlashPhase.CANCELLED
    } else {
        parsed
    }
}

/** 宿主状态 → 快照：只抄终态要展示的字段。 */
fun AiModuleFlashState.toFlashSnapshot(cleaned: Boolean = false): AiFlashSnapshot = AiFlashSnapshot(
    id = id,
    phase = phase.name,
    displayName = displayName,
    text = text,
    exitCode = exitCode,
    error = error,
    needsReboot = needsReboot,
    moduleId = moduleId,
    startedAt = startedAt,
    finishedAt = finishedAt,
    cleaned = cleaned,
)

object AiSettings {

    const val PREFS_NAME = "ai_assistant"

    /**
     * 敏感字段专用的第二份 prefs。
     *
     * ai_assistant.xml 会随系统云备份/换机传输走，而模型 API Key 和供应商列表（每个
     * provider 都带 apiKey）不能进备份；这份文件在备份规则里整份排除，内容再由
     * [AiSecureStore] 用 Android Keystore 加密。
     */
    private const val SECURE_PREFS_NAME = "ai_secrets"

    /**
     * 最近一次保存是否因为 Keystore 不可用而没能写入密钥。
     * 界面可据此提示"当前设备不支持安全存储，密钥未保存"，避免用户以为已经存上了。
     */
    @Volatile
    var secureStoreUnavailable: Boolean = false
        private set

    /**
     * 是否出现过「有密文但解不开」的情况（典型是换机恢复后 Keystore 密钥缺失）。
     * 界面可据此提示：旧配置无法解密，保存前会先把原始密文留证到 stash 键。
     */
    fun isUndecryptable(): Boolean = undecryptable

    private const val KEY_ENDPOINT = "endpoint"
    private const val KEY_API_KEY = "api_key"
    private const val KEY_MODEL = "model"
    // 沿用旧键名，升级后已选过的模型不会丢。
    private const val KEY_FAST_MODEL = "title_model"
    // 旧键 `title_effort`（快速任务推理档位）已停用：加载路径不再读它，这里也不再写。
    // 老配置里残留的该键值直接忽略，不做迁移。
    private const val KEY_IMAGE_MODEL = "image_model"
    private const val KEY_FORMAT = "format"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_THINKING_MODE = "thinking_mode"
    private const val KEY_ALLOW_ROOT = "allow_root_access"
    private const val KEY_ALLOW_SUPERUSER = "allow_superuser_access"
    private const val KEY_ALLOW_MODULE = "allow_module_access"
    private const val KEY_ALLOW_EXTENSION = "allow_extension_access"
    private const val KEY_ALLOW_WEB = "allow_web_access"
    private const val KEY_ALLOW_THEME_READ = "allow_theme_read"
    private const val KEY_ALLOW_THEME_WRITE = "allow_theme_write"
    private const val KEY_THEME_WRITE_FEATURES = "theme_write_features"
    private const val KEY_ALLOW_EXTENSION_WRITE = "allow_extension_write"
    private const val KEY_EXTENSION_WRITE_FEATURES = "extension_write_features"
    private const val KEY_ALLOW_SUPERUSER_ROOT = "allow_superuser_root_control"
    private const val KEY_ALLOW_SUPERUSER_TEMP_ROOT = "allow_superuser_temp_root"
    private const val KEY_ALLOW_SUPERUSER_SWITCH = "allow_superuser_switch"
    private const val KEY_ALLOW_MODULE_INSTALL = "allow_module_install"
    private const val KEY_ALLOW_BACKUP_WRITE = "allow_backup_write"
    private const val KEY_ALLOW_THEME_STORE_READ = "allow_theme_store_read"
    private const val KEY_ALLOW_THEME_STORE_WRITE = "allow_theme_store_write"
    private const val KEY_ALLOW_PROXY_WRITE = "allow_proxy_write"
    private const val KEY_ALLOW_MODULE_OPS = "allow_module_ops"
    private const val KEY_ALLOW_SETTINGS_WRITE = "allow_settings_write"
    private const val KEY_ALLOW_MAINTENANCE_WRITE = "allow_maintenance_write"
    private const val KEY_ALLOW_PACKAGE_RENAME = "allow_package_rename"
    private const val KEY_ALLOW_MODULE_FLASH = "allow_module_flash"

    // 能力登记表 AiCapabilityRegistry 按名字引用这些偏好键。对外只暴露只读别名，
    // 写入仍然只走 load()/save()，避免别处绕过整套配置的读写。
    const val PREF_ALLOW_ROOT = KEY_ALLOW_ROOT
    const val PREF_ALLOW_SUPERUSER = KEY_ALLOW_SUPERUSER
    const val PREF_ALLOW_MODULE = KEY_ALLOW_MODULE
    const val PREF_ALLOW_EXTENSION = KEY_ALLOW_EXTENSION
    const val PREF_ALLOW_WEB = KEY_ALLOW_WEB
    const val PREF_ALLOW_THEME_READ = KEY_ALLOW_THEME_READ
    const val PREF_ALLOW_THEME_WRITE = KEY_ALLOW_THEME_WRITE
    const val PREF_ALLOW_EXTENSION_WRITE = KEY_ALLOW_EXTENSION_WRITE
    const val PREF_ALLOW_SUPERUSER_ROOT = KEY_ALLOW_SUPERUSER_ROOT
    const val PREF_ALLOW_SUPERUSER_TEMP_ROOT = KEY_ALLOW_SUPERUSER_TEMP_ROOT
    const val PREF_ALLOW_SUPERUSER_SWITCH = KEY_ALLOW_SUPERUSER_SWITCH
    const val PREF_ALLOW_MODULE_INSTALL = KEY_ALLOW_MODULE_INSTALL
    const val PREF_ALLOW_BACKUP_WRITE = KEY_ALLOW_BACKUP_WRITE
    const val PREF_ALLOW_THEME_STORE_READ = KEY_ALLOW_THEME_STORE_READ
    const val PREF_ALLOW_THEME_STORE_WRITE = KEY_ALLOW_THEME_STORE_WRITE
    const val PREF_ALLOW_PROXY_WRITE = KEY_ALLOW_PROXY_WRITE
    const val PREF_ALLOW_MODULE_OPS = KEY_ALLOW_MODULE_OPS
    const val PREF_ALLOW_SETTINGS_WRITE = KEY_ALLOW_SETTINGS_WRITE
    const val PREF_ALLOW_MAINTENANCE_WRITE = KEY_ALLOW_MAINTENANCE_WRITE
    const val PREF_ALLOW_PACKAGE_RENAME = KEY_ALLOW_PACKAGE_RENAME
    const val PREF_ALLOW_MODULE_FLASH = KEY_ALLOW_MODULE_FLASH
    private const val KEY_REQUIRE_CONFIRMATION = "require_confirmation"
    private const val KEY_ALLOW_CODE_EXECUTION = "allow_code_execution"
    private const val KEY_INCLUDE_CONTEXT = "include_context"
    private const val KEY_STREAMING = "streaming"
    private const val KEY_TOOL_CALLING = "tool_calling"
    private const val KEY_KEEP_HISTORY = "keep_history"
    // v2：聊天建议改为默认关闭。换键名让旧版本写下的 true 不再命中，等同于一次迁移。
    private const val KEY_CONTINUE_ASKING = "continue_asking_v2"
    private const val KEY_SHOW_THINKING_CONTENT = "show_thinking_content"
    private const val KEY_AUTO_CLOSE_THINKING = "auto_close_thinking"
    private const val KEY_SHOW_TOKEN_USAGE = "show_token_usage"
    private const val KEY_ENABLE_AUTO_SCROLL = "enable_auto_scroll"
    private const val KEY_CHAT_SCROLL_MODE = "chat_scroll_mode"
    private const val KEY_TEMPERATURE = "temperature"
    private const val KEY_SYSTEM_PROMPT = "system_prompt"
    private const val KEY_ADVANCED_MODE = "advanced_mode"
    private const val KEY_ADVANCED_OPTIONS = "advanced_options"
    private const val KEY_PROVIDERS = "providers_json"
    private const val KEY_CURRENT_PROVIDER = "current_provider_id"
    private const val KEY_CURRENT_MODEL = "current_model_id"
    private const val KEY_HISTORY = "chat_history"
    private const val KEY_SESSION_TITLE = "session_title"

    /**
     * 解密失败时原始密文的留证位置（与 [AiSearchSettings] / [AiMcpSettings] 同口径）。
     *
     * 换机恢复后 Keystore 密钥不随备份带走，旧密文注定解不开；不先抄一份就走 [save]，
     * 用户填过的 Key / 供应商列表会被默认配置直接抹掉，之后也没法再尝试恢复。
     */
    private const val KEY_API_KEY_RECOVERY_STASH = "api_key_unreadable"
    private const val KEY_PROVIDERS_RECOVERY_STASH = "providers_unreadable"

    /** 上一次 [load] 是否碰到「ai_secrets 里有密文但解不开」。 */
    @Volatile
    private var undecryptable = false

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun prefs(): SharedPreferences =
        aiContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** 密钥专用 prefs：只存 [KEY_API_KEY] 与 [KEY_PROVIDERS]，内容由 [AiSecureStore] 加密。 */
    private fun secretPrefs(): SharedPreferences =
        aiContext.getSharedPreferences(SECURE_PREFS_NAME, Context.MODE_PRIVATE)

    /**
     * suggest_setting 只允许修改的低风险布尔键：模型键名 -> SharedPreferences 键名。
     * 名单来自能力登记表，避免和 [AiTools.SETTING_TOGGLES] 各维护一份。
     */
    private val BOOLEAN_SETTING_KEYS: Map<String, String> =
        AiCapabilityRegistry.suggestWhitelist.associate { spec -> spec.configKey to spec.prefKey }

    fun isBooleanSetting(key: String): Boolean = BOOLEAN_SETTING_KEYS.containsKey(key)

    /** 只改一个布尔键，避免审批等待期间覆盖用户在设置页做的其他修改。 */
    fun updateBoolean(key: String, value: Boolean): Boolean {
        val prefKey = BOOLEAN_SETTING_KEYS[key] ?: return false
        prefs().edit { putBoolean(prefKey, value) }
        return true
    }

    /**
     * Missing key means "all features" (migration from the old coarse switches);
     * an explicit empty set means the user deselected every feature.
     */
    private fun readFeatureSet(
        p: SharedPreferences,
        key: String,
        allIds: Set<String>,
        isValid: (String) -> Boolean,
    ): Set<String> {
        val stored = p.getStringSet(key, null) ?: return allIds
        return stored.asSequence().filter(isValid).toSet()
    }

    fun load(): AiConfig {
        undecryptable = false
        val p = prefs()
        val stored = AiConfig(
            endpoint = p.getString(KEY_ENDPOINT, "").orEmpty(),
            apiKey = loadSecretString(KEY_API_KEY).orEmpty(),
            model = p.getString(KEY_MODEL, "").orEmpty(),
            fastModel = p.getString(KEY_FAST_MODEL, "").orEmpty(),
            // 快速任务固定关闭推理：档位不再对用户开放，旧配置里残留的值也不再读。
            titleEffort = AiThinkingMode.OFF,
            imageModel = p.getString(KEY_IMAGE_MODEL, "").orEmpty(),
            format = AiProviderFormat.fromStored(p.getString(KEY_FORMAT, null)),
            enabled = p.getBoolean(KEY_ENABLED, true),
            thinkingMode = AiThinkingMode.fromStored(p.getString(KEY_THINKING_MODE, null)),
            allowRootAccess = p.getBoolean(KEY_ALLOW_ROOT, false),
            allowSuperuserAccess = p.getBoolean(KEY_ALLOW_SUPERUSER, false),
            allowModuleAccess = p.getBoolean(KEY_ALLOW_MODULE, false),
            allowExtensionAccess = p.getBoolean(KEY_ALLOW_EXTENSION, false),
            allowWebAccess = p.getBoolean(KEY_ALLOW_WEB, true),
            allowThemeRead = p.getBoolean(KEY_ALLOW_THEME_READ, true),
            allowThemeWrite = p.getBoolean(KEY_ALLOW_THEME_WRITE, false),
            themeWriteFeatures = readFeatureSet(
                p = p,
                key = KEY_THEME_WRITE_FEATURES,
                allIds = AiThemeFeature.ALL_IDS,
            ) { AiThemeFeature.fromId(it) != null },
            allowExtensionWrite = p.getBoolean(KEY_ALLOW_EXTENSION_WRITE, false),
            extensionWriteFeatures = readFeatureSet(
                p = p,
                key = KEY_EXTENSION_WRITE_FEATURES,
                allIds = AiExtensionFeature.ALL_IDS,
            ) { AiExtensionFeature.fromId(it) != null },
            allowSuperuserRootControl = p.getBoolean(KEY_ALLOW_SUPERUSER_ROOT, false),
            allowSuperuserTemporaryRoot = p.getBoolean(KEY_ALLOW_SUPERUSER_TEMP_ROOT, false),
            allowSuperuserSwitch = p.getBoolean(KEY_ALLOW_SUPERUSER_SWITCH, false),
            allowModuleInstall = p.getBoolean(KEY_ALLOW_MODULE_INSTALL, false),
            allowBackupWrite = p.getBoolean(KEY_ALLOW_BACKUP_WRITE, false),
            allowThemeStoreRead = p.getBoolean(KEY_ALLOW_THEME_STORE_READ, true),
            allowThemeStoreWrite = p.getBoolean(KEY_ALLOW_THEME_STORE_WRITE, false),
            allowProxyWrite = p.getBoolean(KEY_ALLOW_PROXY_WRITE, false),
            allowModuleOps = p.getBoolean(KEY_ALLOW_MODULE_OPS, false),
            allowSettingsWrite = p.getBoolean(KEY_ALLOW_SETTINGS_WRITE, false),
            allowMaintenanceWrite = p.getBoolean(KEY_ALLOW_MAINTENANCE_WRITE, false),
            allowPackageRename = p.getBoolean(KEY_ALLOW_PACKAGE_RENAME, false),
            allowModuleFlash = p.getBoolean(KEY_ALLOW_MODULE_FLASH, false),
            requireConfirmation = p.getBoolean(KEY_REQUIRE_CONFIRMATION, true),
            allowCodeExecution = p.getBoolean(KEY_ALLOW_CODE_EXECUTION, false),
            includeContext = p.getBoolean(KEY_INCLUDE_CONTEXT, true),
            streaming = p.getBoolean(KEY_STREAMING, true),
            toolCalling = p.getBoolean(KEY_TOOL_CALLING, true),
            keepHistory = p.getBoolean(KEY_KEEP_HISTORY, true),
            continueAsking = p.getBoolean(KEY_CONTINUE_ASKING, false),
            showThinkingContent = p.getBoolean(KEY_SHOW_THINKING_CONTENT, true),
            autoCloseThinking = p.getBoolean(KEY_AUTO_CLOSE_THINKING, true),
            showTokenUsage = p.getBoolean(KEY_SHOW_TOKEN_USAGE, true),
            chatScrollMode = p.getString(KEY_CHAT_SCROLL_MODE, null)?.let { stored ->
                runCatching { AiChatScrollMode.valueOf(stored) }.getOrNull()
            } ?: if (p.getBoolean(KEY_ENABLE_AUTO_SCROLL, true)) {
                AiChatScrollMode.FOLLOW_REPLY
            } else {
                AiChatScrollMode.PIN_MESSAGE
            },
            // 旧开关只作为迁移来源读入，不再作为 UI 真值。
            enableAutoScroll = p.getBoolean(KEY_ENABLE_AUTO_SCROLL, true),
            temperature = p.getFloat(KEY_TEMPERATURE, 0.7f).coerceIn(0f, 2f),
            systemPrompt = p.getString(KEY_SYSTEM_PROMPT, "").orEmpty(),
            advancedMode = p.getBoolean(KEY_ADVANCED_MODE, false),
            advancedOptionsJson = loadAdvancedOptionsJson(),
            providers = loadProviders(),
            currentProviderId = loadCurrentProviderId(),
            currentModelId = loadCurrentModelId(),
        )
        // 旧单配置迁移：providers 为空且旧 endpoint 非空时生成 legacy 供应商。
        val (providers, currentProviderId) = migrateLegacyToProviders(stored)
        return stored.copy(providers = providers, currentProviderId = currentProviderId)
    }

    /**
     * 读取密钥字段：先看加密的 ai_secrets，读不到再回退旧版 ai_assistant 里的明文。
     *
     * 老用户升级后第一次 load() 会走回退分支：把老明文迁进加密文件后立刻从可备份的
     * ai_assistant.xml 删掉，返回值不变，界面无感。即使之后没有 save()，密钥也已经
     * 落在新的加密文件里，不会因为进程被杀而丢失。
     */
    private fun loadSecretString(key: String): String? {
        val secret = secretPrefs()
        val legacy = prefs()
        AiSecureStore.getString(secret, key)?.let { value ->
            // 加密文件里已经有值，但旧明文可能因上次迁移中断而残留，一并清掉。
            if (legacy.contains(key)) legacy.edit().remove(key).apply()
            return value
        }
        // 键存在且是加密密文却读不出来 = 密文解不开（换机恢复后 Keystore 密钥缺失），
        // 不是「没配置」；标记出来供界面提示，并在下次保存前把原始密文留证。
        if (AiSecureStore.hasEncrypted(secret, key)) undecryptable = true
        val old = legacy.getString(key, null) ?: return null
        // Keystore 不可用时迁移会失败：此时绝不能删掉旧明文，否则用户的 Key 直接丢失。
        val migrated = runCatching { AiSecureStore.putString(secret, key, old) }.isSuccess
        if (migrated) legacy.edit().remove(key).apply()
        return old
    }

    /**
     * 读取专家选项 JSON：先读加密的 ai_secrets，读不到再回退旧版 ai_assistant 里的明文。
     *
     * 与 [loadSecretString] 同一套一次性迁移：老明文读出后尝试加密回写，成功才删普通键；
     * Keystore 不可用则保留明文本次可用，等恢复后再迁。解密失败返回空串，不抛异常。
     */
    private fun loadAdvancedOptionsJson(): String {
        val secret = secretPrefs()
        AiSecureStore.getString(secret, KEY_ADVANCED_OPTIONS)?.let { value ->
            if (prefs().contains(KEY_ADVANCED_OPTIONS)) {
                prefs().edit().remove(KEY_ADVANCED_OPTIONS).apply()
            }
            return value
        }
        val old = prefs().getString(KEY_ADVANCED_OPTIONS, null) ?: return ""
        val migrated = runCatching { AiSecureStore.putString(secret, KEY_ADVANCED_OPTIONS, old) }.isSuccess
        if (migrated) {
            prefs().edit().remove(KEY_ADVANCED_OPTIONS).apply()
        } else if (AiAdvancedOptions.containsSensitiveData(old)) {
            // 老明文里含请求头等凭据但 Keystore 不可用：本次仍读出来保证老用户可用，
            // 同时标记“安全存储不可用”让界面提示，后续保存不会再写回明文。
            secureStoreUnavailable = true
        }
        return old
    }

    fun save(config: AiConfig) {
        // 密文解不开（换机恢复后 Keystore 密钥缺失）时，覆盖写盘前先把原始密文抄进 stash 留证，
        // 理由见 [KEY_API_KEY_RECOVERY_STASH]；stash 不参与正常读取，只是后续恢复尝试的线索。
        val secret = secretPrefs()
        if (undecryptable) {
            secret.getString(KEY_API_KEY, null)?.let { raw ->
                secret.edit().putString(KEY_API_KEY_RECOVERY_STASH, raw).apply()
            }
            secret.getString(KEY_PROVIDERS, null)?.let { raw ->
                secret.edit().putString(KEY_PROVIDERS_RECOVERY_STASH, raw).apply()
            }
        }
        // 敏感字段先写加密的 ai_secrets，再更新 ai_assistant：中途失败时旧明文还在，不会两头都没有。
        // Keystore 不可用时硬失败会抛异常；这里收敛成"标记 + 日志"，既不让保存按钮崩，也不写明文。
        val apiKeySaved = runCatching {
            AiSecureStore.putString(secret, KEY_API_KEY, config.apiKey.trim())
            AiSecureStore.putString(secret, KEY_PROVIDERS, json.encodeToString(config.providers))
        }.isSuccess
        // 专家选项 JSON 里可能塞了自定义请求头凭据（Authorization / X-API-Key 等），
        // 与 API Key 同口径进加密 prefs，不进可被系统备份带走的 ai_assistant.xml。
        val advancedJson = config.advancedOptionsJson
        val advancedHasSecrets = AiAdvancedOptions.containsSensitiveData(advancedJson)
        val advancedSaved = runCatching {
            AiSecureStore.putString(secret, KEY_ADVANCED_OPTIONS, advancedJson)
        }.isSuccess
        // 安全存储不可用且新值是凭据：失败关闭，不降级明文；调用方/界面据标记提示。
        // 不含凭据的高级选项（超时、代理、采样参数等）允许降级到普通 prefs，避免设置整体丢。
        secureStoreUnavailable = !apiKeySaved || (!advancedSaved && advancedHasSecrets)
        prefs().edit {
            putString(KEY_ENDPOINT, config.endpoint.trim())
            putString(KEY_MODEL, config.model.trim())
            putString(KEY_FAST_MODEL, config.fastModel.trim())
            putString(KEY_IMAGE_MODEL, config.imageModel.trim())
            putString(KEY_FORMAT, config.format.name)
            putBoolean(KEY_ENABLED, config.enabled)
            putString(KEY_THINKING_MODE, config.thinkingMode.name)
            putBoolean(KEY_ALLOW_ROOT, config.allowRootAccess)
            putBoolean(KEY_ALLOW_SUPERUSER, config.allowSuperuserAccess)
            putBoolean(KEY_ALLOW_MODULE, config.allowModuleAccess)
            putBoolean(KEY_ALLOW_EXTENSION, config.allowExtensionAccess)
            putBoolean(KEY_ALLOW_WEB, config.allowWebAccess)
            putBoolean(KEY_ALLOW_THEME_READ, config.allowThemeRead)
            putBoolean(KEY_ALLOW_THEME_WRITE, config.allowThemeWrite)
            putStringSet(
                KEY_THEME_WRITE_FEATURES,
                config.themeWriteFeatures.filter { AiThemeFeature.fromId(it) != null }.toSet(),
            )
            putBoolean(KEY_ALLOW_EXTENSION_WRITE, config.allowExtensionWrite)
            putStringSet(
                KEY_EXTENSION_WRITE_FEATURES,
                config.extensionWriteFeatures.filter { AiExtensionFeature.fromId(it) != null }.toSet(),
            )
            putBoolean(KEY_ALLOW_SUPERUSER_ROOT, config.allowSuperuserRootControl)
            putBoolean(KEY_ALLOW_SUPERUSER_TEMP_ROOT, config.allowSuperuserTemporaryRoot)
            putBoolean(KEY_ALLOW_SUPERUSER_SWITCH, config.allowSuperuserSwitch)
            putBoolean(KEY_ALLOW_MODULE_INSTALL, config.allowModuleInstall)
            putBoolean(KEY_ALLOW_BACKUP_WRITE, config.allowBackupWrite)
            putBoolean(KEY_ALLOW_THEME_STORE_READ, config.allowThemeStoreRead)
            putBoolean(KEY_ALLOW_THEME_STORE_WRITE, config.allowThemeStoreWrite)
            putBoolean(KEY_ALLOW_PROXY_WRITE, config.allowProxyWrite)
            putBoolean(KEY_ALLOW_MODULE_OPS, config.allowModuleOps)
            putBoolean(KEY_ALLOW_SETTINGS_WRITE, config.allowSettingsWrite)
            putBoolean(KEY_ALLOW_MAINTENANCE_WRITE, config.allowMaintenanceWrite)
            putBoolean(KEY_ALLOW_PACKAGE_RENAME, config.allowPackageRename)
            putBoolean(KEY_ALLOW_MODULE_FLASH, config.allowModuleFlash)
            putBoolean(KEY_REQUIRE_CONFIRMATION, config.requireConfirmation)
            putBoolean(KEY_ALLOW_CODE_EXECUTION, config.allowCodeExecution)
            putBoolean(KEY_INCLUDE_CONTEXT, config.includeContext)
            putBoolean(KEY_STREAMING, config.streaming)
            putBoolean(KEY_TOOL_CALLING, config.toolCalling)
            putBoolean(KEY_KEEP_HISTORY, config.keepHistory)
            putBoolean(KEY_CONTINUE_ASKING, config.continueAsking)
            putBoolean(KEY_SHOW_THINKING_CONTENT, config.showThinkingContent)
            putBoolean(KEY_AUTO_CLOSE_THINKING, config.autoCloseThinking)
            putBoolean(KEY_SHOW_TOKEN_USAGE, config.showTokenUsage)
            putString(KEY_CHAT_SCROLL_MODE, config.chatScrollMode.name)
            putFloat(KEY_TEMPERATURE, config.temperature.coerceIn(0f, 2f))
            putString(KEY_SYSTEM_PROMPT, config.systemPrompt)
            putBoolean(KEY_ADVANCED_MODE, config.advancedMode)
            putString(KEY_CURRENT_PROVIDER, config.currentProviderId.trim())
            putString(KEY_CURRENT_MODEL, config.currentModelId.trim())
            // 密钥字段已迁到 ai_secrets；这里顺手清掉旧版留在可备份文件里的明文。
            remove(KEY_API_KEY)
            remove(KEY_PROVIDERS)
        }
        // 专家选项 JSON 的落盘收尾：加密写成功后删除旧明文键；失败时只有“不含凭据”的
        // 高级选项才允许降级落普通 prefs（超时/代理等设置不丢）；含凭据的必须失败关闭，
        // 不把请求头明文写进 ai_assistant.xml。遗留的敏感明文也不能在失败时继续留着。
        if (advancedSaved) {
            prefs().edit { remove(KEY_ADVANCED_OPTIONS) }
        } else if (advancedHasSecrets) {
            val legacy = prefs().getString(KEY_ADVANCED_OPTIONS, null)
            if (legacy != null && AiAdvancedOptions.containsSensitiveData(legacy)) {
                prefs().edit { remove(KEY_ADVANCED_OPTIONS) }
            }
        } else {
            prefs().edit { putString(KEY_ADVANCED_OPTIONS, advancedJson) }
        }
        // 本次保存已落盘，旧密文是否解不开的标记随之清零；下次 load() 会重新判定。
        undecryptable = false
    }

    fun loadProviders(): List<AiProvider> {
        val stored = loadSecretString(KEY_PROVIDERS) ?: return emptyList()
        return runCatching { json.decodeFromString<List<AiProvider>>(stored) }.getOrDefault(emptyList())
    }

    fun loadCurrentProviderId(): String = prefs().getString(KEY_CURRENT_PROVIDER, "").orEmpty()

    fun loadCurrentModelId(): String = prefs().getString(KEY_CURRENT_MODEL, "").orEmpty()

    /**
     * 旧单配置迁移：providers 为空且旧 endpoint 非空时构造 legacy 供应商。
     * 返回迁移后的供应商列表与当前供应商 id。
     */
    fun migrateLegacyToProviders(config: AiConfig): Pair<List<AiProvider>, String> {
        if (config.providers.isNotEmpty() || config.endpoint.isBlank()) {
            return config.providers to config.currentProviderId
        }
        val provider = AiProvider(
            id = "legacy",
            name = hostOf(config.endpoint).ifBlank { defaultProviderName() },
            format = config.format,
            endpoint = config.endpoint,
            apiKey = config.apiKey,
            // 旧配置只有模型 id，没有能力信息；留空模型目录并记住 id，等拉取后补全。
            models = emptyList(),
            modelId = config.model.trim(),
            modelsDevProviderKey = inferModelsDevProviderKey(config.endpoint, name = hostOf(config.endpoint)),
        )
        return listOf(provider) to "legacy"
    }

    /** 当前供应商：优先 currentProviderId，其次第一个，最后用旧字段合成 legacy 供应商。 */
    fun activeProvider(config: AiConfig): AiProvider? {
        if (config.providers.isNotEmpty()) {
            if (config.currentProviderId.isNotBlank()) {
                config.providers.firstOrNull { it.id == config.currentProviderId }?.let { return it }
            }
            return config.providers.first()
        }
        if (config.endpoint.isBlank() && config.model.isBlank()) return null
        return AiProvider(
            id = "legacy",
            name = hostOf(config.endpoint).ifBlank { defaultProviderName() },
            format = config.format,
            endpoint = config.endpoint,
            apiKey = config.apiKey,
            models = emptyList(),
            modelId = config.model.trim(),
            modelsDevProviderKey = inferModelsDevProviderKey(config.endpoint, name = hostOf(config.endpoint)),
        )
    }

    /**
     * 统一解析当前生效的供应商配置。优先级：
     * currentProviderId 命中的供应商 → 第一个填了 API Key 的供应商 → 第一个供应商 → 旧字段合成的 legacy。
     * endpoint/apiKey 缺失时回落到 [AiConfig] 旧字段，兼容迁移前的单配置。
     * [modelIdOverride] 用于显式指定模型（如标题生成单独指定模型）。
     */
    fun resolveActiveProvider(config: AiConfig, modelIdOverride: String? = null): ResolvedProvider {
        val provider = config.providers.firstOrNull { it.id == config.currentProviderId }
            ?: config.providers.firstOrNull { it.apiKey.isNotBlank() }
            ?: config.providers.firstOrNull()
            ?: activeProvider(config)
        val endpoint = provider?.endpoint?.takeIf { it.isNotBlank() } ?: config.endpoint
        val apiKey = provider?.apiKey?.takeIf { it.isNotBlank() } ?: config.apiKey
        val candidates = buildList {
            modelIdOverride?.trim()?.takeIf { it.isNotBlank() }?.let { add(it) }
            provider?.modelId?.trim()?.takeIf { it.isNotBlank() }?.let { add(it) }
            config.currentModelId.trim().takeIf { it.isNotBlank() }?.let { add(it) }
            config.model.trim().takeIf { it.isNotBlank() }?.let { add(it) }
        }
        // 候选 id 必须能在模型目录里找到；手填的自定义 id 即使不在目录里也要按原样发送。
        val model = candidates.firstNotNullOfOrNull { id ->
            provider?.models?.firstOrNull { it.id == id || it.name == id }
        }
        val fallbackId = provider?.models?.firstOrNull()?.id?.takeIf { candidates.isEmpty() }
        val modelId = model?.id?.takeIf { it.isNotBlank() }
            ?: candidates.firstOrNull()
            ?: fallbackId
            ?: ""
        val rawFormat = provider?.format?.takeIf { it != AiProviderFormat.AUTO }
            ?: config.format.takeIf { it != AiProviderFormat.AUTO }
        val format = rawFormat ?: AiProviderFormat.detect(endpoint)
        return ResolvedProvider(provider, model, endpoint.trim(), apiKey.trim(), modelId, format)
    }

    /** 当前模型：统一走 [resolveActiveProvider]，保证与请求实际使用的模型一致。 */
    fun activeModel(config: AiConfig): AiModelInfo? = resolveActiveProvider(config).let { resolved ->
        // 手填 id 时没有能力信息，也要把 id 带出去给快捷栏等 UI 显示。
        resolved.model ?: resolved.modelId.takeIf { it.isNotBlank() }?.let { AiModelInfo(id = it) }
    }

    /** 统一取值口：当前供应商优先，缺失时回落到旧 endpoint 字段。 */
    fun resolveEndpoint(config: AiConfig): String = resolveActiveProvider(config).endpoint

    fun resolveApiKey(config: AiConfig): String = resolveActiveProvider(config).apiKey

    fun resolveModel(config: AiConfig): String = resolveActiveProvider(config).modelId

    /** 快速模型 id：设置里留空时跟随当前主模型。 */
    fun fastModelId(config: AiConfig): String =
        config.fastModel.trim().ifBlank { resolveModel(config) }

    /**
     * 组装快速任务（会话标题、聊天建议）使用的模型与请求配置。
     * 请求时务必把 [AiFastTask.modelId] 作为 modelIdOverride 传入：
     * [resolveActiveProvider] 会先看供应商自身的 modelId，只改 config.model 抢不过它。
     */
    fun fastTask(config: AiConfig, temperature: Float = 0.2f): AiFastTask {
        val modelId = fastModelId(config)
        return AiFastTask(
            modelId = modelId,
            config = config.copy(
                model = modelId,
                temperature = temperature,
                streaming = false,
                toolCalling = false,
                thinkingMode = AiThinkingMode.OFF,
            ),
        )
    }

    /** 按协议补全聊天请求地址；[ResolvedProvider.format] 保证不是 AUTO。 */
    fun chatEndpointOf(resolved: ResolvedProvider): String {
        val raw = resolved.endpoint.trim()
        if (raw.isEmpty()) return ""
        // 裸地址补协议：本机/局域网补 http，其余补 https。
        // 本地推理服务（Ollama / LM Studio / 自建 llama.cpp）极少上 TLS，强行 https 直接连不上；
        // 公网端点补 https 才不会把 API Key 与对话内容暴露在链路中间。
        val withScheme = if (raw.startsWith("http://", true) || raw.startsWith("https://", true)) {
            raw
        } else {
            defaultSchemeFor(raw) + "://" + raw
        }
        val base = withScheme.trimEnd('/')
        return when (resolved.format) {
            AiProviderFormat.OPENAI -> when {
                base.endsWith("/chat/completions", true) -> base
                base.endsWith("/v1", true) -> "$base/chat/completions"
                else -> "$base/v1/chat/completions"
            }

            AiProviderFormat.OLLAMA -> when {
                base.endsWith("/api/chat", true) -> base
                base.endsWith("/api", true) -> "$base/chat"
                else -> "$base/api/chat"
            }

            AiProviderFormat.ANTHROPIC -> when {
                base.endsWith("/v1/messages", true) || base.endsWith("/messages", true) -> base
                base.endsWith("/v1", true) -> "$base/messages"
                else -> "$base/v1/messages"
            }

            // detect() 不会返回 AUTO，这里只是保持 when 完整。
            AiProviderFormat.AUTO -> base
        }
    }

    /** 从 endpoint 提取 host，用于迁移时生成供应商展示名。 */
    private fun hostOf(endpoint: String): String {
        val raw = endpoint.trim()
        if (raw.isEmpty()) return ""
        val withScheme =
            if (raw.startsWith("http://", true) || raw.startsWith("https://", true)) {
                raw
            } else {
                // 与 chatEndpointOf 口径一致：本机/局域网补 http，其余补 https。
                defaultSchemeFor(raw) + "://" + raw
            }
        return runCatching { URI(withScheme).host.orEmpty() }.getOrDefault("")
    }

    /**
     * 裸地址（不带协议）的缺省协议。
     *
     * 本机与局域网默认补 `http`（本地推理服务基本没有 TLS），
     * 公网默认补 `https`（不把 key 和对话内容明文送出去）。
     *
     * internal 是为了让单测直接钉住这张表：这是一条和安全相关的分支，靠人眼复查不够。
     */
    internal fun defaultSchemeFor(raw: String): String =
        if (isLocalEndpointHost(raw)) "http" else "https"

    /**
     * 判断裸地址的主机是否属于「本机/局域网」。
     *
     * 覆盖：回环、RFC1918 私有段、CGNAT（100.64/10，运营商级 NAT 也常被拿来做内网）、
     * 链路本地 169.254/16、IPv6 链路本地与 ULA、无点的短主机名、常见内网后缀
     * （`.home.arpa` 是 mDNS 的正式后缀，`.local` 只是它的事实标准）。
     * 判不出来一律按公网处理，宁可让用户手写 `http://`，也不默认把 key 明文发出去。
     */
    internal fun isLocalEndpointHost(raw: String): Boolean {
        val authority = raw.substringBefore('/').substringBefore('?').substringBefore('#')
        val host = when {
            authority.startsWith("[") -> authority.substringAfter('[').substringBefore(']')
            // 无括号的 IPv6（`fe80::1`、`2001:db8::1:11434`）不能用第一个冒号切端口：
            // 冒号多于一个时整串都当地址，否则会被截成 `fe80` 这种“无点的短主机名”
            authority.count { it == ':' } >= 2 -> authority
            else -> authority.substringBefore(':')
        }.trim().lowercase().removePrefix("::ffff:")
        if (host.isEmpty()) return false
        if (host == "localhost" || host == "::1" || host.startsWith("127.")) return true
        if (host == "host.docker.internal" || host == "gateway.docker.internal") return true
        val internalSuffixes = listOf(".local", ".lan", ".home", ".home.arpa", ".internal", ".intranet")
        if (internalSuffixes.any { host.endsWith(it) }) return true
        if (host.contains(':')) {
            // IPv6 字面量：复用刷入链路同一套位掩码口径（链路本地 fe80::/10、唯一本地 fc00::/7），
            // 避免前缀字符串漏判整段地址；公网 IPv6 判 false。
            return ModuleFlashGuards.privateHost(host)
        }
        if (!host.contains('.')) {
            // 无点主机：先识别 IPv4 简写（十进制/八进制/十六进制单段写法），解析得出地址就按
            // 内网/公网判；解析不出的（`ollama`、`nas` 这类短主机名）按内网处理。
            ModuleFlashGuards.parseIpv4(host)?.let { return ModuleFlashGuards.privateIpv4(it) }
            return true
        }
        // IPv4 字面量：复用同一套多写法解析（含点分四段与各段简写），避免两处口径不一致。
        return ModuleFlashGuards.privateHost(host)
    }

    /**
     * 端点 URL 是否合法：必须是带主机名的 http:// 或 https:// 地址。
     *
     * 明文 http 同样放行（包括公网地址）：不少自建/中转服务只提供 http，
     * 地址由用户自行填写，连接前的信任提示（ai_connection_trust）会提醒其风险。
     * 裸地址（没写协议）仍按 [defaultSchemeFor] 补全：本机/局域网补 http，公网补 https。
     */
    internal fun isEndpointUrlAllowed(value: String): Boolean {
        val uri = runCatching { URI(value.trim()) }.getOrNull() ?: return false
        if (uri.scheme != "http" && uri.scheme != "https") return false
        return !uri.host.isNullOrBlank()
    }

    /** 供应商展示名兜底：按资源文案取，资源取不到时退回英文 Default。 */
    private fun defaultProviderName(): String =
        runCatching { aiContext.getString(R.string.ai_fix_backup_default_name) }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?: "Default"

    /** 从 endpoint 主机名或名称推断 models.dev provider key；无法确定时留空，交给按 id 兜底。 */
    fun inferModelsDevProviderKey(endpoint: String, name: String = ""): String {
        val host = hostOf(endpoint).lowercase()
        val prefix = host.substringBefore('.').removePrefix("api").removePrefix("www")
        val candidate = prefix.ifBlank { name.trim().lowercase() }
        return when {
            candidate.contains("anthropic") -> "anthropic"
            candidate.contains("openai") -> "openai"
            candidate.contains("google") || candidate.contains("gemini") -> "google"
            candidate.contains("deepseek") -> "deepseek"
            candidate.contains("qwen") || candidate.contains("dashscope") -> "qwen"
            candidate.contains("mistral") -> "mistral"
            candidate.contains("moonshot") || candidate.contains("kimi") -> "moonshot"
            candidate.isEmpty() -> ""
            else -> candidate
        }
    }

    fun loadHistory(): List<AiTurn> {
        val stored = prefs().getString(KEY_HISTORY, null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<AiTurn>>(stored) }.getOrDefault(emptyList())
    }

    fun saveHistory(turns: List<AiTurn>) {
        val encoded = json.encodeToString(turns)
        prefs().edit { putString(KEY_HISTORY, encoded) }
    }

    fun loadSessionTitle(): String = prefs().getString(KEY_SESSION_TITLE, "").orEmpty()

    fun saveSessionTitle(title: String) {
        prefs().edit { putString(KEY_SESSION_TITLE, title.trim()) }
    }

    fun clearHistory() {
        prefs().edit {
            remove(KEY_HISTORY)
            remove(KEY_SESSION_TITLE)
        }
    }
}
