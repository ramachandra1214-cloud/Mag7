package com.mag7pulse.tracker

import com.mag7pulse.tracker.alpaca.AlpacaClient
import com.mag7pulse.tracker.alpaca.AlpacaCredentials
import com.mag7pulse.tracker.alpaca.AlpacaHttpResponse
import com.mag7pulse.tracker.alpaca.AlpacaHttpTransport
import com.mag7pulse.tracker.alpaca.AlpacaProvider
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class IntradayCoordinatorTest {
    private val now = V16TestData.now

    private class FakeTransport : AlpacaHttpTransport {
        var fail = false
        var symbols = listOf("AAPL")
        var requests = 0
        override fun execute(url: String, headers: Map<String, String>): AlpacaHttpResponse {
            requests++
            if (fail) return AlpacaHttpResponse(500, """{"message":"upstream error"}""")
            val bars = JSONObject()
            symbols.forEach { symbol ->
                val rows = (0 until 60).map { i ->
                    val t = V16TestData.now - (61L - i) * 60_000L
                    JSONObject()
                        .put("t", Instant.ofEpochMilli(t).toString())
                        .put("o", 100.0 + i * 0.02)
                        .put("h", 100.1 + i * 0.02)
                        .put("l", 99.9 + i * 0.02)
                        .put("c", 100.0 + i * 0.02)
                        .put("v", 1000)
                }
                bars.put(symbol, org.json.JSONArray(rows))
            }
            return AlpacaHttpResponse(200, JSONObject().put("bars", bars).toString())
        }
    }

    private fun provider(transport: FakeTransport): AlpacaProvider =
        AlpacaProvider(AlpacaClient("https://test", { AlpacaCredentials("key", "secret") }, transport))

    @Test fun noAlpacaUsesYahoo() = runTest {
        val q = V16TestData.yahooQuote()
        val out = IntradayCoordinator(null).enrich(listOf(q), now)
        assertEquals(IntradayProvider.YAHOO, out.quotes.single().intradayProvider)
        assertEquals(1, out.yahooFallback)
    }

    @Test fun validIexIsPreferred() = runTest {
        val transport = FakeTransport().apply { symbols = listOf("AAPL") }
        val q = V16TestData.yahooQuote("AAPL")
        val out = IntradayCoordinator(provider(transport)).enrich(listOf(q), now)
        val r = out.quotes.single()
        assertEquals(IntradayProvider.ALPACA_IEX, r.intradayProvider)
        assertEquals(DataQuality.REALTIME, r.intradayQuality)
        assertTrue(r.intraday!!.feedLabel.contains("IEX"))
        assertEquals(1, out.alpacaAnalyzed)
    }

    @Test fun missingIexTickerUsesYahooOnlyForThatTicker() = runTest {
        val transport = FakeTransport().apply { symbols = listOf("AAPL") }
        val aapl = V16TestData.yahooQuote("AAPL")
        val msft = V16TestData.yahooQuote("MSFT")
        val out = IntradayCoordinator(provider(transport)).enrich(listOf(aapl, msft), now)
        val by = out.quotes.associateBy { it.symbol }
        assertEquals(IntradayProvider.ALPACA_IEX, by.getValue("AAPL").intradayProvider)
        assertEquals(IntradayProvider.YAHOO, by.getValue("MSFT").intradayProvider)
        assertEquals("Alpaca IEX unavailable for this symbol", by.getValue("MSFT").intradayFallbackFrom)
        assertEquals(1, out.yahooFallback)
    }

    @Test fun batchFailureKeepsYahooForAllEligibleTickers() = runTest {
        val transport = FakeTransport().apply { fail = true }
        val aapl = V16TestData.yahooQuote("AAPL")
        val msft = V16TestData.yahooQuote("MSFT")
        val out = IntradayCoordinator(provider(transport)).enrich(listOf(aapl, msft), now)
        assertNotNull(out.alpacaError)
        assertEquals(2, out.yahooFallback)
        assertTrue(out.quotes.all { it.intradayProvider == IntradayProvider.YAHOO })
        assertTrue(out.quotes.all { it.intraday != null })
    }

    @Test fun bothProvidersUnavailableIsExplicit() = runTest {
        val transport = FakeTransport().apply { symbols = emptyList() }
        val noYahoo = V16TestData.yahooQuote("AAPL", withIntraday = false)
        val out = IntradayCoordinator(provider(transport)).enrich(listOf(noYahoo), now)
        val q = out.quotes.single()
        assertEquals(IntradayProvider.ALPACA_IEX, q.intradayProvider)
        assertNotNull(q.intradayReason)
        assertFalse(q.intraday!!.isAvailable)
    }

    @Test fun providersAreNeverMixed() = runTest {
        val transport = FakeTransport().apply { symbols = listOf("AAPL") }
        val aapl = V16TestData.yahooQuote("AAPL")
        val msft = V16TestData.yahooQuote("MSFT")
        val out = IntradayCoordinator(provider(transport)).enrich(listOf(aapl, msft), now)
        val by = out.quotes.associateBy { it.symbol }
        assertEquals("Alpaca IEX — partial-market real-time", by.getValue("AAPL").intraday!!.feedLabel)
        assertEquals("Yahoo 1m/5m/15m — delayed", by.getValue("MSFT").intraday!!.feedLabel)
    }

    @Test fun dailySignalIsUnchangedByEnrichment() = runTest {
        val transport = FakeTransport().apply { symbols = listOf("AAPL") }
        val q = V16TestData.yahooQuote("AAPL")
        val before = q.signal to q.support to q.resistance
        val out = IntradayCoordinator(provider(transport)).enrich(listOf(q), now)
        val after = out.quotes.single()
        assertEquals(before.first.first, after.signal)
        assertEquals(before.first.second, after.support, 1e-9)
        assertEquals(before.second, after.resistance, 1e-9)
        assertEquals(q.prevClose, after.prevClose, 1e-9)
        assertEquals(q.analysis?.confidence ?: 0.0, after.analysis?.confidence ?: 0.0, 1e-9)
    }
}
