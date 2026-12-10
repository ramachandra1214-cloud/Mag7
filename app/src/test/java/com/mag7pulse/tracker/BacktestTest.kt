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

    @Test fun diagnosticsCountCandidatesAndRejections() {
        val r = BacktestEngine.run("TEST", trendCandles(), BacktestConfig())
        assertTrue(r.enhancedDiagnostics.candidateBullish + r.enhancedDiagnostics.candidateBearish > 0)
        assertTrue(r.enhancedDiagnostics.checkFailures.isNotEmpty())
        assertTrue(r.enhancedDiagnostics.barsEvaluated > 0)
    }

    @Test fun multiTimeframeBacktestUsesAllInputs() {
        val daily = TestData.series(Timeframe.DAILY, 300, 100.0, 0.5, System.currentTimeMillis())
        val lastDay = java.time.Instant.ofEpochMilli(daily.candles[daily.size - 2].startMillis)
            .atZone(TestData.NY).toLocalDate()
        fun intraday(tf: Timeframe, count: Int, hour: Int, minute: Int): List<Candle> {
            val last = TestData.at(lastDay, hour, minute)
            return (0 until count).map { i ->
                val start = last - (count - 1 - i) * tf.durationMillis
                val close = 100.0 + i * 0.05
                Candle(start, close - 0.02, close + 0.10, close - 0.10, close, 1000.0)
            }
        }
        val r = BacktestEngine.runMultiTimeframe(
            "TEST", daily.candles,
            intraday(Timeframe.H1, 60, 15, 0),
            intraday(Timeframe.M15, 40, 15, 45),
            intraday(Timeframe.M5, 40, 15, 55),
            BacktestConfig(),
            evaluationStartIndex = daily.size - 3,
            evaluationEndIndex = daily.size - 2,
        )
        assertEquals("daily+h1+15m+5m", r.timeframeMode)
        assertTrue((r.enhancedDiagnostics.timeframeCoverage["h1"] ?: 0) > 0)
        assertTrue((r.enhancedDiagnostics.timeframeCoverage["m15"] ?: 0) > 0)
        assertTrue((r.enhancedDiagnostics.timeframeCoverage["m5"] ?: 0) > 0)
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
