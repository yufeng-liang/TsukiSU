package com.sukisu.ultra.ai

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.font.FontFamily
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AiMarkdownTest {

    private fun parse(content: String): List<AiMarkdownBlock> =
        parseAiMarkdown(content, Color.Blue, Color.LightGray)

    @Test
    fun parsesHeadingsParagraphsAndLinks() {
        val blocks = parse(
            """
            # Title

            A **bold** word, `code`, and [a link](https://example.com).
            """.trimIndent()
        )

        assertEquals(2, blocks.size)
        assertTrue(blocks[0] is AiMarkdownBlock.Heading)
        assertEquals("Title", (blocks[0] as AiMarkdownBlock.Heading).text.text)
        assertTrue(blocks[1] is AiMarkdownBlock.Paragraph)
        val paragraph = blocks[1] as AiMarkdownBlock.Paragraph
        assertTrue(paragraph.text.text.contains("bold"))
        assertTrue(paragraph.text.text.contains("a link"))
        assertTrue(
            paragraph.text.getLinkAnnotations(0, paragraph.text.length).any {
                (it.item as? LinkAnnotation.Url)?.url == "https://example.com"
            }
        )
        assertTrue(
            paragraph.text.spanStyles.any {
                it.item.fontFamily == FontFamily.Monospace
            }
        )
    }

    @Test
    fun parsesFencedCodeAndMarksShellExecutable() {
        val blocks = parse(
            """
            ```bash
            echo hello
            ```

            ```kotlin
            val x = 1
            ```
            """.trimIndent()
        )

        assertEquals(2, blocks.size)
        val shell = blocks[0] as AiMarkdownBlock.Code
        assertEquals("bash", shell.language)
        assertEquals("echo hello", shell.code)
        assertTrue(shell.executable)

        val kotlin = blocks[1] as AiMarkdownBlock.Code
        assertFalse(kotlin.executable)
    }

    @Test
    fun parsesListsQuotesAndTables() {
        val blocks = parse(
            """
            - one
            - two

            > quoted

            | Name | Value |
            | --- | --- |
            | a | 1 |
            """.trimIndent()
        )

        assertEquals(3, blocks.size)
        val list = blocks[0] as AiMarkdownBlock.ListBlock
        assertFalse(list.ordered)
        assertEquals(2, list.items.size)
        assertTrue(blocks[1] is AiMarkdownBlock.Quote)

        val table = blocks[2] as AiMarkdownBlock.Table
        assertEquals(listOf("Name", "Value"), table.header.map { it.text })
        assertEquals("a", table.rows.single()[0].text)
    }

    @Test
    fun parsesOrderedListStartNumber() {
        val blocks = parse("3. three\n4. four")
        val list = blocks.single() as AiMarkdownBlock.ListBlock
        assertTrue(list.ordered)
        assertEquals(3, list.start)
        assertEquals(2, list.items.size)
    }

    @Test
    fun splitsParagraphImagesIntoImageBlocks() {
        val blocks = parse(
            """
            前文

            ![月亮](https://example.com/moon.png)

            中间 ![图标](data:image/png;base64,AAAA) 后文
            """.trimIndent()
        )
        assertTrue(blocks[0] is AiMarkdownBlock.Paragraph)
        val image = blocks[1] as AiMarkdownBlock.Image
        assertEquals("https://example.com/moon.png", image.url)
        assertEquals("月亮", image.alt)
        assertTrue(blocks[2] is AiMarkdownBlock.Paragraph)
        assertEquals("中间", (blocks[2] as AiMarkdownBlock.Paragraph).text.text.trim())
        val inlineImage = blocks[3] as AiMarkdownBlock.Image
        assertTrue(inlineImage.url.startsWith("data:image/png;base64,"))
        assertEquals("图标", inlineImage.alt)
        assertTrue(blocks[4] is AiMarkdownBlock.Paragraph)
        assertEquals("后文", (blocks[4] as AiMarkdownBlock.Paragraph).text.text.trim())
    }

    @Test
    fun keepsTextAfterImageInsideEmphasisAndLink() {        val bold = parse("**前 ![x](https://example.com/x.png) 后**")
        assertEquals(3, bold.size)
        assertEquals("前", (bold[0] as AiMarkdownBlock.Paragraph).text.text.trim())
        assertTrue(bold[1] is AiMarkdownBlock.Image)
        val boldTail = bold[2] as AiMarkdownBlock.Paragraph
        assertEquals("后", boldTail.text.text.trim())
        assertTrue(boldTail.text.spanStyles.any { it.item.fontWeight != null })

        val linked = parse("[前 ![x](https://example.com/x.png) 后](https://example.com)")
        assertEquals(3, linked.size)
        assertEquals("前", (linked[0] as AiMarkdownBlock.Paragraph).text.text.trim())
        assertTrue(linked[1] is AiMarkdownBlock.Image)
        val linkTail = linked[2] as AiMarkdownBlock.Paragraph
        assertEquals("后", linkTail.text.text.trim())
        assertTrue(
            linkTail.text.getLinkAnnotations(0, linkTail.text.length).any {
                (it.item as? LinkAnnotation.Url)?.url == "https://example.com"
            }
        )
    }

    @Test
    fun rejectsNonWhitelistedLinkSchemes() {
        val blocks = parse(
            "[script](javascript:alert(1)) [file](file:///sdcard/a) [data](data:text/html,xx)",
        )
        val paragraph = blocks.single() as AiMarkdownBlock.Paragraph
        assertTrue(paragraph.text.getLinkAnnotations(0, paragraph.text.length).isEmpty())
    }

    @Test
    fun keepsHttpsAndMailtoLinks() {
        val blocks = parse("[site](https://example.com) and [mail](mailto:a@b.com)")
        val paragraph = blocks.single() as AiMarkdownBlock.Paragraph
        val links = paragraph.text.getLinkAnnotations(0, paragraph.text.length)
            .map { (it.item as? LinkAnnotation.Url)?.url }
        assertTrue(links.contains("https://example.com"))
        assertTrue(links.contains("mailto:a@b.com"))
    }

    @Test
    fun ksuAndSuAreExecutableAndSaveAsShellExtension() {
        val blocks = parse("""```ksu
echo x
```""".trimIndent())
        val code = blocks.single() as AiMarkdownBlock.Code
        assertTrue(code.executable)
        assertEquals("sh", codeFileExtension("ksu"))
        assertEquals("sh", codeFileExtension("su"))
    }
}
