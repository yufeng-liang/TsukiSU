package com.sukisu.ultra.ui.screen.home

import com.sukisu.ultra.ui.util.BootConfig
import com.sukisu.ultra.ui.util.LkmSelection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 主页「内嵌 LKM 有可用更新」横幅的一键更新参数组装：
 * 必须与安装页「直接安装 → 不选任何选项 → 下一步」等价，并在无法安全自动决定时给出回退原因。
 */
class LkmQuickUpdateTest {

    private fun snapshot(
        isSafeMode: Boolean = false,
        isLateLoadMode: Boolean = false,
        lkmMode: Boolean? = true,
        isLkmBundled: Boolean = true,
        isGkiDevice: Boolean = true,
        hasRoot: Boolean = true,
        currentKmi: String = "android14-6.1",
        availablePartitions: List<String> = listOf("boot", "init_boot", "vendor_boot"),
        defaultPartition: String = "init_boot",
        bootConfig: BootConfig = BootConfig(),
        spoofFallbackRelease: String = "",
        spoofFallbackVersion: String = "",
    ) = LkmQuickUpdateSnapshot(
        isSafeMode = isSafeMode,
        isLateLoadMode = isLateLoadMode,
        lkmMode = lkmMode,
        isLkmBundled = isLkmBundled,
        isGkiDevice = isGkiDevice,
        hasRoot = hasRoot,
        currentKmi = currentKmi,
        availablePartitions = availablePartitions,
        defaultPartition = defaultPartition,
        bootConfig = bootConfig,
        spoofFallbackRelease = spoofFallbackRelease,
        spoofFallbackVersion = spoofFallbackVersion,
    )

    @Test
    fun `eligible device matches install page direct install defaults`() {
        val result = buildLkmQuickUpdate(snapshot())
        assertTrue(result is LkmQuickUpdateResult.Ready)
        val flash = (result as LkmQuickUpdateResult.Ready).flashIt
        assertNull(flash.boot)
        assertEquals(LkmSelection.KmiNone, flash.lkm)
        assertFalse(flash.ota)
        assertEquals("init_boot", flash.partition)
        assertFalse(flash.allowShell)
        assertFalse(flash.enableAdb)
        assertFalse(flash.backup)
        assertEquals("", flash.blockModules)
        assertEquals("", flash.spoofRelease)
        assertEquals("", flash.spoofVersion)
        assertFalse(flash.kpmEnabled)
        assertFalse(flash.kpmUndo)
        assertNull(flash.kpmBoot)
        assertTrue(flash.oneClickLkmUpdate)
    }

    @Test
    fun `partition falls back to first available like install page`() {
        val firstAvailable = buildLkmQuickUpdate(
            snapshot(
                availablePartitions = listOf("boot", "vendor_boot"),
                defaultPartition = "init_boot",
            )
        ) as LkmQuickUpdateResult.Ready
        assertEquals("boot", firstAvailable.flashIt.partition)

        val emptyList = buildLkmQuickUpdate(
            snapshot(availablePartitions = emptyList(), defaultPartition = "init_boot")
        ) as LkmQuickUpdateResult.Ready
        assertEquals("init_boot", emptyList.flashIt.partition)
    }

    @Test
    fun `existing spoof config and allow shell are preserved`() {
        val result = buildLkmQuickUpdate(
            snapshot(
                bootConfig = BootConfig(
                    allowShell = true,
                    spoofRelease = "5.10.101-android12",
                    spoofVersion = "20230101000000",
                )
            )
        ) as LkmQuickUpdateResult.Ready
        val flash = result.flashIt
        assertTrue(flash.allowShell)
        assertEquals("5.10.101-android12", flash.spoofRelease)
        assertEquals("20230101000000", flash.spoofVersion)
    }

    @Test
    fun `partially missing spoof config is filled from current susfs values`() {
        val result = buildLkmQuickUpdate(
            snapshot(
                bootConfig = BootConfig(spoofRelease = "5.10.101-android12", spoofVersion = ""),
                spoofFallbackRelease = "unused",
                spoofFallbackVersion = "20230101000000",
            )
        ) as LkmQuickUpdateResult.Ready
        assertEquals("5.10.101-android12", result.flashIt.spoofRelease)
        assertEquals("20230101000000", result.flashIt.spoofVersion)
    }

    @Test
    fun `empty spoof config stays cleared and ignores susfs fallback`() {
        val result = buildLkmQuickUpdate(
            snapshot(
                bootConfig = BootConfig(),
                spoofFallbackRelease = "fallback-release",
                spoofFallbackVersion = "fallback-version",
            )
        ) as LkmQuickUpdateResult.Ready
        assertEquals("", result.flashIt.spoofRelease)
        assertEquals("", result.flashIt.spoofVersion)
    }

    private fun assertFallback(
        expected: LkmQuickUpdateFallback,
        snapshot: LkmQuickUpdateSnapshot,
    ) {
        val result = buildLkmQuickUpdate(snapshot)
        assertTrue(result is LkmQuickUpdateResult.Fallback)
        assertEquals(expected, (result as LkmQuickUpdateResult.Fallback).reason)
    }

    @Test
    fun `ineligible states fall back with specific reasons`() {
        assertFallback(LkmQuickUpdateFallback.SAFE_MODE, snapshot(isSafeMode = true))
        assertFallback(LkmQuickUpdateFallback.LATE_LOAD, snapshot(isLateLoadMode = true))
        assertFallback(LkmQuickUpdateFallback.NOT_BUNDLED_LKM, snapshot(lkmMode = false))
        assertFallback(LkmQuickUpdateFallback.NOT_BUNDLED_LKM, snapshot(lkmMode = null))
        assertFallback(LkmQuickUpdateFallback.NOT_BUNDLED_LKM, snapshot(isLkmBundled = false))
        assertFallback(LkmQuickUpdateFallback.NOT_GKI, snapshot(isGkiDevice = false))
        assertFallback(LkmQuickUpdateFallback.NO_ROOT, snapshot(hasRoot = false))
        assertFallback(LkmQuickUpdateFallback.UNKNOWN_KMI, snapshot(currentKmi = " "))
        assertFallback(LkmQuickUpdateFallback.UNKNOWN_PARTITION, snapshot(defaultPartition = ""))
    }

    @Test
    fun `precheck only relies on ui state`() {
        assertEquals(
            LkmQuickUpdateFallback.SAFE_MODE,
            lkmQuickUpdatePrecheck(
                isSafeMode = true,
                isLateLoadMode = true,
                lkmMode = false,
                isLkmBundled = false,
            ),
        )
        assertNull(
            lkmQuickUpdatePrecheck(
                isSafeMode = false,
                isLateLoadMode = false,
                lkmMode = true,
                isLkmBundled = true,
            ),
        )
    }
}
