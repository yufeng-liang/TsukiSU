package com.sukisu.ultra.ai
import com.sukisu.ultra.R

import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text


import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme

/** Miuix 主题下已发送图片的只读缩略图，不混用 Material3 组件。 */
@Composable
internal fun SentImagesRowMiuix(
    images: List<AiImage>,
    modifier: Modifier = Modifier,
) {
    if (images.isEmpty()) return
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        images.forEach { image ->
            val bitmap = remember(image.base64) { decodeAiThumbnail(image.base64) }
            if (bitmap != null) {
                Image(
                    bitmap = bitmap,
                    contentDescription = stringResource(R.string.ai_image_preview),
                    modifier = Modifier.size(64.dp).clip(RoundedCornerShape(10.dp)),
                    contentScale = ContentScale.Crop,
                )
            }
        }
    }
}

/** Miuix 主题下待发送图片缩略图；删除按钮沿用 RikkaHub 的 26dp 圆形点击区。 */
@Composable
internal fun PendingImagesRowMiuix(
    images: List<AiImage>,
    onRemove: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (images.isEmpty()) return
    var previewIndex by remember { mutableStateOf<Int?>(null) }
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        // 每张缩略图按输入区宽度五等分：5 张刚好排满一行，超过 5 张自动换行。
        val gap = 8.dp
        val itemSize = ((maxWidth - gap * 4) / 5).coerceAtLeast(44.dp)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalArrangement = Arrangement.spacedBy(gap),
        ) {
            images.forEachIndexed { index, image ->
                val bitmap = remember(image.base64) { decodeAiThumbnail(image.base64) }
                Box(
                    modifier = Modifier
                        .size(itemSize)
                        .clickable { previewIndex = index },
                ) {
                    if (bitmap != null) {
                        Image(
                            bitmap = bitmap,
                            contentDescription = stringResource(R.string.ai_image_preview),
                            modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(10.dp)),
                            contentScale = ContentScale.Crop,
                        )
                    } else {
                        Box(
                            Modifier.fillMaxSize().clip(RoundedCornerShape(10.dp)).background(colorScheme.surfaceContainerHigh),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .clip(CircleShape)
                            .size(26.dp)
                            .clickable(onClick = { onRemove(index) }),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ai_ic_remove),
                            contentDescription = stringResource(R.string.ai_image_remove),
                            tint = Color.Unspecified,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
    }
    AiPendingImagePreviewHost(images = images, initialIndex = previewIndex, onDismiss = { previewIndex = null })
}

/** Miuix 主题下待发送文件卡片，使用 AiAppCard 保持 HyperOS 口径。 */
@Composable
internal fun PendingFilesRowMiuix(
    files: List<AiFileAttachment>,
    onRemove: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (files.isEmpty()) return
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        files.forEachIndexed { index, file ->
            AiAppCard(
                modifier = Modifier.fillMaxWidth(),
                insideMargin = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        painter = painterResource(R.drawable.ai_ic_plus_file),
                        contentDescription = stringResource(R.string.ai_fix_ui_file_attached, file.name),
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = file.name,
                        style = MiuixTheme.textStyles.body2,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        onClick = { onRemove(index) },
                        modifier = Modifier.size(24.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ai_ic_remove),
                            contentDescription = stringResource(R.string.ai_file_remove),
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
            }
        }
    }
}
