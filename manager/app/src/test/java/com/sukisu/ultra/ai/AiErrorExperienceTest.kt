package com.sukisu.ultra.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [AiErrorExperience] 纯逻辑单测：分类中英文关键词、可重试判定（仅瞬态）、
 * 动作不误导、空串兜底、多条 ERROR 消息去重 / 清理。
 */
class AiErrorExperienceTest {

    // ---- 分类：中英文关键词 ----

    @Test
    fun `network unreachable matches Chinese and English keywords`() {
        assertEquals(AiErrorKind.NETWORK, classifyAiError("无法连接到网络").kind)
        assertEquals(AiErrorKind.NETWORK, classifyAiError("未连接到网络").kind)
        assertEquals(AiErrorKind.NETWORK, classifyAiError("offline: UnknownHostException").kind)
        assertEquals(AiErrorKind.NETWORK, classifyAiError("connection refused").kind)
    }

    @Test
    fun `timeout matches Chinese and English keywords`() {
        assertEquals(AiErrorKind.TIMEOUT, classifyAiError("请求超时").kind)
        assertEquals(AiErrorKind.TIMEOUT, classifyAiError("Request timed out").kind)
        assertEquals(AiErrorKind.TIMEOUT, classifyAiError("SocketTimeoutException").kind)
    }

    @Test
    fun `auth matches credentials, key, 401 and 403`() {
        assertEquals(AiErrorKind.AUTH, classifyAiError("密钥无效或未配置，请检查 API 地址与密钥").kind)
        assertEquals(AiErrorKind.AUTH, classifyAiError("401 Unauthorized").kind)
        assertEquals(AiErrorKind.AUTH, classifyAiError("403 forbidden").kind)
        assertEquals(AiErrorKind.AUTH, classifyAiError("invalid api key").kind)
    }

    @Test
    fun `rate limit matches 429 and frequent request wording`() {
        assertEquals(AiErrorKind.RATE_LIMIT, classifyAiError("请求过于频繁，请稍后再试").kind)
        assertEquals(AiErrorKind.RATE_LIMIT, classifyAiError("429 rate limited").kind)
        assertEquals(AiErrorKind.RATE_LIMIT, classifyAiError("too many requests").kind)
    }

    @Test
    fun `config matches missing endpoint and client http codes`() {
        assertEquals(AiErrorKind.CONFIG, classifyAiError("地址未配置").kind)
        assertEquals(AiErrorKind.CONFIG, classifyAiError("400 bad request").kind)
        assertEquals(AiErrorKind.CONFIG, classifyAiError("404 not found").kind)
        assertEquals(AiErrorKind.CONFIG, classifyAiError("422 unprocessable").kind)
    }

    @Test
    fun `permission matches scope and denied wording`() {
        assertEquals(AiErrorKind.PERMISSION, classifyAiError("缺少写入权限").kind)
        assertEquals(AiErrorKind.PERMISSION, classifyAiError("permission denied").kind)
        assertEquals(AiErrorKind.PERMISSION, classifyAiError("write scope 未授权").kind)
    }

    @Test
    fun `content matches context length and filter wording`() {
        assertEquals(AiErrorKind.CONTENT, classifyAiError("context length exceeded").kind)
        assertEquals(AiErrorKind.CONTENT, classifyAiError("上下文超长").kind)
        assertEquals(AiErrorKind.CONTENT, classifyAiError("blocked by content filter").kind)
    }

    @Test
    fun `server matches 5xx and server wording`() {
        assertEquals(AiErrorKind.SERVER, classifyAiError("500 Internal Server Error").kind)
        assertEquals(AiErrorKind.SERVER, classifyAiError("503 Service Unavailable").kind)
        assertEquals(AiErrorKind.SERVER, classifyAiError("服务器错误，请稍后重试").kind)
    }

    @Test
    fun `local network matches lan wording`() {
        assertEquals(AiErrorKind.LOCAL_NETWORK, classifyAiError("局域网连接被拒绝").kind)
        assertEquals(AiErrorKind.LOCAL_NETWORK, classifyAiError("local network permission required").kind)
    }

    @Test
    fun `unrecognised text falls back to unknown`() {
        val presentation = classifyAiError("some totally unrelated failure description")
        assertEquals(AiErrorKind.UNKNOWN, presentation.kind)
    }

    // ---- 可重试判定：仅瞬态错误可重试 ----

    @Test
    fun `only transient errors are retryable`() {
        assertTrue(isRetryableAiError("offline"))
        assertTrue(isRetryableAiError("Request timed out"))
        assertTrue(isRetryableAiError("429 rate limited"))
        assertTrue(isRetryableAiError("500 Internal Server Error"))

        assertFalse(isRetryableAiError("密钥无效或未配置"))
        assertFalse(isRetryableAiError("401 Unauthorized"))
        assertFalse(isRetryableAiError("地址未配置"))
        assertFalse(isRetryableAiError("permission denied"))
        assertFalse(isRetryableAiError("context length exceeded"))
        assertFalse(isRetryableAiError("局域网连接被拒绝"))
        assertFalse(isRetryableAiError("unknown weird failure"))
    }

    // ---- 动作不误导 ----

    @Test
    fun `auth action opens settings and does not offer retry`() {
        val presentation = classifyAiError("401 Unauthorized")
        assertTrue(presentation.retryable.not())
        assertEquals(
            AiErrorRecoveryTarget.OPEN_AI_SETTINGS,
            presentation.actions.single().target,
        )
        assertFalse(presentation.actions.any { it.target == AiErrorRecoveryTarget.RETRY })
    }

    @Test
    fun `rate limit and server actions offer retry`() {
        assertEquals(
            AiErrorRecoveryTarget.RETRY,
            classifyAiError("429").actions.single().target,
        )
        assertEquals(
            AiErrorRecoveryTarget.RETRY,
            classifyAiError("502 Bad Gateway").actions.single().target,
        )
    }

    @Test
    fun `content and unknown errors carry no action`() {
        assertTrue(classifyAiError("context length exceeded").actions.isEmpty())
        assertTrue(classifyAiError("weird unknown failure").actions.isEmpty())
    }

    @Test
    fun `permission action opens write permission target`() {
        assertEquals(
            AiErrorRecoveryTarget.OPEN_WRITE_PERMISSIONS,
            classifyAiError("permission denied").actions.single().target,
        )
    }

    @Test
    fun `local network action opens ai settings with no fabricated url`() {
        val action = classifyAiError("局域网").actions.single()
        assertEquals(AiErrorRecoveryTarget.OPEN_AI_SETTINGS, action.target)
        assertEquals(null, action.url)
    }

    // ---- 空串 / null 兜底 ----

    @Test
    fun `empty and null raw fall back to unknown non retryable`() {
        listOf("", "   ", null).forEach { raw ->
            val presentation = classifyAiError(raw)
            assertEquals(AiErrorKind.UNKNOWN, presentation.kind)
            assertFalse(presentation.retryable)
            assertTrue(presentation.actions.isEmpty())
            assertEquals(raw?.trim().orEmpty(), presentation.message)
        }
        assertEquals(AiErrorKind.UNKNOWN, presentAiError(null).kind)
    }

    // ---- 多条 ERROR 消息清理 ----

    private fun errorMessage(id: String, content: String) =
        AiChatMessage(id, AiMessageRole.ERROR, content)

    @Test
    fun `clearAll removes every error message and keeps others`() {
        val messages = listOf(
            AiChatMessage("u1", AiMessageRole.USER, "hello"),
            errorMessage("e1", "offline"),
            AiChatMessage("a1", AiMessageRole.ASSISTANT, "hi"),
            errorMessage("e2", "timeout"),
        )
        val cleaned = clearAllErrorMessages(messages)
        assertEquals(2, cleaned.size)
        assertTrue(cleaned.none { it.role == AiMessageRole.ERROR })
        assertEquals("u1", cleaned.first().id)
        assertEquals("a1", cleaned.last().id)
    }

    @Test
    fun `dismiss removes one error by id and keeps the rest`() {
        val messages = listOf(
            errorMessage("e1", "offline"),
            errorMessage("e2", "timeout"),
        )
        val cleaned = dismissErrorMessage(messages, "e1")
        assertEquals(1, cleaned.size)
        assertEquals("e2", cleaned.first().id)
    }

    @Test
    fun `dedupe keeps last duplicate error by default`() {
        val messages = listOf(
            AiChatMessage("u1", AiMessageRole.USER, "hello"),
            errorMessage("e1", "offline"),
            errorMessage("e2", "offline"),
            errorMessage("e3", "timeout"),
        )
        val deduped = dedupeErrorMessages(messages)
        assertEquals(3, deduped.size)
        assertEquals("e2", deduped.first { it.role == AiMessageRole.ERROR && it.content == "offline" }.id)
    }

    @Test
    fun `dedupe keeps first duplicate when keepLast false`() {
        val messages = listOf(
            errorMessage("e1", "offline"),
            errorMessage("e2", "offline"),
        )
        val deduped = dedupeErrorMessages(messages, keepLast = false)
        assertEquals(1, deduped.size)
        assertEquals("e1", deduped.first().id)
    }

    @Test
    fun `dedupe leaves non error list untouched`() {
        val messages = listOf(
            AiChatMessage("u1", AiMessageRole.USER, "hello"),
            AiChatMessage("a1", AiMessageRole.ASSISTANT, "hi"),
        )
        assertEquals(messages, dedupeErrorMessages(messages))
    }
}
