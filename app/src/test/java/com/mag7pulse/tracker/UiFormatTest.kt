package com.mag7pulse.tracker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UiFormatTest {
    @Test
    fun priceFormattingUsesTwoDecimalsAndThousandsSeparator() {
        assertEquals("1,234.50", f2(1234.5))
        assertEquals("0.00", f2(0.0))
    }

    @Test
    fun percentFormattingAlwaysShowsSign() {
        assertEquals("+1.23%", pct(1.234))
        assertEquals("-2.00%", pct(-2.0))
        assertEquals("+0.00%", pct(0.0))
    }

    @Test
    fun signalColorsAreDistinct() {
        assertEquals(Green, sigColor(Signal.CALL))
        assertEquals(Red, sigColor(Signal.PUT))
        assertEquals(Yellow, sigColor(Signal.WAIT))
    }

    @Test
    fun sessionLabelsAreExplicit() {
        assertEquals("PRE-MARKET", TradingSession.PRE_MARKET.name.replace('_', '-'))
        assertEquals("AFTER-HOURS", TradingSession.AFTER_HOURS.name.replace('_', '-'))
        assertEquals("OVERNIGHT", TradingSession.OVERNIGHT.name)
    }

    @Test
    fun qualityLabelsDistinguishRealtimeDelayedIndicativeAndStale() {
        val base = PriceSnapshot(
            TradingSession.REGULAR, 100.0, null, 1L,
            Sources.IEX, DataQuality.REALTIME,
        )
        assertEquals("REAL-TIME", base.qualityLabel)
        assertEquals("DELAYED", base.copy(quality = DataQuality.DELAYED).qualityLabel)
        assertEquals("INDICATIVE", base.copy(quality = DataQuality.INDICATIVE).qualityLabel)
        assertEquals("STALE", base.copy(quality = DataQuality.STALE).qualityLabel)
        assertEquals("NOT AVAILABLE", base.copy(quality = DataQuality.UNAVAILABLE).qualityLabel)
    }

    @Test
    fun unavailableSnapshotHasNoPrice() {
        val p = PriceSnapshot.unavailable(TradingSession.OVERNIGHT)
        assertEquals(false, p.available)
        assertEquals(null, p.price)
        assertEquals("NOT AVAILABLE", p.qualityLabel)
    }

    @Test
    fun connectionLabelsExplainFallback() {
        assertTrue(connectionText(AlpacaConnectionState.NO_CREDENTIALS).contains("FALLBACK"))
        assertTrue(connectionText(AlpacaConnectionState.SUBSCRIBED).contains("IEX ONLY"))
        assertTrue(connectionText(AlpacaConnectionState.SUBSCRIBED).contains("NOT CONSOLIDATED"))
        assertTrue(connectionText(AlpacaConnectionState.AUTH_FAILED).contains("FALLBACK"))
    }

    @Test
    fun iexSourceIsGreenAndYahooIsGrey() {
        assertEquals(Green, sourceColor(Sources.IEX))
        assertEquals(Grey, sourceColor(Sources.YAHOO))
        assertEquals(Cyan, sourceColor(Sources.OVERNIGHT))
    }
}
