package com.sukisu.ultra.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Test

/**
 * [AiRenderCache] 与 [List<AiChatMessage>.aiStreamingLayoutKey] 的实例复用测试。
 *
 * 滚动优化依赖两点：滚出屏幕再滑回来时能从全局缓存拿回同一份渲染产物；
 * 流式每 50ms 刷新一次布局键时，未变化的消息复用同一个 [MessageLayoutKey] 实例。
 */
class AiRenderCacheTest {

    @Before
    fun setUp() {
        AiRenderCache.clear()
    }

    private fun message(
        id: String,
        role: AiMessageRole = AiMessageRole.ASSISTANT,
        content: String = "",
        streaming: Boolean = false,
    ) = AiChatMessage(
        id = id,
        role = role,
        content = content,
        streaming = streaming,
    )

    @Test
    fun `turn view cache returns same instance for equal message list`() {
        val messages = listOf(
            message("u1", role = AiMessageRole.USER, content = "你好"),
            message("a1", content = "### 标题\n\n- 第一项\n- 第二项"),
        )
        val view = buildAiTurnView(messages)
        AiRenderCache.putTurnView(messages, view)

        // 时间线每次重建会生成新的 List 实例，内容相等也要能命中同一份渲染视图
        assertSame(view, AiRenderCache.turnView(messages.toList()))
        assertNull(AiRenderCache.turnView(listOf(message("u1", content = "别的会话"))))
    }

    @Test
    fun `linked citations cache hits only for identical text and sources`() {
        val sources = listOf(AiCitationSource(index = 1, title = "来源", url = "https://example.com"))
        val key = AiCitationRenderKey("正文https://example.com", sources)
        AiRenderCache.putLinkedCitations(key, "正文[1]")

        assertEquals("正文[1]", AiRenderCache.linkedCitations(key))
        assertNull(AiRenderCache.linkedCitations(key.copy(text = "另一段正文")))
        assertNull(AiRenderCache.linkedCitations(key.copy(sources = emptyList())))
    }

    @Test
    fun `oversized entry is skipped without evicting cached entries`() {
        val sources = emptyList<AiCitationSource>()
        val small = AiCitationRenderKey("正文", sources)
        AiRenderCache.putLinkedCitations(small, "结果")

        // 单条权重超过总预算（240k 字符）时不入缓存，也不应把已有条目挤掉。
        val hugeText = "长".repeat(130_000)
        val huge = AiCitationRenderKey(hugeText, sources)
        AiRenderCache.putLinkedCitations(huge, hugeText)

        assertEquals("结果", AiRenderCache.linkedCitations(small))
        assertNull(AiRenderCache.linkedCitations(huge))
    }

    @Test
    fun `layout key reuses per message key instance across ticks`() {
        val user = message("u1", role = AiMessageRole.USER, content = "问题")
        val first = listOf(user, message("a1", content = "a")).aiStreamingLayoutKey()
        val second = listOf(user, message("a1", content = "ab")).aiStreamingLayoutKey()

        assertSame(first.messages[0], second.messages[0])
        assertEquals(first, second)
    }

    @Test
    fun `layout key memo follows replaced message instance`() {
        val old = message("a1", content = "a")
        val before = listOf(old).aiStreamingLayoutKey()
        val new = message("a1", content = "ab", streaming = true)
        val after = listOf(new).aiStreamingLayoutKey()

        assertEquals(false, before.messages[0].streaming)
        assertEquals(true, after.messages[0].streaming)
        assertEquals(false, before == after)
    }
}