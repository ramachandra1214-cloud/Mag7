package com.mag7pulse.tracker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant

class MarketDataMergerTest {
    private fun base(
        displayTime: Long,
        pre: PriceSnapshot? = null,
        post: PriceSnapshot? = null,
    ) = Quote(
        symbol = "AAPL",
        name = "Apple",
        price = 100.0,
        open = 99.0,
        dayHigh = 101.0,
        dayLow = 98.0,
        prevClose = 99.5,
        support = 90.0,
        resistance = 110.0,
        change1h = null,
        source = Sources.YAHOO,
        fetchedAtMillis = displayTime,
        display = PriceSnapshot(
            TradingSession.REGULAR, 100.0, null, displayTime,
            Sources.YAHOO, DataQuality.DELAYED, "Yahoo regular",
        ),
        preMarket = pre,
        afterHours = post,
        signalQuality = DataQuality.DELAYED,
    )

    private fun tick(
        price: Double? = null,
        bid: Double? = null,
        ask: Double? = null,
        ts: Long,
        kind: AlpacaTickKind = AlpacaTickKind.TRADE,
        feed: AlpacaFeed = AlpacaFeed.IEX,
    ) = AlpacaTick("AAPL", price, bid, ask, ts, kind, feed)

    @Test
    fun regularIexUpdatesDisplayButNotSignal() {
        val now = Instant.parse("2026-12-09T15:00:00Z").toEpochMilli() // 10:00 ET
        val merged = MarketDataMerger.merge(
            base(now - 60_000),
            mapOf("AAPL" to tick(price = 120.0, ts = now - 1_000)),
            now,
        )
        assertEquals(120.0, merged.display?.price!!, 0.001)
        assertEquals(Sources.IEX, merged.display?.source)
        assertEquals(DataQuality.REALTIME, merged.display?.quality)
        assertEquals(Sources.IEX_ONLY, merged.display?.note)
        assertEquals(100.0, merged.price, 0.001)
        assertEquals(Signal.WAIT, merged.signal)
    }

    @Test
    fun staleIexDoesNotBeatNewerYahooDisplay() {
        val now = Instant.parse("2026-12-09T15:00:00Z").toEpochMilli()
        val merged = MarketDataMerger.merge(
            base(now - 30_000),
            mapOf("AAPL" to tick(price = 120.0, ts = now - 10 * 60_000L)),
            now,
        )
        assertEquals(Sources.YAHOO, merged.display?.source)
        assertEquals(DataQuality.DELAYED, merged.display?.quality)
        assertEquals(100.0, merged.display?.price!!, 0.001)
    }

    @Test
    fun preMarketIexIsSeparateAndDoesNotChangeSignal() {
        val now = Instant.parse("2026-12-09T13:00:00Z").toEpochMilli() // 08:00 ET
        val merged = MarketDataMerger.merge(
            base(now - 60_000),
            mapOf("AAPL" to tick(price = 105.0, ts = now - 1_000)),
            now,
        )
        assertEquals(TradingSession.PRE_MARKET, merged.preMarket?.session)
        assertEquals(Sources.IEX, merged.preMarket?.source)
        assertEquals(105.0, merged.preMarket?.price!!, 0.001)
        assertEquals(100.0, merged.price, 0.001)
        assertEquals(Signal.WAIT, merged.signal)
    }

    @Test
    fun afterHoursIexIsSeparateAndDoesNotChangeSignal() {
        val now = Instant.parse("2026-12-09T22:00:00Z").toEpochMilli() // 17:00 ET
        val merged = MarketDataMerger.merge(
            base(now - 60_000),
            mapOf("AAPL" to tick(price = 95.0, ts = now - 1_000)),
            now,
        )
        assertEquals(TradingSession.AFTER_HOURS, merged.afterHours?.session)
        assertEquals(Sources.IEX, merged.afterHours?.source)
        assertEquals(95.0, merged.afterHours?.price!!, 0.001)
        assertEquals(100.0, merged.price, 0.001)
        assertEquals(Signal.WAIT, merged.signal)
    }

    @Test
    fun overnightQuoteIsIndicativeAndNeverFabricated() {
        val now = Instant.parse("2026-12-10T02:00:00Z").toEpochMilli() // 21:00 ET
        val merged = MarketDataMerger.merge(
            base(now - 60_000),
            mapOf("AAPL" to tick(bid = 101.0, ask = 103.0, ts = now - 1_000,
                kind = AlpacaTickKind.QUOTE, feed = AlpacaFeed.OVERNIGHT)),
            now,
        )
        assertEquals(TradingSession.OVERNIGHT, merged.overnight?.session)
        assertEquals(Sources.OVERNIGHT, merged.overnight?.source)
        assertEquals(DataQuality.INDICATIVE, merged.overnight?.quality)
        assertEquals(102.0, merged.overnight?.price!!, 0.001)
        assertEquals(100.0, merged.price, 0.001)

        val noTick = MarketDataMerger.merge(base(now - 60_000), emptyMap(), now)
        assertNull(noTick.overnight)
    }

    @Test
    fun unavailableSessionStaysUnavailable() {
        val now = Instant.parse("2026-12-09T15:00:00Z").toEpochMilli()
        val merged = MarketDataMerger.merge(base(now - 60_000), emptyMap(), now)
        assertNull(merged.preMarket)
        assertNull(merged.afterHours)
        assertNull(merged.overnight)
        assertEquals(100.0, merged.price, 0.001)
    }
}
