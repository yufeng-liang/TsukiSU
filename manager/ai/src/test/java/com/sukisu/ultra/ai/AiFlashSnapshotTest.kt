package com.sukisu.ultra.ai

import com.sukisu.ultra.ai.api.AiModuleFlashPhase
import com.sukisu.ultra.ai.api.AiModuleFlashState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 刷入快照的往返测试。
 *
 * 快照是「进程被回收后还能把卡片画回来」的唯一依据，这里盯的是三条会直接坑到用户的路径：
 * 正常终态要一字不差地还原、未知阶段不能伪装成绿色已完成、运行中落盘不能变成永远转圈。
 */
class AiFlashSnapshotTest {

    private fun state(phase: AiModuleFlashPhase) = AiModuleFlashState(
        id = "flash-1",
        phase = phase,
        displayName = "demo.zip",
        progress = 100,
        text = "- done",
        exitCode = 0,
        error = "",
        needsReboot = true,
        moduleId = "demo",
        startedAt = 1_000L,
        finishedAt = 2_000L,
    )

    @Test
    fun successRoundTripKeepsEveryField() {
        val snapshot = state(AiModuleFlashPhase.SUCCESS).toFlashSnapshot()
        val back = snapshot.toFlashState()
        assertEquals(AiModuleFlashPhase.SUCCESS, back.phase)
        assertEquals("demo.zip", back.displayName)
        assertEquals("- done", back.text)
        assertEquals("demo", back.moduleId)
        assertEquals(1_000L, back.startedAt)
        assertEquals(2_000L, back.finishedAt)
        assertTrue(back.needsReboot)
        // 快照只存终态：进度按已完成画，按键等待标记不再成立。
        assertEquals(100, back.progress)
        assertFalse(back.awaitingKey)
    }

    @Test
    fun failedRoundTripKeepsError() {
        val failed = state(AiModuleFlashPhase.FAILED).copy(exitCode = 1, error = "boom", needsReboot = false)
        val back = failed.toFlashSnapshot().toFlashState()
        assertEquals(AiModuleFlashPhase.FAILED, back.phase)
        assertEquals(1, back.exitCode)
        assertEquals("boom", back.error)
        assertFalse(back.needsReboot)
    }

    @Test
    fun unknownPhaseFallsBackToFailed() {
        // 更早/更新版本写的阶段名认不出来时，宁可红着让用户点「发送给AI」，也不能画成绿色成功。
        val back = state(AiModuleFlashPhase.SUCCESS).toFlashSnapshot().copy(phase = "SOMETHING_NEW").toFlashState()
        assertEquals(AiModuleFlashPhase.FAILED, back.phase)
    }

    @Test
    fun runningPhasesAreClampedToCancelled() {
        // 运行中的阶段本不该落盘；真落了盘也必须在界面上有个了结，不能永远转圈。
        for (running in listOf(AiModuleFlashPhase.DOWNLOADING, AiModuleFlashPhase.FLASHING)) {
            val back = state(running).toFlashSnapshot().toFlashState()
            assertEquals(AiModuleFlashPhase.CANCELLED, back.phase)
            assertFalse(back.isRunning)
        }
    }

    @Test
    fun cleanedFlagRoundTrips() {
        val snapshot = state(AiModuleFlashPhase.FAILED).toFlashSnapshot(cleaned = true)
        assertTrue(snapshot.cleaned)
        assertFalse(state(AiModuleFlashPhase.FAILED).toFlashSnapshot().cleaned)
    }
}
