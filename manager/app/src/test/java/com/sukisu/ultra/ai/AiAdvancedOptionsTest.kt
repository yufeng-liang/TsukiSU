package com.sukisu.ultra.ai

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiAdvancedOptionsTest {

    @Test
    fun blankInputUsesSafeDefaults() {
        val options = AiAdvancedOptions.parse("").getOrThrow()
        assertEquals(AiAdvancedOptions.DEFAULT, options)
    }

    @Test
    fun invalidJsonFailsClosed() {
        assertTrue(AiAdvancedOptions.parse("""{"maxOutputTokens": }""").isFailure)
        assertTrue(AiAdvancedOptions.parse("not json").isFailure)
    }

    @Test
    fun valuesAreClampedToSafeRanges() {
        val options = AiAdvancedOptions.parse(
            """
            {
              "maxOutputTokens": 999999,
              "topP": 4.0,
              "frequencyPenalty": -9.0,
              "presencePenalty": 9.0,
              "maxToolRounds": 0,
              "maxHistoryTurns": -1,
              "maxHistoryChars": 1,
              "connectTimeoutSeconds": 0,
              "readTimeoutSeconds": 99999,
              "writeTimeoutSeconds": 0,
              "callTimeoutSeconds": 99999,
              "retryCount": 99,
              "stop": ["a", "a", "  ", "b"]
            }
            """.trimIndent()
        ).getOrThrow()
        assertEquals(131_072, options.maxOutputTokens)
        assertEquals(1f, options.topP)
        assertEquals(-2f, options.frequencyPenalty)
        assertEquals(2f, options.presencePenalty)
        assertEquals(1, options.maxToolRounds)
        assertEquals(0, options.maxHistoryTurns)
        assertEquals(1_000, options.maxHistoryChars)
        assertEquals(1, options.connectTimeoutSeconds)
        assertEquals(3_600, options.readTimeoutSeconds)
        assertEquals(1, options.writeTimeoutSeconds)
        assertEquals(7_200, options.callTimeoutSeconds)
        assertEquals(5, options.retryCount)
        assertEquals(listOf("a", "b"), options.stop)
    }

    @Test
    fun unsafeHeadersAreDropped() {
        val options = AiAdvancedOptions.parse(
            """
            {
              "headers": {
                "X-Good": "ok",
                "Bad Header": "value",
                "X-Injection": "a\r\nb"
              }
            }
            """.trimIndent()
        ).getOrThrow()
        assertEquals(mapOf("X-Good" to "ok"), options.headers)
    }

    @Test
    fun exampleJsonRoundTrips() {
        val parsed = AiAdvancedOptions.parse(AiAdvancedOptions.exampleJson()).getOrThrow()
        assertEquals(AiAdvancedOptions.DEFAULT, parsed)
    }

    @Test
    fun advancedOptionsAreIgnoredWhileModeIsOff() {
        val config = AiConfig(
            advancedMode = false,
            advancedOptionsJson = """{"maxOutputTokens":128,"retryCount":5}""",
        )
        assertEquals(AiAdvancedOptions.DEFAULT, config.advancedOptions())
    }

    @Test
    fun advancedOptionsApplyOnlyWhileModeIsOn() {
        val config = AiConfig(
            advancedMode = true,
            advancedOptionsJson = """{"maxOutputTokens":128,"retryCount":5}""",
        )
        assertEquals(128, config.advancedOptions().maxOutputTokens)
        assertEquals(5, config.advancedOptions().retryCount)
    }

    @Test
    fun extraBodyIsPreserved() {
        val options = AiAdvancedOptions.parse(
            """{"extraBody":{"custom_flag":true,"nested":{"value":1}}}"""
        ).getOrThrow()
        assertEquals(JsonPrimitive(true), options.extraBody["custom_flag"])
        assertEquals(2, options.extraBody.size)
    }

    @Test
    fun defaultRetryCountIsOne() {
        // 普通用户也保留一次偶发抖动重试；高级模式可在 0-5 之间覆盖。
        assertEquals(1, AiAdvancedOptions.DEFAULT.retryCount)
    }

    @Test
    fun proxyIsNormalizedAndInvalidInputDropped() {
        val valid = AiAdvancedOptions.parse(
            """{"proxy":"http://127.0.0.1:7890"}"""
        ).getOrThrow()
        assertEquals("http://127.0.0.1:7890", valid.proxy)

        val bare = AiAdvancedOptions.parse(
            """{"proxy":"127.0.0.1:7890"}"""
        ).getOrThrow()
        assertEquals("http://127.0.0.1:7890", bare.proxy)

        val invalidScheme = AiAdvancedOptions.parse(
            """{"proxy":"ftp://127.0.0.1:7890"}"""
        ).getOrThrow()
        assertEquals("", invalidScheme.proxy)

        val invalidPort = AiAdvancedOptions.parse(
            """{"proxy":"127.0.0.1:abc"}"""
        ).getOrThrow()
        assertEquals("", invalidPort.proxy)
    }

    @Test
    fun extraCaPemRequiresCertificateMarkers() {
        val pem = "-----BEGIN CERTIFICATE-----\nAAAA\n-----END CERTIFICATE-----"
        val valid = AiAdvancedOptions.parse(
            """{"extraCaPem":"-----BEGIN CERTIFICATE-----\nAAAA\n-----END CERTIFICATE-----"}"""
        ).getOrThrow()
        assertEquals(pem, valid.extraCaPem)

        val invalid = AiAdvancedOptions.parse(
            """{"extraCaPem":"not a pem"}"""
        ).getOrThrow()
        assertEquals("", invalid.extraCaPem)
    }

    @Test
    fun proxyAndCaPemRoundTripThroughExampleJson() {
        val base = AiAdvancedOptions.DEFAULT.copy(
            proxy = "http://proxy.local:8080",
            extraCaPem = "-----BEGIN CERTIFICATE-----\nBBBB\n-----END CERTIFICATE-----",
        )
        val localJson = Json { ignoreUnknownKeys = false; encodeDefaults = true }
        val parsed = AiAdvancedOptions.parse(
            localJson.encodeToString(AiAdvancedOptions.serializer(), base)
        ).getOrThrow()
        assertEquals(base.proxy, parsed.proxy)
        assertEquals(base.extraCaPem, parsed.extraCaPem)
    }

    @Test
    fun proxyParserSupportsHostPortAndIpv6Literal() {
        val plain = AiAdvancedOptions.parseProxySpec("host:7890")
        requireNotNull(plain)
        assertEquals("http", plain.scheme)
        assertEquals("host", plain.host)
        assertEquals(7890, plain.port)

        val http = AiAdvancedOptions.parseProxySpec("http://proxy.local:7890")
        requireNotNull(http)
        assertEquals("http", http.scheme)
        assertEquals("proxy.local", http.host)

        val ipv6 = AiAdvancedOptions.parseProxySpec("[::1]:7890")
        requireNotNull(ipv6)
        assertEquals("::1", ipv6.host)
        assertEquals(7890, ipv6.port)

        val httpsIpv6 = AiAdvancedOptions.parseProxySpec("https://[fd00::1]:8080")
        requireNotNull(httpsIpv6)
        assertEquals("https", httpsIpv6.scheme)
        assertEquals("fd00::1", httpsIpv6.host)
        assertEquals(8080, httpsIpv6.port)
    }

    @Test
    fun proxyParserRejectsMalformedAddresses() {
        assertNull(AiAdvancedOptions.parseProxySpec("host"))
        assertNull(AiAdvancedOptions.parseProxySpec("host:99999"))
        assertNull(AiAdvancedOptions.parseProxySpec("ftp://host:7890"))
        assertNull(AiAdvancedOptions.parseProxySpec("[::1"))
        assertNull(AiAdvancedOptions.parseProxySpec(""))
    }

    @Test
    fun ipv6ProxyIsNormalizedWithBrackets() {
        val options = AiAdvancedOptions.parse(
            """{"proxy":"[::1]:7890"}"""
        ).getOrThrow()
        assertEquals("http://[::1]:7890", options.proxy)
    }
}
