package com.sukisu.ultra.ui.component.miuix

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppFloatingTextFieldTest {

    @Test
    fun labelFloatsWhenFieldHasContent() {
        assertTrue(floatingLabelShouldFloat("https://github.com/a/b", focused = false))
    }

    @Test
    fun labelFloatsWhenFieldIsFocused() {
        assertTrue(floatingLabelShouldFloat("", focused = true))
    }

    @Test
    fun labelStaysInsideWhenEmptyAndBlurred() {
        assertFalse(floatingLabelShouldFloat("", focused = false))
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