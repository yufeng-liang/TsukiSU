package com.sukisu.ultra.ai.local

import com.sukisu.ultra.ai.local.tools.CoolapkFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// 真机翻深页时撞到的 403 有两副面孔：风控拒绝，和「页码越过上限」。
// 这里守住后者被单独识别、且下一步文案不再误导成「原样重试」或「重新登录」。
class CoolapkPageLimitTest {

    @Test
    fun matchesRealResponseBody() {
        val body = "{\"status\":403,\"message\":\"Page Forbidden\"}"
        assertTrue(CoolapkPageLimit.matches(body))
    }

    @Test
    fun matchesCaseInsensitively() {
        assertTrue(CoolapkPageLimit.matches("page forbidden"))
        assertTrue(CoolapkPageLimit.matches("PAGE FORBIDDEN"))
    }

    @Test
    fun ignoresOtherFailures() {
        assertFalse(CoolapkPageLimit.matches("{\"status\":403,\"message\":\"请求被风控拦截\"}"))
        assertFalse(CoolapkPageLimit.matches("{\"status\":403,\"message\":\"登录已失效\"}"))
        assertFalse(CoolapkPageLimit.matches(""))
    }

    @Test
    fun failureKeepsHttpKindWithoutCooldown() {
        val e = CoolapkPageLimit.failure(403, null)
        assertEquals(CoolapkException.KIND_HTTP, e.kind)
        assertEquals(403, e.errorCode)
        assertNull(e.retryAfter)
        assertNull(e.challenge)
        // 页码越界原样重试一定还是 403，不该被当成可重试错误
        assertFalse(e.retryable)
        // 也不该推着用户去重新导入登录态
        assertFalse(e.needsRelogin)
        assertFalse(e.message.orEmpty().contains(CoolapkException.AUTH_EXPIRED_MESSAGE))
    }

    @Test
    fun nextActionTellsModelToShrinkPage() {
        val action = CoolapkFormat.nextActionText(CoolapkPageLimit.failure(403, null))
        assertTrue(action.contains("page 改小"))
        assertTrue(action.contains("不要原样重试"))
        // 显式 nextAction 优先于按 kind 推出的通用建议
        assertFalse(action.contains("连续失败时运行 coolapk_doctor"))
    }
}
