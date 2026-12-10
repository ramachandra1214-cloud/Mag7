package com.mag7pulse.tracker.analysis

import com.mag7pulse.tracker.Signal

/**
 * Deterministic multi-factor analysis engine. It produces a directional
 * classification, not a probability or a trade recommendation.
 */
object MarketAnalysisEngine {
    fun analyze(input: AnalysisInput, config: AnalysisConfig = AnalysisConfig()): SignalAnalysis {
        val trend = TrendAnalyzer.analyze(input, config)
        val momentum = MomentumAnalyzer.analyze(input, config)
        val volume = VolumeAnalyzer.analyze(input, config)
        val volatility = VolatilityAnalyzer.analyze(input, config)
        val levels = SupportResistanceAnalyzer.analyze(input, config)
        val regime = MarketRegimeAnalyzer.analyze(trend, volatility)
        val scoring = SignalScoringEngine.score(trend, momentum, volume, volatility, levels, config)
        val decision = SignalDecisionEngine.decide(
            input, config, trend, momentum, volume, volatility, levels, regime, scoring,
        )
        return SignalExplanationGenerator.build(
            input, decision, scoring, trend, momentum, volume, volatility, levels, regime,
        )
    }

    fun waitAnalysis(input: AnalysisInput, reason: String, config: AnalysisConfig = AnalysisConfig()): SignalAnalysis {
        val unknownTrend = TimeframeTrend(Timeframe.DAILY, TrendDirection.UNKNOWN, 0.0, null, null, null, null, null, null, null, false)
        val trend = TrendAnalysis(unknownTrend, unknownTrend, unknownTrend, unknownTrend, TrendDirection.UNKNOWN, 0.0, 0, emptyList(), listOf(reason))
        val momentum = MomentumAnalysis(null, null, null, null, null, null, null, MomentumStatus.UNKNOWN, 0.0, 0.0, false, emptyList(), listOf(reason))
        val volume = VolumeAnalysis(null, null, null, VolumeStatus.UNAVAILABLE, 0.0, 0.0, false, emptyList(), listOf(reason))
        val volatility = VolatilityAnalysis(null, null, null, null, null, false, 0.0, false, emptyList(), listOf(reason))
        val levels = SupportResistanceAnalysis(null, null, null, emptyList(), emptyList(), null, null, false, false, null, 0.0, 0.0, false, emptyList(), listOf(reason))
        val regime = MarketRegimeAnalysis(MarketRegime.UNKNOWN, TrendDirection.UNKNOWN, null, null, listOf(reason))
        val scoring = ScoringResult(emptyList(), 0.0, 0.0, 0.0, 0.0, 0.0, emptyList())
        val decision = DecisionResult(Signal.WAIT, emptyList(), listOf(reason))
        return SignalExplanationGenerator.build(input, decision, scoring, trend, momentum, volume, volatility, levels, regime)
    }
}
