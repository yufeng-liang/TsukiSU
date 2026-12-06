package com.sukisu.ultra.ai

import android.content.ClipData
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import android.graphics.BitmapFactory
import android.util.Base64
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Attachment
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.sukisu.ultra.ai.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 滑杆每跨一档只震一次；API 34+ 用专门的 SEGMENT_TICK，旧机回退文本手柄反馈。 */
internal fun View.performSliderTick(fallback: HapticFeedback) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        performHapticFeedback(HapticFeedbackConstants.SEGMENT_TICK)
    } else {
        fallback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }
}

data class AiTestState(
    val testing: Boolean = false,
    val message: String? = null,
    val success: Boolean = true,
)

suspend fun runAiConnectionTest(config: AiConfig): AiTestState = withContext(Dispatchers.IO) {
    if (config.endpoint.isBlank()) {
        return@withContext AiTestState(message = aiContext.getString(R.string.ai_address_required), success = false)
    }
    if (config.model.isBlank()) {
        return@withContext AiTestState(message = aiContext.getString(R.string.ai_model_required), success = false)
    }
    try {
        val reply = AiApiClient.test(config)
        AiTestState(message = reply.ifBlank { "OK" }, success = true)
    } catch (cancelled: kotlinx.coroutines.CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        AiTestState(
            message = error.message ?: error.javaClass.simpleName,
            success = false,
        )
    }
}

internal fun AiThinkingMode.labelRes(): Int = when (this) {
    AiThinkingMode.AUTO -> R.string.ai_thinking_auto
    AiThinkingMode.OFF -> R.string.ai_thinking_off
    AiThinkingMode.LOW -> R.string.ai_thinking_low
    AiThinkingMode.MEDIUM -> R.string.ai_thinking_medium
    AiThinkingMode.HIGH -> R.string.ai_thinking_high
}

/** 对话里权限卡片的短能力名，取值来自能力登记表。 */
internal fun AiCapability.labelRes(): Int = AiCapabilityRegistry.capabilityLabelRes(this)

/** 当前配置下这个能力是否已开启，取值来自能力登记表。 */
internal fun AiConfig.capabilityEnabled(capability: AiCapability): Boolean =
    AiCapabilityRegistry.of(capability).read(this)

internal fun AiProviderFormat.labelRes(): Int = when (this) {
    AiProviderFormat.AUTO -> R.string.ai_format_auto
    AiProviderFormat.OPENAI -> R.string.ai_format_openai
    AiProviderFormat.OLLAMA -> R.string.ai_format_ollama
    AiProviderFormat.ANTHROPIC -> R.string.ai_format_anthropic
}

/** Compose clipboard helper; avoids the ClipboardManager setter/property mismatch. */
@Composable
internal fun rememberAiCopyText(): (String) -> Unit {
    val clipboard = LocalClipboard.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val copied = stringResource(R.string.ai_copied)
    return remember(clipboard, context, copied) {
        { text ->
            if (text.isNotEmpty()) {
                scope.launch {
                    clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("SukiSU AI", text)))
                    Toast.makeText(context, copied, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
}

/** One-line preview for the home card. */
internal fun compactSnippet(text: String, limit: Int = 160): String =
    text.lineSequence()
        .filterNot { it.trimStart().startsWith("```") }
        .joinToString(" ")
        .replace(Regex("\\s+"), " ")
        .trim()
        .take(limit)

private val AI_URL_REGEX = Regex("""https?://[^\s<>"']+""")
private val AI_URL_TRAILING = charArrayOf(
    '.', ',', ';', ':', ')', ']', '}', '。', '，', '、', '！', '？',
)

/** Make http(s) URLs tappable in assistant and tool text. */
internal fun linkifyAiText(text: String, linkColor: Color): AnnotatedString = buildAnnotatedString {
    val matches = AI_URL_REGEX.findAll(text).toList()
    if (matches.isEmpty()) {
        append(text)
        return@buildAnnotatedString
    }
    var index = 0
    for (match in matches) {
        if (match.range.first > index) append(text.substring(index, match.range.first))
        val raw = match.value
        val url = raw.trimEnd(*AI_URL_TRAILING)
        if (url.length <= "https://".length) {
            append(raw)
        } else {
            withStyle(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline)) {
                withLink(LinkAnnotation.Url(url)) { append(url) }
            }
            if (url.length < raw.length) append(raw.substring(url.length))
        }
        index = match.range.last + 1
    }
    if (index < text.length) append(text.substring(index))
}


/**
 * Thumbnails of the screenshots waiting to be sent with the next message.
 *
 * Material and Miuix composers share this row: it only uses foundation widgets,
 * so it renders the same under both themes.
 */
@Composable
fun PendingImagesRow(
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
    AiPendingImagePreviewHost(images = images, initialIndex = previewIndex, onDismiss = { previewIndex = null })
}

/**
 * Chips of arbitrary files waiting to be sent with the next message.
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
                        imageVector = Icons.Rounded.Attachment,
                        contentDescription = file.name,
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

/** 缩略图解码：先读边界再按 128px 目标采样，避免 10MB 图片直接全尺寸进内存。 */
internal fun decodeAiThumbnail(base64: String): ImageBitmap? = runCatching {
    val bytes = Base64.decode(base64, Base64.DEFAULT)
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
    val sample = maxOf(1, minOf(bounds.outWidth, bounds.outHeight) / 128)
    BitmapFactory.decodeByteArray(
        bytes,
        0,
        bytes.size,
        BitmapFactory.Options().apply { inSampleSize = sample },
    )?.asImageBitmap()
}.getOrNull()

/** 全屏预览用：按原图解码，不做 128px 采样（待发图片点开看大图）。 */
internal fun decodeAiFullImage(base64: String): ImageBitmap? = runCatching {
    val bytes = Base64.decode(base64, Base64.DEFAULT)
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
}.getOrNull()

/** miuix 0.9.5 起移除了这个 helper；这里保留项目原来的判断口径。 */
internal fun isRuntimeShaderSupported(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

/** Thumbnails of images already sent in a user message. Read-only: no remove buttons. */
@Composable
fun SentImagesRow(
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
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(10.dp)),
                    contentScale = ContentScale.Crop,
                )
            }
        }
    }
}

/**
 * AI 聊天页输入区的首帧高度估算值。
 *
 * 输入区是叠在消息列表之上的覆盖层，列表底部留白要靠 onSizeChanged 量出来；
 * 首帧还没有回调，留白只能从 8dp 起步、下一帧才回填到真实高度。
 * 可滚动范围一变大，滚动锚点就会再贴一次底，整屏内容往上跳一截。
 * 所以首帧先用这个估算值兜底，实测值到达后立刻替换。
 *
 * 取值口径（单行输入、无附件、无提问卡）：
 * 宿主 Spacer 8 + 上下 padding 16 + 快捷条 32 + 行间距 3 + 输入行 60~64 ≈ 120dp；
 * 导航栏 inset 由调用方另加，因为输入区自己挂了 navigationBarsPadding。
 */
internal val AiComposerEstimatedHeight = 120.dp
