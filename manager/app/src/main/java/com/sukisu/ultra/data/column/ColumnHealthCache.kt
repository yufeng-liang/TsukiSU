package com.sukisu.ultra.data.column

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * 设备初检结果的进程级缓存。
 *
 * 专栏页（专题列表）和专题向导是两个页面、两个 ViewModel：以前每点进一个专题都要重跑
 * 一轮 root 探针，卡片先出骨架、再跳成数字，来回三次就是三次闪。这里把「刚扫完的结果」
 * 放在进程里共享——专栏页进来先预热，专题页首帧直接拿缓存画，之后再静默复核一遍。
 *
 * 缓存只在内存里，不落盘：体检结果描述的是「此刻的设备」，重启或刷机后不应该被旧值骗。
 * 有效期取 [FRESH_WINDOW_MS]：刚好覆盖「专栏页 → 点进专题」这段导航，又不至于让
 * 用户改完设置再进来还看到旧结论。
 */
object ColumnHealthCache {

    /** 多久之内算「还新鲜」，可以不再重复跑探针。 */
    const val FRESH_WINDOW_MS = 30_000L

    private val mutex = Mutex()

    @Volatile
    private var cached: ColumnHealthReport? = null

    @Volatile
    private var cachedAtMs: Long = 0L

    private fun isFresh(now: Long): Boolean = cached != null && now - cachedAtMs <= FRESH_WINDOW_MS

    /**
     * 最近一次结果，仅在有效期内返回；过期返回 null，让首帧走骨架而不是把旧结论画上去。
     * 专题页首帧用它决定「要不要出骨架」。
     */
    fun peek(): ColumnHealthReport? {
        val now = System.currentTimeMillis()
        return if (isFresh(now)) cached else null
    }

    /** 丢弃缓存：向导执行完步骤、设备状态可能已经变了，下次进专题必须重扫。 */
    fun invalidate() {
        cached = null
        cachedAtMs = 0L
    }

    /**
     * 取一份体检报告。
     *
     * @param force true = 无视新鲜度立刻重扫（向导里的静默复核用）
     * @return 扫描失败且没有旧值时返回 null，调用方保持原样即可
     */
    suspend fun load(
        runner: ColumnSelfCheckRunner = ColumnSelfCheckRunnerImpl(),
        force: Boolean = false,
    ): ColumnHealthReport? = mutex.withLock {
        val current = cached
        if (!force && current != null && System.currentTimeMillis() - cachedAtMs <= FRESH_WINDOW_MS) {
            // 并发调用在这里排队：第二个直接拿第一个刚写完的结果，不会重复跑十几次 root 命令。
            return@withLock current
        }
        try {
            val results = runner.check(ColumnCheckIds.ALL)
            val report = buildColumnHealthReport(ColumnCheckIds.ALL, results)
            cached = report
            cachedAtMs = System.currentTimeMillis()
            report
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            // 探针失败就保持现状：宁可让界面停在旧值，也不要把「未知」画成「全部未通过」。
            current
        }
    }
}