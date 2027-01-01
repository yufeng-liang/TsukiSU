package com.sukisu.ultra.ai

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.text.AnnotatedString
import me.rerere.bettertext.highlight.CodeHighlighter
import me.rerere.bettertext.highlight.HighlightTextColorPalette
import me.rerere.bettertext.highlight.LocalCodeHighlighter
import me.rerere.bettertext.highlight.MAX_HIGHLIGHTED_LENGTH
import me.rerere.bettertext.markdown.MarkdownDocument
import me.rerere.bettertext.markdown.rememberMarkdownDocument

/**
 * AI 聊天列表的跨组合渲染缓存。
 *
 * 多轮会话里消息很长时，LazyColumn 会把滑出屏幕的列表项整个销毁；再滑回来时 `remember`
 * 里的产物全部丢失，正文 Markdown 解析、代码块高亮、整轮渲染视图（切块 / 卡片定位 / 引用解析）
 * 都要在主线程重新同步算一遍，一次滑进好几条内容多的消息就会掉帧。
 *
 * 这些结果只由消息内容决定、与界面状态无关，所以放进有上限的全局 LRU 里：
 * 第二次滑进同一轮直接命中，滚动时主线程不再做解析类重活；上限按条目数和文本总量双重限制，
 * 不会把长会话全部留在内存里。
 */
internal object AiRenderCache {

    /** 已结束轮次的解析结果条数上限（正文长度总量限制见下）。 */
    private const val MAX_MARKDOWN_DOCUMENTS = 80

    /** Markdown 源码总量上限：解析后的文档对象比源码大几倍，避免长会话长期占内存。 */
    private const val MAX_MARKDOWN_CHARS = 240_000

    private const val MAX_HIGHLIGHT_ENTRIES = 96
    private const val MAX_HIGHLIGHT_CHARS = 160_000

    private const val MAX_TURN_VIEW_ENTRIES = 48

    private const val MAX_LINKED_CITATIONS = 96
    private const val MAX_LINKED_CITATION_CHARS = 240_000

    private val markdownCache =
        BoundedLruMap<String, MarkdownDocument>(MAX_MARKDOWN_DOCUMENTS, MAX_MARKDOWN_CHARS) { key, _ -> key.length }

    private val highlightCache =
        BoundedLruMap<AiCodeHighlightKey, AnnotatedString>(MAX_HIGHLIGHT_ENTRIES, MAX_HIGHLIGHT_CHARS) { key, _ -> key.code.length }

    private val turnViewCache =
        BoundedLruMap<List<AiChatMessage>, AiTurnView>(MAX_TURN_VIEW_ENTRIES)

    private val linkedCitationsCache =
        BoundedLruMap<AiCitationRenderKey, String>(MAX_LINKED_CITATIONS, MAX_LINKED_CITATION_CHARS) { key, value ->
            key.text.length + value.length
        }

    fun markdownDocument(content: String): MarkdownDocument? = markdownCache.get(content)

    fun putMarkdownDocument(content: String, document: MarkdownDocument) {
        markdownCache.put(content, document)
    }

    fun highlightedCode(key: AiCodeHighlightKey): AnnotatedString? = highlightCache.get(key)

    fun putHighlightedCode(key: AiCodeHighlightKey, highlighted: AnnotatedString) {
        highlightCache.put(key, highlighted)
    }

    fun turnView(messages: List<AiChatMessage>): AiTurnView? = turnViewCache.get(messages)

    fun putTurnView(messages: List<AiChatMessage>, view: AiTurnView) {
        turnViewCache.put(messages, view)
    }

    fun linkedCitations(key: AiCitationRenderKey): String? = linkedCitationsCache.get(key)

    fun putLinkedCitations(key: AiCitationRenderKey, text: String) {
        linkedCitationsCache.put(key, text)
    }

    /** 单测用：清空全部缓存。 */
    fun clear() {
        markdownCache.clear()
        highlightCache.clear()
        turnViewCache.clear()
        linkedCitationsCache.clear()
    }
}

/** 代码高亮的缓存键：高亮器、语言和配色任一变化都要重新高亮。 */
internal data class AiCodeHighlightKey(
    val highlighter: CodeHighlighter,
    val code: String,
    val language: String,
    val colors: HighlightTextColorPalette,
)

/** 引用链接化的缓存键：同一段正文 + 同一批来源得到同一个结果。 */
internal data class AiCitationRenderKey(
    val text: String,
    val sources: List<AiCitationSource>,
)

/**
 * 按「条目数 + 总权重」双重限制的 LRU。
 *
 * 权重由 [weightOf] 给出（这里是文本长度），超限时从最久未使用的条目开始淘汰；
 * 单条就超过总预算的结果不会留在缓存里，但调用方仍能拿到本次算出的值。
 */
private class BoundedLruMap<K, V>(
    private val maxEntries: Int,
    private val maxWeight: Int = Int.MAX_VALUE,
    private val weightOf: (K, V) -> Int = { _, _ -> 0 },
) {
    private val map = object : LinkedHashMap<K, V>(16, 0.75f, true) {}
    private var totalWeight = 0

    @Synchronized
    fun get(key: K): V? = map[key]

    @Synchronized
    fun put(key: K, value: V) {
        map.remove(key)?.let { totalWeight -= weightOf(key, it) }
        val weight = weightOf(key, value)
        // 单条就超出总预算的结果不值得缓存，直接跳过，避免顺带把其它缓存条目也挤空。
        if (weight > maxWeight) return
        map[key] = value
        totalWeight += weight
        val iterator = map.entries.iterator()
        while (iterator.hasNext() && (map.size > maxEntries || totalWeight > maxWeight)) {
            val eldest = iterator.next()
            totalWeight -= weightOf(eldest.key, eldest.value)
            iterator.remove()
        }
        if (totalWeight < 0) totalWeight = 0
    }

    @Synchronized
    fun clear() {
        map.clear()
        totalWeight = 0
    }
}

/**
 * 聊天正文的 Markdown 文档：流式期间沿用 bettertext 自带的后台增量解析；
 * 文本追平后把最终文档放进全局 LRU，之后滚出屏幕再滑回来直接复用，不再重新解析。
 *
 * 追平瞬间仍沿用同一个 bettertext 解析器，直接把它的增量结果当最终文档，
 * 不在主线程同步重解析整篇回答，避免回复刚结束时掉帧。
 */
@Composable
internal fun rememberAiMarkdownDocument(content: String, streaming: Boolean): MarkdownDocument {
    if (!streaming) {
        // 已结束的文档先查全局 LRU：滑回来直接命中，连解析器都不必创建。
        val cached = remember(content) { AiRenderCache.markdownDocument(content) }
        if (cached != null) return cached
    }
    val document = rememberMarkdownDocument(content, softBreakAsLineBreak = true, streaming = streaming)
    if (!streaming) {
        // 最终文档写入全局 LRU（同一份文档只写一次），供滑出屏幕后再次进入时复用。
        remember(content, document) { AiRenderCache.putMarkdownDocument(content, document) }
    }
    return document
}

/**
 * 代码块高亮结果：highlight.js 语法分析在主线程同步执行，滑出屏幕的代码块再滑回来时不重算。
 * 超长代码与 bettertext 原实现一致，直接按纯文本显示不高亮。
 */
@Composable
internal fun rememberAiHighlightedCode(
    code: String,
    language: String,
    colors: HighlightTextColorPalette,
): AnnotatedString {
    val highlighter = LocalCodeHighlighter.current
    // 只截断显示文本：横向滚动代码块里的超长单行会让 Compose 文本布局超限崩溃；
    // 复制 / 下载 / 执行按钮仍然拿原始 code。
    val displayCode = remember(code) { truncateLongCodeLinesForDisplay(code) }
    return remember(displayCode, language, colors, highlighter) {
        if (displayCode.length > MAX_HIGHLIGHTED_LENGTH) {
            AnnotatedString(displayCode)
        } else {
            val key = AiCodeHighlightKey(highlighter, displayCode, language, colors)
            AiRenderCache.highlightedCode(key)
                ?: highlighter.highlightToAnnotatedString(displayCode, language, colors)
                    .also { AiRenderCache.putHighlightedCode(key, it) }
        }
    }
}

/**
 * 一轮助手回复的渲染视图（切块、卡片定位、引用合并）。
 * 已结束的轮次进全局 LRU；流式中的轮次每 50ms 就换一份新消息列表，放进缓存只会互相挤占，
 * 仍按原方式每次现算。
 */
@Composable
internal fun rememberAiTurnView(messages: List<AiChatMessage>): AiTurnView = remember(messages) {
    AiRenderCache.turnView(messages)
        ?: buildAiTurnView(messages).also { view ->
            if (!view.streaming) AiRenderCache.putTurnView(messages, view)
        }
}

/**
 * 助手正文的引用处理：去掉帮助引用语法并把网页来源挂成行内角标。
 * 正文与来源都没变时（例如滚出屏幕再滑回来）直接复用上一次的结果。
 */
@Composable
internal fun rememberAiLinkedCitations(text: String, sources: List<AiCitationSource>): String =
    remember(text, sources) {
        val key = AiCitationRenderKey(text, sources)
        AiRenderCache.linkedCitations(key)
            ?: linkAiCitations(stripHelpCitationMarkup(text), sources)
                .also { AiRenderCache.putLinkedCitations(key, it) }
    }