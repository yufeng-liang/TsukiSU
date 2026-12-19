package com.sukisu.ultra.ai

import com.sukisu.ultra.ai.api.AiModuleFlashPhase
import com.sukisu.ultra.ai.api.AiModuleFlashState
import com.sukisu.ultra.ai.host.ModuleFlashManager
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * P1-4：ModuleFlashManager 直接单测（不启动真实刷入、不碰 root/网络）。
 *
 * 覆盖：取消收尾状态流转（下载/刷入/已终态）、await 超时文案、非法输入失败路径与取消返回 false。
 */
class ModuleFlashManagerTest {

    private fun state(
        phase: AiModuleFlashPhase,
        id: String = "flash-1",
        displayName: String = "demo.zip",
    ) = AiModuleFlashState(
        id = id,
        phase = phase,
        displayName = displayName,
        moduleId = "demo",
    )

    @Test
    fun cancelDuringDownloadIsCleanAndMarksCancelled() {
        val current = state(AiModuleFlashPhase.DOWNLOADING)
        val next = ModuleFlashManager.cancelledStateAfter(current, AiModuleFlashPhase.DOWNLOADING, now = 1234L)

        assertEquals(AiModuleFlashPhase.CANCELLED, next.phase)
        assertEquals("", next.error)
        assertEquals(1234L, next.finishedAt)
        assertEquals("demo", next.moduleId)
        assertFalse(next.isRunning)
    }

    @Test
    fun cancelDuringFlashingWarnsInstallerMayHaveFinished() {
        val next = ModuleFlashManager.cancelledStateAfter(
            state(AiModuleFlashPhase.FLASHING),
            AiModuleFlashPhase.FLASHING,
            now = 99L,
        )

        assertEquals(AiModuleFlashPhase.CANCELLED, next.phase)
        assertTrue(next.error.contains("may already have finished"))
        assertTrue(next.error.contains("Check the module list"))
        assertEquals(99L, next.finishedAt)
    }

    @Test
    fun cancelNeverOverwritesAnAlreadyFinishedState() {
        for (phase in listOf(AiModuleFlashPhase.SUCCESS, AiModuleFlashPhase.FAILED, AiModuleFlashPhase.CANCELLED)) {
            val finished = state(phase).copy(error = "original")
            val next = ModuleFlashManager.cancelledStateAfter(finished, AiModuleFlashPhase.FLASHING, now = 1L)
            assertSame("终态不能被取消覆盖：$phase", finished, next)
        }
    }

    @Test
    fun awaitTimesOutWithFriendlyMessageWhenTaskIsNotFinished() = runBlocking {
        val started = System.currentTimeMillis()
        val text = ModuleFlashManager.await("missing-task", timeoutMs = 25L)
        val elapsed = System.currentTimeMillis() - started

        assertTrue(text.contains("still running in the background"))
        assertTrue(text.contains("Send to AI"))
        assertFalse("超时文案不应暴露内部 id 导致模型照抄", text.contains("missing-task"))
        assertTrue("应真的等超时，而不是立即返回（elapsed=${elapsed}ms）", elapsed >= 15L)
    }

    @Test
    fun cancelReturnsFalseWhenNoMatchingRunningState() {
        assertFalse(ModuleFlashManager.cancel("missing-task"))
    }

    @Test
    fun uninstallResidueRejectsBlankAndUnsafeModuleIds() = runBlocking {
        val blank = ModuleFlashManager.uninstallResidue("   ")
        assertTrue(blank.failed)
        assertTrue(blank.detail.contains("No module id"))

        val unsafe = ModuleFlashManager.uninstallResidue("../etc")
        assertTrue(unsafe.failed)
        assertTrue(unsafe.detail.contains("Refused unsafe module id"))
        assertFalse(unsafe.removedPendingDir)
        assertFalse(unsafe.markedInstalledForRemoval)
    }

    // ------------------------------------------------------------ 看门狗超时收尾

    @Test
    fun watchdogTimesOutFlashingIntoFailedWithPartialInstallWarning() {
        val current = state(AiModuleFlashPhase.FLASHING).copy(awaitingKey = true)
        val next = ModuleFlashManager.watchdogStateAfter(current, now = 4242L)

        assertEquals(AiModuleFlashPhase.FAILED, next.phase)
        assertTrue(next.error.contains("partially installed"))
        assertTrue(next.error.contains("check the module list"))
        assertFalse("超时收尾不该再挂着等按键提示", next.awaitingKey)
        assertEquals(4242L, next.finishedAt)
        assertEquals("demo", next.moduleId)
        assertFalse(next.isRunning)
    }

    @Test
    fun watchdogNeverOverwritesAnAlreadyFinishedState() {
        for (phase in listOf(AiModuleFlashPhase.SUCCESS, AiModuleFlashPhase.FAILED, AiModuleFlashPhase.CANCELLED)) {
            val finished = state(phase).copy(error = "original")
            val next = ModuleFlashManager.watchdogStateAfter(finished, now = 1L)
            assertSame("终态不能被看门狗覆盖：$phase", finished, next)
        }
    }

    // ------------------------------------------------------------ 终态落盘往返

    @Test
    fun persistedTerminalStateRoundTripsEveryFieldIncludingAwaitingKey() {
        val terminal = state(AiModuleFlashPhase.CANCELLED).copy(
            text = "- waiting for key",
            exitCode = 1,
            error = "cancelled",
            needsReboot = true,
            awaitingKey = true,
            startedAt = 1_000L,
            finishedAt = 2_000L,
        )
        val json = ModuleFlashManager.persistJson(terminal)
        assertNotNull("终态必须落盘", json)
        val back = ModuleFlashManager.restoreFromJson(json!!.toString())

        assertNotNull(back)
        assertEquals(terminal.id, back!!.id)
        assertEquals(AiModuleFlashPhase.CANCELLED, back.phase)
        assertEquals("- waiting for key", back.text)
        assertEquals(1, back.exitCode)
        assertEquals("cancelled", back.error)
        assertTrue(back.needsReboot)
        assertTrue("awaitingKey 必须随终态一起落盘并还原", back.awaitingKey)
        assertEquals("demo", back.moduleId)
        assertEquals(1_000L, back.startedAt)
        assertEquals(2_000L, back.finishedAt)
    }

    @Test
    fun runningStateIsNotPersisted() {
        for (running in listOf(AiModuleFlashPhase.DOWNLOADING, AiModuleFlashPhase.FLASHING)) {
            assertNull("运行中状态不落盘", ModuleFlashManager.persistJson(state(running)))
        }
    }

    @Test
    fun unknownPhaseInPersistedStateFallsBackToFailed() {
        // 与消息快照侧 resolvedPhase 同一口径：认不出的阶段宁可红着，也不能画成成功。
        val raw = """{"id":"flash-1","phase":"SOMETHING_NEW","displayName":"demo.zip"}"""
        val back = ModuleFlashManager.restoreFromJson(raw)
        assertNotNull(back)
        assertEquals(AiModuleFlashPhase.FAILED, back!!.phase)
        assertFalse(back.isRunning)
    }

    @Test
    fun corruptPersistedJsonDoesNotCrashAndReturnsNull() {
        assertNull(ModuleFlashManager.restoreFromJson("not-a-json"))
        assertNull(ModuleFlashManager.restoreFromJson(""))
    }

    @Test
    fun legacySnapshotWithoutAwaitingKeyDefaultsToFalse() {
        // 旧落盘没有 awaitingKey 字段：读取走默认值 false，兼容历史数据。
        val raw = """{"id":"flash-1","phase":"SUCCESS","displayName":"demo.zip","exitCode":0}"""
        val back = ModuleFlashManager.restoreFromJson(raw)
        assertNotNull(back)
        assertFalse(back!!.awaitingKey)
    }

    // ------------------------------------------------------------ SHA-256 读取失败 vs 不符

    @Test
    fun hashUnreadableIsNullBlankOrEmptyDigest() {
        assertEquals(ModuleFlashManager.HashCheckResult.UNREADABLE, ModuleFlashManager.classifyHash(null, "abc"))
        assertEquals(ModuleFlashManager.HashCheckResult.UNREADABLE, ModuleFlashManager.classifyHash("", "abc"))
        assertEquals(ModuleFlashManager.HashCheckResult.UNREADABLE, ModuleFlashManager.classifyHash("   ", "abc"))
    }

    @Test
    fun hashMatchesIgnoringCase() {
        assertEquals(
            ModuleFlashManager.HashCheckResult.MATCH,
            ModuleFlashManager.classifyHash("ABC123", "abc123"),
        )
    }

    @Test
    fun hashMismatchIsOnlyForActuallyReadDifferentDigest() {
        assertEquals(
            ModuleFlashManager.HashCheckResult.MISMATCH,
            ModuleFlashManager.classifyHash("deadbeef", "abc123"),
        )
    }
}