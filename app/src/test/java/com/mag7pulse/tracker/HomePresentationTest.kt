package com.mag7pulse.tracker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomePresentationTest {
    private val now = V16TestData.now

    @Test fun homeSummaryContainsOnlyCompactFields() {
        val q = V16TestData.quoteWithSignal("AAPL", Signal.WAIT)
        val summary = q.homeSummary()
        assertEquals("AAPL", summary.symbol)
        assertEquals("$100.00", summary.priceText)
        assertEquals(Signal.WAIT, summary.signal)
        assertEquals(Sources.YAHOO, summary.source)
        assertEquals("DELAYED", summary.quality)
        assertEquals("FRESH", summary.freshness)
        assertEquals("$90.00", summary.supportText)
        assertEquals("$110.00", summary.resistanceText)
        assertEquals(HomeDataState.OK, summary.state)
        assertFalse(summary.toString().contains("WAIT because"))
        assertFalse(summary.toString().contains("Last 5"))
        assertFalse(summary.toString().contains("threshold"))
    }

    @Test fun homeSummaryDoesNotInventPriceWhenUnavailable() {
        val q = Repository.placeholderQuote(TICKERS.first())
        val summary = q.homeSummary()
        assertEquals("—", summary.priceText)
        assertEquals("UNAVAILABLE", summary.freshness)
        assertEquals("—", summary.supportText)
        assertEquals("—", summary.resistanceText)
        assertEquals(HomeDataState.INITIAL_LOADING, summary.state)
    }

    @Test fun homeSummaryRestoresCompactExtendedHoursLine() {
        val q = V16TestData.quoteWithSignal("AAPL", Signal.WAIT).copy(
            afterHours = PriceSnapshot(
                TradingSession.AFTER_HOURS, 101.5, 0.5, now - 60_000L,
                Sources.YAHOO_POST, DataQuality.DELAYED,
            ),
        )
        val summary = q.homeSummary()
        assertTrue(summary.extendedText!!.contains("After $101.50"))
    }

    @Test fun selectingTickerResolvesOnlyThatDetailQuote() {
        val quotes = listOf(
            V16TestData.quoteWithSignal("AAPL", Signal.CALL),
            V16TestData.quoteWithSignal("MSFT", Signal.PUT),
        )
        assertEquals("AAPL", AppNavigation.selectedQuote(quotes, "AAPL")?.symbol)
        assertEquals("MSFT", AppNavigation.selectedQuote(quotes, "MSFT")?.symbol)
        assertNull(AppNavigation.selectedQuote(quotes, "NVDA"))
        assertNull(AppNavigation.selectedQuote(quotes, null))
    }

    @Test fun currentSignalIsSeparateFromHistoricalTransitions() {
        val q = V16TestData.quoteWithSignal("AAPL", Signal.CALL)
        val historical = SignalChangeEvent(
            "AAPL", Signal.WAIT, Signal.PUT, now, Sources.YAHOO,
            DataQuality.DELAYED.name, "test transition",
        )
        assertEquals(Signal.CALL, q.signal)
        assertEquals(Signal.PUT, historical.current)
        assertEquals(Signal.CALL, q.homeSummary().signal)
        assertTrue(q.signal != historical.current)
    }

    @Test fun waitExplanationIsAvailableForTheDetailScreen() {
        val q = V16TestData.quoteWithSignal("AAPL", Signal.WAIT)
        assertTrue(WaitExplanation.full(q).isNotBlank())
        assertTrue(WaitExplanation.short(q)?.isNotBlank() == true)
        assertEquals(Signal.WAIT, q.signal)
    }
}
