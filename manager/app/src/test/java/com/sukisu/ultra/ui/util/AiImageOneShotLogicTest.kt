package com.sukisu.ultra.ui.util

import com.sukisu.ultra.ai.AiImageOneShotOriginStore
import com.sukisu.ultra.ai.AiPreviewPlaceholder
import com.sukisu.ultra.ai.aiImageOverlayVisible
import com.sukisu.ultra.ai.aiImageShouldRunEnter
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.unit.IntSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 看图/一镜到底的状态机与占位图有效性判断（纯 JVM）。 */
class AiImageOneShotLogicTest {

    private class FakePainter : Painter() {
        override val intrinsicSize: Size = Size(100f, 100f)
        override fun DrawScope.onDraw() = Unit
    }

    @Test
    fun overlayVisibilityCoversEnterDismissAndIdleStates() {
        assertFalse(aiImageOverlayVisible(hasOrigin = false, started = true, dismissing = false, progress = 0.5f))
        assertTrue(aiImageOverlayVisible(hasOrigin = true, started = false, dismissing = false, progress = 0f))
        assertTrue(aiImageOverlayVisible(hasOrigin = true, started = true, dismissing = true, progress = 1f))
        assertTrue(aiImageOverlayVisible(hasOrigin = true, started = true, dismissing = false, progress = 0.5f))
        assertFalse(aiImageOverlayVisible(hasOrigin = true, started = true, dismissing = false, progress = 1f))
    }

    @Test
    fun enterRunGuardAllowsResumeAfterSizeChangeCancellation() {
        assertTrue(aiImageShouldRunEnter(dismissing = false, closed = false, hasOrigin = true, started = false, progress = 0f))
        assertTrue(aiImageShouldRunEnter(dismissing = false, closed = false, hasOrigin = true, started = true, progress = 0f))
        assertTrue(aiImageShouldRunEnter(dismissing = false, closed = false, hasOrigin = true, started = true, progress = 0.5f))
        assertTrue(!aiImageShouldRunEnter(dismissing = false, closed = false, hasOrigin = true, started = true, progress = 1f))
        assertTrue(!aiImageShouldRunEnter(dismissing = true, closed = false, hasOrigin = true, started = false, progress = 0f))
        assertTrue(!aiImageShouldRunEnter(dismissing = false, closed = true, hasOrigin = true, started = false, progress = 0f))
        assertTrue(!aiImageShouldRunEnter(dismissing = false, closed = false, hasOrigin = false, started = false, progress = 0f))
    }

    @Test
    fun originStoreRequiresValidPlaceholderAndOnScreenBounds() {
        val key = "test-ai-image-origin-${System.nanoTime()}"
        val placeholder = AiPreviewPlaceholder(FakePainter(), Size(100f, 100f))
        try {
            AiImageOneShotOriginStore.update(
                key = key,
                bounds = Rect(10f, 10f, 110f, 110f),
                cornerRadiusDp = 8f,
                placeholder = placeholder,
            )
            assertNotNull(AiImageOneShotOriginStore.resolve(key, IntSize(1080, 1920)))
            assertNull(AiImageOneShotOriginStore.resolve(key, IntSize(5, 5)))

            AiImageOneShotOriginStore.update(
                key = key,
                bounds = Rect(10f, 10f, 110f, 110f),
                cornerRadiusDp = 8f,
                placeholder = AiPreviewPlaceholder(FakePainter(), Size.Unspecified),
            )
            assertNull("placeholder with invalid size must disable the animation", AiImageOneShotOriginStore.resolve(key, IntSize(1080, 1920)))
        } finally {
            AiImageOneShotOriginStore.remove(key)
        }
    }
}