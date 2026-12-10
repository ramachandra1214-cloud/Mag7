package com.mag7pulse.tracker

import com.mag7pulse.tracker.analysis.Candle
import com.mag7pulse.tracker.analysis.CandleSeries
import com.mag7pulse.tracker.analysis.MarketDataValidator
import com.mag7pulse.tracker.analysis.Timeframe
import com.mag7pulse.tracker.analysis.ValidationCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MarketDataValidatorTest {
    private val now = System.currentTimeMillis()

    @Test fun validSeriesIsAccepted() {
        val r = MarketDataValidator.validate(TestData.series(Timeframe.DAILY, 60, now = now), now)
        assertTrue(r.valid)
        assertTrue(r.completed.size >= 59)
    }

    @Test fun unfinishedLastCandleIsDropped() {
        val duration = Timeframe.M5.durationMillis
        val start = now - 10 * duration
        val candles = (0 until 10).map { i ->
            val c = 100.0 + i
            Candle(start + i * duration, c, c + 1, c - 1, c, 1000.0)
        }
        val incomplete = candles + Candle(now - duration / 2, 110.0, 111.0, 109.0, 110.0, 1000.0)
        val r = MarketDataValidator.validate(CandleSeries(Timeframe.M5, incomplete), now)
        assertEquals(10, r.completed.size)
        assertTrue(r.issues.any { it.category == ValidationCategory.INCOMPLETE_CANDLE })
    }

    @Test fun outOfOrderCandlesAreRejected() {
        val s = TestData.series(Timeframe.H1, 10, now = now)
        val r = MarketDataValidator.validate(s.copy(candles = s.candles.reversed()), now)
        assertFalse(r.valid)
        assertTrue(r.issues.any { it.category == ValidationCategory.ORDERING })
    }

    @Test fun duplicateCandlesAreRejected() {
        val s = TestData.series(Timeframe.H1, 10, now = now)
        val dup = s.candles.toMutableList().also { it[5] = it[4].copy(close = it[4].close + 1) }
        val r = MarketDataValidator.validate(s.copy(candles = dup), now)
        assertFalse(r.valid)
        assertTrue(r.issues.any { it.category == ValidationCategory.DUPLICATE })
    }

    @Test fun invalidOhlcIsRejected() {
        val s = TestData.series(Timeframe.H1, 10, now = now)
        val bad = s.candles.toMutableList().also { it[3] = it[3].copy(high = it[3].low - 1.0) }
        val r = MarketDataValidator.validate(s.copy(candles = bad), now)
        assertFalse(r.valid)
        assertTrue(r.issues.any { it.category == ValidationCategory.INVALID_PRICE })
    }

    @Test fun staleDailyDataLowersQuality() {
        val old = now - 20L * 24 * 60 * 60_000L
        val s = TestData.series(Timeframe.DAILY, 30, now = old)
        val r = MarketDataValidator.validate(s, now)
        assertTrue(r.issues.any { it.category == ValidationCategory.STALE })
        assertTrue(r.dataQuality < 100.0)
    }

    @Test fun missingVolumeIsReportedWhenRequired() {
        val s = TestData.series(Timeframe.M15, 30, now = now, volume = 0.0, lastVolumeMultiplier = 0.0)
        val r = MarketDataValidator.validate(s, now, requireVolume = true)
        assertFalse(r.valid)
        assertTrue(r.issues.any { it.category == ValidationCategory.MISSING_VOLUME })
    }

    @Test fun emptySeriesIsInvalid() {
        val r = MarketDataValidator.validate(null, now)
        assertFalse(r.valid)
        assertEquals(0, r.completed.size)
    }
}
