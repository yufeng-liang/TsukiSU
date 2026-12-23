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
        val longArgs = "{\"cmd\":\"" + "x".repeat(2000) + "\"}"
        val longResult = "y".repeat(2000)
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
    fun `title newlines are collapsed to spaces`() {
        val md = buildConversationMarkdown("第一行\n第二行\r第三行", FIXED_MILLIS, emptyList())
        assertTrue(md.startsWith("# 第一行 第二行 第三行"))
    }
}
