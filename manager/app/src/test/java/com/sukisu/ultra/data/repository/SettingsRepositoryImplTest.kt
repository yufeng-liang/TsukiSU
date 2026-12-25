package com.sukisu.ultra.data.repository

import com.sukisu.ultra.ai.FakeSharedPreferences
import com.sukisu.ultra.ui.util.NavTransitionStyle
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

    private fun repositoryOn(target: FakeSharedPreferences, encrypt: (String) -> String? = encryptor) =
        SettingsRepositoryImpl(
            prefsProvider = { target },
            themeAccessPrefsProvider = { FakeSharedPreferences() },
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

    // ---- 转场风格：旧「一镜到底」独立开关并入 ONE_SHOT 枚举 ----

    @Test
    fun navTransitionStyleDefaultsToOneShotAndRemovesLegacySwitchKey() {
        val repo = repository()

        assertEquals(NavTransitionStyle.ONE_SHOT.value, repo.navTransitionStyle)
        assertEquals(
            "迁移后应把新值写回 nav_transition_style",
            NavTransitionStyle.ONE_SHOT.value,
            prefs.rawValue(NavTransitionPrefs.KEY_STYLE),
        )
        assertTrue("迁移标记必须落盘，避免每次读取都覆盖用户后选的新风格", prefs.rawContains(NavTransitionPrefs.KEY_MIGRATED))
        assertFalse("旧独立开关 key 应被删除", prefs.rawContains(NavTransitionPrefs.KEY_LEGACY_ONE_SHOT))
    }

    @Test
    fun legacyMiuiXWithOneShotOffMigratesToMiuiXWithoutOverwritingLaterChoices() {
        prefs.edit().putInt(NavTransitionPrefs.KEY_STYLE, NavTransitionStyle.MIUIX.value).apply()
        prefs.edit().putBoolean(NavTransitionPrefs.KEY_LEGACY_ONE_SHOT, false).apply()
        val repo = repository()

        assertEquals(NavTransitionStyle.MIUIX.value, repo.navTransitionStyle)
        assertFalse(prefs.rawContains(NavTransitionPrefs.KEY_LEGACY_ONE_SHOT))

        repo.navTransitionStyle = NavTransitionStyle.AOSP.value
        assertEquals("迁移只做一次，后续显式选择不得被旧开关覆盖", NavTransitionStyle.AOSP.value, repo.navTransitionStyle)
        assertEquals(NavTransitionStyle.AOSP.value, prefs.rawValue(NavTransitionPrefs.KEY_STYLE))
    }

    @Test
    fun legacyAospWithOneShotOffMigratesToAosp() {
        prefs.edit().putInt(NavTransitionPrefs.KEY_STYLE, NavTransitionStyle.AOSP.value).apply()
        prefs.edit().putBoolean(NavTransitionPrefs.KEY_LEGACY_ONE_SHOT, false).apply()
        val repo = repository()

        assertEquals(NavTransitionStyle.AOSP.value, repo.navTransitionStyle)
        assertFalse(prefs.rawContains(NavTransitionPrefs.KEY_LEGACY_ONE_SHOT))
    }

    @Test
    fun legacyMiuiXWithOneShotOnMigratesToOneShot() {
        prefs.edit().putInt(NavTransitionPrefs.KEY_STYLE, NavTransitionStyle.MIUIX.value).apply()
        prefs.edit().putBoolean(NavTransitionPrefs.KEY_LEGACY_ONE_SHOT, true).apply()
        val repo = repository()

        assertEquals(NavTransitionStyle.ONE_SHOT.value, repo.navTransitionStyle)
        assertFalse(prefs.rawContains(NavTransitionPrefs.KEY_LEGACY_ONE_SHOT))

        // 旧 AOSP + 一镜到底开同样折成 ONE_SHOT；单独验证一次，避免只覆盖 MIUIX 组合。
        val aospPrefs = FakeSharedPreferences()
        aospPrefs.edit().putInt(NavTransitionPrefs.KEY_STYLE, NavTransitionStyle.AOSP.value).apply()
        aospPrefs.edit().putBoolean(NavTransitionPrefs.KEY_LEGACY_ONE_SHOT, true).apply()
        val aospRepo = SettingsRepositoryImpl(
            prefsProvider = { aospPrefs },
            themeAccessPrefsProvider = { FakeSharedPreferences() },
            themeTokenEncryptor = encryptor,
            themeTokenDecryptor = decryptor,
        )
        assertEquals(NavTransitionStyle.ONE_SHOT.value, aospRepo.navTransitionStyle)
        assertFalse(aospPrefs.rawContains(NavTransitionPrefs.KEY_LEGACY_ONE_SHOT))
    }

    @Test
    fun invalidStoredNavTransitionStyleFallsBackToMiuiX() {
        prefs.edit().putBoolean(NavTransitionPrefs.KEY_MIGRATED, true).apply()
        prefs.edit().putInt(NavTransitionPrefs.KEY_STYLE, 99).apply()
        val repo = repository()

        assertEquals(NavTransitionStyle.MIUIX.value, repo.navTransitionStyle)
    }

    @Test
    fun legacyStoredMiuiXOrAospWithoutLegacySwitchMigratesToOneShot() {
        for (legacyStyle in listOf(NavTransitionStyle.MIUIX.value, NavTransitionStyle.AOSP.value)) {
            val target = FakeSharedPreferences()
            target.edit().putInt(NavTransitionPrefs.KEY_STYLE, legacyStyle).apply()

            val repo = repositoryOn(target)

            assertEquals(
                "旧风格 $legacyStyle 未写旧开关时按旧默认开，应迁到 ONE_SHOT",
                NavTransitionStyle.ONE_SHOT.value,
                repo.navTransitionStyle,
            )
            assertEquals(NavTransitionStyle.ONE_SHOT.value, target.rawValue(NavTransitionPrefs.KEY_STYLE))
            assertTrue(target.rawContains(NavTransitionPrefs.KEY_MIGRATED))
            assertFalse(target.rawContains(NavTransitionPrefs.KEY_LEGACY_ONE_SHOT))
        }
    }

    @Test
    fun invalidStoredStyleCombinedWithLegacySwitchNormalizesCorrectly() {
        val off = FakeSharedPreferences()
        off.edit()
            .putInt(NavTransitionPrefs.KEY_STYLE, 99)
            .putBoolean(NavTransitionPrefs.KEY_LEGACY_ONE_SHOT, false)
            .apply()
        assertEquals(NavTransitionStyle.MIUIX.value, repositoryOn(off).navTransitionStyle)

        val on = FakeSharedPreferences()
        on.edit()
            .putInt(NavTransitionPrefs.KEY_STYLE, 99)
            .putBoolean(NavTransitionPrefs.KEY_LEGACY_ONE_SHOT, true)
            .apply()
        assertEquals(NavTransitionStyle.ONE_SHOT.value, repositoryOn(on).navTransitionStyle)
    }

    @Test
    fun migratedMissingStyleDefaultsToOneShotAndPreservesValidStoredStyles() {
        val missing = FakeSharedPreferences()
        missing.edit().putBoolean(NavTransitionPrefs.KEY_MIGRATED, true).apply()
        assertEquals(NavTransitionStyle.ONE_SHOT.value, repositoryOn(missing).navTransitionStyle)

        for (stored in listOf(NavTransitionStyle.MIUIX.value, NavTransitionStyle.AOSP.value)) {
            val target = FakeSharedPreferences()
            target.edit()
                .putBoolean(NavTransitionPrefs.KEY_MIGRATED, true)
                .putInt(NavTransitionPrefs.KEY_STYLE, stored)
                .apply()
            assertEquals(stored, repositoryOn(target).navTransitionStyle)
        }
    }

    @Test
    fun secondRepositoryReadDoesNotReviveLegacyKeyOrOverwriteNewChoice() {
        prefs.edit()
            .putInt(NavTransitionPrefs.KEY_STYLE, NavTransitionStyle.MIUIX.value)
            .putBoolean(NavTransitionPrefs.KEY_LEGACY_ONE_SHOT, true)
            .apply()

        assertEquals(NavTransitionStyle.ONE_SHOT.value, repository().navTransitionStyle)
        assertFalse(prefs.rawContains(NavTransitionPrefs.KEY_LEGACY_ONE_SHOT))

        // 新建一个仓库实例模拟重启/另一处调用：第二次读取不得重跑迁移或复活旧 key。
        val second = repositoryOn(prefs)
        assertEquals(NavTransitionStyle.ONE_SHOT.value, second.navTransitionStyle)
        assertFalse(prefs.rawContains(NavTransitionPrefs.KEY_LEGACY_ONE_SHOT))

        second.navTransitionStyle = NavTransitionStyle.MIUIX.value
        val third = repositoryOn(prefs)
        assertEquals(NavTransitionStyle.MIUIX.value, third.navTransitionStyle)
        assertFalse(prefs.rawContains(NavTransitionPrefs.KEY_LEGACY_ONE_SHOT))
    }

    @Test
    fun migrationCommitsSynchronouslyAndSetterNormalizesOutOfRange() {
        prefs.edit()
            .putInt(NavTransitionPrefs.KEY_STYLE, NavTransitionStyle.MIUIX.value)
            .putBoolean(NavTransitionPrefs.KEY_LEGACY_ONE_SHOT, false)
            .apply()
        val repo = repositoryOn(prefs)

        assertEquals(NavTransitionStyle.MIUIX.value, repo.navTransitionStyle)
        assertEquals("一次性迁移必须走 commit() 落盘，避免进程被杀后重跑", 1, prefs.commits())
        assertEquals(NavTransitionStyle.MIUIX.value, repo.navTransitionStyle)
        assertEquals("迁移标记已存在时重复读取不得再次 commit", 1, prefs.commits())

        repo.navTransitionStyle = 99
        assertEquals(NavTransitionStyle.MIUIX.value, repo.navTransitionStyle)
        assertEquals(NavTransitionStyle.MIUIX.value, prefs.rawValue(NavTransitionPrefs.KEY_STYLE))
    }
}