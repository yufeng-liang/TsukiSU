package com.sukisu.ultra.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 思考链折叠窗口与思考标题提取的对齐测试。
 *
 * 行为口径对照 rikkahub：
 * - 普通折叠只保留最后两步；
 * - 第一条等待审批的步骤及其之后步骤不能被折叠隐藏；
 * - 思考标题取最后一条独占一行的加粗文本。
 */
class AiThinkingChainStateTest {

    @Test
    fun `one or two steps stay fully visible without collapse control`() {
        for (total in 1..2) {
            val state = aiChainCollapseState(totalSteps = total, firstPendingStep = null, expanded = false)
            assertEquals(false, state.canCollapse)
            assertEquals(0, state.visibleStart)
            assertEquals(0, state.hiddenCount)
        }
    }

    @Test
    fun `three or more steps collapse to the last two when not expanded`() {
        val state = aiChainCollapseState(totalSteps = 5, firstPendingStep = null, expanded = false)
        assertEquals(true, state.canCollapse)
        assertEquals(3, state.visibleStart)
        assertEquals(3, state.hiddenCount)
    }

    @Test
    fun `expanded chain shows every step`() {
        val state = aiChainCollapseState(totalSteps = 5, firstPendingStep = null, expanded = true)
        assertEquals(true, state.canCollapse)
        assertEquals(0, state.visibleStart)
        assertEquals(0, state.hiddenCount)
    }

    @Test
    fun `pending approval steps are always pinned visible`() {
        // 总 5 步、第 2 步起等待审批：后 3 步必须全部露出，折叠只隐藏前 2 步。
        val state = aiChainCollapseState(totalSteps = 5, firstPendingStep = 2, expanded = false)
        assertEquals(true, state.canCollapse)
        assertEquals(2, state.visibleStart)
        assertEquals(2, state.hiddenCount)
    }

    @Test
    fun `pending step near the tail keeps at least the default last two steps`() {
        // 总 4 步、最后一步等待审批：仍按默认两步窗口展示，不额外扩展。
        val state = aiChainCollapseState(totalSteps = 4, firstPendingStep = 3, expanded = false)
        assertEquals(true, state.canCollapse)
        assertEquals(2, state.visibleStart)
        assertEquals(2, state.hiddenCount)
    }

    @Test
    fun `first step pending disables collapse so approval cannot be hidden`() {
        val state = aiChainCollapseState(totalSteps = 4, firstPendingStep = 0, expanded = false)
        assertEquals(false, state.canCollapse)
        assertEquals(0, state.visibleStart)
        assertEquals(0, state.hiddenCount)
    }

    @Test
    fun `invalid pending index is ignored`() {
        val missing = aiChainCollapseState(totalSteps = 4, firstPendingStep = -1, expanded = false)
        assertEquals(2, missing.visibleStart)
        val outOfRange = aiChainCollapseState(totalSteps = 4, firstPendingStep = 9, expanded = false)
        assertEquals(2, outOfRange.visibleStart)
    }

    @Test
    fun `empty chain has nothing to collapse`() {
        val state = aiChainCollapseState(totalSteps = 0, firstPendingStep = null, expanded = false)
        assertEquals(false, state.canCollapse)
        assertEquals(0, state.visibleStart)
        assertEquals(0, state.hiddenCount)
    }

    @Test
    fun `thinking title takes the last standalone bold line`() {
        val text = """
            **First Title**
            some reasoning
            **Second Title**
            more reasoning
        """.trimIndent()
        assertEquals("Second Title", extractAiThinkingTitle(text))
    }

    @Test
    fun `inline bold text is not treated as a thinking title`() {
        val text = "This line has **bold** inside, but **not a title** alone."
        assertNull(extractAiThinkingTitle(text))
    }

    @Test
    fun `blank reasoning has no thinking title`() {
        assertNull(extractAiThinkingTitle(""))
        assertNull(extractAiThinkingTitle("   \n  "))
        assertNull(extractAiThinkingTitle("****"))
    }
}