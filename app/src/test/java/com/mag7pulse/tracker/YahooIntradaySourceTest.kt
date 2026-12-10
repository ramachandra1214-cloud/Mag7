package com.mag7pulse.tracker

import com.mag7pulse.tracker.analysis.IntradayClassification
import com.mag7pulse.tracker.analysis.IntradayIntelligenceEngine
import com.mag7pulse.tracker.analysis.IntradayInput
import com.mag7pulse.tracker.analysis.Timeframe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YahooIntradaySourceTest {
    private val now = V16TestData.now
    private val today = V16TestData.today

    @Test fun extractsOneMinuteCandlesFromExistingChart() {
        val q = V16TestData.yahooQuote()
        assertNotNull(q.intraday)
        assertTrue(q.intraday!!.feedLabel.contains("Yahoo"))
        assertFalse(q.intraday!!.feedLabel.contains("LIVE"))
        assertEquals(IntradayProvider.YAHOO, q.intradayProvider)
        assertEquals(DataQuality.DELAYED, q.intradayQuality)
    }

    @Test fun sessionFilteringUsesRegularSessionBars() {
        val q = V16TestData.yahooQuote()
        val a = q.intraday!!
        assertTrue(a.completedBars > 0)
        assertFalse(a.sessionClosed)
        assertTrue(a.lastCompletedBarMillis != null)
    }

    @Test fun fiveMinuteFallbackWorksWhenOneMinuteIsInsufficient() {
        val q = V16TestData.yahooQuote()
        val five = V16TestData.series(Timeframe.M5, 40)
        val a = YahooIntradaySource.analyze(q, null, five, null, now)
        assertEquals(Timeframe.M5, a.usedTimeframe)
        assertTrue(a.isAvailable)
    }

    @Test fun insufficientDataIsExplicit() {
        val q = V16TestData.yahooQuote(withIntraday = false)
        val a = YahooIntradaySource.analyze(q, null, null, null, now)
        assertEquals(IntradayClassification.INSUFFICIENT_DATA, a.classification)
        assertFalse(a.isAvailable)
        assertTrue(a.reasons.isNotEmpty())
        val applied = YahooIntradaySource.apply(q, a, hasYahooCandles = false)
        assertEquals(IntradayProvider.NONE, applied.intradayProvider)
        assertEquals(DataQuality.UNAVAILABLE, applied.intradayQuality)
        assertNotNull(applied.intradayReason)
    }

    @Test fun incompleteFinalCandleIsExcludedByEngine() {
        val q = V16TestData.yahooQuote()
        val base = q.intraday!!.completedBars
        val one = V16TestData.series(Timeframe.M1, 60)
        val extra = com.mag7pulse.tracker.analysis.Candle(
            now - 30_000L, 100.0, 101.0, 99.0, 100.0, 500.0,
        )
        val a = IntradayIntelligenceEngine.analyze(
            IntradayInput(
                symbol = "AAPL",
                nowMillis = now,
                sessionOpenMillis = MarketSession.bounds(now).openMillis,
                sessionCloseMillis = MarketSession.bounds(now).closeMillis,
                previousDayHigh = 110.0,
                previousDayLow = 90.0,
                previousDayClose = 100.0,
                oneMinute = com.mag7pulse.tracker.analysis.CandleSeries(
                    Timeframe.M1, one.candles + extra,
                ),
                fiveMinute = null,
                fifteenMinute = null,
                feedLabel = "Yahoo 1m/5m/15m — delayed",
                providerTimestampMillis = now - 30_000L,
                retrievalTimestampMillis = now,
            ),
        )
        assertEquals(base, a.completedBars)
    }

    @Test fun yahooIsNeverLabelledLive() {
        val q = V16TestData.yahooQuote()
        assertFalse(q.intraday!!.feedLabel.contains("LIVE", ignoreCase = true))
        assertEquals(DataQuality.DELAYED, q.intradayQuality)
    }
}
