@file:Suppress("RETURN_VALUE_NOT_USED", "RETURN_VALUE_NOT_USED_COERCION")

package com.sukisu.ultra.data.proxy

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import com.sukisu.ultra.ksuApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException

/**
 * 代理探测：一次「延迟 + 实测下载速度」体检 + 一次通道竞速。
 *
 * 两件事分开做是有意的。设置页的「测试全部」走 [probeAll]：顺序逐条用带 Range 的 GET
 * 流式读取，同一次请求既记下首字节时间（[ProxyHealth.latencyMs]），也记下最多 2 秒 / 1 MB
 * 的平均下载速度（[ProxyHealth.downloadBytesPerSec]）。顺序测而不是并发测，是因为并发请求
 * 会互相抢带宽，把每条线路的速度都测低。真正选路前仍用 [race] 做一次轻量的首包竞速兜底：
 * 谁先吐出第一个字节谁靠前，用户感知的「打开下载」快慢取决于它。
 */
class ProxyProberImpl(
    /**
     * 竞速排序要拿当前代理列表当选手，[ranking] 还得回写缓存，所以这里把两个协作者显式接进来。
     * 默认值指向 [ProxyRuntime] 而不是各业务自己 new，保证设置页与下载器读到同一份状态
     * （懒初始化，构造这个类不会提前把别的单例拉起来）。
     */
    private val proxies: ProxyListRepository = ProxyRuntime.list,
    private val prefs: ProxyPreference = ProxyRuntime.prefs,
) : ProxyProber {

    /** 懒初始化：不在构造时碰 [ksuApp]。`newBuilder` 复制的是共享的连接池与线程池。 */
    private val client: OkHttpClient by lazy { ksuApp.okhttpClient }

    /** 竞速互斥：同一时刻只允许一轮竞速在跑，后到的等结果而复用，见 [ranking]。 */
    private val rankingLock = Mutex()

    /** 预热竞速用：不跟随界面生命周期，调用方超时放弃后仍把结果写完。 */
    private val warmScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun warmRanking(originalUrl: String) {
        if (prefs.isRankingFresh()) return
        warmScope.launch {
            // 失败无所谓：下一次下载还会再试，这里只是尽量让缓存提前热起来。
            runCatching { ranking(originalUrl) }
        }
    }

    override suspend fun probeAll(
        entries: List<ProxyEntry>,
        sampleUrl: String?,
        timeoutMs: Long,
        includeDirect: Boolean,
        onResult: (suspend (ProxyHealth) -> Unit)?,
    ): List<ProxyHealth> = coroutineScope {
        val budget = timeoutMs.coerceAtLeast(MIN_TIMEOUT_MS)
        val targets = buildProbeTargets(entries, sampleUrl, includeDirect)
        if (targets.isEmpty()) return@coroutineScope emptyList()
        val collected = mutableListOf<ProxyHealth>()
        val roundStarted = System.currentTimeMillis()
        // 整轮总预算：每条最多跑满单条 timeout + 2 秒采样，同时再给一个整体上限，
        // 避免代理很多或某个节点故意慢吞吞地吐字节把「测试全部」拖到几分钟。
        val totalBudgetMs = budget + targets.size.toLong() * SPEED_SAMPLE_DURATION_MS
        val deadline = roundStarted + totalBudgetMs
        // 顺序逐条测：每条线路独占带宽，测出来的速度才代表它自己；并发测会互相抢带宽，
        // 把好线路也测成慢线路。每测完一条就立刻回调，界面仍然能边测边显示，不用等最慢的一条。
        for ((id, target) in targets) {
            val remaining = deadline - System.currentTimeMillis()
            val health = if (remaining <= MIN_TIMEOUT_MS) {
                val now = System.currentTimeMillis()
                ProxyHealth(
                    id = id,
                    reachable = false,
                    latencyMs = now - roundStarted,
                    checkedAt = now,
                    message = "timeout",
                )
            } else {
                // 阻塞的 socket 读写放到 IO 线程，不占调用方（通常是主线程）的协程调度器。
                withContext(Dispatchers.IO) {
                    probeTarget(id, target, minOf(budget, remaining))
                }
            }
            collected += health
            // 界面回调失败（例如页面已销毁）只影响展示，不该让整轮测速变成异常。
            // 取消异常必须原样往外抛，否则页面关闭时会把这一轮当成正常跑完。
            if (onResult != null) {
                try {
                    onResult(health)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // 忽略单次回调异常，继续测下一条。
                }
            }
        }
        collected
    }

    override suspend fun race(
        originalUrl: String,
        entries: List<ProxyEntry>,
        sampleBytes: Int,
        timeoutMs: Long,
    ): List<String> {
        val budget = timeoutMs.coerceAtLeast(MIN_TIMEOUT_MS)
        val bytes = sampleBytes.coerceAtLeast(1)
        val contestants = buildList {
            // 直连也是选手：开了系统梯子的用户直连常常比任何代理都快，写死「代理优先」只会
            // 白绕一圈；没开梯子的用户直连基本连不上，只有实测分得出这两种情况。
            add(DIRECT_ID to originalUrl)
            for (entry in entries) add(entry.id to ProxyUrl.build(entry, originalUrl))
        }.distinctBy { it.first }

        // 每个选手的请求都有自己的 callTimeout，所以在这里等齐是一次**有限**等待（上限就是
        // budget）。拿完整顺序比「谁先赢就先返回」有用：竞速结果会被路由器当成整条降级链的
        // 次序，缺了中间几档，第二次下载就得重新摸黑试。
        val measured = coroutineScope {
            contestants.map { (id, url) ->
                async(Dispatchers.IO) { id to timeToFirstByte(url, bytes, budget) }
            }.awaitAll()
        }
        return measured
            .mapNotNull { (id, latency) -> latency?.let { id to it } }
            // 稳定排序：一样快的时候保持选手顺序（直连在前），结果可复现。
            .sortedBy { it.second }
            .map { it.first }
    }

    override suspend fun ranking(originalUrl: String, force: Boolean): List<String> {
        if (!force && prefs.isRankingFresh()) {
            val cached = prefs.ranking()
            // 缓存的 id 可能指向已被下架的代理；路由器会跳过不认识的 id，这里原样交出去即可。
            if (cached.isNotEmpty()) return cached
        }
        // 同时有两次下载（或竞速与下载）撞在一起时只跑一次：竞速要 8 秒，双跑既浪费流量，
        // 两边还会拿不同结果互相覆盖。拿到锁之后重新判一次新鲜度，后到的那位直接复用先到的结果。
        return rankingLock.withLock {
            if (!force && prefs.isRankingFresh()) {
                val cached = prefs.ranking()
                if (cached.isNotEmpty()) return@withLock cached
            }
            val measured = race(originalUrl, proxies.load())
            if (measured.isNotEmpty()) {
                prefs.setRanking(measured)
                return@withLock measured
            }
            // 全部失败（断网、样本地址失效）时不覆盖缓存：留一份旧排序，比留一份空的更有用。
            // 返回空列表会让调用方以为「从没测过」，于是一次下载里对每个 origin 各跑一遍竞速。
            val stale = prefs.ranking()
            Log.w("ProxyProber", "竞速全部失败，沿用上次排序（${stale.size} 条）")
            stale
        }
    }

    /**
     * 探测单个通道（代理或官方直连），一次请求同时拿到首字节延迟和实测下载速度。
     *
     * [target] 已经是最终要请求的地址：代理是「代理 + 一个真实 release 资产地址」，
     * 直连则是原始 GitHub 样本地址；这样能顺带验证它真的会转发 GitHub 的二进制内容。
     *
     * 用带 Range 的 GET 流式读取，最多读 [SPEED_SAMPLE_MAX_BYTES] 字节或读满
     * [SPEED_SAMPLE_DURATION_MS] 毫秒就主动关掉连接；拿到首包后即使后面限速/断流，
     * 也保留已经测到的字节并记为可达，不让一条能下一点的线路被判死。
     */
    private fun probeTarget(
        id: String,
        target: String,
        timeoutMs: Long,
    ): ProxyHealth {
        val startedAt = System.currentTimeMillis()
        var reachable = false
        var firstByteAt = 0L
        var lastReadAt = 0L
        var bytesRead = 0L
        var message = ""
        try {
            val request = Request.Builder()
                .url(target)
                .header("Range", "bytes=0-${SPEED_SAMPLE_MAX_BYTES - 1}")
                .build()
            val call = client.newCall(request)
            runCatching { call.timeout().timeout(timeoutMs, TimeUnit.MILLISECONDS) }
                .onFailure { Log.w("ProxyProber", "设置 callTimeout 失败: " + it.message) }
            call.execute().use { response ->
                val code = response.code
                reachable = code in 200..399
                if (!reachable) {
                    message = "HTTP $code"
                    return@use
                }
                // 只有 200/206 才代表真正返回了文件内容；3xx 跳转或空响应不读 body，
                // 否则会把错误页/跳转页的几十字节当成「高速下载」。
                if (code != 200 && code != 206) {
                    message = "HTTP $code"
                    return@use
                }
                val stream = response.body.byteStream()
                val buffer = ByteArray(SPEED_BUFFER_BYTES)
                try {
                    while (bytesRead < SPEED_SAMPLE_MAX_BYTES) {
                        val want = minOf(
                            buffer.size.toLong(),
                            SPEED_SAMPLE_MAX_BYTES - bytesRead,
                        ).toInt()
                        val read = stream.read(buffer, 0, want)
                        if (read < 0) break
                        if (read == 0) continue
                        val now = System.currentTimeMillis()
                        if (firstByteAt == 0L) firstByteAt = now
                        bytesRead += read
                        lastReadAt = now
                        if (now - firstByteAt >= SPEED_SAMPLE_DURATION_MS) break
                    }
                } catch (e: IOException) {
                    if (bytesRead > 0) {
                        // 已经收到首包后中途断流/限速：用失败时刻算平均速度，避免把 8KB
                        // 的瞬时首包误当成极高的速度。
                        lastReadAt = System.currentTimeMillis()
                        message = e.message ?: e.javaClass.simpleName
                    } else {
                        throw e
                    }
                }
            }
        } catch (e: CancellationException) {
            // 调用方取消（页面关了）要照常往外传，不能记成「这个代理不行」。
            throw e
        } catch (e: Exception) {
            // 没拿到任何数据就失败：这条通道这次不可用。
            reachable = false
            message = e.message ?: e.javaClass.simpleName
        }
        val finishedAt = System.currentTimeMillis()
        val latency = if (firstByteAt > 0L) firstByteAt - startedAt else finishedAt - startedAt
        val readDurationMs = if (bytesRead > 0L) (lastReadAt - firstByteAt).coerceAtLeast(1L) else 0L
        // 小响应/瞬时响应样本不足以证明持续吞吐：样本太小或持续时间太短（且还没读满上限）时
        // 宁可记 0 也不报一个虚高的速度；真正读满 1MB 的快线路仍然按实际耗时计算。
        val sampleTrustworthy = bytesRead >= MIN_SPEED_SAMPLE_BYTES &&
            (bytesRead >= SPEED_SAMPLE_MAX_BYTES || readDurationMs >= MIN_SPEED_SAMPLE_MS)
        val bytesPerSec = if (bytesRead > 0L && sampleTrustworthy) {
            bytesRead * 1000L / readDurationMs
        } else {
            0L
        }
        return ProxyHealth(
            id = id,
            reachable = reachable,
            latencyMs = latency,
            checkedAt = finishedAt,
            message = message,
            downloadBytesPerSec = bytesPerSec,
            sampledBytes = bytesRead,
        )
    }

    /**
     * 发 Range 请求，只要读到 1 字节就记下耗时（毫秒），失败或超时返回 null。
     *
     * 不按 [sampleBytes] 读满样本：读满只会让慢代理一直占着线程，而「能不能开始吐数据」才是
     * 用户真正感知的快慢。响应体在 `use` 里关掉，连接能及时还回连接池。
     *
     * 这里不用协程的 `withTimeout`：它打断不了阻塞中的 socket 读，反而会在临界点上把一次
     * 正常的成功读判成超时，让这个选手从排序里凭空消失。真正的上限交给 OkHttp 的 callTimeout，
     * 它连 DNS、连接和读响应都算在里面。
     */
    private fun timeToFirstByte(url: String, sampleBytes: Int, timeoutMs: Long): Long? {
        val startedAt = System.currentTimeMillis()
        return try {
            val request = Request.Builder()
                .url(url)
                .header("Range", "bytes=0-${sampleBytes - 1}")
                .build()
            val call = client.newCall(request)
            runCatching { call.timeout().timeout(timeoutMs, TimeUnit.MILLISECONDS) }
                .onFailure { Log.w("ProxyProber", "设置 callTimeout 失败: " + it.message) }
            val readable = call.execute().use { response ->
                response.isSuccessful && response.body.byteStream().read() >= 0
            }
            if (readable) System.currentTimeMillis() - startedAt else null
        } catch (e: CancellationException) {
            // 调用方取消（页面关了）要照常往外抛，不能记成「这个选手这次没跑出来」。
            throw e
        } catch (e: Exception) {
            // 连不上、被限流、4xx/5xx 都只是「这个选手这次没跑出来」，不影响别人的名次。
            null
        }
    }

    internal companion object {
        /** 0 或负数的超时等于「立刻失败」，没有诊断价值，兜到 1ms 起。 */
        private const val MIN_TIMEOUT_MS = 1L

        /** 下载速度采样的最长观察时间：读满 2 秒就停，不为了测速拖住整轮测试。 */
        private const val SPEED_SAMPLE_DURATION_MS = 2_000L

        /** 下载速度采样的最大字节数：最多读 1 MB，够区分「几百 KB/s」和「几 MB/s」就停。 */
        private const val SPEED_SAMPLE_MAX_BYTES = 1L * 1024L * 1024L

        /** 至少读到 16 KB 才认为拿到了有代表性的大文件样本，避免小响应算出虚高速度。 */
        private const val MIN_SPEED_SAMPLE_BYTES = 16L * 1024L

        /** 至少观察 50 ms 的持续吞吐（或读满 1 MB 上限）才采信速度值。 */
        private const val MIN_SPEED_SAMPLE_MS = 50L

        /** 流式读取缓冲区：16 KB 接近常见 TLS/TCP 分段，小缓冲既能及时响应 2 秒截止，也不至于太碎。 */
        private const val SPEED_BUFFER_BYTES = 16 * 1024

        /** 没有样本地址时，直连默认探 GitHub 首页，至少能验证 GitHub 本身是否可达。 */
        private const val DEFAULT_DIRECT_PROBE_URL = "https://github.com"

        /**
         * 组装这一轮要探测的「通道 id → 实际 URL」列表。
         * 直连不是代理，不能走 [ProxyUrl.build]；它只是设置页列表里的一条「通道」。
         */
        internal fun buildProbeTargets(
            entries: List<ProxyEntry>,
            sampleUrl: String?,
            includeDirect: Boolean,
        ): List<Pair<String, String>> = buildList {
            if (includeDirect) {
                add(DIRECT_ID to (sampleUrl?.takeIf { it.isNotBlank() } ?: DEFAULT_DIRECT_PROBE_URL))
            }
            entries.forEach { entry ->
                add(entry.id to if (sampleUrl.isNullOrBlank()) entry.baseUrl else ProxyUrl.build(entry, sampleUrl))
            }
        }
    }
}
