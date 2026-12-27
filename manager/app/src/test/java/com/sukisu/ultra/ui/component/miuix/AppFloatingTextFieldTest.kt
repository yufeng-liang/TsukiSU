package com.sukisu.ultra.ui.component.miuix

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppFloatingTextFieldTest {

    @Test
    fun labelFloatsWhenFieldHasContent() {
        assertTrue(floatingLabelShouldFloat("https://github.com/a/b"))
    }

    @Test
    fun labelStaysInsideWhenEmpty() {
        // 与 Miuix 官方 TextField 的 labelState 一致：空态即使聚焦也不上浮。
        assertFalse(floatingLabelShouldFloat(""))
    }

    @Test
    fun whitespaceContentCountsAsNonEmptyLikeOfficialMiuix() {
        assertTrue(floatingLabelShouldFloat(" "))
    }

    @Test
    fun singleLineAlwaysUsesOneMaxLine() {
        assertEquals(1, normalizedFieldMaxLines(singleLine = true, maxLines = 4))
    }

    @Test
    fun multiLineKeepsConfiguredMaximum() {
        assertEquals(4, normalizedFieldMaxLines(singleLine = false, maxLines = 4))
        assertEquals(1, normalizedFieldMaxLines(singleLine = false, maxLines = 0))
    }
}