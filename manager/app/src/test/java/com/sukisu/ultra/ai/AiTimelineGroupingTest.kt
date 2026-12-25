package com.sukisu.ultra.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 思维块分组与 part 顺序的纯 JVM 测试。
 *
 * 口径对照 rikkahub 的 groupMessageParts：
 * - 连续 Reasoning/Tool 合并进同一思维块；
 * - 非空正文打断思维块并开启 Content 块，下一条思考/工具再开新的思维块；
 * - 空白正文忽略，不打断思维块；
 * - 旧会话没有 parts 时按「思考→正文」兼容推导；
 * - 流式交错增量按事件顺序写入 parts。
 */
class AiTimelineGroupingTest {

    private fun textPart(text: String) = AiMessagePart.Text(text)
    private fun reasoningPart(text: String) = AiMessagePart.Reasoning(text)

    private fun assistant(
        id: String,
        parts: List<AiMessagePart>,
        streaming: Boolean = false,
        startedAt: Long = 0L,
        finishedAt: Long = 0L,
        reasoningMs: Long = 0L,
        turnId: String = "turn",
    ) = AiChatMessage(
        id = id,
        role = AiMessageRole.ASSISTANT,
        content = parts.filterIsInstance<AiMessagePart.Text>().joinToString("") { it.text },
        reasoning = parts.filterIsInstance<AiMessagePart.Reasoning>().joinToString("") { it.text },
        reasoningMs = reasoningMs,
        streaming = streaming,
        turnId = turnId,
        startedAt = startedAt,
        finishedAt = finishedAt,
        parts = parts,
    )

    private fun tool(id: String, streaming: Boolean = false, turnId: String = "turn") = AiChatMessage(
        id = id,
        role = AiMessageRole.TOOL,
        content = "done",
        streaming = streaming,
        toolName = "tool_$id",
        turnId = turnId,
    )

    private fun AiTurnBlock.Thinking.stepKeys() = steps.map { it.key }
    private fun AiTurnBlock.Thinking.reasoningTexts() =
        steps.filterIsInstance<AiThinkingStep.Reasoning>().map { it.text }
    private fun AiTurnBlock.Thinking.toolIds() =
        steps.filterIsInstance<AiThinkingStep.Tool>().map { it.message.id }

    @Test
    fun `groups multi-round thinking tool and content in original event order`() {
        val messages = listOf(
            assistant(
                "a1",
                listOf(reasoningPart("r1"), textPart("正文1")),
            ),
            tool("t1"),
            assistant(
                "a2",
                listOf(reasoningPart("r2"), textPart("正文2")),
            ),
            tool("t2"),
            assistant(
                "a3",
                listOf(reasoningPart("r3"), textPart("正文3")),
            ),
        )

        val blocks = buildAiTurnBlocks(messages)

        assertEquals(6, blocks.size)
        assertEquals(
            listOf(
                AiTurnBlock.Thinking::class,
                AiTurnBlock.Content::class,
                AiTurnBlock.Thinking::class,
                AiTurnBlock.Content::class,
                AiTurnBlock.Thinking::class,
                AiTurnBlock.Content::class,
            ),
            blocks.map { it::class },
        )

        val think1 = blocks[0] as AiTurnBlock.Thinking
        assertEquals(listOf("r1"), think1.reasoningTexts())
        assertEquals("正文1", (blocks[1] as AiTurnBlock.Content).text)

        val think2 = blocks[2] as AiTurnBlock.Thinking
        assertEquals(listOf("t1"), think2.toolIds())
        assertEquals(listOf("r2"), think2.reasoningTexts())
        assertEquals("正文2", (blocks[3] as AiTurnBlock.Content).text)

        val think3 = blocks[4] as AiTurnBlock.Thinking
        assertEquals(listOf("t2"), think3.toolIds())
        assertEquals(listOf("r3"), think3.reasoningTexts())
        assertEquals("正文3", (blocks[5] as AiTurnBlock.Content).text)
    }

    @Test
    fun `empty text does not break thinking block and consecutive steps merge`() {
        val messages = listOf(
            assistant(
                "a1",
                listOf(reasoningPart("r1"), textPart(""), reasoningPart("r2")),
            ),
            tool("t1"),
            assistant(
                "a2",
                listOf(reasoningPart("r3"), textPart("   "), textPart("最终回答")),
                streaming = true,
            ),
        )

        val blocks = buildAiTurnBlocks(messages)

        assertEquals(2, blocks.size)
        val thinking = blocks[0] as AiTurnBlock.Thinking
        assertEquals(listOf("r1", "r2", "r3"), thinking.reasoningTexts())
        assertEquals(listOf("t1"), thinking.toolIds())
        assertEquals(listOf("a1:reasoning:0", "a1:reasoning:2", "tool:t1", "a2:reasoning:0"), thinking.stepKeys())

        val content = blocks[1] as AiTurnBlock.Content
        assertEquals("最终回答", content.text)
        assertTrue(content.streaming)
    }

    @Test
    fun `pure tool message forms its own thinking block`() {
        val toolOnly = tool("t1")
        val blocks = buildAiTurnBlocks(listOf(toolOnly))

        val thinking = blocks.single() as AiTurnBlock.Thinking
        assertEquals(listOf("t1"), thinking.toolIds())
        assertTrue(thinking.reasoningTexts().isEmpty())
        assertFalse(thinking.steps.single().live)
    }

    @Test
    fun `multiple content parts keep their own order and boundaries`() {
        val messages = listOf(
            assistant(
                "a1",
                listOf(reasoningPart("r1"), textPart("第一段"), textPart("第二段")),
            ),
        )
        val blocks = buildAiTurnBlocks(messages)

        assertEquals(3, blocks.size)
        assertEquals(listOf("第一段", "第二段"), blocks.filterIsInstance<AiTurnBlock.Content>().map { it.text })
        assertFalse((blocks[1] as AiTurnBlock.Content).streaming)
        assertFalse((blocks[2] as AiTurnBlock.Content).streaming)
    }

    @Test
    fun `legacy messages without parts derive reasoning before content`() {
        val messages = listOf(
            AiChatMessage(
                id = "a1",
                role = AiMessageRole.ASSISTANT,
                content = "旧正文1",
                reasoning = "旧思考1",
                reasoningMs = 420,
                turnId = "turn",
            ),
            tool("t1"),
            AiChatMessage(
                id = "a2",
                role = AiMessageRole.ASSISTANT,
                content = "旧正文2",
                reasoning = "旧思考2",
                reasoningMs = 300,
                turnId = "turn",
            ),
        )

        val blocks = buildAiTurnBlocks(messages)

        assertEquals(4, blocks.size)
        assertTrue(blocks[0] is AiTurnBlock.Thinking)
        assertEquals(listOf("旧思考1"), (blocks[0] as AiTurnBlock.Thinking).reasoningTexts())
        assertEquals(420L, (blocks[0] as AiTurnBlock.Thinking).steps.single().let { (it as AiThinkingStep.Reasoning).reasoningMs })

        assertEquals("旧正文1", (blocks[1] as AiTurnBlock.Content).text)

        val secondThinking = blocks[2] as AiTurnBlock.Thinking
        assertEquals(listOf("t1"), secondThinking.toolIds())
        assertEquals(listOf("旧思考2"), secondThinking.reasoningTexts())
        assertEquals("旧正文2", (blocks[3] as AiTurnBlock.Content).text)
    }

    @Test
    fun `streaming reasoning is live only while it is the active last part`() {
        val reasoningOnly = assistant(
            "a1",
            listOf(reasoningPart("r1")),
            streaming = true,
            startedAt = 100L,
        )
        val liveStep = (buildAiTurnBlocks(listOf(reasoningOnly)).single() as AiTurnBlock.Thinking)
            .steps.single() as AiThinkingStep.Reasoning
        assertTrue(liveStep.live)

        // 正文分段已经出现：思考不再是 live，正文块才是流式块。
        val withContent = reasoningOnly.copy(
            parts = listOf(reasoningPart("r1"), textPart("正文")),
            content = "正文",
        )
        val blocksWithContent = buildAiTurnBlocks(listOf(withContent))
        assertFalse((blocksWithContent[0] as AiTurnBlock.Thinking).steps.single().let { (it as AiThinkingStep.Reasoning).live })
        assertTrue((blocksWithContent[1] as AiTurnBlock.Content).streaming)

        // 等待审批期间思考不应继续流光。
        val paused = assistant("a2", listOf(reasoningPart("r2")), streaming = true, startedAt = 100L)
        val pendingTool = tool("t1", streaming = true)
        val pausedBlocks = buildAiTurnBlocks(listOf(paused, pendingTool), pendingApproval = true)
        assertFalse((pausedBlocks.single() as AiTurnBlock.Thinking).steps.first().let { (it as AiThinkingStep.Reasoning).live })

        // 已结算（finishedAt > 0）后不再 live。
        val settled = reasoningOnly.copy(finishedAt = 200L)
        val settledStep = (buildAiTurnBlocks(listOf(settled)).single() as AiTurnBlock.Thinking)
            .steps.single() as AiThinkingStep.Reasoning
        assertFalse(settledStep.live)
    }

    @Test
    fun `append helpers preserve interleaved part order and merge adjacent chunks`() {
        var parts = emptyList<AiMessagePart>()
        parts = appendReasoningPart(parts, "思考A", now = 110L, fallbackStartedAt = 100L)
        parts = appendReasoningPart(parts, "续写", now = 130L, fallbackStartedAt = 100L)
        parts = appendTextPart(parts, "正文A")
        parts = appendTextPart(parts, "续写")
        parts = appendReasoningPart(parts, "思考B", now = 200L)
        parts = appendTextPart(parts, "正文B")

        assertEquals(4, parts.size)
        val first = parts[0] as AiMessagePart.Reasoning
        assertEquals("思考A续写", first.text)
        assertEquals(100L, first.startedAt)
        assertEquals(130L, first.finishedAt)
        assertEquals(AiMessagePart.Text("正文A续写"), parts[1])
        val second = parts[2] as AiMessagePart.Reasoning
        assertEquals("思考B", second.text)
        assertEquals(200L, second.startedAt)
        assertEquals(200L, second.finishedAt)
        assertEquals(AiMessagePart.Text("正文B"), parts[3])
    }

    @Test
    fun `apply reasoning meta fills timing for single and multiple reasoning parts`() {
        val single = applyReasoningMetaToParts(
            parts = listOf(AiMessagePart.Reasoning("only")),
            reasoningMs = 680L,
            startedAt = 1000L,
            finishedAt = 1680L,
        ).single() as AiMessagePart.Reasoning
        assertEquals(680L, single.reasoningMs)
        assertEquals(1000L, single.startedAt)
        assertEquals(1680L, single.finishedAt)

        val multi = applyReasoningMetaToParts(
            parts = listOf(
                AiMessagePart.Reasoning("first", startedAt = 100L, finishedAt = 400L),
                AiMessagePart.Text("mid"),
                AiMessagePart.Reasoning("second", startedAt = 900L, finishedAt = 1250L),
            ),
            reasoningMs = 650L,
            startedAt = 100L,
            finishedAt = 1250L,
        ).filterIsInstance<AiMessagePart.Reasoning>()
        assertEquals(listOf(300L, 350L), multi.map { it.reasoningMs })
        assertEquals(listOf(100L, 900L), multi.map { it.startedAt })
        assertEquals(listOf(400L, 1250L), multi.map { it.finishedAt })

        val noReasoning = listOf(AiMessagePart.Text("plain"))
        assertEquals(noReasoning, applyReasoningMetaToParts(noReasoning, 500L, 1L, 501L))
        assertEquals(emptyList<AiMessagePart>(), applyReasoningMetaToParts(emptyList(), 500L, 1L, 501L))
    }

    @Test
    fun `card placement defaults to after_text and tolerates unknown values`() {
        assertEquals(AiCardPlacement.AFTER_TEXT, parseAiCardPlacement("{}"))
        assertEquals(AiCardPlacement.AFTER_TEXT, parseAiCardPlacement("not json"))
        assertEquals(AiCardPlacement.AFTER_TEXT, parseAiCardPlacement("{\"placement\":\"bogus\"}"))
        assertEquals(AiCardPlacement.AFTER_TEXT, parseAiCardPlacement("{\"placement\":\"after_text\"}"))
        assertEquals(AiCardPlacement.BEFORE_TEXT, parseAiCardPlacement("{\"placement\":\"before_text\"}"))
        // 宽容解析：大写/前后空格也识别；非字符串（数字/对象）回落默认。
        assertEquals(AiCardPlacement.BEFORE_TEXT, parseAiCardPlacement("{\"placement\":\" Before_Text \"}"))
        assertEquals(AiCardPlacement.AFTER_TEXT, parseAiCardPlacement("{\"placement\":123}"))
        assertEquals(AiCardPlacement.AFTER_TEXT, AiCardPlacement.parse(null))
    }

    @Test
    fun `buildAiTurnView collects only after_text tool cards for the reply bottom`() {
        fun nav(id: String, placement: AiCardPlacement): AiChatMessage = AiChatMessage(
            id = id,
            role = AiMessageRole.TOOL,
            content = "done",
            toolName = "search_app_help",
            turnId = "turn",
            cardPlacement = placement,
            navigation = object : com.sukisu.ultra.ai.api.AiNavigationTarget {},
            navigationTitle = "App help · topic",
        )
        val after = nav("t-after", AiCardPlacement.AFTER_TEXT)
        val before = nav("t-before", AiCardPlacement.BEFORE_TEXT)
        // 没有卡片附加区的工具消息不进底部卡片列表，避免占位/生成空 key。
        val plain = tool("t-plain").copy(turnId = "turn")
        val answer = assistant("a1", listOf(textPart("最终回答")))
        val turn = buildAiTurnView(listOf(after, before, plain, answer))

        // 思维块仍按原始工具顺序保留所有步骤，卡片只是从渲染层抽到底部，不改变步骤记录。
        val thinking = turn.blocks.first() as AiTurnBlock.Thinking
        assertEquals(listOf("t-after", "t-before", "t-plain"), thinking.toolIds())
        assertEquals("最终回答", (turn.blocks.last() as AiTurnBlock.Content).text)
        assertEquals(listOf("t-after"), turn.trailingCards.map { it.id })
        assertFalse(turn.trailingCards.any { it.id == "t-before" })
        assertFalse(turn.trailingCards.any { it.id == "t-plain" })
    }

    @Test
    fun `persisted history keeps tool card placement for restore`() {
        val messages = listOf(
            AiChatMessage(
                id = "t1",
                role = AiMessageRole.TOOL,
                content = "done",
                toolName = "search_app_help",
                turnId = "turn",
                cardPlacement = AiCardPlacement.BEFORE_TEXT,
            ),
            AiChatMessage(
                id = "t2",
                role = AiMessageRole.TOOL,
                content = "done",
                toolName = "search_app_help",
                turnId = "turn",
            ),
        )
        val turns = buildPersistedHistory(messages).map { it.first }
        assertEquals("before_text", turns[0].cardPlacement)
        assertEquals("after_text", turns[1].cardPlacement)
        assertEquals(AiCardPlacement.BEFORE_TEXT, AiCardPlacement.parse(turns[0].cardPlacement))
        // 旧会话没有 cardPlacement 字段时按默认 after_text 处理。
        assertEquals(AiCardPlacement.AFTER_TEXT, AiCardPlacement.parse(null))
    }

    @Test
    fun `persisted history stores assistant order and synthesizes legacy parts`() {
        val orderedParts = listOf(
            textPart("先正文"),
            reasoningPart("后思考"),
            textPart("再正文"),
        )
        val messages = listOf(
            AiChatMessage("u1", AiMessageRole.USER, "问"),
            assistant("a1", orderedParts),
            tool("t1"),
            AiChatMessage(
                id = "a2",
                role = AiMessageRole.ASSISTANT,
                content = "旧正文",
                reasoning = "旧思考",
                reasoningMs = 500L,
            ),
        )

        val turns = buildPersistedHistory(messages).map { it.first }

        assertEquals(4, turns.size)
        assertEquals(orderedParts, turns[1].parts)
        assertTrue(turns[2].parts.isEmpty())
        assertEquals(
            listOf(
                AiMessagePart.Reasoning(
                    text = "旧思考",
                    reasoningMs = 500L,
                    startedAt = 0L,
                    finishedAt = 0L,
                ),
                AiMessagePart.Text("旧正文"),
            ),
            turns[3].parts,
        )
    }
}