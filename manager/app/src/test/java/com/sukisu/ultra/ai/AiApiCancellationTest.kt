package com.sukisu.ultra.ai

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 流式请求取消的回归测试。
 *
 * 旧实现用 `Job.invokeOnCompletion { call.cancel() }` 挂取消回调：协程体还阻塞在
 * `readUtf8Line()` 里时该回调根本不会触发，于是点停止后请求不断、模型继续输出并写进
 * 已停止的消息。这里用本地 SSE 服务模拟「吐了首段就长时间不回包」，取消后要求协程
 * 在短时间内真正结束，并且不再收到任何增量。
 */
class AiApiCancellationTest {

    private var server: HttpServer? = null
    private val releaseServer = CountDownLatch(1)

    @After
    fun tearDown() {
        releaseServer.countDown()
        server?.stop(0)
        server = null
    }

    @Test
    fun cancellingBlockedStreamingReadFinishesPromptlyAndStopsDeltas() = runBlocking {
        val firstSent = CountDownLatch(1)
        val http = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        http.createContext("/") { exchange ->
            try {
                exchange.responseHeaders.add("Content-Type", "text/event-stream")
                exchange.sendResponseHeaders(200, 0)
                val out = exchange.responseBody
                out.write(
                    "data: {\"choices\":[{\"delta\":{\"content\":\"first\"}}]}\n\n"
                        .toByteArray(Charsets.UTF_8),
                )
                out.flush()
                firstSent.countDown()
                // 模拟模型长思考 / 网关攒包：只发首段，然后一直不回包也不关连接。
                releaseServer.await(10, TimeUnit.SECONDS)
                runCatching { out.close() }
            } catch (_: Throwable) {
                // 客户端主动断开后服务端写/等失败属于预期。
            }
        }
        http.start()
        server = http

        val deltas = AtomicInteger(0)
        val job = launch(Dispatchers.IO) {
            runCatching {
                AiApiClient.complete(
                    config = AiConfig(
                        endpoint = "http://127.0.0.1:${http.address.port}",
                        model = "test-model",
                        format = AiProviderFormat.OPENAI,
                        streaming = true,
                    ),
                    messages = listOf(AiApiMessage("user", "hi")),
                    onDelta = { deltas.incrementAndGet() },
                )
            }
        }
        try {
            assertTrue("首段 SSE 未发出", firstSent.await(5, TimeUnit.SECONDS))
            // 等首段已经交付给 onDelta，确保此时确实阻塞在下一行 readUtf8Line() 上。
            withTimeout(5_000) {
                while (deltas.get() == 0) yield()
            }

            val startedAt = System.nanoTime()
            withTimeout(2_000) { job.cancelAndJoin() }
            val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAt)
            assertTrue("取消耗时过长：${elapsedMs}ms", elapsedMs < 1_500)

            Thread.sleep(200)
            assertEquals("取消后不应再收到增量", 1, deltas.get())
        } finally {
            releaseServer.countDown()
        }
    }
}