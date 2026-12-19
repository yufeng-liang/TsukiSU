package com.sukisu.ultra.ai.api

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * [AiSettingsFocus] 一次性信使的回归：请求→消费、重复消费返回 null、陈旧落点过期丢弃、
 * clear 后为 null。时钟可注入，不依赖真机时序。
 */
class AiSettingsFocusTest {

    @After
    fun tearDown() {
        AiSettingsFocus.clear()
        AiSettingsFocus.clock = { android.os.SystemClock.elapsedRealtime() }
    }

    @Test
    fun requestThenConsumeReturnsTargetAndConsumesOnce() {
        AiSettingsFocus.clock = { 0L }
        AiSettingsFocus.request(AiSettingsTarget.Model)
        assertEquals(AiSettingsTarget.Model, AiSettingsFocus.consume())
        assertNull(AiSettingsFocus.consume())
    }

    @Test
    fun expiredRequestIsDroppedAndCleared() {
        var now = 0L
        AiSettingsFocus.clock = { now }
        AiSettingsFocus.request(AiSettingsTarget.Search)
        now = AiSettingsFocus.EXPIRY_MS + 1
        assertNull(AiSettingsFocus.consume())
        // 过期残留已被清空，再次消费仍是 null，不会串到下一次入口。
        assertNull(AiSettingsFocus.consume())
    }

    @Test
    fun clearResetsPending() {
        AiSettingsFocus.clock = { 0L }
        AiSettingsFocus.request(AiSettingsTarget.Mcp)
        AiSettingsFocus.clear()
        assertNull(AiSettingsFocus.consume())
    }

    @Test
    fun freshRequestAfterExpiryStillResolves() {
        var now = 0L
        AiSettingsFocus.clock = { now }
        AiSettingsFocus.request(AiSettingsTarget.WriteScope)
        now = AiSettingsFocus.EXPIRY_MS + 1
        assertNull(AiSettingsFocus.consume())
        now = 20_000L
        AiSettingsFocus.request(AiSettingsTarget.ReadScope)
        assertEquals(AiSettingsTarget.ReadScope, AiSettingsFocus.consume())
    }
}
