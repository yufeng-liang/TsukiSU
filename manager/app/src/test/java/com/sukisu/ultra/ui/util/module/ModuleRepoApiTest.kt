package com.sukisu.ultra.ui.util.module

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ModuleRepoApiTest {

    @Test
    fun semverComparesNumericSegments() {
        assertTrue(compareSemver("1.2.3", "1.2.0") > 0)
        assertTrue(compareSemver("1.10.0", "1.9.0") > 0)
        assertTrue(compareSemver("2.0", "1.9.9") > 0)
        assertEquals(0, compareSemver("1.2.3", "1.2.3"))
        assertTrue(compareSemver("1.0.0", "1.0.1") < 0)
    }

    @Test
    fun semverIgnoresNonNumericSuffixAndPadding() {
        assertEquals(0, compareSemver("1.2.3", "1.2.3-beta"))
        assertTrue(compareSemver("1.2.3", "1.2") > 0)
    }

    @Test
    fun sanitizeStripsIllegalChars() {
        assertEquals("1_2_3", sanitizeVersionString("1/2?3"))
    }
}
