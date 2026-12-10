package com.mag7pulse.tracker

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
 * It verifies the real Yahoo/Stooq path, all eleven tickers, extended-hours
 * parsing and the analysis engine. It is skipped in normal offline runs.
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
                    "confidence=${it.analysis?.confidence} warnings=${it.warnings}"
            },
        )
        println("Warnings: ${result.warnings}")
    }
}
