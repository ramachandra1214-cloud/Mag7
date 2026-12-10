package com.mag7pulse.tracker

import com.mag7pulse.tracker.analysis.Candle
import com.mag7pulse.tracker.analysis.CandleSeries
import com.mag7pulse.tracker.analysis.IntradayClassification
import com.mag7pulse.tracker.analysis.IntradayConfig
import com.mag7pulse.tracker.analysis.IntradayFlag
import com.mag7pulse.tracker.analysis.IntradayInput
import com.mag7pulse.tracker.analysis.IntradayIntelligenceEngine
import com.mag7pulse.tracker.analysis.Timeframe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IntradayEngineTest {
    private val today = TestData.todayEt()
    private val open = TestData.at(today, 9, 30)
    private val close = TestData.at(today, 16, 0)
    private val now = TestData.at(today, 11, 0)

    private fun series(
        count: Int = 60,
        start: Double = 100.0,
        step: Double = 0.8,
        lastVolume: Double = 1000.0,
        timeframe: Timeframe = Timeframe.M1,
        nowMillis: Long = now,
    ): CandleSeries {
        val duration = timeframe.durationMillis
        val lastStart = nowMillis - 2 * duration
        val first = lastStart - (count - 1) * duration
        val candles = (0 until count).map { i ->
            val close = start + step * i
            val open = close - step * 0.25
            val high = maxOf(open, close) + 0.5
            val low = minOf(open, close) - 0.5
            Candle(first + i * duration, open, high, low, close, if (i == count - 1) lastVolume else 1000.0)
        }
        return CandleSeries(timeframe, candles)
    }

    private fun input(
        one: CandleSeries? = series(),
        five: CandleSeries? = null,
        fifteen: CandleSeries? = null,
        previousHigh: Double? = 130.0,
        previousLow: Double? = 70.0,
        nowMillis: Long = now,
        provisional: Boolean = false,
        sessionClose: Long = close,
    ) = IntradayInput(
        symbol = "AAPL",
        nowMillis = nowMillis,
        sessionOpenMillis = open,
        sessionCloseMillis = sessionClose,
        previousDayHigh = previousHigh,
        previousDayLow = previousLow,
        previousDayClose = 100.0,
        oneMinute = one,
        fiveMinute = five,
        fifteenMinute = fifteen,
        feedLabel = "IEX — partial-market real-time",
        providerTimestampMillis = nowMillis,
        retrievalTimestampMillis = nowMillis,
        provisional = provisional,
    )

    @Test fun fastUpwardMovementIsUpwardMomentum() {
        val a = IntradayIntelligenceEngine.analyze(input(one = series(step = 1.2)))
        assertEquals(IntradayClassification.UPWARD_MOMENTUM, a.classification)
        assertTrue(a.change15m!! > 0.35)
        assertTrue(a.ema9!! > a.ema20!!)
    }

    @Test fun fastDownwardMovementIsDownwardMomentum() {
        val a = IntradayIntelligenceEngine.analyze(input(one = series(start = 180.0, step = -1.2)))
        assertEquals(IntradayClassification.DOWNWARD_MOMENTUM, a.classification)
        assertTrue(a.change15m!! < -0.35)
        assertTrue(a.ema9!! < a.ema20!!)
    }

    @Test fun suddenReversalIsReversalDeveloping() {
        val bars = mutableListOf<Candle>()
        val first = now - 2 * 60_000L - 59 * 60_000L
        for (i in 0 until 50) {
            val c = 100.0 + i
            bars += Candle(first + i * 60_000L, c - 0.2, c + 0.5, c - 0.5, c, 1000.0)
        }
        for (i in 0 until 10) {
            val c = 149.0 - i * 1.2
            bars += Candle(first + (50 + i) * 60_000L, c + 0.2, c + 0.5, c - 0.5, c, 1000.0)
        }
        val a = IntradayIntelligenceEngine.analyze(input(one = CandleSeries(Timeframe.M1, bars)))
        assertEquals(IntradayClassification.REVERSAL_DEVELOPING, a.classification)
        assertTrue(a.reversalDeveloping)
    }

    @Test fun falseBreakoutIsFlaggedWithoutInventingDirection() {
        val bars = mutableListOf<Candle>()
        val first = now - 2 * 60_000L - 59 * 60_000L
        for (i in 0 until 58) {
            bars += Candle(first + i * 60_000L, 100.0, 100.5, 99.5, 100.0, 1000.0)
        }
        bars += Candle(first + 58 * 60_000L, 100.0, 125.0, 100.0, 121.0, 1000.0)
        bars += Candle(first + 59 * 60_000L, 121.0, 125.0, 118.0, 119.0, 1000.0)
        val a = IntradayIntelligenceEngine.analyze(input(one = CandleSeries(Timeframe.M1, bars), previousHigh = 120.0))
        assertTrue(a.flags.contains(IntradayFlag.FAILED_BREAKOUT))
        assertFalse(a.breakout)
    }

    @Test fun sidewaysMarketIsNoClearDirection() {
        val a = IntradayIntelligenceEngine.analyze(input(one = series(step = 0.0, start = 100.0)))
        assertEquals(IntradayClassification.NO_CLEAR_INTRADAY_DIRECTION, a.classification)
    }

    @Test fun volumeSpikeIsFlagged() {
        val a = IntradayIntelligenceEngine.analyze(input(one = series(step = 0.6, lastVolume = 5000.0)))
        assertTrue(a.flags.contains(IntradayFlag.UNUSUAL_VOLUME))
    }

    @Test fun staleDataIsInsufficient() {
        val stale = series(nowMillis = now)
        val a = IntradayIntelligenceEngine.analyze(input(one = stale, nowMillis = now + 10 * 60_000L))
        assertEquals(IntradayClassification.INSUFFICIENT_DATA, a.classification)
    }

    @Test fun missingCandlesAreInsufficient() {
        val a = IntradayIntelligenceEngine.analyze(input(one = series(count = 10)))
        assertEquals(IntradayClassification.INSUFFICIENT_DATA, a.classification)
    }

    @Test fun incompleteFinalCandleIsExcluded() {
        val base = series(count = 60)
        val extra = Candle(now - 30_000L, 200.0, 201.0, 199.0, 200.0, 9999.0)
        val a = IntradayIntelligenceEngine.analyze(
            input(one = CandleSeries(Timeframe.M1, base.candles + extra), provisional = true),
        )
        assertEquals(60, a.completedBars)
        assertTrue(a.provisional)
    }

    @Test fun closedSessionIsInsufficient() {
        val a = IntradayIntelligenceEngine.analyze(input(nowMillis = close + 60_000L))
        assertEquals(IntradayClassification.INSUFFICIENT_DATA, a.classification)
        assertTrue(a.sessionClosed)
    }

    @Test fun earlyCloseBoundaryIsRespected() {
        val a = IntradayIntelligenceEngine.analyze(
            input(nowMillis = TestData.at(today, 13, 1), sessionClose = TestData.at(today, 13, 0)),
        )
        assertEquals(IntradayClassification.INSUFFICIENT_DATA, a.classification)
        assertTrue(a.sessionClosed)
    }

    @Test fun oneMinuteWinsWhenTimeframesConflict() {
        val one = series(step = 1.2)
        val five = series(step = -1.2, timeframe = Timeframe.M5)
        val a = IntradayIntelligenceEngine.analyze(input(one = one, five = five))
        assertEquals(Timeframe.M1, a.usedTimeframe)
        assertEquals(IntradayClassification.UPWARD_MOMENTUM, a.classification)
        assertTrue(a.timeframeConflict)
        assertTrue(a.timeframeSummary.contains("1m UP"))
        assertTrue(a.timeframeSummary.contains("5m DOWN"))
    }

    @Test fun fiveMinuteFallbackWorksWithoutOneMinute() {
        val five = series(count = 40, step = 0.8, timeframe = Timeframe.M5)
        val a = IntradayIntelligenceEngine.analyze(input(one = null, five = five))
        assertEquals(Timeframe.M5, a.usedTimeframe)
        assertTrue(a.completedBars >= 12)
    }

    @Test fun invalidSessionIsInsufficient() {
        val a = IntradayIntelligenceEngine.analyze(
            input(nowMillis = now).copy(sessionOpenMillis = 0L, sessionCloseMillis = 0L),
        )
        assertEquals(IntradayClassification.INSUFFICIENT_DATA, a.classification)
    }

    @Test fun duplicateIntradayNotificationsAreSuppressed() {
        assertFalse(IntradayNotifier.shouldNotify(null, IntradayClassification.UPWARD_MOMENTUM))
        assertFalse(IntradayNotifier.shouldNotify("UPWARD_MOMENTUM", IntradayClassification.UPWARD_MOMENTUM))
        assertTrue(IntradayNotifier.shouldNotify("NO_CLEAR_INTRADAY_DIRECTION", IntradayClassification.UPWARD_MOMENTUM))
        assertFalse(IntradayNotifier.shouldNotify("UPWARD_MOMENTUM", IntradayClassification.NO_CLEAR_INTRADAY_DIRECTION))
    }

    @Test fun thresholdConfigIsHonored() {
        val a = IntradayIntelligenceEngine.analyze(
            input(one = series(step = 0.8)),
            IntradayConfig(directionalThresholdPercent = 99.0),
        )
        assertFalse(a.classification == IntradayClassification.UPWARD_MOMENTUM)
    }
}
