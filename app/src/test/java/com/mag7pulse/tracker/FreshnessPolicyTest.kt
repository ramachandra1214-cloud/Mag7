package com.mag7pulse.tracker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class FreshnessPolicyTest {
    private val now = 1_000_000_000L
    private val policy = FreshnessPolicy(regularStaleAfterMillis = 120_000L, extendedStaleAfterMillis = 300_000L)

    @Test fun regularBoundaryIsDelayedThenStale() {
        val fresh = policy.assess(TradingSession.REGULAR, now - 119_000L, now, true, "YAHOO")
        val stale = policy.assess(TradingSession.REGULAR, now - 121_000L, now, true, "YAHOO")
        assertEquals(FreshnessState.DELAYED, fresh.state)
        assertEquals(FreshnessState.STALE, stale.state)
        assertFalse(fresh.state == FreshnessState.STALE)
    }

    @Test fun extendedBoundaryIsDelayedThenStale() {
        val fresh = policy.assess(TradingSession.AFTER_HOURS, now - 299_000L, now, true, "YAHOO")
        val stale = policy.assess(TradingSession.AFTER_HOURS, now - 301_000L, now, true, "YAHOO")
        assertEquals(FreshnessState.DELAYED, fresh.state)
        assertEquals(FreshnessState.STALE, stale.state)
    }

    @Test fun missingTimestampIsUnavailable() {
        val f = policy.assess(TradingSession.REGULAR, null, now, true, "YAHOO")
        assertEquals(FreshnessState.UNAVAILABLE, f.state)
        assertEquals(null, f.ageMillis)
        assertFalse(f.isUsable)
    }

    @Test fun realtimeProviderCanBeFresh() {
        val f = policy.assess(TradingSession.REGULAR, now - 5_000L, now, false, "ALPACA_IEX")
        assertEquals(FreshnessState.FRESH, f.state)
        assertTrue(f.isUsable)
    }

    @Test fun repositoryMissingProviderTimestampIsUnavailable() {
        val chart = YahooChart(
            live = Live(120.0, 119.0, 121.0, 118.0),
            prevClose = 100.0,
            change1h = null,
            marketTimeMillis = 0L,
        )
        val q = Repository.buildQuote(
            Ticker("AAPL", "Apple", 100.0),
            stooq = null,
            chart = chart,
            levels = Levels(90.0, 100.0, 100.0, LocalDate.now().minusDays(1)),
            now = now,
            session = TradingSession.REGULAR,
        )
        assertEquals(FreshnessState.UNAVAILABLE, q.freshness!!.state)
        assertEquals(null, q.freshness!!.timestampMillis)
        assertEquals(Signal.WAIT, q.signal)
        assertFalse(q.signalAvailable)
    }

    @Test fun staleQuoteCannotProduceFreshCallOrPut() {
        val yesterday = LocalDate.now().minusDays(1)
        val chart = YahooChartParser.parseChart(
            TestData.yahooChartJson(
                price = 120.0,
                prevClose = 100.0,
                regularTime = now - 5 * 60_000L,
                bars = listOf(Triple(now - 5 * 60_000L, 119.0, 120.0)),
            ),
            now,
        )!!
        val q = Repository.buildQuote(
            Ticker("AAPL", "Apple", 100.0),
            stooq = null,
            chart = chart,
            levels = Levels(90.0, 100.0, 100.0, yesterday),
            now = now,
            session = TradingSession.REGULAR,
        )
        assertNotNull(q.freshness)
        assertEquals(FreshnessState.STALE, q.freshness!!.state)
        assertEquals(Signal.WAIT, q.signal)
        assertFalse(q.signalAvailable)
    }
}
