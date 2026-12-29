package com.sukisu.ultra.ui.util

import android.view.View
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 卡片一镜到底的核心状态机与坐标登记逻辑（纯 JVM，不需要设备）。
 * 把「进度曲线 / 关闭决策 / 源锚点有效性」从 Compose 绘制里拆出来单独回归，
 * 避免以后改动画参数时又把透明目标的遮罩或快速返回行为改坏。
 */
class OneShotCardDialogLogicTest {

    @Test
    fun contentAlphaFollowsSharedFadeCurve() {
        assertEquals(1f, oneShotContentAlpha(0f, hasOrigin = false), 0f)
        assertEquals(0f, oneShotContentAlpha(0f, hasOrigin = true), 0f)
        assertEquals(0f, oneShotContentAlpha(0.25f, hasOrigin = true), 0f)
        assertEquals(1f, oneShotContentAlpha(1f, hasOrigin = true), 0f)

        var previous = 0f
        for (step in 0..100) {
            val alpha = oneShotContentAlpha(step / 100f, hasOrigin = true)
            assertTrue("content alpha should be monotonic at step=$step", alpha >= previous - 1e-6f)
            previous = alpha
        }
    }

    @Test
    fun scrimAlphaIsLinearAndNeverJumpsAtStartOrEnd() {
        for (step in 0..100) {
            val t = step / 100f
            assertEquals(0.32f * t, oneShotScrimAlpha(t, 0.32f), 1e-6f)
        }
        assertEquals(0f, oneShotScrimAlpha(0.5f, 0f), 0f)
        assertEquals(0f, oneShotScrimAlpha(0f, 0.32f), 0f)
        assertEquals(0.32f, oneShotScrimAlpha(1f, 0.32f), 1e-6f)
    }

    @Test
    fun enterRunGuardAllowsResumeAfterLayoutCancellationAndStopsOnClose() {
        assertTrue(oneShotShouldRunEnter(dismissing = false, closed = false, hasOrigin = true, started = false, progress = 0f))
        assertTrue(
            "被布局/insets 变化取消后必须允许重新接上动画",
            oneShotShouldRunEnter(dismissing = false, closed = false, hasOrigin = true, started = true, progress = 0f),
        )
        assertTrue(oneShotShouldRunEnter(dismissing = false, closed = false, hasOrigin = true, started = true, progress = 0.4f))
        assertTrue(!oneShotShouldRunEnter(dismissing = false, closed = false, hasOrigin = true, started = true, progress = 1f))
        assertTrue(!oneShotShouldRunEnter(dismissing = true, closed = false, hasOrigin = true, started = false, progress = 0f))
        assertTrue(!oneShotShouldRunEnter(dismissing = false, closed = true, hasOrigin = true, started = false, progress = 0f))
        assertTrue(!oneShotShouldRunEnter(dismissing = false, closed = false, hasOrigin = false, started = false, progress = 0f))
    }

    @Test
    fun closeDecisionOnlyAnimatesWhenStartedAndTargetExists() {
        assertEquals(OneShotCloseAction.DISMISS, decideOneShotCloseAction(animate = false, started = true, hasTarget = true))
        assertEquals(OneShotCloseAction.DISMISS, decideOneShotCloseAction(animate = true, started = false, hasTarget = true))
        assertEquals(OneShotCloseAction.DISMISS, decideOneShotCloseAction(animate = true, started = true, hasTarget = false))
        assertEquals(OneShotCloseAction.ANIMATE_BACK, decideOneShotCloseAction(animate = true, started = true, hasTarget = true))
    }

    @Test
    fun controllerDismissesImmediatelyWithoutOriginAndIgnoresRepeatedClose() {
        var dismissed = 0
        val controller = OneShotCardDialogController(
            initialOrigin = null,
            resolveCurrentOrigin = { null },
            scope = CoroutineScope(Dispatchers.Unconfined),
            onDismissed = { dismissed++ },
        )
        assertEquals(1f, controller.progress.value, 0f)
        assertTrue(controller.started)

        controller.requestClose()
        controller.requestClose(animate = false)
        controller.requestClose()

        assertEquals(1, dismissed)
    }

    @Test
    fun controllerDoesNotAnimateBackBeforeEnterStarts() {
        val origin = OneShotCardOrigin(
            bounds = Rect(10f, 10f, 110f, 110f),
            cornerRadiiDp = listOf(16f, 16f, 16f, 16f),
            containerColor = Color.Red,
        )
        var dismissed = 0
        val controller = OneShotCardDialogController(
            initialOrigin = origin,
            resolveCurrentOrigin = { origin },
            scope = CoroutineScope(Dispatchers.Unconfined),
            onDismissed = { dismissed++ },
        )
        assertEquals(0f, controller.progress.value, 0f)
        assertTrue(!controller.started)

        controller.requestClose(animate = true)

        assertEquals(1, dismissed)
        assertEquals(0f, controller.progress.value, 0f)
    }

    @Test
    fun originStoreDropsInvalidAndOffscreenBounds() {
        val key = "test-one-shot-origin-${System.nanoTime()}"
        val radii = listOf(8f, 8f, 8f, 8f)
        try {
            OneShotCardOriginStore.update(
                key = key,
                bounds = Rect(10f, 10f, 110f, 110f),
                cornerRadiiDp = radii,
                containerColor = Color.Blue,
            )
            assertNotNull(OneShotCardOriginStore.resolve(key, IntSize(1080, 1920)))
            assertNull("entirely outside container must be rejected", OneShotCardOriginStore.resolve(key, IntSize(5, 5)))

            OneShotCardOriginStore.update(key, Rect(0f, 0f, 0f, 0f), radii, Color.Blue)
            assertNull("zero-size bounds must remove the origin", OneShotCardOriginStore.resolve(key, IntSize(1080, 1920)))

            OneShotCardOriginStore.update(
                key = key,
                bounds = Rect(Float.NaN, 0f, 100f, 100f),
                cornerRadiiDp = radii,
                containerColor = Color.Blue,
            )
            assertNull("NaN bounds must remove the origin", OneShotCardOriginStore.resolve(key, IntSize(1080, 1920)))
        } finally {
            OneShotCardOriginStore.remove(key)
        }
    }

    @Test
    fun originStoreRejectsOriginOwnedByDetachedViewAfterActivityRecreation() {
        val key = "test-detached-origin-${System.nanoTime()}"
        try {
            val detachedView = View(null)
            OneShotCardOriginStore.update(
                key = key,
                bounds = Rect(0f, 0f, 100f, 100f),
                cornerRadiiDp = listOf(16f, 16f, 16f, 16f),
                containerColor = Color.Green,
                ownerView = detachedView,
            )
            assertNull(
                "bounds registered by a view from a destroyed Activity must not be reused",
                OneShotCardOriginStore.resolve(key, IntSize(1080, 1920)),
            )
        } finally {
            OneShotCardOriginStore.remove(key)
        }
    }
}