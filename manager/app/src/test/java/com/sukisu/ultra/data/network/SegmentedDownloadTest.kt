package com.sukisu.ultra.data.network

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.net.InetSocketAddress
import java.security.MessageDigest
import java.util.Collections
import java.util.concurrent.Executors

class SegmentedDownloadTest {

    @get:Rule
    val temp = TemporaryFolder()

    private lateinit var server: HttpServer
    private val client = OkHttpClient()
    private val executor = Executors.newFixedThreadPool(8)
    private val payload = ByteArray(5 * 1024 * 1024) { ((it * 31) % 251).toByte() }

    @Before
    fun start() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.executor = executor
        server.start()
    }

    @After
    fun stop() {
        server.stop(0)
        executor.shutdownNow()
    }

    private fun url(path: String): String = "http://127.0.0.1:${server.address.port}$path"

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun serveRange(path: String, body: ByteArray, ranges: MutableList<String> = Collections.synchronizedList(mutableListOf())) {
        server.createContext(path) { exchange ->
            try {
                val range = exchange.requestHeaders.getFirst("Range")
                ranges.add(range ?: "none")
                if (range != null && range.startsWith("bytes=")) {
                    val spec = range.removePrefix("bytes=")
                    val parts = spec.split("-")
                    val start = parts[0].toInt()
                    val end = if (parts.size > 1 && parts[1].isNotEmpty()) parts[1].toInt() else body.size - 1
                    val s = start.coerceIn(0, body.size - 1)
                    val e = end.coerceIn(s, body.size - 1)
                    val len = e - s + 1
                    exchange.responseHeaders.add("Content-Range", "bytes $s-$e/${body.size}")
                    exchange.sendResponseHeaders(206, len.toLong())
                    exchange.responseBody.write(body, s, len)
                } else {
                    exchange.sendResponseHeaders(200, body.size.toLong())
                    exchange.responseBody.write(body)
                }
            } catch (_: Exception) {
            } finally {
                exchange.close()
            }
        }
    }

    private fun request(
        candidates: List<String>,
        dest: File,
        taskKey: String = "task-${System.nanoTime()}",
        sha: String? = null,
        lowSpeedWindowMs: Long = 5_000,
        lowSpeedThreshold: Long = 50L * 1024,
        maxBytes: Long? = null,
        onChannel: (String, Boolean) -> Unit = { _, _ -> },
    ) = SegmentedDownloadRequest(
        taskKey = taskKey,
        cacheDir = temp.newFolder().also { /* each test keeps own cache */ },
        candidates = candidates,
        destination = dest,
        expectedSha256 = sha,
        maxBytes = maxBytes,
        threads = 4,
        lowSpeedThresholdBytesPerSec = lowSpeedThreshold,
        lowSpeedWindowMs = lowSpeedWindowMs,
        stallTimeoutMs = 3_000,
        maxAutoSwitches = 2,
        onChannel = onChannel,
    )

    @Test
    fun multiSegmentDownloadWithRangeAndChecksum() = runBlocking {
        val ranges = Collections.synchronizedList(mutableListOf<String>())
        serveRange("/a", payload, ranges)
        val dest = File(temp.newFolder(), "out.bin")
        val result = SegmentedDownload.download(
            request = request(listOf(url("/a")), dest, sha = sha256(payload)),
            clientFor = { client },
        )
        assertEquals(url("/a"), result.finalUrl)
        assertArrayEquals(payload, dest.readBytes())
        val dataRanges = ranges.filter { it != "bytes=0-0" }.toSet()
        assertTrue("expected multiple segment range requests, got $ranges", dataRanges.size >= 2)
    }

    @Test
    fun lowSpeedSwitchesToNextCandidateAutomatically() = runBlocking {
        val switched = mutableListOf<String>()
        // 慢线：每次只写 1KB，然后睡 150ms（约 6 KB/s），在 300ms 窗口内低于 50 KB/s。
        server.createContext("/slow") { exchange ->
            try {
                val body = payload
                val range = exchange.requestHeaders.getFirst("Range")
                if (range == "bytes=0-0") {
                    exchange.responseHeaders.add("Content-Range", "bytes 0-0/${body.size}")
                    exchange.sendResponseHeaders(206, 1)
                    exchange.responseBody.write(body, 0, 1)
                } else {
                    val spec = range!!.removePrefix("bytes=")
                    val start = spec.substringBefore("-").toInt()
                    val end = spec.substringAfter("-").toInt()
                    val len = end - start + 1
                    exchange.responseHeaders.add("Content-Range", "bytes $start-$end/${body.size}")
                    exchange.sendResponseHeaders(206, len.toLong())
                    var offset = start
                    while (offset <= end) {
                        val chunk = minOf(1024, end - offset + 1)
                        exchange.responseBody.write(body, offset, chunk)
                        exchange.responseBody.flush()
                        offset += chunk
                        Thread.sleep(150)
                    }
                }
            } catch (_: Exception) {
            } finally {
                exchange.close()
            }
        }
        serveRange("/fast", payload)
        val dest = File(temp.newFolder(), "out.bin")
        val result = SegmentedDownload.download(
            request = request(
                candidates = listOf(url("/slow"), url("/fast")),
                dest = dest,
                sha = sha256(payload),
                lowSpeedWindowMs = 300,
                lowSpeedThreshold = 50L * 1024,
                onChannel = { url, auto -> switched.add("$url|$auto") },
            ),
            clientFor = { client },
        )
        assertEquals(url("/fast"), result.finalUrl)
        assertEquals(1, result.automaticSwitches)
        assertTrue(switched.any { it == "${url("/fast")}|true" })
        assertArrayEquals(payload, dest.readBytes())
    }

    @Test
    fun checksumMismatchDiscardsAndFallsBackToNextCandidate() = runBlocking {
        val corrupted = payload.copyOf().also { it[1234] = (it[1234] + 1).toByte() }
        serveRange("/bad", corrupted)
        serveRange("/good", payload)
        val dest = File(temp.newFolder(), "out.bin")
        val result = SegmentedDownload.download(
            request = request(listOf(url("/bad"), url("/good")), dest, sha = sha256(payload)),
            clientFor = { client },
        )
        assertEquals(url("/good"), result.finalUrl)
        assertArrayEquals(payload, dest.readBytes())
    }

    @Test
    fun serverWithoutRangeSupportFallsBackToSingleStream() = runBlocking {
        val small = ByteArray(256 * 1024) { (it % 197).toByte() }
        server.createContext("/norange") { exchange ->
            try {
                exchange.sendResponseHeaders(200, small.size.toLong())
                exchange.responseBody.write(small)
            } finally {
                exchange.close()
            }
        }
        val dest = File(temp.newFolder(), "out.bin")
        val result = SegmentedDownload.download(
            request = request(listOf(url("/norange")), dest, sha = sha256(small)),
            clientFor = { client },
        )
        assertEquals(url("/norange"), result.finalUrl)
        assertArrayEquals(small, dest.readBytes())
    }

    @Test
    fun maxBytesIsEnforcedBeforeSegmenting() = runBlocking {
        serveRange("/big", payload)
        val dest = File(temp.newFolder(), "out.bin")
        var failed: Throwable? = null
        try {
            SegmentedDownload.download(
                request = request(listOf(url("/big")), dest, maxBytes = 1024L),
                clientFor = { client },
            )
        } catch (e: Throwable) {
            failed = e
        }
        assertTrue("expected DownloadLimitExceededException, got $failed", failed is DownloadLimitExceededException)
    }
}