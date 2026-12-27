package com.sukisu.ultra.ui.screen.upload

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TurnstileProviderTest {

    @Test
    fun recoverableBridgeErrorDoesNotCloseDialogAndTokenCanStillArrive() = runTest {
        val provider = WebViewTurnstileProvider()
        val result = async { provider.getToken() }
        runCurrent()
        assertTrue(provider.showing.value)

        provider.onBridgeError("110200:人机校验失败，请重试。")
        runCurrent()
        assertFalse(result.isCompleted)
        assertTrue(provider.showing.value)

        provider.deliverToken("token-ok")
        assertEquals("token-ok", result.await())
        assertFalse(provider.showing.value)
    }

    @Test
    fun fatalErrorCompletesWithNull() = runTest {
        val provider = WebViewTurnstileProvider()
        val result = async { provider.getToken() }
        runCurrent()

        provider.deliverError("bridge_fatal:config_missing")
        assertNull(result.await())
        assertFalse(provider.showing.value)
    }

    @Test
    fun cancelCompletesWithNull() = runTest {
        val provider = WebViewTurnstileProvider()
        val result = async { provider.getToken() }
        runCurrent()

        provider.cancel()
        assertNull(result.await())
        assertFalse(provider.showing.value)
    }
}