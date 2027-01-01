/*
 * Copyright (C) 2025 SukiSU Ultra
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.sukisu.ultra.ui.screen.modulerepo

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.sukisu.ultra.R
import com.sukisu.ultra.ai.AiImagePagerDialog
import com.sukisu.ultra.ai.AiPreviewImage
import com.sukisu.ultra.ai.local.CoolapkCaptchaVerifyResult
import com.sukisu.ultra.ai.local.CoolapkException
import com.sukisu.ultra.ai.local.CoolapkHttpClient
import com.sukisu.ultra.ai.local.CoolapkJson
import com.sukisu.ultra.ai.local.CoolapkRuntime
import com.sukisu.ultra.ai.local.CoolapkToolFactory
import com.sukisu.ultra.ai.local.tools.CoolapkFormat
import com.sukisu.ultra.ui.component.dialog.rememberConfirmDialog
import com.sukisu.ultra.ui.util.sharedOkHttpBuilder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import org.jsoup.nodes.Comment
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import org.jsoup.parser.Tag
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/**
 * 酷安社区条目（没有仓库的那一类）的「自述」页。
 *
 * 内容按两条路取：
 * 1. 来源链接带 `s=` 分享凭证时，直接抓酷安网页版，截取 `#feed-detail` 里的标题与正文——
 *    这是酷安自己的 HTML 结构，最接近原样式；
 * 2. 没有 `s=` 或网页抓取失败时，退回 App 里已有的酷安 API（`/v6/feed/detail`），
 *    自己拼出同样的结构，再把正文和配图交给同一套样式。
 *
 * 抓到的内容会做白名单清洗（只留文字、换行、图片、http/https 链接），再保存成 HTML 片段；
 * 用 WebView 渲染时禁用 JavaScript、不加载酷安域名之外的资源，链接拦下来确认后交外部打开。
 */

private const val COOLAPK_POST_BASE_URL = "https://www.coolapk.com/"
// 清洗结构升级（补 .feed-article-message 外壳、图片图注与懒加载属性、识别网页版图注、API 图文块/表情/链接卡片、内嵌补充与牛牛表情）时换目录，旧缓存自动失效。
private const val COOLAPK_POST_CACHE_DIR = "coolapk_post_cache_v5"
private const val COOLAPK_POST_CACHE_TTL_MS = 6L * 60L * 60L * 1000L
private const val COOLAPK_POST_CACHE_MAX_ENTRIES = 40
private const val COOLAPK_POST_HTML_MAX_BYTES = 4 * 1024 * 1024
// API 片段正文累计字符上限：超出后停止追加后续图文块（标签保持闭合，不截断标签本身）。
private const val COOLAPK_POST_API_FRAGMENT_MAX_CHARS = 2 * 1024 * 1024
// 单个 text 块原始 message 的字符上限，避免超长段落撑爆片段。
private const val COOLAPK_POST_MESSAGE_MAX_CHARS = 100_000
// 旧帖子没有结构化正文时，picArr 补到正文末尾的图片张数上限。
private const val COOLAPK_POST_EXTRA_IMAGES_MAX = 100
private const val COOLAPK_POST_MOBILE_UA =
    "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) " +
        "Chrome/126.0.0.0 Mobile Safari/537.36"

/**
 * 把帖子里的正文配图交给全屏看图时补的请求头。
 *
 * 对齐网页端 `coolapk-image-worker.js` 的直连策略：酷安图床的 EdgeOne WAF 会把带
 * `Referer` / 浏览器默认图片 `Accept` 的请求判成盗链返回 567（VPN 出口下更容易触发）。
 * 因此这里只保留浏览器 UA，显式把 Accept 设为通配符（星号斜杠星号），并且**不发送 Referer**。
 * 不要加 Cache-Control: no-cache：加了之后 Coil/OkHttp 每次看图都被迫重新联网校验；
 * 错误拦截页（567）由 KernelSUApplication 的网络拦截器标成 no-store，不污染正常缓存。
 */
private val COOLAPK_IMAGE_HEADERS = mapOf(
    "User-Agent" to COOLAPK_POST_MOBILE_UA,
    "Accept" to "*/*",
)

private val COOLAPK_IMAGE_SUFFIX_REGEX = Regex("""\.(?:xs|s|m|b|t)\.jpg$""", RegexOption.IGNORE_CASE)

/** 把酷安图床常见的 `//` 协议相对地址与明文 http 统一成 https，避免请求头匹配和图片加载各走一套。 */
internal fun normalizeCoolapkImageUrl(url: String): String {
    val trimmed = url.trim()
    return when {
        trimmed.startsWith("//") -> "https:$trimmed"
        trimmed.startsWith("http://", ignoreCase = true) -> "https://" + trimmed.substring(7)
        else -> trimmed
    }
}

/**
 * 列表/正文里用的小图地址：对齐 coolapk-desktop 的 CDN 分层做法，
 * 去掉 `image.coolapk.com` 路径末尾已有的 `.xs/.s/.m/.b/.t.jpg` 后拼上 `.m.jpg`（高清缩略图）。
 * 鉴权 query 原样保留，避免带 token 的图片被改成 403。
 */
internal fun coolapkThumbnailImageUrl(url: String): String {
    val normalized = normalizeCoolapkImageUrl(url)
    val parsed = normalized.toHttpUrlOrNull() ?: return url
    if (!parsed.host.equals("image.coolapk.com", ignoreCase = true)) return url
    val stripped = parsed.encodedPath.replace(COOLAPK_IMAGE_SUFFIX_REGEX, "")
    val thumbPath = "$stripped.m.jpg"
    if (thumbPath == parsed.encodedPath) return parsed.toString()
    return parsed.newBuilder().encodedPath(thumbPath).build().toString()
}

/**
 * 全屏看图用的原图地址：只对 `image.coolapk.com` 去掉缩略图后缀，保留 `?token` 等 query 参数。
 * 与 [coolapkThumbnailImageUrl] 配合后，小图和大图拥有两个独立的缓存 key，点开时才会去请求真正原图。
 */
internal fun coolapkOriginalImageUrl(url: String): String {
    val normalized = normalizeCoolapkImageUrl(url)
    val parsed = normalized.toHttpUrlOrNull() ?: return url
    if (!parsed.host.equals("image.coolapk.com", ignoreCase = true)) return url
    val originalPath = parsed.encodedPath.replace(COOLAPK_IMAGE_SUFFIX_REGEX, "")
    if (originalPath == parsed.encodedPath) return parsed.toString()
    return parsed.newBuilder().encodedPath(originalPath).build().toString()
}

/** 酷安图床的图片请求头：只对酷安域名生效，避免把移动端 UA/Referer 带给第三方图床。 */
internal fun coolapkImageHeadersFor(url: String): Map<String, String> {
    val host = normalizeCoolapkImageUrl(url).toHttpUrlOrNull()?.host ?: return emptyMap()
    return if (isCoolapkHost(host)) COOLAPK_IMAGE_HEADERS else emptyMap()
}

private val COOLAPK_POST_FEED_PATH = Regex("""/(?:m/)?feed/(\d+)""", RegexOption.IGNORE_CASE)
private val COOLAPK_GENERIC_IMAGE_ALTS = setOf("图片", "image", "img", "photo", "pic", "picture")
private val COOLAPK_EMOJI_SHORTCODE = Regex("""\[([^\]\r\n]{1,20})\]""")
private val API_BLOCK_TAG = Regex("""<(?:p|div|ul|ol|blockquote|h[1-6]|img)\b""", RegexOption.IGNORE_CASE)

/** 正文里一张可点击放大的配图；[caption] 是酷安作者给图片写的 alt 描述（没有就是空串）。 */
internal data class CoolapkPostImage(
    val url: String,
    val caption: String = "",
)

/** 从清洗后的正文片段里按出现顺序取出所有内容配图，用于点击放大时定位图集顺序和图片描述。 */
internal fun extractCoolapkPostImages(fragment: String): List<CoolapkPostImage> {
    if (fragment.isBlank()) return emptyList()
    return runCatching {
        Jsoup.parseBodyFragment(fragment).select("img.message-image")
            .mapNotNull { img ->
                val url = img.attr("src").trim().takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                val caption = img.attr("alt").trim()
                    .ifEmpty { img.parent()?.selectFirst(".image-caption")?.text()?.trim().orEmpty() }
                    .ifEmpty {
                        img.parent()?.takeIf { it.hasClass("message-image-item") }
                            ?.nextElementSibling()?.takeIf { it.hasClass("image-caption") }
                            ?.text()?.trim().orEmpty()
                    }
                CoolapkPostImage(url = url, caption = caption.take(200))
            }
            .distinctBy { it.url }
    }.getOrDefault(emptyList())
}

/** 解析后是否落在酷安主域或其子域：host 小写后精确等于 coolapk.com，或以 .coolapk.com 结尾。 */
private fun isCoolapkHost(host: String): Boolean {
    val h = host.lowercase(Locale.ROOT)
    return h == "coolapk.com" || h.endsWith(".coolapk.com")
}

/** 从来源地址里提酷安帖子 id；不是酷安帖子地址就返回 null（这类条目不摆「自述」页）。 */
internal fun coolapkFeedIdFromSource(sourceUrl: String): String? {
    val parsed = sourceUrl.trim().toHttpUrlOrNull() ?: return null
    if (!isCoolapkHost(parsed.host)) return null
    val path = parsed.pathSegments.joinToString("/", "/")
    COOLAPK_POST_FEED_PATH.find(path)?.let { return it.groupValues[1] }
    // 只有 /feed/detail 这类详情页才认 query 里的 id，且必须是纯数字。
    if ("/feed/detail" in path.lowercase(Locale.ROOT)) {
        val id = parsed.queryParameter("id")?.takeIf { it.isNotBlank() } ?: return null
        if (id.all { it.isDigit() }) return id
    }
    return null
}

/**
 * 这条模块该不该有「自述」页：只给没有源码仓库、且来源链接解析得出帖子 id 的酷安社区条目。
 * 有仓库的条目「自述」是 README，不能和帖子抢同一个名字。
 */
internal fun RepoModuleArg.coolapkPostSourceUrl(): String? =
    if (isCoolapkCommunityModule() && repoEvidence.repoUrl.isBlank()) {
        source.takeIf { coolapkFeedIdFromSource(it) != null }
    } else {
        null
    }

private fun coolapkShareKey(url: String): String? =
    url.trim().toHttpUrlOrNull()?.queryParameter("s")?.takeIf { it.isNotBlank() }

internal enum class CoolapkPostError {
    NETWORK,
    CAPTCHA,
    REMOVED,
    UNAVAILABLE,
    RISK,
    AUTH,
}

internal class CoolapkPostLoadException(val reason: CoolapkPostError) : Exception(reason.name)

/** 验证码验证未成功的具体原因；验证成功（VERIFIED）不进此枚举，状态里用 null 表示。 */
internal enum class CoolapkPostVerifyFailure { NO_CHALLENGE, NO_UI, DEVICE_UNAVAILABLE, CANCELLED, FAILED }

@Immutable
internal data class CoolapkPostUiState(
    /** 清洗后的 HTML 片段（标题 + 正文 + 配图），null 表示还没有可显示的内容。 */
    val fragment: String? = null,
    /** 当前显示内容的抓取时间（epoch 毫秒）；0 表示还没有。 */
    val savedAt: Long = 0L,
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val error: CoolapkPostError? = null,
    /** 是否正在弹验证码验证窗。 */
    val verifying: Boolean = false,
    /** 验证未成功的原因；null 表示没有失败提示需要展示。 */
    val verifyFailure: CoolapkPostVerifyFailure? = null,
)

@Stable
internal class CoolapkPostHandle(
    val state: CoolapkPostUiState,
    val onRetry: () -> Unit,
    /** 错误卡上的「过验证码」：用共享客户端最近捕获的易盾挑战弹验证窗，成功后自动重新抓取帖子。 */
    val onVerifyCaptcha: () -> Unit,
    /** 验证失败提示已被用户看过/关闭时回调，用于清掉界面上的失败标记。 */
    val onVerifyFailureShown: () -> Unit = {},
)

/** 6 小时磁盘缓存：key 由模块 id 与来源链接共同决定，换了链接不会读到旧帖子的缓存。 */
internal object CoolapkPostCache {
    fun isFresh(savedAt: Long, now: Long = System.currentTimeMillis()): Boolean =
        savedAt > 0L && now - savedAt in 0 until COOLAPK_POST_CACHE_TTL_MS

    fun keyFor(moduleId: String, sourceUrl: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("$moduleId\u0000$sourceUrl".toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { String.format(Locale.ROOT, "%02x", it) }.take(32)
    }

    fun read(context: Context, key: String): Pair<String, Long>? = readFromDir(ensureDir(context), key)

    /** 与 [read] 同逻辑，目录由调用方给出，便于 JVM 单测直接落到临时目录。 */
    internal fun readFromDir(dir: File, key: String): Pair<String, Long>? {
        val file = File(dir, "$key.html")
        if (!file.isFile || file.length() <= 0L) return null
        val raw = runCatching { file.readText(Charsets.UTF_8) }.getOrNull() ?: return null
        val nl = raw.indexOf('\n')
        if (nl > 0) {
            val stamp = raw.substring(0, nl).trim().toLongOrNull()
            if (stamp != null && stamp > 0L) {
                val html = raw.substring(nl + 1)
                if (html.isBlank()) return null
                return html to stamp
            }
        }
        // 兼容旧格式：整篇文本就是 html，时间戳退回文件修改时间。
        if (raw.isBlank()) return null
        val savedAt = file.lastModified()
        if (savedAt <= 0L) return null
        return raw to savedAt
    }

    fun write(context: Context, key: String, html: String, now: Long = System.currentTimeMillis()): Long =
        writeToDir(ensureDir(context), key, html, now)

    /** 与 [write] 同逻辑，目录由调用方给出，便于 JVM 单测直接落到临时目录。 */
    internal fun writeToDir(dir: File, key: String, html: String, now: Long): Long {
        val file = File(dir, "$key.html")
        // 临时文件名带唯一后缀，避免并发/残留旧 tmp 互相覆盖。
        val tmp = File(dir, "$key.${System.nanoTime()}.tmp")
        try {
            // 内容第一行写时间戳（毫秒），第二行起是正文片段；读回时按这个格式拆。
            tmp.writeText("$now\n$html", Charsets.UTF_8)
            if (file.exists()) file.delete()
            if (!tmp.renameTo(file)) {
                // rename 失败（跨文件系统/文件被占用）：复制覆盖目标后再删 tmp。
                tmp.copyTo(file, overwrite = true)
                tmp.delete()
            }
            file.setLastModified(now)
        } catch (_: Throwable) {
            tmp.delete()
        }
        pruneDir(dir, keepKey = key)
        return now
    }

    private fun ensureDir(context: Context): File =
        File(context.applicationContext.filesDir, COOLAPK_POST_CACHE_DIR).apply { mkdirs() }

    private fun pruneDir(dir: File, keepKey: String) {
        val files = dir.listFiles { f ->
            f.isFile && (f.name.endsWith(".html") || f.name.endsWith(".tmp"))
        }?.sortedByDescending { it.lastModified() } ?: return
        files.drop(COOLAPK_POST_CACHE_MAX_ENTRIES).forEach { f ->
            val isKeepHtml = f.name == "$keepKey.html"
            val isKeepTmp = f.name.startsWith("$keepKey.") && f.name.endsWith(".tmp")
            if (!isKeepHtml && !isKeepTmp) f.delete()
        }
    }
}

internal object CoolapkPostLoader {
    private val http: OkHttpClient by lazy {
        sharedOkHttpBuilder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .callTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    // 和 AI 助手内置酷安 MCP 工具共用同一个 HTTP 客户端：
// X-App-Token 缓存、GET 缓存、并发限流、端点风控/验证码冷却、最近一次验证码挑战都会互通，
// 避免自述页和 AI 助手各开一套客户端对同一端点重复请求、互相绕过冷却。
private val coolapkClient: CoolapkHttpClient get() = CoolapkToolFactory.client()

    suspend fun load(context: Context, sourceUrl: String, feedId: String): String {
        // MCP 服务可能还没启动：先把进程级 Context 交给酷安工具层，凭据与设备码才能读到。
        CoolapkRuntime.ensureContext(context)

        // 优先走带 `s=` 分享凭证的网页版：保留酷安自己的正文结构。
        var webFailure: CoolapkPostError? = null
        if (coolapkShareKey(sourceUrl) != null) {
            val webFragment = try {
                extractWebFragment(fetchWebPage(sourceUrl), sourceUrl)
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                // 只有「页面结构缺片段」（extractWebFragment 返回 null）才静默回退 API；
                // 网络/HTTP 失败先记下原因，等 API 也失败时按优先级兜底选用。
                webFailure = webErrorReason(t)
                null
            }
            if (!webFragment.isNullOrBlank()) return webFragment
        }

        // 没有 `s=`、`s=` 失效或网页改版：退回 API，不依赖分享凭证。
        return try {
            val raw = coolapkClient.request("GET", "/v6/feed/detail", mapOf("id" to feedId))
            val feedObj = feedObjectOf(raw) ?: throw CoolapkPostLoadException(CoolapkPostError.REMOVED)
            buildApiFragment(feedObj).takeIf { it.isNotBlank() }
                ?: throw CoolapkPostLoadException(CoolapkPostError.UNAVAILABLE)
        } catch (c: CancellationException) {
            throw c
        } catch (e: CoolapkPostLoadException) {
            throw e
        } catch (e: CoolapkException) {
            throw CoolapkPostLoadException(mergeApiReason(exceptionToReason(e), webFailure))
        } catch (e: IOException) {
            throw CoolapkPostLoadException(mergeApiReason(CoolapkPostError.NETWORK, webFailure))
        } catch (e: Throwable) {
            throw CoolapkPostLoadException(mergeApiReason(CoolapkPostError.UNAVAILABLE, webFailure))
        }
    }

    /** 把底层异常种类映射成帖子页错误；网络/临时抖动归 NETWORK，其余归 UNAVAILABLE。 */
    internal fun exceptionToReason(e: CoolapkException): CoolapkPostError = when (e.kind) {
        CoolapkException.KIND_CAPTCHA -> CoolapkPostError.CAPTCHA
        CoolapkException.KIND_RISK -> CoolapkPostError.RISK
        CoolapkException.KIND_AUTH_EXPIRED -> CoolapkPostError.AUTH
        CoolapkException.KIND_NETWORK, CoolapkException.KIND_TRANSIENT -> CoolapkPostError.NETWORK
        else -> CoolapkPostError.UNAVAILABLE
    }

    /** API 给出的强语义错误优先；其余情况（网络/临时故障/解析失败等）退回网页路线记录的原因。 */
    internal fun mergeApiReason(api: CoolapkPostError, web: CoolapkPostError?): CoolapkPostError {
        val strong = setOf(
            CoolapkPostError.CAPTCHA,
            CoolapkPostError.RISK,
            CoolapkPostError.AUTH,
            CoolapkPostError.REMOVED,
        )
        return if (api in strong) api else web ?: api
    }

    internal fun webErrorReason(t: Throwable): CoolapkPostError = when (t) {
        is CoolapkPostLoadException -> t.reason
        is IOException -> CoolapkPostError.NETWORK
        else -> CoolapkPostError.UNAVAILABLE
    }

    fun errorOf(t: Throwable): CoolapkPostError = when (t) {
        is CoolapkPostLoadException -> t.reason
        is IOException -> CoolapkPostError.NETWORK
        else -> CoolapkPostError.UNAVAILABLE
    }

    /**
     * 页面错误卡上的「过验证码」：复用共享客户端的最近一次验证码挑战，和 MCP 的 coolapk_captcha 走同一套流程。
     * 返回客户端给出的验证结果；协程取消会原样抛出，其它未知失败统一归为 CANCELLED。
     */
    suspend fun verifyCaptcha(context: Context): CoolapkCaptchaVerifyResult {
        CoolapkRuntime.ensureContext(context)
        return try {
            coolapkClient.verifyLatestCaptcha(context.applicationContext)
        } catch (c: CancellationException) {
            throw c
        } catch (_: Throwable) {
            CoolapkCaptchaVerifyResult.CANCELLED
        }
    }

    private fun fetchWebPage(url: String): String {
        val parsed = url.trim().toHttpUrlOrNull()
            ?: throw IOException("invalid url: $url")
        // 发请求前先锚定主机白名单，非酷安域直接抛错，不要等到响应回来再判。
        if (!isCoolapkHost(parsed.host)) throw IOException("unexpected host: ${parsed.host}")
        val request = Request.Builder()
            .url(parsed)
            .header("User-Agent", COOLAPK_POST_MOBILE_UA)
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.5")
            .build()
        http.newCall(request).execute().use { response ->
            val body = response.body
            when (response.code) {
                // 403/429 属于风控/频率限制，归 RISK；其余非 2xx 按普通 IO 错误记。
                403, 429 -> throw CoolapkPostLoadException(CoolapkPostError.RISK)
                !in 200..299 -> throw IOException("HTTP ${response.code}")
            }
            if (!isCoolapkHost(response.request.url.host)) {
                throw IOException("unexpected host: ${response.request.url.host}")
            }
            val declared = body.contentLength()
            if (declared > COOLAPK_POST_HTML_MAX_BYTES) throw IOException("response too large")
            // 流式读入累计计数，超上限立刻中断，避免一次性把超长响应吃进内存。
            val source = body.source()
            val accumulator = ByteArrayOutputStream()
            val buf = ByteArray(8192)
            while (true) {
                val read = source.read(buf)
                if (read == -1) break
                accumulator.write(buf, 0, read)
                if (accumulator.size() > COOLAPK_POST_HTML_MAX_BYTES) {
                    throw IOException("response too large")
                }
            }
            val html = String(accumulator.toByteArray(), Charsets.UTF_8)
            if (html.length > COOLAPK_POST_HTML_MAX_BYTES) throw IOException("response too large")
            return html
        }
    }

    private fun extractWebFragment(html: String, baseUrl: String): String? {
        val doc = Jsoup.parse(html, baseUrl)
        val detail = doc.selectFirst("#feed-detail") ?: return null
        val title = detail.selectFirst(".message-title")?.text()?.trim().orEmpty()
        val coverUrl = extractWebCoverUrl(detail)
        val article = detail.selectFirst(".feed-article-message") ?: return null
        val bodyHtml = sanitizeArticle(article)
        if (title.isEmpty() && bodyHtml.isBlank() && coverUrl == null) return null
        return buildString {
            if (title.isNotEmpty()) {
                append("<h1 class=\"cp-title\">").append(escapeHtml(title)).append("</h1>\n")
            }
            append("<div class=\"feed-article-message\">")
            if (coverUrl != null) {
                append(apiImageBlockHtml(coverUrl, "", isCover = true)).append('\n')
            }
            append(bodyHtml)
            append("</div>")
        }.trim().takeIf { it.isNotEmpty() }
    }

    /** 网页版图文帖的封面放在标题下方、正文之外（常见为 `.message-cover` 容器或图片本身）。 */
    private fun extractWebCoverUrl(detail: Element): String? {
        val coverEl = detail.selectFirst("img.message-cover, .message-cover img")
            ?: detail.selectFirst(".message-cover")?.takeIf { it.tagName().equals("img", true) }
            ?: return null
        val raw = coverEl.absUrl("src").ifBlank { coverEl.attr("src") }
            .ifBlank { coverEl.absUrl("data-src") }.ifBlank { coverEl.attr("data-src") }
            .ifBlank { coverEl.absUrl("data-original") }.ifBlank { coverEl.attr("data-original") }
        return normalizeImageUrl(raw)
    }

    private fun feedObjectOf(raw: String): JsonObject? {
        val detailEl = runCatching { CoolapkFormat.dataOf(raw) }.getOrNull() ?: return null
        return when (detailEl) {
            is JsonArray -> detailEl.firstOrNull() as? JsonObject
            is JsonObject -> CoolapkFormat.obj(detailEl["feed"]) ?: detailEl
            else -> null
        }
    }

    /**
     * API 路线的正文拼装。
     *
     * 酷安详情接口除了纯文本 `message`，还返回结构化的 `message_raw_output`：
     * `text`（富文本段落，含 `[表情]` 短码和 `<a>` 链接）、`image`（位置 + 图片 + `description` 图注）、
     * `shareUrl`（分享卡片）等块。优先按这个顺序还原图文混排；旧帖子没有这个字段时，
     * 才退回把 `message` 当纯文本渲染，并把 `picArr` 里的图片补在正文末尾。
     */
    internal fun buildApiFragment(feedObj: JsonObject): String {
        val models = runCatching { parseMessageModels(feedObj) }.getOrNull()
        // 旧版图文帖会把题图/标题放在 message_raw_output 的 top 块里：
        // {"type":"top","url":"封面图地址","description":"标题"}，与酷安发布端解析规则一致作为兜底。
        val topModel = models?.firstOrNull {
            CoolapkFormat.str(it, "type").equals("top", ignoreCase = true)
        }
        val rawTitle = CoolapkFormat.str(feedObj, "messageTitle")
            .ifEmpty { CoolapkFormat.str(feedObj, "title") }
            .ifEmpty { CoolapkFormat.str(feedObj, "message_title") }
            .ifEmpty { topModel?.let { CoolapkFormat.str(it, "description") }.orEmpty() }
        val title = runCatching { Jsoup.parse(rawTitle).text().trim() }.getOrDefault("").take(200)
        val usedImages = LinkedHashSet<String>()
        val bodyBuilder = StringBuilder()
        var renderedModel = false

        // 图文帖（feedArticle）顶部通常有一张横版封面 message_cover；旧数据只有 pic 时仅对图文帖回退读取。
        val feedType = CoolapkFormat.str(feedObj, "feedType").ifEmpty { CoolapkFormat.str(feedObj, "feed_type") }
        val isArticle = feedType.equals("feedArticle", ignoreCase = true) ||
            CoolapkFormat.str(feedObj, "is_html_article").trim() == "1"
        val rawCover = CoolapkFormat.str(feedObj, "message_cover")
            .ifEmpty { CoolapkFormat.str(feedObj, "messageCover") }
            .ifEmpty { topModel?.let { CoolapkFormat.str(it, "url") }.orEmpty() }
            .ifEmpty { if (isArticle) CoolapkFormat.str(feedObj, "pic") else "" }
        val coverUrl = normalizeImageUrl(rawCover)?.also { usedImages.add(it) }

        if (!models.isNullOrEmpty()) {
            for (model in models) {
                val type = CoolapkFormat.str(model, "type").lowercase(Locale.ROOT)
                val block = when (type) {
                    "text" -> renderApiTextBlock(CoolapkFormat.str(model, "message")
                        .take(COOLAPK_POST_MESSAGE_MAX_CHARS))
                    "image" -> renderApiImageBlock(model, usedImages)
                    "shareurl", "card", "else" -> renderApiLinkCard(model)
                        ?: renderApiTextBlock(CoolapkFormat.str(model, "message")
                            .take(COOLAPK_POST_MESSAGE_MAX_CHARS))
                    // top 已在开头取出作为标题/封面兜底，不再重复塞进正文；bottom / relativeInfo 是页尾占位。
                    "top", "bottom", "relativeinfo" -> null
                    else -> renderApiLinkCard(model) ?: renderApiTextBlock(CoolapkFormat.str(model, "message")
                        .take(COOLAPK_POST_MESSAGE_MAX_CHARS))
                }
                if (!block.isNullOrBlank()) {
                    // 正文累计到上限就停止追加后续块：标签保持闭合，不截断已拼好的标签。
                    if (bodyBuilder.length >= COOLAPK_POST_API_FRAGMENT_MAX_CHARS) break
                    bodyBuilder.append(block).append('\n')
                    renderedModel = true
                }
            }
        }
        if (!renderedModel) {
            renderApiTextBlock(CoolapkFormat.str(feedObj, "message")
                .take(COOLAPK_POST_MESSAGE_MAX_CHARS))?.let {
                if (bodyBuilder.length < COOLAPK_POST_API_FRAGMENT_MAX_CHARS) {
                    bodyBuilder.append(it).append('\n')
                }
            }
        }
        // 结构化正文里已经出现过的图片不再重复；旧帖子没有 message_raw_output 时，这里把 picArr 补到末尾。
        val extraImagesHtml = CoolapkFormat.pics(feedObj)
            .mapNotNull { normalizeImageUrl(it) }
            .distinct()
            .filterNot { it in usedImages }
            .take(COOLAPK_POST_EXTRA_IMAGES_MAX)
            .joinToString("") { apiImageBlockHtml(it, "") }
        if (extraImagesHtml.isNotEmpty()) bodyBuilder.append(extraImagesHtml).append('\n')

        val rawBody = bodyBuilder.toString()
        val bodyHtml = if (rawBody.isBlank()) "" else {
            runCatching { sanitizeArticle(Jsoup.parseBodyFragment(rawBody, COOLAPK_POST_BASE_URL).body()) }
                .getOrDefault("")
        }
        return buildString {
            if (title.isNotEmpty()) {
                append("<h1 class=\"cp-title\">").append(escapeHtml(title)).append("</h1>\n")
            }
            append("<div class=\"feed-article-message\">")
            if (coverUrl != null) {
                append(apiImageBlockHtml(coverUrl, "", isCover = true)).append('\n')
            }
            if (bodyHtml.isNotBlank()) append(bodyHtml).append('\n')
            append("</div>")
        }.trim()
    }

    private fun parseMessageModels(feedObj: JsonObject): List<JsonObject>? {
        val raw = feedObj["message_raw_output"] ?: return null
        val array = when (raw) {
            is JsonArray -> raw
            else -> CoolapkJson.text(raw)?.trim()?.takeIf { it.startsWith("[") }?.let { text ->
                runCatching { CoolapkJson.parse(text) as? JsonArray }.getOrNull()
            }
        } ?: return null
        return array.mapNotNull { it as? JsonObject }.takeIf { it.isNotEmpty() }
    }

    /** 把一段 API 文本块渲染成 HTML：保留 `<a>` 等白名单标签，把换行转 `<br>`，把 `[表情]` 换成官方表情图。 */
    private fun renderApiTextBlock(raw: String): String? {
        val cleaned = raw.replace("<!--break-->", "")
            .replace("\r\n", "\n")
            .replace('\r', '\n')
        if (cleaned.isBlank()) return null
        val input = if (API_BLOCK_TAG.containsMatchIn(cleaned)) cleaned else "<p>$cleaned</p>"
        return runCatching {
            val doc = Jsoup.parseBodyFragment(input, COOLAPK_POST_BASE_URL)
            rewriteApiTextNodes(doc.body())
            doc.body().html()
        }.getOrNull()
    }

    private fun rewriteApiTextNodes(root: Element) {
        val nodes = ArrayList<TextNode>()
        collectTextNodes(root, nodes)
        for (node in nodes) {
            val text = node.wholeText
            if (text.isEmpty()) continue
            if (!text.contains('\n') && !COOLAPK_EMOJI_SHORTCODE.containsMatchIn(text)) continue
            val rendered = runCatching { renderApiInlineText(text) }.getOrNull() ?: continue
            val holder = Jsoup.parseBodyFragment(rendered, COOLAPK_POST_BASE_URL).body()
            for (child in holder.childNodes().toList()) {
                node.before(child.clone())
            }
            node.remove()
        }
    }

    private fun collectTextNodes(node: Node, out: MutableList<TextNode>) {
        for (child in node.childNodes()) {
            when (child) {
                is TextNode -> out.add(child)
                is Comment -> Unit
                else -> collectTextNodes(child, out)
            }
        }
    }

    private fun renderApiInlineText(text: String): String = buildString(text.length + 32) {
        var cursor = 0
        for (match in COOLAPK_EMOJI_SHORTCODE.findAll(text)) {
            appendApiEscapedText(text.substring(cursor, match.range.first))
            val name = match.groupValues[1]
            val source = CoolapkEmoji.sourceFor(name)
            if (source != null) {
                append("<img class=\"feed-emoji\" src=\"")
                append(escapeHtml(source))
                append("\" alt=\"").append(escapeHtml(match.value)).append("\">")
            } else {
                append(escapeHtml(match.value))
            }
            cursor = match.range.last + 1
        }
        appendApiEscapedText(text.substring(cursor))
    }

    private fun StringBuilder.appendApiEscapedText(text: String) {
        for (ch in text) {
            when (ch) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\n' -> append("<br>")
                '\r' -> Unit
                else -> append(ch)
            }
        }
    }

    private fun renderApiImageBlock(model: JsonObject, usedImages: MutableSet<String>): String? {
        val url = normalizeImageUrl(CoolapkFormat.str(model, "url")) ?: return null
        // 与封面或前面已渲染的图片重复时跳过，避免同一张图在正文里出现两次。
        if (!usedImages.add(url)) return null
        val description = CoolapkFormat.str(model, "description")
            .trim()
            .replace(Regex("""\s+"""), " ")
            .take(200)
        return apiImageBlockHtml(url, description)
    }

    private fun apiImageBlockHtml(url: String, description: String, isCover: Boolean = false): String {
        val itemClass = if (isCover) "message-image-item cp-cover-item" else "message-image-item"
        val imageClass = if (isCover) "message-image cp-cover" else "message-image"
        return "<div class=\"$itemClass\"><img class=\"$imageClass\" loading=\"lazy\" decoding=\"async\" src=\"" +
            escapeHtml(url) + "\" alt=\"" + escapeHtml(description) + "\"></div>"
    }

    /** 把 shareUrl / card 这类结构化块渲染成可点击的链接卡片；没有合法 http(s) 地址就返回 null。 */
    private fun renderApiLinkCard(model: JsonObject): String? {
        val url = normalizeWebUrl(CoolapkFormat.str(model, "url")) ?: return null
        val rawTitle = CoolapkFormat.str(model, "title").ifEmpty { CoolapkFormat.str(model, "subTitle") }
        val title = apiInlineText(rawTitle).ifEmpty { url }
        val subTitle = apiInlineText(CoolapkFormat.str(model, "subTitle"))
        return buildString {
            append("<a class=\"cp-link-card\" href=\"").append(escapeHtml(url)).append("\">")
            append("<strong>").append(escapeHtml(title)).append("</strong>")
            if (subTitle.isNotEmpty() && subTitle != title) {
                append("<span>").append(escapeHtml(subTitle)).append("</span>")
            }
            append("<span>").append(escapeHtml(url)).append("</span>")
            append("</a>")
        }
    }

    private fun apiInlineText(raw: String): String =
        runCatching { Jsoup.parse(raw).text().trim() }.getOrDefault("").take(200)

    private fun normalizeWebUrl(raw: String): String? {
        val url = raw.trim()
        if (!url.startsWith("http://", ignoreCase = true) && !url.startsWith("https://", ignoreCase = true)) {
            return null
        }
        return runCatching { url.toHttpUrlOrNull()?.toString() }.getOrNull()
    }

    // ---- 正文清洗：帖子是外部内容，只留白名单里的标签与属性 ----

    private val DROP_TAGS = listOf(
        "script", "style", "iframe", "object", "embed", "form", "input", "button", "select",
        "textarea", "svg", "canvas", "link", "meta", "base", "video", "audio", "source",
        "track", "noscript", "template",
    )
    private val BARE_TAGS = setOf(
        "p", "br", "span", "strong", "b", "em", "i", "u", "s", "strike", "del", "ins", "sub", "sup",
        "blockquote", "ul", "ol", "li", "h1", "h2", "h3", "h4", "h5", "h6", "code", "pre", "hr",
    )
    private val CAPTION_TAGS = setOf("p", "div", "figcaption")

    internal fun sanitizeArticle(source: Element): String {
        val copy = source.clone()
        val comments = ArrayList<Node>()
        collectComments(copy, comments)
        comments.forEach { it.remove() }
        copy.select(DROP_TAGS.joinToString(",")).remove()

        elementLoop@ for (el in copy.getAllElements().toList()) {
            if (el === copy) continue
            when (el.tagName().lowercase(Locale.ROOT)) {
                "img" -> {
                    val rawSrc = el.attr("src").trim()
                    val isEmoji = el.classNames().any { it.contains("emoji", ignoreCase = true) } ||
                        rawSrc.contains("/emoticons/") || rawSrc.startsWith("data:image/")
                    // 远程图片照常只放行酷安图床；补充官方表情/牛牛表情是内嵌 WebP data URI，
                    // 只在地址确实来自 CoolapkEmoji 内置白名单时放行，外部内容自带的 data 图片仍会被拒绝。
                    val safeSrc = safeImageUrl(el)
                        ?: rawSrc.takeIf { isEmoji && CoolapkEmoji.isEmbeddedSource(it) }
                    if (safeSrc == null) {
                        el.remove()
                        continue
                    }
                    val rawAlt = el.attr("alt").trim().replace(Regex("""\s+"""), " ")
                    val alt = rawAlt.take(200)
                    el.clearAttributes()
                    el.attr("src", safeSrc)
                    el.attr("class", if (isEmoji) "feed-emoji" else "message-image")
                    if (rawAlt.isNotEmpty()) el.attr("alt", alt)
                    if (!isEmoji) {
                        // 正文配图延迟加载，长帖里滚到附近再下载，省流量也不卡首屏。
                        el.attr("loading", "lazy")
                        el.attr("decoding", "async")
                        val container = el.parent()?.takeIf { it.hasClass("message-image-item") }
                            ?: Element(Tag.valueOf("div"), "").addClass("message-image-item").also { wrapper ->
                                el.replaceWith(wrapper)
                                wrapper.appendChild(el)
                            }
                        val caption = cleanImageCaption(rawAlt)
                        if (caption.isNotEmpty() && container.children().none { it.hasClass("image-caption") }) {
                            val captionEl = Element(Tag.valueOf("div"), "").addClass("image-caption")
                            captionEl.append(runCatching { renderApiInlineText(caption) }.getOrDefault(escapeHtml(caption)))
                            container.appendChild(captionEl)
                        }
                    }
                }

                "a" -> {
                    val safeHref = safeLinkUrl(el)
                    if (safeHref == null) {
                        el.unwrap()
                        continue
                    }
                    val linkClass = el.classNames().firstOrNull {
                        it == "feed-link-tag" || it == "feed-link-url" || it == "cp-link-card"
                    }
                    el.clearAttributes()
                    el.attr("href", safeHref)
                    el.attr("rel", "noopener noreferrer")
                    if (linkClass != null) el.attr("class", linkClass)
                }

                "p" -> {
                    // 酷安正文里的图注常写成图片容器后面紧跟的灰色居中段落，样式里还带负的 margin-top 让它贴近图片；
                    // 直接按普通段落清洗会丢掉样式，这里把它并进图片容器，和 alt 图注走同一套渲染与图集说明。
                    if (absorbCaptionElement(el)) continue@elementLoop
                    el.clearAttributes()
                }

                "div" -> {
                    if (el.classNames().any { it == "message-image-item" }) {
                        el.clearAttributes()
                        el.attr("class", "message-image-item")
                    } else if (!absorbCaptionElement(el)) {
                        el.unwrap()
                    }
                }

                "figcaption" -> {
                    if (!absorbCaptionElement(el)) el.unwrap()
                }

                in BARE_TAGS -> el.clearAttributes()

                else -> el.unwrap()
            }
        }
        return copy.html().trim()
    }

    /**
     * 识别并收编图片说明：只接受紧挨着正文配图的灰色居中段落（或已带 image-caption 类的元素），
     * 避免把正文里同样用灰色写的日期等文字误当图注。收编后统一放到 .message-image-item 里面，
     * 这样 WebView 样式和全屏图集读取说明都只需要看图片容器内部。
     */
    private fun absorbCaptionElement(el: Element): Boolean {
        if (el.tagName().lowercase(Locale.ROOT) !in CAPTION_TAGS) return false
        if (!el.hasClass("image-caption") && !looksLikeImageCaptionStyle(el)) return false
        val container = captionContainerFor(el) ?: return false
        val text = el.text().trim().replace(Regex("""\s+"""), " ").take(200)
        el.remove()
        if (text.isNotEmpty()) {
            val existing = container.children().firstOrNull { it.hasClass("image-caption") }
            val rendered = runCatching { renderApiInlineText(text) }.getOrDefault(escapeHtml(text))
            if (existing != null) {
                existing.empty()
                existing.append(rendered)
            } else {
                val captionEl = Element(Tag.valueOf("div"), "").addClass("image-caption")
                captionEl.append(rendered)
                container.appendChild(captionEl)
            }
        }
        return true
    }

    private fun captionContainerFor(el: Element): Element? {
        val parent = el.parent()
        if (parent != null && parent.hasClass("message-image-item") &&
            parent.selectFirst("img.message-image") != null
        ) {
            return parent
        }
        val previous = el.previousElementSibling()
        if (previous != null && previous.hasClass("message-image-item") &&
            previous.selectFirst("img.message-image") != null
        ) {
            return previous
        }
        return null
    }

    private fun looksLikeImageCaptionStyle(el: Element): Boolean {
        val compact = el.attr("style").lowercase(Locale.ROOT).replace(Regex("""\s+"""), "")
        if (compact.isEmpty() || !compact.contains("text-align:center")) return false
        // 网页版图注带 margin-top:-12px，把它和居中一起视为强特征；即使以后酷安去掉了负 margin，
        // 只要颜色仍是灰色也能认出来。
        val pulledUp = Regex("""(?:^|;)margin(?:-top)?:-\d""").containsMatchIn(compact)
        if (pulledUp) return true
        val color = Regex("""(?:^|;)color:(#[0-9a-f]{3,8}|rgba?\([^)]*\))""")
            .find(compact)?.groupValues?.get(1) ?: return false
        return isGrayColor(color)
    }

    private fun isGrayColor(raw: String): Boolean {
        val rgb = if (raw.startsWith("#")) {
            val hex = raw.substring(1)
            val full = when (hex.length) {
                3 -> hex.map { "$it$it" }.joinToString("")
                6, 8 -> hex.substring(0, 6)
                else -> return false
            }
            val r = full.substring(0, 2).toIntOrNull(16) ?: return false
            val g = full.substring(2, 4).toIntOrNull(16) ?: return false
            val b = full.substring(4, 6).toIntOrNull(16) ?: return false
            Triple(r, g, b)
        } else {
            val nums = Regex("""\d+""").findAll(raw).mapNotNull { it.value.toIntOrNull() }.take(3).toList()
            if (nums.size < 3) return false
            Triple(nums[0], nums[1], nums[2])
        }
        val spread = maxOf(rgb.first, rgb.second, rgb.third) - minOf(rgb.first, rgb.second, rgb.third)
        val average = (rgb.first + rgb.second + rgb.third) / 3
        // 饱和度低且亮度中等：灰/浅灰都算，酷安的绿色链接和纯黑正文不算。
        return spread <= 24 && average in 90..220
    }

    private fun collectComments(node: Node, out: MutableList<Node>) {
        for (child in node.childNodes()) {
            if (child is Comment) out.add(child) else collectComments(child, out)
        }
    }

    private fun cleanImageCaption(rawAlt: String): String {
        val text = rawAlt.trim().replace(Regex("""\s+"""), " ").take(200)
        if (text.isEmpty()) return ""
        val lower = text.lowercase(Locale.ROOT)
        if (lower.startsWith("http://") || lower.startsWith("https://")) return ""
        if (Regex("""\.(jpe?g|png|gif|webp)$""").containsMatchIn(lower)) return ""
        if (lower in COOLAPK_GENERIC_IMAGE_ALTS) return ""
        return text
    }

    private fun safeImageUrl(el: Element): String? {
        val raw = el.absUrl("src").ifBlank { el.attr("src") }
        return normalizeImageUrl(raw)
    }

    private fun normalizeImageUrl(raw: String): String? {
        var url = raw.trim()
        if (url.isEmpty()) return null
        if (url.startsWith("//")) url = "https:$url"
        if (url.startsWith("http://", ignoreCase = true)) url = "https://" + url.substring("http://".length)
        if (!url.startsWith("https://", ignoreCase = true)) return null
        val parsed = url.toHttpUrlOrNull() ?: return null
        val host = parsed.host.lowercase(Locale.ROOT)
        // 帖子配图都在酷安图床；外部图片不放行，免得 WebView 替别人发请求。
        if (host != "coolapk.com" && !host.endsWith(".coolapk.com")) return null
        return parsed.toString()
    }

    private fun safeLinkUrl(el: Element): String? {
        val raw = el.absUrl("href").ifBlank { el.attr("href") }.trim()
        if (raw.isEmpty()) return null
        return runCatching { raw.toHttpUrlOrNull()?.toString() }.getOrNull()
    }

    private fun escapeHtml(text: String): String = buildString(text.length + 16) {
        for (ch in text) {
            when (ch) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&#39;")
                else -> append(ch)
            }
        }
    }
}

/** 把清洗后的片段套上内置样式（不引用任何线上 CSS），亮/暗色跟随 App 主题。 */
internal fun buildCoolapkPostHtml(fragment: String, darkTheme: Boolean, backgroundArgb: Int): String {
    val background = String.format(Locale.ROOT, "#%06X", 0xFFFFFF and backgroundArgb)
    val text = if (darkTheme) "#E6E6E6" else "#212121"
    val title = if (darkTheme) "#F5F5F5" else "#222222"
    val muted = if (darkTheme) "#9A9A9A" else "#8A8A8A"
    val border = if (darkTheme) "#2E2E2E" else "#E6E6E6"
    val link = if (darkTheme) "#5CC36A" else "#48AE4C"
    val codeBg = if (darkTheme) "#1F1F1F" else "#F5F5F5"
    val quoteBg = if (darkTheme) "#1A1A1A" else "#F7F7F7"
    return """<!DOCTYPE html>
<html lang="zh-CN">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1, maximum-scale=1, user-scalable=no">
<style>
  * { box-sizing: border-box; }
  html, body { margin: 0; padding: 0; background: $background; color: $text; -webkit-text-size-adjust: 100%; }
  body {
    font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, "PingFang SC", "Noto Sans CJK SC", "Microsoft YaHei", sans-serif;
    font-size: 16px; line-height: 1.75; word-break: break-word; overflow-wrap: anywhere;
    -webkit-tap-highlight-color: transparent;
  }
  .cp-wrap { padding: 8px 16px 32px; }
  .cp-title { margin: 4px 0 16px; font-size: 20px; line-height: 1.45; font-weight: 700; color: $title; }
  .feed-article-message p { margin: 10px 0; font-size: 16px; line-height: 1.8; color: $text; word-break: break-all; word-wrap: break-word; }
  .feed-article-message img.feed-emoji { display: inline-block; width: auto; max-width: none; height: 1.35em; margin: 0 1px; vertical-align: -0.25em; border: none; border-radius: 0; background: transparent; }
  .feed-article-message .message-image-item { margin: 14px 0; }
  .feed-article-message .message-image-item.cp-cover-item { margin: 2px 0 16px; }
  .feed-article-message img.message-image { display: block; width: 100%; height: auto; border: 1px solid $border; border-radius: 6px; background: $codeBg; -webkit-touch-callout: none; transition: opacity .15s ease; }
  .feed-article-message img.message-image.cp-cover { aspect-ratio: 1264 / 568; object-fit: cover; border: none; border-radius: 8px; background: $codeBg; }
  .feed-article-message img.message-image:active { opacity: .82; }
  .feed-article-message .image-caption { margin: 6px 2px 0; font-size: 13px; line-height: 1.5; color: $muted; text-align: center; word-break: break-word; }
  .feed-article-message a { color: $link; text-decoration: none; word-break: break-all; }
  .feed-article-message a.feed-link-tag { color: $link; }
  .feed-article-message a.cp-link-card { display: block; margin: 12px 0; padding: 10px 12px; border: 1px solid $border; border-radius: 8px; background: $quoteBg; color: $text; text-decoration: none; }
  .feed-article-message a.cp-link-card strong { display: block; margin-bottom: 4px; color: $title; font-size: 15px; line-height: 1.45; }
  .feed-article-message a.cp-link-card span { display: block; color: $muted; font-size: 13px; line-height: 1.5; word-break: break-all; }
  .feed-article-message blockquote { margin: 12px 0; padding: 8px 12px; border-left: 3px solid $border; border-radius: 4px; background: $quoteBg; color: $muted; }
  .feed-article-message ul, .feed-article-message ol { margin: 10px 0; padding-left: 22px; }
  .feed-article-message li { margin: 4px 0; }
  .feed-article-message h1, .feed-article-message h2, .feed-article-message h3, .feed-article-message h4 { margin: 16px 0 8px; line-height: 1.4; color: $title; }
  .feed-article-message hr { margin: 16px 0; border: none; border-top: 1px solid $border; }
  .feed-article-message code { padding: 1px 4px; border-radius: 4px; background: $codeBg; font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace; font-size: 0.92em; }
  .feed-article-message pre { margin: 12px 0; padding: 10px 12px; border-radius: 6px; background: $codeBg; white-space: pre-wrap; word-break: break-all; }
  .feed-article-message pre code { padding: 0; background: transparent; }
</style>
</head>
<body><div class="cp-wrap">$fragment</div></body>
</html>"""
}

@Composable
internal fun coolapkPostErrorText(error: CoolapkPostError?): String = when (error) {
    CoolapkPostError.NETWORK -> stringResource(R.string.module_coolapk_post_error_network)
    CoolapkPostError.CAPTCHA -> stringResource(R.string.module_coolapk_post_error_captcha)
    CoolapkPostError.REMOVED -> stringResource(R.string.module_coolapk_post_error_removed)
    CoolapkPostError.RISK -> stringResource(R.string.module_coolapk_post_error_risk)
    CoolapkPostError.AUTH -> stringResource(R.string.module_coolapk_post_error_auth)
    else -> stringResource(R.string.module_coolapk_post_error_generic)
}

/**
 * 抓取状态机：先读 6 小时磁盘缓存立刻出内容；缓存没有或过期才请求网络（过期时后台静默刷新，
 * 失败保留旧内容并在页面顶部标出缓存时间）。重试强制跳过缓存重新抓。
 */
@Composable
internal fun rememberCoolapkPostHandle(moduleId: String, sourceUrl: String): CoolapkPostHandle {
    val context = LocalContext.current.applicationContext
    val feedId = remember(sourceUrl) { coolapkFeedIdFromSource(sourceUrl) }
    val cacheKey = remember(moduleId, sourceUrl) { CoolapkPostCache.keyFor(moduleId, sourceUrl) }
    var state by remember(moduleId, sourceUrl) { mutableStateOf(CoolapkPostUiState(loading = true)) }
    var retryToken by remember(moduleId, sourceUrl) { mutableIntStateOf(0) }
    var verifyToken by remember(moduleId, sourceUrl) { mutableIntStateOf(0) }

    LaunchedEffect(moduleId, sourceUrl, verifyToken) {
        if (verifyToken == 0) return@LaunchedEffect
        state = state.copy(verifying = true, verifyFailure = null)
        try {
            val result = withContext(Dispatchers.IO) {
                CoolapkPostLoader.verifyCaptcha(context)
            }
            val failure = mapVerifyFailure(result)
            if (failure == null) {
                state = state.copy(verifying = false, verifyFailure = null)
                retryToken++
            } else {
                state = state.copy(verifying = false, verifyFailure = failure)
            }
        } finally {
            // 协程被取消（重复点击/key 变化）时也复位 verifying；不动已经写入的 verifyFailure。
            if (state.verifying) state = state.copy(verifying = false)
        }
    }

    LaunchedEffect(moduleId, sourceUrl, retryToken) {
        val fid = feedId
        if (fid == null) {
            state = CoolapkPostUiState(loading = false, error = CoolapkPostError.UNAVAILABLE)
            return@LaunchedEffect
        }
        if (retryToken == 0) {
            val cached = withContext(Dispatchers.IO) { CoolapkPostCache.read(context, cacheKey) }
            if (cached != null) {
                state = CoolapkPostUiState(fragment = cached.first, savedAt = cached.second, loading = false)
                if (CoolapkPostCache.isFresh(cached.second)) return@LaunchedEffect
            }
        }
        state = state.copy(loading = state.fragment == null, refreshing = true, error = null, verifyFailure = null)
        val result = withContext(Dispatchers.IO) {
            try {
                Result.success(CoolapkPostLoader.load(context, sourceUrl, fid))
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                Result.failure(t)
            }
        }
        result.fold(
            onSuccess = { fragment ->
                val now = System.currentTimeMillis()
                withContext(Dispatchers.IO) { CoolapkPostCache.write(context, cacheKey, fragment, now) }
                state = state.copy(
                    fragment = fragment,
                    savedAt = now,
                    loading = false,
                    refreshing = false,
                    error = null,
                )
            },
            onFailure = { t ->
                state = state.copy(
                    loading = false,
                    refreshing = false,
                    error = CoolapkPostLoader.errorOf(t),
                )
            },
        )
    }

    return CoolapkPostHandle(
        state = state,
        onRetry = { retryToken++ },
        onVerifyCaptcha = { if (!state.verifying) verifyToken++ },
        onVerifyFailureShown = { state = state.copy(verifyFailure = null) },
    )
}

/** 把客户端验证结果映射成帖子页的失败标记；VERIFIED 映射为 null（成功）。 */
internal fun mapVerifyFailure(result: CoolapkCaptchaVerifyResult): CoolapkPostVerifyFailure? = when (result) {
    CoolapkCaptchaVerifyResult.VERIFIED -> null
    CoolapkCaptchaVerifyResult.NO_CHALLENGE -> CoolapkPostVerifyFailure.NO_CHALLENGE
    CoolapkCaptchaVerifyResult.NO_UI -> CoolapkPostVerifyFailure.NO_UI
    CoolapkCaptchaVerifyResult.DEVICE_UNAVAILABLE -> CoolapkPostVerifyFailure.DEVICE_UNAVAILABLE
    CoolapkCaptchaVerifyResult.CANCELLED -> CoolapkPostVerifyFailure.CANCELLED
}

internal data class CoolapkPostGallery(
    val images: List<CoolapkPostImage>,
    val initialIndex: Int,
)

/** 图集图片 URL 比对用的规范化键：忽略 scheme（http/https 等价）、query 与 fragment，host 小写，只留 host+path。 */
private fun normalizeImageMatchKey(raw: String): String? {
    var url = raw.trim()
    if (url.isEmpty()) return null
    if (url.startsWith("//")) url = "https:$url"
    val parsed = url.toHttpUrlOrNull() ?: return null
    return parsed.host.lowercase(Locale.ROOT) + parsed.encodedPath
}

internal fun findCoolapkImageIndex(images: List<CoolapkPostImage>, tappedUrl: String): Int {
    val tappedKey = normalizeImageMatchKey(tappedUrl)
    if (tappedKey == null) {
        // 解析失败回退原字符串精确比较。
        val rawTapped = tappedUrl.trim()
        return images.indexOfFirst { it.url.trim() == rawTapped }
    }
    return images.indexOfFirst { normalizeImageMatchKey(it.url) == tappedKey }
}

/**
 * 正文 WebView，只多做了「短按配图」识别：按下到抬起位移不超过系统触摸阈值时，
 * 用 hitTestResult 判断手指落点是不是图片；是不是正文配图由外层按 URL 白名单再确认。
 * 不开启 JavaScript 也能工作，滚动、长按、链接点击仍交给 WebView 自己处理。
 */
private class CoolapkArticleWebView(context: Context) : WebView(context) {
    var onImageTap: ((String) -> Unit)? = null

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var downAt = 0L
    private var trackingTap = false

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                downAt = SystemClock.uptimeMillis()
                trackingTap = true
            }
            MotionEvent.ACTION_MOVE -> {
                if (trackingTap && (abs(event.x - downX) > touchSlop || abs(event.y - downY) > touchSlop)) {
                    trackingTap = false
                }
            }
            MotionEvent.ACTION_CANCEL -> trackingTap = false
        }
        val tappedImage = if (event.actionMasked == MotionEvent.ACTION_UP && trackingTap) {
            trackingTap = false
            val shortEnough = SystemClock.uptimeMillis() - downAt <= 350L
            val withinSlop = abs(event.x - downX) <= touchSlop && abs(event.y - downY) <= touchSlop
            if (shortEnough && withinSlop) {
                val result: WebView.HitTestResult? = hitTestResult
                val type = result?.type ?: 0
                if (type == WebView.HitTestResult.IMAGE_TYPE || type == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE) {
                    result?.extra?.takeIf { it.isNotBlank() }
                } else {
                    null
                }
            } else {
                null
            }
        } else {
            null
        }
        val handled = super.onTouchEvent(event)
        if (tappedImage != null) onImageTap?.invoke(tappedImage)
        return handled
    }
}

/**
 * 帖子正文 WebView：禁用 JavaScript、禁止文件/content 访问、只放行酷安域名的子资源；
 * 帖子里的链接不在这里导航，交给 [onExternalLink] 走确认框后外部打开。
 * 点正文配图会打开项目里已有的全屏看图浮层：支持左右切换同一帖子的全部配图、双指/双击缩放、
 * 页码指示、图片描述（alt）和保存到相册；表情图不在图集里，点了不会触发。
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun CoolapkPostWebView(
    fragment: String,
    darkTheme: Boolean,
    backgroundArgb: Int,
    onExternalLink: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current.applicationContext
    val baseHtml = remember(fragment, darkTheme, backgroundArgb) {
        buildCoolapkPostHtml(fragment, darkTheme, backgroundArgb)
    }
    // 本地化表情需要读 assets 并做 Base64 编码，放到 IO 线程生成，避免首帧在主线程读文件。
    val html by produceState<String?>(initialValue = null, baseHtml, context) {
        value = withContext(Dispatchers.IO) {
            CoolapkEmoji.localizeBundledEmojiHtml(context, baseHtml)
        }
    }
    val images = remember(fragment) { extractCoolapkPostImages(fragment) }
    var preview by remember { mutableStateOf<CoolapkPostGallery?>(null) }
    val currentOnExternalLink by rememberUpdatedState(onExternalLink)
    // WebView 渲染进程被系统回收或崩溃时，不接管（onRenderProcessGone 返回 false）会让整个 App 一起闪退。
    // 这里只把状态置为「已退出」换占位提示，旧实例随重组走 onRelease 销毁；点提示重建一个新实例。
    var rendererGone by remember { mutableStateOf(false) }
    var webViewGeneration by remember { mutableIntStateOf(0) }

    if (rendererGone) {
        Box(
            modifier = modifier
                .clickable {
                    rendererGone = false
                    webViewGeneration++
                }
                .padding(horizontal = 24.dp, vertical = 32.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = stringResource(R.string.module_coolapk_post_renderer_gone),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    } else key(webViewGeneration) {
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            CoolapkArticleWebView(ctx).apply {
                setBackgroundColor(backgroundArgb)
                settings.javaScriptEnabled = false
                settings.domStorageEnabled = false
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                settings.loadsImagesAutomatically = true
                settings.blockNetworkImage = false
                settings.cacheMode = WebSettings.LOAD_DEFAULT
                settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                settings.userAgentString = COOLAPK_POST_MOBILE_UA
                settings.builtInZoomControls = false
                settings.displayZoomControls = false
                settings.setSupportZoom(false)
                settings.mediaPlaybackRequiresUserGesture = true
                overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
                isVerticalScrollBarEnabled = false
                isHorizontalScrollBarEnabled = false
                setOnLongClickListener { true }
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                        val uri = request?.url ?: return true
                        val scheme = uri.scheme?.lowercase(Locale.ROOT)
                        if (scheme == "http" || scheme == "https") currentOnExternalLink(uri.toString())
                        return true
                    }

                    @Deprecated("Deprecated in Java")
                    override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean {
                        if (url != null) {
                            val scheme = runCatching { Uri.parse(url).scheme }.getOrNull()?.lowercase(Locale.ROOT)
                            if (scheme == "http" || scheme == "https") currentOnExternalLink(url)
                        }
                        return true
                    }

                    override fun shouldInterceptRequest(
                        view: WebView?,
                        request: WebResourceRequest?,
                    ): WebResourceResponse? {
                        val uri = request?.url ?: return blockedResponse()
                        val scheme = uri.scheme?.lowercase(Locale.ROOT)
                        if (scheme != "https" && scheme != "http") return blockedResponse()
                        val host = uri.host?.lowercase(Locale.ROOT).orEmpty()
                        if (host == "coolapk.com" || host.endsWith(".coolapk.com")) return null
                        return blockedResponse()
                    }

                    override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
                        // 返回 true 表示应用已接管善后，系统不会把宿主进程一起杀掉。
                        rendererGone = true
                        return true
                    }
                }
            }
        },
        update = { webView ->
            webView.setBackgroundColor(backgroundArgb)
            val galleryImages = images
            webView.onImageTap = { tappedUrl ->
                val index = findCoolapkImageIndex(galleryImages, tappedUrl)
                if (index >= 0) preview = CoolapkPostGallery(galleryImages, index)
            }
            val currentHtml = html
            if (currentHtml != null && webView.tag != currentHtml) {
                webView.tag = currentHtml
                webView.loadDataWithBaseURL(COOLAPK_POST_BASE_URL, currentHtml, "text/html", "utf-8", null)
            }
        },
        onRelease = { webView ->
            try {
                webView.onImageTap = null
                webView.stopLoading()
                webView.loadUrl("about:blank")
                webView.destroy()
            } catch (_: Throwable) {
                // WebView 已被系统回收时 destroy 可能抛异常，忽略即可。
            }
        },
    )
    }

    val gallery = preview
    if (gallery != null) {
        AiImagePagerDialog(
            images = gallery.images.map { image ->
                val originalUrl = coolapkOriginalImageUrl(image.url)
                AiPreviewImage.RemoteUrl(originalUrl, coolapkImageHeadersFor(originalUrl))
            },
            initialPage = gallery.initialIndex,
            closeLabel = stringResource(R.string.ai_image_close),
            onDismiss = { preview = null },
            showPageIndicator = true,
            captions = gallery.images.map { it.caption },
        )
    }
}

private fun blockedResponse(): WebResourceResponse =
    WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))

/**
 * 链接点击统一走这里：先弹确认框（标题 + 完整地址），确认后交系统浏览器打开；取消什么都不做。
 * 确认框组件跟当前 UiMode（Material / Miuix）自动匹配。
 */
@Composable
internal fun rememberCoolapkExternalLinkOpener(onOpenUrl: (String) -> Unit): (String) -> Unit {
    val context = LocalContext.current
    var pendingUrl by remember { mutableStateOf<String?>(null) }
    // 自增序号：连续点同一个 URL 也能重新触发确认框（pendingUrl 不变时 LaunchedEffect 不会重跑）。
    var openSeq by remember { mutableIntStateOf(0) }
    val dialog = rememberConfirmDialog(
        onConfirm = {
            val url = pendingUrl
            pendingUrl = null
            if (url != null) onOpenUrl(url)
        },
        onDismiss = { pendingUrl = null },
    )
    LaunchedEffect(openSeq) {
        val url = pendingUrl ?: return@LaunchedEffect
        dialog.showConfirm(
            title = context.getString(R.string.module_coolapk_post_link_title),
            content = context.getString(R.string.module_coolapk_post_link_message, url),
            confirm = context.getString(R.string.open),
            dismiss = context.getString(R.string.cancel),
        )
    }
    return { url: String ->
        pendingUrl = url
        openSeq++
    }
}