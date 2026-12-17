package com.sukisu.ultra

import org.junit.Assert.assertEquals
import org.junit.Test

/** Natives.Profile 默认 groups/capabilities 必须可变，供 JNI List.add 回填。 */
class NativesProfileDefaultsTest {

    @Test
    fun defaultGroupsAndCapabilitiesAcceptJniListAdd() {
        val profile = Natives.Profile()
        @Suppress("UNCHECKED_CAST")
        val groups = profile.groups as MutableList<Int>
        @Suppress("UNCHECKED_CAST")
        val capabilities = profile.capabilities as MutableList<Int>

        groups.add(1000)
        capabilities.add(21)

        assertEquals(listOf(1000), profile.groups)
        assertEquals(listOf(21), profile.capabilities)
    }
}