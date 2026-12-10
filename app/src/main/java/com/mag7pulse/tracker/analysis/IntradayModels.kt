package com.mag7pulse.tracker.analysis

enum class IntradayClassification {
    UPWARD_MOMENTUM,
    DOWNWARD_MOMENTUM,
    REVERSAL_DEVELOPING,
    MOMENTUM_WEAKENING,
    VOLATILITY_EXPANSION,
    UNUSUAL_VOLUME,
    NO_CLEAR_INTRADAY_DIRECTION,
    INSUFFICIENT_DATA,
}

enum class IntradayDirection { UP, DOWN, FLAT, UNKNOWN }

enum class IntradayFlag {
    VOLATILITY_EXPANSION,
    UNUSUAL_VOLUME,
    BREAKOUT,
    FAILED_BREAKOUT,
    SUPPORT_REJECTION,
    RESISTANCE_REJECTION,
}

data class IntradayConfig(
    val minOneMinuteBars: Int = 30,
    val minFiveMinuteBars: Int = 12,
    val maxOneMinuteAgeMillis: Long = 3 * 60_000L,
    val maxFiveMinuteAgeMillis: Long = 10 * 60_000L,
    val directionalThresholdPercent: Double = 0.35,
    val reversalThresholdPercent: Double = 0.20,
    val weakeningRsiDelta: Double = 3.0,
    val volatilityAtrRatio: Double = 1.5,
    val unusualVolumeRatio: Double = 2.0,
    val unusualVolumeMinMovePercent: Double = 0.20,
)

data class IntradayInput(
    val symbol: String,
    val nowMillis: Long,
    val sessionOpenMillis: Long,
    val sessionCloseMillis: Long,
    val previousDayHigh: Double?,
    val previousDayLow: Double?,
    val previousDayClose: Double?,
    val oneMinute: CandleSeries?,
    val fiveMinute: CandleSeries?,
    val fifteenMinute: CandleSeries?,
    val feedLabel: String,
    val providerTimestampMillis: Long?,
    val retrievalTimestampMillis: Long,
    val provisional: Boolean = false,
)

data class IntradayAnalysis(
    val symbol: String,
    val classification: IntradayClassification,
    val direction: IntradayDirection,
    val flags: List<IntradayFlag>,
    val usedTimeframe: Timeframe?,
    val completedBars: Int,
    val availableTimeframes: List<String>,
    val missingTimeframes: List<String>,
    val change5m: Double?,
    val change10m: Double?,
    val change15m: Double?,
    val change30m: Double?,
    val consecutiveCandles: Int,
    val ema9: Double?,
    val ema20: Double?,
    val rsi: Double?,
    val rsiChange: Double?,
    val macdHistogram: Double?,
    val macdHistogramChange: Double?,
    val sessionVwap: Double?,
    val vwapDistancePercent: Double?,
    val relativeVolume: Double?,
    val atr: Double?,
    val atrPercent: Double?,
    val acceleration: Double?,
    val intradayHigh: Double?,
    val intradayLow: Double?,
    val support: Double?,
    val resistance: Double?,
    val breakout: Boolean,
    val failedBreakout: Boolean,
    val rejection: Boolean,
    val reversalDeveloping: Boolean,
    val lastCompletedBarMillis: Long?,
    val providerTimestampMillis: Long?,
    val retrievalTimestampMillis: Long,
    val freshnessMillis: Long?,
    val dataQuality: Double,
    val feedLabel: String,
    val provisional: Boolean,
    val reasons: List<String>,
    val timeframeDirections: Map<String, IntradayDirection> = emptyMap(),
    val timeframeConflict: Boolean = false,
    val timeframeSummary: String = "1m only",
    val sessionClosed: Boolean = false,
) {
    val isAvailable: Boolean get() = classification != IntradayClassification.INSUFFICIENT_DATA
    val directionLabel: String
        get() = when (direction) {
            IntradayDirection.UP -> "UP"
            IntradayDirection.DOWN -> "DOWN"
            IntradayDirection.FLAT -> "FLAT"
            IntradayDirection.UNKNOWN -> "UNKNOWN"
        }
    val classificationLabel: String
        get() = classification.name.replace('_', ' ')
    val flagsLabel: String
        get() = flags.joinToString(" · ") { it.name.replace('_', ' ') }
}
