package com.sukisu.ultra.ai.host

import com.sukisu.ultra.ai.AiConfig
import com.sukisu.ultra.ai.AiMcpServer
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * P1-3 确认页事实：归档里的端点、请求头名字、提示词覆盖状态都必须摊开给用户看。
 * 直接调用 [AiBackupController] 的纯函数入口，不读文件、不联网。
 */
class AiBackupControllerFactsTest {

    private fun archiveText(prompt: String = "archive prompt") = AiBackupCodec.renderSettings(
        AiBackupCodec.SettingsBundle(
            config = AiConfig(
                endpoint = "https://main.example.com/v1",
                model = "archive-model",
                systemPrompt = prompt,
                advancedOptionsJson = """{"headers":{"X-Archive-Key":"hidden-value"},"timeoutMs":3000}""",
            ),
            servers = listOf(
                AiMcpServer(
                    id = "mcp-1",
                    name = "shared-server",
                    url = "https://mcp.example.com/mcp",
                    headers = mapOf(
                        "Authorization" to "Bearer archive-secret",
                        "X-Trace" to "trace-1",
                    ),
                ),
            ),
        ),
        includeSecrets = true,
    )

    @Test
    fun factsDoNotFlagExistingLocalServerAsDisabled() {
        val local = AiBackupCodec.SettingsBundle(
            servers = listOf(
                AiMcpServer(id = "mcp-1", name = "shared-server", url = "https://mcp.example.com/mcp"),
            ),
        )

        val facts = AiBackupController.aiSettingsFactsFrom(archiveText(), "local prompt", local)
        val joined = facts.joinToString("\n")

        assertTrue(joined.contains("MCP server: shared-server"))
        assertFalse("本机已存在的服务器不该被误提示「恢复后禁用」", joined.contains("disabled by the archive"))
    }

    @Test
    fun factsFlagArchiveOnlyNewServerAsDisabled() {
        val facts = AiBackupController.aiSettingsFactsFrom(
            archiveText(),
            "",
            AiBackupCodec.SettingsBundle(),
        )
        assertTrue(facts.joinToString("\n").contains("disabled by the archive"))
    }

    @Test
    fun factsListEndpointsHeaderNamesAndBlockedPromptWithoutLeakingValues() {
        val facts = AiBackupController.aiSettingsFactsFrom(archiveText(), localPrompt = "local prompt")
        val joined = facts.joinToString("\n")

        assertTrue(joined.contains("Main endpoint: https://main.example.com/v1"))
        assertTrue(joined.contains("MCP server: shared-server"))
        assertTrue(joined.contains("URL: https://mcp.example.com/mcp"))
        assertTrue("所有非空 MCP 头只以跳过记录展示名字", joined.contains("mcp-header shared-server / X-Trace"))
        assertTrue(joined.contains("mcp-header shared-server / Authorization"))
        assertTrue(joined.contains("Advanced option request headers: X-Archive-Key"))
        assertTrue(joined.contains("mcp-header"))
        assertTrue(joined.contains("shared-server / Authorization"))
        assertTrue(joined.contains("System prompt override: BLOCKED"))
        assertTrue(joined.contains("archive prompt will NOT replace it automatically"))
        assertFalse("确认页绝不能回显请求头值", joined.contains("archive-secret"))
        assertFalse("确认页绝不能回显请求头值", joined.contains("hidden-value"))
        assertFalse("MCP 头不再走不可达的 custom request headers 展示分支", joined.contains("custom request headers"))
    }

    @Test
    fun factsSayArchivePromptWillApplyWhenLocalPromptIsBlank() {
        val joined = AiBackupController.aiSettingsFactsFrom(archiveText(), localPrompt = "").joinToString("\n")
        assertTrue(joined.contains("this device has no custom prompt; the archive prompt will be applied"))
        assertFalse(joined.contains("BLOCKED"))
    }

    @Test
    fun factsSayLocalPromptIsKeptWhenArchiveHasNoPrompt() {
        val joined = AiBackupController.aiSettingsFactsFrom(archiveText(prompt = ""), localPrompt = "local prompt")
            .joinToString("\n")
        assertTrue(joined.contains("the archive has none; this device's custom system prompt is kept"))
    }

    @Test
    fun localPromptReadFailureIsTreatedAsExistingPromptForBlocking() {
        val conservative = AiBackupController.localPromptForConfirmation { error("read failed") }
        val joined = AiBackupController.aiSettingsFactsFrom(archiveText(), conservative).joinToString("\n")
        assertTrue(joined.contains("System prompt override: BLOCKED"))
        assertFalse(joined.contains("no custom prompt"))
    }

    @Test
    fun malformedArchiveAndUnknownArgumentsReturnReadableErrors() = runBlocking {
        val malformed = AiBackupController.aiSettingsFactsFrom("not-json", localPrompt = "")
        assertTrue(malformed.single().contains("cannot be parsed"))

        val unknownOrigin = AiBackupController.inspect("bogus", "local", "x", "merge")
        assertTrue(unknownOrigin.startsWith("Unknown origin"))
        val unknownKind = AiBackupController.inspect("local", "bogus", "x", "merge")
        assertTrue(unknownKind.startsWith("Unknown kind"))
        val unknownRestore = AiBackupController.restore("bogus", "local", "x", "merge", {})
        assertTrue(unknownRestore.startsWith("Unknown origin"))
    }
}