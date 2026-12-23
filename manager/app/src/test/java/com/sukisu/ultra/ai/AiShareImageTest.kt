package com.sukisu.ultra.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 分享图片的文字上限、视觉保护上限与解码像素预算的纯单测。 */
class AiShareImageTest {

    @Test
    fun `share image text limits are relaxed with truncation notice`() {
        assertTrue(SHARE_BODY_TEXT_LIMIT >= 20_000)
        assertTrue(SHARE_PROCESS_TEXT_LIMIT >= 20_000)
        assertTrue(SHARE_TOOL_TEXT_LIMIT >= 4_000)

        val within = "正".repeat(SHARE_BODY_TEXT_LIMIT)
        assertEquals(within, truncateShareText(within, SHARE_BODY_TEXT_LIMIT))

        val over = "超".repeat(SHARE_BODY_TEXT_LIMIT + 200)
        val truncated = truncateShareText(over, SHARE_BODY_TEXT_LIMIT)
        assertTrue(truncated.startsWith("超".repeat(SHARE_BODY_TEXT_LIMIT)))
        assertTrue(truncated.endsWith("（内容过长已截断）"))
        assertFalse(truncated.contains("超".repeat(SHARE_BODY_TEXT_LIMIT + 1)))

        val toolOver = "详".repeat(SHARE_TOOL_TEXT_LIMIT + 100)
        val toolTruncated = truncateShareText(toolOver, SHARE_TOOL_TEXT_LIMIT)
        assertTrue(toolTruncated.startsWith("详".repeat(SHARE_TOOL_TEXT_LIMIT)))
        assertTrue(toolTruncated.endsWith("（内容过长已截断）"))

        // 截断点落在 emoji 代理对中间时回退到代理对之前，不留下孤立代理字符。
        assertEquals("a\n…（内容过长已截断）", truncateShareText("a😀b", 2))
    }

    @Test
    fun `share image visual limits are relaxed with memory-safe bounds`() {
        assertTrue(SHARE_PAGE_MAX_HEIGHT in 6_000..7_200)
        assertEquals(7_200, SHARE_PAGE_MAX_HEIGHT)
        assertTrue(SHARE_IMAGE_MAX_HEIGHT >= 1_600)
        assertTrue(SHARE_IMAGE_MAX_DECODE_SIDE >= 1_920)
        assertTrue(SHARE_IMAGE_MAX_BYTES >= 20L * 1024 * 1024)
        assertTrue(SHARE_IMAGE_MAX_URL >= 8_192)

        // 1920 边长的单张图在预算内；累计超预算或非法尺寸必须拒绝。
        assertTrue(shareDecodeWithinBudget(0L, 1920, 1080))
        assertTrue(shareDecodeWithinBudget(0L, 1920, 1920))
        assertFalse(shareDecodeWithinBudget(SHARE_TOTAL_IMAGE_PIXELS - 100L, 20, 10))
        assertTrue(shareDecodeWithinBudget(SHARE_TOTAL_IMAGE_PIXELS - 20_000L, 100, 200))
        assertFalse(shareDecodeWithinBudget(0L, 0, 100))
        assertFalse(shareDecodeWithinBudget(0L, 100, -1))
    }
}