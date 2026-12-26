package com.sukisu.ultra.ai

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.TextUnitType
import me.rerere.bettertext.markdown.MarkdownDocument
import me.rerere.bettertext.markdown.MarkdownInline
import me.rerere.bettertext.markdown.parseMarkdown

/**
 * 分享长图的 Markdown 适配层。
 *
 * 聊天页用 bettertext 的 Markdown 渲染（内联 HTML 样式与颜色、LaTeX 公式、任务列表、`<details>`、
 * 表格对齐等），而分享长图是 Canvas 手绘、不能直接复用 Compose 组件。这里复用**同一个** bettertext
 * 解析器 [parseMarkdown] 得到 AST，再把它解析成与聊天页同口径的纯 Kotlin 样式 / 片段，交给
 * `AiShareImage` 画到画布上。不要另起一套 commonmark 解析，否则两边能渲染的语法会再次漂移。
 */
internal fun parseAiShareMarkdown(content: String): MarkdownDocument = parseMarkdown(
    content = content,
    softBreakAsLineBreak = true,
    streaming = false,
)

/**
 * bettertext 把 CSS 的 px 按 1px = 1sp 解析（见 bettertext `MarkdownCss.parseCssSize`）；
 * 分享图正文 32px 对应聊天页正文约 16sp，所以 HTML 里写死的字号（如 `font-size:20px`、`<font size=5>`）
 * 换算到分享图像素时统一乘这个比例。
 */
internal const val SHARE_SP_TO_PX = 2f

internal enum class AiShareFontFamily { Sans, Serif, Monospace, Cursive }

internal enum class AiShareBaseline { None, Subscript, Superscript }

/** 一段文字最终生效的绘制样式（基础样式 + 块样式 + 内联 HTML 样式合并后的结果）。 */
internal data class AiShareTextStyle(
    val color: Int,
    val background: Int? = null,
    val sizePx: Float,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val fontFamily: AiShareFontFamily = AiShareFontFamily.Sans,
    val underline: Boolean = false,
    val strikeThrough: Boolean = false,
    val baseline: AiShareBaseline = AiShareBaseline.None,
)

/** 内联内容解析后的最小片段：文字、公式或图片。 */
internal sealed interface AiShareInlinePiece {
    val style: AiShareTextStyle

    data class Text(
        val text: String,
        override val style: AiShareTextStyle,
    ) : AiShareInlinePiece

    data class Formula(
        val formula: String,
        val display: Boolean,
        override val style: AiShareTextStyle,
    ) : AiShareInlinePiece

    data class Image(
        val image: MarkdownInline.Image,
        val link: String?,
        override val style: AiShareTextStyle,
    ) : AiShareInlinePiece
}

internal sealed interface AiShareInlineSegment {
    /** 可以排进同一个静态文本布局的连续文字 / 行内公式。 */
    data class Runs(val pieces: List<AiShareInlinePiece>) : AiShareInlineSegment

    /** 需要独占一行的图片或块级公式。 */
    data class Block(val piece: AiShareInlinePiece) : AiShareInlineSegment
}

/**
 * 把一段 [TextStyle] / [SpanStyle] 里的颜色、字号、粗斜体、字体、装饰线和上下标合并进当前样式。
 * 颜色与背景色的「未指定」用 [Color.Unspecified] 表示；字号 em 相对当前字号缩放，sp 按 [spToPx] 换算。
 */
internal fun AiShareTextStyle.merge(
    spToPx: Float,
    color: Color = Color.Unspecified,
    background: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontWeight: FontWeight? = null,
    fontStyle: FontStyle? = null,
    fontFamily: FontFamily? = null,
    textDecoration: TextDecoration? = null,
    baselineShift: BaselineShift? = null,
): AiShareTextStyle {
    var next = this
    if (color != Color.Unspecified) next = next.copy(color = color.toArgb())
    if (background != Color.Unspecified) next = next.copy(background = background.toArgb())
    if (fontSize != TextUnit.Unspecified) {
        next = when (fontSize.type) {
            TextUnitType.Em -> next.copy(sizePx = next.sizePx * fontSize.value)
            TextUnitType.Sp -> next.copy(sizePx = fontSize.value * spToPx)
            else -> next
        }
    }
    if (fontWeight != null) {
        // 分享图只有常规 / 粗体两个字重，与 StaticLayout 的 Typeface 口径一致：600 及以上按粗体。
        next = next.copy(bold = fontWeight.weight >= 600)
    }
    if (fontStyle != null) next = next.copy(italic = fontStyle == FontStyle.Italic)
    if (fontFamily != null) {
        val mapped = when (fontFamily) {
            FontFamily.Monospace -> AiShareFontFamily.Monospace
            FontFamily.Serif -> AiShareFontFamily.Serif
            FontFamily.Cursive -> AiShareFontFamily.Cursive
            FontFamily.SansSerif -> AiShareFontFamily.Sans
            else -> null
        }
        if (mapped != null) next = next.copy(fontFamily = mapped)
    }
    if (textDecoration != null) {
        next = next.copy(
            underline = textDecoration.contains(TextDecoration.Underline),
            strikeThrough = textDecoration.contains(TextDecoration.LineThrough),
        )
    }
    when (baselineShift) {
        BaselineShift.Subscript -> next = next.copy(baseline = AiShareBaseline.Subscript)
        BaselineShift.Superscript -> next = next.copy(baseline = AiShareBaseline.Superscript)
        BaselineShift.None, null -> Unit
    }
    return next
}

/** 合并块级（HTML 块 / 表格单元格）文字样式。 */
internal fun AiShareTextStyle.mergeTextStyle(style: TextStyle?, spToPx: Float): AiShareTextStyle {
    if (style == null) return this
    return merge(
        spToPx = spToPx,
        color = style.color,
        background = style.background,
        fontSize = style.fontSize,
        fontWeight = style.fontWeight,
        fontStyle = style.fontStyle,
        fontFamily = style.fontFamily,
        textDecoration = style.textDecoration,
        baselineShift = style.baselineShift,
    )
}

/** 合并内联 HTML 样式（bettertext 已把 `<span style>` / `<font>` / `<mark>` 等归一成 [SpanStyle]）。 */
internal fun AiShareTextStyle.mergeSpanStyle(style: SpanStyle, spToPx: Float): AiShareTextStyle = merge(
    spToPx = spToPx,
    color = style.color,
    background = style.background,
    fontSize = style.fontSize,
    fontWeight = style.fontWeight,
    fontStyle = style.fontStyle,
    fontFamily = style.fontFamily,
    textDecoration = style.textDecoration,
    baselineShift = style.baselineShift,
)

/**
 * 把 bettertext 的内联节点按聊天页的样式口径展开成 [AiShareInlinePiece] 列表：
 * - [MarkdownInline.Styled]：递归叠加上内联 HTML 样式；
 * - [MarkdownInline.Code]：与聊天页 `theme.inlineCode` 一致（主色文字、等宽、0.9 倍字号、代码底色）；
 * - [MarkdownInline.Link]：主色 + 下划线，并把链接地址带给图片；
 * - 公式 / 图片保持原样，交给调用方决定行内排版还是独占一行。
 */
internal fun resolveAiShareInline(
    content: List<MarkdownInline>,
    base: AiShareTextStyle,
    linkColor: Int,
    codeColor: Int,
    codeBackground: Int,
    spToPx: Float = SHARE_SP_TO_PX,
): List<AiShareInlinePiece> {
    val out = ArrayList<AiShareInlinePiece>()
    fun visit(nodes: List<MarkdownInline>, style: AiShareTextStyle, link: String?) {
        for (node in nodes) {
            when (node) {
                is MarkdownInline.Text -> {
                    if (node.text.isNotEmpty()) out += AiShareInlinePiece.Text(node.text, style)
                }

                is MarkdownInline.Styled -> visit(node.children, style.mergeSpanStyle(node.style, spToPx), link)

                is MarkdownInline.Code -> out += AiShareInlinePiece.Text(
                    node.code,
                    style.copy(
                        color = codeColor,
                        background = codeBackground,
                        fontFamily = AiShareFontFamily.Monospace,
                        sizePx = style.sizePx * 0.9f,
                    ),
                )

                is MarkdownInline.Link -> visit(
                    node.children,
                    style.copy(color = linkColor, underline = true),
                    node.destination,
                )

                is MarkdownInline.Math -> out += AiShareInlinePiece.Formula(node.formula, node.display, style)

                is MarkdownInline.Image -> out += AiShareInlinePiece.Image(node, link, style)
            }
        }
    }
    visit(content, base, null)
    return out
}

/**
 * 按排版方式把内联片段切段：图片、块级公式（`$$…$$`）以及宽到一行放不下的行内公式独占一行，
 * 其余文字和行内公式留在同一段文本布局里。与聊天页 bettertext 的 `toSegments` 同一语义。
 */
internal fun groupAiShareInlineSegments(
    pieces: List<AiShareInlinePiece>,
    fitsInline: (AiShareInlinePiece.Formula) -> Boolean = { true },
): List<AiShareInlineSegment> {
    val segments = ArrayList<AiShareInlineSegment>()
    val run = ArrayList<AiShareInlinePiece>()
    fun flush() {
        if (run.any { it !is AiShareInlinePiece.Text || it.text.isNotBlank() }) {
            segments += AiShareInlineSegment.Runs(run.toList())
        }
        run.clear()
    }
    for (piece in pieces) {
        when {
            piece is AiShareInlinePiece.Image -> {
                flush()
                segments += AiShareInlineSegment.Block(piece)
            }

            piece is AiShareInlinePiece.Formula && (piece.display || !fitsInline(piece)) -> {
                flush()
                segments += AiShareInlineSegment.Block(piece)
            }

            else -> run += piece
        }
    }
    flush()
    return segments
}

/** HTML 块样式里的 `line-height`：无单位 / em 直接作行距倍数，sp 按正文字号换算成倍数。 */
internal fun resolveAiShareLineHeight(lineHeight: TextUnit, fontSizePx: Float): Float? {
    if (lineHeight == TextUnit.Unspecified) return null
    return when (lineHeight.type) {
        TextUnitType.Em -> lineHeight.value.takeIf { it > 0f }
        TextUnitType.Sp -> (lineHeight.value * SHARE_SP_TO_PX / fontSizePx.coerceAtLeast(1f)).takeIf { it > 0f }
        else -> null
    }
}

/** 块级公式的换行结果（宽度与高度都是 em 单位）。 */
internal data class AiShareLatexLine(
    val start: Int,
    val end: Int,
    val width: Float,
    val ascent: Float,
    val descent: Float,
)

/**
 * 把公式的不可拆块按宽度贪心折行：遇到 `\\` 强制换行，否则只在二元运算符 / 关系符之后断开，
 * 与聊天页 bettertext `Latex` 的折行口径一致。
 */
internal fun layoutAiShareLatexLines(layout: me.rerere.bettertext.latex.LatexLayout, maxWidthEm: Float): List<AiShareLatexLine> {
    val lines = ArrayList<AiShareLatexLine>()
    var start = 0
    var width = 0f
    var ascent = 0f
    var descent = 0f
    fun flush(end: Int) {
        if (end > start) lines += AiShareLatexLine(start, end, width, ascent, descent)
        start = end
        width = 0f
        ascent = 0f
        descent = 0f
    }
    for (index in 0 until layout.chunkCount) {
        val chunkWidth = layout.chunkWidth(index)
        val forceBreak = layout.isLineBreakBefore(index)
        if (index > start && (forceBreak || (maxWidthEm.isFinite() && width + chunkWidth > maxWidthEm))) {
            flush(index)
        }
        width += chunkWidth
        ascent = maxOf(ascent, layout.chunkHeight(index))
        descent = maxOf(descent, layout.chunkDepth(index))
    }
    flush(layout.chunkCount)
    return lines
}