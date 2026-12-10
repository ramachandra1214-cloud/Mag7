package com.mag7pulse.tracker

import com.mag7pulse.tracker.analysis.AnalysisConfig
import com.mag7pulse.tracker.analysis.Candle
import com.mag7pulse.tracker.analysis.CandleSeries
import com.mag7pulse.tracker.analysis.MarketAnalysisEngine
import com.mag7pulse.tracker.analysis.SupportResistanceAnalyzer
import com.mag7pulse.tracker.analysis.Timeframe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DecisionDiagnosticsTest {
    private val now = System.currentTimeMillis()

    @Test fun waitRecordsActualFailedChecks() {
        val flatDaily = TestData.series(Timeframe.DAILY, 260, 100.0, 0.0, now)
        val flatHourly = TestData.series(Timeframe.H1, 120, 100.0, 0.0, now)
        val flatM15 = TestData.series(Timeframe.M15, 80, 100.0, 0.0, now)
        val flatM5 = TestData.series(Timeframe.M5, 60, 100.0, 0.0, now)
        val a = MarketAnalysisEngine.analyze(
            TestData.input("SPY", 100.0, 101.0, 99.0, flatDaily, flatHourly, flatM15, flatM5, now),
        )
        assertEquals(Signal.WAIT, a.signal)
        assertNotNull(a.decisionDiagnostics)
        val d = a.decisionDiagnostics!!
        assertEquals("NONE", d.candidate)
        assertTrue(d.failedChecks.isNotEmpty())
        assertTrue(d.failedChecks.any { it.id == "outside_range" })
        assertTrue(d.appliedThresholds.any { it.startsWith("confidence") })
        assertTrue(d.rejectionReasons.isNotEmpty())
    }

    @Test fun callRecordsPassedChecksAndThresholds() {
        val input = TestData.input(
            "AAPL", 232.0, 230.5, 228.5,
            TestData.series(Timeframe.DAILY, 260, 100.0, 0.5, now),
            TestData.series(Timeframe.H1, 120, 200.0, 0.25, now),
            TestData.series(Timeframe.M15, 80, 220.0, 0.12, now),
            TestData.series(Timeframe.M5, 60, 225.0, 0.08, now),
            now,
        )
        val a = MarketAnalysisEngine.analyze(input)
        assertEquals(Signal.CALL, a.signal)
        val d = a.decisionDiagnostics!!
        assertEquals("BULLISH", d.candidate)
        assertEquals("BREAKOUT", d.basis)
        assertTrue(d.failedChecks.isEmpty())
        assertTrue(d.checks.any { it.id == "volume" && it.passed })
        assertTrue(d.appliedThresholds.any { it.startsWith("bullishScore") })
    }

    @Test fun trendCandidateDoesNotRequireBreakoutWhenEnabled() {
        val input = TestData.input(
            "AAPL", 229.0, 230.5, 228.5,
            TestData.series(Timeframe.DAILY, 260, 100.0, 0.5, now),
            TestData.series(Timeframe.H1, 120, 200.0, 0.25, now),
            TestData.series(Timeframe.M15, 80, 220.0, 0.12, now),
            TestData.series(Timeframe.M5, 60, 225.0, 0.08, now),
            now,
        )
        val a = MarketAnalysisEngine.analyze(input, AnalysisConfig(allowNonBreakoutDirectional = true))
        val d = a.decisionDiagnostics!!
        assertEquals("BULLISH", d.candidate)
        assertEquals("TREND", d.basis)
        assertTrue(d.checks.any { it.id == "failed_breakout" && it.passed })
    }

    @Test fun failedBreakoutLookbackIsConfigurable() {
        val base = TestData.series(Timeframe.DAILY, 70, 100.0, 0.0, now).candles.toMutableList()
        base[base.lastIndex - 1] = base[base.lastIndex - 1].copy(high = 105.0, low = 90.0, close = 95.0)
        base[base.lastIndex] = base[base.lastIndex].copy(high = 100.0, low = 90.0, close = 99.0)
        val last = base.last()
        val clock = last.startMillis + 2 * Timeframe.DAILY.durationMillis
        val input = TestData.input(
            "AAPL", 99.0, 100.0, 90.0,
            daily = CandleSeries(Timeframe.DAILY, base),
            now = clock,
        )
        val short = SupportResistanceAnalyzer.analyze(input, AnalysisConfig(failedBreakoutLookback = 1))
        val long = SupportResistanceAnalyzer.analyze(input, AnalysisConfig(failedBreakoutLookback = 3))
        assertFalse(short.failedBreakout)
        assertTrue(long.failedBreakout)
    }
}
