package com.sukisu.ultra.data.repository

import com.sukisu.ultra.ai.FakeSharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * theme_store_token 旧明文迁移/清理回归：清理必须真正 apply() 到 prefs，
 * 登出或加密失败后不能从 prefs 回退复活旧 token。
 */
class SettingsRepositoryImplTest {

    private val prefs = FakeSharedPreferences()
    private val themePrefs = FakeSharedPreferences()

    private val encryptor: (String) -> String? = { "v1:" + it.reversed() }
    private val decryptor: (String) -> String? = { raw ->
        if (raw.startsWith("v1:")) raw.removePrefix("v1:").reversed() else null
    }

    private fun repository(encrypt: (String) -> String? = encryptor) = SettingsRepositoryImpl(
        prefsProvider = { prefs },
        themeAccessPrefsProvider = { themePrefs },
        themeTokenEncryptor = encrypt,
        themeTokenDecryptor = decryptor,
    )

    private fun putLegacyPlaintext(token: String) {
        prefs.edit().putString("theme_store_token", token).apply()
    }

    @Test
    fun migrationRemovesLegacyPlaintextAndStoresEncryptedEnvelope() {
        putLegacyPlaintext("legacy-token")
        val repo = repository()

        assertEquals("legacy-token", repo.themeStoreToken)

        assertEquals("v1:" + "legacy-token".reversed(), themePrefs.rawString("theme_store_token"))
        assertFalse("迁移后旧明文 prefs 键必须被真正删除", prefs.rawContains("theme_store_token"))
        assertEquals("后续读取走密文解密", "legacy-token", repo.themeStoreToken)
    }

    @Test
    fun logoutRemovesBothEncryptedAndLegacyPlaintextCopies() {
        putLegacyPlaintext("old-token")
        themePrefs.edit().putString("theme_store_token", "v1:" + "new-token".reversed()).apply()
        val repo = repository()

        repo.themeStoreToken = ""

        assertFalse(themePrefs.rawContains("theme_store_token"))
        assertFalse("登出也必须删除旧明文，避免下次回退复活", prefs.rawContains("theme_store_token"))
        assertEquals("", repo.themeStoreToken)
    }

    @Test
    fun failedEncryptionClearsTokenAndLegacyPlaintext() {
        putLegacyPlaintext("old-token")
        themePrefs.edit().putString("theme_store_token", "v1:" + "old-token".reversed()).apply()
        val repo = repository(encrypt = { null })

        repo.themeStoreToken = "new-token"

        assertFalse(themePrefs.rawContains("theme_store_token"))
        assertFalse("加密失败失败关闭时旧明文也不能留下", prefs.rawContains("theme_store_token"))
        assertEquals("", repo.themeStoreToken)
    }

    @Test
    fun failedMigrationKeepsPlaintextForRetry() {
        putLegacyPlaintext("legacy-token")
        val repo = repository(encrypt = { null })

        assertEquals("legacy-token", repo.themeStoreToken)
        assertTrue("Keystore 不可用时保留旧明文，等下次恢复再迁", prefs.rawContains("theme_store_token"))
        assertFalse(themePrefs.rawContains("theme_store_token"))
    }
}