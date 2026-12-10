package com.mag7pulse.tracker.analysis

import com.mag7pulse.tracker.Signal

data class DecisionResult(
    val signal: Signal,
    val reasonsFor: List<String>,
    val reasonsAgainst: List<String>,
)

object SignalDecisionEngine {
    fun decide(
        input: AnalysisInput,
        config: AnalysisConfig,
        trend: TrendAnalysis,
        momentum: MomentumAnalysis,
        volume: VolumeAnalysis,
        volatility: VolatilityAnalysis,
        levels: SupportResistanceAnalysis,
        regime: MarketRegimeAnalysis,
        scoring: ScoringResult,
    ): DecisionResult {
        val reasonsFor = mutableListOf<String>()
        val reasonsAgainst = mutableListOf<String>()
        fun wait(reason: String): DecisionResult {
            reasonsAgainst += reason
            return DecisionResult(Signal.WAIT, emptyList(), reasonsAgainst.distinct())
        }
        if (input.regularPrice <= 0.0 || !input.regularPrice.isFinite()) return wait("Regular-session price is unavailable")
        if (levels.previousDayHigh == null || levels.previousDayLow == null) return wait("Previous completed day levels are unavailable")
        if (scoring.dataQualityScore < config.minDataQuality) return wait("Data quality ${"%.0f".format(scoring.dataQualityScore)} is below the required threshold")
        if (regime.regime == MarketRegime.HIGH_VOLATILITY) return wait("Market regime is high-volatility/unstable")
        if (regime.regime == MarketRegime.SIDEWAYS) return wait("Market is sideways; trend-following signals are suppressed")
        if (trend.availableTimeframes < config.minTimeframesForDirectional) return wait("Insufficient independent timeframes for a directional signal")
        if (config.requireVolumeConfirmation && !volume.available) return wait("Volume confirmation is unavailable")
        if (config.requireMomentumConfirmation && !momentum.available) return wait("Momentum confirmation is unavailable")

        val high = levels.previousDayHigh
        val low = levels.previousDayLow
        val bullishCandidate = input.regularPrice > high
        val bearishCandidate = input.regularPrice < low
        if (!bullishCandidate && !bearishCandidate) {
            return wait("Regular price is inside previous day's support/resistance range")
        }
        if (bullishCandidate) {
            if (trend.daily.direction == TrendDirection.BEARISH) return wait("Daily trend conflicts with the bullish breakout")
            if (trend.hourly.available && trend.hourly.direction == TrendDirection.BEARISH) return wait("1-hour trend conflicts with the bullish breakout")
            if (momentum.status != MomentumStatus.BULLISH) return wait("Momentum does not confirm the bullish breakout")
            if (config.requireVolumeConfirmation && volume.status != VolumeStatus.CONFIRMED_BULLISH) return wait("Volume does not confirm the bullish breakout")
            if (levels.failedBreakout) return wait("Recent failed breakout above resistance")
            if (scoring.bullishScore < config.minBullishScore) return wait("Bullish score ${"%.1f".format(scoring.bullishScore)} is below threshold")
            if (scoring.bearishScore > config.maxOpposingScore) return wait("Bearish evidence ${"%.1f".format(scoring.bearishScore)} is too strong")
            if (scoring.difference < config.minScoreDifference) return wait("Bullish and bearish evidence are too close")
            if (scoring.confidence < config.minConfidence) return wait("Confidence ${"%.1f".format(scoring.confidence)} is below threshold")
            val distance = levels.distanceToOpposingLevelAtr
            if (distance != null && distance < config.maxDistanceToOpposingLevelAtr) {
                return wait("Price is too close to the next resistance")
            }
            reasonsFor += "Regular price is above previous day's high"
            reasonsFor += trend.reasonsFor.take(2)
            reasonsFor += momentum.reasonsFor.take(2)
            reasonsFor += volume.reasonsFor.take(1)
            return DecisionResult(Signal.CALL, reasonsFor.distinct(), reasonsAgainst.distinct())
        }
        if (trend.daily.direction == TrendDirection.BULLISH) return wait("Daily trend conflicts with the bearish breakdown")
        if (trend.hourly.available && trend.hourly.direction == TrendDirection.BULLISH) return wait("1-hour trend conflicts with the bearish breakdown")
        if (momentum.status != MomentumStatus.BEARISH) return wait("Momentum does not confirm the bearish breakdown")
        if (config.requireVolumeConfirmation && volume.status != VolumeStatus.CONFIRMED_BEARISH) return wait("Volume does not confirm the bearish breakdown")
        if (scoring.bearishScore < config.minBearishScore) return wait("Bearish score ${"%.1f".format(scoring.bearishScore)} is below threshold")
        if (scoring.bullishScore > config.maxOpposingScore) return wait("Bullish evidence ${"%.1f".format(scoring.bullishScore)} is too strong")
        if (scoring.difference < config.minScoreDifference) return wait("Bullish and bearish evidence are too close")
        if (scoring.confidence < config.minConfidence) return wait("Confidence ${"%.1f".format(scoring.confidence)} is below threshold")
        val distance = levels.distanceToOpposingLevelAtr
        if (distance != null && distance < config.maxDistanceToOpposingLevelAtr) {
            return wait("Price is too close to the next support")
        }
        reasonsFor += "Regular price is below previous day's low"
        reasonsFor += trend.reasonsAgainst.take(2)
        reasonsFor += momentum.reasonsAgainst.take(2)
        reasonsFor += volume.reasonsAgainst.take(1)
        return DecisionResult(Signal.PUT, reasonsFor.distinct(), reasonsAgainst.distinct())
    }
}
