package com.mag7pulse.tracker.analysis

import kotlin.math.abs

object SignalScoringEngine {
    fun score(
        trend: TrendAnalysis,
        momentum: MomentumAnalysis,
        volume: VolumeAnalysis,
        volatility: VolatilityAnalysis,
        levels: SupportResistanceAnalysis,
        config: AnalysisConfig,
    ): ScoringResult {
        val factors = mutableListOf<FactorScore>()
        factors += trendFactor("Daily trend", trend.daily, config.weights.dailyTrend)
        factors += trendFactor("1-hour trend", trend.hourly, config.weights.hourlyTrend)
        val intradayBull = listOf(trend.m15, trend.m5).filter { it.available }
            .map { directionBull(it) }.average().takeIf { it.isFinite() }
        val intradayBear = listOf(trend.m15, trend.m5).filter { it.available }
            .map { directionBear(it) }.average().takeIf { it.isFinite() }
        factors += FactorScore(
            "Intraday trend", intradayBull ?: 0.0, intradayBear ?: 0.0,
            intradayBull != null, config.weights.intradayTrend,
            listOfNotNull(intradayBull?.let { "15m/5m trend alignment" }),
            if (intradayBull == null) listOf("15m/5m trend unavailable") else emptyList(),
        )
        factors += FactorScore(
            "Momentum", momentum.bullishScore, momentum.bearishScore,
            momentum.available, config.weights.momentum,
            momentum.reasonsFor, momentum.reasonsAgainst,
        )
        factors += FactorScore(
            "Volume", volume.bullishScore, volume.bearishScore,
            volume.available, config.weights.volume,
            volume.reasonsFor, volume.reasonsAgainst,
        )
        factors += FactorScore(
            "Support/resistance", levels.bullishScore, levels.bearishScore,
            levels.available, config.weights.supportResistance,
            levels.reasonsFor, levels.reasonsAgainst,
        )
        // Volatility is a gate, not a directional vote. Its score is neutral.
        factors += FactorScore(
            "Volatility", 50.0, 50.0, volatility.available, config.weights.volatility,
            volatility.reasonsFor, volatility.reasonsAgainst,
        )
        val available = factors.filter { it.available }
        val weightSum = available.sumOf { it.weight }
        val bullish = if (weightSum > 0.0) available.sumOf { it.bullish * it.weight } / weightSum else 0.0
        val bearish = if (weightSum > 0.0) available.sumOf { it.bearish * it.weight } / weightSum else 0.0
        val diff = abs(bullish - bearish)
        val dataQuality = dataQuality(trend, momentum, volume, volatility, levels, config)
        val confidence = (diff * 0.65 + dataQuality * 0.25 + trend.strength * 0.10)
            .coerceIn(0.0, 100.0)
        return ScoringResult(
            factors = factors,
            bullishScore = bullish.coerceIn(0.0, 100.0),
            bearishScore = bearish.coerceIn(0.0, 100.0),
            difference = diff,
            dataQualityScore = dataQuality,
            confidence = confidence,
            unavailableFactors = factors.filter { !it.available }.map { it.name },
        )
    }

    private fun trendFactor(name: String, t: TimeframeTrend, weight: Double): FactorScore =
        FactorScore(
            name,
            if (t.available) directionBull(t) else 0.0,
            if (t.available) directionBear(t) else 0.0,
            t.available,
            weight,
            t.reasonsFor,
            t.reasonsAgainst,
        )

    private fun directionBull(t: TimeframeTrend): Double = when (t.direction) {
        TrendDirection.BULLISH -> (50.0 + t.strength / 2.0).coerceIn(0.0, 100.0)
        TrendDirection.NEUTRAL -> 50.0
        TrendDirection.BEARISH -> (50.0 - t.strength / 2.0).coerceIn(0.0, 100.0)
        TrendDirection.UNKNOWN -> 0.0
    }

    private fun directionBear(t: TimeframeTrend): Double = when (t.direction) {
        TrendDirection.BEARISH -> (50.0 + t.strength / 2.0).coerceIn(0.0, 100.0)
        TrendDirection.NEUTRAL -> 50.0
        TrendDirection.BULLISH -> (50.0 - t.strength / 2.0).coerceIn(0.0, 100.0)
        TrendDirection.UNKNOWN -> 0.0
    }

    private fun dataQuality(
        trend: TrendAnalysis,
        momentum: MomentumAnalysis,
        volume: VolumeAnalysis,
        volatility: VolatilityAnalysis,
        levels: SupportResistanceAnalysis,
        config: AnalysisConfig,
    ): Double {
        var q = 0.0
        if (trend.daily.available) q += 30.0
        if (trend.hourly.available) q += 20.0
        if (trend.m15.available) q += 10.0
        if (trend.m5.available) q += 10.0
        if (momentum.available) q += 10.0
        if (volume.available) q += 10.0
        if (volatility.available) q += 5.0
        if (levels.available) q += 5.0
        if (trend.availableTimeframes < config.minTimeframesForDirectional) q -= 20.0
        return q.coerceIn(0.0, 100.0)
    }
}
