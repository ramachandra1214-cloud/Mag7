package com.mag7pulse.tracker

import com.mag7pulse.tracker.alpaca.AlpacaApiException
import com.mag7pulse.tracker.alpaca.AlpacaClient
import com.mag7pulse.tracker.alpaca.AlpacaCredentials
import com.mag7pulse.tracker.alpaca.AlpacaFeed
import com.mag7pulse.tracker.alpaca.AlpacaHttpResponse
import com.mag7pulse.tracker.alpaca.AlpacaHttpTransport
import com.mag7pulse.tracker.alpaca.AlpacaProvider
import com.mag7pulse.tracker.alpaca.AlpacaTimeframe
import com.mag7pulse.tracker.analysis.Timeframe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.URLDecoder
import java.time.Instant

class AlpacaClientTest {
    private class FakeTransport : AlpacaHttpTransport {
        val urls = mutableListOf<String>()
        val headers = mutableListOf<Map<String, String>>()
        var response = AlpacaHttpResponse(200, "{}")
        override fun execute(url: String, headers: Map<String, String>): AlpacaHttpResponse {
            urls += url
            this.headers += headers
            return response
        }
    }

    private val transport = FakeTransport()
    private val client = AlpacaClient("https://data.test", { AlpacaCredentials("PKTEST1234", "SECRET") }, transport)
    private val provider = AlpacaProvider(client)

    private fun queryParam(url: String, name: String): String? = url.substringAfter('?', "")
        .split("&")
        .map { it.split("=", limit = 2) }
        .firstOrNull { it.size == 2 && it[0] == name }
        ?.get(1)
        ?.let { URLDecoder.decode(it, "UTF-8") }

    @Test fun parsesBarsAndKeepsFeedSeparate() {
        transport.response = AlpacaHttpResponse(
            200,
            """{"bars":{"AAPL":[{"t":"2026-12-09T15:30:00Z","o":100,"h":101,"l":99,"c":100.5,"v":1234}]},"next_page_token":null}""",
        )
        val now = Instant.parse("2026-12-09T16:00:00Z").toEpochMilli()
        val iex = provider.fetchIexIntraday(listOf("AAPL"), now - 60 * 60_000L, now)
        assertEquals(1, iex.series.getValue("AAPL").candles.size)
        assertEquals("iex", queryParam(transport.urls.last(), "feed"))
        assertTrue(iex.feed.label.contains("IEX"))

        transport.response = AlpacaHttpResponse(
            200,
            """{"bars":{"AAPL":[{"t":"2026-12-09T15:30:00Z","o":100,"h":101,"l":99,"c":100.5,"v":1234}]}}""",
        )
        val sip = provider.fetchSipHistory(listOf("AAPL"), Timeframe.M5, now - 24 * 60 * 60_000L, now, now)
        assertEquals("sip", queryParam(transport.urls.last(), "feed"))
        assertTrue(sip.feed.label.contains("SIP"))
        assertFalse(iex.feed.label == sip.feed.label)
    }

    @Test fun sipEndRespectsFifteenMinuteDelay() {
        transport.response = AlpacaHttpResponse(200, """{"bars":{}}""")
        val now = Instant.parse("2026-12-09T16:00:00Z").toEpochMilli()
        provider.fetchSipHistory(listOf("AAPL"), Timeframe.M5, now - 24 * 60 * 60_000L, now, now)
        val end = Instant.parse(queryParam(transport.urls.last(), "end")).toEpochMilli()
        assertTrue(end <= now - 15 * 60_000L)
    }

    @Test fun eachSymbolIsVerifiedIndependently() {
        transport.response = AlpacaHttpResponse(
            200,
            """{"bars":{"AAPL":[{"t":"2026-12-09T15:30:00Z","o":100,"h":101,"l":99,"c":100.5,"v":1}]}}""",
        )
        val now = Instant.parse("2026-12-09T16:00:00Z").toEpochMilli()
        val result = provider.verifySymbols(listOf("AAPL", "MSFT", "NVDA"), now)
        assertTrue(result.first { it.symbol == "AAPL" }.verified)
        assertFalse(result.first { it.symbol == "MSFT" }.verified)
        assertFalse(result.first { it.symbol == "NVDA" }.verified)
    }

    @Test fun unauthorizedIsReportedWithoutSecret() {
        transport.response = AlpacaHttpResponse(401, """{"message":"invalid credentials"}""")
        try {
            client.fetchBars(
                listOf("AAPL"), AlpacaTimeframe.M1,
                Instant.parse("2026-12-09T15:00:00Z").toEpochMilli(),
                Instant.parse("2026-12-09T16:00:00Z").toEpochMilli(),
                AlpacaFeed.IEX,
            )
            throw AssertionError("expected AlpacaApiException")
        } catch (e: AlpacaApiException) {
            assertEquals(401, e.statusCode)
            assertFalse(e.message!!.contains("SECRET"))
        }
    }

    @Test fun credentialsAreSentAsHeadersAndNeverInQuery() {
        transport.response = AlpacaHttpResponse(200, """{"bars":{}}""")
        val now = Instant.parse("2026-12-09T16:00:00Z").toEpochMilli()
        client.fetchBars(listOf("AAPL"), AlpacaTimeframe.M1, now - 60_000L, now, AlpacaFeed.IEX)
        assertEquals("PKTEST1234", transport.headers.last()["APCA-API-KEY-ID"])
        assertFalse(transport.urls.last().contains("SECRET"))
        assertFalse(transport.urls.last().contains("PKTEST1234"))
    }
}
