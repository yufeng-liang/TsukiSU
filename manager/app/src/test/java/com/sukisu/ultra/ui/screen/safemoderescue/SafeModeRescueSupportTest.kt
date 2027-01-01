package com.sukisu.ultra.ui.screen.safemoderescue

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 安全模式环境检测的纯逻辑判定：任何一项不满足都视为整页「暂不支持」。 */
class SafeModeRescueSupportTest {

    @Test
    fun allSupportedRequiresRuntimeKernelAndKsud() {
        assertTrue(
            SafeModeRescueSupport(
                safeModeActive = false,
                lateLoadMode = false,
                kernel = true,
                ksud = true,
            ).allSupported,
        )
        assertFalse(
            SafeModeRescueSupport(
                safeModeActive = false,
                lateLoadMode = false,
                kernel = false,
                ksud = true,
            ).allSupported,
        )
        assertFalse(
            SafeModeRescueSupport(
                safeModeActive = false,
                lateLoadMode = false,
                kernel = true,
                ksud = false,
            ).allSupported,
        )
    }

    @Test
    fun lateLoadModeMakesRuntimeUnsupported() {
        val lateLoad = SafeModeRescueSupport(
            safeModeActive = false,
            lateLoadMode = true,
            kernel = true,
            ksud = true,
        )
        assertFalse(lateLoad.runtimeOk)
        assertFalse(lateLoad.allSupported)
    }

    @Test
    fun alreadyInSafeModeDoesNotAffectSupport() {
        val inSafeMode = SafeModeRescueSupport(
            safeModeActive = true,
            lateLoadMode = false,
            kernel = true,
            ksud = true,
        )
        assertTrue(inSafeMode.runtimeOk)
        assertTrue(inSafeMode.allSupported)
    }
}
