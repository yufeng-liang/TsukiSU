package com.sukisu.ultra.ai

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 思考区等内层滚动容器的边缘消费逻辑测试。
 *
 * nestedScroll 的 available.y 以拖拽方向为正：正值朝内容顶部滚动（向下拉），
 * 负值朝内容底部滚动（向上推）。内层滚到边界后，剩余增量和剩余惯性速度都必须
 * 被 [EdgeConsumingNestedScrollConnection] 吃掉，不能再传给外层聊天列表。
 */
class AiScrollAtEdgeTest {

    @Test
    fun `top edge consumes downward drag and ignores normal forward scroll`() {
        assertEquals(24f, edgeOverscrollDelta(24f, canScrollBackward = false, canScrollForward = true), 0f)
        assertEquals(0f, edgeOverscrollDelta(-24f, canScrollBackward = false, canScrollForward = true), 0f)
    }

    @Test
    fun `bottom edge consumes upward drag and ignores normal backward scroll`() {
        assertEquals(-24f, edgeOverscrollDelta(-24f, canScrollBackward = true, canScrollForward = false), 0f)
        assertEquals(0f, edgeOverscrollDelta(24f, canScrollBackward = true, canScrollForward = false), 0f)
    }

    @Test
    fun `middle of scrollable content consumes nothing`() {
        assertEquals(0f, edgeOverscrollDelta(24f, canScrollBackward = true, canScrollForward = true), 0f)
        assertEquals(0f, edgeOverscrollDelta(-24f, canScrollBackward = true, canScrollForward = true), 0f)
    }

    @Test
    fun `content shorter than viewport consumes both directions`() {
        assertEquals(18f, edgeOverscrollDelta(18f, canScrollBackward = false, canScrollForward = false), 0f)
        assertEquals(-18f, edgeOverscrollDelta(-18f, canScrollBackward = false, canScrollForward = false), 0f)
    }

    @Test
    fun `zero delta is never consumed`() {
        assertEquals(0f, edgeOverscrollDelta(0f, canScrollBackward = false, canScrollForward = false), 0f)
    }

    @Test
    fun `connection consumes vertical leftover for drag and inertia sources`() {
        val connection = EdgeConsumingNestedScrollConnection(
            canScrollBackward = { false },
            canScrollForward = { true },
        )
        for (source in listOf(NestedScrollSource.UserInput, NestedScrollSource.SideEffect)) {
            val result = connection.onPostScroll(
                consumed = Offset.Zero,
                available = Offset(6f, 30f),
                source = source,
            )
            assertEquals(Offset(0f, 30f), result)
        }
    }

    @Test
    fun `connection consumes bottom edge leftover`() {
        val connection = EdgeConsumingNestedScrollConnection(
            canScrollBackward = { true },
            canScrollForward = { false },
        )
        assertEquals(
            Offset(0f, -30f),
            connection.onPostScroll(
                consumed = Offset.Zero,
                available = Offset(0f, -30f),
                source = NestedScrollSource.SideEffect,
            ),
        )
    }

    @Test
    fun `connection consumes both directions when content fits viewport`() {
        val connection = EdgeConsumingNestedScrollConnection(
            canScrollBackward = { false },
            canScrollForward = { false },
        )
        assertEquals(
            Offset(0f, 20f),
            connection.onPostScroll(
                consumed = Offset.Zero,
                available = Offset(0f, 20f),
                source = NestedScrollSource.UserInput,
            ),
        )
        assertEquals(
            Offset(0f, -20f),
            connection.onPostScroll(
                consumed = Offset.Zero,
                available = Offset(0f, -20f),
                source = NestedScrollSource.SideEffect,
            ),
        )
    }

    @Test
    fun `connection leaves scrollable middle untouched`() {
        val connection = EdgeConsumingNestedScrollConnection(
            canScrollBackward = { true },
            canScrollForward = { true },
        )
        assertEquals(
            Offset.Zero,
            connection.onPostScroll(
                consumed = Offset.Zero,
                available = Offset(0f, 30f),
                source = NestedScrollSource.UserInput,
            ),
        )
        assertEquals(
            Offset.Zero,
            connection.onPostScroll(
                consumed = Offset.Zero,
                available = Offset(0f, -30f),
                source = NestedScrollSource.SideEffect,
            ),
        )
    }

    @Test
    fun `connection absorbs remaining vertical fling velocity only`() = runBlocking {
        val connection = EdgeConsumingNestedScrollConnection(
            canScrollBackward = { true },
            canScrollForward = { false },
        )
        val available = Velocity(12f, 480f)
        assertEquals(Velocity(0f, 480f), connection.onPostFling(Velocity.Zero, available))
    }
}