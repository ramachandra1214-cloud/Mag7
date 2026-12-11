package com.mag7pulse.tracker

import com.mag7pulse.tracker.analysis.ResearchPeriod
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UiFormatTest {
    @Test fun priceFormattingUsesTwoDecimalsAndThousandsSeparator() {
        assertEquals("1,234.50", f2(1234.5))
        assertEquals("0.00", f2(0.0))
    }

    @Test fun percentFormattingAlwaysShowsSign() {
        assertEquals("+1.23%", pct(1.234))
        assertEquals("-2.00%", pct(-2.0))
        assertEquals("+0.00%", pct(0.0))
    }

    @Test fun signalColorsAreDistinct() {
        assertEquals(Green, sigColor(Signal.CALL))
        assertEquals(Red, sigColor(Signal.PUT))
        assertEquals(Yellow, sigColor(Signal.WAIT))
    }

    @Test fun qualityLabelsAreHonest() {
        val base = PriceSnapshot(TradingSession.REGULAR, 100.0, null, 1L, Sources.YAHOO, DataQuality.DELAYED)
        assertEquals("LIVE", base.copy(quality = DataQuality.REALTIME).qualityLabel)
        assertEquals("DELAYED", base.qualityLabel)
        assertEquals("MOCK DATA", base.copy(quality = DataQuality.MOCK).qualityLabel)
        assertEquals("STALE", base.copy(quality = DataQuality.STALE).qualityLabel)
        assertEquals("NOT AVAILABLE", base.copy(quality = DataQuality.UNAVAILABLE).qualityLabel)
    }

    @Test fun unavailableSnapshotHasNoPrice() {
        val p = PriceSnapshot.unavailable(TradingSession.OVERNIGHT)
        assertFalse(p.available)
        assertEquals(null, p.price)
        assertEquals("NOT AVAILABLE", p.qualityLabel)
    }

    @Test fun staleQuoteWithoutAnalysisIsWaitAndUnavailable() {
        val q = Quote("AAPL", "Apple", 150.0, 149.0, 151.0, 148.0, 145.0, 140.0, 149.0, null, Sources.YAHOO)
            .copy(signalQuality = DataQuality.STALE)
        assertEquals(Signal.WAIT, q.signal)
        assertFalse(q.signalAvailable)
    }

    @Test fun mainScreenOnlyUsesRealExtendedPrices() {
        val q = Quote(
            "AAPL", "Apple", 150.0, 149.0, 151.0, 148.0, 145.0, 140.0, 149.0, null, Sources.YAHOO,
            preMarket = PriceSnapshot(TradingSession.PRE_MARKET, 151.0, 0.5, 1L, Sources.YAHOO_PRE, DataQuality.DELAYED),
            afterHours = PriceSnapshot(TradingSession.AFTER_HOURS, 152.0, 1.0, null, Sources.YAHOO_POST, DataQuality.DELAYED),
            overnight = PriceSnapshot.unavailable(TradingSession.OVERNIGHT),
        )
        val line = extendedLine(q)!!
        assertTrue(line.contains("Pre $151.00"))
        assertFalse(line.contains("After"))
        assertFalse(line.contains("Overnight"))
        assertFalse(line.contains("NOT AVAILABLE"))
    }

    @Test fun everyWatchlistSymbolHasAnIndependentUnavailablePlaceholder() {
        TICKERS.forEach { t ->
            val q = Repository.placeholderQuote(t)
            assertEquals(t.symbol, q.symbol)
            assertEquals(t.name, q.name)
            assertEquals(Signal.WAIT, q.signal)
            assertFalse(q.signalAvailable)
            assertEquals(Sources.NONE, q.displaySource)
            assertEquals(null, q.intraday)
        }
    }

    @Test fun researchKeysAreIndependentPerSymbolAndPeriod() {
        val keys = TICKERS.flatMap { t ->
            listOf(researchKey(t.symbol, ResearchPeriod.D14), researchKey(t.symbol, ResearchPeriod.D30))
        }
        assertEquals(TICKERS.size * 2, keys.size)
        assertEquals(TICKERS.size * 2, keys.distinct().size)
    }

    @Test fun elevenDefaultTickersAreExact() {
        assertEquals(11, DEFAULT_TICKERS.size)
        assertEquals(
            listOf("AAPL", "MSFT", "NVDA", "AMZN", "META", "GOOGL", "TSLA", "SPY", "GLD", "SLV", "VEEV"),
            DEFAULT_TICKERS.map { it.symbol },
        )
        assertEquals(DEFAULT_TICKERS.size, DEFAULT_TICKERS.map { it.symbol }.distinct().size)
    }
}
