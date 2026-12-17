package com.sukisu.ultra.ai

import android.content.ClipData
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import android.graphics.BitmapFactory
import android.util.Base64
import android.util.LruCache
import android.widget.Toast
import java.io.IOException
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.sukisu.ultra.R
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

/**
 * 把请求层异常翻译成用户可读的分类文案；原始异常信息只进日志，不上屏。
 * 分类：网络超时 / 网络不可达 / 密钥无效或未配置 / 限流 / 按状态码细分的请求或服务端错误 / 未知。
 */
internal fun mapAiErrorMessage(error: Throwable): String = when (error) {
    is AiApiException -> when (error.statusCode) {
        401, 403 -> aiContext.getString(R.string.ai_error_unauthorized)
        429 -> aiContext.getString(R.string.ai_error_rate_limited)
        400 -> aiContext.getString(R.string.ai_fix_rt_error_bad_request)
        404 -> aiContext.getString(R.string.ai_fix_rt_error_not_found)
        413 -> aiContext.getString(R.string.ai_fix_rt_error_payload_too_large)
        422 -> aiContext.getString(R.string.ai_fix_rt_error_unprocessable)
        in 500..599 -> aiContext.getString(R.string.ai_fix_rt_error_server)
        else -> aiContext.getString(R.string.horizon_unknown_error)
    }
    is SocketTimeoutException, is InterruptedIOException -> aiContext.getString(R.string.network_timeout)
    is UnknownHostException, is ConnectException, is SSLException -> aiContext.getString(R.string.network_offline)
    is IOException -> aiContext.getString(R.string.network_server_error)
    else -> aiContext.getString(R.string.horizon_unknown_error)
}

suspend fun runAiConnectionTest(config: AiConfig): AiTestState = withContext(Dispatchers.IO) {
    if (config.endpoint.isBlank()) {
        return@withContext AiTestState(message = aiContext.getString(R.string.ai_address_required), success = false)
    }
    if (config.model.isBlank()) {
        return@withContext AiTestState(message = aiContext.getString(R.string.ai_model_required), success = false)
    }
    try {
        val reply = AiApiClient.test(config)
        AiTestState(message = reply.ifBlank { aiContext.getString(R.string.ai_test_connection_ok) }, success = true)
    } catch (cancelled: kotlinx.coroutines.CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        AiTestState(
            message = mapAiErrorMessage(error),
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

/**
 * 把助手正文与工具文本里的 http(s) 链接变成可点链接。
 *
 * 匹配到的 URL 尾部标点（句读、括号等）不算链接地址，会从链接里剥离、保留在正文末尾；
 * 剥不掉的残缺地址原样保留，不强行包成链接。
 */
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
 * 缩略图内存缓存：key 直接复用消息里的 base64 字符串（不额外拷贝），值为 ~128px 的小位图。
 * 聊天列表滚出屏幕再滚回来、或在待发区与已发消息之间切换时，不必在主线程重复解码。
 */
private val aiThumbnailCache = LruCache<String, ImageBitmap>(48)

/** 缩略图解码：先读边界再按 128px 目标采样，避免 10MB 图片直接全尺寸进内存。 */
internal fun decodeAiThumbnail(base64: String): ImageBitmap? {
    aiThumbnailCache.get(base64)?.let { return it }
    val bitmap = runCatching {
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
    }.getOrNull() ?: return null
    aiThumbnailCache.put(base64, bitmap)
    return bitmap
}

/** 全屏预览用：按原图解码，不做 128px 采样（待发图片点开看大图）。 */
internal fun decodeAiFullImage(base64: String): ImageBitmap? = runCatching {
    val bytes = Base64.decode(base64, Base64.DEFAULT)
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
}.getOrNull()

/** miuix 0.9.5 起移除了这个 helper；这里保留项目原来的判断口径。 */
internal fun isRuntimeShaderSupported(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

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
