package com.sukisu.ultra.ai

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImagePainter
import coil.compose.SubcomposeAsyncImage
import coil.compose.SubcomposeAsyncImageContent
import com.sukisu.ultra.R
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme

/**
 * Miuix 主题下的「参考引用」区域，内容结构与 RikkaHub 的 ChatMessageCitations 对齐，
 * 但折叠态改成一体式可展开栏：整行圆角卡片 + 右侧展开/收起箭头，展开后列表接在同一张卡片
 * 下方，让用户一眼看出是原地展开/收起，而不是点击胶囊弹出独立窗口。
 */
@Composable
internal fun AiCitationSourcesCardMiuix(
    items: List<AiCitationItem>,
    onOpenUrl: (String) -> Unit,
    onOpenHelp: (AiCitationItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (items.isEmpty()) return
    var expanded by remember { mutableStateOf(false) }
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(colorScheme.surfaceContainerHigh)
            .animateContentSize(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded }
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CitationIconRowMiuix(items = items, size = 18.dp)
            Text(
                text = stringResource(R.string.ai_citations_count, items.size),
                style = MiuixTheme.textStyles.footnote1,
                color = colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Icon(
                imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = stringResource(
                    if (expanded) R.string.ai_question_collapse else R.string.ai_question_expand,
                ),
                tint = colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.size(20.dp),
            )
        }
        if (expanded) {
            HorizontalDivider(modifier = Modifier.padding(horizontal = 12.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items.forEachIndexed { index, item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                if (item.isHelp) onOpenHelp(item) else onOpenUrl(item.url)
                            }
                            .padding(vertical = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        CitationIconMiuix(item = item, size = 20.dp)
                        Text(
                            text = "${index + 1}. ${item.title}",
                            style = MiuixTheme.textStyles.footnote1,
                            color = colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CitationIconRowMiuix(
    items: List<AiCitationItem>,
    size: Dp,
) {
    val displayItems = remember(items) {
        items.distinctBy { if (it.isHelp) "help" else hostOfCitationUrl(it.url).ifBlank { it.url } }
            .take(3)
    }
    Layout(
        content = {
            displayItems.forEach { item ->
                CitationIconMiuix(
                    item = item,
                    size = size,
                    modifier = Modifier.clip(CircleShape),
                )
            }
        },
    ) { measurables, constraints ->
        val placeables = measurables.map { it.measure(constraints) }
        val iconSize = size.roundToPx()
        val overlap = 4.dp.roundToPx()
        val step = (iconSize - overlap).coerceAtLeast(1)
        val width = if (placeables.isEmpty()) 0 else iconSize + (placeables.size - 1) * step
        val height = if (placeables.isEmpty()) 0 else placeables.maxOfOrNull { it.height } ?: 0
        layout(width, height) {
            var x = 0
            placeables.forEach { placeable ->
                placeable.placeRelative(x = x, y = 0)
                x += step
            }
        }
    }
}

@Composable
private fun CitationIconMiuix(
    item: AiCitationItem,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(colorScheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center,
    ) {
        if (item.isHelp) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.HelpOutline,
                contentDescription = null,
                tint = colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.size(size * 0.62f),
            )
        } else {
            val faviconUrl = remember(item.url) { citationFaviconUrl(item.url) }
            val fallback = remember(item.url) { citationFallbackLetter(item.url).toString() }
            if (faviconUrl != null) {
                SubcomposeAsyncImage(
                    model = faviconUrl,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    if (painter.state is AsyncImagePainter.State.Success) {
                        SubcomposeAsyncImageContent()
                    } else {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                text = fallback,
                                style = MiuixTheme.textStyles.footnote2,
                                color = colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    }
                }
            } else {
                Text(
                    text = fallback,
                    style = MiuixTheme.textStyles.footnote2,
                    color = colorScheme.onSurfaceVariantSummary,
                )
            }
        }
    }
}