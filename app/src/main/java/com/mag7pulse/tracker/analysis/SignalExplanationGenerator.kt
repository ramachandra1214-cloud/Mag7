package com.mag7pulse.tracker.analysis

import com.mag7pulse.tracker.Signal

object SignalExplanationGenerator {
    fun build(
        input: AnalysisInput,
        decision: DecisionResult,
        scoring: ScoringResult,
        trend: TrendAnalysis,
        momentum: MomentumAnalysis,
        volume: VolumeAnalysis,
        volatility: VolatilityAnalysis,
        levels: SupportResistanceAnalysis,
        regime: MarketRegimeAnalysis,
    ): SignalAnalysis {
        val forReasons = (decision.reasonsFor + trend.reasonsFor + momentum.reasonsFor + volume.reasonsFor + levels.reasonsFor)
            .distinct().take(8)
        val againstReasons = (decision.reasonsAgainst + trend.reasonsAgainst + momentum.reasonsAgainst + volume.reasonsAgainst +
            volatility.reasonsAgainst + levels.reasonsAgainst + regime.reasons)
            .distinct().take(8)
        return SignalAnalysis(
            signal = decision.signal,
            bullishScore = scoring.bullishScore,
            bearishScore = scoring.bearishScore,
            difference = scoring.difference,
            confidence = scoring.confidence,
            dataQualityScore = scoring.dataQualityScore,
            regime = regime.regime,
            trendDirection = trend.direction,
            momentumStatus = momentum.status,
            volumeStatus = volume.status,
            support = levels.previousDayLow,
            resistance = levels.previousDayHigh,
            reasonsFor = forReasons,
            reasonsAgainst = againstReasons,
            factorScores = scoring.factors,
            unavailableFactors = scoring.unavailableFactors,
            dataTimestampMillis = input.regularTimestampMillis,
            calculatedAtMillis = input.nowMillis,
            trend = trend,
            momentum = momentum,
            volume = volume,
            volatility = volatility,
            levels = levels,
            regimeAnalysis = regime,
            decisionDiagnostics = decision.diagnostics,
        )
    }
}
