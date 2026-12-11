package com.mag7pulse.tracker

import com.mag7pulse.tracker.analysis.Timeframe
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Opt-in network test:
 *   MAG7_LIVE_TEST=1 ./gradlew testDebugUnitTest --tests '*LiveProviderIntegrationTest'
 *
 * It verifies the real Yahoo path, all eleven tickers, freshness, intraday
 * availability and the analysis engine. It is skipped in normal offline runs.
 */
class LiveProviderIntegrationTest {
    @Test
    fun liveFetchCoversAllElevenTickersWithAnalysis() {
        assumeTrue(
            "Set MAG7_LIVE_TEST=1 to run the live Yahoo/Stooq integration test",
            System.getenv("MAG7_LIVE_TEST") == "1",
        )
        val result = runBlocking { Repository.fetchAll() }
        val quotes = result.quotes
        assertEquals(TICKERS.map { it.symbol }, quotes.map { it.symbol })
        assertEquals(11, quotes.size)
        quotes.forEach { q ->
            assertNotNull("${q.symbol} should have an analysis result", q.analysis)
            assertNotNull("${q.symbol} should have freshness metadata", q.freshness)
            assertTrue(
                "${q.symbol} source must be Yahoo, Stooq or NO DATA: ${q.source}",
                q.source == Sources.YAHOO || q.source == Sources.STOOQ || q.source == Sources.NONE,
            )
            q.extendedSnapshots.forEach {
                assertTrue("${q.symbol} extended snapshot must have a timestamp", it.hasTimestamp)
                assertTrue("${q.symbol} extended snapshot must have a real price", it.available)
            }
            if (q.display != null) assertTrue("${q.symbol} display price must be valid", q.display!!.available)
        }
        val real = quotes.count { it.source == Sources.YAHOO || it.source == Sources.STOOQ }
        assertTrue("At least one real provider should return data", real > 0)
        println(
            quotes.joinToString("\n") {
                "${it.symbol} regular=${it.displayPrice} signal=${it.signal} " +
                    "support=${it.support} resistance=${it.resistance} " +
                    "pre=${it.preMarket?.price} after=${it.afterHours?.price} overnight=${it.overnight?.price} " +
                    "regime=${it.analysis?.regime} bull=${it.analysis?.bullishScore} bear=${it.analysis?.bearishScore} " +
                    "confidence=${it.analysis?.confidence} freshness=${it.freshness?.state} " +
                    "age=${it.freshness?.ageMillis} providerTs=${it.displayTimestampMillis} " +
                    "intradayProvider=${it.intradayProvider} intradayQuality=${it.intradayQuality} " +
                    "classification=${it.intraday?.classification} used=${it.intraday?.usedTimeframe} " +
                    "bars=${it.intraday?.completedBars} reasons=${it.intraday?.reasons?.firstOrNull()} " +
                    "warnings=${it.warnings}"
            },
        )
        println("Warnings: ${result.warnings}")
    }

    @Test
    fun liveYahooIntradayTimeframesCoverAllEleven() = runBlocking {
        assumeTrue(
            "Set MAG7_LIVE_TEST=1 to run the live Yahoo intraday test",
            System.getenv("MAG7_LIVE_TEST") == "1",
        )
        val rows = mutableListOf<String>()
        TICKERS.forEach { t ->
            val one = runCatching { YahooHistoryClient.series(t.symbol, Timeframe.M1) }.getOrNull()
            val five = runCatching { YahooHistoryClient.series(t.symbol, Timeframe.M5) }.getOrNull()
            val fifteen = runCatching { YahooHistoryClient.series(t.symbol, Timeframe.M15) }.getOrNull()
            assertTrue("${t.symbol} M1 should have candles", (one?.size ?: 0) > 0)
            assertTrue("${t.symbol} M5 should have candles", (five?.size ?: 0) > 0)
            assertTrue("${t.symbol} M15 should have candles", (fifteen?.size ?: 0) > 0)
            rows += "${t.symbol} m1=${one?.size ?: 0} m5=${five?.size ?: 0} m15=${fifteen?.size ?: 0}"
        }
        println(rows.joinToString("\n"))
    }
}
