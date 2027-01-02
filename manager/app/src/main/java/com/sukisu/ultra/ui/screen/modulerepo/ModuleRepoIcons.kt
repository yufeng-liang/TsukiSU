package com.sukisu.ultra.ui.screen.modulerepo

import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.sukisu.ultra.data.repository.RepoIconUrls
import com.sukisu.ultra.ksuApp
import com.sukisu.ultra.ui.component.svg.SvgInput
import com.sukisu.ultra.ui.component.svg.renderSvg
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.time.Duration
import java.util.concurrent.atomic.AtomicInteger

private const val MAX_REGISTRY_ICON_BYTES = 512L * 1024
private const val REGISTRY_ICON_DECODE_PX = 192

/** 图标内存缓存条数：一屏十来张卡，128 条足够滚几屏，超出按 LRU 淘汰重新拉。 */
private const val ICON_CACHE_SIZE = 128

/** 单张图标的整次请求封顶：图标只是装饰，不能因为一个慢源把行一直挂着转圈。 */
private const val ICON_CALL_TIMEOUT_SECONDS = 15L

/**
 * 解码注册表模块图标：SVG 走内置渲染器，位图先读边界再按 192px 长边采样。
 *
 * SVG 渲染器只在 API 31+ 启用（`SvgRendererKt` 顶层初始化就碰到 `BlendMode.DST_IN`、
 * `SvgText` 等 API 31 类，API < 31 调入会 `NoClassDefFoundError` 崩），低版本直接走
 * 位图分支——SVG 字节交给 BitmapFactory 解不出来时返回 null，界面按无图标处理。
 */
internal fun decodeRegistryIcon(bytes: ByteArray, svg: Boolean): ImageBitmap? {
    if (svg && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val image = renderSvg(
            bytes = bytes,
            maxBytes = MAX_REGISTRY_ICON_BYTES.toInt(),
            maxSide = 8192,
            rasterSide = REGISTRY_ICON_DECODE_PX,
            input = SvgInput.Readme,
        )
        if (image != null) return image.bitmap.asImageBitmap()
    }
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= REGISTRY_ICON_DECODE_PX) sample *= 2
    return BitmapFactory.decodeByteArray(
        bytes,
        0,
        bytes.size,
        BitmapFactory.Options().apply { inSampleSize = sample },
    )?.asImageBitmap()
}

/**
 * 图标请求专用客户端：复用全局客户端的连接池，但**不跟随重定向**（同源 / 白名单校验
 * 只管第一跳，301/302 跳到内网或第三方就绕过去了），并给整次调用加超时上限。
 * 懒初始化是为了不在构造时碰 ksuApp。
 */
private val iconClient: OkHttpClient by lazy {
    ksuApp.okhttpClient.newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        .callTimeout(Duration.ofSeconds(ICON_CALL_TIMEOUT_SECONDS))
        .build()
}

/**
 * 拉取并解码一张图标。地址先过 [RepoIconUrls.isAllowedIconUrl]（https、标准端口、公网主机、
 * 路径无越级）——索引解析层已经筛过一遍，这里再复核一次，防止磁盘快照 / 旧模型里混进坏地址。
 *
 * 失败（不合法地址、非 2xx、超过 512KB、解码不出）一律返回 null，不抛给调用方；
 * 协程取消原样抛出，保证取消安全。
 */
internal suspend fun loadRegistryIcon(url: String): ImageBitmap? {
    if (!RepoIconUrls.isAllowedIconUrl(url)) return null
    return runCatching {
        withContext(Dispatchers.IO) {
            val request = Request.Builder().url(url).build()
            iconClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@withContext null
                // OkHttp 5 的 response.body 非空。
                val body = response.body
                // Content-Length 先判一次，超限的直接不看响应体。
                if (body.contentLength() > MAX_REGISTRY_ICON_BYTES) return@withContext null
                val source = body.source()
                // 最多缓冲 512KB+1：能凑满这么多字节说明响应超限（或正被慢速灌体），放弃。
                // 不超过上限的正常响应读到 EOF 时 request() 返回 false，这是预期路径，照常读取。
                if (source.request(MAX_REGISTRY_ICON_BYTES + 1)) return@withContext null
                val bytes = source.readByteArray()
                if (bytes.size > MAX_REGISTRY_ICON_BYTES) return@withContext null
                // 服务端声明了 image/* 就信它；否则按 URL 扩展名猜 SVG（注册表图标不带扩展名时也能认）。
                val type = body.contentType()
                val svg = if (type?.type == "image") {
                    type.subtype.equals("svg+xml", ignoreCase = true)
                } else {
                    Uri.parse(url).path.orEmpty().endsWith(".svg", ignoreCase = true)
                }
                decodeRegistryIcon(bytes, svg)
            }
        }
    }.onFailure {
        if (it is CancellationException) throw it
    }.getOrNull()
}

/**
 * 图标加载器：内存 LRU 缓存 + 同 URL 并发去重 + 取消安全。
 *
 * - 缓存命中直接返回，不再发请求；
 * - 同一 URL 被多行同时要求时只发一次请求，调用方各自 `await` 同一个 [Deferred]；
 * - 某一行滑出屏幕被取消时只减少等待者计数，最后一个等待者取消才真正取消在途请求；
 * - 失败（null）不进缓存，下次进入列表 / 滚回来还会重试。
 */
internal class RepoIconLoader(
    private val scope: CoroutineScope,
    private val fetchIcon: suspend (String) -> ImageBitmap?,
) {
    private class Request(val url: String) {
        val waiters = AtomicInteger(1)
        lateinit var result: Deferred<ImageBitmap?>
    }

    /** LruCache 自带同步，可直接跨线程读写。 */
    private val cache = LruCache<String, ImageBitmap>(ICON_CACHE_SIZE)
    private val inFlight = HashMap<String, Request>()

    /** 已解码的图标（不触发加载）；没有就返回 null。 */
    fun cached(url: String): ImageBitmap? = cache.get(url)

    suspend fun load(url: String): ImageBitmap? {
        cached(url)?.let { return it }
        var toStart: Request? = null
        val request: Request
        synchronized(inFlight) {
            val existing = inFlight[url]
            if (existing != null) {
                existing.waiters.incrementAndGet()
                request = existing
            } else {
                val created = Request(url)
                created.result = scope.async(start = CoroutineStart.LAZY) {
                    val bitmap = fetchIcon(url)
                    synchronized(inFlight) {
                        if (bitmap != null) cache.put(url, bitmap)
                        // 只摘掉自己：同一 URL 完成后新来的请求已经是另一个 Request。
                        if (inFlight[url] === created) inFlight.remove(url)
                    }
                    bitmap
                }
                inFlight[url] = created
                request = created
                toStart = created
            }
        }
        toStart?.result?.start()
        try {
            return request.result.await()
        } finally {
            val stillWanted = synchronized(inFlight) {
                if (request.waiters.decrementAndGet() > 0) {
                    true
                } else {
                    if (inFlight[url] === request) inFlight.remove(url)
                    false
                }
            }
            if (!stillWanted) request.result.cancel()
        }
    }
}

/** 屏幕级入口：跟随所在 composable 的生命周期，离开页面时取消所有在途图标请求。 */
@Composable
internal fun rememberRepoIconLoader(): RepoIconLoader {
    val scope = rememberCoroutineScope()
    return remember(scope) {
        RepoIconLoader(scope) { url -> loadRegistryIcon(url) }
    }
}

/**
 * 模块列表行的图标位。
 *
 * - [url] 为空（索引没给图标或地址没通过门禁）：整块不渲染，原有列表排版一字不动；
 * - 有地址时先占一个固定尺寸的槽位，解码完成后再把图放进去，标题文字不会因为图「迟到」而横跳；
 * - 图标解码失败也保留空槽（该模块声明了图标，占位不让行高抖动）。
 */
@Composable
internal fun RepoModuleIcon(
    loader: RepoIconLoader,
    url: String?,
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
) {
    if (url.isNullOrBlank()) return
    var bitmap by remember(loader, url) { mutableStateOf(loader.cached(url)) }
    LaunchedEffect(loader, url) {
        if (bitmap == null) bitmap = loader.load(url)
    }
    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        bitmap?.let { image ->
            Image(
                bitmap = image,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(6.dp)),
            )
        }
    }
}