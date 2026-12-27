package com.sukisu.ultra.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [AiCitations] 纯逻辑回归测试：编号结果解析、去重、旧会话回退、Markdown 引用链接化的
 * 代码块 / inline code / 已有链接 / 图片 / 非法 URL 跳过规则。
 */
class AiCitationsTest {

    private val sampleResults = """
        1. SukiSU 是什么
        https://github.com/SukiSU-Ultra/SukiSU-Ultra
        一个基于 SukiSU 的 Root 方案

        2. 安装指南
        https://cool-module.dev/
        见文档章节
    """.trimIndent()

    @Test
    fun `parse basic numbered results`() {
        val sources = parseSearchSources("web_search", sampleResults)
        assertEquals(2, sources.size)
        assertEquals(1, sources[0].index)
        assertEquals("SukiSU 是什么", sources[0].title)
        assertEquals("https://github.com/SukiSU-Ultra/SukiSU-Ultra", sources[0].url)
        assertTrue(sources[0].snippet.contains("Root 方案"))
        assertEquals(2, sources[1].index)
        assertEquals("cool-module.dev", hostOfCitationUrl(sources[1].url))
    }

    @Test
    fun `deduplicate repeated url keeps first title and snippet`() {
        val text = """
            1. 第一篇
            https://example.com/a
            摘要一

            2. 重复链接
            https://example.com/a
            摘要二
        """.trimIndent()
        val sources = parseSearchSources("web_search", text)
        assertEquals(1, sources.size)
        assertEquals("第一篇", sources.first().title)
        assertEquals("摘要一", sources.first().snippet)
    }

    @Test
    fun `non search tool returns empty`() {
        val sources = parseSearchSources("write_file", sampleResults)
        assertTrue(sources.isEmpty())
    }

    @Test
    fun `non http url entries are dropped`() {
        val text = """
            1. 合法链接
            https://example.com/ok
            摘要

            2. 非法 scheme
            ftp://example.com/secret
            摘要
        """.trimIndent()
        val sources = parseSearchSources("web_search", text)
        assertEquals(1, sources.size)
        assertEquals("https://example.com/ok", sources.first().url)
    }

    @Test
    fun `merge falls back to parsing tool content for legacy sessions`() {
        val messages = listOf(
            AiChatMessage(
                id = "t1",
                role = AiMessageRole.TOOL,
                content = sampleResults,
                toolName = "web_search",
            ),
            AiChatMessage(
                id = "u1",
                role = AiMessageRole.USER,
                content = "不要合并用户消息",
            ),
        )
        val merged = mergeTurnSources(messages)
        assertEquals(2, merged.size)
        assertEquals(1, merged[0].index)
        assertEquals(2, merged[1].index)
    }

    @Test
    fun `merge prefers sourcesOf result over legacy fallback`() {
        val provided = listOf(
            AiCitationSource(title = "结构化", url = "https://example.com/structured"),
        )
        val messages = listOf(
            AiChatMessage(id = "t1", role = AiMessageRole.TOOL, content = sampleResults, toolName = "web_search"),
        )
        val merged = mergeTurnSources(messages) { provided }
        assertEquals(1, merged.size)
        assertEquals("https://example.com/structured", merged.first().url)
    }

    @Test
    fun `merge deduplicates across tool messages`() {
        val messages = listOf(
            AiChatMessage(
                id = "t1",
                role = AiMessageRole.TOOL,
                content = "1. 重复\nhttps://example.com/x\n摘要",
                toolName = "web_search",
            ),
            AiChatMessage(
                id = "t2",
                role = AiMessageRole.TOOL,
                content = "1. 重复\nhttps://example.com/x\n摘要",
                toolName = "web_search",
            ),
        )
        assertEquals(1, mergeTurnSources(messages).size)
    }

    @Test
    fun `code block and inline code are skipped`() {
        val markdown = """
            代码块里 [1] 保持不变：
            ```
            [1] 不要替换
            ```
            inline `[1]` 也不换，正文引用 [1] 替换。
        """.trimIndent()
        val sources = listOf(AiCitationSource(title = "站点", url = "https://example.com"))
        val linked = linkAiCitations(markdown, sources)
        assertTrue(linked.contains("[1] 不要替换"))
        assertTrue(linked.contains("`[1]`"))
        assertTrue(linked.contains("[1](https://example.com)"))
    }

    @Test
    fun `existing markdown link is not rewritten`() {
        val markdown = "已有链接 [1](https://example.com/existing) 保留"
        val sources = listOf(AiCitationSource(url = "https://example.com"))
        val linked = linkAiCitations(markdown, sources)
        assertEquals(markdown, linked)
    }

    @Test
    fun `image syntax is skipped`() {
        val markdown = "![1](https://example.com/img.png)"
        val sources = listOf(AiCitationSource(url = "https://example.com"))
        assertEquals(markdown, linkAiCitations(markdown, sources))
    }

    @Test
    fun `invalid url source is not linked`() {
        val sources = listOf(AiCitationSource(url = "ftp://example.com/secret"))
        val markdown = "正文引用 [1] 保持原样"
        assertEquals(markdown, linkAiCitations(markdown, sources))
    }

    @Test
    fun `out of range citation index is left untouched`() {
        val sources = listOf(AiCitationSource(url = "https://example.com"))
        val markdown = "引用 [2] 不在范围内"
        assertEquals(markdown, linkAiCitations(markdown, sources))
    }

    @Test
    fun `empty sources returns original markdown`() {
        val markdown = "正文里有 [1]"
        assertEquals(markdown, linkAiCitations(markdown, emptyList()))
    }

    @Test
    fun `host and favicon helpers work`() {
        assertEquals("example.com", hostOfCitationUrl("https://Example.com/a?b=1"))
        assertEquals(
            "https://www.google.com/s2/favicons?domain=example.com&sz=32",
            citationFaviconUrl("https://example.com/a"),
        )
        assertNull(citationFaviconUrl(""))
        assertEquals('E', citationFallbackLetter("https://example.com"))
    }


    @Test
    fun `parse help citations from inline tokens and reference line`() {
        val text = "模块卡片右侧直接有卸载按钮 [help:modules]。\n\n参考：应用使用帮助 · 模块管理、模块仓库"
        val ref = parseHelpCitationRefs(text)
        assertEquals(listOf("modules"), ref.ids)
        assertEquals(listOf("模块管理", "模块仓库"), ref.titles)
    }

    @Test
    fun `parse English help citations from Source line`() {
        val text = "Tap Uninstall on the card [help:modules].\n\nSource: App help · Modules; Module store"
        val ref = parseHelpCitationRefs(text)
        assertEquals(listOf("modules"), ref.ids)
        assertEquals(listOf("Modules", "Module store"), ref.titles)
    }

    @Test
    fun `strip help markup hides tokens and reference line but keeps body`() {
        val text = "先看模块页 [help:modules] 。\n\n参考：应用使用帮助 · 模块管理"
        assertEquals("先看模块页。", stripHelpCitationMarkup(text))
    }

    @Test
    fun `copy text keeps readable help reference line`() {
        val text = "先看模块页 [help:modules]。\n\n参考：应用使用帮助 · 模块管理"
        assertEquals("先看模块页。\n\n参考：应用使用帮助 · 模块管理", readableAssistantCopyText(text))
    }

    @Test
    fun `turn view collects help citations from assistant content`() {
        val assistant = AiChatMessage(
            id = "m1",
            role = AiMessageRole.ASSISTANT,
            content = "卸载按钮就在卡片上 [help:modules]。\n\n参考：应用使用帮助 · 模块管理",
            turnId = "t1",
        )
        val view = buildAiTurnView(listOf(assistant))
        assertEquals(listOf("modules"), view.helpCitations.ids)
        assertEquals(listOf("模块管理"), view.helpCitations.titles)
    }

    @Test
    fun `markdown export moves help reference into readable list`() {
        val message = AiChatMessage(
            id = "m1",
            role = AiMessageRole.ASSISTANT,
            content = "卸载按钮就在卡片上 [help:modules]。\n\n参考：应用使用帮助 · 模块管理",
            turnId = "t1",
        )
        val md = buildConversationMarkdown("会话", 0L, listOf(message))
        assertTrue(md.contains("卸载按钮就在卡片上。"))
        assertTrue(md.contains("**参考引用：**"))
        assertTrue(md.contains("1. 应用使用帮助 · 模块管理"))
        assertTrue(!md.contains("[help:modules]"))
    }
}
