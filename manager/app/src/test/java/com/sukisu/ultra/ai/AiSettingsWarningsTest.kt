package com.sukisu.ultra.ai

import com.sukisu.ultra.R
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 设置页顶部警告条目的纯 JVM 回归：四标记矩阵、固定渲染顺序、文案资源映射。
 *
 * 真实读取路径用内存 fake prefs 预置 `enc1:` 密文驱动：JVM 没有 AndroidKeyStore，
 * 解密抛错被 [AiSecureStore] 捕获返回 null，调用方按「有密文但解不开」置位，与换机后
 * Keystore 密钥缺失的线上分支一致。不联网、不依赖 Robolectric。
 */
class AiSettingsWarningsTest {

    @After
    fun tearDown() {
        AiAssistant.resetForTest()
    }

    // ------------------------------------------------------------ 纯函数矩阵

    @Test
    fun allFlagsFalseProduceEmptyWarningList() {
        assertTrue(aiSettingsWarnings(false, false, false, false).isEmpty())
    }

    @Test
    fun eachSingleFlagProducesOnlyItsMatchingEntry() {
        assertEquals(
            listOf(AiSettingsWarning.SecureStoreUnavailable),
            aiSettingsWarnings(true, false, false, false),
        )
        assertEquals(
            listOf(AiSettingsWarning.MainConfigUndecryptable),
            aiSettingsWarnings(false, true, false, false),
        )
        assertEquals(
            listOf(AiSettingsWarning.SearchConfigUndecryptable),
            aiSettingsWarnings(false, false, true, false),
        )
        assertEquals(
            listOf(AiSettingsWarning.McpConfigUndecryptable),
            aiSettingsWarnings(false, false, false, true),
        )
    }

    @Test
    fun combinedFlagsFollowFixedDeclaredOrder() {
        assertEquals(
            listOf(
                AiSettingsWarning.SecureStoreUnavailable,
                AiSettingsWarning.MainConfigUndecryptable,
                AiSettingsWarning.SearchConfigUndecryptable,
                AiSettingsWarning.McpConfigUndecryptable,
            ),
            aiSettingsWarnings(true, true, true, true),
        )
        assertEquals(
            listOf(AiSettingsWarning.MainConfigUndecryptable, AiSettingsWarning.McpConfigUndecryptable),
            aiSettingsWarnings(false, true, false, true),
        )
        assertEquals(
            listOf(AiSettingsWarning.SecureStoreUnavailable, AiSettingsWarning.SearchConfigUndecryptable),
            aiSettingsWarnings(true, false, true, false),
        )
    }

    // ------------------------------------------------------------ 文案资源映射

    @Test
    fun messageResMapsEachWarningToADistinctStringResource() {
        val mapping = mapOf(
            AiSettingsWarning.SecureStoreUnavailable to R.string.ai_secure_store_unavailable,
            AiSettingsWarning.MainConfigUndecryptable to R.string.ai_settings_undecryptable_main,
            AiSettingsWarning.SearchConfigUndecryptable to R.string.ai_settings_undecryptable_search,
            AiSettingsWarning.McpConfigUndecryptable to R.string.ai_settings_undecryptable_mcp,
        )

        mapping.forEach { (warning, resId) ->
            assertEquals(resId, warning.messageRes())
        }
        assertEquals("四条警告必须映射到互不相同的文案资源", 4, mapping.values.toSet().size)
    }

    // ------------------------------------------------------------ 真实读取路径

    @Test
    fun absentSecretsAreNotUndecryptable() {
        installFakeAiHost()

        AiSettings.load()
        AiSearchSettings.load()
        AiMcpSettings.list()

        assertFalse(AiSettings.isUndecryptable())
        assertFalse(AiSearchSettings.isUndecryptable())
        assertFalse(AiMcpSettings.isUndecryptable())
    }

    @Test
    fun seededBrokenCiphertextFlagsAllThreeUndecryptableDomains() {
        val host = installFakeAiHost()
        host.context.prefs("ai_secrets").applyPending(
            mapOf(
                "api_key" to "enc1:broken-main",
                "providers_json" to "enc1:broken-providers",
            ),
            emptySet(),
            clear = true,
        )
        host.context.prefs("ai_search").applyPending(
            mapOf("config" to "enc1:broken-search"),
            emptySet(),
            clear = true,
        )
        host.context.prefs("ai_mcp").applyPending(
            mapOf("servers" to "enc1:broken-mcp"),
            emptySet(),
            clear = true,
        )

        AiSettings.load()
        AiSearchSettings.load()
        AiMcpSettings.list()

        assertTrue("主设置密文解不开要置位", AiSettings.isUndecryptable())
        assertTrue("搜索配置密文解不开要置位", AiSearchSettings.isUndecryptable())
        assertTrue("MCP 配置密文解不开要置位", AiMcpSettings.isUndecryptable())

        val warnings = currentAiSettingsWarnings()
        assertTrue(warnings.contains(AiSettingsWarning.MainConfigUndecryptable))
        assertTrue(warnings.contains(AiSettingsWarning.SearchConfigUndecryptable))
        assertTrue(warnings.contains(AiSettingsWarning.McpConfigUndecryptable))
    }
}
