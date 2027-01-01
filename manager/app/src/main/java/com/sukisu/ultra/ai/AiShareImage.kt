package com.sukisu.ultra.ai
import com.sukisu.ultra.R

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.os.Build
import android.text.Layout
import android.text.Spannable
import android.text.SpannableString
import android.text.SpannableStringBuilder
import android.text.TextUtils
import android.text.StaticLayout
import android.text.TextPaint
import android.text.format.Formatter
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.text.style.ReplacementSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StrikethroughSpan
import android.text.style.StyleSpan
import android.text.style.SubscriptSpan
import android.text.style.SuperscriptSpan
import android.text.style.TypefaceSpan
import android.text.style.UnderlineSpan
import android.text.style.URLSpan
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import android.util.Base64
import com.sukisu.ultra.ai.api.AiNavigationTarget
import com.sukisu.ultra.ksuApp
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import me.rerere.bettertext.highlight.CodeHighlighter
import me.rerere.bettertext.highlight.HighlightTextColorPalette
import me.rerere.bettertext.highlight.MAX_HIGHLIGHTED_LENGTH
import me.rerere.bettertext.latex.DefaultMathScale
import me.rerere.bettertext.latex.LatexLayout
import me.rerere.bettertext.latex.LatexPainter
import me.rerere.bettertext.latex.LatexSettings
import me.rerere.bettertext.markdown.MarkdownBlock
import me.rerere.bettertext.markdown.MarkdownInline
import me.rerere.bettertext.markdown.TableCell
import me.rerere.bettertext.markdown.plainText
import okhttp3.OkHttpClient
import okhttp3.Request

private const val SHARE_BRAND = "TsukiSU"
private const val SHARE_PAGE_MIN_HEIGHT = 900
private const val SHARE_OUTER = 48
private const val SHARE_CARD_RADIUS = 36f
private const val SHARE_CONTENT_LEFT = 104
private const val SHARE_CONTENT_RIGHT = SHARE_PAGE_WIDTH - SHARE_CONTENT_LEFT
private const val SHARE_CONTENT_WIDTH = SHARE_CONTENT_RIGHT - SHARE_CONTENT_LEFT
private const val SHARE_BODY_TOP = 198
private const val SHARE_FOOTER_HEIGHT = 140
private const val SHARE_BOTTOM_MARGIN = 36
private const val SHARE_BODY_MAX = SHARE_PAGE_MAX_HEIGHT - SHARE_BODY_TOP - SHARE_FOOTER_HEIGHT - SHARE_BOTTOM_MARGIN
private const val SHARE_WEBP_QUALITY = 92
private const val SHARE_MESSAGE_GAP = 18

// 用户气泡内的附件缩略图 / 文件卡片尺寸（像素，按 1080 宽分享图的坐标体系）。
private const val USER_THUMB_BOX_W = 360
private const val USER_THUMB_BOX_H = 220
private const val USER_THUMB_GAP = 12
private const val USER_THUMB_PLACEHOLDER_W = 220
private const val USER_THUMB_PLACEHOLDER_H = 140
private const val FILE_CHIP_HEIGHT = 76
private const val FILE_CHIP_GAP = 10
private const val FILE_CHIP_PAD_H = 20
private const val FILE_ICON_WIDTH = 24
private const val FILE_ICON_HEIGHT = 32

private class UserThumbItem(
    val bitmap: Bitmap?,
    val left: Int,
    val top: Int,
    val width: Int,
    val height: Int,
)

private class UserThumbGrid(
    val items: List<UserThumbItem>,
    val width: Int,
    val height: Int,
)

private class UserFileChip(
    val nameLayout: StaticLayout,
    val sizeLayout: StaticLayout?,
    val sizeWidth: Int,
)

// 分享图的网络图片下载客户端：安全策略拦截器与 DNS 复验都是无状态的，整进程复用一份即可，
// 避免每张 Markdown 外链图片都重新 newBuilder + 新建连接池对象。
private val ShareImageHttpClient: OkHttpClient by lazy {
    ksuApp.okhttpClient.newBuilder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .dns(AiImageUrlGuard.verifyingDns(allowPrivate = false))
        .addNetworkInterceptor(
            AiImageUrlGuard.redirectGuardInterceptor(AiImageUrlGuard.Policy.PUBLIC_MARKDOWN, null),
        )
        .build()
}

// Typeface 创建成本高于单次绘制，按字体族 + 粗斜体缓存后所有 TextPaint 共用同一份不可变对象。
// 分享图可能在多个后台渲染任务并发执行，缓存必须线程安全。
private object ShareTypefaces {
    private val cache = ConcurrentHashMap<Triple<AiShareFontFamily, Boolean, Boolean>, Typeface>()

    fun get(family: AiShareFontFamily, bold: Boolean, italic: Boolean): Typeface =
        cache.getOrPut(Triple(family, bold, italic)) {
            val base = when (family) {
                AiShareFontFamily.Sans -> "sans-serif"
                AiShareFontFamily.Serif -> "serif"
                AiShareFontFamily.Monospace -> "monospace"
                AiShareFontFamily.Cursive -> "casual"
            }
            val style = when {
                bold && italic -> Typeface.BOLD_ITALIC
                bold -> Typeface.BOLD
                italic -> Typeface.ITALIC
                else -> Typeface.NORMAL
            }
            Typeface.create(base, style)
        }
}

internal data class AiShareResult(
    val files: List<File>,
    val pageWidth: Int,
    val pageHeights: List<Int>,
)

private data class SharePalette(
    val pageBg: Int,
    val cardBg: Int,
    val text: Int,
    val muted: Int,
    val accent: Int,
    val accentSoft: Int,
    val codeBg: Int,
    val codeText: Int,
    /** 代码块语法高亮配色：与聊天页一样按代码底色明暗选 Atom One Light / Dark。 */
    val codeHighlight: HighlightTextColorPalette,
    val border: Int,
    val userBubble: Int,
    val userText: Int,
    /** 用户气泡内的图片占位 / 文件卡片底色（半透明叠在 userBubble 上）。 */
    val userChipBg: Int,
    val shadow: Int,
)

private val ShareLightPalette = SharePalette(
    pageBg = 0xFFEDE9E2.toInt(),
    cardBg = 0xFFFFFDF8.toInt(),
    text = 0xFF1D1B18.toInt(),
    muted = 0xFF807A70.toInt(),
    accent = 0xFF2F6BFF.toInt(),
    accentSoft = 0xFFE8EEFF.toInt(),
    codeBg = 0xFFF2F0EB.toInt(),
    codeText = 0xFF2B2A28.toInt(),
    codeHighlight = HighlightTextColorPalette.AtomOneLight,
    border = 0xFFE4DED4.toInt(),
    // 用户提问气泡：浅色用实心品牌蓝配白字；深色用 palette.accent 浅蓝配深字（与深色主题 primary/onPrimary 同规则），
    // 不能再拿近似卡片底色当气泡，否则提问和回复糊成一片。
    userBubble = 0xFF2A5FE8.toInt(),
    userText = 0xFFFFFFFF.toInt(),
    userChipBg = 0x33FFFFFF,
    shadow = 0x33000000,
)

private val ShareDarkPalette = SharePalette(
    pageBg = 0xFF111315.toInt(),
    cardBg = 0xFF1B1D20.toInt(),
    text = 0xFFF2EFE9.toInt(),
    muted = 0xFF9C9890.toInt(),
    accent = 0xFF9DBBFF.toInt(),
    accentSoft = 0xFF24344F.toInt(),
    codeBg = 0xFF111315.toInt(),
    codeText = 0xFFE8E4DC.toInt(),
    codeHighlight = HighlightTextColorPalette.AtomOneDark,
    border = 0xFF2C2F33.toInt(),
    userBubble = 0xFF9DBBFF.toInt(),
    userText = 0xFF102444.toInt(),
    userChipBg = 0x1F102444,
    shadow = 0x66000000,
)

/**
 * 绘制阶段的复用对象：同一个页面渲染线程内串行复用 Paint / RectF / Path，
 * 避免每个矩形、图片、分隔线绘制时都新分配一批对象。
 */
private class ShareDrawContext {
    val rect = RectF()
    val clipPath = Path()
    val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    val imagePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
}

private sealed interface ShareOp {
    val top: Int
    val bottom: Int
    fun draw(canvas: Canvas, offset: Int, draw: ShareDrawContext)
}

private class ShareTextOp(
    private val layout: StaticLayout,
    private val x: Int,
    override val top: Int,
) : ShareOp {
    override val bottom: Int = top + layout.height
    override fun draw(canvas: Canvas, offset: Int, draw: ShareDrawContext) {
        canvas.save()
        canvas.translate(x.toFloat(), (top - offset).toFloat())
        layout.draw(canvas)
        canvas.restore()
    }
}

private class ShareRectOp(
    private val left: Int,
    override val top: Int,
    private val right: Int,
    override val bottom: Int,
    private val fill: Int,
    private val radius: Float = 0f,
    private val stroke: Int? = null,
    private val strokeWidth: Float = 1f,
) : ShareOp {
    override fun draw(canvas: Canvas, offset: Int, draw: ShareDrawContext) {
        // 注意：这里不能用 draw.rect.apply { set(left, top, ...) }——apply 的作用域里
        // RectF 自己也有 left/top/right/bottom 属性，会遮蔽本类的同名字段，导致坐标全是旧值（矩形画成 0 尺寸）。
        val rect = draw.rect
        rect.set(left.toFloat(), (top - offset).toFloat(), right.toFloat(), (bottom - offset).toFloat())
        val paint = draw.fillPaint
        paint.color = fill
        paint.style = Paint.Style.FILL
        canvas.drawRoundRect(rect, radius, radius, paint)
        if (stroke != null) {
            paint.color = stroke
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = strokeWidth
            canvas.drawRoundRect(rect, radius, radius, paint)
        }
    }
}

private class ShareImageOp(
    private val bitmap: Bitmap,
    private val left: Int,
    override val top: Int,
    private val width: Int,
    private val height: Int,
    private val radius: Float,
) : ShareOp {
    override val bottom: Int = top + height
    override fun draw(canvas: Canvas, offset: Int, draw: ShareDrawContext) {
        // 同上：不能在 draw.rect.apply 里读 left/top，否则读到的是 RectF 自身的旧坐标。
        val rect = draw.rect
        val topOffset = top - offset
        rect.set(
            left.toFloat(),
            topOffset.toFloat(),
            (left + width).toFloat(),
            (topOffset + height).toFloat(),
        )
        val clip = draw.clipPath.apply {
            reset()
            addRoundRect(rect, radius, radius, Path.Direction.CW)
        }
        canvas.save()
        canvas.clipPath(clip)
        canvas.drawBitmap(bitmap, null, rect, draw.imagePaint)
        canvas.restore()
    }
}

private class ShareLineOp(
    private val x1: Float,
    private val y1: Float,
    private val x2: Float,
    private val y2: Float,
    private val color: Int,
    private val width: Float = 1f,
) : ShareOp {
    override val top: Int = min(y1, y2).toInt()
    override val bottom: Int = max(y1, y2).toInt() + 1
    override fun draw(canvas: Canvas, offset: Int, draw: ShareDrawContext) {
        val paint = draw.linePaint
        paint.color = color
        paint.strokeWidth = width
        canvas.drawLine(x1, y1 - offset, x2, y2 - offset, paint)
    }
}

/**
 * 块级 LaTeX 公式的一行：用 bettertext 自带的 [LatexPainter] 把同一份 [LatexLayout] 画到分享图画布上，
 * 与聊天页 `LatexBlock` 共用解析 / 排版 / 字形数据，不再把 `$…$` 当纯文本显示。
 */
private class ShareLatexOp(
    private val layout: LatexLayout,
    private val painter: LatexPainter,
    private val startChunk: Int,
    private val endChunk: Int,
    private val ascentEm: Float,
    private val descentEm: Float,
    private val left: Float,
    override val top: Int,
    private val em: Float,
    private val color: Int,
) : ShareOp {
    override val bottom: Int = top + ceil((ascentEm + descentEm) * em).toInt()

    override fun draw(canvas: Canvas, offset: Int, draw: ShareDrawContext) {
        val baseline = (top - offset) + ascentEm * em
        var cursor = left
        for (index in startChunk until endChunk) {
            painter.drawChunk(canvas, layout, index, cursor, baseline, em, color)
            cursor += layout.chunkWidth(index) * em
        }
    }
}

private const val SHARE_BODY_TEXT_SIZE_PX = 32f
private val SHARE_LIST_BULLETS = listOf("•", "◦", "▪")

/** 块级继承样式：当前文字样式 + 块级对齐与行距（来自 HTML 块样式或本渲染器默认值）。 */
private data class ShareBlockContext(
    val style: AiShareTextStyle,
    val align: TextAlign? = null,
    val lineHeight: Float? = null,
)

private class ShareTableCell(
    val text: CharSequence,
    val paint: TextPaint,
    val alignment: Layout.Alignment,
)

/** 单次分享渲染共用的 LaTeX 排版缓存与绘制器；与聊天页共用 bettertext 的解析 / 排版 / 字形数据。 */
private class ShareLatexFactory(private val context: Context) {
    val painter: LatexPainter by lazy { LatexPainter(context) }
    private val cache = HashMap<Pair<String, Boolean>, LatexLayout>()

    fun layout(formula: String, display: Boolean): LatexLayout =
        cache.getOrPut(formula to display) {
            LatexLayout.create(formula, LatexSettings(displayMode = display), context)
        }
}

/**
 * 行内公式的 ReplacementSpan：用 bettertext 的 [LatexLayout] / [LatexPainter] 在同一行内画出公式，
 * 尺寸口径与聊天页 `LatexInline` 一致（字号放大 [DefaultMathScale] 倍，上下延展参与行高）。
 */
private class ShareLatexInlineSpan(
    private val layout: LatexLayout,
    private val painter: LatexPainter,
    private val em: Float,
    private val color: Int,
) : ReplacementSpan() {
    override fun getSize(paint: Paint, text: CharSequence?, start: Int, end: Int, fm: Paint.FontMetricsInt?): Int {
        val ascent = layout.height * em
        val descent = layout.depth * em
        if (fm != null) {
            val base = paint.fontMetricsInt
            fm.ascent = min(base.ascent, -ceil(ascent).toInt())
            fm.descent = max(base.descent, ceil(descent).toInt())
            fm.top = fm.ascent
            fm.bottom = fm.descent
        }
        return ceil(layout.width * em).toInt().coerceAtLeast(1)
    }

    override fun draw(
        canvas: Canvas,
        text: CharSequence?,
        start: Int,
        end: Int,
        x: Float,
        top: Int,
        y: Int,
        bottom: Int,
        paint: Paint,
    ) {
        var cursor = x
        for (index in 0 until layout.chunkCount) {
            painter.drawChunk(canvas, layout, index, cursor, y.toFloat(), em, color)
            cursor += layout.chunkWidth(index) * em
        }
    }
}

/**
 * 把解析后的内联片段转成可交给 StaticLayout 的 Spannable：
 * 颜色 / 背景 / 字号 / 粗斜体 / 字体 / 下划线 / 删除线 / 上下标全部落成对应 Span，公式落成 [ShareLatexInlineSpan]。
 */
private fun piecesToSpannable(
    pieces: List<AiShareInlinePiece>,
    baseSizePx: Float,
    latex: ShareLatexFactory,
): CharSequence {
    val out = SpannableStringBuilder()
    for (piece in pieces) {
        when (piece) {
            is AiShareInlinePiece.Text -> {
                val start = out.length
                out.append(piece.text)
                applyAiShareTextStyle(out, start, out.length, piece.style, baseSizePx)
            }

            is AiShareInlinePiece.Formula -> {
                val layout = latex.layout(piece.formula, display = false)
                val span = ShareLatexInlineSpan(
                    layout = layout,
                    painter = latex.painter,
                    em = piece.style.sizePx * DefaultMathScale,
                    color = piece.style.color,
                )
                out.append("\uFFFC")
                out.setSpan(span, out.length - 1, out.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
            }

            is AiShareInlinePiece.Image -> {
                // 图片正常会被切成独立图片块；仅当它嵌在表格单元格等无法独占一行的位置时显示 alt 文本。
                val alt = piece.image.alt.orEmpty()
                if (alt.isNotEmpty()) {
                    val start = out.length
                    out.append(alt)
                    applyAiShareTextStyle(out, start, out.length, piece.style, baseSizePx)
                }
            }
        }
    }
    return out
}

private fun applyAiShareTextStyle(
    out: SpannableStringBuilder,
    start: Int,
    end: Int,
    style: AiShareTextStyle,
    baseSizePx: Float,
) {
    if (start >= end) return
    val flags = Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
    out.setSpan(ForegroundColorSpan(style.color), start, end, flags)
    style.background?.let { out.setSpan(BackgroundColorSpan(it), start, end, flags) }
    if (style.bold || style.italic) {
        val mask = (if (style.bold) Typeface.BOLD else 0) or (if (style.italic) Typeface.ITALIC else 0)
        out.setSpan(StyleSpan(mask), start, end, flags)
    }
    when (style.fontFamily) {
        AiShareFontFamily.Monospace -> out.setSpan(TypefaceSpan("monospace"), start, end, flags)
        AiShareFontFamily.Serif -> out.setSpan(TypefaceSpan("serif"), start, end, flags)
        AiShareFontFamily.Cursive -> out.setSpan(TypefaceSpan("casual"), start, end, flags)
        AiShareFontFamily.Sans -> Unit
    }
    if (baseSizePx > 0f && style.sizePx > 0f && kotlin.math.abs(style.sizePx - baseSizePx) > 0.01f) {
        out.setSpan(RelativeSizeSpan(style.sizePx / baseSizePx), start, end, flags)
    }
    if (style.underline) out.setSpan(UnderlineSpan(), start, end, flags)
    if (style.strikeThrough) out.setSpan(StrikethroughSpan(), start, end, flags)
    when (style.baseline) {
        AiShareBaseline.Subscript -> out.setSpan(SubscriptSpan(), start, end, flags)
        AiShareBaseline.Superscript -> out.setSpan(SuperscriptSpan(), start, end, flags)
        AiShareBaseline.None -> Unit
    }
}

private fun TextAlign?.toLayoutAlignment(): Layout.Alignment = when (this) {
    TextAlign.Center -> Layout.Alignment.ALIGN_CENTER
    TextAlign.End, TextAlign.Right -> Layout.Alignment.ALIGN_OPPOSITE
    else -> Layout.Alignment.ALIGN_NORMAL
}

/** 测量一行文本的自然宽度（支持粗体、相对字号和行内公式占位 Span）。 */
private fun intrinsicTextWidth(text: CharSequence, paint: TextPaint): Float {
    if (text.isEmpty()) return 0f
    val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, 100_000)
        .setIncludePad(false)
        .setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE)
        .build()
    var width = 0f
    for (line in 0 until layout.lineCount) width = max(width, layout.getLineWidth(line))
    return width
}

private data class ShareContent(
    val ops: List<ShareOp>,
    val breaks: List<Int>,
    val height: Int,
    val images: List<Bitmap>,
)

private class ShareContentBuilder(
    private val context: Context,
    private val palette: SharePalette,
    private val messages: List<AiChatMessage>,
    private val includeThinkingAndTools: Boolean,
    private val isCancelled: () -> Boolean = { false },
) {
    private val ops = mutableListOf<ShareOp>()
    private val breaks = sortedSetOf<Int>()
    private val imageCache = HashMap<String, Bitmap?>()
    private val images = mutableListOf<Bitmap>()
    private var decodedImagePixels = 0L
    // 一次会话里同一张图片可能同时出现在工具消息/UI 卡片/轮次末尾，记录已绘制的路径避免重复占位。
    private val renderedImagePaths = HashSet<String>()
    // LaTeX 排版器与语法高亮器都只在本次渲染线程内串行使用（两者都不是线程安全的）；
    // 懒加载，没用到公式 / 代码块时不必初始化整套 KaTeX 字体和语言规则。
    private val latex = ShareLatexFactory(context)
    private val codeHighlighter by lazy { CodeHighlighter() }
    private val rootContext = ShareBlockContext(
        AiShareTextStyle(color = palette.text, sizePx = SHARE_BODY_TEXT_SIZE_PX),
    )

    /** 位图进入缓存 / 绘制列表前统一走像素预算；超预算立即回收并回退成占位块，避免多图累计 OOM。 */
    private fun claimImageBudget(bitmap: Bitmap?): Bitmap? {
        bitmap ?: return null
        if (!shareDecodeWithinBudget(decodedImagePixels, bitmap.width, bitmap.height)) {
            if (!bitmap.isRecycled) bitmap.recycle()
            return null
        }
        decodedImagePixels += bitmap.width.toLong() * bitmap.height.toLong()
        return bitmap
    }

    fun build(): ShareContent {
        try {
            var cursor = 0
            // 与聊天页共用同一套轮次分组：同一轮的助手/工具/卡片放在一起渲染，
            // 才能按正文中的 `[[ui_card:<id>]]` 标记把 UI 卡片插到对应段落位置。
            buildAiTimeline(messages).forEach { entry ->
                if (isCancelled()) throw InterruptedException("Share image cancelled")
                cursor = when (entry) {
                    is AiTimelineEntry.Single -> when (entry.message.role) {
                        AiMessageRole.USER -> addUserQuestion(
                            entry.message.content,
                            entry.message.images,
                            entry.message.files,
                            cursor,
                        )
                        AiMessageRole.ERROR -> addErrorMessage(entry.message, cursor)
                        else -> addTurn(listOf(entry.message), cursor)
                    }
                    is AiTimelineEntry.Turn -> addTurn(entry.messages, cursor)
                    // 分享图只画真实消息；摘要卡片只在聊天页顶部展示，不进入消息列表，这里保持游标不动。
                    is AiTimelineEntry.Summary -> cursor
                }
            }
            if (cursor <= 0) cursor = 1
            breaks += cursor
            return ShareContent(ops, breaks.toList(), cursor, images.toList())
        } catch (t: Throwable) {
            images.forEach { image -> if (!image.isRecycled) image.recycle() }
            throw t
        }
    }

    /**
     * 渲染一整轮对话：正文按卡片标记切段，在标记位置绘制导航/能力/刷入/图片等 UI 卡片；
     * 没有写标记的卡片与旧逻辑一致放到回复底部；同一张卡片/同一张图片只绘制一次。
     */
    private fun addTurn(turnMessages: List<AiChatMessage>, y: Int): Int {
        var cursor = y
        val before = cursor
        val view = buildAiTurnView(turnMessages)
        // 未被正文 `[[ui_card:<id>]]` 标记定位的卡片，按 placement 与聊天页时间线对齐分组：
        // - after_text：兜底到整轮回复底部（与 turn.trailingCards 口径一致）；
        // - before_text：保留在正文之前。分享图不按思维块逐步渲染卡片附加区，因此 before_text
        //   卡片统一排在本轮正文块之前、保持原顺序，既不与聊天页「正文前」语义冲突，也不会丢卡。
        val unplacedGroups = view.cardGroups.filter { it.cardId !in view.placedCardIds }
        val beforeTextGroups = unplacedGroups.filter { group ->
            group.messages.any { it.cardPlacement == AiCardPlacement.BEFORE_TEXT }
        }
        val afterTextGroups = unplacedGroups.filter { group ->
            group.messages.none { it.cardPlacement == AiCardPlacement.BEFORE_TEXT }
        }
        beforeTextGroups.forEach { group ->
            cursor = addCardGroup(group, cursor)
        }
        view.blocks.forEach { block ->
            if (isCancelled()) throw InterruptedException("Share image cancelled")
            when (block) {
                is AiTurnBlock.Thinking -> {
                    if (!includeThinkingAndTools) return@forEach
                    var thinkingLabelAdded = false
                    block.steps.forEach { step ->
                        when (step) {
                            is AiThinkingStep.Reasoning -> {
                                val text = stripAiCardMarkers(step.text).trim()
                                if (text.isNotEmpty()) {
                                    if (!thinkingLabelAdded) {
                                        cursor = addSubheading(
                                            context.getString(R.string.ai_share_thinking_label),
                                            cursor,
                                        )
                                        thinkingLabelAdded = true
                                    }
                                    cursor = addBlocks(
                                        parseAiShareMarkdown(
                                            truncateShareText(text, SHARE_PROCESS_TEXT_LIMIT),
                                        ).blocks,
                                        0,
                                        cursor,
                                        SHARE_CONTENT_WIDTH,
                                    )
                                }
                            }
                            is AiThinkingStep.Tool -> {
                                cursor = addToolProcess(step.message, cursor)
                            }
                        }
                    }
                }

                is AiTurnBlock.Content -> {
                    val segments = view.contentSegments[block.key]
                        ?: listOf(AiContentSegment.Markdown(block.text, 0))
                    segments.forEach { segment ->
                        if (isCancelled()) throw InterruptedException("Share image cancelled")
                        when (segment) {
                            is AiContentSegment.Markdown -> {
                                // 与聊天页一致：帮助引用语法收敛到底部参考引用卡，正文不显示原始标记。
                                val text = stripHelpCitationMarkup(segment.text).trim()
                                if (text.isNotEmpty()) {
                                    cursor = addBlocks(
                                        parseAiShareMarkdown(
                                            truncateShareText(text, SHARE_BODY_TEXT_LIMIT),
                                        ).blocks,
                                        0,
                                        cursor,
                                        SHARE_CONTENT_WIDTH,
                                    )
                                }
                            }
                            is AiContentSegment.Cards -> {
                                cursor = addCardGroup(segment.group, cursor)
                            }
                        }
                    }
                }
            }
        }

        // 未定位的 after_text 卡片兜底到回复底部；before_text 已排在正文之前，不在此重复绘制。
        afterTextGroups.forEach { group ->
            cursor = addCardGroup(group, cursor)
        }

        // 助手/工具产生的图片统一兜底：已随卡片画过的路径会被 renderedImagePaths 去重。
        val remaining = collectMessageImagePaths(turnMessages.filter { it.role != AiMessageRole.USER })
        cursor = addImagesOnce(remaining, cursor)

        // 底部参考引用：与聊天页共用同一份来源合并逻辑（网页来源 + 内置帮助引用）。
        val citationItems = buildAiCitationItems(context, view.sources, view.helpCitations)
        if (citationItems.isNotEmpty()) {
            cursor = addCitationsCard(citationItems, cursor)
        }
        return if (cursor > before) cursor + SHARE_MESSAGE_GAP else cursor
    }

    /** 分享图片底部「参考引用」卡：标题 + 编号列表，与聊天页的展开态列表信息一致。 */
    private fun addCitationsCard(items: List<AiCitationItem>, y: Int): Int {
        val pad = 24
        val gap = 10
        val innerWidth = SHARE_CONTENT_WIDTH - pad * 2
        val titlePaint = textPaint(28f, palette.text, bold = true)
        val bodyPaint = textPaint(24f, palette.text)
        val titleLayout = layoutOf(
            SpannableString(context.getString(R.string.ai_share_citations_title)),
            titlePaint,
            innerWidth,
            1.25f,
        )
        val bodyLayouts = items.mapIndexed { index, item ->
            val label = buildString {
                append(index + 1).append(". ").append(item.title)
                if (!item.isHelp && item.subtitle.isNotBlank() && item.subtitle != item.title) {
                    append("\n").append(item.subtitle)
                }
            }
            layoutOf(
                SpannableString(wrapLongLines(label, bodyPaint, innerWidth)),
                bodyPaint,
                innerWidth,
                1.35f,
            )
        }
        val bodyHeight = bodyLayouts.sumOf { it.height } + gap * (bodyLayouts.size - 1).coerceAtLeast(0)
        val height = pad * 2 + titleLayout.height + gap + bodyHeight
        val top = y
        val bottom = y + height
        ops += ShareRectOp(0, top, SHARE_CONTENT_WIDTH, bottom, palette.codeBg, 24f, palette.border, 2f)
        var cursor = top + pad
        ops += ShareTextOp(titleLayout, pad, cursor)
        cursor += titleLayout.height + gap
        bodyLayouts.forEach { layout ->
            ops += ShareTextOp(layout, pad, cursor)
            cursor += layout.height + gap
        }
        breaks += top
        breaks += bottom
        return bottom + 18
    }

    private fun addToolProcess(message: AiChatMessage, y: Int): Int {
        var cursor = y
        val name = message.toolName?.takeIf { it.isNotBlank() } ?: "tool"
        cursor = addSubheading(context.getString(R.string.ai_share_tool_label, name), cursor)
        val args = message.toolArguments.trim()
        if (args.isNotEmpty()) {
            cursor = addProcessText(
                context.getString(R.string.ai_share_tool_args_label),
                truncateShareText(args, SHARE_TOOL_TEXT_LIMIT),
                cursor,
            )
        }
        val result = stripAiCardMarkers(message.content).trim()
        if (result.isNotEmpty()) {
            cursor = addProcessText(
                context.getString(R.string.ai_share_tool_result_label),
                truncateShareText(result, SHARE_TOOL_TEXT_LIMIT),
                cursor,
            )
        }
        return cursor
    }

    private fun addImagesOnce(paths: List<String>, y: Int): Int {
        val fresh = paths.filter { raw ->
            val trimmed = raw.trim()
            trimmed.isNotEmpty() && renderedImagePaths.add(trimmed)
        }
        return addAssistantImages(fresh, 0, y, SHARE_CONTENT_WIDTH)
    }

    /** 按 cardId 分组绘制卡片：导航卡 / 能力权限卡 / 刷入卡 / 图片条。 */
    private fun addCardGroup(group: AiCardGroup, y: Int): Int {
        var cursor = y
        group.messages.forEach { message ->
            if (isCancelled()) throw InterruptedException("Share image cancelled")
            message.navigation?.let { navigation ->
                cursor = addNavigationCard(navigation, message.navigationTitle, cursor)
            }
            message.capability?.let { capability ->
                cursor = addCapabilityCard(capability, cursor)
            }
            if (message.flashId != null || message.flashSnapshot != null) {
                cursor = addFlashCard(message, cursor)
            }
            val paths = collectMessageImagePaths(listOf(message))
            if (paths.isNotEmpty()) {
                // 图片条/工具图片本身就是聊天里的图片卡片；按标记位置绘制，后续不再重复。
                cursor = addImagesOnce(paths, cursor)
            }
        }
        return cursor
    }

    private fun addNavigationCard(
        navigation: AiNavigationTarget,
        navigationTitle: String?,
        y: Int,
    ): Int {
        val title = navigationTitle.orEmpty().trim()
        val compactLabel = context.getString(R.string.ai_go_to_page, title).trim()
        val pad = 22
        val iconSize = 64
        val gap = 20
        val arrowSpace = 34
        val innerWidth = SHARE_CONTENT_WIDTH - pad * 2
        val compactTextWidth = max(80, innerWidth - iconSize - gap - arrowSpace)
        val textPaint = textPaint(30f, palette.text, bold = true)
        val stacked = aiNavigationTitleMode(
            targetLabel = title,
            compactLabelWidthPx = textPaint.measureText(compactLabel),
            availableCompactWidthPx = compactTextWidth.toFloat(),
        ) == AiNavigationTitleMode.Stacked
        val top = y
        if (stacked) {
            val action = context.getString(
                if (isSettingsNavigationTarget(navigation)) {
                    R.string.ai_go_to_settings_action
                } else {
                    R.string.ai_go_to_page_action
                }
            )
            val actionPaint = textPaint(26f, withAlpha(palette.text, 0.72f), bold = true)
            // 页面名独占下一行并占满整行宽度（只给右箭头留位置），不限行数、不省略。
            val targetWidth = max(120, innerWidth - gap - arrowSpace)
            val targetLayout = layoutOf(
                SpannableString(wrapLongLines(title, textPaint, targetWidth)),
                textPaint,
                targetWidth,
                1.25f,
            )
            val actionLayout = layoutOf(
                SpannableString(action),
                actionPaint,
                max(80, innerWidth - iconSize - gap),
                1.1f,
            )
            val headerHeight = max(iconSize, actionLayout.height)
            val rowGap = 14
            val height = pad * 2 + headerHeight + rowGap + targetLayout.height
            val bottom = top + height
            ops += ShareRectOp(0, top, SHARE_CONTENT_WIDTH, bottom, palette.accentSoft, 28f)
            val iconTop = top + pad + (headerHeight - iconSize) / 2
            drawNavigationBadge(pad, iconTop)
            val actionTop = top + pad + (headerHeight - actionLayout.height) / 2
            ops += ShareTextOp(actionLayout, pad + iconSize + gap, actionTop)
            ops += ShareTextOp(targetLayout, pad, top + pad + headerHeight + rowGap)
            drawNavigationChevron(top, height)
            breaks += top
            breaks += bottom
            return bottom + 18
        }
        val textLayout = layoutOf(
            SpannableString(wrapLongLines(compactLabel, textPaint, compactTextWidth)),
            textPaint,
            compactTextWidth,
            1.25f,
        )
        val height = max(iconSize, textLayout.height) + pad * 2
        val bottom = top + height
        ops += ShareRectOp(0, top, SHARE_CONTENT_WIDTH, bottom, palette.accentSoft, 28f)
        val iconTop = top + (height - iconSize) / 2
        drawNavigationBadge(pad, iconTop)
        val textTop = top + (height - textLayout.height) / 2
        ops += ShareTextOp(textLayout, pad + iconSize + gap, textTop)
        drawNavigationChevron(top, height)
        breaks += top
        breaks += bottom
        return bottom + 18
    }

    private fun drawNavigationBadge(pad: Int, iconTop: Int) {
        val iconSize = 64
        ops += ShareRectOp(pad, iconTop, pad + iconSize, iconTop + iconSize, palette.cardBg, 18f)
        // 图标徽标：右上箭头（避免依赖 emoji 字体）。
        val arrowColor = palette.accent
        val ax = pad + 22f
        val ay = iconTop + 42f
        ops += ShareLineOp(ax, ay, ax + 20f, ay - 20f, arrowColor, 4.5f)
        ops += ShareLineOp(ax + 8f, ay - 20f, ax + 20f, ay - 20f, arrowColor, 4.5f)
        ops += ShareLineOp(ax + 20f, ay - 8f, ax + 20f, ay - 20f, arrowColor, 4.5f)
    }

    /** 右侧 chevron：始终贴右并相对整张卡片垂直居中。 */
    private fun drawNavigationChevron(top: Int, height: Int) {
        val pad = 22
        val cx = SHARE_CONTENT_WIDTH - pad - 16f
        val cy = top + height / 2f
        val chevronColor = withAlpha(palette.accent, 0.78f)
        ops += ShareLineOp(cx - 8f, cy - 12f, cx + 4f, cy, chevronColor, 4f)
        ops += ShareLineOp(cx + 4f, cy, cx - 8f, cy + 12f, chevronColor, 4f)
    }

    private fun addCapabilityCard(capability: AiCapability, y: Int): Int {
        val title = context.getString(R.string.ai_capability_needed)
        val hint = context.getString(R.string.ai_capability_hint)
        val label = runCatching { context.getString(capability.labelRes()) }.getOrDefault(capability.name)
        val pad = 24
        val titlePaint = textPaint(30f, palette.text, bold = true)
        val bodyPaint = textPaint(26f, palette.text)
        val labelPaint = textPaint(26f, palette.accent, bold = true)
        val innerWidth = SHARE_CONTENT_WIDTH - pad * 2
        val titleLayout = layoutOf(SpannableString(wrapLongLines(title, titlePaint, innerWidth)), titlePaint, innerWidth, 1.25f)
        val hintLayout = layoutOf(SpannableString(wrapLongLines(hint, bodyPaint, innerWidth)), bodyPaint, innerWidth, 1.35f)
        val labelLayout = layoutOf(SpannableString(wrapLongLines(label, labelPaint, innerWidth)), labelPaint, innerWidth, 1.25f)
        val height = pad * 2 + titleLayout.height + 10 + hintLayout.height + 16 + labelLayout.height
        val top = y
        val bottom = y + height
        ops += ShareRectOp(0, top, SHARE_CONTENT_WIDTH, bottom, palette.codeBg, 24f, palette.border, 2f)
        var cursor = top + pad
        ops += ShareTextOp(titleLayout, pad, cursor)
        cursor += titleLayout.height + 10
        ops += ShareTextOp(hintLayout, pad, cursor)
        cursor += hintLayout.height + 16
        ops += ShareTextOp(labelLayout, pad, cursor)
        breaks += top
        breaks += bottom
        return bottom + 18
    }

    private fun addFlashCard(message: AiChatMessage, y: Int): Int {
        val snapshot = message.flashSnapshot
        val title = snapshot?.displayName?.takeIf { it.isNotBlank() }
            ?: message.toolName?.takeIf { it.isNotBlank() }?.let { context.getString(R.string.ai_share_tool_label, it) }
            ?: context.getString(R.string.ai_share_tool_label, "flash")
        val detail = buildString {
            val text = snapshot?.text?.trim().orEmpty()
            if (text.isNotEmpty()) append(text)
            val error = snapshot?.error?.trim().orEmpty()
            if (error.isNotEmpty()) {
                if (isNotEmpty()) append('\n')
                append(error)
            }
            if (isEmpty()) append(stripAiCardMarkers(message.content).trim())
        }.trim()
        val pad = 24
        val titlePaint = textPaint(30f, palette.accent, bold = true)
        val bodyPaint = textPaint(26f, palette.text)
        val innerWidth = SHARE_CONTENT_WIDTH - pad * 2
        val titleLayout = layoutOf(SpannableString(wrapLongLines(title, titlePaint, innerWidth)), titlePaint, innerWidth, 1.25f)
        val bodyLayout = if (detail.isEmpty()) null else layoutOf(
            SpannableString(wrapLongLines(truncateShareText(detail, SHARE_TOOL_TEXT_LIMIT), bodyPaint, innerWidth)),
            bodyPaint,
            innerWidth,
            1.35f,
        )
        val height = pad * 2 + titleLayout.height + (bodyLayout?.let { 10 + it.height } ?: 0)
        val top = y
        val bottom = y + height
        ops += ShareRectOp(0, top, SHARE_CONTENT_WIDTH, bottom, palette.accentSoft, 24f)
        ops += ShareTextOp(titleLayout, pad, top + pad)
        if (bodyLayout != null) {
            ops += ShareTextOp(bodyLayout, pad, top + pad + titleLayout.height + 10)
        }
        breaks += top
        breaks += bottom
        return bottom + 18
    }

    private fun addErrorMessage(message: AiChatMessage, y: Int): Int {
        val text = message.content.trim()
        if (text.isEmpty()) return y
        var cursor = addSubheading(context.getString(R.string.ai_share_error_label), y, muted = true)
        val paint = textPaint(28f, palette.muted)
        cursor = addText(
            SpannableString(truncateShareText(text, SHARE_PROCESS_TEXT_LIMIT)),
            paint,
            0,
            cursor,
            SHARE_CONTENT_WIDTH,
            1.45f,
            18,
        )
        return cursor + SHARE_MESSAGE_GAP
    }

    private fun addProcessText(label: String, text: String, y: Int): Int {
        val labelPaint = textPaint(22f, palette.muted, bold = true)
        val labelLayout = layoutOf(label, labelPaint, SHARE_CONTENT_WIDTH, 1f)
        ops += ShareTextOp(labelLayout, 0, y)
        breaks += y
        breaks += y + labelLayout.height
        val bodyPaint = textPaint(26f, palette.text)
        val wrapped = wrapLongLines(text, bodyPaint, SHARE_CONTENT_WIDTH)
        return addText(SpannableString(wrapped), bodyPaint, 0, y + labelLayout.height + 6, SHARE_CONTENT_WIDTH, 1.45f, 16)
    }

    private fun addSubheading(label: String, y: Int, muted: Boolean = false): Int {
        val paint = textPaint(24f, if (muted) palette.muted else palette.accent, bold = true)
        val layout = layoutOf(label, paint, SHARE_CONTENT_WIDTH, 1f)
        ops += ShareTextOp(layout, 0, y)
        breaks += y
        breaks += y + layout.height
        return y + layout.height + 14
    }

    private fun addUserQuestion(text: String, questionImages: List<AiImage>, questionFiles: List<AiFileAttachment>, y: Int): Int {
        val labelPaint = textPaint(24f, palette.accent, bold = true)
        val labelText = context.getString(R.string.ai_share_user_label)
        val labelWidth = labelPaint.measureText(labelText).toInt()
        // 「我的提问」贴着内容区右边，和下面右对齐的气泡视觉归属一致。
        val labelLeft = max(0, SHARE_CONTENT_WIDTH - labelWidth)
        var cursor = addText(labelText, labelPaint, labelLeft, y, labelWidth + 2, 1f, 14)
        val bubblePadding = 26
        // 气泡宽度跟内容走：短问题是一个靠右的小气泡，长问题最多占内容区 86%，与聊天页的用户气泡一致。
        val maxBubbleWidth = (SHARE_CONTENT_WIDTH * 0.86f).toInt()
        val innerMax = maxBubbleWidth - bubblePadding * 2
        val bodyPaint = textPaint(34f, palette.userText)
        // 只发文件时消息正文是「已发送 N 个文件」占位文案，下面已经画了真实文件卡片，不再重复显示这行字。
        val fileOnlyPlaceholder = if (questionFiles.isNotEmpty()) {
            context.getString(R.string.ai_file_only_message, questionFiles.size)
        } else {
            null
        }
        val shownText = text.trim().takeUnless {
            it.isEmpty() || (fileOnlyPlaceholder != null && it == fileOnlyPlaceholder)
        }.orEmpty()
        val body = if (shownText.isNotEmpty()) {
            val wrapped = wrapLongLines(
                truncateShareText(shownText, SHARE_BODY_TEXT_LIMIT),
                bodyPaint,
                innerMax,
            )
            layoutOf(SpannableString(wrapped), bodyPaint, innerMax, 1.45f)
        } else {
            null
        }
        val grid = if (questionImages.isNotEmpty()) layoutUserThumbs(questionImages, innerMax) else null
        val chips = if (questionFiles.isNotEmpty()) layoutUserFiles(questionFiles, innerMax) else emptyList()
        val textWidth = body?.let { layout ->
            (0 until layout.lineCount).maxOfOrNull { layout.getLineWidth(it) }?.toInt() ?: 0
        } ?: 0
        val filesHeight = if (chips.isEmpty()) 0 else {
            chips.size * FILE_CHIP_HEIGHT + (chips.size - 1) * FILE_CHIP_GAP
        }
        val contentWidth = maxOf(textWidth, grid?.width ?: 0, if (chips.isEmpty()) 0 else innerMax)
        val gap = 16
        var parts = 0
        if (grid != null) parts++
        if (chips.isNotEmpty()) parts++
        if (body != null) parts++
        val gapsHeight = if (parts > 1) (parts - 1) * gap else 0
        val innerHeight = (grid?.height ?: 0) + filesHeight + (body?.height ?: 0) + gapsHeight
        val bubbleWidth = min(maxBubbleWidth, max(bubblePadding * 2, contentWidth + bubblePadding * 2 + 2))
        val bubbleLeft = SHARE_CONTENT_WIDTH - bubbleWidth
        val bubbleHeight = innerHeight + bubblePadding * 2
        ops += ShareRectOp(bubbleLeft, cursor, SHARE_CONTENT_WIDTH, cursor + bubbleHeight, palette.userBubble, 26f)
        val innerLeft = bubbleLeft + bubblePadding
        var innerCursor = cursor + bubblePadding
        val innerWidth = bubbleWidth - bubblePadding * 2

        if (grid != null) {
            for (item in grid.items) {
                val itemTop = innerCursor + item.top
                val itemLeft = innerLeft + item.left
                if (item.bitmap != null) {
                    if (images.none { it === item.bitmap }) images += item.bitmap
                    ops += ShareImageOp(item.bitmap, itemLeft, itemTop, item.width, item.height, 16f)
                    breaks += itemTop
                    breaks += itemTop + item.height
                } else {
                    val unavailable = context.getString(R.string.ai_share_image_unavailable)
                    val hintPaint = textPaint(24f, withAlpha(palette.userText, 0.82f))
                    val fitted = TextUtils.ellipsize(
                        unavailable,
                        hintPaint,
                        (item.width - 20).coerceAtLeast(20).toFloat(),
                        TextUtils.TruncateAt.END,
                    ).toString()
                    val hintLayout = layoutOf(fitted, hintPaint, item.width, 1f)
                    ops += ShareRectOp(itemLeft, itemTop, itemLeft + item.width, itemTop + item.height, palette.userChipBg, 14f)
                    val hintWidth = hintPaint.measureText(fitted).toInt()
                    ops += ShareTextOp(
                        hintLayout,
                        itemLeft + max(0, (item.width - hintWidth) / 2),
                        itemTop + max(0, (item.height - hintLayout.height) / 2),
                    )
                    breaks += itemTop
                    breaks += itemTop + item.height
                }
            }
            innerCursor += grid.height + (if (chips.isNotEmpty() || body != null) gap else 0)
        }

        if (chips.isNotEmpty()) {
            val iconLeft = innerLeft + FILE_CHIP_PAD_H
            val namePaint = textPaint(28f, palette.userText)
            val sizePaint = textPaint(22f, withAlpha(palette.userText, 0.72f))
            val iconStroke = withAlpha(palette.userText, 0.85f)
            val iconFill = withAlpha(palette.userText, 0.16f)
            for (chip in chips) {
                val chipTop = innerCursor
                ops += ShareRectOp(innerLeft, chipTop, innerLeft + innerWidth, chipTop + FILE_CHIP_HEIGHT, palette.userChipBg, 16f)
                // 文档图标：圆角纸张轮廓 + 两条短横线，避免依赖 emoji 字体。
                val iconTop = chipTop + (FILE_CHIP_HEIGHT - FILE_ICON_HEIGHT) / 2
                ops += ShareRectOp(
                    iconLeft, iconTop, iconLeft + FILE_ICON_WIDTH, iconTop + FILE_ICON_HEIGHT,
                    iconFill, 5f, iconStroke, 2.5f,
                )
                val lineLeft = iconLeft + 6f
                ops += ShareLineOp(lineLeft, iconTop + 12f, lineLeft + 12f, iconTop + 12f, iconStroke, 2f)
                ops += ShareLineOp(lineLeft, iconTop + 20f, lineLeft + 9f, iconTop + 20f, iconStroke, 2f)
                val nameTop = chipTop + max(0, (FILE_CHIP_HEIGHT - chip.nameLayout.height) / 2)
                ops += ShareTextOp(chip.nameLayout, iconLeft + FILE_ICON_WIDTH + 14, nameTop)
                if (chip.sizeLayout != null) {
                    val sizeLeft = innerLeft + innerWidth - FILE_CHIP_PAD_H - chip.sizeWidth
                    val sizeTop = chipTop + max(0, (FILE_CHIP_HEIGHT - chip.sizeLayout.height) / 2)
                    ops += ShareTextOp(chip.sizeLayout, sizeLeft, sizeTop)
                }
                breaks += chipTop
                breaks += chipTop + FILE_CHIP_HEIGHT
                innerCursor += FILE_CHIP_HEIGHT + FILE_CHIP_GAP
            }
            innerCursor -= FILE_CHIP_GAP
            if (body != null) innerCursor += gap
        }

        if (body != null) {
            ops += ShareTextOp(body, innerLeft, innerCursor)
            for (line in 0 until body.lineCount) breaks += innerCursor + body.getLineBottom(line)
        }
        breaks += cursor + bubbleHeight
        cursor += bubbleHeight + 36
        // 气泡下方用「AI 回复」标签标出下面这段是助手说的；不加分隔线，保持画面干净。
        return addAssistantLabel(cursor)
    }

    private fun layoutUserThumbs(userImages: List<AiImage>, maxWidth: Int): UserThumbGrid {
        val placed = userImages.map { image -> claimImageBudget(decodeShareUserImage(image)) }
        // 提前登记到统一回收列表，避免构建中途异常时缩略图位图漏回收。
        placed.forEach { bitmap -> if (bitmap != null && images.none { it === bitmap }) images += bitmap }
        val items = mutableListOf<UserThumbItem>()
        var rowLeft = 0
        var rowTop = 0
        var rowHeight = 0
        var gridWidth = 0
        for (bitmap in placed) {
            val width: Int
            val height: Int
            if (bitmap != null) {
                val scale = min(USER_THUMB_BOX_W.toFloat() / bitmap.width.coerceAtLeast(1), USER_THUMB_BOX_H.toFloat() / bitmap.height.coerceAtLeast(1))
                width = max(1, (bitmap.width * scale).toInt())
                height = max(1, (bitmap.height * scale).toInt())
            } else {
                width = USER_THUMB_PLACEHOLDER_W
                height = USER_THUMB_PLACEHOLDER_H
            }
            if (rowLeft > 0 && rowLeft + USER_THUMB_GAP + width > maxWidth) {
                gridWidth = max(gridWidth, rowLeft)
                rowLeft = 0
                rowTop += rowHeight + USER_THUMB_GAP
                rowHeight = 0
            }
            items += UserThumbItem(bitmap, rowLeft, rowTop, width, height)
            rowLeft += width + USER_THUMB_GAP
            rowHeight = max(rowHeight, height)
        }
        gridWidth = max(gridWidth, rowLeft - USER_THUMB_GAP)
        return UserThumbGrid(items, max(0, gridWidth), rowTop + rowHeight)
    }

    private fun layoutUserFiles(files: List<AiFileAttachment>, innerWidth: Int): List<UserFileChip> {
        val namePaint = textPaint(28f, palette.userText)
        val sizePaint = textPaint(22f, withAlpha(palette.userText, 0.72f))
        val fallbackName = context.getString(R.string.ai_share_file_fallback)
        return files.map { file ->
            val rawSize = if (file.sizeBytes > 0) Formatter.formatShortFileSize(context, file.sizeBytes) else null
            val sizeWidth = if (rawSize != null) sizePaint.measureText(rawSize).toInt() else 0
            val sizeLayout = if (rawSize != null) layoutOf(rawSize, sizePaint, sizeWidth + 2, 1f) else null
            var nameMax = innerWidth - FILE_CHIP_PAD_H * 2 - FILE_ICON_WIDTH - 14
            if (rawSize != null) nameMax -= sizeWidth + 14
            val useSize = rawSize != null && nameMax >= 120
            if (!useSize) nameMax = innerWidth - FILE_CHIP_PAD_H * 2 - FILE_ICON_WIDTH - 14
            val name = file.name.trim().ifBlank { fallbackName }
            val fitted = TextUtils.ellipsize(name, namePaint, max(1, nameMax).toFloat(), TextUtils.TruncateAt.MIDDLE).toString()
            val nameLayout = layoutOf(fitted, namePaint, max(1, nameMax), 1f)
            UserFileChip(nameLayout, if (useSize) sizeLayout else null, if (useSize) sizeWidth else 0)
        }
    }

    private fun addAssistantImages(paths: List<String>, x: Int, y: Int, width: Int): Int {
        var cursor = y
        for (raw in paths) {
            if (isCancelled()) throw InterruptedException("Share image cancelled")
            val path = raw.trim()
            if (path.isEmpty()) continue
            val bitmap = imageCache.getOrPut("local:$path") {
                claimImageBudget(runCatching { loadShareLocalImage(context, path) }.getOrNull())
            }
            if (bitmap == null) {
                val label = "🖼 " + (File(path).name.ifBlank { path }).take(160)
                cursor = addPlaceholderLabel(label, x, cursor, width)
                continue
            }
            if (images.none { it === bitmap }) images += bitmap
            val scale = min(
                width.toFloat() / bitmap.width.coerceAtLeast(1),
                SHARE_IMAGE_MAX_HEIGHT.toFloat() / bitmap.height.coerceAtLeast(1),
            ).coerceAtMost(1f)
            val displayW = max(1, (bitmap.width * scale).toInt())
            val displayH = max(1, (bitmap.height * scale).toInt())
            val left = x + (width - displayW) / 2
            ops += ShareImageOp(bitmap, left, cursor, displayW, displayH, radius = 20f)
            breaks += cursor
            breaks += cursor + displayH
            cursor += displayH + 24
        }
        return cursor
    }

    private fun addPlaceholderLabel(label: String, x: Int, y: Int, width: Int): Int {
        val paint = textPaint(26f, palette.muted)
        val padding = 16
        val layout = layoutOf(label, paint, width - padding * 2, 1.35f)
        val height = layout.height + padding * 2
        ops += ShareRectOp(x, y, x + width, y + height, palette.codeBg, 14f, palette.border, 2f)
        ops += ShareTextOp(layout, x + padding, y + padding)
        breaks += y
        for (line in 0 until layout.lineCount) breaks += y + padding + layout.getLineBottom(line)
        breaks += y + height
        return y + height + 24
    }

    private fun addAssistantLabel(y: Int): Int {
        val paint = textPaint(24f, palette.accent, bold = true)
        val labelText = context.getString(R.string.ai_share_assistant_label)
        val layout = layoutOf(labelText, paint, SHARE_CONTENT_WIDTH, 1f)
        ops += ShareTextOp(layout, 0, y)
        breaks += y
        for (line in 0 until layout.lineCount) breaks += y + layout.getLineBottom(line)
        val end = y + layout.height + 18
        breaks += end
        return end
    }

    private fun addBlocks(
        blocks: List<MarkdownBlock>,
        x: Int,
        y: Int,
        width: Int,
        ctx: ShareBlockContext = rootContext,
        depth: Int = 0,
    ): Int {
        var cursor = y
        for (block in blocks) {
            if (isCancelled()) throw InterruptedException("Share image cancelled")
            cursor = when (block) {
                is MarkdownBlock.Paragraph -> addRichContent(
                    content = block.content,
                    ctx = applyBlockStyle(ctx, block.style),
                    x = x,
                    y = cursor,
                    width = width,
                    spacing = 1.55f,
                    after = 20,
                )

                is MarkdownBlock.Heading -> addHeading(block, ctx, x, cursor, width)
                is MarkdownBlock.CodeBlock -> addCodeBlock(block, x, cursor, width)
                is MarkdownBlock.Quote -> addQuote(block, ctx, x, cursor, width, depth)
                is MarkdownBlock.ListBlock -> addList(block, ctx, x, cursor, width, depth)
                is MarkdownBlock.Table -> addTable(block, ctx, x, cursor, width)
                MarkdownBlock.Divider -> addDivider(x, cursor, width)
                is MarkdownBlock.Details -> addDetails(block, ctx, x, cursor, width, depth)
                is MarkdownBlock.Container -> addBlocks(
                    blocks = block.children,
                    x = x,
                    y = cursor,
                    width = width,
                    ctx = applyBlockStyle(ctx, block.style),
                    depth = depth,
                )
            }
        }
        return cursor
    }

    /** 把 HTML 块样式（`<div style="color:…; text-align:…; line-height:…">` 等）合并进当前继承样式。 */
    private fun applyBlockStyle(ctx: ShareBlockContext, style: TextStyle?): ShareBlockContext {
        if (style == null) return ctx
        val merged = ctx.style.mergeTextStyle(style, SHARE_SP_TO_PX)
        val align = style.textAlign.takeIf { it != TextAlign.Unspecified } ?: ctx.align
        val lineHeight = resolveAiShareLineHeight(style.lineHeight, merged.sizePx) ?: ctx.lineHeight
        return ShareBlockContext(merged, align, lineHeight)
    }

    /**
     * 绘制一段富文本：先按聊天页同口径把内联节点解析成文字 + 公式 + 图片，再按切段结果依次交给
     * 静态文本布局、块级公式绘制和图片绘制。
     */
    private fun addRichContent(
        content: List<MarkdownInline>,
        ctx: ShareBlockContext,
        x: Int,
        y: Int,
        width: Int,
        spacing: Float,
        after: Int,
    ): Int {
        val pieces = resolveAiShareInline(
            content = content,
            base = ctx.style,
            linkColor = palette.accent,
            codeColor = palette.accent,
            codeBackground = palette.codeBg,
            spToPx = SHARE_SP_TO_PX,
        )
        val segments = groupAiShareInlineSegments(pieces) { formula ->
            val layout = latex.layout(formula.formula, display = false)
            layout.width * formula.style.sizePx * DefaultMathScale <= width
        }
        if (segments.isEmpty()) return y
        var cursor = y
        segments.forEachIndexed { index, segment ->
            val gap = if (index == segments.lastIndex) after else 16
            cursor = when (segment) {
                is AiShareInlineSegment.Runs -> addRuns(segment.pieces, ctx, x, cursor, width, spacing, gap)
                is AiShareInlineSegment.Block -> when (val piece = segment.piece) {
                    is AiShareInlinePiece.Image -> addMarkdownImage(piece.image, x, cursor, width)
                    is AiShareInlinePiece.Formula -> addLatexFormula(
                        formula = piece.formula,
                        style = piece.style,
                        x = x,
                        y = cursor,
                        width = width,
                        display = piece.display,
                    ) + 24

                    else -> cursor + gap
                }
            }
        }
        return cursor
    }

    private fun addRuns(
        pieces: List<AiShareInlinePiece>,
        ctx: ShareBlockContext,
        x: Int,
        y: Int,
        width: Int,
        spacing: Float,
        after: Int,
    ): Int {
        val text = piecesToSpannable(pieces, baseSizePx = ctx.style.sizePx, latex = latex)
        if (text.isBlank()) return y
        val paint = textPaint(
            size = ctx.style.sizePx,
            color = ctx.style.color,
            bold = ctx.style.bold,
            italic = ctx.style.italic,
            family = ctx.style.fontFamily,
        )
        return addText(
            text = text,
            paint = paint,
            x = x,
            y = y,
            width = width,
            spacing = ctx.lineHeight ?: spacing,
            after = after,
            align = ctx.align,
        )
    }

    private fun addHeading(block: MarkdownBlock.Heading, ctx: ShareBlockContext, x: Int, y: Int, width: Int): Int {
        val size = when (block.level) {
            1 -> 52f
            2 -> 44f
            3 -> 38f
            else -> 34f
        }
        val topGap = if (block.level == 1) 10 else 16
        // 与聊天页主题 headings 一致：标题默认粗体、字号放大，再叠加标题块自己的内联样式。
        val headingCtx = applyBlockStyle(
            ctx.copy(style = ctx.style.copy(sizePx = size, bold = true)),
            block.style,
        )
        if (block.content.plainText().isBlank()) return y
        return addRichContent(block.content, headingCtx, x, y + topGap, width, spacing = 1.25f, after = 20)
    }

    private fun addDivider(x: Int, y: Int, width: Int): Int {
        ops += ShareLineOp(x.toFloat(), (y + 8).toFloat(), (x + width).toFloat(), (y + 8).toFloat(), palette.border, 2f)
        breaks += y + 9
        return y + 34
    }

    private fun addMarkdownImage(image: MarkdownInline.Image, x: Int, y: Int, width: Int): Int {
        val url = image.url.trim()
        val bitmap = if (url.isEmpty()) null else imageCache.getOrPut(url) {
            claimImageBudget(runCatching { loadShareImage(url) }.getOrNull())
        }
        if (bitmap == null) return addImagePlaceholder(image, x, y, width)
        if (images.none { it === bitmap }) images += bitmap
        val scale = min(
            width.toFloat() / bitmap.width.coerceAtLeast(1),
            SHARE_IMAGE_MAX_HEIGHT.toFloat() / bitmap.height.coerceAtLeast(1),
        ).coerceAtMost(1f)
        val displayW = max(1, (bitmap.width * scale).toInt())
        val displayH = max(1, (bitmap.height * scale).toInt())
        val left = x + (width - displayW) / 2
        ops += ShareImageOp(bitmap, left, y, displayW, displayH, radius = 20f)
        // 图片本身不可拆行，上下各记一个断点，分页时整张图落到下一页而不是被腰斩。
        breaks += y
        breaks += y + displayH
        return y + displayH + 24
    }

    private fun addImagePlaceholder(image: MarkdownInline.Image, x: Int, y: Int, width: Int): Int {
        val raw = image.url.trim()
        val label = "🖼 " + (image.alt?.takeIf { it.isNotBlank() } ?: when {
            raw.startsWith("data:", ignoreCase = true) -> "图片"
            raw.isNotEmpty() -> raw.take(160)
            else -> ""
        })
        return addPlaceholderLabel(label, x, y, width)
    }

    private fun addCodeBlock(block: MarkdownBlock.CodeBlock, x: Int, y: Int, width: Int): Int {
        val code = block.code.trimEnd()
        if (code.isBlank()) return y
        val padding = 24
        val language = block.language?.trim().orEmpty()
        val label = language.uppercase().take(24)
        val labelPaint = textPaint(20f, palette.accent, bold = true)
        val labelLayout = if (label.isBlank()) null else layoutOf(label, labelPaint, width - padding * 2, 1f)
        val labelHeight = labelLayout?.let { it.height + 10 } ?: 0
        val codeWidth = width - padding * 2
        val fallbackColor = palette.codeHighlight.fallback.toArgb()
        val codePaint = textPaint(28f, fallbackColor, mono = true)
        // 代码行常无空格断点，先按字符宽度硬折；行首缩进随续行保留。
        val wrappedCode = wrapLongLines(code, codePaint, codeWidth)
        // 与聊天页同一套高亮器、同一份词法规则与配色（按代码底色明暗选 Atom One Light / Dark）。
        val codeText: CharSequence = if (wrappedCode.length <= MAX_HIGHLIGHTED_LENGTH) {
            runCatching {
                codeHighlighter.highlightToAnnotatedString(wrappedCode, language, palette.codeHighlight).toSpannable()
            }.getOrNull() ?: SpannableString(wrappedCode)
        } else {
            SpannableString(wrappedCode)
        }
        val codeLayout = layoutOf(codeText, codePaint, codeWidth, 1.35f)
        val top = y
        val height = padding * 2 + labelHeight + codeLayout.height
        ops += ShareRectOp(x, top, x + width, top + height, palette.codeBg, 18f, palette.border, 1f)
        if (labelLayout != null) {
            ops += ShareTextOp(labelLayout, x + padding, top + padding)
            for (line in 0 until labelLayout.lineCount) breaks += top + padding + labelLayout.getLineBottom(line)
        }
        val codeTop = top + padding + labelHeight
        ops += ShareTextOp(codeLayout, x + padding, codeTop)
        for (line in 0 until codeLayout.lineCount) breaks += codeTop + codeLayout.getLineBottom(line)
        breaks += top + height
        return top + height + 24
    }

    private fun addList(
        block: MarkdownBlock.ListBlock,
        ctx: ShareBlockContext,
        x: Int,
        y: Int,
        width: Int,
        depth: Int,
    ): Int {
        var cursor = y
        val itemGap = if (block.tight) 8 else 18
        block.items.forEachIndexed { index, item ->
            if (isCancelled()) throw InterruptedException("Share image cancelled")
            val checked = item.checked
            if (checked != null) {
                // 与聊天页一致：任务列表项用复选框代替项目符号，框体约一字高、垂直居中于首行。
                val box = (ctx.style.sizePx * 0.9f).roundToInt().coerceAtLeast(16)
                val markerColumn = box + 18
                val firstLineHeight = (ctx.style.sizePx * 1.4f).roundToInt()
                drawTaskCheckbox(x, cursor + (firstLineHeight - box) / 2, box, checked)
                val itemEnd = addBlocks(item.children, x + markerColumn, cursor, width - markerColumn, ctx, depth + 1)
                cursor = max(cursor + firstLineHeight, itemEnd) + itemGap
            } else {
                // 项目符号按嵌套层级轮换 • / ◦ / ▪，颜色与聊天页 markerColor 一致用主色。
                val marker = if (block.ordered) {
                    "${block.start + index}."
                } else {
                    SHARE_LIST_BULLETS[depth % SHARE_LIST_BULLETS.size]
                }
                val markerPaint = textPaint(ctx.style.sizePx, palette.accent)
                val markerWidth = max(44, ceil(markerPaint.measureText(marker)).toInt() + 16)
                val markerLayout = layoutOf(marker, markerPaint, markerWidth, 1f)
                val markerTop = cursor + 2
                ops += ShareTextOp(markerLayout, x, markerTop)
                for (line in 0 until markerLayout.lineCount) breaks += markerTop + markerLayout.getLineBottom(line)
                val itemEnd = addBlocks(item.children, x + markerWidth, cursor, width - markerWidth, ctx, depth + 1)
                cursor = max(cursor + markerLayout.height, itemEnd) + itemGap
            }
            breaks += cursor
        }
        return cursor
    }

    /** 任务列表复选框：浅主色底 + 主色勾，比例与聊天页 `TaskCheckbox` 一致（圆角 25%、勾宽 12%）。 */
    private fun drawTaskCheckbox(left: Int, top: Int, size: Int, checked: Boolean) {
        ops += ShareRectOp(
            left = left,
            top = top,
            right = left + size,
            bottom = top + size,
            fill = withAlpha(palette.accent, 0.12f),
            radius = size * 0.25f,
        )
        if (!checked) return
        val innerSize = size * 0.8f
        val innerLeft = left + size * 0.1f
        val innerTop = top + size * 0.1f
        val stroke = innerSize * 0.12f
        val p1x = innerLeft + innerSize * 0.2f
        val p1y = innerTop + innerSize * 0.52f
        val p2x = innerLeft + innerSize * 0.42f
        val p2y = innerTop + innerSize * 0.74f
        val p3x = innerLeft + innerSize * 0.8f
        val p3y = innerTop + innerSize * 0.3f
        ops += ShareLineOp(p1x, p1y, p2x, p2y, palette.accent, stroke)
        ops += ShareLineOp(p2x, p2y, p3x, p3y, palette.accent, stroke)
    }

    private fun addQuote(
        block: MarkdownBlock.Quote,
        ctx: ShareBlockContext,
        x: Int,
        y: Int,
        width: Int,
        depth: Int,
    ): Int {
        val startIndex = ops.size
        // 与聊天页一致：引用条用分割线色，引用正文按 75% 不透明度显示。
        val quoteCtx = ctx.copy(style = ctx.style.copy(color = withAlpha(ctx.style.color, 0.75f)))
        val inner = addBlocks(block.children, x + 26, y + 14, width - 52, quoteCtx, depth)
        val end = max(inner + 6, y + 24)
        ops.add(startIndex, ShareRectOp(x, y + 4, x + 5, end - 4, palette.border, 3f))
        breaks += end
        return end + 18
    }

    /**
     * `<details>` 折叠块：分享图是静态图片、无法点击展开，所以始终按展开态画 summary + 正文，
     * 避免把折叠块里的内容整段藏掉；summary 前画展开态箭头，样式与聊天页 `MiuixCollapsibleDetails` 同口径。
     */
    private fun addDetails(
        block: MarkdownBlock.Details,
        ctx: ShareBlockContext,
        x: Int,
        y: Int,
        width: Int,
        depth: Int,
    ): Int {
        val summaryCtx = ctx.copy(style = ctx.style.copy(bold = true))
        val pieces = resolveAiShareInline(
            content = block.summary,
            base = summaryCtx.style,
            linkColor = palette.accent,
            codeColor = palette.accent,
            codeBackground = palette.codeBg,
            spToPx = SHARE_SP_TO_PX,
        )
        val summaryText = piecesToSpannable(pieces, summaryCtx.style.sizePx, latex)
        if (summaryText.isBlank()) return addBlocks(block.children, x, y, width, ctx, depth)
        val iconColumn = 36
        val summaryPaint = textPaint(
            size = summaryCtx.style.sizePx,
            color = summaryCtx.style.color,
            bold = summaryCtx.style.bold,
            italic = summaryCtx.style.italic,
            family = summaryCtx.style.fontFamily,
        )
        val summaryLayout = layoutOf(
            summaryText,
            summaryPaint,
            width - iconColumn,
            summaryCtx.lineHeight ?: 1.45f,
            summaryCtx.align.toLayoutAlignment(),
        )
        val iconCenterX = x + 10f
        val iconCenterY = y + summaryLayout.height / 2f
        val iconColor = withAlpha(palette.muted, 0.9f)
        ops += ShareLineOp(iconCenterX - 8f, iconCenterY - 4f, iconCenterX, iconCenterY + 5f, iconColor, 3f)
        ops += ShareLineOp(iconCenterX, iconCenterY + 5f, iconCenterX + 8f, iconCenterY - 4f, iconColor, 3f)
        ops += ShareTextOp(summaryLayout, x + iconColumn, y)
        breaks += y
        for (line in 0 until summaryLayout.lineCount) breaks += y + summaryLayout.getLineBottom(line)
        val childrenTop = y + summaryLayout.height + 12
        val end = addBlocks(block.children, x + iconColumn, childrenTop, width - iconColumn, ctx, depth)
        return max(end, childrenTop) + 14
    }

    /** 块级 LaTeX 公式：按公式块宽度折行、水平居中绘制，尺寸口径同聊天页 `LatexBlock`（1.21 倍字号）。 */
    private fun addLatexFormula(
        formula: String,
        style: AiShareTextStyle,
        x: Int,
        y: Int,
        width: Int,
        display: Boolean,
    ): Int {
        val layout = latex.layout(formula, display)
        val em = style.sizePx * DefaultMathScale
        if (em <= 0f) return y
        val lines = layoutAiShareLatexLines(layout, width / em)
        if (lines.isEmpty()) return y
        var cursor = y + 8
        for (line in lines) {
            val lineHeight = ((line.ascent + line.descent) * em).roundToInt().coerceAtLeast(1)
            val lineWidth = line.width * em
            val left = x + (width - lineWidth).coerceAtLeast(0f) / 2f
            ops += ShareLatexOp(
                layout = layout,
                painter = latex.painter,
                startChunk = line.start,
                endChunk = line.end,
                ascentEm = line.ascent,
                descentEm = line.descent,
                left = left,
                top = cursor,
                em = em,
                color = style.color,
            )
            breaks += cursor
            breaks += cursor + lineHeight
            cursor += lineHeight + 8
        }
        return cursor + 8
    }

    private fun addTable(block: MarkdownBlock.Table, ctx: ShareBlockContext, x: Int, y: Int, width: Int): Int {
        val columns = max(block.header.size, block.rows.maxOfOrNull { it.size } ?: 0)
        if (columns == 0) return y
        if (columns > 4 || width / columns < 120) {
            // 列数太多或每列过窄时退回等宽代码文本，避免分享图里出现不可读的挤字表格。
            val text = buildString {
                append(block.header.joinToString(" | ") { cell -> cell.content.plainText() })
                append('\n')
                block.rows.forEach { row ->
                    append(row.joinToString(" | ") { cell -> cell.content.plainText() })
                    append('\n')
                }
            }
            return addCodeBlock(MarkdownBlock.CodeBlock(text.trimEnd()), x, y, width)
        }
        val headerCells = (0 until columns).map { column ->
            resolveTableCell(block.header.getOrNull(column), column, header = true, ctx = ctx, table = block)
        }
        val rowCells = block.rows.map { row ->
            (0 until columns).map { column ->
                resolveTableCell(row.getOrNull(column), column, header = false, ctx = ctx, table = block)
            }
        }
        val widths = tableColumnWidths(headerCells, rowCells, columns, width)
        var cursor = y
        cursor += addTableRow(x, cursor, widths, headerCells, header = true)
        rowCells.forEachIndexed { index, cells ->
            cursor += addTableRow(x, cursor, widths, cells, header = false, alternate = index % 2 == 1)
        }
        breaks += cursor
        return cursor + 24
    }

    private fun resolveTableCell(
        cell: TableCell?,
        column: Int,
        header: Boolean,
        ctx: ShareBlockContext,
        table: MarkdownBlock.Table,
    ): ShareTableCell? {
        cell ?: return null
        // 与聊天页表格组件一致：表头单元格默认半粗体，单元格自己的内联样式优先。
        val baseStyle = ctx.style.copy(bold = header || ctx.style.bold)
        val style = baseStyle.mergeTextStyle(cell.style, SHARE_SP_TO_PX)
        val pieces = resolveAiShareInline(
            content = cell.content,
            base = style,
            linkColor = palette.accent,
            codeColor = palette.accent,
            codeBackground = palette.codeBg,
            spToPx = SHARE_SP_TO_PX,
        )
        val text = piecesToSpannable(pieces, style.sizePx, latex)
        if (text.isBlank()) return null
        val align = cell.style?.textAlign?.takeIf { it != TextAlign.Unspecified }
            ?: table.alignments.getOrNull(column)
            ?: ctx.align
            ?: TextAlign.Start
        val paint = textPaint(
            size = style.sizePx,
            color = style.color,
            bold = style.bold,
            italic = style.italic,
            family = style.fontFamily,
        )
        return ShareTableCell(text, paint, align.toLayoutAlignment())
    }

    /** 按各列内容自然宽度分配列宽（列宽区间同聊天页 80dp–200dp 按分享图比例换算成 120–520px），再铺满内容宽度。 */
    private fun tableColumnWidths(
        headerCells: List<ShareTableCell?>,
        rowCells: List<List<ShareTableCell?>>,
        columns: Int,
        width: Int,
    ): IntArray {
        val natural = FloatArray(columns) { column ->
            val widest = (listOfNotNull(headerCells.getOrNull(column)) + rowCells.mapNotNull { it.getOrNull(column) })
                .maxOfOrNull { intrinsicTextWidth(it.text, it.paint) } ?: 0f
            (widest + 26f).coerceIn(120f, 520f)
        }
        val total = natural.sum().coerceAtLeast(1f)
        val scale = width / total
        val widths = IntArray(columns) { column -> max(120, (natural[column] * scale).roundToInt()) }
        val diff = width - widths.sum()
        val widestIndex = widths.indices.maxByOrNull { widths[it] } ?: 0
        widths[widestIndex] += diff
        if (widths.any { it < 120 }) {
            val equal = IntArray(columns) { width / columns }
            equal[columns - 1] += width - equal.sum()
            return equal
        }
        return widths
    }

    private fun addTableRow(
        x: Int,
        y: Int,
        widths: IntArray,
        cells: List<ShareTableCell?>,
        header: Boolean,
        alternate: Boolean = false,
    ): Int {
        val layouts = (0 until widths.size).map { column ->
            cells.getOrNull(column)?.let { cell ->
                layoutOf(cell.text, cell.paint, widths[column] - 24, 1.35f, cell.alignment)
            }
        }
        val rowHeight = max(52, layouts.maxOfOrNull { it?.height ?: 0 } ?: 0) + 20
        val fill = when {
            header -> palette.accentSoft
            alternate -> palette.codeBg
            else -> palette.cardBg
        }
        ops += ShareRectOp(x, y, x + widths.sum(), y + rowHeight, fill)
        var left = x
        for (column in 0 until widths.size) {
            if (column > 0) {
                ops += ShareLineOp(left.toFloat(), y.toFloat(), left.toFloat(), (y + rowHeight).toFloat(), palette.border)
            }
            val layout = layouts[column]
            if (layout != null) {
                val cellLeft = left + 12
                val top = y + 10
                ops += ShareTextOp(layout, cellLeft, top)
                for (line in 0 until layout.lineCount) breaks += top + layout.getLineBottom(line)
            }
            left += widths[column]
        }
        ops += ShareLineOp(x.toFloat(), (y + rowHeight).toFloat(), (x + widths.sum()).toFloat(), (y + rowHeight).toFloat(), palette.border)
        breaks += y
        breaks += y + rowHeight
        return rowHeight
    }

    private fun addText(
        text: CharSequence,
        paint: TextPaint,
        x: Int,
        y: Int,
        width: Int,
        spacing: Float,
        after: Int,
        align: TextAlign? = null,
    ): Int {
        if (text.isBlank()) return y + after
        val layout = layoutOf(text, paint, width, spacing, align.toLayoutAlignment())
        if (layout.height <= 0) return y + after
        ops += ShareTextOp(layout, x, y)
        for (line in 0 until layout.lineCount) breaks += y + layout.getLineBottom(line)
        val end = y + layout.height + after
        breaks += end
        return end
    }
}

private fun pageSlices(content: ShareContent): List<Pair<Int, Int>> {
    if (content.height <= 0) return listOf(0 to 1)
    val slices = mutableListOf<Pair<Int, Int>>()
    var start = 0
    while (start < content.height) {
        val limit = min(start + SHARE_BODY_MAX, content.height)
        var end = limit
        if (limit < content.height) {
            val candidate = content.breaks.lastOrNull { it in (start + 1)..limit }
            if (candidate != null && candidate > start) end = candidate
        }
        if (end <= start) end = min(start + SHARE_BODY_MAX, content.height)
        slices += start to end
        start = end
    }
    return if (slices.isEmpty()) listOf(0 to 1) else slices
}

private fun drawSharePage(
    context: Context,
    palette: SharePalette,
    content: ShareContent,
    title: String,
    start: Int,
    end: Int,
    pageIndex: Int,
    pageCount: Int,
    appIcon: Drawable?,
): Bitmap {
    val bodyHeight = max(1, end - start)
    val pageHeight = max(SHARE_PAGE_MIN_HEIGHT, SHARE_BODY_TOP + bodyHeight + SHARE_FOOTER_HEIGHT + SHARE_BOTTOM_MARGIN)
    val bitmap = Bitmap.createBitmap(SHARE_PAGE_WIDTH, pageHeight, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    canvas.drawColor(palette.pageBg)
    drawCard(canvas, palette, pageHeight)
    drawHeader(context, canvas, palette, title, appIcon)
    val draw = ShareDrawContext()
    canvas.save()
    canvas.translate(SHARE_CONTENT_LEFT.toFloat(), SHARE_BODY_TOP.toFloat())
    canvas.clipRect(0f, 0f, SHARE_CONTENT_WIDTH.toFloat(), bodyHeight.toFloat())
    content.ops.forEach { op ->
        if (op.bottom > start && op.top < end) op.draw(canvas, start, draw)
    }
    canvas.restore()
    drawFooter(context, canvas, palette, pageHeight, pageIndex, pageCount)
    return bitmap
}

private fun drawCard(canvas: Canvas, palette: SharePalette, pageHeight: Int) {
    val rect = RectF(
        SHARE_OUTER.toFloat(),
        SHARE_OUTER.toFloat(),
        (SHARE_PAGE_WIDTH - SHARE_OUTER).toFloat(),
        (pageHeight - SHARE_OUTER).toFloat(),
    )
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = palette.cardBg
        style = Paint.Style.FILL
        setShadowLayer(20f, 0f, 8f, palette.shadow)
    }
    canvas.drawRoundRect(rect, SHARE_CARD_RADIUS, SHARE_CARD_RADIUS, paint)
    paint.clearShadowLayer()
    paint.color = palette.border
    paint.style = Paint.Style.STROKE
    paint.strokeWidth = 1f
    canvas.drawRoundRect(rect, SHARE_CARD_RADIUS, SHARE_CARD_RADIUS, paint)
}

private fun drawHeader(
    context: Context,
    canvas: Canvas,
    palette: SharePalette,
    title: String,
    icon: Drawable?,
) {
    val iconSize = 64
    val iconTop = SHARE_OUTER + 42
    val brandPaint = textPaint(38f, palette.text, bold = true)
    val brandWidth = brandPaint.measureText(SHARE_BRAND).toInt()
    val gap = 16
    val brandLeft = SHARE_CONTENT_RIGHT - brandWidth
    val iconLeft = brandLeft - gap - iconSize
    if (icon != null) {
        icon.setBounds(iconLeft, iconTop, iconLeft + iconSize, iconTop + iconSize)
        icon.draw(canvas)
    } else {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = palette.accent }
        canvas.drawRoundRect(
            RectF(iconLeft.toFloat(), iconTop.toFloat(), (iconLeft + iconSize).toFloat(), (iconTop + iconSize).toFloat()),
            18f,
            18f,
            paint,
        )
    }
    canvas.save()
    canvas.translate(brandLeft.toFloat(), iconTop + (iconSize - brandPaint.fontMetrics.let { it.descent - it.ascent }) / 2f)
    canvas.drawText(SHARE_BRAND, 0f, -brandPaint.fontMetrics.ascent, brandPaint)
    canvas.restore()

    // 标题放左侧，与右侧品牌同一视觉基线；标题过长时截断，不能压到品牌。
    val titleText = title.trim().ifBlank { context.getString(R.string.ai_assistant_title) }
    val titlePaint = textPaint(38f, palette.text, bold = true)
    val titleMax = (iconLeft - gap - SHARE_CONTENT_LEFT).coerceAtLeast(120)
    val fitted = TextUtils.ellipsize(titleText, titlePaint, titleMax.toFloat(), TextUtils.TruncateAt.END)
    val titleLayout = layoutOf(fitted, titlePaint, titleMax, 1.1f)
    canvas.save()
    canvas.translate(SHARE_CONTENT_LEFT.toFloat(), iconTop + (iconSize - titleLayout.height) / 2f)
    titleLayout.draw(canvas)
    canvas.restore()

    val lineY = (SHARE_BODY_TOP - 18).toFloat()
    val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = palette.border
        style = Paint.Style.STROKE
        strokeWidth = 1f
    }
    canvas.drawLine(SHARE_CONTENT_LEFT.toFloat(), lineY, SHARE_CONTENT_RIGHT.toFloat(), lineY, linePaint)
}

private fun drawFooter(
    context: Context,
    canvas: Canvas,
    palette: SharePalette,
    pageHeight: Int,
    pageIndex: Int,
    pageCount: Int,
) {
    val top = pageHeight - (SHARE_BOTTOM_MARGIN + SHARE_FOOTER_HEIGHT)
    val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = palette.border
        style = Paint.Style.STROKE
        strokeWidth = 1f
    }
    canvas.drawLine(SHARE_CONTENT_LEFT.toFloat(), top.toFloat(), SHARE_CONTENT_RIGHT.toFloat(), top.toFloat(), linePaint)
    val footer = context.getString(R.string.ai_share_footer, SHARE_BRAND)
    val footerPaint = textPaint(22f, palette.muted)
    val footerBaseline = top + 38f
    canvas.drawText(footer, SHARE_CONTENT_LEFT.toFloat(), footerBaseline, footerPaint)
    // 「由 TsukiSU 生成」右侧附带项目仓库地址；多页时给最右边的页码留位，放不下就省略中间。
    val repo = context.getString(R.string.ai_share_repo_url)
    val repoPaint = textPaint(22f, palette.accent)
    val pageText = if (pageCount > 1) {
        context.getString(R.string.ai_share_page, pageIndex + 1, pageCount)
    } else {
        null
    }
    val pagePaint = textPaint(22f, palette.muted)
    val pageWidth = if (pageText != null) pagePaint.measureText(pageText) else 0f
    val repoLeft = SHARE_CONTENT_LEFT + footerPaint.measureText(footer) + 16f
    val repoMax = SHARE_CONTENT_RIGHT - repoLeft - (if (pageText != null) pageWidth + 16f else 0f)
    if (repoMax > 0f) {
        val fittedRepo = TextUtils.ellipsize(repo, repoPaint, repoMax, TextUtils.TruncateAt.MIDDLE).toString()
        if (fittedRepo.isNotEmpty()) {
            canvas.drawText(fittedRepo, repoLeft, footerBaseline, repoPaint)
        }
    }
    if (pageText != null) {
        canvas.drawText(pageText, SHARE_CONTENT_RIGHT - pageWidth, footerBaseline, pagePaint)
    }
    val notice = context.getString(R.string.ai_share_ai_notice)
    val noticePaint = textPaint(18f, palette.muted)
    canvas.drawText(notice, SHARE_CONTENT_LEFT.toFloat(), (top + 72).toFloat(), noticePaint)
}

internal fun renderAiShareImages(
    context: Context,
    title: String,
    messages: List<AiChatMessage>,
    includeThinkingAndTools: Boolean,
    dark: Boolean,
    outputRoot: File,
    isCancelled: () -> Boolean = { false },
): AiShareResult {
    val palette = if (dark) ShareDarkPalette else ShareLightPalette
    val content = ShareContentBuilder(
        context,
        palette,
        messages,
        includeThinkingAndTools,
        isCancelled,
    ).build()
    val slices = pageSlices(content)
    outputRoot.mkdirs()
    // 应用图标每页都要画，整个渲染只取一次。
    val appIcon = runCatching { context.packageManager.getApplicationIcon(context.packageName) }.getOrNull()
    val files = mutableListOf<File>()
    val heights = mutableListOf<Int>()
    try {
        slices.forEachIndexed { index, slice ->
            if (isCancelled() || Thread.currentThread().isInterrupted) {
                throw InterruptedException("Share image cancelled")
            }
            val bitmap = drawSharePage(
                context, palette, content, title, slice.first, slice.second, index, slices.size, appIcon,
            )
            try {
                heights += bitmap.height
                val file = File(outputRoot, "TsukiSU-" + (index + 1) + ".webp")
                FileOutputStream(file).use { out ->
                    bitmap.compress(shareImageCompressFormat(), SHARE_WEBP_QUALITY, out)
                }
                files += file
            } finally {
                bitmap.recycle()
            }
        }
    } finally {
        // 分享图内嵌的图片只在本次渲染期间使用，画完立即回收，避免长图多图时等待 GC 才释放原生内存。
        content.images.forEach { image ->
            if (!image.isRecycled) image.recycle()
        }
    }
    return AiShareResult(files, SHARE_PAGE_WIDTH, heights)
}

/** 分享长图里 Markdown 图片的支持：http(s) 下载或 data:image base64，失败时由调用方画占位胶囊。 */
private fun loadShareImage(raw: String): Bitmap? {
    val url = raw.trim()
    if (url.isEmpty()) return null
    val bytes: ByteArray = when {
        url.startsWith("data:", ignoreCase = true) -> decodeShareDataUri(url)
        url.startsWith("https://", ignoreCase = true) || url.startsWith("http://", ignoreCase = true) -> {
            if (url.length > SHARE_IMAGE_MAX_URL) null else downloadShareImage(url)
        }
        else -> null
    } ?: return null
    return decodeShareBitmap(bytes)
}

private fun decodeShareDataUri(url: String): ByteArray? {
    val comma = url.indexOf(',')
    if (comma <= 0) return null
    val meta = url.substring(5, comma)
    if (!meta.endsWith(";base64", ignoreCase = true)) return null
    val mime = meta.dropLast(7).substringBefore(';').trim().lowercase()
    if (!mime.startsWith("image/")) return null
    val data = url.substring(comma + 1)
    if (data.isBlank()) return null
    if (!base64WithinDecodeLimit(data)) return null
    return runCatching { Base64.decode(data, Base64.DEFAULT) }.getOrNull()
}

private fun downloadShareImage(url: String): ByteArray? {
    // 公网 Markdown 图：http/https 都放行，但内网/环回/链路本地/元数据主机禁止，
    // 每一跳重定向都重新过 scheme + 主机名校验，DNS 建连侧再复验一次。
    val guarded = AiImageUrlGuard.validate(url, AiImageUrlGuard.Policy.PUBLIC_MARKDOWN) ?: return null
    val request = Request.Builder().url(guarded).build()
    return runCatching {
        ShareImageHttpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return@use null
            val body = response.body ?: return@use null
            val source = body.source()
            if (source.request(SHARE_IMAGE_MAX_BYTES + 1)) return@use null
            source.readByteArray()
        }
    }.getOrNull()
}

/** 分享图导出格式：API 30+ 用有损 WebP（编码比 PNG 快得多且体积更小），旧系统回退已废弃的 WEBP。 */
@Suppress("DEPRECATION")
private fun shareImageCompressFormat(): Bitmap.CompressFormat =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        Bitmap.CompressFormat.WEBP_LOSSY
    } else {
        Bitmap.CompressFormat.WEBP
    }

private fun decodeShareBitmap(bytes: ByteArray): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    if (bounds.outWidth.toLong() * bounds.outHeight > 100_000_000L) return null
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > SHARE_IMAGE_MAX_DECODE_SIDE) sample *= 2
    return BitmapFactory.decodeByteArray(
        bytes,
        0,
        bytes.size,
        BitmapFactory.Options().apply { inSampleSize = sample },
    )
}

/** 用户随消息发送的图片：直接解码 base64（可选带 data: 前缀），失败返回 null 由调用方画占位块。 */
private fun decodeShareUserImage(image: AiImage): Bitmap? {
    val raw = image.base64.trim()
    if (raw.isEmpty()) return null
    val data = if (raw.startsWith("data:", ignoreCase = true)) raw.substringAfter(',', "") else raw
    if (data.isEmpty() || !base64WithinDecodeLimit(data)) return null
    val bytes = runCatching { Base64.decode(data, Base64.DEFAULT) }.getOrNull() ?: return null
    return decodeShareBitmap(bytes)
}

/**
 * 工具生成图片（本机缓存文件）只允许读取已知的缓存白名单，避免消息里异常路径把任意文件当图片读：
 * cacheDir 根目录的 ai-generated-* / ai-image-* / ai-edit-source-*，以及 mcp_images/ 子目录。
 */
private fun isAllowedShareLocalImagePath(context: Context, file: File): Boolean {
    val root = runCatching { context.cacheDir.canonicalFile }.getOrNull() ?: return false
    val canonical = runCatching { file.canonicalFile }.getOrNull() ?: return false
    if (canonical.parentFile == root) {
        val name = canonical.name
        return name.startsWith("ai-generated-") ||
            name.startsWith("ai-image-") ||
            name.startsWith("ai-edit-source-")
    }
    val mcpDir = runCatching { File(root, MCP_IMAGE_DIR).canonicalFile }.getOrNull() ?: return false
    return canonical.parentFile == mcpDir && canonical.name.isNotEmpty()
}

private fun loadShareLocalImage(context: Context, path: String): Bitmap? {
    val file = runCatching { File(path) }.getOrNull() ?: return null
    if (!file.isFile) return null
    if (file.length() <= 0L || file.length() > SHARE_IMAGE_MAX_BYTES) return null
    if (!isAllowedShareLocalImagePath(context, file)) return null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    if (bounds.outWidth.toLong() * bounds.outHeight > 100_000_000L) return null
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > SHARE_IMAGE_MAX_DECODE_SIDE) sample *= 2
    return BitmapFactory.decodeFile(
        file.absolutePath,
        BitmapFactory.Options().apply { inSampleSize = sample },
    )
}

private fun withAlpha(color: Int, alpha: Float): Int {
    val a = (((color ushr 24) and 0xFF) * alpha.coerceIn(0f, 1f)).toInt()
    return (a shl 24) or (color and 0x00FFFFFF)
}

internal fun cleanupAiShareCache(context: Context) {
    val root = File(context.cacheDir, "ai-share")
    val cutoff = System.currentTimeMillis() - 24L * 60L * 60L * 1000L
    root.listFiles()?.forEach { child ->
        if (child.isDirectory && child.lastModified() < cutoff) runCatching { child.deleteRecursively() }
    }
}

internal fun newAiShareOutputDir(context: Context): File {
    val root = File(context.cacheDir, "ai-share").apply { mkdirs() }
    return File(root, "share-" + System.currentTimeMillis() + "-" + UUID.randomUUID().toString().take(8))
}

/** 删除一次分享渲染产物目录；弹窗关闭 / 切换样式重绘时调用，避免旧目录残留到 24h TTL。 */
internal fun cleanupAiShareOutputDir(dir: File?) {
    dir ?: return
    runCatching { dir.deleteRecursively() }
}

private fun textPaint(
    size: Float,
    color: Int,
    bold: Boolean = false,
    mono: Boolean = false,
    italic: Boolean = false,
    family: AiShareFontFamily = if (mono) AiShareFontFamily.Monospace else AiShareFontFamily.Sans,
): TextPaint {
    return TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        textSize = size
        typeface = ShareTypefaces.get(family, bold, italic)
    }
}

/**
 * 按显示宽度把超长单行硬切成多行，避免单个无断点长串（代码、长 URL）画出画布边界。
 *
 * 行首的空格/缩进原样保留；被折到下一行的续行沿用同一缩进，不会把引导空白吃掉。
 * 这里只做纯文本的字符级估算切分；带加粗/链接样式的段落仍交给 StaticLayout 按词折行。
 */
private fun wrapLongLines(text: String, paint: TextPaint, maxWidth: Int): String {
    if (maxWidth <= 0 || text.isEmpty()) return text
    return text.lineSequence().joinToString("\n") { line ->
        if (paint.measureText(line) <= maxWidth) return@joinToString line
        val indentLength = line.indexOfFirst { it != ' ' && it != '\t' }.let { if (it < 0) line.length else it }
        val indent = line.substring(0, indentLength)
        val rest = line.substring(indentLength)
        // 一次取完整行每个字符的步进宽度，逐字符累加判断是否超宽；
        // 不再每加一个字符都重新 measureText(indent + current + ch)，避免长行 O(n²) 测量与字符串拼接。
        val advances = FloatArray(rest.length)
        paint.getTextWidths(rest, advances)
        val indentWidth = paint.measureText(indent)
        val chunks = mutableListOf<String>()
        val current = StringBuilder()
        var currentWidth = indentWidth
        rest.forEachIndexed { index, ch ->
            val advance = advances[index]
            if (current.isNotEmpty() && currentWidth + advance > maxWidth) {
                chunks += indent + current
                current.clear()
                currentWidth = indentWidth
            }
            current.append(ch)
            currentWidth += advance
        }
        if (current.isNotEmpty()) chunks += indent + current
        chunks.joinToString("\n").ifEmpty { indent }
    }
}

private fun layoutOf(
    text: CharSequence,
    paint: TextPaint,
    width: Int,
    spacing: Float = 1.4f,
    alignment: Layout.Alignment = Layout.Alignment.ALIGN_NORMAL,
): StaticLayout {
    return StaticLayout.Builder.obtain(text, 0, text.length, paint, max(1, width))
        .setAlignment(alignment)
        .setLineSpacing(0f, spacing)
        .setIncludePad(false)
        .setBreakStrategy(Layout.BREAK_STRATEGY_HIGH_QUALITY)
        .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE)
        .build()
}

private fun AnnotatedString.toSpannable(): SpannableString {
    val out = SpannableString(text)
    spanStyles.forEach { range ->
        val style = range.item
        val start = range.start
        val end = range.end
        if (start >= end) return@forEach
        val weight = style.fontWeight?.weight ?: 400
        if (weight >= 600) out.setSpan(StyleSpan(Typeface.BOLD), start, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        if (style.fontStyle == FontStyle.Italic) out.setSpan(StyleSpan(Typeface.ITALIC), start, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        if (style.fontFamily == FontFamily.Monospace) out.setSpan(TypefaceSpan("monospace"), start, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        if (style.color != Color.Unspecified) out.setSpan(ForegroundColorSpan(style.color.toArgb()), start, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        if (style.background != Color.Unspecified) out.setSpan(BackgroundColorSpan(style.background.toArgb()), start, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        when (style.textDecoration) {
            TextDecoration.Underline -> out.setSpan(UnderlineSpan(), start, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
            TextDecoration.LineThrough -> out.setSpan(StrikethroughSpan(), start, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
            TextDecoration.Underline + TextDecoration.LineThrough -> {
                out.setSpan(UnderlineSpan(), start, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                out.setSpan(StrikethroughSpan(), start, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            else -> Unit
        }
    }
    getLinkAnnotations(0, length).forEach { range ->
        val annotation = range.item
        if (annotation is LinkAnnotation.Url) {
            out.setSpan(URLSpan(annotation.url), range.start, range.end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }
    return out
}
