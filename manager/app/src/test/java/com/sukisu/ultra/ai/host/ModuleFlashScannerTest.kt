package com.sukisu.ultra.ai.host

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 静态扫描的跨文件引用检查（file:// 与 content:// 两条路径共用同一套逻辑）。
 *
 * customize.sh 引用的、没进扫描集合的脚本/内核模块要补一条告警；已经在扫描集合里的、
 * 以及包外依赖的系统路径则不报。
 */
class ModuleFlashScannerTest {

    @Test
    fun referencedUnscannedScriptIsReported() {
        val names = setOf("customize.sh", "bin/daemon.ko")
        val findings = ModuleFlashScanner.referencedFindings(
            mapOf("customize.sh" to "sh ./bin/daemon.ko"),
            names,
        )

        assertEquals(1, findings.size)
        assertEquals("referenced-script", findings[0].label)
        assertEquals("customize.sh", findings[0].file)
        assertTrue(findings[0].snippet.contains("bin/daemon.ko"))
    }

    @Test
    fun referencedScannedScriptIsNotReported() {
        val names = setOf("customize.sh", "common.sh")
        val findings = ModuleFlashScanner.referencedFindings(
            mapOf("customize.sh" to ". ./common.sh"),
            names,
        )
        assertTrue("已在扫描集合里的被引用脚本不再重复告警", findings.isEmpty())
    }

    @Test
    fun referenceOutsidePackageIsNotReported() {
        val names = setOf("customize.sh")
        val findings = ModuleFlashScanner.referencedFindings(
            mapOf("customize.sh" to "sh /system/bin/other.ko"),
            names,
        )
        assertTrue("包外依赖无法核对，不报跨文件引用", findings.isEmpty())
    }
}
