package com.sukisu.ultra.ai

import android.net.Uri
import com.sukisu.ultra.ai.api.AiBackupService
import com.sukisu.ultra.ai.host.AiBackupCodec
import com.sukisu.ultra.ai.host.AiBackupController
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * P1-3 闸门：backup_restore 必须先把确认页事实（含端点/请求头/提示词覆盖）拿给用户，
 * 用户没点确认之前绝不能调用 restore 写盘。
 */
class AiBackupConfirmGateTest {

    private class FakeBackupService(private val inspectText: String) : AiBackupService {
        var restoreCalls = 0
        var lastRestoreArgs: List<String>? = null

        override suspend fun overview(): String = "overview"
        override suspend fun list(origin: String, kind: String): String = "entry ai-settings"
        override suspend fun inspect(origin: String, kind: String, entryId: String, mode: String): String = inspectText
        override suspend fun backup(
            kinds: List<String>,
            origins: List<String>,
            selected: List<String>,
            onProgress: (String) -> Unit,
        ): String = "ok"

        override suspend fun restore(
            origin: String,
            kind: String,
            entryId: String,
            mode: String,
            onProgress: (String) -> Unit,
        ): String {
            restoreCalls++
            lastRestoreArgs = listOf(origin, kind, entryId, mode)
            return "Restored"
        }

        override suspend fun delete(
            origin: String,
            kind: String,
            entryIds: List<String>,
            onProgress: (String) -> Unit,
        ): String = "ok"

        override suspend fun importSaf(uri: Uri, kind: String, onProgress: (String) -> Unit): String = "ok"
        override suspend fun autoStatus(): String = "ok"
        override suspend fun autoConfigure(afterInstall: Boolean?, local: Boolean?, cloud: Boolean?): String = "ok"
        override suspend fun cloudStatus(): String = "ok"
    }

    private fun context(
        service: FakeBackupService,
        approve: suspend (AiApprovalRequest) -> Boolean,
        args: Map<String, String>,
    ): AiToolContext {
        val host = FakeAiHost(FakeContext(), backupOverride = service)
        AiAssistant.install(host)
        return AiToolContext(
        call = AiToolCall(id = "1", name = "backup_restore", arguments = "{}"),
        args = buildJsonObject { args.forEach { (key, value) -> put(key, JsonPrimitive(value)) } },
        config = AiConfig(allowBackupWrite = true, requireConfirmation = false),
        host = host,
        rootGranted = true,
        onProgress = {},
        onNavigation = { _, _ -> },
        onImage = {},
        onPickFile = { _, _, _ -> null },
        ask = { null },
        onConfigChanged = {},
        approve = approve,
    )
    }

    @After
    fun tearDown() {
        AiAssistant.resetForTest()
    }

    private val restoreArgs = mapOf(
        "origin" to "local",
        "kind" to "ai_settings",
        "entry_id" to "ai-settings",
        "mode" to "merge",
    )

    @Test
    fun restoreIsBlockedWhenUserDoesNotConfirmAndCardListsSensitiveFacts() = runBlocking {
        val facts = AiBackupController.aiSettingsFactsFrom(
            AiBackupCodec.renderSettings(
                AiBackupCodec.SettingsBundle(
                    config = AiConfig(
                        endpoint = "https://main.example.com/v1",
                        systemPrompt = "archive prompt",
                    ),
                    servers = listOf(
                        AiMcpServer(
                            id = "m",
                            name = "shared",
                            url = "https://mcp.example.com/mcp",
                            headers = mapOf("Authorization" to "Bearer archive-secret", "X-Trace" to "1"),
                        ),
                    ),
                ),
                includeSecrets = true,
            ),
            localPrompt = "local prompt",
        ).joinToString("\n")
        val service = FakeBackupService(inspectText = facts)
        var shownDetail = ""

        val result = BackupToolGroup.run(
            context(
                service = service,
                approve = { request ->
                    shownDetail = request.detail
                    false
                },
                args = restoreArgs,
            ),
        )

        assertEquals(AI_DENIED_MESSAGE, result)
        assertEquals("未确认不得写盘", 0, service.restoreCalls)
        assertTrue(shownDetail.contains("Restore mode: compatible"))
        assertTrue(shownDetail.contains("https://main.example.com/v1"))
        assertTrue(shownDetail.contains("mcp-header shared / X-Trace: sensitive request header"))
        assertTrue(shownDetail.contains("mcp-header"))
        assertTrue(shownDetail.contains("System prompt override: BLOCKED"))
        assertFalse("确认卡不能包含凭据值", shownDetail.contains("archive-secret"))
    }

    @Test
    fun confirmedRestoreCallsServiceAndReturnsGateFacts() = runBlocking {
        val service = FakeBackupService(inspectText = "- MCP server: shared | URL: https://mcp.example.com/mcp")
        var approvals = 0

        val result = BackupToolGroup.run(
            context(
                service = service,
                approve = {
                    approvals++
                    true
                },
                args = restoreArgs,
            ),
        )

        assertEquals(1, approvals)
        assertEquals(1, service.restoreCalls)
        assertEquals(listOf("local", "ai_settings", "ai-settings", "merge"), service.lastRestoreArgs)
        assertTrue(result.contains("Restore gate facts (shown to the user):"))
        assertTrue(result.contains("Restored"))
    }

    @Test
    fun missingEntryIdOnlyListsEntriesAndNeverPromptsOrRestores() = runBlocking {
        val service = FakeBackupService(inspectText = "should not be inspected")
        var approvals = 0

        val result = BackupToolGroup.run(
            context(
                service = service,
                approve = {
                    approvals++
                    true
                },
                args = restoreArgs - "entry_id",
            ),
        )

        assertEquals(0, approvals)
        assertEquals(0, service.restoreCalls)
        assertTrue(result.contains("entry ai-settings"))
    }
}