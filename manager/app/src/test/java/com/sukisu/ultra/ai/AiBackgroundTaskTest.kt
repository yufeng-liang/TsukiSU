package com.sukisu.ultra.ai

import com.sukisu.ultra.ai.api.AiModuleFlashPhase
import com.sukisu.ultra.ai.api.AiModuleFlashState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 后台任务模型映射与历史聚合测试。
 *
 * 覆盖：阶段 → 通用状态映射、可取消条件与不可取消说明、按 id 去重合并、当前任务置顶、
 * 标题回退、终态进度归一。
 */
class AiBackgroundTaskTest {

    private fun state(
        id: String,
        phase: AiModuleFlashPhase,
        displayName: String = "",
        progress: Int = 0,
        text: String = "",
        error: String = "",
        moduleId: String = "",
        startedAt: Long = 1_000L,
        finishedAt: Long = 0L,
    ) = AiModuleFlashState(
        id = id,
        phase = phase,
        displayName = displayName,
        progress = progress,
        text = text,
        error = error,
        moduleId = moduleId,
        startedAt = startedAt,
        finishedAt = finishedAt,
    )

    @Test
    fun `topbar entry shows only while a background task is running`() {
        assertFalse(hasRunningBackgroundTask(null))
        assertTrue(hasRunningBackgroundTask(state("d", AiModuleFlashPhase.DOWNLOADING)))
        assertTrue(hasRunningBackgroundTask(state("f", AiModuleFlashPhase.FLASHING)))
        assertFalse(hasRunningBackgroundTask(state("s", AiModuleFlashPhase.SUCCESS, finishedAt = 2_000L)))
        assertFalse(hasRunningBackgroundTask(state("x", AiModuleFlashPhase.FAILED, error = "boom")))
        assertFalse(hasRunningBackgroundTask(state("c", AiModuleFlashPhase.CANCELLED)))
    }

    @Test
    fun `running phases map to RUNNING and terminals map to their status`() {
        assertEquals(
            AiBackgroundTaskStatus.RUNNING,
            state("d", AiModuleFlashPhase.DOWNLOADING, progress = 40).toBackgroundTask()!!.status,
        )
        assertEquals(
            AiBackgroundTaskStatus.RUNNING,
            state("f", AiModuleFlashPhase.FLASHING).toBackgroundTask()!!.status,
        )
        assertEquals(
            AiBackgroundTaskStatus.SUCCEEDED,
            state("s", AiModuleFlashPhase.SUCCESS, finishedAt = 2_000L).toBackgroundTask()!!.status,
        )
        assertEquals(
            AiBackgroundTaskStatus.FAILED,
            state("x", AiModuleFlashPhase.FAILED, error = "boom").toBackgroundTask()!!.status,
        )
        assertEquals(
            AiBackgroundTaskStatus.CANCELLED,
            state("c", AiModuleFlashPhase.CANCELLED).toBackgroundTask()!!.status,
        )
    }

    @Test
    fun `only downloading phase is cancellable`() {
        val downloading = state("d", AiModuleFlashPhase.DOWNLOADING, progress = 30).toBackgroundTask()!!
        assertTrue(downloading.canCancel)
        assertTrue(downloading.cancelHint.isBlank())

        val flashing = state("f", AiModuleFlashPhase.FLASHING).toBackgroundTask()!!
        assertFalse(flashing.canCancel)
        assertTrue(flashing.cancelHint.isNotBlank())

        val succeeded = state("s", AiModuleFlashPhase.SUCCESS, finishedAt = 2_000L).toBackgroundTask()!!
        assertFalse(succeeded.canCancel)
        assertTrue(succeeded.cancelHint.isBlank())
    }

    @Test
    fun `title falls back to moduleId then id when displayName blank`() {
        val byModule = state("t1", AiModuleFlashPhase.SUCCESS, moduleId = "dev.module").toBackgroundTask()!!
        assertEquals("dev.module", byModule.title)

        val byId = state("t2", AiModuleFlashPhase.SUCCESS).toBackgroundTask()!!
        assertEquals("t2", byId.title)
    }

    @Test
    fun `progress is kept only for running tasks`() {
        val running = state("d", AiModuleFlashPhase.DOWNLOADING, progress = 66).toBackgroundTask()!!
        assertEquals(66, running.progress)

        val finished = state("s", AiModuleFlashPhase.SUCCESS, progress = 100, finishedAt = 2_000L)
            .toBackgroundTask()!!
        assertNull(finished.progress)
    }

    @Test
    fun `merge dedupes by id and puts current task first`() {
        val previous = listOf(
            state("a", AiModuleFlashPhase.SUCCESS, displayName = "模块 A", finishedAt = 2_000L)
                .toBackgroundTask()!!,
            state("b", AiModuleFlashPhase.FLASHING, displayName = "模块 B").toBackgroundTask()!!,
        )

        val updatedB = state("b", AiModuleFlashPhase.SUCCESS, displayName = "模块 B", finishedAt = 3_000L)
        val merged = mergeBackgroundTasks(previous, updatedB)

        assertEquals(2, merged.size)
        assertEquals("b", merged.first().id)
        assertEquals(AiBackgroundTaskStatus.SUCCEEDED, merged.first().status)
        assertEquals("a", merged.last().id)
    }

    @Test
    fun `merge keeps terminal history up to cap and appends current`() {
        val previous = (1..12).map { index ->
            state("h$index", AiModuleFlashPhase.SUCCESS, displayName = "历史 $index", finishedAt = index.toLong())
                .toBackgroundTask()!!
        }
        val current = state("new", AiModuleFlashPhase.DOWNLOADING, progress = 12)

        val merged = mergeBackgroundTasks(previous, current, maxHistory = 10)

        assertEquals(11, merged.size)
        assertEquals("new", merged.first().id)
        // 最早的两条历史被挤出上限，保留最近十条。
        assertFalse(merged.any { it.id == "h1" })
        assertFalse(merged.any { it.id == "h2" })
        assertTrue(merged.any { it.id == "h12" })
    }

    @Test
    fun `null current returns previous list unchanged`() {
        val previous = listOf(
            state("a", AiModuleFlashPhase.SUCCESS, finishedAt = 2_000L).toBackgroundTask()!!,
        )
        assertEquals(previous, mergeBackgroundTasks(previous, null))
    }
}
