package com.mag7pulse.tracker

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DailyIndependenceTest {
    @Test fun intradayEnrichmentNeverRewritesDailyFields() = runTest {
        val original = V16TestData.yahooQuote("AAPL")
        val before = listOf(
            original.signal,
            original.analysis?.confidence,
            original.support,
            original.resistance,
            original.prevClose,
            original.price,
            original.displaySource,
        )
        val enriched = IntradayCoordinator(null).enrich(listOf(original), V16TestData.now).quotes.single()
        val after = listOf(
            enriched.signal,
            enriched.analysis?.confidence,
            enriched.support,
            enriched.resistance,
            enriched.prevClose,
            enriched.price,
            enriched.displaySource,
        )
        assertEquals(before, after)
        assertTrue(enriched.intraday != null)
    }

    @Test fun changingIntradayProviderDoesNotChangeDailySignal() {
        val original = V16TestData.yahooQuote("AAPL")
        val changed = original.copy(
            intradayProvider = IntradayProvider.ALPACA_IEX,
            intradayQuality = DataQuality.REALTIME,
        )
        assertEquals(original.signal, changed.signal)
        assertEquals(original.analysis?.confidence, changed.analysis?.confidence)
    }
}
