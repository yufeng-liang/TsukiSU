package com.sukisu.ultra.ai.host

import com.sukisu.ultra.ai.AiAdvancedOptions
import com.sukisu.ultra.ai.AiConfig
import com.sukisu.ultra.ai.AiMcpServer
import com.sukisu.ultra.ai.AiProvider
import com.sukisu.ultra.ai.AiSearchConfig
import com.sukisu.ultra.ai.AiSession
import com.sukisu.ultra.ai.AiTurn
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
}