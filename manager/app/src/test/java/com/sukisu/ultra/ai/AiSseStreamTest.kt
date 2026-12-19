package com.sukisu.ultra.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SSE（Server-Sent Events）缓冲解析的纯 JVM 回归测试。
 *
 * 只覆盖 [AiApiClient.SseAccumulator] 与 [AiApiClient.SseFaults] 这两个 internal 可访问符号，
 * 不发起真实网络请求；分块 JSON 解析等私有逻辑由现有 HTTP 端到端测试覆盖。
 */
class AiSseStreamTest {

    private fun feed(accumulator: AiApiClient.SseAccumulator, vararg lines: String): MutableList<String> {
        val events = mutableListOf<String>()
        lines.forEach { accumulator.feed(it, events::add) }
        return events
    }

    @Test
    fun multipleDataLinesAreJoinedWithNewline() {
        val accumulator = AiApiClient.SseAccumulator()
        val events = feed(
            accumulator,
            "data: first",
            "data: second",
            "",
        )
        assertEquals(listOf("first\nsecond"), events)
    }

    @Test
    fun commentLinesAreIgnoredAndEmitNothing() {
        val accumulator = AiApiClient.SseAccumulator()
        val events = feed(
            accumulator,
            ": this is a comment",
            ":another comment without leading space",
            "data: payload",
            "",
        )
        assertEquals(listOf("payload"), events)
    }

    @Test
    fun eventAndIdLinesDoNotPolluteDataBuffer() {
        val accumulator = AiApiClient.SseAccumulator()
        val events = feed(
            accumulator,
            "event: content_block_delta",
            "id: 42",
            "data: a",
            "data: b",
            "",
        )
        // event:/id: 行不写入 data 缓冲，合并结果仍只来自两条 data: 行。
        assertEquals(listOf("a\nb"), events)
    }

    @Test
    fun blankLineDispatchesEachEventSeparately() {
        val accumulator = AiApiClient.SseAccumulator()
        val events = feed(
            accumulator,
            "data: first",
            "",
            "data: second",
            "",
        )
        assertEquals(listOf("first", "second"), events)
    }

    @Test
    fun unknownFieldLineAloneEmitsNoEvent() {
        val accumulator = AiApiClient.SseAccumulator()
        val events = feed(
            accumulator,
            "retry: 1000",
            "unknown-field: something",
            "",
        )
        assertTrue(events.isEmpty())
    }

    @Test
    fun dataLineWithoutColonSpaceKeepsRawPayload() {
        val accumulator = AiApiClient.SseAccumulator()
        val events = feed(
            accumulator,
            "data:{\"choices\":[{\"delta\":{\"content\":\"x\"}}]}",
            "",
        )
        assertEquals(listOf("{\"choices\":[{\"delta\":{\"content\":\"x\"}}]}"), events)
    }

    @Test
    fun emptyDataValueEmitsEmptyPayload() {
        val accumulator = AiApiClient.SseAccumulator()
        val events = feed(accumulator, "data:", "")
        // data: 为空串时仍派发一条空 payload，而不是静默跳过。
        assertEquals(listOf(""), events)
    }

    @Test
    fun trailingDataWithoutBlankLineIsBufferedUntilBlankLine() {
        val accumulator = AiApiClient.SseAccumulator()
        val events = feed(
            accumulator,
            "data: first-half",
            "data: second-half",
        )
        // 没有结尾空行时，残留缓冲不会自行派发。
        assertTrue(events.isEmpty())

        // 随后补一个空行，缓冲才被冲刷成一条事件。
        val afterFlush = feed(accumulator, "")
        assertEquals(listOf("first-half\nsecond-half"), afterFlush)
    }

    @Test
    fun trailingDataWithoutBlankLineDoesNotDispatchOnItsOwn() {
        val accumulator = AiApiClient.SseAccumulator()
        val events = feed(
            accumulator,
            "data: truncated-body",
        )
        // 现行实现：流截断（无结尾空行）时，最后一条未闭合事件被留在缓冲里丢弃。
        assertTrue(events.isEmpty())
    }

    @Test
    fun faultsCountBadFramesWithoutThrowing() {
        val faults = AiApiClient.SseFaults()
        // 坏帧 / 非 JSON 帧只计数，record 本身不抛异常。
        faults.record("not-json")
        faults.record("{\"broken\":")
        assertEquals(2, faults.count)
    }

    @Test
    fun faultsCountIsIndependentPerInstance() {
        val first = AiApiClient.SseFaults()
        val second = AiApiClient.SseFaults()
        first.record("bad")
        assertEquals(1, first.count)
        assertEquals(0, second.count)
    }
}
