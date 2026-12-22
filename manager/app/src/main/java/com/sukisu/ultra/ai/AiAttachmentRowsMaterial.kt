package com.sukisu.ultra.ai

import com.sukisu.ultra.R

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import android.widget.Toast
import kotlinx.coroutines.launch

/**
 * Material 主题下待发送图片的缩略图行。
 *
 * 这一组行只使用 Material3 控件，因此放在 Material 专属文件里；Miuix 主题有对应的
 * `PendingImagesRowMiuix` / `PendingFilesRowMiuix` / `SentImagesRowMiuix`，两套互不混用。
 */
@Composable
fun PendingImagesRow(
    images: List<AiImage>,
    onRemove: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (images.isEmpty()) return
    var previewIndex by remember { mutableStateOf<Int?>(null) }
    val originKeys = remember(images) { images.map { Any() } }
    val thumbnails = remember(images.map { it.base64 }) { images.map { decodeAiThumbnail(it.base64) } }
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        // 每张缩略图按输入区宽度五等分：5 张刚好排满一行，超过 5 张自动换行。
        val gap = 8.dp
        val itemSize = ((maxWidth - gap * 4) / 5).coerceAtLeast(44.dp)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalArrangement = Arrangement.spacedBy(gap),
        ) {
            images.forEachIndexed { index, _ ->
                val bitmap = thumbnails.getOrNull(index)
                var bounds by remember(index, bitmap) { mutableStateOf<Rect?>(null) }
                RegisterAiImageOneShot(
                    originKey = originKeys.getOrNull(index),
                    bounds = bounds,
                    cornerRadiusDp = 10f,
                    placeholder = bitmap?.let {
                        AiPreviewPlaceholder(
                            painter = BitmapPainter(it),
                            size = Size(it.width.toFloat(), it.height.toFloat()),
                        )
                    },
                    contentScale = ContentScale.Crop,
                )
                Box(
                    modifier = Modifier
                        .size(itemSize)
                        .onAiImageBoundsChanged { bounds = it }
                        .clickable { previewIndex = index },
                ) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        shape = RoundedCornerShape(10.dp),
                        tonalElevation = 1.dp,
                    ) {
                        if (bitmap != null) {
                            Image(
                                bitmap = bitmap,
                                contentDescription = stringResource(R.string.ai_image_preview),
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop,
                            )
                        } else {
                            Box(Modifier.fillMaxSize())
                        }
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
    AiPendingImagePreviewHost(
        images = images,
        originKeys = originKeys,
        initialIndex = previewIndex,
        onDismiss = { previewIndex = null },
        thumbnails = thumbnails,
    )
}

/**
 * Material 主题下待发送文件的卡片行。
 */
@Composable
fun PendingFilesRow(
    files: List<AiFileAttachment>,
    onRemove: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (files.isEmpty()) return
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        files.forEachIndexed { index, file ->
            Surface(
                shape = RoundedCornerShape(12.dp),
                tonalElevation = 1.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Description,
                        contentDescription = stringResource(R.string.ai_fix_ui_file_attached, file.name),
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = file.name,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        onClick = { onRemove(index) },
                        modifier = Modifier.size(24.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.ai_file_remove),
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
            }
        }
    }
}

/** Material 主题下已发送图片的只读缩略图，不提供删除按钮；点一下打开全屏大图，可左右滑动。 */
@Composable
fun SentImagesRow(
    images: List<AiImage>,
    modifier: Modifier = Modifier,
) {
    if (images.isEmpty()) return
    var previewIndex by remember { mutableStateOf<Int?>(null) }
    val originKeys = remember(images) { images.map { Any() } }
    val haptics = rememberAiHaptics()
    val thumbnails = remember(images.map { it.base64 }) { images.map { decodeAiThumbnail(it.base64) } }
    // 消息里最多 5 张图，窄屏放不下一行时自动换行，而不是把用户气泡顶出屏幕。
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        images.forEachIndexed { index, _ ->
            val bitmap = thumbnails.getOrNull(index)
            if (bitmap != null) {
                var bounds by remember(index, bitmap) { mutableStateOf<Rect?>(null) }
                RegisterAiImageOneShot(
                    originKey = originKeys.getOrNull(index),
                    bounds = bounds,
                    cornerRadiusDp = 10f,
                    placeholder = AiPreviewPlaceholder(
                        painter = BitmapPainter(bitmap),
                        size = Size(bitmap.width.toFloat(), bitmap.height.toFloat()),
                    ),
                    contentScale = ContentScale.Crop,
                )
                Image(
                    bitmap = bitmap,
                    contentDescription = stringResource(R.string.ai_image_preview),
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .onAiImageBoundsChanged { bounds = it }
                        .clickable {
                            haptics.tap()
                            previewIndex = index
                        },
                    contentScale = ContentScale.Crop,
                )
            } else {
                // 解码失败也保留占位块，避免附件从消息里“凭空消失”，用户仍知道这里原本有图。
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.16f)),
                )
            }
        }
    }
    AiPendingImagePreviewHost(
        images = images,
        originKeys = originKeys,
        initialIndex = previewIndex,
        onDismiss = { previewIndex = null },
        thumbnails = thumbnails,
    )
}

/**
 * Material 主题下已发送文件的只读卡片：图标 + 文件名，点一下弹出系统「选择打开方式」。
 * 卡片在用户气泡（primary 底）里，用 onPrimary 的半透明底和文字色保证明暗主题都清晰。
 */
@Composable
fun SentFilesRow(
    files: List<AiFileAttachment>,
    modifier: Modifier = Modifier,
) {
    if (files.isEmpty()) return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptics = rememberAiHaptics()
    val failedText = stringResource(R.string.ai_file_open_failed)
    // 暂存大文件要几百毫秒，期间忽略重复点击，避免连弹两个选择器；连续打开不同文件也会串写。
    var opening by remember { mutableStateOf(false) }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        files.forEach { file ->
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.16f))
                    .clickable {
                        if (opening) return@clickable
                        haptics.tap()
                        opening = true
                        scope.launch {
                            val ok = openAiFileWithChooser(context, file)
                            opening = false
                            if (!ok) {
                                Toast.makeText(context, failedText, Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Description,
                    contentDescription = stringResource(R.string.ai_fix_ui_file_attached, file.name),
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = file.name,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
            }
        }
    }
}
