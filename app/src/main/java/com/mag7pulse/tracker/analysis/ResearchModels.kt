package com.mag7pulse.tracker.analysis

enum class ResearchPeriod(val label: String, val sessions: Int) {
    D14("14D", 14),
    D30("30D", 30),
}

data class ResearchInput(
    val symbol: String,
    val period: ResearchPeriod,
    val nowMillis: Long,
    val fiveMinute: CandleSeries?,
    val fifteenMinute: CandleSeries?,
    val previousDayHigh: Double?,
    val previousDayLow: Double?,
    val feedLabel: String,
    val retrievalTimestampMillis: Long,
)

data class HistoricalResearch(
    val symbol: String,
    val period: ResearchPeriod,
    val requestedSessions: Int,
    val sessionsUsed: Int,
    val barsUsed: Int,
    val firstSession: String?,
    val lastSession: String?,
    val historicalVolatilityPercent: Double?,
    val averageDailyRangePercent: Double?,
    val averageUpMovePercent: Double?,
    val averageDownMovePercent: Double?,
    val maximumUpMovePercent: Double?,
    val maximumDownMovePercent: Double?,
    val maximumUpAtMillis: Long?,
    val maximumDownAtMillis: Long?,
    val averageAbsoluteMovePercent: Double?,
    val reversalFrequencyPercent: Double?,
    val reversalSessions: Int,
    val reversalSampleSessions: Int,
    val support: Double?,
    val resistance: Double?,
    val feedLabel: String,
    val retrievalTimestampMillis: Long,
    val insufficientSample: Boolean,
    val reasons: List<String>,
) {
    val actualRange: String
        get() = if (firstSession != null && lastSession != null) "$firstSession → $lastSession" else "unavailable"
    val sampleLabel: String
        get() = "$sessionsUsed/$requestedSessions sessions"
}
