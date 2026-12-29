package com.sukisu.ultra.data.network

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicInteger

class ResumableDownloadTest {

    @get:Rule
    val temp = TemporaryFolder()

    private lateinit var server: HttpServer
    private val client = OkHttpClient()
    private val payload = ByteArray(256) { (it % 251).toByte() }

    @Before
    fun start() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.start()
    }

    @After
    fun stop() = server.stop(0)

    private fun url(path: String = "/file"): String =
        "http://127.0.0.1:${server.address.port}$path"

    private fun serve(handler: (HttpExchange) -> Unit) {
        server.createContext("/file") { exchange ->
            try {
                handler(exchange)
            } finally {
                exchange.close()
            }
        }
    }

    private fun part(): java.io.File = temp.newFolder("part").let { file ->
        java.io.File(file, "download.part")
    }

    @Test
    fun resumesWithRangeWhenServerReturns206() = runBlocking {
        val part = part().apply { writeBytes(payload.copyOfRange(0, 100)) }
        var seenRange: String? = null
        serve { exchange ->
            seenRange = exchange.requestHeaders.getFirst("Range")
            exchange.responseHeaders.add("ETag", "\"v1\"")
            exchange.responseHeaders.add("Content-Range", "bytes 100-255/256")
            exchange.sendResponseHeaders(206, (payload.size - 100).toLong())
            exchange.responseBody.write(payload, 100, payload.size - 100)
        }

        val result = ResumableDownload.downloadToPart(
            client = client,
            partFile = part,
            requestBuilder = { Request.Builder().url(url()).build() },
        )

        assertEquals("bytes=100-", seenRange)
        assertEquals(100L, result.resumedFrom)
        assertEquals(256L, result.totalBytes)
        assertArrayEquals(payload, part.readBytes())
    }

    @Test
    fun restartsFromZeroWhenServerIgnoresRange() = runBlocking {
        val part = part().apply { writeBytes(payload.copyOfRange(0, 100)) }
        serve { exchange ->
            assertEquals("bytes=100-", exchange.requestHeaders.getFirst("Range"))
            exchange.sendResponseHeaders(200, payload.size.toLong())
            exchange.responseBody.write(payload)
        }

        val result = ResumableDownload.downloadToPart(
            client = client,
            partFile = part,
            requestBuilder = { Request.Builder().url(url()).build() },
        )

        assertEquals(0L, result.resumedFrom)
        assertEquals(256L, result.totalBytes)
        assertArrayEquals(payload, part.readBytes())
    }

    @Test
    fun retriesFromZeroAfter416() = runBlocking {
        val part = part().apply { writeBytes(ByteArray(300) { 1 }) }
        val calls = AtomicInteger(0)
        serve { exchange ->
            val range = exchange.requestHeaders.getFirst("Range")
            if (range != null) {
                exchange.responseHeaders.add("Content-Range", "bytes */256")
                exchange.sendResponseHeaders(416, -1)
            } else {
                calls.incrementAndGet()
                exchange.sendResponseHeaders(200, payload.size.toLong())
                exchange.responseBody.write(payload)
            }
        }

        val result = ResumableDownload.downloadToPart(
            client = client,
            partFile = part,
            requestBuilder = { Request.Builder().url(url()).build() },
        )

        assertEquals(1, calls.get())
        assertEquals(0L, result.resumedFrom)
        assertArrayEquals(payload, part.readBytes())
    }

    @Test
    fun keepsPartialAndValidatorAfterTruncatedResponse() = runBlocking {
        val part = part()
        val calls = AtomicInteger(0)
        serve { exchange ->
            when (calls.incrementAndGet()) {
                1 -> {
                    exchange.responseHeaders.add("ETag", "\"v1\"")
                    exchange.sendResponseHeaders(200, payload.size.toLong())
                    exchange.responseBody.write(payload, 0, 50)
                }
                2 -> {
                    assertEquals("bytes=50-", exchange.requestHeaders.getFirst("Range"))
                    assertEquals("\"v1\"", exchange.requestHeaders.getFirst("If-Range"))
                    exchange.responseHeaders.add("ETag", "\"v1\"")
                    exchange.responseHeaders.add("Content-Range", "bytes 50-255/256")
                    exchange.sendResponseHeaders(206, (payload.size - 50).toLong())
                    exchange.responseBody.write(payload, 50, payload.size - 50)
                }
                else -> error("unexpected call")
            }
        }

        var failed = false
        try {
            ResumableDownload.downloadToPart(
                client = client,
                partFile = part,
                requestBuilder = { Request.Builder().url(url()).build() },
            )
        } catch (_: IOException) {
            failed = true
        }
        assertTrue(failed)
        assertEquals(50, part.length().toInt())
        val meta = java.io.File(part.parentFile, part.name + ".meta")
        assertTrue(meta.isFile)

        val result = ResumableDownload.downloadToPart(
            client = client,
            partFile = part,
            requestBuilder = { Request.Builder().url(url()).build() },
        )
        assertEquals(50L, result.resumedFrom)
        assertArrayEquals(payload, part.readBytes())
        assertFalse(meta.exists())
    }

    @Test
    fun beforeWriteSeesRemainingBytesAndFailureLeavesPartUntouched() = runBlocking {
        val original = payload.copyOfRange(0, 100)
        val part = part().apply { writeBytes(original) }
        serve { exchange ->
            exchange.responseHeaders.add("Content-Range", "bytes 100-255/256")
            exchange.sendResponseHeaders(206, 0)
        }
        var seenTotal = -1L
        var seenRemaining = -1L
        var failed = false
        try {
            ResumableDownload.downloadToPart(
                client = client,
                partFile = part,
                requestBuilder = { Request.Builder().url(url()).build() },
                beforeWrite = { total, remaining ->
                    seenTotal = total
                    seenRemaining = remaining
                    throw IOException("no space")
                },
            )
        } catch (_: IOException) {
            failed = true
        }

        assertTrue(failed)
        assertEquals(256L, seenTotal)
        assertEquals(156L, seenRemaining)
        assertArrayEquals(original, part.readBytes())
        assertFalse(java.io.File(part.parentFile, part.name + ".meta").exists())
    }

    @Test
    fun deletesPartAndThrowsWhenExceedingLimit() = runBlocking {
        val part = part().apply { writeBytes(payload.copyOfRange(0, 10)) }
        serve { exchange ->
            exchange.responseHeaders.add("Content-Range", "bytes 10-255/256")
            exchange.sendResponseHeaders(206, (payload.size - 10).toLong())
            exchange.responseBody.write(payload, 10, payload.size - 10)
        }

        var failed = false
        try {
            ResumableDownload.downloadToPart(
                client = client,
                partFile = part,
                maxBytes = 128,
                requestBuilder = { Request.Builder().url(url()).build() },
            )
        } catch (_: DownloadLimitExceededException) {
            failed = true
        }
        assertTrue(failed)
        assertFalse(part.exists())
    }

    @Test
    fun partFileKeyIsStableAndCleanupOnlyRemovesStaleResumeFiles() {
        val dir = temp.newFolder("resume")
        val a1 = ResumableDownload.partFile(dir, "https://example.com/a")
        val a2 = ResumableDownload.partFile(dir, "https://example.com/a")
        val b = ResumableDownload.partFile(dir, "https://example.com/b")
        assertEquals(a1.absolutePath, a2.absolutePath)
        assertTrue(a1.name != b.name)

        val oldPart = a1.apply { writeText("x") }
        val oldMeta = java.io.File(dir, oldPart.name + ".meta").apply { writeText("v") }
        val fresh = b.apply { writeText("y") }
        val unrelated = java.io.File(dir, "notes.txt").apply { writeText("keep") }
        val now = System.currentTimeMillis()
        assertTrue(oldPart.setLastModified(now - 10_000))
        assertTrue(oldMeta.setLastModified(now - 10_000))
        assertTrue(unrelated.setLastModified(now - 10_000))

        ResumableDownload.cleanupStale(dir, 5_000, now)
        assertFalse(oldPart.exists())
        assertFalse(oldMeta.exists())
        assertTrue(fresh.exists())
        assertTrue(unrelated.exists())
    }
}
