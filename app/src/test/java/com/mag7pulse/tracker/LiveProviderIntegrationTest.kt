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
 */
class LiveProviderIntegrationTest {
    @Test
    fun liveFetchCoversAllEightTickers() {
        assumeTrue(
            "Set MAG7_LIVE_TEST=1 to run the live Stooq/Yahoo integration test",
            System.getenv("MAG7_LIVE_TEST") == "1",
        )
        val quotes = runBlocking { Repository.fetchAll() }

        assertEquals(TICKERS.map { it.symbol }, quotes.map { it.symbol })
        assertEquals(8, quotes.size)
        quotes.forEach { q ->
            assertTrue("${q.symbol} should have a positive price", q.price > 0.0)
            assertTrue("${q.symbol} should produce a valid quote", q.isValid)
            assertTrue("${q.symbol} should carry a source label", q.source.isNotBlank())
            assertTrue(
                "${q.symbol} source must be Stooq, Yahoo or MOCK DATA: ${q.source}",
                q.source.startsWith(Repository.SOURCE_STOOQ) ||
                    q.source.startsWith(Repository.SOURCE_YAHOO) ||
                    q.source == Repository.SOURCE_MOCK,
            )
        }
        val real = quotes.count {
            it.source.startsWith(Repository.SOURCE_STOOQ) || it.source.startsWith(Repository.SOURCE_YAHOO)
        }
        assertTrue("At least one real provider should return data", real > 0)
        println(
            quotes.joinToString("\n") {
                "${it.symbol} price=${it.price} support=${it.support} resistance=${it.resistance} " +
                    "prevClose=${it.prevClose} change1h=${it.change1h} signal=${it.signal} source=${it.source}"
            }
        )
    }
}
