package com.sukisu.ultra.ui.screen.susfs.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SuSFSConfigTest {

    @Test
    fun shellQuote_emptyString_becomesPairedSingleQuotes() {
        assertEquals("''", SuSFSConfig.shellQuote(""))
    }

    @Test
    fun shellQuote_plainWord_isWrappedInSingleQuotes() {
        assertEquals("'default'", SuSFSConfig.shellQuote("default"))
        assertEquals("'abc123_xyz'", SuSFSConfig.shellQuote("abc123_xyz"))
    }

    @Test
    fun shellQuote_spacesAreQuoted() {
        assertEquals("'a b'", SuSFSConfig.shellQuote("a b"))
    }

    @Test
    fun shellQuote_singleQuoteIsEscaped() {
        // 单引号断开包裹、转义后再重新包裹，避免引号闭合注入。
        assertEquals("'it'\\''s'", SuSFSConfig.shellQuote("it's"))
    }

    @Test
    fun isValidKey_acceptsEveryWhitelistedConstant() {
        SuSFSConfig.CONFIG_KEYS.forEach { key ->
            assertTrue("whitelist key should be valid: $key", SuSFSConfig.isValidKey(key))
        }
    }

    @Test
    fun isValidKey_rejectsShellMetacharacters() {
        assertFalse(SuSFSConfig.isValidKey("uname_value; rm -rf /"))
        assertFalse(SuSFSConfig.isValidKey("uname_value && id"))
        assertFalse(SuSFSConfig.isValidKey("uname_value`id`"))
        assertFalse(SuSFSConfig.isValidKey("uname_value | id"))
        assertFalse(SuSFSConfig.isValidKey("uname_value'"))
        assertFalse(SuSFSConfig.isValidKey("uname_value\""))
        assertFalse(SuSFSConfig.isValidKey(""))
        assertFalse(SuSFSConfig.isValidKey("uname value"))
    }

    @Test
    fun isValidKey_rejectsUnknownKeyEvenIfCharactersLookSafe() {
        assertFalse(SuSFSConfig.isValidKey("totally_unknown_key"))
    }
}
