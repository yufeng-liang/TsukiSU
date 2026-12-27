package com.sukisu.ultra.ai

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import com.sukisu.ultra.R
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * Material 主题下的工具详情组件：JSON 语法高亮文本 + 文件产物行（对应模块① B）。
 * Miuix 主题对应 [AiJsonHighlightedTextMiuix] / [AiToolArtifactsRowMiuix]。
 */

/**
 * 渲染工具参数 / 结果 JSON：合法 JSON 用等宽字体 + 主题色按 token 高亮，文本可复制选择；
 * 非法或空内容回退普通等宽 Text。
 */
@Composable
internal fun AiJsonHighlightedTextMaterial(
    raw: String,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
) {
    val tokens = remember(raw) { highlightToolJson(raw) }
    if (tokens == null) {
        Text(
            text = raw,
            modifier = modifier.verticalScroll(rememberScrollState()),
            fontFamily = FontFamily.Monospace,
            maxLines = maxLines,
        )
        return
    }
    val colors = MaterialTheme.colorScheme
    fun tokenColor(kind: AiJsonTokenKind): Color = when (kind) {
        AiJsonTokenKind.KEY -> colors.primary
        AiJsonTokenKind.STRING -> colors.tertiary
        AiJsonTokenKind.NUMBER -> colors.secondary
        AiJsonTokenKind.BOOLEAN, AiJsonTokenKind.NULL -> colors.error
        AiJsonTokenKind.PUNCTUATION, AiJsonTokenKind.WHITESPACE -> colors.onSurfaceVariant
    }
    val annotated: AnnotatedString = buildAnnotatedString {
        tokens.forEach { token ->
            withStyle(
                style = SpanStyle(
                    color = tokenColor(token.kind),
                    fontFamily = FontFamily.Monospace,
                ),
            ) {
                append(token.text)
            }
        }
    }
    SelectionContainer {
        Text(
            text = annotated,
            modifier = modifier.verticalScroll(rememberScrollState()),
            maxLines = maxLines,
            fontFamily = FontFamily.Monospace,
        )
    }
}

/**
 * 文件产物 chip 行：每个写入 / 导出 / 生成的文件一张卡片，带打开 / 分享 / 导出操作。
 * artifacts 为空时直接 return，不渲染占位。
 */
@Composable
internal fun AiToolArtifactsRowMaterial(
    artifacts: List<AiEditedFileArtifact>,
    onOpen: (AiEditedFileArtifact) -> Unit,
    onShare: (AiEditedFileArtifact) -> Unit,
    onExport: (AiEditedFileArtifact) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (artifacts.isEmpty()) return
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        artifacts.forEach { artifact ->
            Surface(
                shape = RoundedCornerShape(10.dp),
                tonalElevation = 1.dp,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Description,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = artifact.name,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    IconButton(
                        onClick = { onOpen(artifact) },
                        modifier = Modifier.size(36.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.OpenInNew,
                            contentDescription = stringResource(R.string.ai_file_open),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    IconButton(
                        onClick = { onShare(artifact) },
                        modifier = Modifier.size(36.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = stringResource(R.string.ai_file_share),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    IconButton(
                        onClick = { onExport(artifact) },
                        modifier = Modifier.size(36.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Download,
                            contentDescription = stringResource(R.string.ai_file_export),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
    }
}
