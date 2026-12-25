package com.sukisu.ultra.ai

import com.sukisu.ultra.ai.host.ManagerAiTarget
import com.sukisu.ultra.ui.component.bottombar.BottomBarDestination
import com.sukisu.ultra.ui.navigation3.Route
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** UI 卡片任意位置标记、分组、历史持久化与旧会话兜底恢复的纯单测。 */
class AiCardMarkersTest {

    @Test
    fun `sanitize card id keeps safe chars and falls back when blank`() {
        assertEquals("call_1-A", sanitizeUiCardId(" call_1-A "))
        assertEquals("call1", sanitizeUiCardId("call[1]"))
        assertEquals("card_msg1", sanitizeUiCardId("  ", "msg1"))
        assertEquals("card_ui", sanitizeUiCardId(null, "  "))
        assertEquals(80, sanitizeUiCardId("a".repeat(120)).length)
    }

    @Test
    fun `strip markers removes complete and hides partial streaming markers`() {
        val text = "第一段 [[ui_card:call_1]] 第二段"
        assertEquals("第一段  第二段", stripAiCardMarkers(text))
        assertEquals(listOf("call_1", "call_2"), extractAiCardMarkerIds("[[ui_card:call_1]]x[[ui_card:call_2]]"))

        assertEquals("正文", stripTrailingPartialCardMarker("正文[[ui_card:call_1"))
        assertEquals("正文[[ui_c", stripTrailingPartialCardMarker("正文[[ui_c"))
        assertEquals("正文[[", stripTrailingPartialCardMarker("正文[["))
        assertEquals("正文", stripTrailingPartialCardMarker("正文[[ui_card:call_1]]"))
        // 普通双括号或已闭合标记后的内容不能被误删。
        assertEquals("abc [[note]]", stripTrailingPartialCardMarker("abc [[note]]"))
        assertEquals("abc [[note", stripTrailingPartialCardMarker("abc [[note"))
    }

    private fun assistantWithText(vararg texts: String): AiChatMessage = AiChatMessage(
        id = "a1",
        role = AiMessageRole.ASSISTANT,
        content = texts.joinToString("\n"),
        parts = texts.map { AiMessagePart.Text(it) },
    )

    private fun navTool(cardId: String, placement: AiCardPlacement = AiCardPlacement.AFTER_TEXT): AiChatMessage =
        AiChatMessage(
            id = "t1",
            role = AiMessageRole.TOOL,
            content = "tool_card_action",
            toolName = HelpToolGroup.SEARCH_APP_HELP,
            cardId = cardId,
            cardPlacement = placement,
            navigation = ManagerAiTarget.Tab(BottomBarDestination.Module),
            navigationTitle = "应用使用帮助 · 已安装模块管理",
        )

    @Test
    fun `marker places card between paragraphs and hides marker`() {
        val view = buildAiTurnView(
            listOf(
                assistantWithText("第一段\n\n[[ui_card:call_1]]\n\n第二段"),
                navTool("call_1"),
            ),
        )
        assertTrue(view.placedCardIds.contains("call_1"))
        assertTrue(view.trailingCards.isEmpty())
        val segments = view.contentSegments.values.first()
        assertEquals(3, segments.size)
        assertTrue(segments[0] is AiContentSegment.Markdown)
        assertEquals("第一段", (segments[0] as AiContentSegment.Markdown).text)
        assertTrue(segments[1] is AiContentSegment.Cards)
        assertEquals("call_1", (segments[1] as AiContentSegment.Cards).group.cardId)
        assertEquals("第二段", (segments[2] as AiContentSegment.Markdown).text)
        assertFalse(segments.joinToString { (it as? AiContentSegment.Markdown)?.text.orEmpty() }.contains("[[ui_card:"))
    }

    @Test
    fun `duplicate and unknown markers are stripped without losing card`() {
        val view = buildAiTurnView(
            listOf(
                assistantWithText("开头\n[[ui_card:missing]]\n[[ui_card:call_1]]\n中间\n[[ui_card:call_1]]\n结尾"),
                navTool("call_1"),
            ),
        )
        val segments = view.contentSegments.values.first()
        // 文本不会被标记切成碎片；卡片只出现一次。
        assertEquals(1, segments.count { it is AiContentSegment.Cards })
        assertTrue(segments.filterIsInstance<AiContentSegment.Markdown>().none { it.text.contains("[[ui_card:") })
        assertTrue(view.placedCardIds.contains("call_1"))
        assertTrue(view.trailingCards.isEmpty())
    }

    @Test
    fun `unmarked card falls back to trailing bottom once per card id`() {
        val imageFollowUp = AiChatMessage(
            id = "t2",
            role = AiMessageRole.TOOL,
            content = "images",
            toolName = HelpToolGroup.SEARCH_APP_HELP,
            cardId = "call_1",
            imagePaths = listOf("/cache/a.webp"),
        )
        val view = buildAiTurnView(
            listOf(
                assistantWithText("正文没有标记"),
                navTool("call_1"),
                imageFollowUp,
            ),
        )
        assertTrue(view.placedCardIds.isEmpty())
        assertEquals(listOf("call_1"), view.trailingCardGroups.map { it.cardId })
        assertEquals(listOf("t1", "t2"), view.trailingCardGroups.single().messages.map { it.id })
    }

    @Test
    fun `before_text card with marker is placed and without marker stays legacy`() {
        val placed = buildAiTurnView(
            listOf(assistantWithText("正文\n[[ui_card:call_1]]\n尾部"), navTool("call_1", AiCardPlacement.BEFORE_TEXT)),
        )
        assertTrue(placed.placedCardIds.contains("call_1"))
        assertTrue(placed.trailingCards.isEmpty())

        val legacy = buildAiTurnView(
            listOf(assistantWithText("正文没有标记"), navTool("call_1", AiCardPlacement.BEFORE_TEXT)),
        )
        assertTrue(legacy.placedCardIds.isEmpty())
        assertTrue(legacy.trailingCards.isEmpty())
    }

    @Test
    fun `persisted history keeps card id navigation capability and title`() {
        val message = navTool("call_1").copy(
            navigationTitle = "前往模块",
            capability = AiCapability.MODULE_DATA,
        )
        val turn = buildPersistedHistory(listOf(message)).single().first
        assertEquals("call_1", turn.cardId)
        assertEquals("前往模块", turn.navigationTitle)
        assertEquals("MODULE_DATA", turn.capability)
        assertEquals("tab", turn.navigation?.kind)
        assertEquals(BottomBarDestination.Module.name, turn.navigation?.destination)

        val restored = restoreAiNavigation(turn.navigation)
        assertTrue(restored is ManagerAiTarget.Tab)
        assertEquals(BottomBarDestination.Module, (restored as ManagerAiTarget.Tab).destination)
    }

    @Test
    fun `navigation snapshot roundtrips push route and tab`() {
        val push: com.sukisu.ultra.ai.api.AiNavigationTarget = ManagerAiTarget.Push(Route.AppHelp())
        val restoredPush = restoreAiNavigation(snapshotAiNavigation(push))
        assertTrue(restoredPush is ManagerAiTarget.Push)
        assertEquals(Route.AppHelp(), (restoredPush as ManagerAiTarget.Push).route)

        val tab = ManagerAiTarget.Tab(BottomBarDestination.SuperUser, section = "su")
        val restoredTab = restoreAiNavigation(snapshotAiNavigation(tab))
        assertEquals(tab, restoredTab)
    }

    @Test
    fun `legacy search_app_help text recovers clickable navigation card`() {
        val zh = "tool_card_action: 工具卡已挂载可点击按钮「前往 应用使用帮助 · 已安装模块管理」→ page:module（打开页面）"
        val recovered = recoverLegacyHelpNavigation(HelpToolGroup.SEARCH_APP_HELP, zh, null)
        assertNotNull(recovered)
        assertTrue(recovered!!.first is ManagerAiTarget.Tab)
        assertEquals(BottomBarDestination.Module, (recovered.first as ManagerAiTarget.Tab).destination)
        assertEquals("应用使用帮助 · 已安装模块管理", recovered.second)

        val en = "The tool card has a clickable button \"Go to App help · Manage installed modules\" → page:module"
        assertEquals(
            "App help · Manage installed modules",
            recoverLegacyHelpNavigation(HelpToolGroup.SEARCH_APP_HELP, en, null)?.second,
        )
        assertEquals(null, recoverLegacyHelpNavigation(HelpToolGroup.SEARCH_APP_HELP, "没有动作", null))
        assertEquals(null, recoverLegacyHelpNavigation("other_tool", zh, null))
    }

    @Test
    fun `share markdown strips card markers but keeps reply text`() {
        val messages = listOf(
            AiChatMessage(id = "u1", role = AiMessageRole.USER, content = "怎么卸载模块"),
            assistantWithText("在模块卡片上点卸载。\n[[ui_card:call_1]]\n长按可查看模块信息。"),
        )
        val md = buildShareMarkdown(
            title = "会话",
            exportedAtMillis = 1L,
            messages = messages,
            targetMessageId = "a1",
            settings = AiShareSettings(),
        )
        assertTrue(md.contains("在模块卡片上点卸载。"))
        assertTrue(md.contains("长按可查看模块信息。"))
        assertFalse(md.contains("[[ui_card:"))
    }
}