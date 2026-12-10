package com.mag7pulse.tracker

import com.mag7pulse.tracker.analysis.ReferenceLevelCalculator
import com.mag7pulse.tracker.analysis.ReferenceLevelKind
import com.mag7pulse.tracker.analysis.ReferenceLevelStatus
import com.mag7pulse.tracker.analysis.Timeframe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReferenceLevelTest {
    private val today = TestData.todayEt()
    private val now = TestData.at(today, 11, 0)

    @Test
    fun levelsCarryMethodPeriodSourceTimestampAndStatus() {
        val daily = TestData.series(Timeframe.DAILY, 60, 700.0, 0.2, now).let { base ->
            base.copy(candles = base.candles.mapIndexed { i, c ->
                if (i % 10 == 5) c.copy(high = c.high + 5.0, low = c.low - 5.0) else c
            })
        }
        val m5 = TestData.series(Timeframe.M5, 30, 710.0, 0.1, now)
        val levels = ReferenceLevelCalculator.build(
            levels = Levels(713.0, 730.0, 720.0, today.minusDays(1)),
            daily = daily,
            m5 = m5,
            currentPrice = 712.0,
            nowMillis = now,
            source = "YAHOO",
        )
        val previousLow = levels.first { it.kind == ReferenceLevelKind.PREVIOUS_DAY_LOW }
        assertEquals(713.0, previousLow.price, 1e-9)
        assertEquals(ReferenceLevelStatus.BROKEN, previousLow.status)
        assertTrue(previousLow.method.contains("session low"))
        assertTrue(previousLow.period.contains(today.minusDays(1).toString()))
        assertEquals("YAHOO", previousLow.source)
        assertNotNull(previousLow.timestampMillis)
        assertTrue(previousLow.detail.contains("not a guaranteed", ignoreCase = true))

        val previousHigh = levels.first { it.kind == ReferenceLevelKind.PREVIOUS_DAY_HIGH }
        assertEquals(ReferenceLevelStatus.CURRENT, previousHigh.status)
        assertTrue(levels.any { it.kind == ReferenceLevelKind.SWING_LOW || it.kind == ReferenceLevelKind.SWING_HIGH })
        assertTrue(levels.any { it.kind == ReferenceLevelKind.SESSION_VWAP })
        assertTrue(levels.all { it.method.isNotBlank() && it.period.isNotBlank() && it.source.isNotBlank() })
    }

    @Test
    fun oldLevelsAreMarkedStale() {
        val old = today.minusDays(45)
        val levels = ReferenceLevelCalculator.build(
            levels = Levels(713.0, 730.0, 720.0, old),
            daily = null,
            m5 = null,
            currentPrice = 712.0,
            nowMillis = now,
            source = "YAHOO",
        )
        assertTrue(levels.isNotEmpty())
        assertTrue(levels.filter { it.kind == ReferenceLevelKind.PREVIOUS_DAY_LOW }.all {
            it.status == ReferenceLevelStatus.STALE
        })
    }

    @Test
    fun unavailablePriceProducesNoReferenceLevels() {
        val levels = ReferenceLevelCalculator.build(
            levels = Levels(713.0, 730.0, 720.0, today),
            daily = null,
            m5 = null,
            currentPrice = 0.0,
            nowMillis = now,
            source = "YAHOO",
        )
        assertTrue(levels.isEmpty())
    }

    @Test
    fun levelsDoNotUseForecastOrSafePriceLanguage() {
        val levels = ReferenceLevelCalculator.build(
            levels = Levels(713.0, 730.0, 720.0, today.minusDays(1)),
            daily = TestData.series(Timeframe.DAILY, 60, 700.0, 0.2, now),
            m5 = null,
            currentPrice = 712.0,
            nowMillis = now,
            source = "YAHOO",
        )
        assertFalse(levels.any { it.detail.contains("safe to", ignoreCase = true) })
        assertFalse(levels.any { it.detail.contains("will bounce", ignoreCase = true) })
    }
}
