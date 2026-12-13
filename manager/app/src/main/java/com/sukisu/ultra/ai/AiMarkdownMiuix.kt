package com.sukisu.ultra.ai
import com.sukisu.ultra.R

import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import me.rerere.bettertext.highlight.CODE_FONT_FEATURES
import me.rerere.bettertext.highlight.HighlightTextColorPalette
import me.rerere.bettertext.highlight.rememberHighlightedCode
import me.rerere.bettertext.latex.LatexBlock
import me.rerere.bettertext.latex.LatexInline
import me.rerere.bettertext.markdown.LocalMarkdownTextStyle
import me.rerere.bettertext.markdown.Markdown
import me.rerere.bettertext.markdown.rememberMarkdownDocument
import me.rerere.bettertext.markdown.MarkdownBlock
import me.rerere.bettertext.markdown.MarkdownComponents
import me.rerere.bettertext.markdown.MarkdownInline
import me.rerere.bettertext.markdown.MarkdownInlineContent
import me.rerere.bettertext.markdown.MarkdownTheme
import me.rerere.bettertext.text.BetterSelectionContainer
import me.rerere.bettertext.text.BetterText
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text



import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme

@Composable
fun AiMarkdownMiuix(
    content: String,
    allowCodeExecution: Boolean,
    onRunCode: (String) -> Unit,
    streaming: Boolean = false,
    onStreamingSettled: ((Boolean) -> Unit)? = null,
) {
    val currentOnRunCode = rememberUpdatedState(onRunCode)
    val theme = rememberMiuixMarkdownTheme()
    val components = remember(colorScheme, MiuixTheme.textStyles, allowCodeExecution) {
        miuixMarkdownComponents(
            allowCodeExecution = allowCodeExecution,
            onRunCode = { currentOnRunCode.value(it) },
        )
    }
    val display = rememberAiStreamingDisplay(content, streaming)
    // 把「显示层是否已经追平」上报给上层：数据层 streaming 转 false 之后，逐字动画还要跑几百毫秒，
    // 操作行（复制/分享）要等这里追平再出现，否则按钮会先于最后几个字冒出来。
    val currentOnStreamingSettled = rememberUpdatedState(onStreamingSettled)
    val settled = !display.streaming
    SideEffect { currentOnStreamingSettled.value?.invoke(settled) }

    // key 化缓存解析结果：key = 可见文本 + 软换行口径 + 流式标记。文本没追平时前缀稳定、只在尾部增长，
    // 文档按新文本增量重算；文本追平后再重组（切主题、滚进滚出）不会重复解析同一篇 Markdown。
    // 主题色/字号不进解析 key：AST 与配色无关，主题切换只重绘不重解析。
    val document = rememberMarkdownDocument(display.text, true, display.streaming)

    // 选择容器放在外层，保证长按可以跨段落选择文本。
    BetterSelectionContainer(modifier = Modifier.fillMaxWidth()) {
        Markdown(
            document = document,
            // 流式时内容每几十毫秒增长一次，高度动画会被不断重启反而造成抖动；
            // 只在文本追平、进入稳定状态后保留 220ms 高度过渡（与聊天页其它高度动画同一口径）。
            modifier = Modifier.fillMaxWidth().then(
                if (display.streaming) Modifier else Modifier.animateContentSize(animationSpec = tween(220)),
            ),
            style = MiuixTheme.textStyles.body1.copy(color = colorScheme.onSurface),
            theme = theme,
            components = components,
        )
    }
}

@Composable
private fun rememberMiuixMarkdownTheme(): MarkdownTheme {
    val colors = colorScheme
    val textStyles = MiuixTheme.textStyles
    return remember(colors, textStyles) {
        MarkdownTheme(
            headings = listOf(
                textStyles.title2.copy(fontWeight = FontWeight.Bold),
                textStyles.title3.copy(fontWeight = FontWeight.Bold),
                textStyles.title4.copy(fontWeight = FontWeight.Bold),
                textStyles.body1.copy(fontWeight = FontWeight.Bold),
                textStyles.body2.copy(fontWeight = FontWeight.Bold),
                textStyles.footnote1.copy(fontWeight = FontWeight.Bold),
            ),
            link = SpanStyle(
                color = colors.primary,
                textDecoration = TextDecoration.Underline,
            ),
            inlineCode = SpanStyle(
                color = colors.primary,
                fontFamily = FontFamily.Monospace,
                fontSize = 0.9.em,
                background = colors.surfaceContainerHigh,
            ),
            blockSpacing = 10.dp,
            markerColor = colors.primary,
            quoteColor = colors.dividerLine,
            dividerColor = colors.dividerLine,
        )
    }
}

private fun miuixMarkdownComponents(
    allowCodeExecution: Boolean,
    onRunCode: (String) -> Unit,
): MarkdownComponents {
    return MarkdownComponents(
        codeBlock = { block ->
            MiuixCodeBlock(
                block = block,
                allowCodeExecution = allowCodeExecution,
                onRunCode = onRunCode,
            )
        },
        table = { table -> MiuixMarkdownTable(table) },
        image = { image, _ -> MiuixImagePlaceholder(image) },
        mathBlock = { formula ->
            val style = LocalMarkdownTextStyle.current
            LatexBlock(
                latex = formula,
                fontSize = style.fontSize,
                color = style.color,
            )
        },
        details = { block, summary, detailsContent ->
            MiuixCollapsibleDetails(
                initiallyOpen = block.open,
                summary = summary,
                content = detailsContent,
            )
        },
        inlineMath = { formula -> LatexInline.cached(formula, context) },
    )
}

@Composable
private fun MiuixCodeBlock(
    block: MarkdownBlock.CodeBlock,
    allowCodeExecution: Boolean,
    onRunCode: (String) -> Unit,
) {
    val context = LocalContext.current
    val copyText = rememberAiCopyText()
    val haptics = rememberAiHaptics()
    val downloadSaved = stringResource(R.string.ai_code_download_saved)
    val downloadFailed = stringResource(R.string.ai_code_download_failed)
    val background = colorScheme.surfaceContainerHighest
    val codeColors = if (background.luminance() < 0.5f) {
        HighlightTextColorPalette.AtomOneDark
    } else {
        HighlightTextColorPalette.AtomOneLight
    }
    val highlighted = rememberHighlightedCode(block.code, block.language.orEmpty(), codeColors)
    var expanded by rememberSaveable(block.code) { mutableStateOf(false) }
    val executable = isExecutableLanguage(block.language)
    val lineCount = block.code.trimEnd('\n').count { it == '\n' } + 1

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(background),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(colorScheme.surfaceContainerHigh)
                .padding(start = 10.dp, end = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = block.language?.takeIf { it.isNotBlank() } ?: "text",
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MiuixTheme.textStyles.footnote1,
                fontFamily = FontFamily.Monospace,
                color = colorScheme.onSurfaceVariantSummary,
            )
            if (executable) {
                Text(
                    text = stringResource(
                        if (allowCodeExecution) {
                            R.string.ai_code_executable
                        } else {
                            R.string.ai_code_execution_off
                        },
                    ),
                    modifier = Modifier
                        .background(
                            if (allowCodeExecution) colorScheme.primaryContainer else colorScheme.surfaceContainerHighest,
                            RoundedCornerShape(5.dp),
                        )
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    style = MiuixTheme.textStyles.footnote1,
                    color = if (allowCodeExecution) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariantSummary,
                )
            }
            if (allowCodeExecution && executable) {
                IconButton(
                    onClick = {
                        haptics.tap()
                        onRunCode(block.code)
                    },
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Play),
                        contentDescription = stringResource(R.string.ai_code_run),
                        modifier = Modifier.size(16.dp),
                        tint = colorScheme.primary,
                    )
                }
            }
            IconButton(
                onClick = {
                    haptics.tap()
                    copyText(block.code)
                },
                modifier = Modifier.size(32.dp),
            ) {
                Icon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Copy),
                    contentDescription = stringResource(R.string.ai_code_copy),
                    modifier = Modifier.size(15.dp),
                    tint = colorScheme.onSurfaceVariantSummary,
                )
            }
            IconButton(
                onClick = {
                    haptics.tap()
                    // 接住写入结果：失败多为存储权限问题，必须给可见反馈。
                    val saved = downloadCodeToDownloads(context, block.code, block.language)
                    Toast.makeText(
                        context,
                        if (saved) downloadSaved else downloadFailed,
                        Toast.LENGTH_SHORT,
                    ).show()
                },
                modifier = Modifier.size(32.dp),
            ) {
                Icon(
                    imageVector = AiDownloadIcon,
                    contentDescription = stringResource(R.string.ai_code_download),
                    modifier = Modifier.size(17.dp),
                    tint = colorScheme.onSurfaceVariantSummary,
                )
            }
        }
        BetterText(
            text = highlighted,
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 11.dp, vertical = 10.dp),
            style = MiuixTheme.textStyles.body2.copy(
                color = codeColors.fallback,
                fontFamily = FontFamily.Monospace,
                fontFeatureSettings = CODE_FONT_FEATURES,
            ),
            maxLines = if (!block.closed || expanded) Int.MAX_VALUE else AI_CODE_COLLAPSED_LINES,
        )
        if (block.closed && lineCount > AI_CODE_COLLAPSED_LINES) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        haptics.select()
                        expanded = !expanded
                    }
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(
                        if (expanded) R.string.ai_code_fold else R.string.ai_code_expand,
                    ),
                    style = MiuixTheme.textStyles.footnote1,
                    color = colorScheme.primary,
                )
            }
        }
    }
}

@Composable
private fun MiuixMarkdownTable(table: MarkdownBlock.Table) {
    val rows = remember(table) { listOf(table.header) + table.rows }
    val columns = remember(rows) { rows.maxOfOrNull { it.size } ?: 0 }
    if (columns == 0) return
    val grid = colorScheme.dividerLine
    val lines = remember { arrayOf(IntArray(0), IntArray(0)) }
    val shape = RoundedCornerShape(8.dp)

    Box(
        modifier = Modifier
            .border(1.dp, grid, shape)
            .clip(shape)
            .horizontalScroll(rememberScrollState()),
    ) {
        Layout(
            content = {
                rows.forEachIndexed { rowIndex, row ->
                    for (columnIndex in 0 until columns) {
                        val cell = row.getOrNull(columnIndex)
                        val align = cell?.style?.textAlign?.takeIf { it != TextAlign.Unspecified }
                            ?: table.alignments.getOrNull(columnIndex)
                            ?: TextAlign.Start
                        Box(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            contentAlignment = when (align) {
                                TextAlign.Center -> Alignment.Center
                                TextAlign.End, TextAlign.Right -> Alignment.CenterEnd
                                else -> Alignment.CenterStart
                            },
                        ) {
                            if (cell != null) {
                                MarkdownInlineContent(
                                    content = cell.content,
                                    style = TextStyle(
                                        fontWeight = if (rowIndex == 0) FontWeight.SemiBold else null,
                                    ).merge(cell.style),
                                )
                            }
                        }
                    }
                }
            },
            modifier = Modifier.drawBehind {
                val stroke = 1.dp.toPx()
                for (index in 1 until lines[0].size - 1) {
                    val x = lines[0][index].toFloat()
                    drawLine(grid, Offset(x, 0f), Offset(x, size.height), stroke)
                }
                for (index in 1 until lines[1].size - 1) {
                    val y = lines[1][index].toFloat()
                    drawLine(grid, Offset(0f, y), Offset(size.width, y), stroke)
                }
            },
        ) { measurables, _ ->
            val minWidth = 80.dp.roundToPx()
            val maxWidth = 200.dp.roundToPx()
            val widths = IntArray(columns) { column ->
                rows.indices.maxOf { row ->
                    measurables[row * columns + column].maxIntrinsicWidth(Constraints.Infinity)
                }.coerceIn(minWidth, maxWidth)
            }
            val placeables = measurables.mapIndexed { index, measurable ->
                measurable.measure(Constraints.fixedWidth(widths[index % columns]))
            }
            val heights = IntArray(rows.size) { row ->
                (0 until columns).maxOf { column -> placeables[row * columns + column].height }
            }
            val xs = IntArray(columns + 1)
            for (column in 0 until columns) xs[column + 1] = xs[column] + widths[column]
            val ys = IntArray(rows.size + 1)
            for (row in rows.indices) ys[row + 1] = ys[row] + heights[row]
            lines[0] = xs
            lines[1] = ys
            layout(xs.last(), ys.last()) {
                placeables.forEachIndexed { index, placeable ->
                    placeable.place(xs[index % columns], ys[index / columns])
                }
            }
        }
    }
}

@Composable
private fun MiuixImagePlaceholder(image: MarkdownInline.Image) {
    Box(
        modifier = Modifier
            .background(colorScheme.surfaceContainerHigh, RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Text(
            text = "🖼 " + (image.alt?.takeIf { it.isNotBlank() } ?: image.url),
            style = MiuixTheme.textStyles.footnote1,
            color = colorScheme.onSurfaceVariantSummary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun MiuixCollapsibleDetails(
    initiallyOpen: Boolean,
    summary: @Composable () -> Unit,
    content: @Composable () -> Unit,
) {
    var expanded by rememberSaveable(initiallyOpen) { mutableStateOf(initiallyOpen) }
    val rotation by animateFloatAsState(if (expanded) 90f else 0f)
    val arrowColor = colorScheme.onSurfaceVariantSummary

    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(6.dp))
                .clickable { expanded = !expanded }
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Spacer(
                modifier = Modifier
                    .size(18.dp)
                    .rotate(rotation)
                    .drawBehind {
                        val path = Path().apply {
                            moveTo(size.width * 0.4f, size.height * 0.25f)
                            lineTo(size.width * 0.65f, size.height * 0.5f)
                            lineTo(size.width * 0.4f, size.height * 0.75f)
                        }
                        drawPath(
                            path = path,
                            color = arrowColor,
                            style = Stroke(
                                width = 1.5.dp.toPx(),
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round,
                            ),
                        )
                    },
            )
            summary()
        }
        AnimatedVisibility(visible = expanded) {
            Box(Modifier.padding(start = 22.dp, top = 6.dp)) {
                content()
            }
        }
    }
}
