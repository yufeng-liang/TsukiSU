package com.sukisu.ultra.ai

import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 各搜索服务商响应解析的回归测试，不依赖真实网络。 */
class AiWebSearchTest {

    private fun success(outcome: ProviderOutcome): List<SearchResult> {
        assertTrue("expected success but was $outcome", outcome is ProviderOutcome.Success)
        return (outcome as ProviderOutcome.Success).results
    }

    private fun failure(outcome: ProviderOutcome): String {
        assertTrue("expected failure but was $outcome", outcome is ProviderOutcome.Failure)
        return (outcome as ProviderOutcome.Failure).message
    }

    @Test
    fun firecrawlParsesDataArrayAndFallsBackToMarkdown() {
        val results = success(
            AiWebSearch.parseFirecrawlResponse(
                """
                {"data":[
                  {"title":"Alpha","url":"https://a.example","description":"desc"},
                  {"url":"https://b.example","markdown":"body"},
                  {"title":"no url"}
                ]}
                """.trimIndent(),
            ),
        )
        assertEquals(listOf("https://a.example", "https://b.example"), results.map { it.url })
        assertEquals("desc", results[0].snippet)
        assertEquals("body", results[1].snippet)
        assertEquals("https://b.example", results[1].title)
    }

    @Test
    fun anySearchParsesNestedResultsAndBusinessError() {
        val results = success(
            AiWebSearch.parseAnySearchResponse(
                """{"code":0,"data":{"results":[{"title":"T","url":"https://x.example","content":"C"}]}}""",
            ),
        )
        assertEquals(1, results.size)
        assertEquals("C", results[0].snippet)

        val message = failure(
            AiWebSearch.parseAnySearchResponse("""{"code":401,"message":"bad key"}"""),
        )
        assertEquals("服务返回错误：bad key", message)
    }

    @Test
    fun tavilyParsesResults() {
        val results = success(
            AiWebSearch.parseTavilyResponse(
                """{"results":[{"title":"Tavily","url":"https://t.example","content":"body"}]}""",
            ),
        )
        assertEquals("Tavily", results.single().title)
        assertEquals("body", results.single().snippet)
    }

    @Test
    fun yuanbaoParsesDoubleEncodedPages() {
        val body = """
            {"Response":{"Pages":[
              "{\"title\":\"Yuanbao\",\"url\":\"https://y.example\",\"passage\":\"p\"}"
            ]}}
        """.trimIndent()
        val results = success(AiWebSearch.parseYuanbaoResponse(body))
        assertEquals("Yuanbao", results.single().title)
        assertEquals("p", results.single().snippet)
    }

    @Test
    fun formatResultsDeduplicatesByNormalizedUrl() {
        val results = listOf(
            SearchResult("A", "https://a.example/x", "s1"),
            // 仅尾部斜杠 / 路径大小写差异视为同一链接，合并并保留首次标题摘要。
            SearchResult("A dup", "https://a.example/x/", "s2"),
            SearchResult("B", "https://b.example/y", "s3"),
        )
        val out = AiWebSearch.formatResults(results)
        assertEquals(1, out.split("https://a.example").size - 1)
        assertTrue(out.contains("https://b.example/y"))
        assertTrue(out.contains("s1"))
    }

    @Test
    fun malformedResponseReturnsReadableFailure() {
        assertEquals("响应无法解析为 JSON", failure(AiWebSearch.parseTavilyResponse("oops")))
        assertEquals(
            "响应格式异常：未找到结果列表",
            failure(AiWebSearch.parseFirecrawlResponse("""{"data":null}""")),
        )
    }

    @Test
    fun scrapeRejectsLoopbackUrlBeforeCallingThirdParty() = runBlocking {
        val outcome = AiWebSearch.fetchPage(
            "http://127.0.0.1:8080/admin",
            AiSearchProvider.FIRECRAWL,
            "",
            1000,
        )
        assertTrue(outcome is PageOutcome.Failure)
        val message = (outcome as PageOutcome.Failure).message
        assertTrue(message.startsWith("拒绝访问内网地址"))
    }

    @Test
    fun searchErrorTranslationHidesInternalDetails() {
        assertEquals("请求超时", SocketTimeoutException().readableSearchError())
        assertEquals("网络不可用：无法解析服务地址", UnknownHostException().readableSearchError())
        assertEquals("网络不可用：连接失败", ConnectException().readableSearchError())
        // 中断类异常按新口径固定文案，不再透出原始 message；仅消息含 timeout 时归到超时。
        assertEquals("请求被中断", InterruptedIOException("stream interrupted").readableSearchError())
        assertEquals("请求超时", InterruptedIOException("read timeout").readableSearchError())
        // 未分类异常的内部路径/主机名等细节不回给模型/用户，只进日志。
        val generic = Exception("internal path /root/secret config").readableSearchError()
        assertEquals("网络请求失败", generic)
        assertFalse(generic.contains("secret"))
        // SSRF 守卫抛出的地址提示是面向用户的安全文案，原样保留。
        assertEquals(
            "拒绝访问内网地址: 127.0.0.1",
            IllegalArgumentException("拒绝访问内网地址: 127.0.0.1").readableSearchError(),
        )
    }
}
