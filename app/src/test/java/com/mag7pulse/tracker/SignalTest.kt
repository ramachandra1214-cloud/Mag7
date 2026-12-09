package com.mag7pulse.tracker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SignalTest {

    private fun quote(price: Double, support: Double, resistance: Double, prevClose: Double = 100.0) =
        Quote("NVDA", "NVIDIA", price, 100.0, 110.0, 90.0, prevClose, support, resistance, null, "TEST")

    @Test fun callWhenPriceAboveResistance() {
        assertEquals(Signal.CALL, quote(price = 150.0, support = 140.0, resistance = 142.50).signal)
    }

    @Test fun putWhenPriceBelowSupport() {
        assertEquals(Signal.PUT, quote(price = 130.0, support = 140.0, resistance = 142.50).signal)
    }

    @Test fun waitWhenPriceBetweenSupportAndResistance() {
        assertEquals(Signal.WAIT, quote(price = 141.0, support = 140.0, resistance = 142.50).signal)
    }

    @Test fun waitExactlyAtResistanceAndAtSupport() {
        assertEquals(Signal.WAIT, quote(price = 142.50, support = 140.0, resistance = 142.50).signal)
        assertEquals(Signal.WAIT, quote(price = 140.0, support = 140.0, resistance = 142.50).signal)
    }

    @Test fun invalidPricesNeverProduceCallOrPut() {
        // Zero price, zero support, zero resistance, inverted levels: all WAIT.
        assertEquals(Signal.WAIT, quote(price = 0.0, support = 140.0, resistance = 142.50).signal)
        assertEquals(Signal.WAIT, quote(price = 150.0, support = 0.0, resistance = 142.50).signal)
        assertEquals(Signal.WAIT, quote(price = 150.0, support = 140.0, resistance = 0.0).signal)
        assertEquals(Signal.WAIT, quote(price = 150.0, support = 150.0, resistance = 140.0).signal)
        assertEquals(Signal.WAIT, quote(price = -5.0, support = 140.0, resistance = 142.50).signal)
    }

    @Test fun distanceText() {
        val call = quote(price = 150.0, support = 140.0, resistance = 142.50)
        assertTrue(call.distanceText.contains("above Resistance"))
        val put = quote(price = 130.0, support = 140.0, resistance = 142.50)
        assertTrue(put.distanceText.contains("below Support"))
        val wait = quote(price = 141.0, support = 140.0, resistance = 142.50)
        assertTrue(wait.distanceText.contains("above Support"))
    }

    @Test fun dayChangeUsesPrevCloseSafely() {
        assertEquals(10.0, quote(price = 110.0, support = 90.0, resistance = 120.0, prevClose = 100.0).dayChangePct, 0.001)
        assertEquals(0.0, quote(price = 110.0, support = 90.0, resistance = 120.0, prevClose = 0.0).dayChangePct, 0.001)
    }

    @Test fun onlyEightTickers() {
        assertEquals(8, TICKERS.size)
        assertEquals(listOf("AAPL", "MSFT", "NVDA", "AMZN", "META", "GOOGL", "TSLA", "SPY"), TICKERS.map { it.symbol })
    }
}
