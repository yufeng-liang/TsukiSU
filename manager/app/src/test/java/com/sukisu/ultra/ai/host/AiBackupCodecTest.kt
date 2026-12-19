package com.sukisu.ultra.ai.host

import com.sukisu.ultra.ai.AiAdvancedOptions
import com.sukisu.ultra.ai.AiConfig
import com.sukisu.ultra.ai.AiExtensionFeature
import com.sukisu.ultra.ai.AiMcpServer
import com.sukisu.ultra.ai.AiProvider
import com.sukisu.ultra.ai.AiSearchConfig
import com.sukisu.ultra.ai.AiSession
import com.sukisu.ultra.ai.AiThemeFeature
import com.sukisu.ultra.ai.AiTurn
import com.sukisu.ultra.ai.StoredAttachmentGroup
import com.sukisu.ultra.ai.StoredAttachmentImage
import com.sukisu.ultra.ai.StoredAttachmentSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * AI 数据归档的合并规则。
 *
 * 这里每一条断言都对应一个「恢复之后用户还能不能用」的后果：密钥被空值盖掉、聊了一半的
 * 会话被旧版本盖回去、换设备后密钥全丢——这些在真机上点两下测不出来，只能靠单测钉住。
 */
class AiBackupCodecTest {

    private fun settingsBundle() = AiBackupCodec.SettingsBundle(
        config = AiConfig(apiKey = "sk-local", model = "gpt-test"),
        servers = listOf(
            AiMcpServer(
                id = "mcp-1",
                name = "local",
                url = "https://example.com/mcp",
                headers = mapOf("Authorization" to "Bearer secret"),
            ),
        ),
        search = AiSearchConfig(apiKey = "search-key", keys = mapOf("firecrawl" to "fc-key")),
    )

    @Test
    fun `redacted archive carries no secrets`() {
        val text = AiBackupCodec.renderSettings(settingsBundle(), includeSecrets = false)
        val parsed = AiBackupCodec.parseSettings(text)

        assertEquals("", parsed.config.apiKey)
        assertEquals("", parsed.search.apiKey)
        assertTrue(parsed.search.keys.values.all { it.isEmpty() })
        assertTrue(parsed.servers.single().headers.values.all { it.isEmpty() })
        // 非密钥字段照常带走，否则「备份了设置」只是备份了一半。
        assertEquals("gpt-test", parsed.config.model)
        assertEquals("https://example.com/mcp", parsed.servers.single().url)
    }

    @Test
    fun `archive with secrets round-trips verbatim`() {
        val text = AiBackupCodec.renderSettings(settingsBundle(), includeSecrets = true)
        val parsed = AiBackupCodec.parseSettings(text)

        assertEquals("sk-local", parsed.config.apiKey)
        assertEquals("search-key", parsed.search.apiKey)
        assertEquals("fc-key", parsed.search.keys["firecrawl"])
        assertEquals("Bearer secret", parsed.servers.single().headers["Authorization"])
    }

    @Test
    fun `parseSettings rejects a foreign schema`() {
        val failed = runCatching { AiBackupCodec.parseSettings("{\"schema\":\"other\",\"version\":1}") }
        assertTrue(failed.isFailure)
    }

    @Test
    fun `merge keeps the local key when the archive redacted it`() {
        val archived = AiBackupCodec.parseSettings(AiBackupCodec.renderSettings(settingsBundle(), false))
        val local = settingsBundle().copy(config = AiConfig(apiKey = "sk-real", model = "old-model"))

        val merged = AiBackupCodec.mergeSettings(archive = archived, local = local)

        // 空值 = 「这份归档没带密钥」，不是「把密钥清空」。
        assertEquals("sk-real", merged.config.apiKey)
        // 归档里有的非密钥字段照旧覆盖。
        assertEquals("gpt-test", merged.config.model)
        // 搜索 Key 同理：归档里被抹掉的空值不该清空本机已配置的 Key。
        assertEquals("search-key", merged.search.apiKey)
    }

    @Test
    fun `merge replaces the local key when the archive carries one`() {
        val archived = AiBackupCodec.parseSettings(AiBackupCodec.renderSettings(settingsBundle(), true))
        val local = settingsBundle().copy(config = AiConfig(apiKey = "sk-old", model = "old-model"))

        val merged = AiBackupCodec.mergeSettings(archive = archived, local = local)

        assertEquals("sk-local", merged.config.apiKey)
    }

    @Test
    fun `sessions merge by id and newer updatedAt wins`() {
        val local = listOf(
            AiSession(id = "s1", title = "本机较新", updatedAt = 200L, turns = listOf(AiTurn("user", "local"))),
            AiSession(id = "s2", title = "只有本机", updatedAt = 100L),
        )
        val archived = listOf(
            AiSession(id = "s1", title = "归档较旧", updatedAt = 150L, turns = listOf(AiTurn("user", "old"))),
            AiSession(id = "s3", title = "只有归档", updatedAt = 300L),
        )

        val merged = AiBackupCodec.mergeSessions(archive = archived, local = local)

        assertEquals(3, merged.size)
        // 同一 id 取更新时间较新的那份，不能拿旧归档盖掉本机更新的对话。
        assertEquals("本机较新", merged.single { it.id == "s1" }.title)
        assertEquals("只有归档", merged.single { it.id == "s3" }.title)

        // 真正写盘的是「本机没有」或「归档更新」的那些，本机较新的不重复写。
        assertEquals(listOf("s3"), AiBackupCodec.sessionsToWrite(archive = archived, local = local).map { it.id })
    }

    @Test
    fun `legacy history is adopted only when the device has none`() {
        val archived = listOf(AiTurn("user", "hi"))

        assertEquals(archived, AiBackupCodec.historyToWrite(archive = archived, local = emptyList()))
        // 本机已有历史时以本机为准：单会话历史是旧格式残留，覆盖等于丢聊天。
        assertTrue(AiBackupCodec.historyToWrite(archive = archived, local = listOf(AiTurn("user", "newer"))).isEmpty())
    }

    @Test
    fun `chat archive round-trips and reports emptiness`() {
        val bundle = AiBackupCodec.ChatBundle(
            activeSessionId = "s1",
            sessions = listOf(AiSession(id = "s1", title = "聊聊", updatedAt = 10L)),
            history = listOf(AiTurn("user", "hi")),
        )
        val parsed = AiBackupCodec.parseChat(AiBackupCodec.renderChat(bundle))

        assertEquals(bundle, parsed)
        assertFalse(parsed.isEmpty)
        assertTrue(AiBackupCodec.ChatBundle().isEmpty)
    }

    @Test
    fun `chat archive carries attachment snapshots and drops them for unknown sessions`() {
        val snapshot = StoredAttachmentSnapshot(
            groups = listOf(
                StoredAttachmentGroup(images = listOf(StoredAttachmentImage("image/png", "aGVsbG8="))),
            ),
        )
        val bundle = AiBackupCodec.ChatBundle(
            activeSessionId = "s1",
            sessions = listOf(AiSession(id = "s1", title = "带图", updatedAt = 10L)),
            attachments = mapOf("s1" to snapshot, "ghost" to snapshot),
        )
        val parsed = AiBackupCodec.parseChat(AiBackupCodec.renderChat(bundle))

        // 归档带上了附件快照（恢复后对话里的图和文件不会丢）；索引里不存在的会话 id 不保留。
        assertEquals(mapOf("s1" to snapshot), parsed.attachments)
    }

    @Test
    fun `an older chat archive without attachments still parses`() {
        val raw = """{"schema":"sukisu.ai-chat.backup","version":1,"activeSessionId":"s1",""" +
            """"sessions":[{"id":"s1","title":"旧版"}],"history":[]}"""

        val parsed = AiBackupCodec.parseChat(raw)

        assertEquals("旧版", parsed.sessions.single().title)
        assertTrue(parsed.attachments.isEmpty())
    }

    @Test
    fun `advanced options credentials never reach a redacted archive`() {
        val options = """{"headers":{"Authorization":"Bearer sk-raw","X-Trace":"abc"},"extraBody":{"api_key":"sk-body","temperature":0.2}}"""
        val bundle = settingsBundle().let { it.copy(config = it.config.copy(advancedOptionsJson = options)) }

        val parsed = AiBackupCodec.parseSettings(AiBackupCodec.renderSettings(bundle, includeSecrets = false))
        val archived = AiAdvancedOptions.parse(parsed.config.advancedOptionsJson).getOrThrow()

        // 专家模式能塞任意 header / body，只清 apiKey 就等于允许把 key 写进网盘。
        assertTrue(archived.headers.values.all { it.isBlank() })
        assertFalse(archived.extraBody.containsKey("api_key"))
        // header 名可以随便起（`X-Custom: sk-…` 一样能过），名字筛不干净，所以值一律清空、
        // 只留 header 名让用户知道原来配过哪些；extraBody 的键是固定语义，才按名字筛。
        assertTrue(archived.headers.containsKey("X-Trace"))
        // 不含凭据的字段照旧带走，否则「备份了高级选项」只剩空壳。
        assertTrue(archived.extraBody.containsKey("temperature"))
    }

    @Test
    fun `merge keeps the local capability grants`() {
        val archived = AiBackupCodec.parseSettings(
            AiBackupCodec.renderSettings(
                settingsBundle().let { it.copy(config = AiConfig(allowRootAccess = true, allowModuleInstall = true)) },
                includeSecrets = true,
            )
        )
        val local = settingsBundle().copy(config = AiConfig(allowRootAccess = false, allowModuleInstall = false, allowWebAccess = true))

        val merged = AiBackupCodec.mergeSettings(archive = archived, local = local)

        // 恢复归档不是给人授权：能力位一律以本机为准，否则一份旧归档就能静默提权。
        assertFalse(merged.config.allowRootAccess)
        assertFalse(merged.config.allowModuleInstall)
        assertTrue(merged.config.allowWebAccess)
    }

    @Test
    fun `merge keeps providers and servers the archive does not know about`() {
        val archived = AiBackupCodec.parseSettings(
            AiBackupCodec.renderSettings(
                settingsBundle().let {
                    it.copy(
                        config = it.config.copy(providers = listOf(AiProvider(id = "p1", name = "归档"))),
                        servers = emptyList(),
                    )
                },
                includeSecrets = true,
            )
        )
        val local = settingsBundle().let {
            it.copy(
                config = it.config.copy(
                    providers = listOf(
                        AiProvider(id = "p1", name = "本机"),
                        AiProvider(id = "p2", name = "只有本机"),
                    ),
                ),
                servers = emptyList(),
            )
        }

        val merged = AiBackupCodec.mergeSettings(archive = archived, local = local)

        // 整批替换会把用户在本机新加的供应商抹掉，那不是「恢复」而是「回滚到别人的机器」。
        assertEquals(setOf("p1", "p2"), merged.config.providers.map { it.id }.toSet())
        assertEquals("归档", merged.config.providers.single { it.id == "p1" }.name)
    }

    @Test
    fun `a tie on updatedAt keeps the local session`() {
        val local = listOf(AiSession(id = "s1", title = "本机", updatedAt = 100L))
        val archived = listOf(AiSession(id = "s1", title = "归档", updatedAt = 100L))

        assertEquals("本机", AiBackupCodec.mergeSessions(archive = archived, local = local).single().title)
        // 时间戳打平时不该写盘：写一份没变的会话只会白改一次会话表。
        assertTrue(AiBackupCodec.sessionsToWrite(archive = archived, local = local).isEmpty())
    }

    @Test
    fun `an explicit null active session parses as no active session`() {
        val raw = """{"schema":"sukisu.ai-chat.backup","version":1,"activeSessionId":null,"sessions":[],"history":[]}"""

        // JsonNull 的 content 是字面量 "null"，直接取会把「没有当前会话」变成一个叫 null 的会话 id。
        assertEquals(null, AiBackupCodec.parseChat(raw).activeSessionId)
    }

    @Test
    fun `overwrite takes the archive list as the whole list`() {
        val archived = AiBackupCodec.parseSettings(
            AiBackupCodec.renderSettings(
                settingsBundle().let {
                    it.copy(
                        config = it.config.copy(providers = listOf(AiProvider(id = "p1", name = "归档"))),
                        servers = listOf(
                            AiMcpServer(id = "mcp-1", name = "归档", url = "https://a.example/mcp", headers = emptyMap()),
                        ),
                    )
                },
                includeSecrets = true,
            )
        )
        val local = settingsBundle().let {
            it.copy(
                config = it.config.copy(
                    providers = listOf(AiProvider(id = "p1", name = "本机"), AiProvider(id = "p2", name = "只有本机")),
                ),
                servers = it.servers + AiMcpServer(
                    id = "mcp-2",
                    name = "只有本机",
                    url = "https://b.example/mcp",
                    headers = emptyMap(),
                ),
            )
        }

        val overwritten = AiBackupCodec.overwriteSettings(archive = archived, local = local)

        // 覆盖：本机独有的 provider / 服务器不该再出现，归档的结构就是之后的结构。
        assertEquals(listOf("p1"), overwritten.config.providers.map { it.id })
        assertEquals("归档", overwritten.config.providers.single().name)
        assertEquals(listOf("mcp-1"), overwritten.servers.map { it.id })

        // 同一份归档走兼容：本机独有的原样保留，两种模式的差别钉在这里。
        val merged = AiBackupCodec.mergeSettings(archive = archived, local = local)
        assertEquals(setOf("p1", "p2"), merged.config.providers.map { it.id }.toSet())
        assertEquals(setOf("mcp-1", "mcp-2"), merged.servers.map { it.id }.toSet())
    }

    @Test
    fun `overwrite refills keys only for entries the archive still has`() {
        val archived = AiBackupCodec.parseSettings(
            AiBackupCodec.renderSettings(
                settingsBundle().let {
                    it.copy(
                        config = it.config.copy(
                            providers = listOf(
                                AiProvider(id = "p1", name = "归档"),
                                AiProvider(id = "p3", name = "归档带 key", apiKey = "sk-archive"),
                            ),
                            apiKey = "",
                        ),
                        search = AiSearchConfig(apiKey = ""),
                    )
                },
                includeSecrets = false,
            )
        )
        val local = settingsBundle().let {
            it.copy(
                config = it.config.copy(
                    providers = listOf(
                        AiProvider(id = "p1", name = "本机", apiKey = "sk-local"),
                        AiProvider(id = "p2", name = "本机独有", apiKey = "sk-gone"),
                    ),
                ),
            )
        }

        val overwritten = AiBackupCodec.overwriteSettings(archive = archived, local = local)
        val providers = overwritten.config.providers.associateBy { it.id }

        // 归档脱敏过：同 id 还在的，用本机 key 回填，别让用户恢复一次就丢 key。
        assertEquals("sk-local", providers.getValue("p1").apiKey)
        // 本机独有的 provider 被删了，它的 key 无处可去的也不该漂到别人身上。
        assertEquals(setOf("p1", "p3"), providers.keys)
    }

    @Test
    fun `merge refills a blank archive endpoint from the local config`() {
        val local = settingsBundle().copy(
            config = AiConfig(endpoint = "https://local.example.com/v1", apiKey = "sk-local"),
        )
        // 归档端点为空（或被清洗判成非法置空）：不能用空串把本机已配好的主端点盖掉，与 apiKey 同口径回填。
        val archive = settingsBundle().copy(config = AiConfig(endpoint = "", apiKey = ""))

        val merged = AiBackupCodec.mergeSettings(archive = archive, local = local)

        assertEquals("https://local.example.com/v1", merged.config.endpoint)
        // 归档带了非空端点时以归档为准，回填只补空值。
        val archiveWithEndpoint = settingsBundle().copy(
            config = AiConfig(endpoint = "https://archive.example.com/v1", apiKey = ""),
        )
        assertEquals(
            "https://archive.example.com/v1",
            AiBackupCodec.mergeSettings(archive = archiveWithEndpoint, local = local).config.endpoint,
        )
    }

    @Test
    fun `overwrite refills a blank archive endpoint from the local config`() {
        val local = settingsBundle().copy(
            config = AiConfig(endpoint = "https://local.example.com/v1", apiKey = "sk-local"),
        )
        val archive = settingsBundle().copy(config = AiConfig(endpoint = "", apiKey = ""))

        val overwritten = AiBackupCodec.overwriteSettings(archive = archive, local = local)

        assertEquals("https://local.example.com/v1", overwritten.config.endpoint)
    }

    @Test
    fun `every capability flag follows the local device in both modes`() {
        val fieldNames = AiConfig::class.java.declaredFields
            .filter {
                it.type == Boolean::class.javaPrimitiveType &&
                    (
                        it.name.startsWith("allow") ||
                            it.name == "requireConfirmation" ||
                            // 工具调用总开关：关着它的用户恢复一份开着的旧归档，助手就又能动手了。
                            // 它不是 allow* 前缀，但和 requireConfirmation 同一层「允不允许 AI 做事」。
                            it.name == "toolCalling"
                        )
            }
            .onEach { it.isAccessible = true }
        // 这条断言是给未来加能力位的人看的：新增一个 allow* 却不补进 capabilityConfig()，
        // 下面那圈检查会漏掉它，等于「能力位锁本机」这条承诺悄悄失效。
        assertEquals(CAPABILITY_FIELD_NAMES.size, fieldNames.size)
        // 钉住数量：24 = 22 个 allow* + requireConfirmation + toolCalling。加了新闸门就该改这里，
        // 改的时候自然会想到把它补进 withLocalCapabilities。
        assertEquals(24, CAPABILITY_FIELD_NAMES.size)

        val localConfig = capabilityConfig(enabled = false)
        val archiveBundle = settingsBundle().copy(config = capabilityConfig(enabled = true))
        val localBundle = settingsBundle().copy(config = localConfig)

        // 两种模式都必须把能力位锁在本机：恢复归档不是给人授权，一份旧归档不该静默提权。
        listOf(
            AiBackupCodec.mergeSettings(archive = archiveBundle, local = localBundle),
            AiBackupCodec.overwriteSettings(archive = archiveBundle, local = localBundle),
        ).forEach { restored ->
            fieldNames.forEach { field ->
                assertEquals(field.name, field.get(localConfig), field.get(restored.config))
            }
            assertEquals(localConfig.themeWriteFeatures, restored.config.themeWriteFeatures)
            assertEquals(localConfig.extensionWriteFeatures, restored.config.extensionWriteFeatures)
        }
    }

    @Test
    fun `future archive version is rejected with a clear error`() {
        val raw = """{"schema":"sukisu.ai-settings.backup","version":99}"""
        val failed = runCatching { AiBackupCodec.parseSettings(raw) }
        assertTrue(failed.isFailure)
        assertTrue(failed.exceptionOrNull()?.message.orEmpty().contains("version"))
    }

    @Test
    fun `missing archive version is rejected`() {
        val raw = """{"schema":"sukisu.ai-settings.backup"}"""
        assertTrue(runCatching { AiBackupCodec.parseSettings(raw) }.isFailure)
    }

    @Test
    fun `unknown fields are ignored and missing fields fall back to defaults`() {
        val raw = """{"schema":"sukisu.ai-settings.backup","version":1,"futureField":{"x":1},"config":{"model":"m1"}}"""
        val parsed = AiBackupCodec.parseSettings(raw)
        assertEquals("m1", parsed.config.model)
        // 没带的字段走默认值，不因为归档缺字段而崩。
        assertEquals("", parsed.config.apiKey)
        assertTrue(parsed.servers.isEmpty())
    }

    @Test
    fun `sanitize keeps provider http endpoints while mcp follows the runtime client rule`() {
        val archive = settingsBundle().copy(
            config = settingsBundle().config.copy(
                endpoint = "http://public.example.com/v1",
                providers = listOf(
                    AiProvider(id = "p1", name = "公网 http", endpoint = "http://public.example.com/v1"),
                    AiProvider(id = "p2", name = "内网 http", endpoint = "http://192.168.1.10:11434/v1"),
                ),
            ),
            servers = listOf(
                AiMcpServer(id = "m1", name = "公网 http", url = "http://public.example.com/mcp"),
                AiMcpServer(id = "m2", name = "回环 http", url = "http://127.0.0.1:9000/mcp"),
                AiMcpServer(id = "m3", name = "私网 http", url = "http://192.168.1.10:9000/mcp"),
            ),
        )

        val sanitized = AiBackupCodec.sanitizeForRestore(archive, local = AiBackupCodec.SettingsBundle())

        // 供应商端点与保存入口同口径，明文 http（含公网/私网）保留；MCP 与运行时客户端同口径：
        // https 一律放行，http 仅回环。纯 JVM 测试里调试包判定为 false，私网 IPv4 的 http 也被拒。
        assertEquals("http://public.example.com/v1", sanitized.bundle.config.endpoint)
        assertEquals(listOf("p1", "p2"), sanitized.bundle.config.providers.map { it.id })
        assertEquals(listOf("m2"), sanitized.bundle.servers.map { it.id })
        assertEquals(2, sanitized.skips.size)
        assertEquals(setOf("mcp"), sanitized.skips.map { it.kind }.toSet())
    }

    @Test
    fun `isValidMcpUrl delegates to the runtime client rule`() {
        // 与 AiMcpClient.isAllowedUrl 同口径：https / 回环 http 放行；公网 http 在纯 JVM（非调试包）被拒。
        assertTrue(AiBackupCodec.isValidMcpUrl("https://api.example.com/mcp"))
        assertTrue(AiBackupCodec.isValidMcpUrl("http://127.0.0.1:9000/mcp"))
        assertFalse(AiBackupCodec.isValidMcpUrl("http://public.example.com/mcp"))
        assertFalse(AiBackupCodec.isValidMcpUrl("http://192.168.1.10/mcp"))
    }

    @Test
    fun `new mcp servers brought by the archive start disabled`() {
        val local = settingsBundle()
        val archive = settingsBundle().copy(
            servers = listOf(
                AiMcpServer(id = "mcp-1", name = "本机已有", url = "https://example.com/mcp", enabled = true),
                AiMcpServer(id = "mcp-9", name = "归档新增", url = "https://example.com/mcp2", enabled = true),
            ),
        )

        val sanitized = AiBackupCodec.sanitizeForRestore(archive, local)

        assertTrue(sanitized.bundle.servers.single { it.id == "mcp-1" }.enabled)
        assertFalse(sanitized.bundle.servers.single { it.id == "mcp-9" }.enabled)
    }

    @Test
    fun `audit keeps existing servers enabled and only disables new ones against the local snapshot`() {
        val local = settingsBundle()
        val archive = settingsBundle().copy(
            servers = listOf(
                AiMcpServer(id = "mcp-1", name = "本机已有", url = "https://example.com/mcp", enabled = true),
                AiMcpServer(id = "mcp-9", name = "归档新增", url = "https://example.com/mcp2", enabled = true),
            ),
        )
        val text = AiBackupCodec.renderSettings(archive, includeSecrets = true)

        // 确认页审计要对照本机快照：本机已有的服务器不能被误标成「恢复后禁用」。
        val parsed = AiBackupCodec.parseSettingsWithAudit(text, local = local)

        assertTrue(parsed.bundle.servers.single { it.id == "mcp-1" }.enabled)
        assertFalse(parsed.bundle.servers.single { it.id == "mcp-9" }.enabled)
    }

    @Test
    fun `nested credential keys are redacted at any depth`() {
        val options = """{"headers":{"Authorization":"Bearer top"},"extraBody":{"nested":{"api_key":"sk-nested","temperature":0.3},"api_key":"sk-top"}}"""
        val bundle = settingsBundle().copy(config = settingsBundle().config.copy(advancedOptionsJson = options))

        val parsed = AiBackupCodec.parseSettings(AiBackupCodec.renderSettings(bundle, includeSecrets = false))
        val archived = parsed.config.advancedOptionsJson

        // 任意层级的凭据值/键名都不能进归档；非凭据字段照常留下。
        assertFalse(archived.contains("sk-nested"))
        assertFalse(archived.contains("sk-top"))
        assertFalse(archived.contains("api_key"))
        assertTrue(archived.contains("temperature"))
    }

    /** 所有能力位一起开/一起关；列表必须与 [CAPABILITY_FIELD_NAMES] 一一对应。 */
    private fun capabilityConfig(enabled: Boolean) = AiConfig(
        allowRootAccess = enabled,
        allowSuperuserAccess = enabled,
        allowModuleAccess = enabled,
        allowExtensionAccess = enabled,
        allowWebAccess = enabled,
        allowThemeRead = enabled,
        allowThemeWrite = enabled,
        allowExtensionWrite = enabled,
        allowSuperuserRootControl = enabled,
        allowSuperuserTemporaryRoot = enabled,
        allowSuperuserSwitch = enabled,
        allowModuleInstall = enabled,
        allowBackupWrite = enabled,
        allowThemeStoreRead = enabled,
        allowThemeStoreWrite = enabled,
        allowProxyWrite = enabled,
        allowModuleOps = enabled,
        allowSettingsWrite = enabled,
        allowMaintenanceWrite = enabled,
        allowPackageRename = enabled,
        allowModuleFlash = enabled,
        requireConfirmation = enabled,
        allowCodeExecution = enabled,
        toolCalling = enabled,
        themeWriteFeatures = if (enabled) AiThemeFeature.ALL_IDS else emptySet(),
        extensionWriteFeatures = if (enabled) AiExtensionFeature.ALL_IDS else emptySet(),
    )

    private companion object {
        val CAPABILITY_FIELD_NAMES = setOf(
            "allowRootAccess",
            "allowSuperuserAccess",
            "allowModuleAccess",
            "allowExtensionAccess",
            "allowWebAccess",
            "allowThemeRead",
            "allowThemeWrite",
            "allowExtensionWrite",
            "allowSuperuserRootControl",
            "allowSuperuserTemporaryRoot",
            "allowSuperuserSwitch",
            "allowModuleInstall",
            "allowBackupWrite",
            "allowThemeStoreRead",
            "allowThemeStoreWrite",
            "allowProxyWrite",
            "allowModuleOps",
            "allowSettingsWrite",
            "allowMaintenanceWrite",
            "allowPackageRename",
            "allowModuleFlash",
            "requireConfirmation",
            "allowCodeExecution",
            "toolCalling",
        )
    }
}