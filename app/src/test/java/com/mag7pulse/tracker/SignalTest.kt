package com.mag7pulse.tracker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SignalTest {
    private fun quote(
        price: Double,
        support: Double,
        resistance: Double,
        prevClose: Double = 100.0,
    ) = Quote("NVDA", "NVIDIA", price, 100.0, 110.0, 90.0, prevClose, support, resistance, null, "TEST")

    @Test fun callWhenPriceAboveResistance() {
        assertEquals(Signal.CALL, quote(150.0, 140.0, 142.50).signal)
    }

    @Test fun putWhenPriceBelowSupport() {
        assertEquals(Signal.PUT, quote(130.0, 140.0, 142.50).signal)
    }

    @Test fun waitWhenPriceInsideOrAtLevels() {
        assertEquals(Signal.WAIT, quote(141.0, 140.0, 142.50).signal)
        assertEquals(Signal.WAIT, quote(142.50, 140.0, 142.50).signal)
        assertEquals(Signal.WAIT, quote(140.0, 140.0, 142.50).signal)
        assertEquals(Signal.WAIT, quote(142.4999, 140.0, 142.50).signal)
    }

    @Test fun boundaryPricesJustOutsideProduceCallAndPut() {
        assertEquals(Signal.CALL, quote(142.5001, 140.0, 142.50).signal)
        assertEquals(Signal.PUT, quote(139.9999, 140.0, 142.50).signal)
    }

    @Test fun invalidOrNonFinitePricesNeverProduceCallOrPut() {
        assertEquals(Signal.WAIT, quote(0.0, 140.0, 142.50).signal)
        assertEquals(Signal.WAIT, quote(150.0, 0.0, 142.50).signal)
        assertEquals(Signal.WAIT, quote(150.0, 140.0, 0.0).signal)
        assertEquals(Signal.WAIT, quote(150.0, 150.0, 140.0).signal)
        assertEquals(Signal.WAIT, quote(Double.NaN, 140.0, 142.50).signal)
        assertEquals(Signal.WAIT, quote(150.0, 140.0, Double.POSITIVE_INFINITY).signal)
        assertEquals(Signal.WAIT, quote(150.0, 140.0, 142.50, prevClose = Double.NaN).signal)
    }

    @Test fun staleAndUnavailableQualityForceWait() {
        val stale = quote(150.0, 140.0, 142.50).copy(signalQuality = DataQuality.STALE)
        assertEquals(Signal.WAIT, stale.signal)
        assertFalse(stale.signalAvailable)
        val unavailable = quote(150.0, 140.0, 142.50).copy(signalQuality = DataQuality.UNAVAILABLE)
        assertEquals(Signal.WAIT, unavailable.signal)
        assertFalse(unavailable.signalAvailable)
    }

    @Test fun dayChangeUsesPrevCloseSafely() {
        assertEquals(10.0, quote(110.0, 90.0, 120.0, prevClose = 100.0).dayChangePct, 0.001)
        assertEquals(0.0, quote(110.0, 90.0, 120.0, prevClose = 0.0).dayChangePct, 0.001)
        assertEquals(0.0, quote(110.0, 90.0, 120.0, prevClose = Double.NaN).dayChangePct, 0.001)
    }

    @Test fun displaySnapshotDoesNotReplaceSignalPrice() {
        val q = quote(141.0, 140.0, 142.50).copy(
            display = PriceSnapshot(
                TradingSession.REGULAR, 200.0, null, 1L,
                Sources.YAHOO, DataQuality.DELAYED,
            ),
        )
        assertEquals(200.0, q.displayPrice!!, 0.001)
        assertEquals(141.0, q.price, 0.001)
        assertEquals(Signal.WAIT, q.signal)
        assertTrue(q.displaySource == Sources.YAHOO)
    }
}
