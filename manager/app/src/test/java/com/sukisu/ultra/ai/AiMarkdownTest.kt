package com.sukisu.ultra.ai

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import me.rerere.bettertext.markdown.MarkdownBlock
import me.rerere.bettertext.markdown.MarkdownInline
import me.rerere.bettertext.markdown.plainText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 分享长图 Markdown 适配层的纯单测：
 * 验证分享图复用了聊天页同一套 bettertext 解析结果，并且颜色、样式、公式、图片、任务列表、
 * 折叠块、表格对齐等聊天页能渲染的语法都被正确解析成绘制片段，不再退化成原始 HTML / `$…$` 文本。
 */
class AiMarkdownTest {

    private val base = AiShareTextStyle(color = 0xFF1D1B18.toInt(), sizePx = 32f)
    private val linkColor = 0xFF2F6BFF.toInt()
    private val codeColor = 0xFF2F6BFF.toInt()
    private val codeBg = 0xFFF2F0EB.toInt()

    private fun parse(markdown: String) = parseAiShareMarkdown(markdown)

    private fun firstParagraph(markdown: String): MarkdownBlock.Paragraph =
        parse(markdown).blocks.filterIsInstance<MarkdownBlock.Paragraph>().first()

    private fun resolve(content: List<MarkdownInline>): List<AiShareInlinePiece> = resolveAiShareInline(
        content = content,
        base = base,
        linkColor = linkColor,
        codeColor = codeColor,
        codeBackground = codeBg,
    )

    private fun pieces(markdown: String) = resolve(firstParagraph(markdown).content)

    private fun text(markdown: String) = pieces(markdown).filterIsInstance<AiShareInlinePiece.Text>()

    @Test
    fun `inline html color background and decorations match chat styles`() {
        val segments = text("""前<span style="color: #ff0000; background-color: #ffff00; font-weight: bold; font-style: italic; text-decoration: underline">红底粗斜</span>后""")
        assertEquals(3, segments.size)
        assertEquals("前", segments[0].text)
        assertEquals(base.color, segments[0].style.color)

        val styled = segments[1]
        assertEquals("红底粗斜", styled.text)
        assertEquals(0xFFFF0000.toInt(), styled.style.color)
        assertEquals(0xFFFFFF00.toInt(), styled.style.background)
        assertTrue(styled.style.bold)
        assertTrue(styled.style.italic)
        assertTrue(styled.style.underline)
        assertEquals("后", segments[2].text)
    }

    @Test
    fun `font size px and em are converted against the share body size`() {
        // HTML 的 px 按 1px = 1sp 解析，分享图 1sp 折 2px：20px -> 40px。
        val px = text("""<span style="font-size: 20px">大</span>""").single()
        assertEquals(40f, px.style.sizePx, 0.01f)

        // em 相对当前字号缩放：1.5em -> 48px。
        val em = text("""<span style="font-size: 1.5em">更大</span>""").single()
        assertEquals(48f, em.style.sizePx, 0.01f)
    }

    @Test
    fun `font mark sub sup strikethrough and nested styles are resolved`() {
        val font = text("""<font color="red">红字</font>""").single()
        assertEquals(0xFFFF0000.toInt(), font.style.color)

        val mark = text("""<mark>高亮</mark>""").single()
        assertNotNull(mark.style.background)

        val sub = text("""H<sub>2</sub>O""")
        val subPiece = sub.single { it.style.baseline == AiShareBaseline.Subscript }
        assertEquals("2", subPiece.text)
        assertTrue(subPiece.style.sizePx < base.sizePx)

        val sup = text("""x<sup>2</sup>""")
        val supPiece = sup.single { it.style.baseline == AiShareBaseline.Superscript }
        assertEquals("2", supPiece.text)

        val strike = text("""~~删除~~""").single()
        assertTrue(strike.style.strikeThrough)
    }

    @Test
    fun `inline code uses accent color monospace and smaller size`() {
        val code = text("""用 `adb shell` 执行""").single { it.text == "adb shell" }
        assertEquals(codeColor, code.style.color)
        assertEquals(codeBg, code.style.background)
        assertEquals(AiShareFontFamily.Monospace, code.style.fontFamily)
        assertEquals(base.sizePx * 0.9f, code.style.sizePx, 0.01f)
    }

    @Test
    fun `links get accent underline and pass destination to nested images`() {
        val link = text("""看 [文档](https://example.com) 吧""").single { it.text == "文档" }
        assertEquals(linkColor, link.style.color)
        assertTrue(link.style.underline)

        val imagePieces = pieces("""[![示意图](https://example.com/a.png)](https://example.com/page)""")
        val image = imagePieces.filterIsInstance<AiShareInlinePiece.Image>().single()
        assertEquals("https://example.com/a.png", image.image.url)
        assertEquals("https://example.com/page", image.link)
    }

    @Test
    fun `images and display formulas split into their own segments`() {
        val pieces = pieces("前文![图](https://example.com/a.png)后文")
        assertEquals(
            listOf(
                AiShareInlineSegment.Runs::class,
                AiShareInlineSegment.Block::class,
                AiShareInlineSegment.Runs::class,
            ),
            groupAiShareInlineSegments(pieces).map { it::class },
        )
        val image = groupAiShareInlineSegments(pieces).filterIsInstance<AiShareInlineSegment.Block>().single()
        assertTrue(image.piece is AiShareInlinePiece.Image)

        val display = pieces("公式 ${'$'}${'$'}\\frac{a}{b}${'$'}${'$'} 结束")
        val displaySegments = groupAiShareInlineSegments(display)
        val formulaBlock = displaySegments.filterIsInstance<AiShareInlineSegment.Block>().single()
        val formula = formulaBlock.piece as AiShareInlinePiece.Formula
        assertTrue(formula.display)
        assertEquals("""\frac{a}{b}""", formula.formula)
    }

    @Test
    fun `inline formula stays in runs unless it cannot fit the line`() {
        val pieces = pieces("面积 ${'$'}a^2${'$'} 很大")
        val segments = groupAiShareInlineSegments(pieces)
        assertEquals(1, segments.size)
        val runs = segments.single() as AiShareInlineSegment.Runs
        val formula = runs.pieces.filterIsInstance<AiShareInlinePiece.Formula>().single()
        assertFalse(formula.display)

        val promoted = groupAiShareInlineSegments(pieces) { false }
        assertEquals(3, promoted.size)
        assertTrue(promoted[1] is AiShareInlineSegment.Block)
        assertTrue((promoted[1] as AiShareInlineSegment.Block).piece is AiShareInlinePiece.Formula)
    }

    @Test
    fun `block styles merge color weight size alignment and line height`() {
        val merged = base.mergeTextStyle(
            TextStyle(
                color = Color(0xFF00AA00),
                fontWeight = FontWeight.Bold,
                fontSize = 1.5.em,
                textAlign = TextAlign.Center,
                lineHeight = 2.em,
            ),
            SHARE_SP_TO_PX,
        )
        assertEquals(0xFF00AA00.toInt(), merged.color)
        assertTrue(merged.bold)
        assertEquals(48f, merged.sizePx, 0.01f)
        assertEquals(2f, resolveAiShareLineHeight(2.em, merged.sizePx))
        // sp 行距按分享图 1sp=2px 再除以字号折成倍数：40sp -> 80px / 32px = 2.5。
        assertEquals(2.5f, resolveAiShareLineHeight(40.sp, 32f) ?: 0f, 0.01f)
        assertNull(resolveAiShareLineHeight(androidx.compose.ui.unit.TextUnit.Unspecified, 32f))

        // 未指定的字段保持原样，不会被默认值冲掉。
        val weightOnly = base.mergeSpanStyle(SpanStyle(fontWeight = FontWeight.Normal), SHARE_SP_TO_PX)
        assertEquals(base, weightOnly)
    }

    @Test
    fun `task list items keep checked state and nested depth is representable`() {
        val list = parse(
            """
            - [x] 已完成
            - [ ] 未完成
            """.trimIndent(),
        ).blocks.filterIsInstance<MarkdownBlock.ListBlock>().single()
        assertEquals(listOf(true, false), list.items.map { it.checked })
        assertEquals("已完成", list.items[0].children.single().let { (it as MarkdownBlock.Paragraph).content.plainText() })
    }

    @Test
    fun `details blocks expose summary and children`() {
        val details = parse(
            """
            <details>
            <summary>点开看更多</summary>

            **隐藏正文**

            </details>
            """.trimIndent(),
        ).blocks.filterIsInstance<MarkdownBlock.Details>().single()
        assertEquals("点开看更多", details.summary.plainText())
        assertTrue(details.children.isNotEmpty())
        assertEquals("隐藏正文", details.children.first().let { (it as MarkdownBlock.Paragraph).content.plainText() })
    }

    @Test
    fun `table keeps column alignment and styled cell content`() {
        val table = parse(
            """
            | 左 | 中 | 右 |
            | :--- | :---: | ---: |
            | 1 | <span style="color: #ff0000">红</span> | 3 |
            """.trimIndent(),
        ).blocks.filterIsInstance<MarkdownBlock.Table>().single()
        // bettertext 只把 :---: / ---: 记成显式对齐，`:---` 记成 null（渲染时按左对齐 / Start 处理）。
        assertEquals(listOf(null, TextAlign.Center, TextAlign.End), table.alignments)
        val cell = table.rows.single()[1]
        val piece = resolve(cell.content).filterIsInstance<AiShareInlinePiece.Text>().single()
        assertEquals(0xFFFF0000.toInt(), piece.style.color)
    }
}