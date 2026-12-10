package com.mag7pulse.tracker.analysis

import java.time.Instant
import java.time.ZoneId

enum class Timeframe(
    val label: String,
    val yahooInterval: String,
    val yahooRange: String,
    val durationMillis: Long,
    val cacheTtlMillis: Long,
) {
    M1("1-minute", "1m", "7d", 60_000L, 60_000L),
    DAILY("Daily", "1d", "1y", 24 * 60 * 60_000L, 6 * 60 * 60_000L),
    H1("1-hour", "1h", "3mo", 60 * 60_000L, 30 * 60_000L),
    M15("15-minute", "15m", "5d", 15 * 60_000L, 5 * 60_000L),
    M5("5-minute", "5m", "1d", 5 * 60_000L, 2 * 60_000L),
}

/** One OHLCV bar. Timestamps are the bar start in epoch millis. */
data class Candle(
    val startMillis: Long,
    val open: Double,
    val high: Double,
    val low: Double,
    val close: Double,
    val volume: Double,
) {
    val validOhlc: Boolean
        get() = open.isFinite() && high.isFinite() && low.isFinite() && close.isFinite() &&
            open > 0.0 && high > 0.0 && low > 0.0 && close > 0.0 &&
            high >= low && high >= open && high >= close && low <= open && low <= close

    val typicalPrice: Double get() = (high + low + close) / 3.0
}

data class CandleSeries(
    val timeframe: Timeframe,
    val candles: List<Candle>,
) {
    val size: Int get() = candles.size
    fun closes(): List<Double> = candles.map { it.close }
    fun highs(): List<Double> = candles.map { it.high }
    fun lows(): List<Double> = candles.map { it.low }
    fun volumes(): List<Double> = candles.map { it.volume }
}

enum class ValidationCategory {
    EMPTY, ORDERING, DUPLICATE, INVALID_PRICE, INCOMPLETE_CANDLE, MISSING_CANDLE,
    ABNORMAL_GAP, STALE, MISSING_VOLUME,
}

data class ValidationIssue(
    val category: ValidationCategory,
    val message: String,
    val fatal: Boolean = false,
)

data class ValidationReport(
    val timeframe: Timeframe,
    val valid: Boolean,
    val completed: List<Candle>,
    val issues: List<ValidationIssue>,
    val dataQuality: Double,
    val lastTimestampMillis: Long?,
) {
    val fatalIssues: List<ValidationIssue> get() = issues.filter { it.fatal }
}

/**
 * Validates chronological candle data and removes only the unfinished final
 * candle. It never repairs prices or invents missing bars.
 */
object MarketDataValidator {
    fun validate(
        series: CandleSeries?,
        nowMillis: Long,
        zone: ZoneId = ZoneId.of("America/New_York"),
        requireVolume: Boolean = false,
    ): ValidationReport {
        if (series == null || series.candles.isEmpty()) {
            return ValidationReport(
                series?.timeframe ?: Timeframe.DAILY,
                false,
                emptyList(),
                listOf(ValidationIssue(ValidationCategory.EMPTY, "No candles returned", true)),
                0.0,
                null,
            )
        }
        val issues = mutableListOf<ValidationIssue>()
        var quality = 100.0
        val raw = series.candles
        for (i in raw.indices) {
            val c = raw[i]
            if (!c.validOhlc) {
                issues += ValidationIssue(ValidationCategory.INVALID_PRICE, "Invalid OHLC at index $i", true)
                quality -= 25.0
            }
            if (c.volume < 0.0 || !c.volume.isFinite()) {
                issues += ValidationIssue(ValidationCategory.MISSING_VOLUME, "Invalid volume at index $i")
                quality -= 5.0
            }
            if (i > 0) {
                val prev = raw[i - 1]
                if (c.startMillis == prev.startMillis) {
                    issues += ValidationIssue(ValidationCategory.DUPLICATE, "Duplicate candle at index $i", true)
                    quality -= 20.0
                } else if (c.startMillis < prev.startMillis) {
                    issues += ValidationIssue(ValidationCategory.ORDERING, "Non-increasing timestamps at index $i", true)
                    quality -= 20.0
                }
                if (prev.close > 0.0 && c.close > 0.0) {
                    val gap = kotlin.math.abs(c.close - prev.close) / prev.close
                    val threshold = if (series.timeframe == Timeframe.DAILY) 0.25 else 0.08
                    if (gap > threshold) {
                        issues += ValidationIssue(
                            ValidationCategory.ABNORMAL_GAP,
                            "Large close-to-close gap ${"%.1f".format(gap * 100)}% at index $i",
                        )
                        quality -= 5.0
                    }
                }
            }
        }
        val sorted = raw.sortedBy { it.startMillis }
        val deduped = sorted.distinctBy { it.startMillis }
        if (raw != sorted) {
            issues += ValidationIssue(ValidationCategory.ORDERING, "Candles were not chronological", true)
        }
        if (deduped.size != sorted.size) {
            issues += ValidationIssue(ValidationCategory.DUPLICATE, "Duplicate timestamps present", true)
        }

        // A candle is complete only after its interval has elapsed. Daily bars
        // are also rejected if their exchange date is today.
        val completed = deduped.filter { c ->
            val elapsed = nowMillis >= c.startMillis + series.timeframe.durationMillis
            val notTodayDaily = if (series.timeframe == Timeframe.DAILY) {
                val date = Instant.ofEpochMilli(c.startMillis).atZone(zone).toLocalDate()
                val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
                date.isBefore(today)
            } else true
            elapsed && notTodayDaily
        }
        if (completed.size != deduped.size) {
            issues += ValidationIssue(
                ValidationCategory.INCOMPLETE_CANDLE,
                "Dropped ${deduped.size - completed.size} unfinished candle(s)",
            )
            quality -= 5.0
        }
        if (completed.isEmpty()) {
            issues += ValidationIssue(ValidationCategory.EMPTY, "No completed candles", true)
            quality = 0.0
        }

        // Missing-bar detection is advisory; daily weekends/holidays are not
        // treated as a hard failure.
        for (i in 1 until completed.size) {
            val gap = completed[i].startMillis - completed[i - 1].startMillis
            val expected = series.timeframe.durationMillis
            val tolerance = if (series.timeframe == Timeframe.DAILY) 4 * expected else 2 * expected
            if (gap > tolerance) {
                issues += ValidationIssue(ValidationCategory.MISSING_CANDLE, "Gap of ${gap / 60_000} minutes at index $i")
                quality -= 3.0
            }
        }

        val last = completed.lastOrNull()
        if (last != null) {
            val age = nowMillis - last.startMillis
            val maxAge = when (series.timeframe) {
                Timeframe.M1 -> 3 * 60_000L
                Timeframe.DAILY -> 5 * 24 * 60 * 60_000L
                Timeframe.H1 -> 8 * 60 * 60_000L
                Timeframe.M15 -> 3 * 60 * 60_000L
                Timeframe.M5 -> 60 * 60_000L
            }
            if (age > maxAge) {
                issues += ValidationIssue(ValidationCategory.STALE, "Last completed candle is stale", true)
                quality -= 20.0
            }
        }
        if (requireVolume && completed.all { it.volume <= 0.0 }) {
            issues += ValidationIssue(ValidationCategory.MISSING_VOLUME, "Volume is unavailable", true)
            quality -= 20.0
        }
        return ValidationReport(
            timeframe = series.timeframe,
            valid = issues.none { it.fatal } && completed.isNotEmpty(),
            completed = completed,
            issues = issues,
            dataQuality = quality.coerceIn(0.0, 100.0),
            lastTimestampMillis = last?.startMillis,
        )
    }

    fun completed(series: CandleSeries?, nowMillis: Long, zone: ZoneId = ZoneId.of("America/New_York")): CandleSeries? =
        validate(series, nowMillis, zone).takeIf { it.valid }?.let { CandleSeries(series!!.timeframe, it.completed) }
}
