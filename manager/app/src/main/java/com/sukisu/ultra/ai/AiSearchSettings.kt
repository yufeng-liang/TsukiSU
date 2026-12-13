package com.sukisu.ultra.ai

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * 联网搜索服务提供方。
 *
 * 旧的 `NONE`（内置 DuckDuckGo / 未选择）已随 DuckDuckGo 兜底一起移除：
 * 是否参与搜索只由 [AiSearchConfig.searchEnabled] 与 [AiSearchConfig.enabled] 决定。
 */
@Serializable
enum class AiSearchProvider {
    /** Firecrawl 官方搜索 API（https://api.firecrawl.dev/v1/search）；允许匿名调用，但部分网络/IP 会返回 403。 */
    FIRECRAWL,

    /** AnySearch 官方搜索 API（https://api.anysearch.com/v1/search）；端点内置，Key 可选（匿名额度更低）。默认首选。 */
    ANYSEARCH,

    /** Tavily 官方搜索 API（https://api.tavily.com/search），面向 AI Agent，需要 API Key。 */
    TAVILY,

    /** 腾讯云元宝搜索（https://api.wsa.cloud.tencent.com/SearchPro），需要服务 API KEY。 */
    YUANBAO;

    /**
     * 是否必须自备 Key 才能调用。
     *
     * 实测（2026-11-20，请求走本地 7890 代理）：
     * - Firecrawl：不带 Key 直接 POST /v1/search 返回 200，只有匿名额度更低；
     * - AnySearch：同上，返回 200；
     * - Tavily：返回 401 missing or invalid API key；
     * - 腾讯元宝：HTTP 200，但响应体是 UnauthorizedOperation「未授权操作」，等于不可用。
     * 所以后两家没 Key 就不参与搜索，前两家可以匿名跑。
     */
    val requiresKey: Boolean get() = this == TAVILY || this == YUANBAO;

    companion object {
        /** 默认尝试顺序：AnySearch 优先，Firecrawl 作为匿名备份，再往后是必须填 Key 的服务商。 */
        val orderDefault: List<AiSearchProvider> = listOf(
            ANYSEARCH,
            FIRECRAWL,
            TAVILY,
            YUANBAO,
        )
    }
}

/**
 * 联网搜索配置。
 *
 * @property searchEnabled 联网搜索总开关；关闭后 AI 不发起任何联网搜索。
 * @property keys 各服务商的独立 Key，key 为 [AiSearchProvider.name]（枚举名做索引，改名不会串味）。
 * @property enabled 参与自动故障转移链的服务商集合；默认同时开启 [AiSearchProvider.ANYSEARCH] 与 [AiSearchProvider.FIRECRAWL]（两家都可匿名使用，互为备份）。
 * @property order 自动链的尝试顺序（设置页可拖拽排序）。
 * @property provider 仅用于旧配置迁移：旧版单选的服务商；新代码不再读写。
 * @property apiKey 仅用于旧配置迁移：旧版单一 Key；新代码不再读写。
 * @property endpoint 仅用于旧配置迁移：旧版 Firecrawl 自定义端点；新代码不再读写。
 */
@Serializable
data class AiSearchConfig(
    val searchEnabled: Boolean = true,
    val keys: Map<String, String> = emptyMap(),
    val enabled: Set<AiSearchProvider> = setOf(AiSearchProvider.ANYSEARCH, AiSearchProvider.FIRECRAWL),
    val order: List<AiSearchProvider> = AiSearchProvider.orderDefault,
    // 以下三个字段只为兼容旧版 JSON 而保留，写回时会被清空（见 AiSearchSettings#normalizeForWrite）。
    val provider: AiSearchProvider = AiSearchProvider.FIRECRAWL,
    val apiKey: String = "",
    val endpoint: String = "",
) {
    /** 取某服务商的 Key；未配置返回空串。 */
    fun keyOf(provider: AiSearchProvider): String = keys[provider.name].orEmpty()

    /** 是否加入自动故障转移链。 */
    fun isEnabled(provider: AiSearchProvider): Boolean = provider in enabled

    /** Firecrawl 与 AnySearch 允许匿名（额度更低），其余服务必须填 Key 才算可用。 */
    fun isConfigured(provider: AiSearchProvider): Boolean =
        !provider.requiresKey || keyOf(provider).isNotBlank()

    /**
     * 自动故障转移的候选服务商：按 [order] 排列，跳过未启用的和缺 Key 的；
     * [order] 里重复出现的只保留第一次。
     */
    fun failoverCandidates(): List<AiSearchProvider> = order.asSequence()
        .distinct()
        .filter { isEnabled(it) && isConfigured(it) }
        .toList()
}

/**
 * 联网搜索配置的持久化：整段 JSON 存进独立的 `ai_search` SharedPreferences。
 */
object AiSearchSettings {

    private const val PREFS_NAME = "ai_search"
    private const val KEY_CONFIG = "config"

    /**
     * 解密失败时原始密文的留证位置。
     *
     * 换机恢复后 Keystore 密钥不随备份，旧密文注定解不开；不先抄一份就走 [save]，
     * 用户填过的 Key 会被默认配置直接抹掉，之后也没法再尝试恢复。
     */
    private const val KEY_CONFIG_RECOVERY_STASH = "config_unreadable"

    /** 上一次 [load] 是否碰到「prefs 里有密文但解不开」。 */
    @Volatile
    private var undecryptable = false

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        // 手工改坏枚举值时回落到默认值，而不是让整份配置解析失败。
        // 存量配置里旧版的 "NONE"（内置 DuckDuckGo）也靠这里回落到默认的 FIRECRAWL。
        coerceInputValues = true
        encodeDefaults = true
    }

    private fun prefs() = aiContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** 是否出现过「有密文但解不开」的情况（典型是换机恢复后 Keystore 密钥缺失）。 */
    fun isUndecryptable(): Boolean = undecryptable

    /**
     * 读取配置；未配置或数据损坏时返回默认配置（默认启用 AnySearch 与 Firecrawl）。
     *
     * 旧版只存单个 `provider` + `apiKey`，这里做一次性迁移：迁成新结构后立刻回写，
     * 写回时旧字段被清空，因此不会出现「下次加载又迁移一遍」的循环（也就没有 load→save→load 递归）。
     */
    fun load(): AiSearchConfig {
        val raw = AiSecureStore.getString(prefs(), KEY_CONFIG)
        if (raw == null) {
            // 有 key 却读不出来 = 密文解不开，不是「没有配置」。换机恢复后 Keystore 密钥
            // 不在，旧密文必然解不开；不能默默当默认配置，否则下一次 save() 会把它覆盖掉。
            undecryptable = prefs().contains(KEY_CONFIG)
            return AiSearchConfig()
        }
        undecryptable = false
        val parsed = runCatching { json.decodeFromString<AiSearchConfig>(raw) }
            .getOrDefault(AiSearchConfig())
        return migrateLegacy(parsed)
    }

    /** 保存配置；Key 逐个去空白，空的 Key 直接丢弃，避免把无效字符写进 HTTP 头。 */
    fun save(config: AiSearchConfig) {
        writeConfig(normalizeForWrite(config))
    }

    /** 旧版配置迁移：keys 为空且旧 apiKey 有效时，把单一服务商迁成「一家启用 + 独立 Key」。 */
    private fun migrateLegacy(config: AiSearchConfig): AiSearchConfig {
        val migrated = migrateLegacyConfig(config)
        // 只有真的发生了迁移才回写，避免每次 load 都写盘。
        if (migrated != config) writeConfig(migrated)
        return migrated
    }

    /** 旧版配置迁移的纯计算部分（不做 IO），便于单元测试。 */
    internal fun migrateLegacyConfig(config: AiSearchConfig): AiSearchConfig {
        if (config.keys.isNotEmpty()) return config
        val provider = config.provider
        val legacyKey = config.apiKey.trim()
        // AnySearch 支持匿名：旧版只要选中它就等于「已配置」，即使没填 Key 也要迁移，
        // 否则升级后会静默退回默认的 Firecrawl，与旧行为不一致。
        // 其余服务商没有 Key 说明旧配置本来也没在用，保持默认（Firecrawl 匿名）即可。
        if (legacyKey.isEmpty() && provider != AiSearchProvider.ANYSEARCH) return config
        return normalizeForWrite(
            config.copy(
                keys = if (legacyKey.isEmpty()) emptyMap() else mapOf(provider.name to legacyKey),
                enabled = setOf(provider),
                // 旧配置里用户选中的服务商优先，其余保持默认顺序。
                order = listOf(provider) + AiSearchProvider.orderDefault.filter { it != provider },
            ),
        )
    }

    /**
     * 落盘前的统一清洗：
     * - Key 去首尾空白、丢弃空 Key；
     * - order 去重；
     * - 旧字段只用于迁移，写回时一律清空（provider 回落到默认值），防止下次加载又被当成旧配置迁移。
     */
    private fun normalizeForWrite(config: AiSearchConfig): AiSearchConfig = config.copy(
        keys = config.keys
            .mapValues { (_, value) -> value.trim() }
            .filterValues { it.isNotEmpty() },
        order = config.order.distinct(),
        provider = AiSearchProvider.FIRECRAWL,
        apiKey = "",
        endpoint = "",
    )

    /** 只做编码与写盘，不再触发迁移，供 [save] 与迁移回写共用。 */
    private fun writeConfig(config: AiSearchConfig) {
        val p = prefs()
        if (undecryptable) {
            // 先留证再覆盖，理由见 [KEY_CONFIG_RECOVERY_STASH]。
            p.getString(KEY_CONFIG, null)?.let { raw ->
                p.edit().putString(KEY_CONFIG_RECOVERY_STASH, raw).apply()
            }
        }
        // Keystore 不可用时硬失败会抛异常；收敛成"跳过本次落盘"，不让设置页崩。
        runCatching { AiSecureStore.putString(p, KEY_CONFIG, json.encodeToString(config)) }
            .onFailure { android.util.Log.w("AiSearchSettings", "保存搜索配置失败，未写入明文", it) }
        undecryptable = false
    }
}
