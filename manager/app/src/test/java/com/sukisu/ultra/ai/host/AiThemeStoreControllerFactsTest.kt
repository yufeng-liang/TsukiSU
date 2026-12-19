package com.sukisu.ultra.ai.host

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * 主题商店第三方文本清洗的事实契约：目录条目里的换行/控制字符/连续空白必须在进模型上下文前
 * 被压平，超长文本截断加省略号。纯 JVM，不读仓库、不联网。
 */
class AiThemeStoreControllerFactsTest {

    @Test
    fun stripsNewlinesControlCharsAndCollapsesWhitespace() {
        val raw = "Neo\nTheme\tName\u0001 with   multiple  spaces"
        val cleaned = AiThemeStoreController.cleanDisplay(raw, 100)
        assertEquals("Neo Theme Name with multiple spaces", cleaned)
        assertFalse(cleaned.contains("\n"))
        assertFalse(cleaned.contains("\u0001"))
    }

    @Test
    fun truncatesLongTextWithEllipsis() {
        val raw = "x".repeat(100)
        val cleaned = AiThemeStoreController.cleanDisplay(raw, 20)
        assertEquals(21, cleaned.length)
        assertEquals("x".repeat(20) + "…", cleaned)
    }

    @Test
    fun keepsShortTextAsIs() {
        assertEquals("Minimal", AiThemeStoreController.cleanDisplay("Minimal", 20))
    }

    @Test
    fun blankInputStaysBlank() {
        assertEquals("", AiThemeStoreController.cleanDisplay("   ", 20))
    }
}
