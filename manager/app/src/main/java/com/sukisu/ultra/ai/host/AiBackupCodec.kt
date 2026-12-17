package com.sukisu.ultra.ai.host

import com.sukisu.ultra.ai.AiAdvancedOptions
import com.sukisu.ultra.ai.AiConfig
import com.sukisu.ultra.ai.AiMcpServer
import com.sukisu.ultra.ai.AiSearchConfig
import com.sukisu.ultra.ai.AiSession
import com.sukisu.ultra.ai.AiSettings
import com.sukisu.ultra.ai.AiTurn
import com.sukisu.ultra.ai.StoredAttachmentSnapshot
import java.net.URI
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * AI 助手数据的归档编解码。
 *
 * 单独抽出来（不碰 Android、不碰 prefs）是为了能在 JVM 单测里跑：这里每一条合并规则都
 * 是「恢复之后用户的密钥还在不在、聊天记录会不会丢」的直接来源，靠真机点两下测不出来。
 *
 * 两条硬规则：
 * 1. 密钥可以被**排除**（默认就不备份），但排除后恢复时绝不能用空值盖掉本机现值——
 *    那等于把用户填好的 API Key 静默清空，聊天直接不能用了。
 * 2. 会话按 id 合并、`updatedAt` 大者胜。整批替换会让「另一台设备上聊了一半的会话」
 *    把本机更新的同一会话盖回旧版本。
 */
object AiBackupCodec {

    const val SETTINGS_SCHEMA = "sukisu.ai-settings.backup"
    const val CHAT_SCHEMA = "sukisu.ai-chat.backup"
    const val VERSION = 1

    /**
     * 可读取的最旧归档版本。当前版本读自己写出的归档；更老的版本若结构没变，按默认值补齐字段。
     * 版本号策略：major 拒绝（未来高版本归档可能含当前版本不理解的语义，不能硬读），
     * minor/旧版本向前兼容；归档里的未知字段一律忽略（json 已开 ignoreUnknownKeys）。
     */
    const val MIN_VERSION = 1

    private val json = Json {
        prettyPrint = true
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    private val sessionsSerializer = ListSerializer(AiSession.serializer())
    private val historySerializer = ListSerializer(AiTurn.serializer())
    private val attachmentsSerializer = MapSerializer(String.serializer(), StoredAttachmentSnapshot.serializer())
    private val serversSerializer = ListSerializer(AiMcpServer.serializer())

    /** 助手设置：模型/供应商、能力开关、MCP 服务器、联网搜索。 */
    data class SettingsBundle(
        val config: AiConfig = AiConfig(),
        val servers: List<AiMcpServer> = emptyList(),
        val search: AiSearchConfig = AiSearchConfig(),
    )

    /**
     * 聊天数据：会话列表 + 旧的单会话历史 + 当前选中会话 + 附件快照（会话 id → 分组）。
     *
     * 附件（图片/文件 base64）原先存在会话文件旁边的 `attachments/<id>.json`，不进归档；
     * 恢复后用户会看到旧对话里的图和文件「消失了」，重发也带不上。现在一并随归档走，
     * 老归档没有 `attachments` 字段时按空表处理（只是没有附件，正文照常恢复）。
     */
    data class ChatBundle(
        val activeSessionId: String? = null,
        val sessions: List<AiSession> = emptyList(),
        val history: List<AiTurn> = emptyList(),
        val attachments: Map<String, StoredAttachmentSnapshot> = emptyMap(),
    ) {
        val isEmpty: Boolean get() = sessions.isEmpty() && history.isEmpty()
    }

    fun renderSettings(bundle: SettingsBundle, includeSecrets: Boolean): String {
        val root = buildJsonObject {
            put("schema", SETTINGS_SCHEMA)
            put("version", VERSION)
            put("includeSecrets", includeSecrets)
            put(
                "config",
                json.encodeToJsonElement(
                    AiConfig.serializer(),
                    if (includeSecrets) bundle.config else redact(bundle.config),
                ),
            )
            put(
                "mcpServers",
                json.encodeToJsonElement(
                    serversSerializer,
                    if (includeSecrets) bundle.servers else bundle.servers.map(::redact),
                ),
            )
            put(
                "search",
                json.encodeToJsonElement(
                    AiSearchConfig.serializer(),
                    if (includeSecrets) bundle.search else redact(bundle.search),
                ),
            )
        }
        return json.encodeToString(JsonElement.serializer(), root)
    }

    /** 解析结果 + 这份归档里到底有没有密钥（巡检/恢复提示要据此说话）。 */
    data class ParsedSettings(val bundle: SettingsBundle, val hasSecrets: Boolean)

    /** 恢复时被跳过的单条归档条目：非法外联目标不落本机，原因留给确认页/结果文案。 */
    data class RestoredSkip(
        /** 条目类别：endpoint / provider / mcp。 */
        val kind: String,
        /** 条目展示名或地址，便于用户核对是哪一条被跳过。 */
        val label: String,
        /** 跳过原因（内部短文案，不回显凭据）。 */
        val reason: String,
    )

    /** 带审计信息的解析结果：除 bundle/是否含密钥外，还带上被校验跳过的条目。 */
    data class ParsedSettingsWithAudit(
        val bundle: SettingsBundle,
        val hasSecrets: Boolean,
        val skips: List<RestoredSkip>,
    )

    fun parseSettings(text: String): SettingsBundle = parseSettingsWithMeta(text).bundle

    fun parseSettingsWithMeta(text: String): ParsedSettings {
        val root = json.parseToJsonElement(text).jsonObject
        require(root["schema"]?.jsonPrimitive?.content == SETTINGS_SCHEMA) {
            "unknown schema: ${root["schema"]}"
        }
        checkVersion(root)
        val config = root["config"]?.let { json.decodeFromJsonElement(AiConfig.serializer(), it) }
            ?: AiConfig()
        val servers = root["mcpServers"]?.let {
            json.decodeFromJsonElement(serversSerializer, it)
        } ?: emptyList()
        val search = root["search"]?.let { json.decodeFromJsonElement(AiSearchConfig.serializer(), it) }
            ?: AiSearchConfig()
        val bundle = SettingsBundle(config = config, servers = servers, search = search)
        return ParsedSettings(bundle = bundle, hasSecrets = containsSecrets(bundle))
    }

    /** 解析 + 恢复前校验：非法外联目标被过滤并记入 [ParsedSettingsWithAudit.skips]，不原样写回本机。 */
    fun parseSettingsWithAudit(text: String): ParsedSettingsWithAudit {
        val meta = parseSettingsWithMeta(text)
        val sanitized = sanitizeForRestore(meta.bundle, local = SettingsBundle())
        return ParsedSettingsWithAudit(
            bundle = sanitized.bundle,
            hasSecrets = meta.hasSecrets,
            skips = sanitized.skips,
        )
    }

    /** 归档版本兼容检查：[MIN_VERSION]..[VERSION] 可读；未来高版本（>VERSION）明确拒绝。 */
    private fun checkVersion(root: JsonObject) {
        val version = root["version"]?.jsonPrimitive?.intOrNull
        require(version != null && version in MIN_VERSION..VERSION) {
            "unsupported archive version: ${root["version"] ?: "missing"}"
        }
    }

    /**
     * 恢复前清洗归档：把通不过外联目标校验的 provider / MCP / 主端点剔掉并记录原因；
     * 归档新增的 MCP 服务器默认置为关闭，等用户在设置页核对后再手动启用。
     *
     * 校验口径与保存入口一致：https 一律放行；http 仅回环/私网/CGNAT/内网后缀/短主机名。
     * 非法条目跳过而不是让整份恢复失败——一份归档里有一条坏地址，不该把其余合法配置一起挡掉。
     */
    fun sanitizeForRestore(
        archive: SettingsBundle,
        local: SettingsBundle,
        allowSystemPromptOverride: Boolean = false,
    ): SanitizedBundle {
        val skips = mutableListOf<RestoredSkip>()

        // systemPrompt 是会影响 AI 行为的一段指令：本机已有自定义提示词时，归档不能静默覆盖
        // （也不能用空串把本机提示词清掉）。只有本机没有提示词，或调用方明确确认要采用归档提示词
        // 时才应用归档值。
        val archivePrompt = archive.config.systemPrompt
        val localPrompt = local.config.systemPrompt
        val skipArchivePrompt = !allowSystemPromptOverride &&
            localPrompt.isNotBlank() &&
            archivePrompt != localPrompt
        if (skipArchivePrompt) {
            skips += RestoredSkip(
                "system-prompt",
                "System prompt",
                if (archivePrompt.isBlank()) {
                    "local system prompt kept; archive has no custom prompt"
                } else {
                    "local system prompt kept; archive prompt not applied without explicit confirmation"
                },
            )
        }
        val keptPrompt = if (skipArchivePrompt) localPrompt else archivePrompt

        val keptEndpoint = if (archive.config.endpoint.isBlank() ||
            isValidProviderEndpoint(archive.config.endpoint)
        ) {
            archive.config.endpoint
        } else {
            skips += RestoredSkip("endpoint", archive.config.endpoint, "invalid endpoint URL")
            ""
        }

        val keptProviders = archive.config.providers.mapNotNull { provider ->
            if (provider.endpoint.isBlank() || isValidProviderEndpoint(provider.endpoint)) {
                provider
            } else {
                skips += RestoredSkip(
                    "provider",
                    provider.name.ifBlank { provider.id },
                    "invalid provider endpoint URL",
                )
                null
            }
        }

        val keptServers = archive.servers.mapNotNull { server ->
            if (!isValidMcpUrl(server.url)) {
                skips += RestoredSkip("mcp", server.name.ifBlank { server.id }, "invalid MCP URL")
                return@mapNotNull null
            }
            val serverLabel = server.name.ifBlank { server.id }
            val safeHeaders = LinkedHashMap<String, String>()
            server.headers.forEach { (name, value) ->
                if (value.isBlank()) return@forEach
                if (isSensitiveHeaderName(name)) {
                    // 自定义鉴权头不随归档跨设备写回：归档可能是别人的/放共享网盘上的，
                    // 敏感请求头只能由用户在本机重新填写。
                    skips += RestoredSkip(
                        "mcp-header",
                        serverLabel + " / " + name,
                        "sensitive request header not restored",
                    )
                } else {
                    safeHeaders[name] = value
                }
            }
            server.copy(headers = safeHeaders)
        }.map { server ->
            val isNew = local.servers.none { it.id == server.id }
            // 归档带来的新 MCP 先关闭：不可信地址不会随恢复自动生效，核对后再手动开。
            if (isNew) server.copy(enabled = false) else server
        }

        val sanitized = SettingsBundle(
            config = archive.config.copy(
                endpoint = keptEndpoint,
                providers = keptProviders,
                systemPrompt = keptPrompt,
            ),
            servers = keptServers,
            search = archive.search,
        )
        return SanitizedBundle(bundle = sanitized, skips = skips)
    }

    /** MCP 自定义请求头里名字像凭据的（Authorization / X-API-Key / Cookie 等）一律拦截。 */
    internal fun isSensitiveHeaderName(name: String): Boolean = AiAdvancedOptions.isCredentialName(name)

    /** 校验后的归档 + 被跳过条目清单。 */
    data class SanitizedBundle(val bundle: SettingsBundle, val skips: List<RestoredSkip>)

    /** 供应商端点校验：与保存入口 [AiSettings.isEndpointUrlAllowed] 同口径。 */
    internal fun isValidProviderEndpoint(endpoint: String): Boolean =
        AiSettings.isEndpointUrlAllowed(endpoint)

    /**
     * MCP 服务器地址校验：https 一律放行；http 仅回环/私网/CGNAT/内网后缀/短主机名。
     * 策略面与 [AiMcpClient] 的 validUrl 对齐；这里不依赖宿主上下文，供归档恢复的纯 JVM 侧调用。
     */
    internal fun isValidMcpUrl(url: String): Boolean {
        val uri = runCatching { URI(url.trim()) }.getOrNull() ?: return false
        if (uri.scheme != "http" && uri.scheme != "https") return false
        if (uri.host.isNullOrBlank()) return false
        if (uri.scheme == "http" && !AiSettings.isLocalEndpointHost(uri.host)) return false
        return true
    }

    /** 任一处还带着非空凭据就算「含密钥」：恢复这类归档会覆盖本机的 Key。 */
    fun containsSecrets(bundle: SettingsBundle): Boolean =
        bundle.config.apiKey.isNotBlank() ||
            bundle.config.providers.any { it.apiKey.isNotBlank() } ||
            advancedOptionsHaveSecrets(bundle.config.advancedOptionsJson) ||
            bundle.servers.any { server -> server.headers.values.any { it.isNotBlank() } } ||
            bundle.search.apiKey.isNotBlank() ||
            bundle.search.keys.values.any { it.isNotBlank() }

    fun renderChat(bundle: ChatBundle): String {
        val root = buildJsonObject {
            put("schema", CHAT_SCHEMA)
            put("version", VERSION)
            put("activeSessionId", bundle.activeSessionId)
            put("sessions", json.encodeToJsonElement(sessionsSerializer, bundle.sessions))
            put("history", json.encodeToJsonElement(historySerializer, bundle.history))
            put("attachments", json.encodeToJsonElement(attachmentsSerializer, bundle.attachments))
        }
        return json.encodeToString(JsonElement.serializer(), root)
    }

    fun parseChat(text: String): ChatBundle {
        val root = json.parseToJsonElement(text).jsonObject
        require(root["schema"]?.jsonPrimitive?.content == CHAT_SCHEMA) {
            "unknown schema: ${root["schema"]}"
        }
        checkVersion(root)
        // JsonNull 的 jsonPrimitive.content 是字面量 "null"，直接取会让 activeSessionId 变成
        // 一个叫 "null" 的会话 id（下游查不到，但看上去像有值）。只有真正的字符串才算数。
        val active = (root["activeSessionId"] as? JsonPrimitive)
            ?.takeIf { it.isString }
            ?.content
            ?.ifBlank { null }
        val sessions = (root["sessions"]?.let { json.decodeFromJsonElement(sessionsSerializer, it) }
            ?: emptyList()).filter { it.id.isNotBlank() }
        val history = root["history"]?.let { json.decodeFromJsonElement(historySerializer, it) }
            ?: emptyList()
        // 老归档没有 attachments 字段：按空表处理，正文恢复不受影响。
        val sessionIds = sessions.mapTo(mutableSetOf()) { it.id }
        val attachments = (root["attachments"]?.let {
            json.decodeFromJsonElement(attachmentsSerializer, it)
        } ?: emptyMap()).filterKeys { it in sessionIds }
        return ChatBundle(
            activeSessionId = active,
            sessions = sessions,
            history = history,
            attachments = attachments,
        )
    }

    /**
     * 把归档里被排除掉的密钥补回本机现值。
     *
     * 只在归档值为空时补：用户在归档里明确写了一个新 key，就该用新的。
     */
    fun mergeSettings(
        archive: SettingsBundle,
        local: SettingsBundle,
        allowSystemPromptOverride: Boolean = false,
    ): SettingsBundle = SettingsBundle(
        config = mergeConfig(archive.config, local.config, allowSystemPromptOverride),
        // 按 id 合并，不整批替换：一份旧归档不该把用户后来新加的 MCP 服务器抹掉。
        // 归档里有、本机没有的照写，但敏感请求头必须剔除，空 header 值直接丢掉——留着会
        // 变成 `Authorization: ""`，那台服务器从此每次请求都 401，用户根本看不出原因。
        servers = archive.servers.map { server ->
            val current = local.servers.firstOrNull { it.id == server.id }
            if (current == null) {
                server.copy(headers = cleanNewHeaders(server.headers))
            } else {
                server.copy(headers = mergeMcpHeaders(server.headers, current.headers))
            }
        } + local.servers.filter { current -> archive.servers.none { it.id == current.id } },
        search = mergeSearch(archive.search, local.search),
    )

    /**
     * 覆盖：归档的结构就是本机之后的结构。
     *
     * 与本文件的合并不同，本机独有的 provider / MCP 服务器不再保留；密钥仍按 id 从本机回填
     * （归档是被脱敏过的，空值代表「这份归档没有这个 key」，不代表「要把本机的删掉」），
     * 能力位照旧锁本机。
     */
    fun overwriteSettings(
        archive: SettingsBundle,
        local: SettingsBundle,
        allowSystemPromptOverride: Boolean = false,
    ): SettingsBundle = SettingsBundle(
        config = overwriteConfig(archive.config, local.config, allowSystemPromptOverride),
        servers = archive.servers.map { server ->
            val current = local.servers.firstOrNull { it.id == server.id }
            if (current == null) {
                server.copy(headers = cleanNewHeaders(server.headers))
            } else {
                server.copy(headers = mergeMcpHeaders(server.headers, current.headers))
            }
        },
        search = mergeSearch(archive.search, local.search),
    )

    private fun overwriteConfig(
        archive: AiConfig,
        local: AiConfig,
        allowSystemPromptOverride: Boolean,
    ): AiConfig = withLocalCapabilities(
        archive.copy(
            apiKey = archive.apiKey.ifBlank { local.apiKey },
            providers = archive.providers.map { provider ->
                val current = local.providers.firstOrNull { it.id == provider.id }
                if (provider.apiKey.isNotBlank() || current == null) {
                    provider
                } else {
                    provider.copy(apiKey = current.apiKey)
                }
            },
            systemPrompt = keepLocalSystemPrompt(
                archive.systemPrompt,
                local.systemPrompt,
                allowSystemPromptOverride,
            ),
        ),
        local,
    )

    /** 归档里 app 本机没有的会话不会动本机数据；同 id 只保留 [updatedAt] 大的那条。 */
    fun mergeSessions(archive: List<AiSession>, local: List<AiSession>): List<AiSession> {
        val byId = linkedMapOf<String, AiSession>()
        local.forEach { byId[it.id] = it }
        archive.forEach { incoming ->
            if (incoming.id.isBlank()) return@forEach
            val current = byId[incoming.id]
            // 平局时本机胜：同一份归档反复恢复不该每次都重写一遍盘。
            if (current == null || incoming.updatedAt > current.updatedAt) {
                byId[incoming.id] = incoming
            }
        }
        return byId.values.toList()
    }

    /** 合并后需要真正写回本机的会话：本机没有的，或归档里更新的。 */
    fun sessionsToWrite(archive: List<AiSession>, local: List<AiSession>): List<AiSession> {
        val localById = local.associateBy { it.id }
        return archive.filter { incoming ->
            if (incoming.id.isBlank()) return@filter false
            val current = localById[incoming.id]
            current == null || incoming.updatedAt > current.updatedAt
        }
    }

    /**
     * 旧的单会话历史。
     *
     * 历史没有 id、没有时间戳，无法判定谁新，所以只在**本机为空**时采用归档内容：
     * 覆盖会把用户刚聊的内容抹掉，合并又会产生重复的问答对。
     */
    fun historyToWrite(archive: List<AiTurn>, local: List<AiTurn>): List<AiTurn> =
        if (local.isEmpty()) archive else emptyList()

    private fun mergeConfig(
        archive: AiConfig,
        local: AiConfig,
        allowSystemPromptOverride: Boolean,
    ): AiConfig {
        val providers = if (archive.providers.isEmpty()) {
            local.providers
        } else {
            val archiveIds = archive.providers.mapTo(mutableSetOf()) { it.id }
            archive.providers.map { provider ->
                val current = local.providers.firstOrNull { it.id == provider.id }
                if (provider.apiKey.isNotBlank() || current == null) {
                    provider
                } else {
                    provider.copy(apiKey = current.apiKey)
                }
            } + local.providers.filter { it.id !in archiveIds }
        }
        return withLocalCapabilities(
            archive.copy(
                apiKey = archive.apiKey.ifBlank { local.apiKey },
                providers = providers,
                systemPrompt = keepLocalSystemPrompt(
                    archive.systemPrompt,
                    local.systemPrompt,
                    allowSystemPromptOverride,
                ),
            ),
            local,
        )
    }

    /** 归档提示词只能在本机没有提示词，或用户明确确认覆盖时应用；不能静默覆盖/清空本机提示词。 */
    private fun keepLocalSystemPrompt(
        archivePrompt: String,
        localPrompt: String,
        allowOverride: Boolean,
    ): String = if (!allowOverride && localPrompt.isNotBlank() && archivePrompt != localPrompt) {
        localPrompt
    } else {
        archivePrompt
    }

    /** 归档新增 MCP：只保留非空、非敏感的自定义头。 */
    private fun cleanNewHeaders(headers: Map<String, String>): Map<String, String> =
        headers.filter { (name, value) -> value.isNotBlank() && !isSensitiveHeaderName(name) }

    /**
     * 同一 id 的 MCP 头合并：本机已有头（尤其 Authorization 等）必须保留；
     * 归档只能补充/覆盖非敏感头，敏感头永远不从归档写回。
     */
    private fun mergeMcpHeaders(
        archiveHeaders: Map<String, String>,
        localHeaders: Map<String, String>,
    ): Map<String, String> {
        val merged = LinkedHashMap<String, String>()
        localHeaders.forEach { (name, value) -> if (value.isNotBlank()) merged[name] = value }
        archiveHeaders.forEach { (name, value) ->
            if (value.isNotBlank() && !isSensitiveHeaderName(name)) merged[name] = value
        }
        return merged
    }

    /**
     * 能力位（allow*）与写权限范围不随归档走。
     *
     * 这些不是偏好，是「AI 能做什么」的授权：旧机上开过 ROOT / 模块操作 / 模块刷写、本机关掉的
     * 用户，恢复一份旧归档会被静默提权，而确认框只说「其它设置跟随归档」。授权只由本机用户在
     * 本机打开。
     *
     * 同一类东西还有三处：
     * - [AiConfig.requireConfirmation]：归档里关着「每次操作都要确认」时，恢复不能把本机的
     *   确认流程一起关掉——那是把一道安全闸交给一份旧文件。
     * - [AiConfig.toolCalling]：工具调用总开关。关着它的用户恢复一份开着的旧归档，助手就又能
     *   动手了——它和上面那个开关是同一层「允不允许 AI 做事」的授权，只是粒度更粗。
     * - 主题/扩展的写权限范围：主子开关关了时它不起作用，但主子开关开着、范围被用户收窄过的话，
     *   跟着归档走会被悄悄放宽回全部 feature。
     */
    private fun withLocalCapabilities(config: AiConfig, local: AiConfig): AiConfig = config.copy(
        allowRootAccess = local.allowRootAccess,
        allowSuperuserAccess = local.allowSuperuserAccess,
        allowModuleAccess = local.allowModuleAccess,
        allowExtensionAccess = local.allowExtensionAccess,
        allowWebAccess = local.allowWebAccess,
        allowThemeRead = local.allowThemeRead,
        allowThemeWrite = local.allowThemeWrite,
        allowExtensionWrite = local.allowExtensionWrite,
        allowSuperuserRootControl = local.allowSuperuserRootControl,
        allowSuperuserTemporaryRoot = local.allowSuperuserTemporaryRoot,
        allowSuperuserSwitch = local.allowSuperuserSwitch,
        allowModuleInstall = local.allowModuleInstall,
        allowBackupWrite = local.allowBackupWrite,
        allowThemeStoreRead = local.allowThemeStoreRead,
        allowThemeStoreWrite = local.allowThemeStoreWrite,
        allowProxyWrite = local.allowProxyWrite,
        allowModuleOps = local.allowModuleOps,
        allowSettingsWrite = local.allowSettingsWrite,
        allowMaintenanceWrite = local.allowMaintenanceWrite,
        allowPackageRename = local.allowPackageRename,
        allowModuleFlash = local.allowModuleFlash,
        allowCodeExecution = local.allowCodeExecution,
        requireConfirmation = local.requireConfirmation,
        toolCalling = local.toolCalling,
        themeWriteFeatures = local.themeWriteFeatures,
        extensionWriteFeatures = local.extensionWriteFeatures,
    )

    private fun mergeSearch(archive: AiSearchConfig, local: AiSearchConfig): AiSearchConfig = archive.copy(
        apiKey = archive.apiKey.ifBlank { local.apiKey },
        keys = mergeSecrets(archive.keys, local.keys),
    )

    /** 归档值为空就用本机现值；补完还是空的键直接丢掉（写进去只会变成一个空 header）。 */
    private fun mergeSecrets(incoming: Map<String, String>, current: Map<String, String>): Map<String, String> {
        if (incoming.isEmpty()) return current
        return incoming.mapNotNull { (key, value) ->
            val resolved = value.ifBlank { current[key].orEmpty() }
            if (resolved.isBlank()) null else key to resolved
        }.toMap()
    }

    /** 键名/字段名里出现这些词的，一律按凭据处理（宁可多清，不可漏清）。 */
    private val CREDENTIAL_MARKERS = listOf(
        "key", "token", "secret", "auth", "password", "passwd", "credential", "cookie", "session",
    )

    private fun isCredentialName(name: String): Boolean {
        val lower = name.lowercase()
        return CREDENTIAL_MARKERS.any { lower.contains(it) }
    }

    private fun redact(config: AiConfig): AiConfig = config.copy(
        apiKey = "",
        providers = config.providers.map { it.copy(apiKey = "") },
        // 专家模式的自定义 header / extraBody 里同样能塞 key（`Authorization: Bearer sk-…`），
        // 只清 apiKey 会让「不含密钥」这句承诺不成立。
        advancedOptionsJson = redactAdvancedOptions(config.advancedOptionsJson),
    )

    /**
     * 专家选项脱敏：headers 的值全清空，extraBody 里名字像凭据的键直接删掉；
     * headers / extraBody 内部再嵌套的对象、数组同样递归处理，任意层级命中凭据键名都剥离。
     *
     * 解析不出来就整个丢空：读不懂的 JSON 没法保证里面没有 key，而这份归档会落到共享存储、
     * WebDAV 甚至别人的网盘上。
     */
    private fun redactAdvancedOptions(text: String): String {
        if (text.isBlank()) return ""
        val root = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return ""
        return redactObject(root).toString()
    }

    private fun redactObject(obj: JsonObject): JsonObject = buildJsonObject {
        obj.forEach { (name, value) ->
            when (name) {
                "headers" -> (value as? JsonObject)?.let { headers ->
                    put(name, buildJsonObject { headers.keys.forEach { h -> put(h, "") } })
                }
                "extraBody" -> (value as? JsonObject)?.let { body ->
                    put(name, buildJsonObject {
                        body.forEach { (key, item) -> if (!isCredentialName(key)) put(key, redactElement(item)) }
                    })
                }
                else -> if (!isCredentialName(name)) put(name, redactElement(value))
            }
        }
    }

    private fun redactElement(element: JsonElement): JsonElement = when (element) {
        is JsonObject -> redactObject(element)
        is JsonArray -> JsonArray(element.map { redactElement(it) })
        else -> element
    }

    /** 专家选项里是否还留着凭据：递归到任意层级；读不懂时按「有」处理，宁可提示用户。 */
    private fun advancedOptionsHaveSecrets(text: String): Boolean {
        if (text.isBlank()) return false
        val root = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return true
        return elementHasSecrets(root)
    }

    private fun elementHasSecrets(element: JsonElement): Boolean = when (element) {
        is JsonObject -> element.entries.any { (key, value) ->
            when {
                isCredentialName(key) -> true
                // headers 只看值是否非空：键名可能是任意自定义头，不能按名字判凭据。
                key == "headers" && value is JsonObject ->
                    value.values.any { it.jsonPrimitive.contentOrNull?.isNotBlank() == true }
                else -> elementHasSecrets(value)
            }
        }
        is JsonArray -> element.any { elementHasSecrets(it) }
        else -> false
    }

    private fun redact(server: AiMcpServer): AiMcpServer =
        server.copy(headers = server.headers.mapValues { "" })

    private fun redact(search: AiSearchConfig): AiSearchConfig = search.copy(
        apiKey = "",
        keys = search.keys.mapValues { "" },
    )

}
