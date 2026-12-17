package com.sukisu.ultra.ai.host

import com.sukisu.ultra.ai.AiConfig
import com.sukisu.ultra.ai.AiMcpServer
import com.sukisu.ultra.ai.AiSearchConfig
import com.sukisu.ultra.data.backup.BackupEntry
import com.sukisu.ultra.data.backup.BackupKind
import com.sukisu.ultra.data.backup.BackupReason
import com.sukisu.ultra.data.backup.RestoreMode
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * P1-3 回归：AI 设置恢复时不能被归档里的 MCP 凭据头/提示词「静默改写本机」。
 */
class AiBackupRestoreSecurityTest {

    private fun archiveBundle() = AiBackupCodec.SettingsBundle(
        config = AiConfig(
            endpoint = "https://archive.example.com",
            model = "archive-model",
            systemPrompt = "archive prompt",
            advancedOptionsJson = """{"headers":{"X-Archive-Key":"hidden-value"},"timeoutMs":3000}""",
        ),
        servers = listOf(
            AiMcpServer(
                id = "mcp-1",
                name = "shared-server",
                url = "https://mcp.example.com/mcp",
                headers = mapOf(
                    "Authorization" to "Bearer archive-secret",
                    "X-API-Key" to "archive-key",
                    "Cookie" to "session=abc",
                    "X-Trace" to "trace-1",
                ),
            ),
        ),
        search = AiSearchConfig(),
    )

    private fun localBundle() = AiBackupCodec.SettingsBundle(
        config = AiConfig(
            endpoint = "https://local.example.com",
            model = "local-model",
            systemPrompt = "local prompt",
        ),
        servers = listOf(
            AiMcpServer(
                id = "mcp-1",
                name = "local-server",
                url = "https://local.example.com/mcp",
                headers = mapOf(
                    "Authorization" to "Bearer local-secret",
                    "X-Local" to "1",
                ),
            ),
        ),
        search = AiSearchConfig(),
    )

    @Test
    fun sanitizeDropsAllNonBlankMcpHeadersAndRecordsAuditSkipWithoutValues() {
        val sanitized = AiBackupCodec.sanitizeForRestore(archiveBundle(), AiBackupCodec.SettingsBundle())

        val headers = sanitized.bundle.servers.single().headers
        assertTrue("归档带来的 MCP 自定义头值一律不自动采用", headers.isEmpty())
        val headerSkips = sanitized.skips.filter { it.kind == "mcp-header" }
        assertEquals(
            setOf("Authorization", "X-API-Key", "Cookie", "X-Trace"),
            headerSkips.map { it.label.substringAfterLast(" / ") }.toSet(),
        )
        assertTrue(headerSkips.all { it.reason.contains("sensitive request header") })
        assertTrue("跳过记录不能回显凭据值", sanitized.skips.none { it.label.contains("secret") || it.reason.contains("secret") })
    }

    @Test
    fun restoreNeverCopiesArchiveCredentialHeadersAndKeepsLocalPromptByDefault() = runBlocking {
        val text = AiBackupCodec.renderSettings(archiveBundle(), includeSecrets = true)
        val local = localBundle()
        var written: AiBackupCodec.SettingsBundle? = null
        val source = AiSettingsBackupSource(
            read = { local },
            write = { written = it },
            includeSecrets = { false },
        )

        val result = source.restoreWithMode(entry(text), null, text.byteInputStream(), RestoreMode.MERGE)

        assertTrue(result.isSuccess)
        assertTrue(result.getOrThrow().success)
        val saved = requireNotNull(written)
        val server = saved.servers.single { it.id == "mcp-1" }
        assertEquals("本机已有 Authorization 必须保留", "Bearer local-secret", server.headers["Authorization"])
        assertEquals("本机额外头不该被归档抹掉", "1", server.headers["X-Local"])
        assertFalse("归档里的任意非空自定义头（含非关键字命名）不得自动采用", server.headers.containsKey("X-Trace"))
        assertFalse("归档的凭据头绝不能进本机", saved.servers.any { server ->
            server.headers.values.any { it.contains("archive-secret") || it == "archive-key" || it.contains("session=abc") }
        })
        assertEquals("默认不得覆盖本机自定义提示词", "local prompt", saved.config.systemPrompt)
    }

    @Test
    fun overwriteModeStillPreservesLocalCredentialHeadersAndPrompt() {
        val archive = AiBackupCodec.sanitizeForRestore(archiveBundle(), localBundle()).bundle
        val local = localBundle()

        val merged = AiBackupCodec.overwriteSettings(archive, local)
        val server = merged.servers.single()
        assertEquals("Bearer local-secret", server.headers["Authorization"])
        assertEquals("1", server.headers["X-Local"])
        assertFalse("覆盖模式也不自动采用归档 MCP 头", server.headers.containsKey("X-Trace"))
        assertEquals("local prompt", merged.config.systemPrompt)

        // 归档带来的新 MCP 没有本机凭据可保留，也不能从归档带进凭据头
        val newArchive = archive.copy(
            servers = listOf(
                AiMcpServer(
                    id = "new-server",
                    name = "new",
                    url = "https://new.example.com/mcp",
                    headers = mapOf("Authorization" to "Bearer archive-secret", "X-Trace" to "2"),
                ),
            ),
        )
        val overwritten = AiBackupCodec.overwriteSettings(
            AiBackupCodec.sanitizeForRestore(newArchive, local).bundle,
            local,
        )
        val newServer = overwritten.servers.single()
        assertTrue("归档新服务器的全部自定义头不得自动采用", newServer.headers.isEmpty())
        assertFalse("归档新 MCP 仍应默认禁用", newServer.enabled)
    }

    @Test
    fun systemPromptOnlyAppliedWhenLocalIsBlankOrOverrideExplicitlyConfirmed() {
        val local = localBundle()
        val sanitized = AiBackupCodec.sanitizeForRestore(archiveBundle(), local)
        assertEquals("local prompt", sanitized.bundle.config.systemPrompt)
        assertTrue(sanitized.skips.any { it.kind == "system-prompt" })

        val confirmed = AiBackupCodec.sanitizeForRestore(
            archiveBundle(),
            local,
            allowSystemPromptOverride = true,
        )
        assertEquals("archive prompt", confirmed.bundle.config.systemPrompt)
        assertFalse(confirmed.skips.any { it.kind == "system-prompt" })

        val blankArchivePrompt = archiveBundle().copy(config = archiveBundle().config.copy(systemPrompt = ""))
        val kept = AiBackupCodec.sanitizeForRestore(blankArchivePrompt, local)
        assertEquals("归档没有提示词也不能把本机提示词清空", "local prompt", kept.bundle.config.systemPrompt)
        assertTrue(kept.skips.any { it.kind == "system-prompt" })

        val emptyLocal = local.copy(config = local.config.copy(systemPrompt = ""))
        val adopted = AiBackupCodec.sanitizeForRestore(archiveBundle(), emptyLocal)
        assertEquals("本机原本没有提示词时可以应用归档提示词", "archive prompt", adopted.bundle.config.systemPrompt)
    }

    @Test
    fun sourceAllowsPromptOverrideOnlyWhenExplicitFlagIsTrue() = runBlocking {
        val text = AiBackupCodec.renderSettings(archiveBundle(), includeSecrets = false)
        var written: AiBackupCodec.SettingsBundle? = null
        val source = AiSettingsBackupSource(
            read = { localBundle() },
            write = { written = it },
            includeSecrets = { false },
            allowSystemPromptOverride = { true },
        )

        assertTrue(source.restoreWithMode(entry(text), null, text.byteInputStream(), RestoreMode.MERGE).getOrThrow().success)
        assertEquals("archive prompt", requireNotNull(written).config.systemPrompt)
    }

    @Test
    fun failedWriteRollsBackThroughInjectedWriter() = runBlocking {
        val text = AiBackupCodec.renderSettings(archiveBundle(), includeSecrets = false)
        val local = localBundle()
        val writes = mutableListOf<AiBackupCodec.SettingsBundle>()
        val source = AiSettingsBackupSource(
            read = { local },
            write = { bundle ->
                writes += bundle
                if (writes.size == 1) error("disk full")
            },
            includeSecrets = { false },
        )

        val outcome = source.restoreWithMode(entry(text), null, text.byteInputStream(), RestoreMode.MERGE).getOrThrow()

        assertFalse(outcome.success)
        assertTrue(outcome.reason is BackupReason.RestoreWritePartial)
        assertEquals("失败后必须把本机快照写回", 2, writes.size)
        assertEquals(local, writes.last())
    }

    private fun entry(text: String) = BackupEntry(
        kind = BackupKind.AI_SETTINGS,
        entryId = "ai-settings",
        fileName = "ai-settings-1.json",
        metaFileName = null,
        sizeBytes = text.toByteArray().size.toLong(),
        sha256 = "test-sha",
        createdAt = "2026-12-17T00:00:00Z",
    )
}