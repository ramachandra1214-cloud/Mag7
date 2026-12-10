package com.mag7pulse.tracker.analysis

import com.mag7pulse.tracker.Signal

data class DecisionResult(
    val signal: Signal,
    val reasonsFor: List<String>,
    val reasonsAgainst: List<String>,
    val diagnostics: DecisionDiagnostics? = null,
)

/**
 * Evaluates every policy check, not just the first failure. The returned
 * diagnostics are used by the detail screen and the backtest rejection counts.
 */
object SignalDecisionEngine {
    fun decide(
        input: AnalysisInput,
        config: AnalysisConfig,
        trend: TrendAnalysis,
        momentum: MomentumAnalysis,
        volume: VolumeAnalysis,
        levels: SupportResistanceAnalysis,
        regime: MarketRegimeAnalysis,
        scoring: ScoringResult,
    ): DecisionResult {
        val checks = mutableListOf<DecisionCheck>()
        fun check(id: String, label: String, passed: Boolean, detail: String): Boolean {
            checks += DecisionCheck(id, label, passed, detail)
            return passed
        }

        val priceOk = check(
            "price", "Regular price available",
            input.regularPrice.isFinite() && input.regularPrice > 0.0,
            "Regular price is ${input.regularPrice}",
        )
        val levelsOk = check(
            "levels", "Previous-day levels available",
            levels.previousDayHigh != null && levels.previousDayLow != null &&
                levels.previousDayHigh > 0.0 && levels.previousDayLow > 0.0,
            "Previous high/low: ${levels.previousDayHigh} / ${levels.previousDayLow}",
        )
        check(
            "data_quality", "Data quality", scoring.dataQualityScore >= config.minDataQuality,
            "Data quality ${fmt1(scoring.dataQualityScore)} >= ${fmt1(config.minDataQuality)}",
        )
        check(
            "regime", "Market regime suitable", regime.regime != MarketRegime.HIGH_VOLATILITY &&
                regime.regime != MarketRegime.SIDEWAYS,
            "Regime ${regime.regime}",
        )
        check(
            "timeframes", "Independent timeframes", trend.availableTimeframes >= config.minTimeframesForDirectional,
            "${trend.availableTimeframes} available >= ${config.minTimeframesForDirectional}",
        )
        check(
            "volume_available", "Volume factor available",
            !config.requireVolumeConfirmation || volume.available,
            if (volume.available) "Volume factor available" else "Volume factor unavailable",
        )
        check(
            "momentum_available", "Momentum factor available",
            !config.requireMomentumConfirmation || momentum.available,
            if (momentum.available) "Momentum factor available" else "Momentum factor unavailable",
        )

        val high = levels.previousDayHigh
        val low = levels.previousDayLow
        val bullishBreakout = priceOk && levelsOk && input.regularPrice > high!!
        val bearishBreakout = priceOk && levelsOk && input.regularPrice < low!!
        val trendBullish = config.allowNonBreakoutDirectional && trend.direction == TrendDirection.BULLISH
        val trendBearish = config.allowNonBreakoutDirectional && trend.direction == TrendDirection.BEARISH
        val candidate = when {
            !priceOk || !levelsOk -> "NONE"
            bullishBreakout || trendBullish -> "BULLISH"
            bearishBreakout || trendBearish -> "BEARISH"
            else -> "NONE"
        }
        val basis = when {
            candidate == "NONE" -> "NONE"
            bullishBreakout || bearishBreakout -> "BREAKOUT"
            else -> "TREND"
        }
        check(
            "outside_range", "Directional setup available", candidate != "NONE",
            if (candidate == "NONE") "Price is inside previous day's support/resistance range and trend is not aligned"
            else "Candidate $candidate via $basis",
        )

        if (candidate == "BULLISH") {
            check("daily_trend", "Daily trend not bearish", trend.daily.direction != TrendDirection.BEARISH, "Daily ${trend.daily.direction}")
            check(
                "hourly_trend", "1-hour trend not bearish",
                !trend.hourly.available || trend.hourly.direction != TrendDirection.BEARISH,
                "1-hour ${trend.hourly.direction}",
            )
            check(
                "momentum", "Momentum confirms bullish",
                !config.requireMomentumConfirmation || momentum.status == MomentumStatus.BULLISH,
                "Momentum ${momentum.status}",
            )
            check(
                "volume", "Volume confirms bullish",
                !config.requireVolumeConfirmation || volume.status == VolumeStatus.CONFIRMED_BULLISH,
                "Volume ${volume.status}",
            )
            if (basis == "BREAKOUT") {
                check("failed_breakout", "No recent failed breakout", !levels.failedBreakout, "Failed breakout ${levels.failedBreakout}")
            } else {
                check("failed_breakout", "No failed-breakout veto for trend setup", true, "Trend setup does not require a breakout")
            }
            check(
                "bullish_score", "Bullish score", scoring.bullishScore >= config.minBullishScore,
                "Bullish ${fmt1(scoring.bullishScore)} >= ${fmt1(config.minBullishScore)}",
            )
            check(
                "opposing_score", "Bearish evidence not too strong", scoring.bearishScore <= config.maxOpposingScore,
                "Bearish ${fmt1(scoring.bearishScore)} <= ${fmt1(config.maxOpposingScore)}",
            )
            check(
                "score_difference", "Bull/bear difference", scoring.difference >= config.minScoreDifference,
                "Difference ${fmt1(scoring.difference)} >= ${fmt1(config.minScoreDifference)}",
            )
            check(
                "confidence", "Confidence", scoring.confidence >= config.minConfidence,
                "Confidence ${fmt1(scoring.confidence)} >= ${fmt1(config.minConfidence)}",
            )
            val distance = levels.distanceToOpposingLevelAtr
            check(
                "distance", "Distance to next resistance",
                distance == null || distance >= config.maxDistanceToOpposingLevelAtr,
                if (distance == null) "No measured resistance above price" else "Distance ${fmt2(distance)} ATR >= ${fmt2(config.maxDistanceToOpposingLevelAtr)}",
            )
        } else if (candidate == "BEARISH") {
            check("daily_trend", "Daily trend not bullish", trend.daily.direction != TrendDirection.BULLISH, "Daily ${trend.daily.direction}")
            check(
                "hourly_trend", "1-hour trend not bullish",
                !trend.hourly.available || trend.hourly.direction != TrendDirection.BULLISH,
                "1-hour ${trend.hourly.direction}",
            )
            check(
                "momentum", "Momentum confirms bearish",
                !config.requireMomentumConfirmation || momentum.status == MomentumStatus.BEARISH,
                "Momentum ${momentum.status}",
            )
            check(
                "volume", "Volume confirms bearish",
                !config.requireVolumeConfirmation || volume.status == VolumeStatus.CONFIRMED_BEARISH,
                "Volume ${volume.status}",
            )
            check(
                "bearish_score", "Bearish score", scoring.bearishScore >= config.minBearishScore,
                "Bearish ${fmt1(scoring.bearishScore)} >= ${fmt1(config.minBearishScore)}",
            )
            check(
                "opposing_score", "Bullish evidence not too strong", scoring.bullishScore <= config.maxOpposingScore,
                "Bullish ${fmt1(scoring.bullishScore)} <= ${fmt1(config.maxOpposingScore)}",
            )
            check(
                "score_difference", "Bull/bear difference", scoring.difference >= config.minScoreDifference,
                "Difference ${fmt1(scoring.difference)} >= ${fmt1(config.minScoreDifference)}",
            )
            check(
                "confidence", "Confidence", scoring.confidence >= config.minConfidence,
                "Confidence ${fmt1(scoring.confidence)} >= ${fmt1(config.minConfidence)}",
            )
            val distance = levels.distanceToOpposingLevelAtr
            check(
                "distance", "Distance to next support",
                distance == null || distance >= config.maxDistanceToOpposingLevelAtr,
                if (distance == null) "No measured support below price" else "Distance ${fmt2(distance)} ATR >= ${fmt2(config.maxDistanceToOpposingLevelAtr)}",
            )
        }

        val failed = checks.filter { !it.passed }
        val signal = when {
            candidate == "BULLISH" && failed.isEmpty() -> Signal.CALL
            candidate == "BEARISH" && failed.isEmpty() -> Signal.PUT
            else -> Signal.WAIT
        }
        val reasonsFor = when (signal) {
            Signal.CALL -> buildList {
                add(if (basis == "BREAKOUT") "Regular price is above previous day's high" else "Aligned trend/momentum setup inside the prior-day range")
                addAll(trend.reasonsFor.take(2))
                addAll(momentum.reasonsFor.take(2))
                addAll(volume.reasonsFor.take(1))
            }.distinct()
            Signal.PUT -> buildList {
                add(if (basis == "BREAKOUT") "Regular price is below previous day's low" else "Aligned bearish trend/momentum setup inside the prior-day range")
                addAll(trend.reasonsAgainst.take(2))
                addAll(momentum.reasonsAgainst.take(2))
                addAll(volume.reasonsAgainst.take(1))
            }.distinct()
            Signal.WAIT -> emptyList()
        }
        val reasonsAgainst = if (signal == Signal.WAIT) failed.map { it.detail }.distinct() else emptyList()
        val diagnostics = DecisionDiagnostics(
            candidate = candidate,
            basis = basis,
            checks = checks,
            rejectionReasons = failed.map { it.detail }.distinct(),
            appliedThresholds = listOf(
                "dataQuality >= ${fmt1(config.minDataQuality)}",
                "confidence >= ${fmt1(config.minConfidence)}",
                "bullishScore >= ${fmt1(config.minBullishScore)}",
                "bearishScore >= ${fmt1(config.minBearishScore)}",
                "scoreDifference >= ${fmt1(config.minScoreDifference)}",
                "opposingScore <= ${fmt1(config.maxOpposingScore)}",
                "distanceToOpposingLevelATR >= ${fmt2(config.maxDistanceToOpposingLevelAtr)}",
                "timeframes >= ${config.minTimeframesForDirectional}",
                "volumeConfirmation=${config.requireVolumeConfirmation}",
                "momentumConfirmation=${config.requireMomentumConfirmation}",
                "allowNonBreakoutDirectional=${config.allowNonBreakoutDirectional}",
                "failedBreakoutLookback=${config.failedBreakoutLookback}",
            ),
        )
        return DecisionResult(signal, reasonsFor, reasonsAgainst, diagnostics)
    }

    private fun fmt1(v: Double) = "%.1f".format(v)
    private fun fmt2(v: Double) = "%.2f".format(v)
}
