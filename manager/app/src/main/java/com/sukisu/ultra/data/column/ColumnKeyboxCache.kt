package com.sukisu.ultra.data.column

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.coroutines.cancellation.CancellationException

/**
 * 密钥材料（keybox.xml）的进程级缓存。
 *
 * 专栏页和专题向导是两个页面：以前只有进了需要密钥的专题才开始联网拉 keybox，拉到之前
 * 「需要密钥材料」那张卡会先闪一下、拉完又自己消失，像 bug 一样。这里让专栏页先预热一份，
 * 专题向导首帧就能直接拿到，卡片根本不会出现。
 *
 * 只放在内存里，不落盘：keybox 是「来源随时可能被吊销」的凭据，不该被长期留在缓存目录里，
 * 也不该被当成用户资产。有效期取 [FRESH_WINDOW_MS]：覆盖「专栏页 → 点进专题 → 来回换专题」这段
 * 浏览过程，同时保证用户过一会儿再来会重新取一份。
 */
object ColumnKeyboxCache {

    /** 多久之内算「还新鲜」，可以不再重复联网。 */
    const val FRESH_WINDOW_MS = 10 * 60_000L

    private val mutex = Mutex()

    @Volatile
    private var cached: String? = null

    @Volatile
    private var cachedAtMs: Long = 0L

    private fun isFresh(now: Long): Boolean = cached != null && now - cachedAtMs <= FRESH_WINDOW_MS

    /** 最近一次拿到的正文，仅在有效期内返回；过期返回 null，让首帧走选文件卡片而不是旧凭据。 */
    fun peek(): String? {
        val now = System.currentTimeMillis()
        return if (isFresh(now)) cached else null
    }

    /** 丢弃缓存：用户刚换过密钥材料或写到设备上之后，下次该重新取。 */
    fun invalidate() {
        cached = null
        cachedAtMs = 0L
    }

    /**
     * 取一份可用的密钥材料。
     *
     * 网络失败但手里还有一份仍在有效期内的旧值时先兜底：用户不该因为一次断网就被要求自己
     * 去找文件；过期旧值不再返回，避免把可能已被吊销的材料继续往下传。手里什么都没有才
     * 返回 failure。
     *
     * @param force true = 无视新鲜度立刻重取
     */
    suspend fun load(
        fetcher: ColumnKeyboxFetcher = ColumnKeyboxFetcher(),
        force: Boolean = false,
    ): Result<String> = mutex.withLock {
        val current = cached
        if (!force && current != null && System.currentTimeMillis() - cachedAtMs <= FRESH_WINDOW_MS) {
            // 并发调用在这里排队：专栏页还在拉的时候点进专题，直接等它那一份结果。
            return@withLock Result.success(current)
        }
        try {
            val content = fetcher.fetchAuto().getOrThrow()
            cached = content
            cachedAtMs = System.currentTimeMillis()
            Result.success(content)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            // 断网兜底：手里还有一份仍在有效期内的旧凭据就先用着；过期旧值不再喂给下一步，
            // 避免把一份可能已被吊销的材料继续往下传。
            val now = System.currentTimeMillis()
            if (current != null && now - cachedAtMs <= FRESH_WINDOW_MS) Result.success(current)
            else Result.failure(error)
        }
    }
}