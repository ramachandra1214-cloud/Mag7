package com.mag7pulse.tracker

import com.mag7pulse.tracker.analysis.BacktestConfig
import com.mag7pulse.tracker.analysis.BacktestEngine
import com.mag7pulse.tracker.analysis.Candle
import com.mag7pulse.tracker.analysis.Timeframe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BacktestTest {
    private fun trendCandles(count: Int = 300, step: Double = 2.0): List<Candle> {
        val now = System.currentTimeMillis()
        val duration = Timeframe.DAILY.durationMillis
        val last = now - 2 * duration
        val first = last - (count - 1) * duration
        return (0 until count).map { i ->
            val close = 100.0 + step * i
            val open = close - step * 0.4
            val high = maxOf(open, close) + 1.0
            val low = minOf(open, close) - 1.0
            val volume = if (i % 2 == 0) 3000.0 else 1000.0
            Candle(first + i * duration, open, high, low, close, volume)
        }
    }

    @Test fun backtestProducesChronologicalTradesAndMetrics() {
        val r = BacktestEngine.run("TEST", trendCandles(), BacktestConfig())
        assertTrue(r.enhancedTrades.isNotEmpty())
        assertTrue(r.baselineTrades.isNotEmpty())
        assertTrue(r.enhanced.barsEvaluated > 0)
        assertTrue(r.enhanced.directionalSignals <= r.enhanced.barsEvaluated)
        assertTrue(r.enhanced.directionalAccuracy in 0.0..100.0)
        assertTrue(r.enhanced.falseSignalRate in 0.0..100.0)
        assertTrue(r.enhanced.maxDrawdownPct >= 0.0)
        assertNotNull(r.enhancedTrades.first())
    }

    @Test fun futureCandlesDoNotChangeEarlierSignals() {
        val candles = trendCandles()
        val end = 260
        val a = BacktestEngine.run("TEST", candles, BacktestConfig(), evaluationEndIndex = end)
        val modified = candles.mapIndexed { i, c ->
            if (i > end + 1) c.copy(close = c.close * 3.0, high = c.high * 3.0, low = c.low * 3.0) else c
        }
        val b = BacktestEngine.run("TEST", modified, BacktestConfig(), evaluationEndIndex = end)
        assertEquals(a.enhancedTrades, b.enhancedTrades)
        assertEquals(a.baselineTrades, b.baselineTrades)
    }

    @Test fun notEnoughHistoryIsRejected() {
        var threw = false
        try {
            BacktestEngine.run("TEST", trendCandles(50), BacktestConfig())
        } catch (_: IllegalArgumentException) {
            threw = true
        }
        assertTrue(threw)
    }

    @Test fun metricsAreDeterministic() {
        val candles = trendCandles()
        val a = BacktestEngine.run("TEST", candles, BacktestConfig(), evaluationEndIndex = 270)
        val b = BacktestEngine.run("TEST", candles, BacktestConfig(), evaluationEndIndex = 270)
        assertEquals(a.enhanced, b.enhanced)
        assertEquals(a.baseline, b.baseline)
    }
}
