package com.sukisu.ultra.ui.screen.modulerepo

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.LinkInteractionListener
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import coil.compose.rememberAsyncImagePainter
import coil.request.ImageRequest
import com.sukisu.ultra.R
import com.sukisu.ultra.ai.AiImagePagerDialog
import com.sukisu.ultra.ai.AiPreviewImage
import com.sukisu.ultra.ai.decodeAiInlineImage
import com.sukisu.ultra.ai.extractBase64FromDataUri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import java.util.Locale

/**
 * 酷安帖子正文的原生 Compose 渲染。
 *
 * 之前正文放在 WebView 里：Android View 的滚动进不了 Compose nestedScroll（顶栏收起要手动映射），
 * 而且 WebView 的 surface 不能安全地录进 layerBackdrop（MIUI/HyperOS 上会崩），底部玻璃栏采不到内容。
 * 这里改用 LazyColumn + 原生文本/图片/引用块，滚动和底栏玻璃采样都与 README、评论等原生 tab 一致。
 */
@Composable
internal fun CoolapkPostContent(
    fragment: String,
    darkTheme: Boolean,
    onExternalLink: (String) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    header: (@Composable () -> Unit)? = null,
) {
    val blocks = remember(fragment) { parseCoolapkPost(fragment) }
    val images = remember(fragment) { extractCoolapkPostImages(fragment) }
    val colors = remember(darkTheme) { coolapkPostColors(darkTheme) }
    val currentOnExternalLink by rememberUpdatedState(onExternalLink)
    var preview by remember(fragment) { mutableStateOf<CoolapkPostGallery?>(null) }

    LazyColumn(
        modifier = modifier,
        contentPadding = contentPadding,
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp),
    ) {
        if (header != null) {
            item(key = "__stale_header") { header() }
        }
        itemsIndexed(blocks, key = { index, _ -> index }) { _, block ->
            when (block) {
                is CoolapkBlock.Title -> PostTitle(block.inlines, colors, currentOnExternalLink)
                is CoolapkBlock.Heading -> PostHeading(block.level, block.inlines, colors, currentOnExternalLink)
                is CoolapkBlock.Paragraph -> PostInlineText(
                    inlines = block.inlines,
                    colors = colors,
                    modifier = Modifier.fillMaxWidth(),
                    onExternalLink = currentOnExternalLink,
                )
                is CoolapkBlock.Image -> PostImage(
                    block = block,
                    colors = colors,
                    onClick = {
                        val index = findCoolapkImageIndex(images, block.url)
                        if (index >= 0) preview = CoolapkPostGallery(images, index)
                    },
                )
                is CoolapkBlock.LinkCard -> PostLinkCard(block, colors, currentOnExternalLink)
                is CoolapkBlock.Quote -> PostQuote(block.blocks, colors, currentOnExternalLink)
                is CoolapkBlock.ListBlock -> PostList(block.items, colors, currentOnExternalLink)
                is CoolapkBlock.Code -> PostCode(block.text, colors)
                CoolapkBlock.Divider -> PostDivider(colors)
            }
        }
    }

    val gallery = preview
    if (gallery != null) {
        AiImagePagerDialog(
            images = gallery.images.map { AiPreviewImage.RemoteUrl(it.url, coolapkImageHeadersFor(it.url)) },
            initialPage = gallery.initialIndex,
            closeLabel = stringResource(R.string.ai_image_close),
            onDismiss = { preview = null },
            showPageIndicator = true,
            captions = gallery.images.map { it.caption },
        )
    }
}

private data class CoolapkPostColors(
    val text: Color,
    val title: Color,
    val muted: Color,
    val border: Color,
    val link: Color,
    val codeBg: Color,
    val quoteBg: Color,
)

private fun coolapkPostColors(darkTheme: Boolean) = CoolapkPostColors(
    text = Color(if (darkTheme) 0xFFE6E6E6 else 0xFF212121),
    title = Color(if (darkTheme) 0xFFF5F5F5 else 0xFF222222),
    muted = Color(if (darkTheme) 0xFF9A9A9A else 0xFF8A8A8A),
    border = Color(if (darkTheme) 0xFF2E2E2E else 0xFFE6E6E6),
    link = Color(if (darkTheme) 0xFF5CC36A else 0xFF48AE4C),
    codeBg = Color(if (darkTheme) 0xFF1F1F1F else 0xFFF5F5F5),
    quoteBg = Color(if (darkTheme) 0xFF1A1A1A else 0xFFF7F7F7),
)

private data class CoolapkInlineStyle(
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val strike: Boolean = false,
    val code: Boolean = false,
    val link: String? = null,
)

private sealed interface CoolapkInline {
    data class Txt(val text: String, val style: CoolapkInlineStyle = CoolapkInlineStyle()) : CoolapkInline
    data class Emoji(val src: String) : CoolapkInline
}

private sealed interface CoolapkBlock {
    data class Title(val inlines: List<CoolapkInline>) : CoolapkBlock
    data class Heading(val level: Int, val inlines: List<CoolapkInline>) : CoolapkBlock
    data class Paragraph(val inlines: List<CoolapkInline>) : CoolapkBlock
    data class Image(val url: String, val caption: List<CoolapkInline>, val isCover: Boolean) : CoolapkBlock
    data class LinkCard(val title: String, val subTitle: String, val url: String) : CoolapkBlock
    data class Quote(val blocks: List<CoolapkBlock>) : CoolapkBlock
    data class ListBlock(val ordered: Boolean, val items: List<CoolapkListItem>) : CoolapkBlock
    data class Code(val text: String) : CoolapkBlock
    data object Divider : CoolapkBlock
}

private data class CoolapkListItem(
    val marker: String,
    val inlines: List<CoolapkInline>,
    val level: Int,
)

private fun parseCoolapkPost(fragment: String): List<CoolapkBlock> {
    val body = Jsoup.parseBodyFragment(fragment).body()
    val blocks = ArrayList<CoolapkBlock>()
    parseBlockContainer(body, blocks)
    return blocks
}

private fun parseBlockContainer(container: Element, out: MutableList<CoolapkBlock>) {
    val pendingInline = ArrayList<Node>()

    fun flushInline() {
        if (pendingInline.isEmpty()) return
        val inlines = parseInlineNodes(pendingInline)
        pendingInline.clear()
        if (inlines.isNotEmpty()) out += CoolapkBlock.Paragraph(inlines)
    }

    for (node in container.childNodes()) {
        if (node !is Element) {
            if (node is TextNode && node.wholeText.isNotBlank()) pendingInline += node
            continue
        }
        val tag = node.tagName().lowercase(Locale.ROOT)
        when {
            node.hasClass("cp-title") -> {
                flushInline()
                val inlines = parseInline(node)
                if (inlines.isNotEmpty()) out += CoolapkBlock.Title(inlines)
            }

            node.hasClass("feed-article-message") -> {
                flushInline()
                parseBlockContainer(node, out)
            }

            node.hasClass("message-image-item") -> {
                flushInline()
                parseImageBlock(node)?.let { out += it }
            }

            tag == "p" || tag == "div" || tag == "figcaption" -> {
                if (node.select("img.message-image").isNotEmpty()) {
                    flushInline()
                    parseMixedInlineAndImages(node, out)
                } else {
                    flushInline()
                    val inlines = parseInline(node)
                    if (inlines.isNotEmpty()) out += CoolapkBlock.Paragraph(inlines)
                }
            }

            tag == "img" && node.hasClass("message-image") -> {
                flushInline()
                parseImageBlock(node)?.let { out += it }
            }

            tag == "a" && node.hasClass("cp-link-card") -> {
                flushInline()
                parseLinkCard(node)?.let { out += it }
            }

            tag == "blockquote" -> {
                flushInline()
                val inner = ArrayList<CoolapkBlock>()
                parseBlockContainer(node, inner)
                if (inner.isNotEmpty()) out += CoolapkBlock.Quote(inner)
            }

            tag == "ul" || tag == "ol" -> {
                flushInline()
                val items = ArrayList<CoolapkListItem>()
                parseList(node, ordered = tag == "ol", level = 0, out = items)
                if (items.isNotEmpty()) out += CoolapkBlock.ListBlock(tag == "ol", items)
            }

            tag == "pre" -> {
                flushInline()
                val text = node.wholeText().trim('\n', '\r')
                if (text.isNotBlank()) out += CoolapkBlock.Code(text)
            }

            tag == "hr" -> {
                flushInline()
                out += CoolapkBlock.Divider
            }

            tag.length == 2 && tag[0] == 'h' && tag[1] in '1'..'6' -> {
                flushInline()
                val inlines = parseInline(node)
                if (inlines.isNotEmpty()) out += CoolapkBlock.Heading(tag[1] - '0', inlines)
            }

            else -> pendingInline.add(node)
        }
    }
    flushInline()
}

private fun parseMixedInlineAndImages(container: Element, out: MutableList<CoolapkBlock>) {
    val pending = ArrayList<Node>()
    fun flush() {
        if (pending.isEmpty()) return
        val inlines = parseInlineNodes(pending)
        pending.clear()
        if (inlines.isNotEmpty()) out += CoolapkBlock.Paragraph(inlines)
    }
    for (node in container.childNodes()) {
        if (node is Element && (node.hasClass("message-image-item") || (node.tagName().equals("img", true) && node.hasClass("message-image")))) {
            flush()
            parseImageBlock(node)?.let { out += it }
        } else {
            pending += node
        }
    }
    flush()
}

private fun parseImageBlock(element: Element): CoolapkBlock.Image? {
    val container = if (element.tagName().equals("img", true)) {
        element.parent() ?: element
    } else {
        element
    }
    val img = if (element.tagName().equals("img", true)) {
        element
    } else {
        element.selectFirst("img.message-image") ?: element.selectFirst("img") ?: return null
    }
    val url = img.attr("src").trim()
    if (url.isBlank()) return null
    val captionEl = container.selectFirst(".image-caption")
    val caption = if (captionEl != null) {
        parseInline(captionEl)
    } else {
        img.attr("alt").trim().takeIf { it.isNotEmpty() }?.let { listOf(CoolapkInline.Txt(it)) }.orEmpty()
    }
    val isCover = img.hasClass("cp-cover") || container.hasClass("cp-cover-item")
    return CoolapkBlock.Image(url = url, caption = caption, isCover = isCover)
}

private fun parseLinkCard(element: Element): CoolapkBlock.LinkCard? {
    val href = element.attr("href").trim()
    if (href.isBlank()) return null
    val title = element.selectFirst("strong")?.text()?.trim().orEmpty()
    val spans = element.select("span")
        .map { it.text().trim() }
        .filter { it.isNotEmpty() }
    val subTitle = if (spans.size >= 2) spans[spans.size - 2] else ""
    val urlText = spans.lastOrNull() ?: href
    return CoolapkBlock.LinkCard(
        title = title.ifBlank { urlText.ifBlank { href } },
        subTitle = subTitle,
        url = href,
    )
}

private fun parseList(
    element: Element,
    ordered: Boolean,
    level: Int,
    out: MutableList<CoolapkListItem>,
) {
    var index = 1
    for (child in element.children()) {
        if (!child.tagName().equals("li", true)) continue
        val inlineNodes = ArrayList<Node>()
        for (node in child.childNodes()) {
            if (node is Element && (node.tagName().equals("ul", true) || node.tagName().equals("ol", true))) continue
            inlineNodes += node
        }
        val inlines = parseInlineNodes(inlineNodes)
        if (inlines.isNotEmpty()) {
            out += CoolapkListItem(
                marker = if (ordered) "$index." else "•",
                inlines = inlines,
                level = level,
            )
        }
        if (ordered) index++
        for (nested in child.children()) {
            val nestedTag = nested.tagName().lowercase(Locale.ROOT)
            if (nestedTag == "ul" || nestedTag == "ol") {
                parseList(nested, ordered = nestedTag == "ol", level = level + 1, out = out)
            }
        }
    }
}

private fun parseInline(element: Element): List<CoolapkInline> = parseInlineNodes(element.childNodes())

private fun parseInlineNodes(nodes: List<Node>): List<CoolapkInline> {
    val out = ArrayList<CoolapkInline>()

    fun appendText(text: String, style: CoolapkInlineStyle) {
        if (text.isEmpty()) return
        val last = out.lastOrNull()
        if (last is CoolapkInline.Txt && last.style == style) {
            out[out.lastIndex] = last.copy(text = last.text + text)
        } else {
            out += CoolapkInline.Txt(text, style)
        }
    }

    fun walk(node: Node, style: CoolapkInlineStyle) {
        when (node) {
            is TextNode -> {
                val normalized = node.wholeText
                    .replace('\u00A0', ' ')
                    .replace(Regex("\\s+"), " ")
                if (normalized.isNotEmpty()) {
                    val prev = out.lastOrNull()
                    val prevEndsWithSpace = prev is CoolapkInline.Txt && prev.text.endsWith(" ")
                    val text = if (normalized.startsWith(" ") && (prev == null || prevEndsWithSpace)) {
                        normalized.trimStart()
                    } else {
                        normalized
                    }
                    if (text.isNotEmpty()) appendText(text, style)
                }
            }

            is Element -> {
                when (node.tagName().lowercase(Locale.ROOT)) {
                    "br" -> appendText("\n", style)
                    "img" -> {
                        val src = node.attr("src").trim()
                        if (src.isNotEmpty() && (node.hasClass("feed-emoji") || src.startsWith("data:image/", ignoreCase = true))) {
                            val last = out.lastOrNull()
                            if (last is CoolapkInline.Txt && last.text.endsWith(" ")) {
                                out[out.lastIndex] = last.copy(text = last.text.dropLast(1))
                            }
                            out += CoolapkInline.Emoji(src)
                        }
                    }

                    "a" -> {
                        val href = node.attr("href").trim().takeIf { it.isNotEmpty() }
                        val next = if (style.link == null && href != null) style.copy(link = href) else style
                        node.childNodes().forEach { walk(it, next) }
                    }

                    "strong", "b" -> node.childNodes().forEach { walk(it, style.copy(bold = true)) }
                    "em", "i" -> node.childNodes().forEach { walk(it, style.copy(italic = true)) }
                    "u", "ins" -> node.childNodes().forEach { walk(it, style.copy(underline = true)) }
                    "s", "del", "strike" -> node.childNodes().forEach { walk(it, style.copy(strike = true)) }
                    "code" -> node.childNodes().forEach { walk(it, style.copy(code = true)) }
                    else -> node.childNodes().forEach { walk(it, style) }
                }
            }
        }
    }

    nodes.forEach { walk(it, CoolapkInlineStyle()) }
    return trimInlines(out)
}

private fun trimInlines(inlines: List<CoolapkInline>): List<CoolapkInline> {
    if (inlines.isEmpty()) return emptyList()
    val result = inlines.toMutableList()
    while (result.isNotEmpty()) {
        val first = result.first()
        if (first is CoolapkInline.Txt) {
            val trimmed = first.text.trimStart()
            if (trimmed.isEmpty()) {
                result.removeAt(0)
                continue
            }
            if (trimmed != first.text) {
                result[0] = first.copy(text = trimmed)
            }
        }
        break
    }
    while (result.isNotEmpty()) {
        val last = result.last()
        if (last is CoolapkInline.Txt) {
            val trimmed = last.text.trimEnd()
            if (trimmed.isEmpty()) {
                result.removeAt(result.lastIndex)
                continue
            }
            if (trimmed != last.text) {
                result[result.lastIndex] = last.copy(text = trimmed)
            }
        }
        break
    }
    return result
}

private fun List<CoolapkInline>.toPlainText(): String = joinToString("") { inline ->
    when (inline) {
        is CoolapkInline.Txt -> inline.text
        is CoolapkInline.Emoji -> ""
    }
}

@Composable
private fun PostTitle(
    inlines: List<CoolapkInline>,
    colors: CoolapkPostColors,
    onExternalLink: (String) -> Unit,
) {
    PostInlineText(
        inlines = inlines,
        colors = colors,
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        baseStyle = TextStyle(
            fontSize = 20.sp,
            lineHeight = 29.sp,
            fontWeight = FontWeight.Bold,
            color = colors.title,
        ),
        onExternalLink = onExternalLink,
    )
}

@Composable
private fun PostHeading(
    level: Int,
    inlines: List<CoolapkInline>,
    colors: CoolapkPostColors,
    onExternalLink: (String) -> Unit,
) {
    val fontSize = when (level) {
        1 -> 19.sp
        2 -> 18.sp
        3 -> 17.sp
        else -> 16.sp
    }
    PostInlineText(
        inlines = inlines,
        colors = colors,
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        baseStyle = TextStyle(
            fontSize = fontSize,
            lineHeight = fontSize * 1.5f,
            fontWeight = FontWeight.SemiBold,
            color = colors.title,
        ),
        onExternalLink = onExternalLink,
    )
}

@Composable
private fun PostInlineText(
    inlines: List<CoolapkInline>,
    colors: CoolapkPostColors,
    modifier: Modifier = Modifier,
    baseStyle: TextStyle = TextStyle(fontSize = 16.sp, lineHeight = 28.sp, color = colors.text),
    onExternalLink: (String) -> Unit,
) {
    if (inlines.isEmpty()) return
    val currentOnExternalLink by rememberUpdatedState(onExternalLink)
    val linkStyles = remember(colors.link) {
        TextLinkStyles(style = SpanStyle(color = colors.link))
    }

    val annotated = buildAnnotatedString {
        var emojiIndex = 0
        for (inline in inlines) {
            when (inline) {
                is CoolapkInline.Txt -> {
                    val style = inline.style
                    val span = SpanStyle(
                        fontWeight = if (style.bold) FontWeight.Bold else null,
                        fontStyle = if (style.italic) FontStyle.Italic else null,
                        textDecoration = when {
                            style.underline && style.strike -> TextDecoration.combine(
                                listOf(TextDecoration.Underline, TextDecoration.LineThrough),
                            )
                            style.underline -> TextDecoration.Underline
                            style.strike -> TextDecoration.LineThrough
                            else -> null
                        },
                        fontFamily = if (style.code) FontFamily.Monospace else null,
                        fontSize = if (style.code) 14.5.sp else TextUnit.Unspecified,
                        background = if (style.code) colors.codeBg else Color.Unspecified,
                        color = if (style.link != null) colors.link else Color.Unspecified,
                    )
                    val link = style.link
                    if (link != null) {
                        withLink(
                            LinkAnnotation.Clickable(
                                tag = link,
                                styles = linkStyles,
                                linkInteractionListener = LinkInteractionListener { currentOnExternalLink(link) },
                            ),
                        ) {
                            withStyle(span) { append(inline.text) }
                        }
                    } else {
                        withStyle(span) { append(inline.text) }
                    }
                }

                is CoolapkInline.Emoji -> {
                    val id = "cp_emoji_${emojiIndex}"
                    emojiIndex++
                    appendInlineContent(id, "[表情]")
                }
            }
        }
    }
    val inlineContent = remember(inlines) {
        val map = LinkedHashMap<String, InlineTextContent>()
        var index = 0
        for (inline in inlines) {
            if (inline is CoolapkInline.Emoji) {
                val id = "cp_emoji_${index++}"
                map[id] = InlineTextContent(
                    Placeholder(
                        width = 1.35.em,
                        height = 1.35.em,
                        placeholderVerticalAlign = PlaceholderVerticalAlign.Center,
                    ),
                ) {
                    CoolapkEmoji(inline.src)
                }
            }
        }
        map
    }
    Text(
        text = annotated,
        modifier = modifier,
        inlineContent = inlineContent,
        style = baseStyle,
    )
}


@Composable
private fun CoolapkEmoji(src: String) {
    if (src.startsWith("data:image/", ignoreCase = true)) {
        val base64 = remember(src) { extractBase64FromDataUri(src) }
        val bitmap by produceState<ImageBitmap?>(initialValue = null, key1 = base64) {
            value = if (base64 == null) {
                null
            } else {
                withContext(Dispatchers.IO) { decodeAiInlineImage(base64, 256) }
            }
        }
        val shown = bitmap
        if (shown != null) {
            Image(
                bitmap = shown,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit,
            )
        }
    } else {
        val context = LocalContext.current
        val request = remember(src) {
            val builder = ImageRequest.Builder(context)
                .data(src)
                .crossfade(false)
            coolapkImageHeadersFor(src).forEach { (name, value) -> builder.addHeader(name, value) }
            builder.build()
        }
        val painter = rememberAsyncImagePainter(request)
        Image(
            painter = painter,
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Fit,
        )
    }
}

@Composable
private fun PostImage(
    block: CoolapkBlock.Image,
    colors: CoolapkPostColors,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    var attempt by remember(block.url) { mutableIntStateOf(0) }
    val request = remember(block.url, attempt) {
        val builder = ImageRequest.Builder(context)
            .data(block.url)
            .crossfade(false)
        coolapkImageHeadersFor(block.url).forEach { (name, value) -> builder.addHeader(name, value) }
        builder.build()
    }
    val caption = block.caption.toPlainText()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = if (block.isCover) 2.dp else 4.dp),
    ) {
        SubcomposeAsyncImage(
            model = request,
            contentDescription = caption.ifEmpty { null },
            contentScale = if (block.isCover) ContentScale.Crop else ContentScale.FillWidth,
            modifier = Modifier
                .fillMaxWidth()
                .then(if (block.isCover) Modifier.aspectRatio(1264f / 568f) else Modifier)
                .clip(RoundedCornerShape(if (block.isCover) 8.dp else 6.dp))
                .background(colors.codeBg)
                .clickable(onClick = onClick),
            loading = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (block.isCover) Modifier.fillMaxHeight() else Modifier.height(220.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(28.dp),
                        color = colors.muted,
                        strokeWidth = 2.5.dp,
                    )
                }
            },
            error = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (block.isCover) Modifier.fillMaxHeight() else Modifier.height(150.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { attempt++ }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.module_coolapk_post_image_failed),
                            color = colors.muted,
                            fontSize = 13.sp,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.module_coolapk_post_image_retry),
                            color = colors.link,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            },
            success = {
                val painter = painter
                val intrinsic = painter.intrinsicSize
                val ratio = if (intrinsic.isSpecified && intrinsic.width > 0f && intrinsic.height > 0f) {
                    intrinsic.width / intrinsic.height
                } else {
                    16f / 9f
                }
                Image(
                    painter = painter,
                    contentDescription = caption.ifEmpty { null },
                    contentScale = if (block.isCover) ContentScale.Crop else ContentScale.FillWidth,
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (block.isCover) Modifier.fillMaxHeight() else Modifier.aspectRatio(ratio)),
                )
            },
        )
        if (block.caption.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp, start = 2.dp, end = 2.dp),
                contentAlignment = Alignment.Center,
            ) {
                PostInlineText(
                    inlines = block.caption,
                    colors = colors,
                    baseStyle = TextStyle(
                        fontSize = 13.sp,
                        lineHeight = 19.5.sp,
                        color = colors.muted,
                    ),
                    onExternalLink = {},
                )
            }
        }
    }
}

@Composable
private fun PostLinkCard(
    block: CoolapkBlock.LinkCard,
    colors: CoolapkPostColors,
    onExternalLink: (String) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(colors.quoteBg)
            .clickable { onExternalLink(block.url) }
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Text(
            text = block.title,
            color = colors.title,
            fontSize = 15.sp,
            lineHeight = 21.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
        )
        if (block.subTitle.isNotBlank()) {
            Text(
                text = block.subTitle,
                color = colors.muted,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                maxLines = 2,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        Text(
            text = block.url,
            color = colors.link,
            fontSize = 12.sp,
            lineHeight = 18.sp,
            maxLines = 1,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
private fun PostQuote(
    blocks: List<CoolapkBlock>,
    colors: CoolapkPostColors,
    onExternalLink: (String) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .background(colors.quoteBg)
            .drawBehind {
                drawRect(
                    color = colors.border,
                    topLeft = Offset.Zero,
                    size = Size(3.dp.toPx(), size.height),
                )
            }
            .padding(start = 15.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp),
    ) {
        for (block in blocks) {
            when (block) {
                is CoolapkBlock.Paragraph -> PostInlineText(
                    inlines = block.inlines,
                    colors = colors,
                    baseStyle = TextStyle(fontSize = 15.sp, lineHeight = 26.sp, color = colors.muted),
                    onExternalLink = onExternalLink,
                )
                is CoolapkBlock.Heading -> PostHeading(block.level, block.inlines, colors, onExternalLink)
                is CoolapkBlock.Quote -> PostQuote(block.blocks, colors, onExternalLink)
                is CoolapkBlock.ListBlock -> PostList(block.items, colors, onExternalLink)
                is CoolapkBlock.Code -> PostCode(block.text, colors)
                CoolapkBlock.Divider -> PostDivider(colors)
                else -> Unit
            }
        }
    }
}

@Composable
private fun PostList(
    items: List<CoolapkListItem>,
    colors: CoolapkPostColors,
    onExternalLink: (String) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(4.dp),
    ) {
        for (item in items) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = (item.level * 16).dp),
                verticalAlignment = Alignment.Top,
            ) {
                Text(
                    text = item.marker,
                    color = colors.text,
                    fontSize = 16.sp,
                    lineHeight = 28.sp,
                    modifier = Modifier.width(if (item.marker == "•") 18.dp else 26.dp),
                )
                PostInlineText(
                    inlines = item.inlines,
                    colors = colors,
                    modifier = Modifier.weight(1f),
                    onExternalLink = onExternalLink,
                )
            }
        }
    }
}

@Composable
private fun PostCode(text: String, colors: CoolapkPostColors) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .background(colors.codeBg)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Text(
            text = text,
            color = colors.text,
            fontSize = 13.5.sp,
            lineHeight = 21.sp,
            fontFamily = FontFamily.Monospace,
        )
    }
}

@Composable
private fun PostDivider(colors: CoolapkPostColors) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .height(1.dp)
            .background(colors.border),
    )
}