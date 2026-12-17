package com.sukisu.ultra.ai
import com.sukisu.ultra.R

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 聊天里的图片（AI 生图、MCP 工具图）共用这一层缩略图：竖排、点一下进全屏看图，
 * 全屏浮层复用 [AiFullscreenPagerDialog]（与主题预览、主题商店同一个看图组件），同一条消息里的多张图可左右滑动。
 */
@Composable
internal fun AiImageStrip(paths: List<String>, onPreview: (Int) -> Unit) {
    // 预留最小高度：Coil 解码完成前图片没有内在尺寸、高度为 0，解码完再撑开会把
    // 整条消息顶下去（流式滚动时尤其明显）。先占 160dp，真实高度落在 160~240dp 之间，跳动幅度被压小。
    val haptics = rememberAiHaptics()
    paths.forEachIndexed { index, path ->
        AsyncImage(
            model = File(path),
            contentDescription = stringResource(R.string.ai_image_preview),
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 160.dp, max = 240.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable {
                    haptics.tap()
                    onPreview(index)
                },
        )
    }
}

/** 全屏看图浮层的宿主：initialIndex 为 null 时什么都不显示，非 null 时打开对应那一页。 */
@Composable
internal fun AiImagePreviewHost(paths: List<String>, initialIndex: Int?, onDismiss: () -> Unit) {
    if (initialIndex == null || paths.isEmpty()) return
    val context = LocalContext.current
    val haptics = rememberAiHaptics()
    val saveLabel = stringResource(R.string.ai_image_save_to_gallery)
    val savedText = stringResource(R.string.ai_image_saved)
    val failedText = stringResource(R.string.ai_image_save_failed)
    AiFullscreenPagerDialog(
        show = true,
        pageCount = paths.size,
        initialPage = initialIndex,
        closeLabel = stringResource(R.string.ai_image_close),
        onDismiss = onDismiss,
    ) { modifier, page ->
        Box(modifier = modifier) {
            AsyncImage(
                model = File(paths[page.coerceIn(0, paths.lastIndex)]),
                contentDescription = stringResource(R.string.ai_image_preview),
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().padding(8.dp),
            )
            // 保存按钮自绘胶囊：这是覆盖在图片上的浮层控件，不该套任何一套主题的按钮样式。
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 56.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.18f))
                    .clickable {
                        haptics.tap()
                        val ok = saveImageToGallery(context, paths[page.coerceIn(0, paths.lastIndex)])
                        Toast.makeText(
                            context,
                            if (ok) savedText else failedText,
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                    .padding(horizontal = 24.dp, vertical = 12.dp),
            ) {
                Text(text = saveLabel, color = Color.White)
            }
        }
    }
}

/**
 * 待发送图片的全屏预览宿主：base64 直接解码显示，复用同一个 [AiFullscreenPagerDialog]，
 * 同一条待发消息里的多张图可左右滑动，与已发送图片的看图体验一致。
 */
@Composable
internal fun AiPendingImagePreviewHost(
    images: List<AiImage>,
    initialIndex: Int?,
    onDismiss: () -> Unit,
) {
    if (initialIndex == null || images.isEmpty()) return
    AiFullscreenPagerDialog(
        show = true,
        pageCount = images.size,
        initialPage = initialIndex,
        closeLabel = stringResource(R.string.ai_image_close),
        onDismiss = onDismiss,
    ) { modifier, page ->
        val image = images[page.coerceIn(0, images.lastIndex)]
        // 原图可能有好几 MB，base64 解码放到 IO 线程，避免点开大图时主线程卡一下。
        val bitmap by produceState<ImageBitmap?>(initialValue = null, key1 = image.base64) {
            value = withContext(Dispatchers.IO) { decodeAiFullImage(image.base64) }
        }
        val shown = bitmap
        Box(modifier = modifier) {
            if (shown != null) {
                Image(
                    bitmap = shown,
                    contentDescription = stringResource(R.string.ai_image_preview),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().padding(8.dp),
                )
            }
        }
    }
}

/**
 * 把图片存进系统相册。Android 10 起走 MediaStore 的 Pictures/TsukiSU，不需要存储权限；
 * 更老的系统直接写公共 Pictures 目录，没有权限时返回 false 由调用方提示失败。
 */
internal fun saveImageToGallery(context: Context, path: String): Boolean = runCatching {
    val file = File(path)
    if (!file.isFile) return false
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, file.name)
            put(MediaStore.Images.Media.MIME_TYPE, mimeOf(file.name))
            put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/TsukiSU")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
        resolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out) } } ?: return false
        values.clear()
        values.put(MediaStore.Images.Media.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
        true
    } else {
        @Suppress("DEPRECATION")
        val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "TsukiSU")
        if (!dir.isDirectory && !dir.mkdirs()) return false
        file.copyTo(File(dir, file.name), overwrite = true)
        true
    }
}.getOrDefault(false)

/** 按扩展名猜 MIME；工具图目前只会有 png/jpeg/webp/gif 这几种。 */
private fun mimeOf(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
    "jpg", "jpeg" -> "image/jpeg"
    "webp" -> "image/webp"
    "gif" -> "image/gif"
    else -> "image/png"
}
