@file:Suppress("RETURN_VALUE_NOT_USED", "RETURN_VALUE_NOT_USED_COERCION")

package com.sukisu.ultra.data.proxy

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import com.sukisu.ultra.ksuApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException

/**
 * 代理探测：一次并发体检 + 一次通道竞速。
 *
 * 两件事分开做是有意的。体检只需要知道「连不连得上」，用 HEAD 最省流量；HEAD 成功却不代表
 * 下得动东西（有的代理对 HEAD 放行、对 GET 限速），所以真正排序走 [race]：谁先吐出第一个
 * 字节谁靠前，用户感知的快慢本来就取决于这个。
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
        // 用 Channel 收集：谁先测完谁先回填，最慢的那条（可能打满 8 秒超时）不再拖住全部结果。
        // UNLIMITED 是因为最多也就几条到十几条代理，没必要让探测协程等消费者。
        val finished = Channel<ProxyHealth>(Channel.UNLIMITED)
        val collected = mutableListOf<ProxyHealth>()
        val collector = launch(Dispatchers.Default) {
            for (health in finished) {
                collected += health
                // 界面回调失败（例如页面已销毁）只影响展示，不该让整轮测速变成异常。
                onResult?.let { callback -> runCatching { callback(health) } }
            }
        }
        // 一个代理卡住不该拖住其他代理的结果：每个探测自己带超时，失败也只是它自己那条
        // 变成 unreachable。
        targets.map { (id, target) ->
            launch(Dispatchers.IO) { finished.send(probeTarget(id, target, budget)) }
        }.forEach { it.join() }
        finished.close()
        collector.join()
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
     * 探测单个通道（代理或官方直连）。
     *
     * [target] 已经是最终要请求的地址：代理是「代理 + 一个真实 release 地址」，
     * 直连则是原始 GitHub 样本地址；这样能顺带验证它真的会转发 GitHub 的内容。
     */
    private suspend fun probeTarget(
        id: String,
        target: String,
        timeoutMs: Long,
    ): ProxyHealth {
        val startedAt = System.currentTimeMillis()
        var reachable = false
        var message = ""
        try {
            val call = client.newCall(Request.Builder().url(target).head().build())
            val code = withTimeout(timeoutMs) { execute(call, timeoutMs).use { it.code } }
            // 2xx/3xx 都算活着：3xx 只是把人往源站或别的节点带，连通性本身没问题。
            reachable = code in 200..399
            if (!reachable) message = "HTTP $code"
        } catch (e: TimeoutCancellationException) {
            message = "timeout after $timeoutMs ms"
        } catch (e: CancellationException) {
            // 调用方取消（页面关了）要照常往外传，不能记成「这个代理不行」。
            throw e
        } catch (e: Exception) {
            message = e.message ?: e.javaClass.simpleName
        }
        val finishedAt = System.currentTimeMillis()
        return ProxyHealth(
            id = id,
            reachable = reachable,
            latencyMs = finishedAt - startedAt,
            checkedAt = finishedAt,
            message = message,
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

    /**
     * 阻塞执行，并把整次调用的上限压到 [timeoutMs]。
     *
     * `call.execute()` 不响应协程取消，光靠外面的 `withTimeout` 拦不住卡在 socket 上的线程；
     * 这里再给 OkHttp 自己的 callTimeout 设同一个值，两层同时到点，线程才真的能回来——
     * 否则一批探测里只要有一个黑洞地址，Dispatchers.IO 的线程就会被它占着。
     */
    private fun execute(call: Call, timeoutMs: Long): Response {
        runCatching { call.timeout().timeout(timeoutMs, TimeUnit.MILLISECONDS) }
            .onFailure { Log.w("ProxyProber", "设置 callTimeout 失败: " + it.message) }
        return call.execute()
    }

    internal companion object {
        /** 0 或负数的超时在 `withTimeout` 里等于「立刻失败」，没有诊断价值，兜到 1ms 起。 */
        private const val MIN_TIMEOUT_MS = 1L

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
