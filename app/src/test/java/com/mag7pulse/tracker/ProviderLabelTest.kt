package com.mag7pulse.tracker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProviderLabelTest {
    @Test fun yahooIsDelayed() {
        val q = V16TestData.yahooQuote()
        assertEquals("Yahoo — delayed", WaitExplanation.providerLabel(q))
        assertEquals("DELAYED", WaitExplanation.qualityLabel(q))
        assertFalse(q.intraday!!.feedLabel.contains("LIVE", ignoreCase = true))
    }

    @Test fun iexIsPartialMarketRealtime() {
        val q = V16TestData.yahooQuote().copy(
            intradayProvider = IntradayProvider.ALPACA_IEX,
            intradayQuality = DataQuality.REALTIME,
        )
        assertEquals("Alpaca IEX — partial-market real-time", WaitExplanation.providerLabel(q))
        assertEquals("REALTIME", WaitExplanation.qualityLabel(q))
    }

    @Test fun fallbackIsVisible() {
        val q = V16TestData.yahooQuote().copy(
            intradayProvider = IntradayProvider.YAHOO,
            intradayFallbackFrom = "Alpaca IEX unavailable for this symbol",
        )
        assertEquals("Yahoo fallback — Alpaca unavailable", WaitExplanation.providerLabel(q))
    }

    @Test fun unavailableHasReason() {
        val q = V16TestData.yahooQuote(withIntraday = false).copy(
            intradayProvider = IntradayProvider.NONE,
            intradayReason = "Yahoo insufficient; Alpaca IEX failed",
        )
        assertTrue(WaitExplanation.providerLabel(q).startsWith("Unavailable"))
        assertTrue(WaitExplanation.providerLabel(q).contains("insufficient"))
    }

    @Test fun sipRemainsDelayed() {
        val label = com.mag7pulse.tracker.alpaca.AlpacaFeed.SIP.label
        assertTrue(label.contains("delayed", ignoreCase = true))
        assertFalse(label.contains("real-time", ignoreCase = true))
    }
}
