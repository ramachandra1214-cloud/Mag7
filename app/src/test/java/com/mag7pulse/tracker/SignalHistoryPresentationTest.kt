package com.mag7pulse.tracker

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SignalHistoryPresentationTest {
    private val now = V16TestData.now

    private fun event(
        symbol: String,
        previous: Signal,
        current: Signal,
        timestamp: Long,
        price: Double? = 100.0,
        quality: String = DataQuality.DELAYED.name,
        freshness: String? = FreshnessState.FRESH.name,
    ) = SignalChangeEvent(
        symbol = symbol,
        previous = previous,
        current = current,
        timestampMillis = timestamp,
        provider = Sources.YAHOO,
        quality = quality,
        explanation = WaitExplanation.change(previous, current),
        price = price,
        freshness = freshness,
    )

    @Test fun lastFiveAreNewestFirstAndBelongToSelectedTicker() {
        val events = (1..7).map { i ->
            event("AAPL", Signal.WAIT, Signal.CALL, now + i, price = 100.0 + i)
        } + event("MSFT", Signal.CALL, Signal.WAIT, now + 99, price = 400.0)

        val last = SignalHistoryPresentation.lastForSymbol(events, "AAPL")
        assertEquals(5, last.size)
        assertTrue(last.all { it.symbol == "AAPL" })
        assertEquals(listOf(7L, 6L, 5L, 4L, 3L), last.map { it.timestampMillis - now })
    }

    @Test fun fewerThanFiveAndEmptyHistoryAreDisplayedWithoutFabrication() {
        val two = listOf(
            event("SPY", Signal.WAIT, Signal.PUT, now + 1, price = 500.0),
            event("SPY", Signal.PUT, Signal.WAIT, now + 2, price = 501.0),
        )
        val shown = SignalHistoryPresentation.lastForSymbol(two, "SPY")
        assertEquals(2, shown.size)
        assertEquals(501.0, shown.first().price!!, 0.0)
        assertTrue(SignalHistoryPresentation.lastForSymbol(two, "NVDA").isEmpty())
        assertEquals("No recorded signal changes yet.", SignalHistoryPresentation.EMPTY_MESSAGE)
    }

    @Test fun eachRowCarriesTimePriceTransitionSourceAndQuality() {
        val e = event("NVDA", Signal.CALL, Signal.WAIT, now, price = 126.55)
        assertEquals("CALL → WAIT", SignalHistoryPresentation.transitionText(e))
        assertEquals("$126.55", SignalHistoryPresentation.priceText(e))
        assertEquals(Sources.YAHOO, SignalHistoryPresentation.sourceText(e))
        assertEquals("DELAYED · FRESH", SignalHistoryPresentation.qualityText(e))
        assertTrue(e.timestampMillis > 0L)
    }

    @Test fun oldRecordsWithoutPriceRemainReadable() {
        val e = event("AAPL", Signal.PUT, Signal.WAIT, now, price = null, freshness = null)
        assertEquals("—", SignalHistoryPresentation.priceText(e))
        assertEquals("DELAYED", SignalHistoryPresentation.qualityText(e))
    }

    @Test fun legacyEventWithoutPriceOrFreshnessLoadsAsUnknownPrice() {
        val legacy = JSONObject()
            .put("symbol", "AAPL")
            .put("previous", "CALL")
            .put("current", "WAIT")
            .put("timestamp", now)
            .put("provider", Sources.YAHOO)
            .put("quality", DataQuality.DELAYED.name)
            .put("explanation", "Legacy record")
        val restored = SignalChangeEvent.fromJson(legacy)!!
        assertNull(restored.price)
        assertNull(restored.freshness)
        assertEquals("—", SignalHistoryPresentation.priceText(restored))
        assertEquals("DELAYED", SignalHistoryPresentation.qualityText(restored))
    }

    @Test fun historyIsIndependentPerTicker() {
        val events = listOf(
            event("AAPL", Signal.CALL, Signal.WAIT, now + 1),
            event("MSFT", Signal.WAIT, Signal.PUT, now + 2),
            event("AAPL", Signal.WAIT, Signal.PUT, now + 3),
        )
        val aapl = SignalHistoryPresentation.lastForSymbol(events, "AAPL")
        val msft = SignalHistoryPresentation.lastForSymbol(events, "MSFT")
        assertEquals(listOf("AAPL", "AAPL"), aapl.map { it.symbol })
        assertEquals(listOf("MSFT"), msft.map { it.symbol })
        assertFalse(aapl.any { it.symbol == "MSFT" })
    }
}
