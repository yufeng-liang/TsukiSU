package com.sukisu.ultra.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

/**
 * 会话 Markdown 导出的纯函数测试。
 *
 * 覆盖：标题/导出时间、角色顺序、思考与正文交错、旧字段无 parts 兼容、关闭思考开关、
 * 工具摘要、附件引用且不写 base64、安全文件名与标题换行处理。
 */
class AiConversationExportTest {

    private companion object {
        // 2026-12-23 08:00:00 UTC，断言只核对日期格式与年份，不绑定具体时区。
        const val FIXED_MILLIS = 1_766_505_600_000L
    }

    @Test
    fun `blank title falls back to default and markdown carries export time`() {
        val md = buildConversationMarkdown(
            title = "",
            exportedAtMillis = FIXED_MILLIS,
            messages = emptyList(),
        )
        assertTrue(md.startsWith("# AI 对话"))
        assertTrue(md.contains("导出于 "))
        val formatted = formatExportTime(FIXED_MILLIS, ZoneId.systemDefault())
        assertTrue(md.contains(formatted))
    }

    @Test
    fun `user assistant tool error sections render in message order`() {
        val messages = listOf(
            AiChatMessage(
                id = "u1",
                role = AiMessageRole.USER,
                content = "你好",
            ),
            AiChatMessage(
                id = "a1",
                role = AiMessageRole.ASSISTANT,
                content = "",
                parts = listOf(
                    AiMessagePart.Reasoning(text = "先想一下"),
                    AiMessagePart.Text(text = "这是回答"),
                ),
            ),
            AiChatMessage(
                id = "t1",
                role = AiMessageRole.TOOL,
                content = "命令执行成功",
                toolName = "run_shell",
                toolArguments = "{\"cmd\":\"ls\"}",
            ),
            AiChatMessage(
                id = "e1",
                role = AiMessageRole.ERROR,
                content = "连接中断",
            ),
        )

        val md = buildConversationMarkdown("会话", FIXED_MILLIS, messages)

        val user = md.indexOf("## 用户")
        val thinking = md.indexOf("### 思考过程")
        val reply = md.indexOf("### 回复")
        val tool = md.indexOf("### 工具调用：run_shell")
        val error = md.indexOf("## 错误")
        assertTrue(user in 0..thinking)
        assertTrue(thinking in 0..reply)
        assertTrue(reply in 0..tool)
        assertTrue(tool in 0..error)

        assertTrue(md.contains("你好"))
        assertTrue(md.contains("先想一下"))
        assertTrue(md.contains("这是回答"))
        assertTrue(md.contains("命令执行成功"))
        assertTrue(md.contains("连接中断"))
    }

    @Test
    fun `legacy message without parts falls back to reasoning and content once`() {
        // 旧历史：没有 parts，靠 message 级 reasoning + content 还原「思考在前、正文在后」。
        val message = AiChatMessage(
            id = "old1",
            role = AiMessageRole.ASSISTANT,
            content = "旧版正文",
            reasoning = "旧版思考",
        )

        val md = buildConversationMarkdown("旧会话", FIXED_MILLIS, listOf(message))

        assertTrue(md.contains("### 思考过程"))
        assertTrue(md.contains("旧版思考"))
        assertTrue(md.contains("### 回复"))
        assertTrue(md.contains("旧版正文"))
        // 正文不能因为 parts 回退被重复写两遍。
        assertEquals(1, md.split("旧版正文").size - 1)
    }

    @Test
    fun `includeThinking false omits reasoning but keeps reply`() {
        val message = AiChatMessage(
            id = "a1",
            role = AiMessageRole.ASSISTANT,
            content = "",
            parts = listOf(
                AiMessagePart.Reasoning(text = "私密思考过程"),
                AiMessagePart.Text(text = "对外回答"),
            ),
        )

        val md = buildConversationMarkdown(
            title = "会话",
            exportedAtMillis = FIXED_MILLIS,
            messages = listOf(message),
            options = AiExportOptions(includeThinking = false),
        )

        assertFalse(md.contains("思考过程"))
        assertFalse(md.contains("私密思考过程"))
        assertTrue(md.contains("对外回答"))
    }

    @Test
    fun `tool arguments and result are truncated summaries`() {
        val longArgs = "{\"cmd\":\"" + "x".repeat(DETAIL_TRUNCATE_LIMIT + 1000) + "\"}"
        val longResult = "y".repeat(DETAIL_TRUNCATE_LIMIT + 1000)
        val message = AiChatMessage(
            id = "t1",
            role = AiMessageRole.TOOL,
            content = longResult,
            toolName = "run_shell",
            toolArguments = longArgs,
        )

        val md = buildConversationMarkdown("会话", FIXED_MILLIS, listOf(message))

        assertTrue(md.contains("工具调用：run_shell"))
        assertTrue(md.contains("参数："))
        assertTrue(md.contains("结果："))
        assertTrue(md.contains("已截断"))
        assertFalse(md.contains(longResult))
        assertFalse(md.contains(longArgs))
    }

    @Test
    fun `body and tool detail limits are relaxed and only cut past the new caps`() {
        val bodyWithin = "正".repeat(BODY_TRUNCATE_LIMIT - 100)
        val detailWithin = "工".repeat(DETAIL_TRUNCATE_LIMIT - 100)
        val under = AiChatMessage(
            id = "a0",
            role = AiMessageRole.ASSISTANT,
            content = bodyWithin,
        )
        val underTool = AiChatMessage(
            id = "t0",
            role = AiMessageRole.TOOL,
            content = detailWithin,
            toolName = "run_shell",
            toolArguments = detailWithin,
        )

        val underMd = buildConversationMarkdown("会话", FIXED_MILLIS, listOf(under, underTool))
        assertTrue(underMd.contains(bodyWithin))
        assertTrue(underMd.contains(detailWithin))
        assertFalse(underMd.contains("内容过长已截断"))

        val overBody = "超".repeat(BODY_TRUNCATE_LIMIT + 500)
        val overDetail = "详".repeat(DETAIL_TRUNCATE_LIMIT + 500)
        val over = AiChatMessage(id = "a1", role = AiMessageRole.ASSISTANT, content = overBody)
        val overTool = AiChatMessage(
            id = "t1",
            role = AiMessageRole.TOOL,
            content = overDetail,
            toolName = "run_shell",
            toolArguments = overDetail,
        )

        val overMd = buildConversationMarkdown("会话", FIXED_MILLIS, listOf(over, overTool))
        assertFalse(overMd.contains(overBody))
        assertFalse(overMd.contains(overDetail))
        assertTrue(overMd.contains("超".repeat(BODY_TRUNCATE_LIMIT) + "\n…（内容过长已截断）"))
        assertTrue(overMd.contains("详".repeat(DETAIL_TRUNCATE_LIMIT) + "\n…（内容过长已截断）"))
    }

    @Test
    fun `markdown export is hard capped with notice and footer kept`() {
        val messages = (1..12).map { index ->
            AiChatMessage(
                id = "a$index",
                role = AiMessageRole.ASSISTANT,
                content = "长".repeat(BODY_TRUNCATE_LIMIT),
            )
        }

        val md = buildConversationMarkdown("超长会话", FIXED_MILLIS, messages)

        assertTrue("total chars=${md.length}", md.length <= MAX_EXPORT_TOTAL_CHARS)
        assertTrue(md.contains("导出内容过长，后续已截断"))
        assertTrue(md.endsWith("由 TsukiSU AI 助手导出。\n"))
    }

    @Test
    fun `includeToolDetails false keeps tool name only`() {
        val message = AiChatMessage(
            id = "t1",
            role = AiMessageRole.TOOL,
            content = "敏感结果",
            toolName = "run_shell",
            toolArguments = "{}",
        )

        val md = buildConversationMarkdown(
            title = "会话",
            exportedAtMillis = FIXED_MILLIS,
            messages = listOf(message),
            options = AiExportOptions(includeToolDetails = false),
        )

        assertTrue(md.contains("工具调用：run_shell"))
        assertFalse(md.contains("敏感结果"))
        assertFalse(md.contains("参数："))
    }

    @Test
    fun `user attachments list count name and size but never base64`() {
        val secretBase64 = "QUJDREVGR0hJSktMTU5PUA=="
        val message = AiChatMessage(
            id = "u1",
            role = AiMessageRole.USER,
            content = "看附件",
            images = listOf(AiImage("image/jpeg", secretBase64)),
            files = listOf(AiFileAttachment("notes.txt", "text/plain", secretBase64, 1234)),
        )

        val md = buildConversationMarkdown("会话", FIXED_MILLIS, listOf(message))

        assertTrue(md.contains("1 张图片"))
        assertTrue(md.contains("notes.txt"))
        assertTrue(md.contains("1234 字节"))
        assertFalse(md.contains(secretBase64))
    }

    @Test
    fun `safe filename strips illegal characters and limits length`() {
        val raw = "a/b:c*d?e\"f<g>h|i"
        val name = safeExportFileName(raw, FIXED_MILLIS)
        listOf("\\", "/", ":", "*", "?", "\"", "<", ">", "|").forEach { forbidden ->
            assertFalse("illegal char $forbidden in $name", name.contains(forbidden))
        }
        assertTrue(name.length <= 80)

        val longTitle = "字".repeat(120)
        val longName = safeExportFileName(longTitle, FIXED_MILLIS)
        assertTrue(longName.length <= 80)

        val blankName = safeExportFileName("   ", FIXED_MILLIS)
        assertTrue(blankName.startsWith("ai-chat-"))
    }

    @Test
    fun `share settings defaults match fixed product defaults`() {
        val defaults = AiShareSettings()
        assertEquals(AiShareScope.CURRENT_MESSAGE, defaults.scope)
        assertEquals(AiShareFormat.IMAGE, defaults.format)
        assertFalse(defaults.darkTheme)
        assertTrue(defaults.includeUser)
        assertFalse(defaults.includeThinkingTools)
    }

    @Test
    fun `share messages current scope carries previous user and turn tools only`() {
        val messages = listOf(
            AiChatMessage(id = "u1", role = AiMessageRole.USER, content = "旧提问"),
            AiChatMessage(id = "a1", role = AiMessageRole.ASSISTANT, content = "旧回答"),
            AiChatMessage(id = "u2", role = AiMessageRole.USER, content = "当前提问"),
            AiChatMessage(id = "t1", role = AiMessageRole.TOOL, content = "工具结果", toolName = "search"),
            AiChatMessage(id = "a2", role = AiMessageRole.ASSISTANT, content = "当前回答"),
            AiChatMessage(id = "u3", role = AiMessageRole.USER, content = "后续提问"),
        )

        val withUser = collectAiShareMessages(messages, "a2", AiShareScope.CURRENT_MESSAGE, includeUser = true)
        // 当前消息保留本轮原始时间顺序（提问 → 工具 → 回答），与单轮「整个会话」保持一致并复用预览缓存。
        assertEquals(listOf("u2", "t1", "a2"), withUser.map { it.id })

        val withoutUser = collectAiShareMessages(messages, "a2", AiShareScope.CURRENT_MESSAGE, includeUser = false)
        assertEquals(listOf("t1", "a2"), withoutUser.map { it.id })
        assertTrue(hasUserQuestionForShare(messages, "a2", AiShareScope.CURRENT_MESSAGE))

        // 单轮会话：当前消息与整个会话拿到的消息完全相同，切换范围不需要重绘预览。
        val singleRound = listOf(
            AiChatMessage(id = "u1", role = AiMessageRole.USER, content = "问题"),
            AiChatMessage(id = "a1", role = AiMessageRole.ASSISTANT, content = "回答"),
        )
        assertEquals(
            collectAiShareMessages(singleRound, "a1", AiShareScope.WHOLE_CONVERSATION, true),
            collectAiShareMessages(singleRound, "a1", AiShareScope.CURRENT_MESSAGE, true),
        )
    }

    @Test
    fun `share markdown honors scope format toggles and whole conversation order`() {
        val messages = listOf(
            AiChatMessage(id = "u1", role = AiMessageRole.USER, content = "第一问"),
            AiChatMessage(
                id = "a1",
                role = AiMessageRole.ASSISTANT,
                content = "",
                parts = listOf(
                    AiMessagePart.Reasoning(text = "第一段思考"),
                    AiMessagePart.Text(text = "第一答"),
                ),
            ),
            AiChatMessage(
                id = "t1",
                role = AiMessageRole.TOOL,
                content = "第一工具结果",
                toolName = "run_shell",
                toolArguments = "{\"cmd\":\"ls\"}",
            ),
            AiChatMessage(id = "u2", role = AiMessageRole.USER, content = "第二问"),
            AiChatMessage(id = "a2", role = AiMessageRole.ASSISTANT, content = "第二答"),
        )

        val defaults = buildShareMarkdown(
            title = "会话",
            exportedAtMillis = FIXED_MILLIS,
            messages = messages,
            targetMessageId = "a2",
            settings = AiShareSettings(),
        )
        assertTrue(defaults.contains("第二问"))
        assertTrue(defaults.contains("第二答"))
        assertFalse(defaults.contains("第一问"))
        assertFalse(defaults.contains("第一答"))
        assertFalse(defaults.contains("第一工具结果"))
        assertFalse(defaults.contains("第一段思考"))

        val wholeWithTools = buildShareMarkdown(
            title = "会话",
            exportedAtMillis = FIXED_MILLIS,
            messages = messages,
            targetMessageId = "a2",
            settings = AiShareSettings(
                scope = AiShareScope.WHOLE_CONVERSATION,
                format = AiShareFormat.MARKDOWN,
                includeUser = true,
                includeThinkingTools = true,
            ),
        )
        assertTrue(wholeWithTools.indexOf("第一问") < wholeWithTools.indexOf("第一答"))
        assertTrue(wholeWithTools.indexOf("第一答") < wholeWithTools.indexOf("第一工具结果"))
        assertTrue(wholeWithTools.indexOf("第一工具结果") < wholeWithTools.indexOf("第二问"))
        assertTrue(wholeWithTools.contains("第一段思考"))
        assertTrue(wholeWithTools.contains("第一工具结果"))
        assertTrue(wholeWithTools.contains("第二答"))

        val wholeNoUserNoProcess = buildShareMarkdown(
            title = "会话",
            exportedAtMillis = FIXED_MILLIS,
            messages = messages,
            targetMessageId = "a2",
            settings = AiShareSettings(
                scope = AiShareScope.WHOLE_CONVERSATION,
                includeUser = false,
                includeThinkingTools = false,
            ),
        )
        assertFalse(wholeNoUserNoProcess.contains("第一问"))
        assertFalse(wholeNoUserNoProcess.contains("第二问"))
        assertFalse(wholeNoUserNoProcess.contains("第一工具结果"))
        assertFalse(wholeNoUserNoProcess.contains("第一段思考"))
        assertTrue(wholeNoUserNoProcess.contains("第一答"))
        assertTrue(wholeNoUserNoProcess.contains("第二答"))
    }

    @Test
    fun `title newlines are collapsed to spaces`() {
        val md = buildConversationMarkdown("第一行\n第二行\r第三行", FIXED_MILLIS, emptyList())
        assertTrue(md.startsWith("# 第一行 第二行 第三行"))
    }
}
