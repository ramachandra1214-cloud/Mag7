package com.mag7pulse.tracker

import com.mag7pulse.tracker.analysis.Candle
import com.mag7pulse.tracker.analysis.TechnicalIndicatorCalculator as T
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IndicatorsTest {
    @Test fun smaUsesOnlyPastValues() {
        val out = T.sma(listOf(1.0, 2.0, 3.0, 4.0, 5.0), 3)
        assertNull(out[0]); assertNull(out[1])
        assertEquals(2.0, out[2]!!, 1e-9)
        assertEquals(3.0, out[3]!!, 1e-9)
        assertEquals(4.0, out[4]!!, 1e-9)
    }

    @Test fun emaSeedsWithSmaAndFollowsValues() {
        val out = T.ema(listOf(1.0, 2.0, 3.0, 4.0, 5.0), 3)
        assertEquals(2.0, out[2]!!, 1e-9)
        assertEquals(3.0, out[3]!!, 1e-9)
        assertEquals(4.0, out[4]!!, 1e-9)
    }

    @Test fun rsiAllGainsIsHundred() {
        val out = T.rsi((1..40).map { it.toDouble() }, 14)
        assertEquals(100.0, out.last()!!, 1e-9)
    }

    @Test fun rsiAllLossesIsZero() {
        val out = T.rsi((40 downTo 1).map { it.toDouble() }, 14)
        assertEquals(0.0, out.last()!!, 1e-9)
    }

    @Test fun macdPositiveInUptrend() {
        val out = T.macd((1..100).map { it.toDouble() })
        assertTrue(out.line.last()!! > 0.0)
        assertNotNull(out.signal.last())
        assertNotNull(out.histogram.last())
    }

    @Test fun atrCalculatesTrueRange() {
        val candles = listOf(
            Candle(1, 9.0, 10.0, 8.0, 9.0, 100.0),
            Candle(2, 9.0, 11.0, 9.0, 10.0, 100.0),
            Candle(3, 10.0, 12.0, 10.0, 11.0, 100.0),
            Candle(4, 11.0, 13.0, 11.0, 12.0, 100.0),
        )
        val atr = T.atr(candles, 2)
        assertEquals(2.0, atr[1]!!, 1e-9)
        assertNotNull(atr.last())
    }

    @Test fun bollingerBandsWrapMiddle() {
        val out = T.bollinger((1..40).map { it.toDouble() }, 20, 2.0)
        val i = 39
        assertTrue(out.upper[i]!! > out.middle[i]!!)
        assertTrue(out.lower[i]!! < out.middle[i]!!)
        assertTrue(out.width[i]!! > 0.0)
    }

    @Test fun adxRisesInStrongTrend() {
        val candles = (0 until 60).map { i ->
            val c = 100.0 + i
            Candle(i.toLong(), c - 0.2, c + 1.0, c - 1.0, c, 1000.0)
        }
        val out = T.adx(candles, 14)
        assertTrue(out.adx.last()!! > 25.0)
        assertTrue(out.plusDi.last()!! > out.minusDi.last()!!)
    }

    @Test fun rocAndRelativeVolume() {
        assertEquals(25.0, T.roc(listOf(80.0, 90.0, 100.0), 2)!!, 1e-9)
        assertEquals(3.0, T.relativeVolume((1..20).map { 100.0 } + listOf(300.0), 20)!!, 1e-9)
        assertNull(T.relativeVolume(listOf(100.0), 20))
    }

    @Test fun vwapUsesVolumeWeightedTypicalPrice() {
        val candles = listOf(
            Candle(1, 10.0, 10.0, 10.0, 10.0, 100.0),
            Candle(2, 20.0, 20.0, 20.0, 20.0, 100.0),
        )
        assertEquals(15.0, T.vwap(candles)!!, 1e-9)
        assertNull(T.vwap(candles.map { it.copy(volume = 0.0) }))
    }

    @Test fun swingHighsAndLowsUseConfirmedBars() {
        val candles = listOf(
            Candle(1, 10.0, 11.0, 9.0, 10.0, 1.0),
            Candle(2, 10.0, 15.0, 10.0, 14.0, 1.0),
            Candle(3, 14.0, 13.0, 11.0, 12.0, 1.0),
            Candle(4, 12.0, 14.0, 8.0, 9.0, 1.0),
            Candle(5, 9.0, 10.0, 7.0, 8.0, 1.0),
            Candle(6, 8.0, 9.0, 7.5, 8.5, 1.0),
        )
        assertTrue(T.swingHighs(candles, 1).contains(15.0))
        assertTrue(T.swingLows(candles, 1).contains(7.0))
    }

    @Test fun slopeIsPercentChange() {
        assertEquals(10.0, T.slope(listOf(100.0, null, 110.0), 5)!!, 1e-9)
        assertNull(T.slope(listOf(null, null), 5))
    }
}
