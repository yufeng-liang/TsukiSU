package com.sukisu.ultra.ui.screen.susfs.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SuSFSBackupManagerTest {

    @Test
    fun filterRestorableConfigurations_keepsWhitelistedKeys() {
        val input = mapOf(
            SuSFSConfig.KEY_UNAME_VALUE to "default",
            SuSFSConfig.KEY_ENABLE_LOG to true,
            SuSFSConfig.KEY_SUS_PATHS to setOf("/data/app/test"),
        )
        val accepted = SuSFSBackupManager.filterRestorableConfigurations(input)
        assertEquals(input, accepted)
    }

    @Test
    fun filterRestorableConfigurations_dropsUnknownAndInjectionKeys() {
        val input = mapOf(
            SuSFSConfig.KEY_UNAME_VALUE to "default",
            "evil_key; rm -rf /" to "x",
            "unknown_external_key" to "y",
        )
        val accepted = SuSFSBackupManager.filterRestorableConfigurations(input)
        assertEquals(1, accepted.size)
        assertTrue(accepted.containsKey(SuSFSConfig.KEY_UNAME_VALUE))
    }

    @Test
    fun filterRestorableConfigurations_emptyInputYieldsEmptyMap() {
        assertTrue(SuSFSBackupManager.filterRestorableConfigurations(emptyMap()).isEmpty())
    }
}
