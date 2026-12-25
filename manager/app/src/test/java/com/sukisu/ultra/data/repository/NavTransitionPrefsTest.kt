package com.sukisu.ultra.data.repository

import com.sukisu.ultra.ui.util.NavTransitionStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 旧「一镜到底」布尔开关 → 三选一 [NavTransitionStyle] 的纯函数迁移矩阵。
 *
 * 这里直接锁定 resolve 的边界组合；仓库读写、落盘与备份恢复的集成路径由
 * [SettingsRepositoryImplTest] 与 AppSettingsBackupSourceTest 覆盖。
 */
class NavTransitionPrefsTest {

    private val miuix = NavTransitionStyle.MIUIX.value
    private val aosp = NavTransitionStyle.AOSP.value
    private val oneShot = NavTransitionStyle.ONE_SHOT.value

    @Test
    fun freshInstallWithoutAnyKeyDefaultsToOneShot() {
        assertEquals(oneShot, NavTransitionPrefs.resolve(null, null, alreadyMigrated = false))
    }

    @Test
    fun oldLegacySwitchOffKeepsBaseStyleOrOldAospDefault() {
        assertEquals(aosp, NavTransitionPrefs.resolve(null, false, alreadyMigrated = false))
        assertEquals(miuix, NavTransitionPrefs.resolve(miuix, false, alreadyMigrated = false))
        assertEquals(aosp, NavTransitionPrefs.resolve(aosp, false, alreadyMigrated = false))
    }

    @Test
    fun missingLegacySwitchUsesOldDefaultOnAndBecomesOneShot() {
        assertEquals(oneShot, NavTransitionPrefs.resolve(miuix, null, alreadyMigrated = false))
        assertEquals(oneShot, NavTransitionPrefs.resolve(aosp, null, alreadyMigrated = false))
        assertEquals(oneShot, NavTransitionPrefs.resolve(99, null, alreadyMigrated = false))
    }

    @Test
    fun explicitLegacySwitchOnBecomesOneShot() {
        assertEquals(oneShot, NavTransitionPrefs.resolve(miuix, true, alreadyMigrated = false))
        assertEquals(oneShot, NavTransitionPrefs.resolve(aosp, true, alreadyMigrated = false))
        assertEquals(oneShot, NavTransitionPrefs.resolve(99, true, alreadyMigrated = false))
    }

    @Test
    fun invalidLegacyStyleFallsBackToMiuiXOrOneShot() {
        assertEquals(miuix, NavTransitionPrefs.resolve(99, false, alreadyMigrated = false))
        assertEquals(oneShot, NavTransitionPrefs.resolve(99, true, alreadyMigrated = false))
        assertEquals(oneShot, NavTransitionPrefs.resolve(-1, null, alreadyMigrated = false))
    }

    @Test
    fun alreadyWrittenOneShotIsPreservedBeforeMarkerLands() {
        assertEquals(oneShot, NavTransitionPrefs.resolve(oneShot, null, alreadyMigrated = false))
        assertEquals(oneShot, NavTransitionPrefs.resolve(oneShot, false, alreadyMigrated = false))
    }

    @Test
    fun migratedMarkerTrustsStoredStyleAndDefaultsMissingStyleToOneShot() {
        assertEquals(oneShot, NavTransitionPrefs.resolve(null, null, alreadyMigrated = true))
        assertEquals(miuix, NavTransitionPrefs.resolve(miuix, null, alreadyMigrated = true))
        assertEquals(aosp, NavTransitionPrefs.resolve(aosp, null, alreadyMigrated = true))
        assertEquals(miuix, NavTransitionPrefs.resolve(99, null, alreadyMigrated = true))
    }

    @Test
    fun onlyLegacySnapshotsWithoutMarkerAreDetected() {
        assertTrue(
            NavTransitionPrefs.isLegacyBackupSnapshot(
                mapOf(NavTransitionPrefs.PREFS_NAME to mapOf(NavTransitionPrefs.KEY_STYLE to miuix)),
            ),
        )
        assertTrue(
            NavTransitionPrefs.isLegacyBackupSnapshot(
                mapOf(NavTransitionPrefs.PREFS_NAME to mapOf(NavTransitionPrefs.KEY_LEGACY_ONE_SHOT to false)),
            ),
        )
        assertFalse(
            NavTransitionPrefs.isLegacyBackupSnapshot(
                mapOf(
                    NavTransitionPrefs.PREFS_NAME to mapOf(
                        NavTransitionPrefs.KEY_STYLE to miuix,
                        NavTransitionPrefs.KEY_MIGRATED to true,
                    ),
                ),
            ),
        )
        assertTrue(
            "marker 为 false 不能算已完成迁移",
            NavTransitionPrefs.isLegacyBackupSnapshot(
                mapOf(
                    NavTransitionPrefs.PREFS_NAME to mapOf(
                        NavTransitionPrefs.KEY_STYLE to miuix,
                        NavTransitionPrefs.KEY_MIGRATED to false,
                    ),
                ),
            ),
        )
        assertFalse(
            NavTransitionPrefs.isLegacyBackupSnapshot(
                mapOf(NavTransitionPrefs.PREFS_NAME to mapOf("language" to "zh-CN")),
            ),
        )
        assertFalse(NavTransitionPrefs.isLegacyBackupSnapshot(emptyMap()))
    }
}