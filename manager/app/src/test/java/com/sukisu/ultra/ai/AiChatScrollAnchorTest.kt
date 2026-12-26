package com.sukisu.ultra.ai

import com.sukisu.ultra.ai.api.AiNavigationTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [List<AiChatMessage>.aiStreamingLayoutKey] 的结构化布局键测试。
 *
 * 键只覆盖影响列表项数量/高度的结构性字段：正文 content 与思考 reasoning 每几十毫秒增长，
 * 不应改变布局键；新增消息、工具状态、工具图片/卡片、用量等结构变化必须改变键。
 * 键是 data class 逐字段比较，不存在旧 31 倍增哈希的碰撞问题。
 */
class AiChatScrollAnchorTest {

    private object FakeNavigationTarget : AiNavigationTarget

    private fun msg(
        id: String = "m1",
        role: AiMessageRole = AiMessageRole.ASSISTANT,
        content: String = "",
        reasoning: String = "",
        streaming: Boolean = false,
        stopped: Boolean = false,
        images: List<AiImage> = emptyList(),
        files: List<AiFileAttachment> = emptyList(),
        imagePath: String? = null,
        imagePaths: List<String> = emptyList(),
        toolName: String? = null,
        toolArguments: String = "",
        navigation: AiNavigationTarget? = null,
        navigationTitle: String? = null,
        capability: AiCapability? = null,
        flashId: String? = null,
        flashSnapshot: AiFlashSnapshot? = null,
        usage: AiUsage? = null,
        roundUsage: AiUsage? = null,
        reasoningMs: Long = 0,
        generationMs: Long = 0,
        turnStreamMs: Long = -1,
    ) = AiChatMessage(
        id = id,
        role = role,
        content = content,
        reasoning = reasoning,
        streaming = streaming,
        stopped = stopped,
        images = images,
        files = files,
        imagePath = imagePath,
        imagePaths = imagePaths,
        toolName = toolName,
        toolArguments = toolArguments,
        navigation = navigation,
        navigationTitle = navigationTitle,
        capability = capability,
        flashId = flashId,
        flashSnapshot = flashSnapshot,
        usage = usage,
        roundUsage = roundUsage,
        reasoningMs = reasoningMs,
        generationMs = generationMs,
        turnStreamMs = turnStreamMs,
    )

    @Test
    fun `content growth does not change layout key`() {
        assertEquals(
            listOf(msg(content = "a")).aiStreamingLayoutKey(),
            listOf(msg(content = "ab")).aiStreamingLayoutKey(),
        )
    }

    @Test
    fun `reasoning growth does not change layout key`() {
        assertEquals(
            listOf(msg(reasoning = "x")).aiStreamingLayoutKey(),
            listOf(msg(reasoning = "xy")).aiStreamingLayoutKey(),
        )
    }

    @Test
    fun `new message changes layout key`() {
        assertNotEquals(
            listOf(msg(id = "u1", role = AiMessageRole.USER)).aiStreamingLayoutKey(),
            listOf(
                msg(id = "u1", role = AiMessageRole.USER),
                msg(id = "a1", role = AiMessageRole.ASSISTANT),
            ).aiStreamingLayoutKey(),
        )
    }

    @Test
    fun `streaming and stopped flags change layout key`() {
        assertNotEquals(
            listOf(msg(streaming = false)).aiStreamingLayoutKey(),
            listOf(msg(streaming = true)).aiStreamingLayoutKey(),
        )
        assertNotEquals(
            listOf(msg(stopped = false)).aiStreamingLayoutKey(),
            listOf(msg(stopped = true)).aiStreamingLayoutKey(),
        )
    }

    @Test
    fun `tool image paths change layout key`() {
        assertNotEquals(
            listOf(msg(imagePath = null)).aiStreamingLayoutKey(),
            listOf(msg(imagePath = "/a.png")).aiStreamingLayoutKey(),
        )
        assertNotEquals(
            listOf(msg(imagePaths = emptyList())).aiStreamingLayoutKey(),
            listOf(msg(imagePaths = listOf("/b.png"))).aiStreamingLayoutKey(),
        )
    }

    @Test
    fun `tool identity fields change layout key`() {
        assertNotEquals(
            listOf(msg(toolName = null)).aiStreamingLayoutKey(),
            listOf(msg(toolName = "list_modules")).aiStreamingLayoutKey(),
        )
        assertNotEquals(
            listOf(msg(toolArguments = "")).aiStreamingLayoutKey(),
            listOf(msg(toolArguments = "{}")).aiStreamingLayoutKey(),
        )
        assertNotEquals(
            listOf(msg(navigation = null)).aiStreamingLayoutKey(),
            listOf(msg(navigation = FakeNavigationTarget)).aiStreamingLayoutKey(),
        )
        assertNotEquals(
            listOf(msg(navigationTitle = null)).aiStreamingLayoutKey(),
            listOf(msg(navigationTitle = "设置")).aiStreamingLayoutKey(),
        )
        assertNotEquals(
            listOf(msg(capability = null)).aiStreamingLayoutKey(),
            listOf(msg(capability = AiCapability.ROOT)).aiStreamingLayoutKey(),
        )
        assertNotEquals(
            listOf(msg(flashId = null)).aiStreamingLayoutKey(),
            listOf(msg(flashId = "flash-1")).aiStreamingLayoutKey(),
        )
        assertNotEquals(
            listOf(msg(flashSnapshot = null)).aiStreamingLayoutKey(),
            listOf(msg(flashSnapshot = AiFlashSnapshot(id = "f1", phase = "done"))).aiStreamingLayoutKey(),
        )
    }

    @Test
    fun `usage and timings change layout key`() {
        assertNotEquals(
            listOf(msg(usage = null)).aiStreamingLayoutKey(),
            listOf(msg(usage = AiUsage(inputTokens = 1))).aiStreamingLayoutKey(),
        )
        assertNotEquals(
            listOf(msg(roundUsage = null)).aiStreamingLayoutKey(),
            listOf(msg(roundUsage = AiUsage(inputTokens = 2))).aiStreamingLayoutKey(),
        )
        assertNotEquals(
            listOf(msg(reasoningMs = 0)).aiStreamingLayoutKey(),
            listOf(msg(reasoningMs = 120)).aiStreamingLayoutKey(),
        )
        assertNotEquals(
            listOf(msg(generationMs = 0)).aiStreamingLayoutKey(),
            listOf(msg(generationMs = 800)).aiStreamingLayoutKey(),
        )
        assertNotEquals(
            listOf(msg(turnStreamMs = -1)).aiStreamingLayoutKey(),
            listOf(msg(turnStreamMs = 300)).aiStreamingLayoutKey(),
        )
    }

    @Test
    fun `images and files change layout key`() {
        assertNotEquals(
            listOf(msg(images = emptyList())).aiStreamingLayoutKey(),
            listOf(msg(images = listOf(AiImage("image/jpeg", "aW1n")))).aiStreamingLayoutKey(),
        )
        assertNotEquals(
            listOf(msg(files = emptyList())).aiStreamingLayoutKey(),
            listOf(msg(files = listOf(AiFileAttachment("a.zip", "application/zip", "aW1n")))).aiStreamingLayoutKey(),
        )
    }

    @Test
    fun `send and reset to tail restore following state`() {
        val pin = AiChatScrollAnchorState(followReply = false)
        pin.updateAtBottom(false)
        pin.onSendStarted("u1")
        assertTrue("置顶发送后应重新跟随新锚点，不能沿用上滑状态", pin.atBottom)
        pin.updateAtBottom(false)
        pin.resetToTail(animate = true)
        assertTrue("点回到底部后应立即隐藏按钮并恢复跟随", pin.atBottom)

        val follow = AiChatScrollAnchorState(followReply = true)
        follow.updateAtBottom(false)
        follow.onSendStarted("u1")
        assertTrue("跟随模式发送后应恢复跟随", follow.atBottom)
        assertTrue("跟随模式发送落位前也要挡住键盘滚动，避免收起键盘打断落位", follow.scrollPending)
        assertFalse(follow.allowsImeScroll(-100))
    }

    @Test
    fun `ime scroll is blocked while pending and when pinned on keyboard hide`() {
        val anchor = AiChatScrollAnchorState(followReply = false)
        assertTrue("未在落位时允许键盘弹出补滚", anchor.allowsImeScroll(200))
        anchor.onSendStarted("u1")
        assertFalse("置顶落位过程中不跟随键盘滚动", anchor.allowsImeScroll(200))
        assertFalse("置顶落位过程中不跟随键盘收起滚动", anchor.allowsImeScroll(-200))
        anchor.scrollPending = false
        anchor.pinned = true
        assertTrue("置顶后弹出键盘照常上滚让末尾露出", anchor.allowsImeScroll(200))
        assertFalse("置顶后收起键盘不回滚，避免把锚点挤下去", anchor.allowsImeScroll(-200))
    }

    @Test
    fun `ime scroll does not run while reading history in follow mode`() {
        val follow = AiChatScrollAnchorState(followReply = true)
        follow.updateAtBottom(false)
        assertFalse("跟随模式上滑看历史时弹出键盘不应把阅读位置顶走", follow.allowsImeScroll(200))
        assertFalse("跟随模式上滑看历史时收起键盘不应把阅读位置拉走", follow.allowsImeScroll(-200))
        follow.updateAtBottom(true)
        assertTrue("回到末尾后弹出键盘应继续补滚", follow.allowsImeScroll(200))
        assertTrue("回到末尾后收起键盘应继续补滚", follow.allowsImeScroll(-200))
    }

    @Test
    fun `structurally different keys are unequal without hash collision`() {
        // 旧的 31 倍增哈希可能把不同字段排列折成同一个 Int；结构化键按字段逐一比较，
        // 只要任一结构性字段不同就一定不相等。
        val left = listOf(
            msg(id = "t1", role = AiMessageRole.TOOL, toolName = "shell", imagePath = "/x.png"),
        )
        val right = listOf(
            msg(id = "t1", role = AiMessageRole.TOOL, toolName = "shell", imagePath = "/y.png"),
        )
        assertNotEquals(left.aiStreamingLayoutKey(), right.aiStreamingLayoutKey())
    }
}
