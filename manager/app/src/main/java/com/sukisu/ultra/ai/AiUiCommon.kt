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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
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
    // MCP 客户端抛出的异常文案本来就是「错误码 + 本地化文案」（McpException）或工具自己给的可读文案
    // （McpToolException），没有内部路径或堆栈；原样透给模型和用户，归进 else 只剩「未知错误」，
    // 读图失败（如响应体超限）时完全看不出原因。
    is AiMcpClient.McpException, is AiMcpClient.McpToolException ->
        error.message ?: aiContext.getString(R.string.horizon_unknown_error)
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

/**
 * 缩略图内存缓存：key 直接复用消息里的 base64 字符串（不额外拷贝），值为 ~128px 的小位图。
 * 聊天列表滚出屏幕再滚回来、或在待发区与已发消息之间切换时，不必在主线程重复解码。
 */
private val aiThumbnailCache = LruCache<String, ImageBitmap>(48)

/**
 * 内联 base64 图片解码前的字节上限：与远程图预览口径对齐（20MB；远程图三档分别为
 * controller 32MB / preview 20MB / share 12MB，内联图统一走预览这一档）。
 * 超长 data URI 在 Base64.decode 之前直接拦下，避免解码期一次性落大数组触发 OOM。
 */
internal const val MAX_BASE64_DECODED_BYTES = 20L * 1024 * 1024

/** 按 base64 串长度估算解码后的原文字节数（4 字符 ≈ 3 字节，含 = 填充向下取整）。 */
internal fun estimatedBase64ByteCount(base64: String): Long = base64.length * 3L / 4L

/** 解码前的字节上限校验：估算字节数超上限返回 false，不调用 Base64.decode。 */
internal fun base64WithinDecodeLimit(
    base64: String,
    maxBytes: Long = MAX_BASE64_DECODED_BYTES,
): Boolean = estimatedBase64ByteCount(base64) <= maxBytes

/** 缩略图解码：先读边界再按 128px 目标采样，避免 10MB 图片直接全尺寸进内存。 */
internal fun decodeAiThumbnail(base64: String): ImageBitmap? {
    aiThumbnailCache.get(base64)?.let { return it }
    if (!base64WithinDecodeLimit(base64)) return null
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

/** 输入框上方待发附件区最大高度：附件多或小窗时内部滚动，避免把快捷条/输入框顶出可视区。 */
internal val AiPendingAttachmentsMaxHeight = 200.dp

/** 聊天输入栏单行高度基准：输入框胶囊、加号圆环与发送按钮圆圈共用同一高度，视觉上下对齐。 */
internal val AiComposerFieldHeight = 44.dp

/**
 * 预判 AI 输入框正文在“单行形态”的可用宽度下能否放进一行。
 *
 * 输入框单行和多行两种形态的右侧内边距不同（单行要给全屏图标让位，文字可用宽度更窄）。
 * 如果用 BasicTextField 排版回调里的 lineCount 反推内边距，就会形成测量反馈环：
 * 单行窄宽度 → 文字换行 → 判定多行 → 加宽 → 又能单行放下 → 判定单行 → 再换行……
 * 单词刚好卡在换行边界时，整块输入框会逐帧来回跳（闪烁）。
 * 这里按固定的单行宽度独立测量一次，结果只取决于文本、样式和可用宽度，不再依赖实际排版结果。
 */
@Composable
internal fun rememberAiInputFitsSingleLine(
    text: String,
    style: TextStyle,
    singleLineTextWidthPx: Int,
): Boolean {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(text, style, singleLineTextWidthPx, density) {
        singleLineTextWidthPx <= 0 || measurer.measure(
            text = AnnotatedString(text),
            style = style,
            constraints = Constraints(maxWidth = singleLineTextWidthPx),
        ).lineCount <= 1
    }
}
