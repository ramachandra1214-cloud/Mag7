package com.mag7pulse.tracker

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Opt-in network test. Run with:
 *   MAG7_LIVE_TEST=1 ./gradlew testDebugUnitTest --tests '*LiveProviderIntegrationTest'
 *
 * It is skipped by default so normal unit-test runs stay deterministic and offline.
 * It does not require Alpaca credentials; Alpaca streaming is covered by the
 * MockWebServer tests and is not represented as live here.
 */
class LiveProviderIntegrationTest {
    @Test
    fun liveFetchCoversAllEightTickersWithoutMockData() {
        assumeTrue(
            "Set MAG7_LIVE_TEST=1 to run the live Yahoo/Stooq integration test",
            System.getenv("MAG7_LIVE_TEST") == "1",
        )
        val result = runBlocking { Repository.fetchAll() }
        val quotes = result.quotes

        assertEquals(TICKERS.map { it.symbol }, quotes.map { it.symbol })
        assertEquals(8, quotes.size)
        quotes.forEach { q ->
            assertTrue("${q.symbol} should not be mock data", q.source != Sources.MOCK)
            assertTrue("${q.symbol} should carry a source label", q.source.isNotBlank())
            assertTrue(
                "${q.symbol} source must be Yahoo, Stooq or NO DATA: ${q.source}",
                q.source == Sources.YAHOO || q.source == Sources.STOOQ || q.source == Sources.NONE,
            )
            if (q.display != null) {
                assertTrue("${q.symbol} display price must be valid", q.display!!.available)
            }
        }
        val real = quotes.count { it.source == Sources.YAHOO || it.source == Sources.STOOQ }
        assertTrue("At least one real provider should return data", real > 0)
        println(
            quotes.joinToString("\n") {
                "${it.symbol} signal=${it.price} support=${it.support} resistance=${it.resistance} " +
                    "signalSource=${it.signalSource} signalQuality=${it.signalQuality} " +
                    "display=${it.display?.price} displaySource=${it.display?.source} " +
                    "pre=${it.preMarket?.price} post=${it.afterHours?.price} " +
                    "overnight=${it.overnight?.price} warnings=${it.warnings}"
            },
        )
        println("Warnings: ${result.warnings}")
    }
}
