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
import android.text.TextUtils
import android.text.StaticLayout
import android.text.TextPaint
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.text.style.StrikethroughSpan
import android.text.style.StyleSpan
import android.text.style.TypefaceSpan
import android.text.style.UnderlineSpan
import android.text.style.URLSpan
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextDecoration
import android.util.Base64
import com.sukisu.ultra.ksuApp
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.math.max
import kotlin.math.min
import okhttp3.OkHttpClient
import okhttp3.Request

private const val SHARE_BRAND = "TsukiSU"
private const val SHARE_PAGE_WIDTH = 1080
private const val SHARE_PAGE_MIN_HEIGHT = 900
private const val SHARE_PAGE_MAX_HEIGHT = 6000
private const val SHARE_OUTER = 48
private const val SHARE_CARD_RADIUS = 36f
private const val SHARE_CONTENT_LEFT = 104
private const val SHARE_CONTENT_RIGHT = SHARE_PAGE_WIDTH - SHARE_CONTENT_LEFT
private const val SHARE_CONTENT_WIDTH = SHARE_CONTENT_RIGHT - SHARE_CONTENT_LEFT
private const val SHARE_BODY_TOP = 198
private const val SHARE_FOOTER_HEIGHT = 140
private const val SHARE_BOTTOM_MARGIN = 36
private const val SHARE_BODY_MAX = SHARE_PAGE_MAX_HEIGHT - SHARE_BODY_TOP - SHARE_FOOTER_HEIGHT - SHARE_BOTTOM_MARGIN
private const val SHARE_IMAGE_MAX_HEIGHT = 1200
private const val SHARE_IMAGE_MAX_DECODE_SIDE = 1600
private const val SHARE_IMAGE_MAX_BYTES = 12L * 1024 * 1024
private const val SHARE_IMAGE_MAX_URL = 4096
private const val SHARE_WEBP_QUALITY = 92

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

// Typeface 创建成本高于单次绘制，按样式缓存后所有 TextPaint 共用同一份不可变对象。
private val ShareTypefaceNormal: Typeface = Typeface.create("sans-serif", Typeface.NORMAL)
private val ShareTypefaceBold: Typeface = Typeface.create("sans-serif", Typeface.BOLD)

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
    val border: Int,
    val userBubble: Int,
    val userText: Int,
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
    border = 0xFFE4DED4.toInt(),
    // 用户提问气泡：浅色用实心品牌蓝配白字；深色用 palette.accent 浅蓝配深字（与深色主题 primary/onPrimary 同规则），
    // 不能再拿近似卡片底色当气泡，否则提问和回复糊成一片。
    userBubble = 0xFF2A5FE8.toInt(),
    userText = 0xFFFFFFFF.toInt(),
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
    border = 0xFF2C2F33.toInt(),
    userBubble = 0xFF9DBBFF.toInt(),
    userText = 0xFF102444.toInt(),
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
        val rect = draw.rect.apply {
            set(left.toFloat(), (top - offset).toFloat(), right.toFloat(), (bottom - offset).toFloat())
        }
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
        val rect = draw.rect.apply {
            set(
                left.toFloat(),
                (top - offset).toFloat(),
                (left + width).toFloat(),
                (top - offset + height).toFloat(),
            )
        }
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

private data class ShareContent(
    val ops: List<ShareOp>,
    val breaks: List<Int>,
    val height: Int,
    val images: List<Bitmap>,
)

private class ShareContentBuilder(
    private val context: Context,
    private val palette: SharePalette,
    private val assistant: String,
    private val user: String?,
    private val includeUser: Boolean,
    private val isCancelled: () -> Boolean = { false },
) {
    private val ops = mutableListOf<ShareOp>()
    private val breaks = sortedSetOf<Int>()
    private val imageCache = HashMap<String, Bitmap?>()
    private val images = mutableListOf<Bitmap>()

    fun build(): ShareContent {
        try {
            var cursor = 0
            if (includeUser && !user.isNullOrBlank()) cursor = addUserQuestion(user, cursor)
            val blocks = parseAiMarkdown(assistant, Color(palette.accent), Color(palette.codeBg))
            cursor = addBlocks(blocks, 0, cursor, SHARE_CONTENT_WIDTH)
            if (cursor <= 0) cursor = 1
            breaks += cursor
            return ShareContent(ops, breaks.toList(), cursor, images.toList())
        } catch (t: Throwable) {
            images.forEach { image -> if (!image.isRecycled) image.recycle() }
            throw t
        }
    }

    private fun addUserQuestion(text: String, y: Int): Int {
        val labelPaint = textPaint(24f, palette.accent, bold = true)
        val labelText = context.getString(R.string.ai_share_user_label)
        val labelWidth = labelPaint.measureText(labelText).toInt()
        // 「我的提问」贴着内容区右边，和下面右对齐的气泡视觉归属一致。
        val labelLeft = max(0, SHARE_CONTENT_WIDTH - labelWidth)
        var cursor = addText(labelText, labelPaint, labelLeft, y, labelWidth + 2, 1f, 14)
        val bubblePadding = 26
        val bodyPaint = textPaint(34f, palette.userText)
        // 气泡宽度跟内容走：短问题是一个靠右的小气泡，长问题最多占内容区 86%，与聊天页的用户气泡一致。
        val maxBubbleWidth = (SHARE_CONTENT_WIDTH * 0.86f).toInt()
        val bodyWidth = maxBubbleWidth - bubblePadding * 2
        val wrappedBody = wrapLongLines(text, bodyPaint, bodyWidth)
        val body = layoutOf(SpannableString(wrappedBody), bodyPaint, bodyWidth, 1.45f)
        val contentWidth = (0 until body.lineCount).maxOfOrNull { body.getLineWidth(it) }?.toInt() ?: 0
        val bubbleWidth = min(maxBubbleWidth, contentWidth + bubblePadding * 2 + 2)
        val bubbleLeft = SHARE_CONTENT_WIDTH - bubbleWidth
        val bubbleHeight = body.height + bubblePadding * 2
        ops += ShareRectOp(bubbleLeft, cursor, SHARE_CONTENT_WIDTH, cursor + bubbleHeight, palette.userBubble, 26f)
        ops += ShareTextOp(body, bubbleLeft + bubblePadding, cursor + bubblePadding)
        for (line in 0 until body.lineCount) breaks += cursor + bubblePadding + body.getLineBottom(line)
        breaks += cursor + bubbleHeight
        cursor += bubbleHeight + 36
        // 气泡下方用「AI 回复」标签标出下面这段是助手说的；不加分隔线，保持画面干净。
        return addAssistantLabel(cursor)
    }

    private fun addAssistantLabel(y: Int): Int {
        val paint = textPaint(24f, palette.accent, bold = true)
        val labelText = context.getString(R.string.ai_share_assistant_label)
        val dotSize = 12
        val labelWidth = SHARE_CONTENT_WIDTH - dotSize - 12
        val layout = layoutOf(labelText, paint, labelWidth, 1f)
        val dotTop = y + (layout.height - dotSize) / 2
        ops += ShareRectOp(0, dotTop, dotSize, dotTop + dotSize, palette.accent, dotSize / 2f)
        ops += ShareTextOp(layout, dotSize + 12, y)
        breaks += y
        for (line in 0 until layout.lineCount) breaks += y + layout.getLineBottom(line)
        val end = y + layout.height + 18
        breaks += end
        return end
    }

    private fun addBlocks(blocks: List<AiMarkdownBlock>, x: Int, y: Int, width: Int): Int {
        var cursor = y
        for (block in blocks) {
            if (isCancelled()) throw InterruptedException("Share image cancelled")
            cursor = when (block) {
                is AiMarkdownBlock.Paragraph -> addParagraph(block.text, x, cursor, width)
                is AiMarkdownBlock.Heading -> addHeading(block, x, cursor, width)
                is AiMarkdownBlock.Code -> addCode(block, x, cursor, width)
                is AiMarkdownBlock.ListBlock -> addList(block, x, cursor, width)
                is AiMarkdownBlock.Quote -> addQuote(block, x, cursor, width)
                is AiMarkdownBlock.Table -> addTable(block, x, cursor, width)
                is AiMarkdownBlock.Image -> addImage(block, x, cursor, width)
                AiMarkdownBlock.Divider -> addDivider(x, cursor, width)
            }
        }
        return cursor
    }

    private fun addParagraph(text: AnnotatedString, x: Int, y: Int, width: Int): Int {
        if (text.isBlank()) return y
        return addText(text.toSpannable(), textPaint(32f, palette.text), x, y, width, 1.55f, 20)
    }

    private fun addHeading(block: AiMarkdownBlock.Heading, x: Int, y: Int, width: Int): Int {
        if (block.text.isBlank()) return y
        val size = when (block.level) {
            1 -> 52f
            2 -> 44f
            3 -> 38f
            else -> 34f
        }
        val topGap = if (block.level == 1) 10 else 16
        return addText(block.text.toSpannable(), textPaint(size, palette.text, bold = true), x, y + topGap, width, 1.25f, 20)
    }

    private fun addDivider(x: Int, y: Int, width: Int): Int {
        ops += ShareLineOp(x.toFloat(), (y + 8).toFloat(), (x + width).toFloat(), (y + 8).toFloat(), palette.border, 2f)
        breaks += y + 9
        return y + 34
    }

    private fun addImage(block: AiMarkdownBlock.Image, x: Int, y: Int, width: Int): Int {
        val bitmap = imageCache.getOrPut(block.url) {
            runCatching { loadShareImage(block.url) }.getOrNull()
        }
        if (bitmap == null) return addImagePlaceholder(block, x, y, width)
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

    private fun addImagePlaceholder(block: AiMarkdownBlock.Image, x: Int, y: Int, width: Int): Int {
        val raw = block.url.trim()
        val label = "🖼 " + (block.alt?.takeIf { it.isNotBlank() } ?: when {
            raw.startsWith("data:", ignoreCase = true) -> "图片"
            raw.isNotEmpty() -> raw.take(160)
            else -> ""
        })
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

    private fun addCode(block: AiMarkdownBlock.Code, x: Int, y: Int, width: Int): Int {
        val code = block.code.trimEnd()
        if (code.isBlank()) return y
        val padding = 24
        val label = block.language.trim().uppercase().take(24)
        val labelPaint = textPaint(20f, palette.accent, bold = true)
        val labelLayout = if (label.isBlank()) null else layoutOf(label, labelPaint, width - padding * 2, 1f)
        val labelHeight = labelLayout?.let { it.height + 10 } ?: 0
        val codePaint = textPaint(28f, palette.codeText, mono = true)
        val codeWidth = width - padding * 2
        // 代码行常无空格断点，先按字符宽度硬折；行首缩进随续行保留。
        val wrappedCode = wrapLongLines(code, codePaint, codeWidth)
        val codeLayout = layoutOf(SpannableString(wrappedCode), codePaint, codeWidth, 1.35f)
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

    private fun addList(block: AiMarkdownBlock.ListBlock, x: Int, y: Int, width: Int): Int {
        val markerWidth = 44
        var cursor = y
        for ((index, item) in block.items.withIndex()) {
            val marker = if (block.ordered) (block.start + index).toString() + "." else "•"
            val markerPaint = textPaint(30f, palette.accent, bold = block.ordered)
            val markerLayout = layoutOf(marker, markerPaint, markerWidth, 1f)
            val markerTop = cursor + 3
            ops += ShareTextOp(markerLayout, x, markerTop)
            for (line in 0 until markerLayout.lineCount) breaks += markerTop + markerLayout.getLineBottom(line)
            val itemTop = cursor
            val itemEnd = addBlocks(item.blocks, x + markerWidth, cursor, width - markerWidth)
            cursor = max(itemTop + markerLayout.height, itemEnd) + 10
            breaks += cursor
        }
        return cursor
    }

    private fun addQuote(block: AiMarkdownBlock.Quote, x: Int, y: Int, width: Int): Int {
        val startIndex = ops.size
        val inner = addBlocks(block.blocks, x + 26, y + 14, width - 52)
        val end = max(inner + 6, y + 24)
        ops.add(startIndex, ShareRectOp(x, y + 4, x + 5, end - 4, palette.accent, 3f))
        breaks += end
        return end + 18
    }

    private fun addTable(block: AiMarkdownBlock.Table, x: Int, y: Int, width: Int): Int {
        val columns = max(block.header.size, block.rows.maxOfOrNull { it.size } ?: 0)
        if (columns == 0) return y
        val columnWidth = width / columns
        if (columns > 4 || columnWidth < 120) {
            val text = buildString {
                append(block.header.joinToString(" | ") { it.text })
                append('\n')
                block.rows.forEach { row ->
                    append(row.joinToString(" | ") { it.text })
                    append('\n')
                }
            }
            return addCode(AiMarkdownBlock.Code("", text.trimEnd()), x, y, width)
        }
        var cursor = y
        cursor += addTableRow(x, cursor, columnWidth, columns, block.header, true)
        block.rows.forEachIndexed { index, row ->
            cursor += addTableRow(x, cursor, columnWidth, columns, row, false, index % 2 == 1)
        }
        breaks += cursor
        return cursor + 24
    }

    private fun addTableRow(
        x: Int,
        y: Int,
        columnWidth: Int,
        columns: Int,
        cells: List<AnnotatedString>,
        header: Boolean,
        alternate: Boolean = false,
    ): Int {
        val paint = textPaint(28f, palette.text, bold = header)
        val cellWidth = columnWidth - 24
        val layouts = (0 until columns).map { column ->
            val text = cells.getOrNull(column)?.takeIf { it.isNotBlank() }
            if (text == null) null else layoutOf(text.toSpannable(), paint, cellWidth, 1.35f)
        }
        val rowHeight = max(52, layouts.maxOfOrNull { it?.height ?: 0 } ?: 0) + 20
        val fill = when {
            header -> palette.accentSoft
            alternate -> palette.codeBg
            else -> palette.cardBg
        }
        ops += ShareRectOp(x, y, x + columnWidth * columns, y + rowHeight, fill)
        for (column in 0 until columns) {
            if (column > 0) {
                val lineX = (x + column * columnWidth).toFloat()
                ops += ShareLineOp(lineX, y.toFloat(), lineX, (y + rowHeight).toFloat(), palette.border)
            }
            val layout = layouts[column] ?: continue
            val left = x + column * columnWidth + 12
            val top = y + 10
            ops += ShareTextOp(layout, left, top)
            for (line in 0 until layout.lineCount) breaks += top + layout.getLineBottom(line)
        }
        ops += ShareLineOp(x.toFloat(), (y + rowHeight).toFloat(), (x + columnWidth * columns).toFloat(), (y + rowHeight).toFloat(), palette.border)
        breaks += y + rowHeight
        return rowHeight
    }

    private fun addText(text: CharSequence, paint: TextPaint, x: Int, y: Int, width: Int, spacing: Float, after: Int): Int {
        if (text.isBlank()) return y + after
        val layout = layoutOf(text, paint, width, spacing)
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
    assistant: String,
    title: String,
    user: String?,
    includeUser: Boolean,
    dark: Boolean,
    outputRoot: File,
    isCancelled: () -> Boolean = { false },
): AiShareResult {
    val palette = if (dark) ShareDarkPalette else ShareLightPalette
    val content = ShareContentBuilder(context, palette, assistant, user, includeUser, isCancelled).build()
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
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > SHARE_IMAGE_MAX_DECODE_SIDE) sample *= 2
    return BitmapFactory.decodeByteArray(
        bytes,
        0,
        bytes.size,
        BitmapFactory.Options().apply { inSampleSize = sample },
    )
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

private fun textPaint(size: Float, color: Int, bold: Boolean = false, mono: Boolean = false): TextPaint {
    return TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        textSize = size
        typeface = when {
            mono -> Typeface.MONOSPACE
            bold -> ShareTypefaceBold
            else -> ShareTypefaceNormal
        }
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

private fun layoutOf(text: CharSequence, paint: TextPaint, width: Int, spacing: Float = 1.4f): StaticLayout {
    return StaticLayout.Builder.obtain(text, 0, text.length, paint, max(1, width))
        .setAlignment(Layout.Alignment.ALIGN_NORMAL)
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
