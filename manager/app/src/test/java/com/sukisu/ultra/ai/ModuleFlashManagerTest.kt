package com.sukisu.ultra.ai

import com.sukisu.ultra.ai.api.AiModuleFlashPhase
import com.sukisu.ultra.ai.api.AiModuleFlashState
import com.sukisu.ultra.ai.host.ModuleFlashManager
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
}