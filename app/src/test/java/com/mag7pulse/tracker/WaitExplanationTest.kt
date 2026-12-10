package com.mag7pulse.tracker

import com.mag7pulse.tracker.analysis.AnalysisInput
import com.mag7pulse.tracker.analysis.DecisionCheck
import com.mag7pulse.tracker.analysis.DecisionDiagnostics
import com.mag7pulse.tracker.analysis.MarketAnalysisEngine
import com.mag7pulse.tracker.analysis.MarketRegime
import com.mag7pulse.tracker.analysis.MomentumStatus
import com.mag7pulse.tracker.analysis.SignalAnalysis
import com.mag7pulse.tracker.analysis.Timeframe
import com.mag7pulse.tracker.analysis.TrendDirection
import com.mag7pulse.tracker.analysis.VolumeStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WaitExplanationTest {
    private val now = V16TestData.now

    private fun input(volume: Double = 3.0): AnalysisInput = TestData.input(
        symbol = "AAPL",
        price = 232.0,
        previousDayHigh = 230.5,
        previousDayLow = 228.5,
        daily = TestData.series(Timeframe.DAILY, 260, 100.0, 0.5, now, lastVolumeMultiplier = volume),
        hourly = TestData.series(Timeframe.H1, 120, 200.0, 0.25, now),
        m15 = TestData.series(Timeframe.M15, 80, 220.0, 0.12, now),
        m5 = TestData.series(Timeframe.M5, 60, 225.0, 0.08, now, lastVolumeMultiplier = volume),
        now = now,
    )

    private fun quote(a: SignalAnalysis): Quote =
        V16TestData.quoteWithSignal("AAPL", Signal.WAIT).copy(
            analysis = a,
            signalQuality = DataQuality.DELAYED,
            freshness = QuoteFreshness(
                FreshnessState.FRESH, now - 30_000L, 30_000L, 60_000L,
                TradingSession.REGULAR, "test",
            ),
        )

    @Test fun noBreakoutCandidateExplainsPriorDayRange() {
        val flat = MarketAnalysisEngine.analyze(
            TestData.input(
                "SPY", 100.0, 101.0, 99.0,
                TestData.series(Timeframe.DAILY, 260, 100.0, 0.0, now),
                TestData.series(Timeframe.H1, 120, 100.0, 0.0, now),
                TestData.series(Timeframe.M15, 80, 100.0, 0.0, now),
                TestData.series(Timeframe.M5, 60, 100.0, 0.0, now),
                now,
            ),
        )
        val q = quote(flat)
        assertEquals("Inside prior-day range", WaitExplanation.short(q))
        assertTrue(WaitExplanation.full(q).contains("inside the previous completed day's range"))
    }

    @Test fun actualFailedCheckValuesAreShown() {
        val checks = listOf(
            DecisionCheck("volume", "Volume", false, "Volume ratio 0.70x below required 1.20x"),
            DecisionCheck("distance", "Distance", false, "Distance 0.19 ATR below required 0.75"),
            DecisionCheck("confidence", "Confidence", false, "Confidence 42 below required 55"),
        )
        val a = SignalAnalysis(
            signal = Signal.WAIT,
            bullishScore = 40.0,
            bearishScore = 20.0,
            difference = 20.0,
            confidence = 42.0,
            dataQualityScore = 90.0,
            regime = MarketRegime.SIDEWAYS,
            trendDirection = TrendDirection.NEUTRAL,
            momentumStatus = MomentumStatus.NEUTRAL,
            volumeStatus = VolumeStatus.WEAK,
            support = 90.0,
            resistance = 110.0,
            reasonsFor = emptyList(),
            reasonsAgainst = emptyList(),
            factorScores = emptyList(),
            unavailableFactors = emptyList(),
            dataTimestampMillis = now,
            calculatedAtMillis = now,
            decisionDiagnostics = DecisionDiagnostics(
                candidate = "BULLISH",
                basis = "BREAKOUT",
                checks = checks,
                rejectionReasons = checks.map { it.detail },
                appliedThresholds = listOf("confidence>=55", "distance>=0.75"),
            ),
        )
        val q = quote(a)
        val full = WaitExplanation.full(q)
        checks.forEach { assertTrue("missing ${it.detail} in $full", full.contains(it.detail)) }
        assertEquals("Volume weak", WaitExplanation.short(q))
    }

    @Test fun staleIsNotDescribedAsMarketFailure() {
        val q = V16TestData.quoteWithSignal("AAPL", Signal.WAIT, FreshnessState.STALE)
        assertEquals("Stale quote", WaitExplanation.short(q))
        assertTrue(WaitExplanation.full(q).contains("stale"))
    }

    @Test fun unavailableIsNotDescribedAsMarketFailure() {
        val q = V16TestData.quoteWithSignal("AAPL", Signal.WAIT, FreshnessState.UNAVAILABLE)
        assertEquals("Quote timestamp unavailable", WaitExplanation.short(q))
        assertTrue(WaitExplanation.full(q).contains("timestamp is missing"))
    }

    @Test fun everySignalTransitionHasAnExplanation() {
        val transitions = listOf(
            Signal.CALL to Signal.WAIT,
            Signal.CALL to Signal.PUT,
            Signal.PUT to Signal.WAIT,
            Signal.PUT to Signal.CALL,
            Signal.WAIT to Signal.CALL,
            Signal.WAIT to Signal.PUT,
        )
        transitions.forEach { (from, to) ->
            val text = WaitExplanation.change(from, to)
            assertTrue(text.isNotBlank())
            assertTrue(text.contains("Review market conditions"))
        }
    }
}
