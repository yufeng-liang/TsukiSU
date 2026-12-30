package com.sukisu.ultra.data.proxy

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 代理测速结果的排序与展示测试（纯函数，不碰网络）。
 *
 * 排序规则：可达优先 → 有实测速度优先 → 速度高到低 → 延迟低到高；不可达/未测垫底。
 */
class ProxyHealthRankingTest {

    private fun health(
        id: String,
        reachable: Boolean = true,
        latencyMs: Long = 100L,
        speed: Long = 0L,
    ) = ProxyHealth(
        id = id,
        reachable = reachable,
        latencyMs = latencyMs,
        checkedAt = 0L,
        downloadBytesPerSec = speed,
    )

    @Test
    fun fasterDownloadWinsEvenWithHigherLatency() {
        val fastHighLatency = health("fast", latencyMs = 800L, speed = 2_000_000L)
        val slowLowLatency = health("slow", latencyMs = 50L, speed = 100_000L)

        val sorted = listOf(slowLowLatency, fastHighLatency)
            .sortedWith { a, b -> compareProxyHealthBySpeed(a, b) }

        assertEquals(listOf("fast", "slow"), sorted.map { it.id })
    }

    @Test
    fun measuredSpeedBeatsUnknownSpeedThenLatencyBreaksTie() {
        val a = health("a", latencyMs = 600L, speed = 0L)
        val b = health("b", latencyMs = 80L, speed = 0L)
        val c = health("c", latencyMs = 900L, speed = 50_000L)

        val sorted = listOf(a, b, c).sortedWith { x, y -> compareProxyHealthBySpeed(x, y) }

        assertEquals(listOf("c", "b", "a"), sorted.map { it.id })
    }

    @Test
    fun unreachableAlwaysLastEvenIfItHasSpeedValue() {
        val dead = health("dead", reachable = false, latencyMs = 1L, speed = 9_999_999L)
        val aliveNoSpeed = health("alive", latencyMs = 5_000L, speed = 0L)
        val alive = health("alive-fast", latencyMs = 5_000L, speed = 10_000L)

        val sorted = listOf(dead, aliveNoSpeed, alive)
            .sortedWith { x, y -> compareProxyHealthBySpeed(x, y) }

        assertEquals(listOf("alive-fast", "alive", "dead"), sorted.map { it.id })
    }

    @Test
    fun rankKeepsOnlyReachableChannelsInSpeedOrder() {
        val ranked = rankProxyIdsBySpeed(
            listOf(
                health(DIRECT_ID, reachable = false),
                health("slow", latencyMs = 30L, speed = 30_000L),
                health("fast", latencyMs = 500L, speed = 500_000L),
            ),
        )

        assertEquals(listOf("fast", "slow"), ranked)
    }

    @Test
    fun formatProxySpeedUsesReadableUnits() {
        assertEquals("0 B/s", formatProxySpeed(0L))
        assertEquals("512 B/s", formatProxySpeed(512L))
        assertEquals("1.5 KB/s", formatProxySpeed(1_536L))
        assertEquals("120 KB/s", formatProxySpeed(122_880L))
        assertEquals("2.0 MB/s", formatProxySpeed(2L * 1024L * 1024L))
        assertEquals("1.50 GB/s", formatProxySpeed(1536L * 1024L * 1024L))
    }
}