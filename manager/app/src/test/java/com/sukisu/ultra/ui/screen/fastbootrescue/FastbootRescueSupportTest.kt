package com.sukisu.ultra.ui.screen.fastbootrescue

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FastbootRescueSupportTest {
    @Test
    fun dynamicPartitionsMatchesKsudTruthyValues() {
        listOf("1", "y", "Y", "yes", "YES", "on", "ON", "true", "True", " 1 ").forEach {
            assertTrue("expected $it to be enabled", isDynamicPartitionsEnabled(it))
        }
    }

    @Test
    fun dynamicPartitionsRejectsOtherValues() {
        listOf("", "0", "false", "off", "no", "disabled", "2").forEach {
            assertFalse("expected $it to be disabled", isDynamicPartitionsEnabled(it))
        }
    }
}
