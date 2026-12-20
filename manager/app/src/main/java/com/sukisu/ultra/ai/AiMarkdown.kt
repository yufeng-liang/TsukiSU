package com.sukisu.ultra.ai

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import org.commonmark.ext.autolink.AutolinkExtension
import org.commonmark.ext.gfm.strikethrough.Strikethrough
import org.commonmark.ext.gfm.strikethrough.StrikethroughExtension
import org.commonmark.ext.gfm.tables.TableBlock
import org.commonmark.ext.gfm.tables.TableBody
import org.commonmark.ext.gfm.tables.TableCell
import org.commonmark.ext.gfm.tables.TableHead
import org.commonmark.ext.gfm.tables.TableRow
import org.commonmark.ext.gfm.tables.TablesExtension
import org.commonmark.node.BlockQuote
import org.commonmark.node.BulletList
import org.commonmark.node.Code
import org.commonmark.node.Emphasis
import org.commonmark.node.FencedCodeBlock
import org.commonmark.node.HardLineBreak
import org.commonmark.node.Heading
import org.commonmark.node.HtmlBlock
import org.commonmark.node.HtmlInline
import org.commonmark.node.Image
import org.commonmark.node.IndentedCodeBlock
import org.commonmark.node.Link
import org.commonmark.node.ListItem
import org.commonmark.node.Node
import org.commonmark.node.OrderedList
import org.commonmark.node.Paragraph
import org.commonmark.node.SoftLineBreak
import org.commonmark.node.StrongEmphasis
import org.commonmark.node.Text as MarkdownText
import org.commonmark.node.ThematicBreak
import org.commonmark.parser.Parser

/**
 * A small, native Compose Markdown model. Chat answers commonly contain headings,
 * lists, tables and fenced code; rendering them through a WebView per message is
 * far too heavy, so this parses the CommonMark AST once and lets each UI mode
 * draw the blocks with its own typography.
 */
sealed interface AiMarkdownBlock {
    data class Paragraph(val text: AnnotatedString) : AiMarkdownBlock

    data class Heading(val level: Int, val text: AnnotatedString) : AiMarkdownBlock

    data class Code(val language: String, val code: String) : AiMarkdownBlock {
        val executable: Boolean
            get() = isExecutableLanguage(language)
    }

    data class ListBlock(
        val ordered: Boolean,
        val start: Int,
        val items: List<AiListItem>,
    ) : AiMarkdownBlock

    data class Quote(val blocks: List<AiMarkdownBlock>) : AiMarkdownBlock

    data class Table(
        val header: List<AnnotatedString>,
        val rows: List<List<AnnotatedString>>,
    ) : AiMarkdownBlock

    /** 独立成段的图片（分享长图渲染用）；文字段落中夹带的图片会按顺序拆成 Paragraph + Image。 */
    data class Image(val url: String, val alt: String?) : AiMarkdownBlock

    data object Divider : AiMarkdownBlock
}

data class AiListItem(val blocks: List<AiMarkdownBlock>)

private val AI_HTML_IMG_SRC = Regex(
    "(?is)<img\\b[^>]*?\\bsrc\\s*=\\s*(?:\"([^\"]+)\"|'([^']+)'|([^\\s>]+))[^>]*>",
)

private fun htmlImgSrc(match: MatchResult): String =
    match.groupValues.drop(1).firstOrNull { it.isNotBlank() }?.trim().orEmpty().replace("&amp;", "&")

private fun htmlFragmentImages(html: String): List<AiMarkdownBlock> {
    val out = mutableListOf<AiMarkdownBlock>()
    var last = 0
    for (match in AI_HTML_IMG_SRC.findAll(html)) {
        val before = html.substring(last, match.range.first).trim()
        if (before.isNotEmpty()) out += AiMarkdownBlock.Paragraph(AnnotatedString(before))
        val src = htmlImgSrc(match)
        if (src.isNotEmpty()) out += AiMarkdownBlock.Image(url = src, alt = null)
        last = match.range.last + 1
    }
    val tail = html.substring(last).trim()
    if (tail.isNotEmpty()) out += AiMarkdownBlock.Paragraph(AnnotatedString(tail))
    return out
}

private val AI_MARKDOWN_EXTENSIONS = listOf(
    TablesExtension.create(),
    StrikethroughExtension.builder().requireTwoTildes(true).build(),
    AutolinkExtension.create(),
)

private val AI_MARKDOWN_PARSER: Parser by lazy {
    Parser.builder().extensions(AI_MARKDOWN_EXTENSIONS).build()
}

fun parseAiMarkdown(
    content: String,
    linkColor: Color,
    codeBackground: Color,
): List<AiMarkdownBlock> {
    if (content.isBlank()) return emptyList()
    val renderer = AiMarkdownRenderer(linkColor, codeBackground)
    return renderer.blocks(AI_MARKDOWN_PARSER.parse(content))
}

private class AiMarkdownRenderer(
    linkColor: Color,
    private val codeBackground: Color,
) {
    private val linkStyle = SpanStyle(
        color = linkColor,
        textDecoration = TextDecoration.Underline,
    )

    fun blocks(parent: Node): List<AiMarkdownBlock> {
        val result = mutableListOf<AiMarkdownBlock>()
        parent.forEachChild { child ->
            if (child is Paragraph) {
                result += paragraphBlocks(child)
            } else if (child is HtmlBlock && AI_HTML_IMG_SRC.containsMatchIn(child.literal.orEmpty())) {
                // 模型偶尔直接输出 <img src="..."> 而不是 Markdown 图片语法，解析成 Image 块，
                // 让聊天消息和分享图共用同一套图片渲染 / 占位兜底。
                result += htmlFragmentImages(child.literal.orEmpty())
            } else {
                blockOf(child)?.let(result::add)
            }
        }
        return result
    }

    /**
     * 段落里可能混着文字和图片：把文字片段收成 Paragraph，遇到图片就单独拆成 Image 块，
     * 保持原来的先后顺序。纯文字段落的结果与以前完全一致（仍是单个 Paragraph）。
     */
    private fun paragraphBlocks(node: Paragraph): List<AiMarkdownBlock> {
        val result = mutableListOf<AiMarkdownBlock>()
        // 整个段落只用一个 builder，图片处按位置截取已追加的片段。
        // 不能在图后重新赋值 builder：强调查/斜体/删除线/链接的递归调用仍持有旧 receiver，
        // 图后文字会继续写进旧 builder 而丢失。
        val builder = AnnotatedString.Builder()
        var flushedUpTo = 0
        fun flushText() {
            if (builder.length > flushedUpTo) {
                val text = builder.toAnnotatedString().subSequence(flushedUpTo, builder.length)
                if (text.text.isNotBlank()) result += AiMarkdownBlock.Paragraph(text)
                flushedUpTo = builder.length
            }
        }
        node.forEachChild { child ->
            val html = (child as? HtmlInline)?.literal.orEmpty()
            if (html.isNotEmpty() && AI_HTML_IMG_SRC.containsMatchIn(html)) {
                var last = 0
                for (match in AI_HTML_IMG_SRC.findAll(html)) {
                    val before = html.substring(last, match.range.first)
                    if (before.isNotEmpty()) builder.append(before)
                    flushText()
                    val src = htmlImgSrc(match)
                    if (src.isNotEmpty()) result += AiMarkdownBlock.Image(url = src, alt = null)
                    last = match.range.last + 1
                }
                val tail = html.substring(last)
                if (tail.isNotEmpty()) builder.append(tail)
            } else {
                builder.appendInline(child, SpanStyle(), onImage = { image ->
                    flushText()
                    val url = image.destination?.trim().orEmpty()
                    if (url.isNotEmpty()) {
                        result += AiMarkdownBlock.Image(url = url, alt = imageAltText(image))
                    }
                })
            }
        }
        flushText()
        return result
    }

    private fun imageAltText(node: Image): String? {
        val out = StringBuilder()
        fun visit(parent: Node) {
            parent.forEachChild { child ->
                when (child) {
                    is MarkdownText -> out.append(child.literal.orEmpty())
                    is Code -> out.append(child.literal.orEmpty())
                    else -> visit(child)
                }
            }
        }
        visit(node)
        return out.toString().trim().ifEmpty { null }
    }

    private fun blockOf(node: Node): AiMarkdownBlock? = when (node) {
        is Heading -> {
            val text = inline(node)
            if (text.isBlank()) null else AiMarkdownBlock.Heading(node.level, text)
        }

        is Paragraph -> {
            // 段落块由 blocks() 统一走 paragraphBlocks 拆分；这里只作兜底。
            val text = inline(node)
            if (text.isBlank()) null else AiMarkdownBlock.Paragraph(text)
        }

        is FencedCodeBlock -> {
            val info = node.info.orEmpty().trim()
            val language = info
                .substringBefore(' ')
                .substringBefore('\t')
                .removePrefix("{")
                .removePrefix(".")
                .removeSuffix("}")
            AiMarkdownBlock.Code(language, node.literal.orEmpty().trimEnd())
        }

        is IndentedCodeBlock -> AiMarkdownBlock.Code("", node.literal.orEmpty().trimEnd())

        is BulletList -> listBlock(node, ordered = false, start = 1)

        is OrderedList -> listBlock(
            node,
            ordered = true,
            start = node.markerStartNumber ?: 1,
        )

        is BlockQuote -> {
            val children = blocks(node)
            if (children.isEmpty()) null else AiMarkdownBlock.Quote(children)
        }

        is ThematicBreak -> AiMarkdownBlock.Divider

        is TableBlock -> table(node)

        is HtmlBlock -> {
            val text = node.literal.orEmpty().trim()
            if (text.isEmpty()) null else AiMarkdownBlock.Paragraph(AnnotatedString(text))
        }

        else -> null
    }

    private fun listBlock(node: Node, ordered: Boolean, start: Int): AiMarkdownBlock {
        val items = mutableListOf<AiListItem>()
        node.forEachChild { child ->
            if (child is ListItem) {
                items += AiListItem(blocks(child))
            }
        }
        return AiMarkdownBlock.ListBlock(ordered, start, items)
    }

    private fun table(node: Node): AiMarkdownBlock.Table? {
        var header = emptyList<AnnotatedString>()
        val rows = mutableListOf<List<AnnotatedString>>()
        node.forEachChild { part ->
            when (part) {
                is TableHead -> {
                    part.forEachChild { row ->
                        if (row is TableRow) header = tableCells(row)
                    }
                }

                is TableBody -> {
                    part.forEachChild { row ->
                        if (row is TableRow) rows += tableCells(row)
                    }
                }
            }
        }
        if (header.isEmpty() && rows.isEmpty()) return null
        return AiMarkdownBlock.Table(header, rows)
    }

    private fun tableCells(row: TableRow): List<AnnotatedString> {
        val cells = mutableListOf<AnnotatedString>()
        row.forEachChild { child ->
            if (child is TableCell) cells += inline(child)
        }
        return cells
    }

    private fun inline(parent: Node): AnnotatedString = buildAnnotatedString {
        appendInlineChildren(parent, SpanStyle())
    }

    private fun AnnotatedString.Builder.appendInlineChildren(
        parent: Node,
        style: SpanStyle,
        onImage: ((Image) -> Unit)? = null,
    ) {
        parent.forEachChild { child ->
            appendInline(child, style, onImage)
        }
    }

    private fun AnnotatedString.Builder.appendInline(
        node: Node,
        style: SpanStyle,
        onImage: ((Image) -> Unit)? = null,
    ) {
        when (node) {
            is MarkdownText -> withStyle(style) { append(node.literal.orEmpty()) }

            is Code -> withStyle(
                style.merge(
                    SpanStyle(
                        fontFamily = FontFamily.Monospace,
                        background = codeBackground,
                    )
                )
            ) {
                append(node.literal.orEmpty())
            }

            is Emphasis -> withStyle(style.merge(SpanStyle(fontStyle = FontStyle.Italic))) {
                appendInlineChildren(node, style.merge(SpanStyle(fontStyle = FontStyle.Italic)), onImage)
            }

            is StrongEmphasis -> withStyle(style.merge(SpanStyle(fontWeight = FontWeight.Bold))) {
                appendInlineChildren(node, style.merge(SpanStyle(fontWeight = FontWeight.Bold)), onImage)
            }

            is Strikethrough -> withStyle(
                style.merge(SpanStyle(textDecoration = TextDecoration.LineThrough))
            ) {
                appendInlineChildren(
                    node,
                    style.merge(SpanStyle(textDecoration = TextDecoration.LineThrough)),
                    onImage,
                )
            }

            is Link -> {
                val destination = node.destination
                if (destination.isNullOrBlank()) {
                    appendInlineChildren(node, style, onImage)
                } else if (isAllowedMarkdownLink(destination)) {
                    withLink(LinkAnnotation.Url(destination)) {
                        appendInlineChildren(node, style.merge(linkStyle), onImage)
                    }
                } else {
                    // 非白名单 scheme（javascript:/data:/file: 等）不挂链接，按纯文本展示。
                    appendInlineChildren(node, style, onImage)
                }
            }

            is Image -> {
                val destination = node.destination
                if (destination.isNullOrBlank()) {
                    appendInlineChildren(node, style, onImage)
                } else if (onImage != null) {
                    // 段落级图片：交给调用方拆成独立 Image 块，不往文字里塞链接。
                    onImage(node)
                } else if (isAllowedMarkdownLink(destination)) {
                    // 行内上下文（标题、表格单元格）仍保留原来的 alt 链接兜底文字。
                    withLink(LinkAnnotation.Url(destination)) {
                        appendInlineChildren(node, style.merge(linkStyle))
                    }
                } else {
                    appendInlineChildren(node, style)
                }
            }

            is SoftLineBreak -> append("\n")

            is HardLineBreak -> append("\n")

            is HtmlInline -> withStyle(style) { append(node.literal.orEmpty()) }

            else -> appendInlineChildren(node, style, onImage)
        }
    }
}

private inline fun Node.forEachChild(action: (Node) -> Unit) {
    var child = firstChild
    while (child != null) {
        action(child)
        child = child.next
    }
}
