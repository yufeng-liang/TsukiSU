package com.sukisu.ultra.ai.local

import android.content.Context
import com.sukisu.ultra.ui.screen.modulerepo.coolapkImageHeadersFor
import com.sukisu.ultra.ui.util.sharedOkHttpBuilder
import com.sukisu.ultra.ai.local.crypto.CoolapkAuth
import com.sukisu.ultra.ai.local.crypto.LibauthBlob
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.FormBody
import okhttp3.Headers
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.URLEncoder
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.max
import kotlin.math.min

/**
 * 显式验证（手动「过验证码」入口）的结果分类，供上层区分「还没挑战 / 没有界面 / 设备码不可用 /
 * 用户取消」与真正通过，不再只有一个 Boolean。
 */
internal enum class CoolapkCaptchaVerifyResult {
    VERIFIED,
    NO_CHALLENGE,
    NO_UI,
    DEVICE_UNAVAILABLE,
    CANCELLED,
}

/**
 * 酷安 API 的 OkHttp 客户端。
 *
 * 负责四件事：组装与酷安 App 一致的请求头（含 X-App-Token 与 Cookie）、限流与重试、
 * GET 响应短缓存、以及把各种失败映射成 CoolapkException。
 * 所有方法都可直接在协程里调用，内部只在真正发请求时切到 IO 调度器。
 */
internal class CoolapkHttpClient {

    companion object {
        const val BASE_URL = "https://api.coolapk.com"

        private const val CONNECT_TIMEOUT_SECONDS = 10L
        private const val READ_TIMEOUT_SECONDS = 30L
        private const val CALL_TIMEOUT_SECONDS = 60L
        private const val IMAGE_CALL_TIMEOUT_SECONDS = 45L

        /** GET 并发上限：酷安对高频读会直接上验证码 */
        private const val GET_CONCURRENCY = 4

        /** 图片下载的独立并发上限：图片体积大、耗时久，不占接口请求的许可 */
        private const val IMAGE_CONCURRENCY = 2

        /** 全局最小请求间隔（毫秒） */
        private const val MIN_INTERVAL_MILLIS = 300L

        /** 同一请求的最大重试次数 */
        private const val MAX_RETRIES = 3

        /** 指数退避基数：400ms 乘 2 的 n 次方 */
        private const val BACKOFF_BASE_MILLIS = 400.0

        /** 指数退避自身的上限 */
        private const val MAX_BACKOFF_MILLIS = 8000.0

        /** 服务端 Retry-After 的独立上限（秒）：它明确要求等多久，不该被 8 秒的指数上限夹住 */
        private const val SERVER_RETRY_AFTER_MAX_SECONDS = 120f

        /** 401/403 命中风控关键字时的端点冷却默认时长（秒） */
        private const val RISK_COOLDOWN_SECONDS = 120f

        /** X-App-Token 缓存 TTL（毫秒） */
        private const val TOKEN_TTL_MILLIS = 60_000L

        /** GET 缓存：60 秒、最多 64 条，仅内存 */
        private const val CACHE_TTL_MILLIS = 60_000L
        private const val CACHE_MAX_ENTRIES = 64

        /** 验证码命中后的端点冷却时长（秒） */
        private const val CAPTCHA_COOLDOWN_SECONDS = 300f

        /**
         * 凭证多久之内算「刚验过」。
         *
         * 比冷却时长宽一倍多：冷却最多 300 秒，凭证只要写于 10 分钟内就必然属于这次验证；
         * 放太宽会把昨天验过的旧凭证当成新凭证，放太紧又可能刚好错过。
         */
        private const val CAPTCHA_FRESH_WINDOW_MILLIS = 10L * 60L * 1000L

        /**
         * 401/403 响应体里只有这些强特征才算风控。
         *
         * 「验证」「限制」「稍后」这类弱词在登录失效提示里同样会出现，命中它们只会把
         * 「登录态过期」误报成风控并让端点白冷却 120 秒，所以弱词单独放进 WEAK_HINTS 降级处理。
         */
        private val RISK_HINTS = listOf(
            "频繁", "风控", "captchaRequired", "captcha", "rate limit", "too many", "blocked",
        )

        /** 401/403 里的弱特征：命中只按普通 HTTP 失败处理，不冷却端点 */
        private val WEAK_HINTS = listOf("验证", "限制", "稍后", "拦截", "禁止", "forbidden")

        private const val IMAGE_MAX_BYTES = 15L * 1024L * 1024L

        /** 酷安普通 API JSON 响应体的原始字节上限（2MB）；整包读进内存前先卡这道界。 */
        private const val API_MAX_BODY_BYTES = 2L * 1024L * 1024L

        /** 最多跟随的跳转次数（4 跳即最多 4 次 Location） */
        private const val IMAGE_MAX_REDIRECTS = 4

        /** API 跳转最多跟随次数：JSON 接口不该连环跳转，3 跳足够兜住同源域名切换 */
        private const val API_MAX_REDIRECTS = 3

        /** API 允许跳转的主机后缀：只放行 coolapk.com 主域与其子域，跨主机一律拒绝 */
        private const val API_ALLOWED_HOST_SUFFIX = ".coolapk.com"
        private const val API_ALLOWED_HOST_APEX = "coolapk.com"

        private val IMAGE_HOSTS = setOf(
            "image.coolapk.com",
            "avatar.coolapk.com",
            "static.coolapk.com",
        )

        private val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)

        /** 与酷安 16.2.0 universal 包一致的 Dalvik UA，逐字照抄 Python 版 */
        private val APP_USER_AGENT: String =
            "Dalvik/2.1.0 (Linux; U; Android 16; 23113RKC6C Build/AQ3A.250226.002) " +
                "(#Build; Redmi; 23113RKC6C; AQ3A.250226.002; HyperOS_3.0; 3.0.1.0) " +
                "+CoolMarket/" + CoolapkAuth.APP_VERSION + "-" +
                CoolapkAuth.VERSION_CODE + "-universal"

        /** 进程级 OkHttp 单例，懒加载；所有 CoolapkHttpClient 实例共享连接池 */
        private val sharedClient: OkHttpClient by lazy {
            sharedOkHttpBuilder()
                .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .readTimeout(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .callTimeout(CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .retryOnConnectionFailure(true)
                // 关掉自动跟跳：API 请求在 execute() 里逐跳校验主机，跨主机跳转剥离 Cookie / 鉴权头（P3-28）
                .followRedirects(false)
                .followSslRedirects(false)
                .build()
        }

        private val EMPTY_BODY: RequestBody = ByteArray(0).toRequestBody(null)
    }

    private val getCache = CoolapkGetCache(CACHE_TTL_MILLIS, CACHE_MAX_ENTRIES)

    private val intervalMutex = Mutex()
    private val tokenMutex = Mutex()
    private val getPermits = Semaphore(GET_CONCURRENCY)

    /** 图片下载的独立闸门：与 GET 许可分开，避免看图把接口请求挤停 */
    private val imagePermits = Semaphore(IMAGE_CONCURRENCY)
    private val blockedLock = Any()
    private val blockedUntil = HashMap<String, Long>()

    /** 令牌桶余量：上限等于 GET 并发数，满桶起步让首批请求不必排队 */
    private var throttleTokens = GET_CONCURRENCY.toDouble()

    /** 上次补充令牌的时刻 */
    @Volatile
    private var lastRequestAtMillis = 0L

    /** 上次请求用的身份指纹：身份一变就清 GET 缓存，防止切账号后读到上一个账号的数据 */
    @Volatile
    private var lastIdentity: String? = null

    @Volatile
    private var tokenValue: String? = null

    @Volatile
    private var tokenAtMillis = 0L

    /** 令牌对应的凭据指纹（设备码与 uid）：换账号或换设备码时缓存自动失效 */
    @Volatile
    private var tokenKey: String? = null

    /**
     * 令牌生成失败后的冷却截止时刻。
     *
     * 手机端可能既没装酷安、也没 root，拿不到 libauth blob；这种情况下不能每个请求
     * 都重跑一次 blob 提取加 bcrypt，所以失败后按 TOKEN_TTL_MILLIS 负缓存，
     * 期间直接以匿名身份发请求（酷安的搜索、首页、看帖这类只读接口不强制签名）。
     */
    @Volatile
    private var tokenUnavailableUntil = 0L

    /**
     * 冷却对应的令牌代际。
     *
     * 在途的 appToken() 可能晚于 invalidate() 才失败返回；没有代际比对时它会把刚被清掉的
     * 冷却重新写回，用户补好登录态之后仍要匿名到冷却结束。
     */
    @Volatile
    private var tokenUnavailableGeneration = 0L

    /** 最近一次令牌生成失败的原因，供设置页与 login_status 展示 */
    @Volatile
    var lastTokenError: String? = null
        private set

    /** 最近一次收到的易盾挑战；doctor 与 coolapk_captcha 的 status 都读它 */
    @Volatile
    var lastCaptchaChallenge: CoolapkCaptchaChallenge? = null
        private set

    /** 验证已通过：清掉「最近挑战」，免得后续请求拿着过期的 captchaId 再弹一次窗 */
    fun clearCaptchaChallenge() {
        lastCaptchaChallenge = null
    }

    /** 图片下载专用：自己跟跳转、每跳都验域名，所以关掉 OkHttp 的自动重定向 */
    private val imageClient: OkHttpClient by lazy {
        sharedClient.newBuilder()
            .followRedirects(false)
            .followSslRedirects(false)
            .callTimeout(IMAGE_CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .build()
    }

    /** 令牌缓存代际：invalidate() 每调一次自增，让在途 appToken() 的计算结果写不回去 */
    @Volatile
    private var tokenGeneration = 0L

    /**
     * 凭据或登录态变化后调用，丢弃缓存的登录态与 X-App-Token。
     *
     * 不再用 tryLock「取到锁才清、取不到也照清」：清空动作对任何读方都安全，真正的风险是
     * 会话外的在途计算把旧令牌或旧冷却写回来。所以改成自增代际后无条件清空，所有写入方
     * （令牌缓存、冷却）都先比对代际，代际不等的结果直接丢弃 —— 效果等同「在锁内清空」，且不必持锁。
     */
    fun invalidate() {
        tokenGeneration += 1
        tokenValue = null
        tokenAtMillis = 0L
        tokenKey = null
        tokenUnavailableUntil = 0L
        tokenUnavailableGeneration = 0L
        lastTokenError = null
        // 挑战属于上一个身份：换了账号/重新导入登录态后还留着它，
        // doctor 与 coolapk_captcha status 会报出一个跟当前账号无关的 captchaId
        clearCaptchaChallenge()
    }

    /** 清掉 GET 响应缓存 */
    fun clearGetCache() {
        getCache.clear()
    }

    /**
     * 发一次酷安 API 请求，成功返回响应体原文。
     *
     * 失败按 Python 版规则抛 CoolapkException；业务错误（status 非 0/1、有 message 无 data）
     * 也在这里统一抛出，调用方只需处理成功分支。
     */
    suspend fun request(
        method: String,
        path: String,
        query: Map<String, String> = emptyMap(),
        form: Map<String, String>? = null,
    ): String {
        val upper = method.uppercase(Locale.ROOT)
        // 只接受相对路径：绝对 URL 会把 X-App-Device 与完整 Cookie 一起发到任意 host
        if (path.startsWith("http", ignoreCase = true) || path.startsWith("//")) {
            throw CoolapkException("请求路径必须是相对路径，不接受绝对 URL", CoolapkException.KIND_CONFIG)
        }
        val credentials = credentials()
        val basePath = basePathOf(path)
        val identity = identityOf(credentials)
        // 身份变了先丢掉上一个身份的响应缓存：否则切账号后 60 秒内会返回上个账号的数据
        if (lastIdentity != identity) {
            lastIdentity = identity
            getCache.clear()
        }
        val cacheKey = if (upper == "GET") cacheKeyOf(identity, basePath, query) else null
        // 缓存查询放在冷却检查之前：命中缓存说明已有现成结果，不该因为端点冷却而失败
        if (cacheKey != null) {
            val cached = getCache.get(cacheKey)
            if (cached != null) return cached
        }
        // 风控冷却与验证码冷却分开判：验证码凭证只能解除验证码冷却，
        // 拿它去解风控冷却等于把「服务端正在限流」这件事忘掉，只会换来更长的封禁。
        blockedRemaining(basePath, CooldownKind.RISK)?.let { remaining ->
            throw CoolapkException(
                "端点 " + basePath + " 处于风控冷却期（约 " + remaining.toInt() +
                    "s 后解除），本次请求未发出",
                CoolapkException.KIND_RISK,
                retryAfter = remaining,
            )
        }
        blockedRemaining(basePath, CooldownKind.CAPTCHA)?.let { remaining ->
            // 凭证可能在别处刚更新（coolapk_captcha 里验过、或换了身份）：验证码冷却随之作废。
            // 不比对的话，用户验完还得白等一整个冷却期，看起来就是「验了没用」。
            if (!captchaVerifiedRecently(credentials)) {
                throw CoolapkException(
                    "端点 " + basePath + " 处于验证码冷却期（约 " + remaining.toInt() +
                        "s 后解除），本次请求未发出",
                    CoolapkException.KIND_CAPTCHA,
                    retryAfter = remaining,
                    challenge = lastCaptchaChallenge,
                )
            }
            clearBlocked(basePath, CooldownKind.CAPTCHA)
        }
        var lastError: CoolapkException? = null
        var lastStatus = -1
        // 一次请求里最多弹一次验证：反复被拦说明登录态或设备码本身有问题，
        // 无限弹窗只会把用户困在验证页里
        var captchaAttempted = false
        for (attempt in 0..MAX_RETRIES) {
            if (attempt > 0) backoff(attempt - 1, lastError?.retryAfter ?: 0f)
            try {
                val body = if (upper == "GET") {
                    getPermits.withPermit { execute(upper, path, query, form, credentials) }
                } else {
                    execute(upper, path, query, form, credentials)
                }
                if (cacheKey != null) getCache.put(cacheKey, body)
                return body
            } catch (e: CoolapkException) {
                lastError = e
                lastStatus = if (e.errorCode > 0) e.errorCode else -1
                // 易盾挑战：能人工过的验证码就别让用户干等冷却。验过之后清掉端点冷却并原地重试，
                // 这样同一轮对话里助手不必再发一次请求，用户也只看到「结果晚了十几秒」。
                val challenge = e.challenge
                if (challenge != null) {
                    // 先记下挑战：即便这一趟已经弹过一次、不再重复弹，coolapk_captcha 也要能拿到它
                    lastCaptchaChallenge = challenge
                }
                if (challenge != null && !captchaAttempted) {
                    captchaAttempted = true
                    if (verifyCaptcha(credentials, challenge)) {
                        clearBlocked(basePath, CooldownKind.CAPTCHA)
                        // 已经过掉了这个挑战：清掉「最近挑战」，免得 doctor 与 coolapk_captcha 一直报「有挑战」
                        clearCaptchaChallenge()
                        // 不带上这次挑战的 retryAfter：验完就重试，退避不能去读「冷却 300 秒」那个数
                        lastError = null
                        lastStatus = -1
                        continue
                    }
                    throw e
                }
                // 只有 GET 重试：点赞、评论、关注这类写操作重放会重复提交
                if (upper != "GET" || !e.retryable) throw e
            } catch (e: IOException) {
                val wrapped = CoolapkException(
                    "请求失败（" + e.javaClass.simpleName + "）：" + e.message,
                    CoolapkException.KIND_NETWORK,
                )
                // 写操作遇到网络异常直接抛，不给上层「可能已提交」的重试机会
                if (upper != "GET") throw wrapped
                lastError = wrapped
                lastStatus = -1
            }
        }
        val error = lastError
            ?: throw CoolapkException("请求失败", CoolapkException.KIND_NETWORK)
        throw CoolapkException(
            error.message.orEmpty() + "（重试 " + MAX_RETRIES + " 次后仍失败）",
            error.kind,
            if (lastStatus > 0) lastStatus else error.errorCode,
            error.retryAfter,
        )
    }

    /**
     * 下载酷安图床图片，返回 MIME 类型与字节。
     *
     * 域名白名单 + 每跳复验（防 SSRF）、15MB 上限（先看 Content-Length，再分段读边读边累计）、
     * 自己跟 4 跳跳转、独立图片并发闸门、MIME 先看 content-type 再看扩展名再看魔数，默认 image/jpeg。
     */
    suspend fun downloadImage(url: String): Pair<String, ByteArray> = withContext(Dispatchers.IO) {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) {
            throw CoolapkException("图片地址为空", CoolapkException.KIND_API, 403)
        }
        var current = upgradeToHttps(trimmed)
        var hops = 0
        while (true) {
            requireAllowedImageUrl(current)
            val requestBuilder = Request.Builder()
                .url(current)
                .get()
            // 与网页端 coolapk-image-worker.js 保持一致：Accept: */* 且不带 Referer，
            // 避免酷安 EdgeOne WAF 把请求判成盗链并返回 567（VPN 出口下更明显）。
            coolapkImageHeadersFor(current).forEach { (name, value) ->
                requestBuilder.header(name, value)
            }
            val request = requestBuilder.build()
            // 图片下载走自己的闸门（IMAGE_CONCURRENCY），不占 GET 的 4 个许可；
            // 许可覆盖「建连 + 读完 body」，否则大图只锁住建连、流量照样并发
            imagePermits.acquire()
            var code = 0
            var nextTarget: String? = null
            try {
                // 图片下载同样走可取消的 enqueue：取消时立刻断开，不再让请求跑满超时
                val response = awaitResponse(imageClient, request)
                code = response.code
                try {
                    if (code in REDIRECT_CODES) {
                        val location = response.header("Location")
                        if (location.isNullOrEmpty()) {
                            throw CoolapkException("图片下载失败：跳转响应缺少 Location", CoolapkException.KIND_HTTP, code)
                        }
                        if (hops >= IMAGE_MAX_REDIRECTS) {
                            throw CoolapkException(
                                "图片下载失败：上游跳转超过 " + IMAGE_MAX_REDIRECTS + " 次",
                                CoolapkException.KIND_HTTP,
                                403,
                            )
                        }
                        hops += 1
                        val resolved = response.request.url.resolve(location)?.toString()
                        if (resolved.isNullOrEmpty()) {
                            throw CoolapkException("图片下载失败：跳转地址非法", CoolapkException.KIND_HTTP, 403)
                        }
                        nextTarget = upgradeToHttps(resolved)
                    } else if (code !in 200..299) {
                        throw CoolapkException("图片下载失败：HTTP " + code, CoolapkException.KIND_HTTP, code)
                    } else {
                        val declared = response.header("Content-Length")?.trim()?.toLongOrNull()
                        if (declared != null && declared > IMAGE_MAX_BYTES) {
                            throw CoolapkException(
                                "图片超过 15MB 上限，已拒绝下载",
                                CoolapkException.KIND_HTTP,
                                413,
                            )
                        }
                        // 不先信 Content-Length：分段读、累计超限立刻抛错（由 finally 断开连接）
                        val bytes = readImageBody(response, IMAGE_MAX_BYTES)
                        return@withContext mimeTypeOf(response.header("Content-Type"), current, bytes) to bytes
                    }
                } finally {
                    response.close()
                }
            } finally {
                imagePermits.release()
            }
            // 走到这里只可能是跳转分支（2xx 已返回、非 2xx 已抛），nextTarget 必然有值
            current = nextTarget
        }
        throw CoolapkException("图片下载失败", CoolapkException.KIND_HTTP, 403)
    }

    /** 分段读图片响应体：边读边累计，超过上限立刻抛错，避免大图整块灌进内存 */
    private fun readImageBody(response: okhttp3.Response, maxBytes: Long): ByteArray {
        // okhttp 的 Response.body 非空，空体交给下面的读取循环（read<=0 直接返回空数组）处理
        val source = response.body.source()
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        var total = 0L
        while (true) {
            val read = source.read(buffer)
            if (read <= 0) break
            total += read
            if (total > maxBytes) {
                throw CoolapkException(
                    "图片超过 15MB 上限，已拒绝下载",
                    CoolapkException.KIND_HTTP,
                    413,
                )
            }
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    /**
     * 分段读普通 API 的 JSON 响应体，卡在 [API_MAX_BODY_BYTES] 以内。
     *
     * 先看 Content-Length：声明值已超限直接拒绝；否则边读边累计，超限立刻断开。
     * 与图片路径同一套有界读取口径，避免一个超大响应整包灌进内存。
     */
    private fun readApiBody(response: Response): String {
        val declared = response.header("Content-Length")?.trim()?.toLongOrNull()
        if (declared != null && declared > API_MAX_BODY_BYTES) {
            throw CoolapkException(
                "响应体超过 ${API_MAX_BODY_BYTES / (1024 * 1024)}MB 上限，已中止读取",
                CoolapkException.KIND_HTTP,
                413,
            )
        }
        val source = response.body.source()
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        var total = 0L
        while (true) {
            val read = source.read(buffer)
            if (read <= 0) break
            total += read
            if (total > API_MAX_BODY_BYTES) {
                throw CoolapkException(
                    "响应体超过 ${API_MAX_BODY_BYTES / (1024 * 1024)}MB 上限，已中止读取",
                    CoolapkException.KIND_HTTP,
                    413,
                )
            }
            out.write(buffer, 0, read)
        }
        return out.toString(Charsets.UTF_8)
    }

    // ------------------------------------------------------------ 请求执行

    /**
     * 可取消地等待一个 OkHttp 响应：enqueue + suspendCancellableCoroutine，
     * 协程取消时调用 call.cancel() 真正断开连接。
     *
     * 同步 execute() 不响应线程中断：工具层 future.cancel(true) 之后客户端已经报超时，
     * 后台请求仍会跑满 read/call 超时并占住线程。返回的 Response 由调用方关闭，
     * 与 execute() 的用法一致。
     */
    private suspend fun awaitResponse(client: OkHttpClient, request: Request): Response =
        suspendCancellableCoroutine<Response> { continuation ->
            val call = client.newCall(request)
            continuation.invokeOnCancellation { runCatching { call.cancel() } }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (continuation.isActive) continuation.resumeWithException(e)
                }

                override fun onResponse(call: Call, response: Response) {
                    if (continuation.isActive) {
                        continuation.resume(response)
                    } else {
                        // 取消之后迟到的响应必须自己关掉，否则连接与 body 泄漏
                        runCatching { response.close() }
                    }
                }
            })
        }

    /** 一次 API 跳转的结果：状态码、Retry-After、Location 与响应体原文 */
    private class ApiHop(
        val code: Int,
        val retryAfter: String?,
        val location: String?,
        val body: String,
    )

    /** API 跳转主机白名单：只放行 coolapk.com 主域与其子域 */
    private fun isAllowedApiHost(host: String): Boolean {
        // 与 requireAllowedImageUrl 口径一致：主机名先去空白、转小写再比，避免大写域名
        // （COOLAPK.COM）或首尾带空格的主机被误拒。
        val normalized = host.trim().lowercase()
        return normalized == API_ALLOWED_HOST_APEX || normalized.endsWith(API_ALLOWED_HOST_SUFFIX)
    }

    private suspend fun execute(
        method: String,
        path: String,
        query: Map<String, String>,
        form: Map<String, String>?,
        credentials: CoolapkCredentials,
    ): String {
        throttle()
        val device = deviceCode(credentials)
        val captcha = captchaCredential(credentials, device)
        // 服务端指定了参数名时走查询串：OkHttp 会替我们编码，token 里的 ! 与 : 不会被拆坏
        val effectiveQuery = if (captcha != null && captcha.field.isNotEmpty()) {
            query + (captcha.field to captcha.token)
        } else {
            query
        }
        val url = buildUrl(path, effectiveQuery)
            ?: throw CoolapkException("非法请求路径：" + path, CoolapkException.KIND_CONFIG)
        val headers = buildHeaders(credentials, device, captcha)
        val builder = Request.Builder().url(url).headers(headers)
        val request = when (method) {
            "GET" -> builder.get().build()
            "POST" -> builder.post(formBody(form)).build()
            else -> builder.method(method, if (form == null) EMPTY_BODY else formBody(form)).build()
        }
        val basePath = basePathOf(path)
        // 手动逐跳跟跳：sharedClient 已关掉 OkHttp 自动重定向，每跳都校验主机；
        // 跨主机跳转剥离 Cookie / X-App-Token，避免会话与设备身份头被带去别的主机（P3-28）。
        // enqueue + suspendCancellableCoroutine 而不是同步 execute()：取消时 call.cancel() 真正断开连接。
        var currentRequest = request
        var hops = 0
        var code: Int
        var retryAfterHeader: String?
        var text: String
        while (true) {
            val result = suspendCancellableCoroutine<ApiHop> { continuation ->
                val call = sharedClient.newCall(currentRequest)
                continuation.invokeOnCancellation { runCatching { call.cancel() } }
                call.enqueue(object : Callback {
                    override fun onFailure(call: Call, e: IOException) {
                        // 已经取消的协程不再恢复，否则会撞上「已经 resume 过」
                        if (continuation.isActive) continuation.resumeWithException(e)
                    }

                    override fun onResponse(call: Call, response: Response) {
                        val loaded = runCatching {
                            response.use { resp ->
                                ApiHop(
                                    resp.code,
                                    resp.header("Retry-After"),
                                    resp.header("Location"),
                                    readApiBody(resp),
                                )
                            }
                        }
                        loaded.fold(
                            onSuccess = { hop -> if (continuation.isActive) continuation.resume(hop) },
                            onFailure = { error ->
                                if (continuation.isActive) continuation.resumeWithException(error)
                            },
                        )
                    }
                })
            }
            code = result.code
            retryAfterHeader = result.retryAfter
            text = result.body
            if (code !in REDIRECT_CODES) break
            val location = result.location
            if (location.isNullOrEmpty()) throw httpFailure(code, retryAfterHeader, text, basePath)
            if (hops >= API_MAX_REDIRECTS) {
                throw CoolapkException("API 跳转超过 $API_MAX_REDIRECTS 次，已停止", CoolapkException.KIND_HTTP, code)
            }
            hops++
            val resolved = currentRequest.url.resolve(location)
                ?: throw CoolapkException("API 跳转地址非法：$location", CoolapkException.KIND_HTTP, code)
            val next = resolved.toString()
            if (!next.startsWith("https://", ignoreCase = true)) {
                throw CoolapkException("API 跳转非 https，已停止：$next", CoolapkException.KIND_HTTP, code)
            }
            val nextHost = resolved.host
            val curHost = currentRequest.url.host
            if (!isAllowedApiHost(nextHost)) {
                throw CoolapkException("API 跳转跨主机（$curHost → $nextHost），已拒绝", CoolapkException.KIND_HTTP, code)
            }
            val nextBuilder = currentRequest.newBuilder().url(next)
            if (!nextHost.equals(curHost, ignoreCase = true)) {
                // 跨主机：剥离会话 Cookie 与鉴权头；设备标识头不是会话凭据，保留在原请求上
                nextBuilder.removeHeader("Cookie").removeHeader("X-App-Token")
            }
            currentRequest = nextBuilder.build()
        }
        if (code !in 200..299) throw httpFailure(code, retryAfterHeader, text, basePath)
        val root = CoolapkJson.parse(text)
        checkBusinessError(root, basePath)
        return text
    }

    private suspend fun buildHeaders(
        credentials: CoolapkCredentials,
        deviceCode: String,
        captcha: CoolapkCaptchaCredential?,
    ): Headers {
        val builder = Headers.Builder()
            .add("X-Sdk-Int", "35")
            .add("X-Sdk-Locale", "zh-CN")
            .add("X-App-Mode", "universal")
            .add("X-App-Channel", "coolapk")
            .add("X-App-Id", CoolapkAuth.PACKAGE_NAME)
            .add("X-App-Device", headerValue("X-App-Device", deviceCode))
            .add("X-App-Version", CoolapkAuth.APP_VERSION)
            .add("X-App-Code", CoolapkAuth.VERSION_CODE.toString())
            .add("X-Api-Version", "16")
            .add("X-App-Supported", CoolapkAuth.VERSION_CODE.toString())
            .add("X-Dark-Mode", "0")
            .add("X-Requested-With", "XMLHttpRequest")
            .add("User-Agent", APP_USER_AGENT)
        // 令牌能算就带上（匿名请求带上同样能过风控），算不出来就退化为不带，
        // 而不是把 config 类异常抛给每个工具调用者。Cookie 仍然只在登录时带。
        // 三个身份头都先过 headerValue：OkHttp 对非法头值抛 IllegalArgumentException，
        // 会绕开 CoolapkException 的分类，工具层只能看到一句 Unexpected char。
        tokenOrNull(credentials)?.let { token -> builder.add("X-App-Token", headerValue("X-App-Token", token)) }
        // 登录判定必须和解析侧一致：只贴整串 Cookie 时 uid+token 可能为空，
        // 但仍带有效 SESSID，用 CoolapkCredentialsStore.isLoggedIn 才不会再出现「判已登录却不带 Cookie」
        val cookie = if (CoolapkCredentialsStore.isLoggedIn(credentials)) cookieHeader(credentials) else null
        // 验证凭证落在 validate= 上：服务端要求走查询参数时（captchaField 非空）这里不再重复挂
        val merged = withCaptchaCookie(cookie, captcha)
        if (merged != null) builder.add("Cookie", headerValue("Cookie", merged))
        return builder.build()
    }

    /** 把验证凭证并进 Cookie；没有凭证、或服务端要求走查询参数时原样返回 */
    private fun withCaptchaCookie(
        cookie: String?,
        captcha: CoolapkCaptchaCredential?,
    ): String? {
        if (captcha == null || captcha.field.isNotEmpty()) return cookie
        // 先剔掉原有的 validate=：本机酷安 Cookie 里可能已经有上一次的旧值，
        // 留着两条同名 Cookie 时服务端取的是先出现的那条 —— 用户验过了却依旧被拒
        val kept = cookie.orEmpty()
            .split(";")
            .map { it.trim() }
            .filter { it.isNotEmpty() && it.substringBefore("=").trim() != "validate" }
        return (kept + ("validate=" + cookieValue(captcha.token))).joinToString("; ")
    }

    /**
     * 把凭证净化成合法的 cookie 值。
     *
     * 这里**不能**走 [encode]（URLEncoder）：凭证是 `NEC:<captchaId 前 8 位>:<validate>`，
     * 冒号会被编成 `%3A`；而服务端是拿 cookie 值跟它自己签发的那串做字符串比对的，
     * cookie 值不属于「服务端会 URL 解码」的位置（RFC 6265 只做原样传输），编过去
     * 就等于「验过了还是被拒」。冒号（0x3A）本身就在 cookie-octet 允许范围内，
     * 根本不需要转义。
     *
     * 真正会破坏 Cookie 语法的是下面这几类：`;`（分段）、`,`、双引号、反斜杠、
     * 空格与控制符 —— 只把它们剔掉。查询参数那条路仍由 OkHttp 的
     * `addQueryParameter` 负责编码，服务端会正常解码，不用在这里处理。
     */
    private fun cookieValue(raw: String): String = raw.filter { c ->
        c.code in 0x21..0x7E && c != ';' && c != ',' && c != '"' && c != '\\'
    }

    /**
     * 校验请求头值。
     *
     * OkHttp 的 Headers.Builder 只接受可见 ASCII 与制表符，遇到换行或 NUL 直接抛
     * IllegalArgumentException —— 它绕过 CoolapkException / IOException 的分类，调用方拿到的是
     * 「Unexpected char 10 at 0 in Cookie」这种既不是配置错也不是网络错的原始报错。
     */
    private fun headerValue(name: String, raw: String): String {
        for (index in raw.indices) {
            val c = raw[index]
            if (c == '\t' || (c >= ' ' && c <= '~')) continue
            throw CoolapkException(
                "本机酷安凭据里的 " + name + " 含非法字符（第 " + (index + 1) +
                    " 个），已拒绝发送；请到设置页重新填写",
                CoolapkException.KIND_CONFIG,
            )
        }
        return raw
    }

    /**
     * 取设备码：手动码优先，为空时在 IO 上从本机酷安 / 设备派生。
     *
     * 与请求端组装身份头时用的 [deviceCode] 同一套口径：手动填了设备码就用手动值；没填才现场生成。
     * 取不到（既没装酷安、也没 root 授权）时返回空串而不是抛异常，供验证码入口 / 工具层判断「设备码不可用」。
     */
    suspend fun deviceCodeFor(credentials: CoolapkCredentials, context: Context): String {
        val manual = credentials.deviceCode.trim()
        if (manual.isNotEmpty()) return manual
        return withContext(Dispatchers.IO) {
            runCatching { CoolapkRuntime.deviceCodeOrThrow(context) }.getOrNull().orEmpty().trim()
        }
    }

    /**
     * 取设备码：手动码优先，为空时现场生成。
     *
     * 生成要 spawn su 读酷安偏好（最多等 25 秒），必须放在 IO 上；老实现是非 suspend 的同步调用，
     * 一路堵在调用方线程里，连限流之后的请求头组装都跟着卡。
     * 与 [deviceCodeFor] 保持同一口径（手动码优先），但保留原有异常语义：取不到时照样抛错，
     * 由调用方按配置类错误分类，不静默退化成空设备码。
     */
    private suspend fun deviceCode(credentials: CoolapkCredentials): String {
        val manual = credentials.deviceCode.trim()
        if (manual.isNotEmpty()) return manual
        return withContext(Dispatchers.IO) {
            CoolapkRuntime.deviceCodeOrThrow(CoolapkRuntime.requireContext()).trim()
        }
    }

    /**
     * 尽力取 X-App-Token，取不到就返回 null（调用方改发匿名请求）。
     *
     * 失败会按 TOKEN_TTL_MILLIS 负缓存，避免每个请求都重跑 blob 提取与 bcrypt。
     * 冷却挂在代际上：用户在设置页补上设备码或登录态后 [invalidate] 自增代际，这份冷却立即失效，
     * 在途的旧计算也写不回来。
     */
    private suspend fun tokenOrNull(credentials: CoolapkCredentials): String? {
        if (tokenCooldownActive()) return null
        // 失败写冷却时要带上进入时的代际，写入前再比对一次
        val generationAtStart = tokenGeneration
        return try {
            val token = appToken(credentials)
            lastTokenError = null
            token
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            markTokenUnavailable(generationAtStart, tokenFailureReason(e))
            null
        }
    }

    /** 冷却是否仍然生效：代际变过（期间 invalidate() 过）就当这份冷却作废 */
    private fun tokenCooldownActive(): Boolean {
        if (tokenUnavailableUntil <= System.currentTimeMillis()) return false
        return tokenUnavailableGeneration == tokenGeneration
    }

    /**
     * 写入令牌冷却。
     *
     * 必须在 tokenMutex 内并先比对代际：在途计算可能晚于 invalidate() 才失败返回，
     * 不比对就会把旧冷却写回去，用户补好登录态后仍要匿名到冷却结束。
     */
    private suspend fun markTokenUnavailable(generationAtStart: Long, reason: String) {
        tokenMutex.withLock {
            if (tokenGeneration != generationAtStart) return@withLock
            tokenUnavailableUntil = System.currentTimeMillis() + TOKEN_TTL_MILLIS
            tokenUnavailableGeneration = tokenGeneration
            lastTokenError = reason
        }
    }

    /**
     * 失败原因只给「错误分类 + 一句可操作原因」。
     *
     * 原始异常 message 里常带偏好文件路径、长度、su 的 stderr 原文，属于内部实现细节；
     * 这些留在设置页的诊断字段里，login_status 这类工具结果只需要能指导用户动作。
     */
    private fun tokenFailureReason(e: Exception): String {
        val kind = (e as? CoolapkException)?.kind ?: e.javaClass.simpleName
        return "令牌生成失败（" + kind + "）：请到设置页确认设备码与酷安登录态是否可用"
    }

    // ------------------------------------------------------------ 令牌降级状态

    /** 最近一次 X-App-Token 生成失败的原因；成功或未尝试时为 null（供 login_status 类工具表面化降级原因） */
    fun lastTokenFailure(): String? = lastTokenError

    /** 令牌负缓存的剩余毫秒数；没有负缓存、或期间 invalidate() 过（代际已变）时为 0 */
    fun tokenCooldownMillis(): Long =
        if (!tokenCooldownActive()) 0L else max(0L, tokenUnavailableUntil - System.currentTimeMillis())

    /**
     * X-App-Token：60 秒 TTL 缓存；tokenMutex 只保护缓存读写，设备码读取与 bcrypt 计算都在锁外。
     * 生成失败统一包成 config 类错误，提示缺 libauth blob 或设备码。
     */
    private suspend fun appToken(credentials: CoolapkCredentials): String {
        val fingerprint = credentials.deviceCode + "|" + credentials.uid
        // 记下进入时的代际：若期间 invalidate() 生效过，算出的令牌不再写回缓存
        val generationAtStart = tokenGeneration
        val cached = tokenValue
        if (cached != null && tokenKey == fingerprint &&
            System.currentTimeMillis() - tokenAtMillis < TOKEN_TTL_MILLIS
        ) {
            return cached
        }
        // 设备码、blob 读取与 bcrypt 计算全在锁外：deviceCode() 在未装 su / 未授权时会 spawn su
        // 并等满 25 秒，持锁做这些事会让所有并发请求排在 tokenMutex 后面一起卡住。
        // 锁内只做缓存读写；并发时最多重复算一次 bcrypt，代价远小于让整条请求链排队。
        val context = CoolapkRuntime.requireContext()
        val code = deviceCode(credentials)
        val generated = withContext(Dispatchers.Default) {
            try {
                CoolapkAuth.generateTokenV3(code, blobProvider = { LibauthBlob.load(context) }).first
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                // 对外只留分类与可操作原因：原始 message 里带 blob 路径与解析细节，属于内部实现
                throw CoolapkException(
                    "无法生成 X-App-Token（" + e.javaClass.simpleName +
                        "）：请到设置页确认设备码与 libauth 数据是否可用",
                    CoolapkException.KIND_CONFIG,
                )
            }
        }
        return tokenMutex.withLock {
            // 期间 invalidate() 过：算出来的令牌不再写回缓存，直接交给本次调用
            if (tokenGeneration != generationAtStart) return@withLock generated
            val again = tokenValue
            if (again != null && tokenKey == fingerprint &&
                System.currentTimeMillis() - tokenAtMillis < TOKEN_TTL_MILLIS
            ) {
                return@withLock again
            }
            tokenValue = generated
            tokenAtMillis = System.currentTimeMillis()
            tokenKey = fingerprint
            generated
        }
    }

    /** 完整 Cookie 串且 SESSID 有效就用整串，否则回退到三键拼接 */
    private fun cookieHeader(credentials: CoolapkCredentials): String? {
        val cookie = if (credentials.cookie.isNotEmpty() && CoolapkCredentialsStore.hasValidSessid(credentials.cookie)) {
            credentials.cookie
        } else {
            if (credentials.uid.isEmpty() || credentials.token.isEmpty()) return null
            "uid=" + credentials.uid +
                "; username=" + encode(credentials.username) +
                "; token=" + credentials.token
        }
        // 按分号逐段 trim 再重组，落到 OkHttp 的头值是干净的 k=v 序列
        return cookie
            .split(";")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString("; ")
    }

    /** 每个请求都重新解析凭据：UI 改完手动 Cookie 后立刻生效，不必等进程重启 */
    private suspend fun credentials(): CoolapkCredentials = withContext(Dispatchers.IO) {
        CoolapkCredentialsStore.resolve(CoolapkRuntime.requireContext())
    }

    // ------------------------------------------------------------ 验证码

    /**
     * 取本次请求要带的验证凭证；身份变了就自然读不到（文件名按身份哈希）。
     *
     * 读盘失败一律当作没有凭证：大不了再验一次，不该因为一个坏文件把请求打回配置错误。
     */
    private suspend fun captchaCredential(
        credentials: CoolapkCredentials,
        deviceCode: String,
    ): CoolapkCaptchaCredential? = withContext(Dispatchers.IO) {
        val key = CoolapkCaptchaStore.identityKey(credentials, deviceCode)
        CoolapkCaptchaStore.load(CoolapkRuntime.requireContext(), key)
    }

    /**
     * 命中易盾挑战：请聊天页弹一次验证页，等用户验完。
     *
     * 旧凭证先删 —— 服务端这次仍然要挑战，说明上一份已经被拒了，留着只会让重试再撞一次。
     * 没有界面挂载（后台、导出）时 [CoolapkCaptchaHub] 会立即返回 false，工具结果里会写明要用户自己验。
     */
    private suspend fun verifyCaptcha(
        credentials: CoolapkCredentials,
        challenge: CoolapkCaptchaChallenge,
    ): Boolean {
        val context = CoolapkRuntime.requireContext()
        val key = CoolapkCaptchaStore.identityKey(credentials, deviceCode(credentials))
        withContext(Dispatchers.IO) { CoolapkCaptchaStore.clear(context, key) }
        return CoolapkCaptchaHub.request(context, key, challenge)
    }

    /**
     * 显式验证入口：用最近一次捕获的挑战弹窗让用户过验证码，供页面错误卡上的「过验证码」按钮调用。
     *
     * 与自动验证共用同一套身份键和凭证存储；设备码口径与请求端一致（[deviceCodeFor]，手动码优先），
     * 避免「从酷安 App 读登录态、未手填设备码」时凭证写到错误身份键、重试仍被拦。
     *
     * 返回 [CoolapkCaptchaVerifyResult] 细化失败原因：
     * [CoolapkCaptchaVerifyResult.NO_CHALLENGE] 没有捕获到挑战；
     * [CoolapkCaptchaVerifyResult.NO_UI] 当前没有界面挂载（后台、导出）；
     * [CoolapkCaptchaVerifyResult.DEVICE_UNAVAILABLE] 设备码取不到；
     * [CoolapkCaptchaVerifyResult.CANCELLED] 用户取消或超时；
     * [CoolapkCaptchaVerifyResult.VERIFIED] 验证成功（已清最近挑战与全部验证码冷却）。
     */
    suspend fun verifyLatestCaptcha(context: Context): CoolapkCaptchaVerifyResult {
        val challenge = lastCaptchaChallenge ?: return CoolapkCaptchaVerifyResult.NO_CHALLENGE
        if (!CoolapkCaptchaHub.canPrompt()) return CoolapkCaptchaVerifyResult.NO_UI
        val app = context.applicationContext
        val credentials = withContext(Dispatchers.IO) { CoolapkCredentialsStore.resolve(app) }
        val device = deviceCodeFor(credentials, app)
        if (device.isEmpty()) return CoolapkCaptchaVerifyResult.DEVICE_UNAVAILABLE
        val key = CoolapkCaptchaStore.identityKey(credentials, device)
        // 旧凭证先删：服务端这次仍然挑战，说明上一份已经失效。
        withContext(Dispatchers.IO) { CoolapkCaptchaStore.clear(app, key) }
        val verified = CoolapkCaptchaHub.request(app, key, challenge)
        return if (verified) {
            clearCaptchaChallenge()
            // 成功后清掉所有端点的验证码冷却：否则验完仍被各自冷却拦住，看起来就是「验了没用」
            clearCaptchaCooldowns()
            CoolapkCaptchaVerifyResult.VERIFIED
        } else {
            CoolapkCaptchaVerifyResult.CANCELLED
        }
    }

    /**
     * 凭证是不是「刚验过」。
     *
     * 验证页与 `coolapk_captcha` 都会绕开 [request] 直接写盘，所以冷却期内只要凭证很新，
     * 就说明用户刚完成验证：此时再拿冷却拦自己，用户会看到「验了还是不行」。
     * 反过来，进程重启后读到的旧凭证时间戳很老，不会误清风控冷却。
     */
    private suspend fun captchaVerifiedRecently(credentials: CoolapkCredentials): Boolean {
        val context = CoolapkRuntime.requireContext()
        val key = CoolapkCaptchaStore.identityKey(credentials, deviceCode(credentials))
        val savedAt = withContext(Dispatchers.IO) { CoolapkCaptchaStore.savedAt(context, key) }
        if (savedAt <= 0L) return false
        return System.currentTimeMillis() - savedAt <= CAPTCHA_FRESH_WINDOW_MILLIS
    }

    // ------------------------------------------------------------ 限流与退避

    /**
     * 令牌桶限流：平均每 MIN_INTERVAL_MILLIS 补 1 个令牌，桶容量等于 GET 并发数。
     *
     * 老实现用一把锁串行 sleep，把 4 并发硬压成 1；令牌桶允许桶里还有令牌时立即放行，
     * 既保住长期平均速率，也不再人为制造排队延迟。
     */
    private suspend fun throttle() {
        while (true) {
            val wait = intervalMutex.withLock {
                val now = System.currentTimeMillis()
                if (lastRequestAtMillis == 0L) lastRequestAtMillis = now
                val elapsed = now - lastRequestAtMillis
                if (elapsed > 0L) {
                    val refill = elapsed.toDouble() / MIN_INTERVAL_MILLIS
                    if (refill > 0.0) {
                        throttleTokens = min(GET_CONCURRENCY.toDouble(), throttleTokens + refill)
                        lastRequestAtMillis = now
                    }
                }
                if (throttleTokens >= 1.0) {
                    throttleTokens -= 1.0
                    return@withLock 0L
                }
                // 差几个令牌就等几个间隔
                max(1L, ((1.0 - throttleTokens) * MIN_INTERVAL_MILLIS).toLong())
            }
            if (wait <= 0L) return
            delay(wait)
        }
    }

    private suspend fun backoff(index: Int, floorSeconds: Float) {
        val exponential = BACKOFF_BASE_MILLIS * Math.pow(2.0, index.toDouble())
        // 两套上限分开：指数退避 8 秒封顶；服务端明确要求的 Retry-After 单独按 120 秒封顶，
        // 不能一起被 8 秒夹住，否则服务端让我们等 60 秒、我们 8 秒就又撞上去
        val serverSeconds = if (floorSeconds > 0f) {
            min(floorSeconds.toDouble(), SERVER_RETRY_AFTER_MAX_SECONDS.toDouble())
        } else {
            0.0
        }
        val millis = max(min(exponential, MAX_BACKOFF_MILLIS), serverSeconds * 1000.0)
        if (millis > 0.0) delay(millis.toLong())
    }

    // ------------------------------------------------------------ 错误分类

    private fun httpFailure(
        code: Int,
        retryAfterHeader: String?,
        body: String,
        basePath: String,
    ): CoolapkException {
        val retryAfter = parseRetryAfter(retryAfterHeader)
        if (code == 401 || code == 403) {
            // 403 的响应体里也可能直接带易盾挑战。先解析挑战，再谈风控/登录态：
            // 把它当成「登录失效」会让验证页与恢复路径整条落空，用户只能等冷却
            val challenge = challengeOfBody(body)
            if (challenge != null) {
                markBlocked(basePath, CAPTCHA_COOLDOWN_SECONDS, CooldownKind.CAPTCHA)
                return CoolapkException(
                    "请求要求人机验证（HTTP " + code + "）；完成验证后可重试",
                    CoolapkException.KIND_CAPTCHA,
                    code,
                    CAPTCHA_COOLDOWN_SECONDS,
                    challenge,
                )
            }
            // 页码越界（Page Forbidden）只是「翻太深了」，比风控更具体，先于关键字判断处理
            if (CoolapkPageLimit.matches(body)) {
                return CoolapkPageLimit.failure(code, retryAfter)
            }
            val lower = body.lowercase(Locale.ROOT)
            val hit = RISK_HINTS.firstOrNull { lower.contains(it) }
            if (hit != null) {
                // 只有强特征才上端点冷却：它明确指向限流或验证码拦截
                val cooldown = retryAfter ?: RISK_COOLDOWN_SECONDS
                markBlocked(basePath, cooldown, CooldownKind.RISK)
                return CoolapkException(
                    "请求被风控拦截（命中关键字 " + hit + "）",
                    CoolapkException.KIND_RISK,
                    code,
                    cooldown,
                )
            }
            val weak = WEAK_HINTS.firstOrNull { lower.contains(it) }
            if (weak != null) {
                // 弱词（验证/稍后/限制…）在登录失效的提示里也会出现，命中它们只算普通 HTTP 失败：
                // 既不冷却端点，也不改错误分类，原响应只带一句去敏后的提示。
                return CoolapkException(
                    "HTTP " + code + " 请求失败：" + oneLine(body),
                    CoolapkException.KIND_HTTP,
                    code,
                    retryAfter,
                )
            }
            return CoolapkException(
                CoolapkException.AUTH_EXPIRED_MESSAGE + "（HTTP " + code + "）",
                CoolapkException.KIND_AUTH_EXPIRED,
                code,
                retryAfter,
            )
        }
        if (code == 429) {
            return CoolapkException(
                "请求过于频繁（服务端限流）",
                CoolapkException.KIND_TRANSIENT,
                code,
                retryAfter,
            )
        }
        val kind = if (code >= 500) CoolapkException.KIND_TRANSIENT else CoolapkException.KIND_HTTP
        return CoolapkException("HTTP " + code + " 请求失败", kind, code, retryAfter)
    }

    /** 从错误响应体里读易盾挑战；JSON 解析失败或没有挑战一律返回 null（不猜、不构造） */
    private fun challengeOfBody(body: String): CoolapkCaptchaChallenge? {
        val root = runCatching { CoolapkJson.parse(body) }.getOrNull() as? JsonObject ?: return null
        return CoolapkCaptchaChallenge.fromErrorRoot(root)
    }

    /** 把响应体压成单行短摘要：只取一句，避免把整段 HTML 塞进工具结果 */
    private fun oneLine(body: String): String {
        val flat = body.replace("\r", " ").replace("\n", " ").trim()
        if (flat.isEmpty()) return "响应体为空"
        return if (flat.length > 120) flat.take(120) + "…" else flat
    }

    /** Retry-After 支持秒数与 HTTP-date 两种形态，解析不出就返回 null */
    private fun parseRetryAfter(raw: String?): Float? {
        val value = raw?.trim().orEmpty()
        if (value.isEmpty()) return null
        val asNumber = value.toFloatOrNull()
        if (asNumber != null) return max(0f, asNumber)
        val format = SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", Locale.US)
        format.timeZone = TimeZone.getTimeZone("GMT")
        val parsed = runCatching { format.parse(value) }.getOrNull() ?: return null
        val seconds = (parsed.time - Date().time).toFloat() / 1000f
        return max(0f, seconds)
    }

    /**
     * 业务层失败识别，对齐 Python 版 _raise_for_result：
     * status 为布尔时归一成 1/-1；无 data 且有 message 算失败；
     * 403/captchaRequired 判登录态失效；message 含验证码判 captcha 并给端点冷却。
     */
    private fun checkBusinessError(root: JsonElement, basePath: String) {
        val obj = root as? JsonObject ?: return
        val statusPrimitive = obj["status"] as? JsonPrimitive
        var statusValue: Long? = null
        if (statusPrimitive != null && statusPrimitive !is JsonNull) {
            statusValue = statusPrimitive.content.toLongOrNull()
            if (statusValue == null) {
                val asBool = statusPrimitive.booleanOrNull
                if (asBool != null) statusValue = if (asBool) 1L else -1L
            }
        }
        val statusOk = statusValue == null || statusValue == 0L || statusValue == 1L
        val messageMissingData = !obj.containsKey("data") && obj.containsKey("message")
        if (statusOk && !messageMissingData) return
        var errorCode = CoolapkJson.int(obj, "error") ?: -1
        val message = CoolapkJson.str(obj, "message")
            ?: ("接口返回失败（status=" + statusValue + "）")
        if (errorCode == -1 && statusValue != null && !statusOk) {
            errorCode = statusValue.toInt()
        }
        val haystack = root.toString()
        // 易盾挑战先读：响应里带 captchaId 就说明这一趟能靠人工过掉，
        // 不该被 403 / 「验证码」两个分支抢判成「只能等冷却」
        val challenge = CoolapkCaptchaChallenge.fromErrorRoot(obj)
        // 业务体里也可能直接回 403 + Page Forbidden：同样按「页码越界」处理，别落进风控分支
        if (CoolapkPageLimit.matches(haystack)) {
            throw CoolapkPageLimit.failure(403, null)
        }
        if (errorCode == 403 || haystack.contains("captchaRequired")) {
            if (challenge != null) {
                markBlocked(basePath, CAPTCHA_COOLDOWN_SECONDS, CooldownKind.CAPTCHA)
                throw CoolapkException(
                    message.ifBlank { "请求要求人机验证" },
                    CoolapkException.KIND_CAPTCHA,
                    403,
                    CAPTCHA_COOLDOWN_SECONDS,
                    challenge,
                )
            }
            // 403/captchaRequired 属于风控拒绝而非单纯登录态过期：归 KIND_RISK 并给端点冷却，
            // 别让上层误判成「必须重新导入登录信息」（那样只会让用户白折腾一遍）
            markBlocked(basePath, RISK_COOLDOWN_SECONDS, CooldownKind.RISK)
            throw CoolapkException(
                "请求被风控拦截（403/captchaRequired）；若持续出现，可用 coolapk_login_status 确认登录态是否仍有效",
                CoolapkException.KIND_RISK,
                403,
                RISK_COOLDOWN_SECONDS,
            )
        }
        if (challenge != null) {
            markBlocked(basePath, CAPTCHA_COOLDOWN_SECONDS, CooldownKind.CAPTCHA)
            throw CoolapkException(
                message,
                CoolapkException.KIND_CAPTCHA,
                errorCode,
                CAPTCHA_COOLDOWN_SECONDS,
                challenge,
            )
        }
        if (message.contains("验证码")) {
            markBlocked(basePath, CAPTCHA_COOLDOWN_SECONDS, CooldownKind.CAPTCHA)
            throw CoolapkException(message, CoolapkException.KIND_CAPTCHA, errorCode, CAPTCHA_COOLDOWN_SECONDS)
        }
        if (errorCode == -415) {
            throw CoolapkException(
                "设备码被风控拉黑（" + message + "），请更换登录态里的设备码",
                CoolapkException.KIND_API,
                errorCode,
            )
        }
        if (errorCode == 1004) {
            throw CoolapkException("请求被风控拦截（" + message + "），请稍后再试", CoolapkException.KIND_API, errorCode)
        }
        throw CoolapkException(message, CoolapkException.KIND_API, errorCode)
    }

    // ------------------------------------------------------------ 端点冷却

    /**
     * 冷却的来源。
     *
     * 风控冷却（服务端限流）与验证码冷却（等人过易盾）性质不同：前者只能等，后者在
     * 用户刚验完时应当立刻作废。共用一条记录时，一份新鲜凭证会把风控冷却一起清掉，
     * 于是「服务端正在限流」被忘得一干二净，紧接着又是一轮更狠的撞墙。
     */
    private enum class CooldownKind(val key: String) {
        RISK("risk"),
        CAPTCHA("captcha"),
    }

    private fun cooldownKey(basePath: String, kind: CooldownKind): String = kind.key + "@" + basePath

    private fun blockedRemaining(basePath: String, kind: CooldownKind): Float? {
        val key = cooldownKey(basePath, kind)
        synchronized(blockedLock) {
            val until = blockedUntil[key] ?: return null
            val remaining = until - System.currentTimeMillis()
            if (remaining <= 0L) {
                blockedUntil.remove(key)
                return null
            }
            return remaining.toFloat() / 1000f
        }
    }

    /** 给端点打冷却；不传类型就按验证码冷却的默认值处理 */
    private fun markBlocked(
        basePath: String,
        cooldownSeconds: Float = CAPTCHA_COOLDOWN_SECONDS,
        kind: CooldownKind = CooldownKind.CAPTCHA,
    ) {
        synchronized(blockedLock) {
            blockedUntil[cooldownKey(basePath, kind)] =
                System.currentTimeMillis() + (cooldownSeconds * 1000f).toLong()
        }
    }

    /** 验证通过后清掉该端点的验证码冷却：人已经过了一遍验证，再用冷却拦自己就没有道理了 */
    private fun clearBlocked(basePath: String, kind: CooldownKind = CooldownKind.CAPTCHA) {
        synchronized(blockedLock) { blockedUntil.remove(cooldownKey(basePath, kind)) }
    }

    /**
     * 清掉所有端点的验证码冷却：验证通过后，不该再被各自端点的 CAPTCHA 冷却拦在接口上。
     *
     * 只删 CAPTCHA 前缀（`captcha@`）的键；RISK（风控限流）冷却保留不动 —— 那是服务端正在限流
     * 的信号，不能靠一次人工验证就忘掉。
     */
    fun clearCaptchaCooldowns() {
        synchronized(blockedLock) {
            blockedUntil.keys.removeAll { it.startsWith(CooldownKind.CAPTCHA.key + "@") }
        }
    }

    // ------------------------------------------------------------ 小工具

    private fun buildUrl(path: String, query: Map<String, String>): HttpUrl? {
        // 只拼相对路径：绝对 URL 会把 X-App-Device 与完整 Cookie 一起发到任意 host，
        // 这里再挡一次（request() 入口已拦），避免以后新增调用点时漏掉
        if (path.startsWith("http", ignoreCase = true) || path.startsWith("//")) return null
        val raw = BASE_URL + if (path.startsWith("/")) path else "/" + path
        val parsed = raw.toHttpUrlOrNull() ?: return null
        if (query.isEmpty()) return parsed
        val builder = parsed.newBuilder()
        for (entry in query.entries) builder.addQueryParameter(entry.key, entry.value)
        return builder.build()
    }

    private fun formBody(form: Map<String, String>?): RequestBody {
        val builder = FormBody.Builder()
        if (form != null) {
            for (entry in form.entries) builder.add(entry.key, entry.value)
        }
        return builder.build()
    }

    /**
     * 缓存键与冷却键：只去掉 query（避免抖动影响命中），但要保留 host。
     *
     * 老实现只取 encodedPath，绝对 URL 指向别的域名时会被当成同一个端点，
     * 既会串缓存也会串冷却。
     */
    private fun basePathOf(path: String): String {
        val noQuery = path.substringBefore("?")
        if (!noQuery.startsWith("http")) return noQuery
        val parsed = noQuery.toHttpUrlOrNull() ?: return noQuery
        return parsed.host + parsed.encodedPath
    }

    private fun cacheKeyOf(identity: String, basePath: String, query: Map<String, String>): String {
        val head = identity + "|" + basePath
        if (query.isEmpty()) return head
        val normalized = query.entries
            .sortedBy { it.key }
            .joinToString("&") { it.key + "=" + it.value }
        return head + "?" + normalized
    }

    /** 身份指纹：登录过用 uid，匿名统一 anon；只有整串 Cookie 的登录态用 cookie 摘要，不把 SESSID 写进键里 */
    private fun identityOf(credentials: CoolapkCredentials): String {
        if (!CoolapkCredentialsStore.isLoggedIn(credentials)) return "anon"
        if (credentials.uid.isNotEmpty()) return "uid=" + credentials.uid
        // 用 SHA-256 摘要前 16 位十六进制，与项目其它 stableId 口径一致；不再用 32 位 hashCode（P3-29）
        return "cookie=" + sha256Hex(credentials.cookie).take(16)
    }

    private fun sha256Hex(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
        val sb = StringBuilder(digest.size * 2)
        for (b in digest) sb.append(String.format(Locale.US, "%02x", b))
        return sb.toString()
    }

    private fun encode(value: String): String {
        if (value.isEmpty()) return ""
        return runCatching {
            URLEncoder.encode(value, "UTF-8").replace("+", "%20")
        }.getOrDefault(value)
    }

    private fun upgradeToHttps(url: String): String {
        if (url.startsWith("http://")) return "https://" + url.removePrefix("http://")
        if (url.startsWith("//")) return "https:" + url
        return url
    }

    private fun requireAllowedImageUrl(url: String) {
        val parsed = url.toHttpUrlOrNull()
            ?: throw CoolapkException("图片地址非法：" + url, CoolapkException.KIND_HTTP, 403)
        if (parsed.scheme != "https") {
            throw CoolapkException("图片地址协议不被允许：" + parsed.scheme, CoolapkException.KIND_HTTP, 403)
        }
        val host = parsed.host.lowercase(Locale.ROOT)
        if (!IMAGE_HOSTS.contains(host)) {
            throw CoolapkException("图片域名不在白名单：" + host, CoolapkException.KIND_HTTP, 403)
        }
    }

    /** MIME 先看 content-type，再看扩展名，再看魔数，最后默认 jpeg */
    private fun mimeTypeOf(contentType: String?, url: String, bytes: ByteArray): String {
        val declared = contentType?.substringBefore(";")?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (declared.startsWith("image/")) return declared
        val path = url.substringBefore("?").substringBefore("#")
        val extension = path.substringAfterLast('.', "").lowercase(Locale.ROOT)
        when (extension) {
            "png" -> return "image/png"
            "gif" -> return "image/gif"
            "webp" -> return "image/webp"
            "bmp" -> return "image/bmp"
            "heic" -> return "image/heic"
            "jpg", "jpeg" -> return "image/jpeg"
        }
        if (bytes.size >= 3 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte()) {
            return "image/jpeg"
        }
        if (bytes.size >= 8 && bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte()) {
            return "image/png"
        }
        if (bytes.size >= 6 && bytes[0] == 0x47.toByte() && bytes[1] == 0x49.toByte()) {
            return "image/gif"
        }
        if (bytes.size >= 12 && bytes[8] == 0x57.toByte() && bytes[9] == 0x45.toByte()) {
            return "image/webp"
        }
        return "image/jpeg"
    }
}

/** GET 响应缓存：TTL 加容量上限，命中后把条目移到末尾实现 LRU，只存内存 */
private class CoolapkGetCache(
    private val ttlMillis: Long,
    private val maxEntries: Int,
) {
    private class Entry(val body: String, val storedAt: Long)

    private val entries = LinkedHashMap<String, Entry>()

    @Synchronized
    fun get(key: String): String? {
        val entry = entries.remove(key) ?: return null
        if (System.currentTimeMillis() - entry.storedAt > ttlMillis) return null
        entries[key] = entry
        return entry.body
    }

    @Synchronized
    fun put(key: String, body: String) {
        entries.remove(key)
        entries[key] = Entry(body, System.currentTimeMillis())
        while (entries.size > maxEntries) {
            val oldest = entries.keys.firstOrNull() ?: break
            entries.remove(oldest)
        }
    }

    @Synchronized
    fun clear() {
        entries.clear()
    }
}
