package com.sukisu.ultra.ai

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * P1-2 回归：Keystore 不可用时 AI 设置的降级口径。
 *
 * JVM 单测没有 AndroidKeyStore，AiSecureStore 必然抛 SecureStoreUnavailableException，
 * 正好用来验证「含凭据的专家选项失败关闭、非敏感选项兼容降级」的真实分支。
 */
class AiSettingsSecurityTest {

    private lateinit var host: FakeAiHost
    private val prefs by lazy { host.context.prefs(AiSettings.PREFS_NAME) }
    private val secret by lazy { host.context.prefs("ai_secrets") }

    @Before
    fun setUp() {
        host = installFakeAiHost()
    }

    @After
    fun tearDown() {
        AiAssistant.resetForTest()
    }

    @Test
    fun sensitiveAdvancedOptionsAreNotWrittenAsPlaintextWhenKeystoreUnavailable() {
        val json = """{"headers":{"Authorization":"Bearer top-secret","X-Trace":"1"},"timeoutMs":5000}"""
        AiSettings.save(
            AiConfig(
                endpoint = "https://api.example.com",
                apiKey = "sk-secret",
                model = "model",
                advancedOptionsJson = json,
            ),
        )

        assertTrue("Keystore 不可用应标记，界面据此提示", AiSettings.secureStoreUnavailable)
        assertFalse("凭据类请求头不得降级写进普通 prefs", prefs.rawContains("advanced_options"))
        assertFalse("API key 也不得明文落盘", prefs.rawContains("api_key"))
        assertFalse("加密 prefs 不应在 Keystore 不可用时写入任何值", secret.rawContains("advanced_options"))
    }

    @Test
    fun staleSensitivePlaintextIsRemovedOnFailedSave() {
        prefs.applyPending(
            mapOf("advanced_options" to """{"headers":{"Authorization":"Bearer old"}}"""),
            removed = emptySet(),
            clear = false,
        )
        AiSettings.save(
            AiConfig(
                endpoint = "https://api.example.com",
                advancedOptionsJson = """{"headers":{"Authorization":"Bearer new"}}""",
            ),
        )

        assertTrue(AiSettings.secureStoreUnavailable)
        assertFalse("保存失败也不能把遗留的敏感明文继续留在盘上", prefs.rawContains("advanced_options"))
    }

    @Test
    fun nonSensitiveAdvancedOptionsStillFallBackToPlainPrefs() {
        val json = """{"timeoutMs":5000,"proxy":"http://127.0.0.1:7890","extraCaPem":""}"""
        AiSettings.save(
            AiConfig(
                endpoint = "https://api.example.com",
                advancedOptionsJson = json,
            ),
        )

        assertTrue("API key 没存上仍要提示安全存储不可用", AiSettings.secureStoreUnavailable)
        assertEquals(
            "不含凭据的高级选项应保留兼容，不因 Keystore 不可用整体丢失",
            json,
            prefs.rawString("advanced_options"),
        )
    }

    @Test
    fun credentialDetectionMatchesHeaderAndNestedSecretFields() {
        assertFalse(AiAdvancedOptions.containsSensitiveData(""))
        assertFalse(AiAdvancedOptions.containsSensitiveData("""{"timeoutMs":1000}"""))
        assertTrue(
            "任意名字的自定义请求头只要值非空就按凭据算",
            AiAdvancedOptions.containsSensitiveData("""{"headers":{"X-Custom":"abc"}}"""),
        )
        assertTrue(
            AiAdvancedOptions.containsSensitiveData("""{"headers":{"Authorization":"Bearer x"}}"""),
        )
        assertTrue(
            "名字像凭据的嵌套字段即使空值也保守判敏感",
            AiAdvancedOptions.containsSensitiveData("""{"extraBody":{"apiKey":""}}"""),
        )
        assertTrue(
            "解析不了的 JSON 无法证明安全，按敏感处理",
            AiAdvancedOptions.containsSensitiveData("not-json"),
        )
        assertFalse(
            "空 header 值不构成凭据",
            AiAdvancedOptions.containsSensitiveData("""{"headers":{"X-Trace":""}}"""),
        )
        assertEquals(listOf("Authorization", "X-Trace"), AiAdvancedOptions.headerNames(
            """{"headers":{"Authorization":"x","X-Trace":"1"}}""",
        ))
    }

    @Test
    fun undecryptableSecretIsMarkedBeforeLoadingFallsBack() {
        // 一段解不开的密文（换机恢复后 Keystore 密钥缺失）：不能当成「没配置」静默清空。
        secret.applyPending(
            mapOf("api_key" to "enc1:broken-ciphertext", "providers_json" to "enc1:broken-provider"),
            emptySet(),
            clear = true,
        )
        val config = AiSettings.load()
        assertTrue("解不开的密文要标记不可解密", AiSettings.isUndecryptable())
        assertTrue("provider 列表读不出来时回落空表", config.providers.isEmpty())
    }

    @Test
    fun saveStashesUndecryptableCiphertextBeforeOverwrite() {
        secret.applyPending(
            mapOf("api_key" to "enc1:broken-ciphertext", "providers_json" to "enc1:broken-provider"),
            emptySet(),
            clear = true,
        )
        AiSettings.load()
        assertTrue(AiSettings.isUndecryptable())

        AiSettings.save(AiConfig(endpoint = "https://api.example.com", model = "m"))

        assertTrue("覆盖保存前要把旧 Key 密文抄进 stash 留证", secret.rawContains("api_key_unreadable"))
        assertTrue("覆盖保存前要把旧 provider 密文抄进 stash 留证", secret.rawContains("providers_unreadable"))
    }

    @Test
    fun absentSecretDoesNotLookUndecryptable() {
        secret.applyPending(emptyMap(), emptySet(), clear = true)
        AiSettings.load()
        assertFalse("键不存在是正常未配置，不算不可解密", AiSettings.isUndecryptable())
    }
}