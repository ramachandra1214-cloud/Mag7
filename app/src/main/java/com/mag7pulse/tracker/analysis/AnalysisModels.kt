package com.mag7pulse.tracker.analysis

import com.mag7pulse.tracker.Signal

enum class TrendDirection { BULLISH, BEARISH, NEUTRAL, UNKNOWN }
enum class MomentumStatus { BULLISH, BEARISH, NEUTRAL, UNKNOWN }
enum class VolumeStatus { CONFIRMED_BULLISH, CONFIRMED_BEARISH, WEAK, UNAVAILABLE }
enum class MarketRegime {
    STRONG_UPTREND, WEAK_UPTREND, STRONG_DOWNTREND, WEAK_DOWNTREND,
    SIDEWAYS, HIGH_VOLATILITY, UNKNOWN,
}

data class FactorWeights(
    val dailyTrend: Double = 0.22,
    val hourlyTrend: Double = 0.18,
    val intradayTrend: Double = 0.12,
    val momentum: Double = 0.18,
    val volume: Double = 0.10,
    val supportResistance: Double = 0.12,
    val volatility: Double = 0.08,
) {
    init {
        val total = dailyTrend + hourlyTrend + intradayTrend + momentum + volume +
            supportResistance + volatility
        require(kotlin.math.abs(total - 1.0) < 0.0001) { "Factor weights must sum to 1.0, got $total" }
    }
}

/**
 * All scoring and decision thresholds live here. They are fixed policy values,
 * not values optimized on the final backtest period.
 */
data class AnalysisConfig(
    val emaFast: Int = 9,
    val emaMid: Int = 20,
    val emaSlow: Int = 50,
    val emaLong: Int = 200,
    val rsiPeriod: Int = 14,
    val macdFast: Int = 12,
    val macdSlow: Int = 26,
    val macdSignal: Int = 9,
    val atrPeriod: Int = 14,
    val bollingerPeriod: Int = 20,
    val bollingerStdDev: Double = 2.0,
    val adxPeriod: Int = 14,
    val volumeAveragePeriod: Int = 20,
    val swingLookback: Int = 2,
    val minDailyBars: Int = 60,
    val minHourlyBars: Int = 40,
    val minM15Bars: Int = 30,
    val minM5Bars: Int = 30,
    val minDataQuality: Double = 55.0,
    val minConfidence: Double = 55.0,
    val minBullishScore: Double = 58.0,
    val minBearishScore: Double = 58.0,
    val minScoreDifference: Double = 12.0,
    val maxOpposingScore: Double = 45.0,
    val maxAtrPercent: Double = 8.0,
    val minAtrPercent: Double = 0.10,
    val maxDistanceToOpposingLevelAtr: Double = 0.75,
    val requireVolumeConfirmation: Boolean = true,
    val requireMomentumConfirmation: Boolean = true,
    val minTimeframesForDirectional: Int = 2,
    val allowDailyOnly: Boolean = false,
    /** Number of most recent daily bars checked for a failed breakout. */
    val failedBreakoutLookback: Int = 1,
    /** Allow a trend/momentum/structure setup when price is inside the prior-day range. */
    val allowNonBreakoutDirectional: Boolean = false,
    val weights: FactorWeights = FactorWeights(),
) {
    init {
        require(weights.dailyTrend >= 0.0)
        require(minDataQuality in 0.0..100.0)
        require(minConfidence in 0.0..100.0)
    }
}

data class TimeframeTrend(
    val timeframe: Timeframe,
    val direction: TrendDirection,
    val strength: Double,
    val adx: Double?,
    val plusDi: Double?,
    val minusDi: Double?,
    val emaFast: Double?,
    val emaMid: Double?,
    val emaSlow: Double?,
    val emaLong: Double?,
    val available: Boolean,
    val reasonsFor: List<String> = emptyList(),
    val reasonsAgainst: List<String> = emptyList(),
)

data class TrendAnalysis(
    val daily: TimeframeTrend,
    val hourly: TimeframeTrend,
    val m15: TimeframeTrend,
    val m5: TimeframeTrend,
    val direction: TrendDirection,
    val strength: Double,
    val availableTimeframes: Int,
    val reasonsFor: List<String>,
    val reasonsAgainst: List<String>,
)

data class MomentumAnalysis(
    val rsi: Double?,
    val macdLine: Double?,
    val macdSignal: Double?,
    val macdHistogram: Double?,
    val macdHistogramRising: Boolean?,
    val roc5: Double?,
    val roc10: Double?,
    val status: MomentumStatus,
    val bullishScore: Double,
    val bearishScore: Double,
    val available: Boolean,
    val reasonsFor: List<String>,
    val reasonsAgainst: List<String>,
)

data class VolumeAnalysis(
    val relativeVolume: Double?,
    val vwap: Double?,
    val priceAboveVwap: Boolean?,
    val status: VolumeStatus,
    val bullishScore: Double,
    val bearishScore: Double,
    val available: Boolean,
    val reasonsFor: List<String>,
    val reasonsAgainst: List<String>,
)

data class VolatilityAnalysis(
    val atr: Double?,
    val atrPercent: Double?,
    val bollingerWidth: Double?,
    val bollingerWidthAverage: Double?,
    val expanding: Boolean?,
    val abnormalMove: Boolean,
    val suitabilityScore: Double,
    val available: Boolean,
    val reasonsFor: List<String>,
    val reasonsAgainst: List<String>,
)

data class SupportResistanceAnalysis(
    val previousDayHigh: Double?,
    val previousDayLow: Double?,
    val previousDayClose: Double?,
    val swingHighs: List<Double>,
    val swingLows: List<Double>,
    val nearestSupport: Double?,
    val nearestResistance: Double?,
    val breakout: Boolean,
    val failedBreakout: Boolean,
    val distanceToOpposingLevelAtr: Double?,
    val bullishScore: Double,
    val bearishScore: Double,
    val available: Boolean,
    val reasonsFor: List<String>,
    val reasonsAgainst: List<String>,
)

data class MarketRegimeAnalysis(
    val regime: MarketRegime,
    val trendDirection: TrendDirection,
    val adx: Double?,
    val atrPercent: Double?,
    val reasons: List<String>,
)

data class FactorScore(
    val name: String,
    val bullish: Double,
    val bearish: Double,
    val available: Boolean,
    val weight: Double,
    val reasonsFor: List<String> = emptyList(),
    val reasonsAgainst: List<String> = emptyList(),
)

data class ScoringResult(
    val factors: List<FactorScore>,
    val bullishScore: Double,
    val bearishScore: Double,
    val difference: Double,
    val dataQualityScore: Double,
    val confidence: Double,
    val unavailableFactors: List<String>,
)

data class DecisionCheck(
    val id: String,
    val label: String,
    val passed: Boolean,
    val detail: String,
)

data class DecisionDiagnostics(
    val candidate: String,
    val basis: String,
    val checks: List<DecisionCheck>,
    val rejectionReasons: List<String>,
    val appliedThresholds: List<String>,
) {
    val failedChecks: List<DecisionCheck> get() = checks.filter { !it.passed }
}

data class AnalysisInput(
    val symbol: String,
    val nowMillis: Long,
    val regularPrice: Double,
    val previousClose: Double?,
    val previousDayHigh: Double?,
    val previousDayLow: Double?,
    val daily: CandleSeries?,
    val hourly: CandleSeries?,
    val m15: CandleSeries?,
    val m5: CandleSeries?,
    val regularTimestampMillis: Long?,
    /** Optional historical clock for intraday validation; production leaves it null. */
    val intradayNowMillis: Long? = null,
)

data class SignalAnalysis(
    val signal: Signal,
    val bullishScore: Double,
    val bearishScore: Double,
    val difference: Double,
    val confidence: Double,
    val dataQualityScore: Double,
    val regime: MarketRegime,
    val trendDirection: TrendDirection,
    val momentumStatus: MomentumStatus,
    val volumeStatus: VolumeStatus,
    val support: Double?,
    val resistance: Double?,
    val reasonsFor: List<String>,
    val reasonsAgainst: List<String>,
    val factorScores: List<FactorScore>,
    val unavailableFactors: List<String>,
    val dataTimestampMillis: Long?,
    val calculatedAtMillis: Long,
    val trend: TrendAnalysis? = null,
    val momentum: MomentumAnalysis? = null,
    val volume: VolumeAnalysis? = null,
    val volatility: VolatilityAnalysis? = null,
    val levels: SupportResistanceAnalysis? = null,
    val regimeAnalysis: MarketRegimeAnalysis? = null,
    val decisionDiagnostics: DecisionDiagnostics? = null,
) {
    val isDirectional: Boolean get() = signal == Signal.CALL || signal == Signal.PUT
}
