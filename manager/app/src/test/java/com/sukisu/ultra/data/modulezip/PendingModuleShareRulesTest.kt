package com.sukisu.ultra.data.modulezip

import com.sukisu.ultra.ui.util.CheckStatus
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PendingModuleShareRulesTest {

    private fun entry(
        installedBootCount: Int = 10,
        installedElapsed: Long = 50_000L,
    ) = PendingModuleShareEntry(
        id = "sample_module",
        name = "Sample",
        version = "1.0",
        versionCode = 100L,
        author = "author",
        description = "desc",
        updateJson = "",
        installedAt = 1_000L,
        installedBootCount = installedBootCount,
        installedElapsed = installedElapsed,
    )

    @Test
    fun sameBootDoesNotTriggerPrompt() {
        assertFalse(
            PendingModuleShareRules.isAfterReboot(
                entry(),
                currentBootCount = 10,
                currentElapsed = 80_000L,
            )
        )
    }

    @Test
    fun laterBootTriggersPrompt() {
        assertTrue(
            PendingModuleShareRules.isAfterReboot(
                entry(),
                currentBootCount = 11,
                currentElapsed = 5_000L,
            )
        )
    }

    @Test
    fun resetBootCounterStillCountsAsReboot() {
        assertTrue(
            PendingModuleShareRules.isAfterReboot(
                entry(),
                currentBootCount = 2,
                currentElapsed = 5_000L,
            )
        )
    }

    @Test
    fun missingBootCountFallsBackToElapsedRealtime() {
        val installed = entry(installedBootCount = -1, installedElapsed = 50_000L)
        assertFalse(
            PendingModuleShareRules.isAfterReboot(
                installed,
                currentBootCount = -1,
                currentElapsed = 80_000L,
            )
        )
        assertTrue(
            PendingModuleShareRules.isAfterReboot(
                installed,
                currentBootCount = -1,
                currentElapsed = 12_000L,
            )
        )
    }

    @Test
    fun hotInstalledModulePromptsWithoutReboot() {
        val hot = entry().copy(needsReboot = false)
        assertTrue(
            PendingModuleShareRules.isAfterReboot(
                hot,
                currentBootCount = 10,
                currentElapsed = 80_000L,
            )
        )
    }

    @Test
    fun onlyUnlistedNewModulesPrompt() {
        assertTrue(PendingModuleShareRules.shouldPrompt(CheckStatus.NEW))
        assertFalse(PendingModuleShareRules.shouldPrompt(CheckStatus.RECORDED))
        assertFalse(PendingModuleShareRules.shouldPrompt(CheckStatus.VERSION_UPDATE))
        assertFalse(PendingModuleShareRules.shouldPrompt(CheckStatus.UNKNOWN))
        assertFalse(PendingModuleShareRules.shouldPrompt(null))
    }
}
