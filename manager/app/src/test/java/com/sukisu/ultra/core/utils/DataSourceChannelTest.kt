package com.sukisu.ultra.core.utils

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.InetSocketAddress

/** fetchTotalSize 的 Range 探测：206 缺 Content-Range 必须失败关闭，不能把分片长度当总大小。 */
class DataSourceChannelTest {

    private var server: HttpServer? = null

    @After
    fun tearDown() {
        server?.stop(0)
    }

    private fun startServer(handler: (HttpExchange) -> Unit): String {
        val created = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server = created
        created.createContext("/file") { exchange -> handler(exchange) }
        created.start()
        return "http://127.0.0.1:${created.address.port}/file"
    }

    @Test
    fun partialContentWithoutContentRangeFailsClosed() {
        val url = startServer { exchange ->
            try {
                exchange.responseHeaders.add("Content-Type", "application/octet-stream")
                exchange.sendResponseHeaders(206, 1)
                exchange.responseBody.use { it.write(0x42) }
            } finally {
                exchange.close()
            }
        }

        val error = assertThrows(IOException::class.java) {
            DataSourceChannel(OkHttpClient(), url)
        }
        assertTrue("missing Content-Range -> ${error.message}", error.message.orEmpty().contains("Content-Range"))
    }

    @Test
    fun partialContentWithContentRangeUsesTotalSize() {
        val url = startServer { exchange ->
            try {
                exchange.responseHeaders.add("Content-Type", "application/octet-stream")
                exchange.responseHeaders.add("Content-Range", "bytes 0-0/1234")
                exchange.sendResponseHeaders(206, 1)
                exchange.responseBody.use { it.write(0x42) }
            } finally {
                exchange.close()
            }
        }

        DataSourceChannel(OkHttpClient(), url).use { channel ->
            assertEquals(1234L, channel.size())
        }
    }
}