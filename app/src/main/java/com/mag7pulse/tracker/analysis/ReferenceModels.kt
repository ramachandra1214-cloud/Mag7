package com.mag7pulse.tracker.analysis

import com.mag7pulse.tracker.Levels
import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs

enum class ReferenceLevelKind {
    PREVIOUS_DAY_LOW,
    PREVIOUS_DAY_HIGH,
    SWING_LOW,
    SWING_HIGH,
    SESSION_VWAP,
}

enum class ReferenceLevelStatus { CURRENT, BROKEN, RETESTED, STALE }

/**
 * A calculated historical reference level. It is descriptive context, never a
 * guaranteed bounce price or a trade instruction.
 */
data class ReferenceLevel(
    val price: Double,
    val kind: ReferenceLevelKind,
    val method: String,
    val period: String,
    val source: String,
    val timestampMillis: Long?,
    val status: ReferenceLevelStatus,
    val detail: String,
)

object ReferenceLevelCalculator {
    private val zone: ZoneId = ZoneId.of("America/New_York")

    fun build(
        levels: Levels?,
        daily: CandleSeries?,
        m5: CandleSeries?,
        currentPrice: Double,
        nowMillis: Long,
        source: String,
    ): List<ReferenceLevel> {
        if (currentPrice <= 0.0) return emptyList()
        val result = mutableListOf<ReferenceLevel>()
        levels?.let {
            val timestamp = it.date?.atTime(16, 0)?.atZone(zone)?.toInstant()?.toEpochMilli()
            result += ReferenceLevel(
                price = it.support,
                kind = ReferenceLevelKind.PREVIOUS_DAY_LOW,
                method = "Previous completed session low",
                period = it.date?.toString() ?: "Previous completed session",
                source = source,
                timestampMillis = timestamp,
                status = supportStatus(it.support, currentPrice, timestamp, nowMillis),
                detail = "Daily support reference; not a guaranteed bounce price.",
            )
            result += ReferenceLevel(
                price = it.resistance,
                kind = ReferenceLevelKind.PREVIOUS_DAY_HIGH,
                method = "Previous completed session high",
                period = it.date?.toString() ?: "Previous completed session",
                source = source,
                timestampMillis = timestamp,
                status = resistanceStatus(it.resistance, currentPrice, timestamp, nowMillis),
                detail = "Daily resistance reference; not a forecast.",
            )
        }
        val dailyBars = MarketDataValidator.validate(daily, nowMillis).completed.takeLast(60)
        val swingLows = swingLevels(dailyBars, high = false).takeLast(3)
        val swingHighs = swingLevels(dailyBars, high = true).takeLast(3)
        swingLows.forEach { (price, timestamp) ->
            result += ReferenceLevel(
                price = price,
                kind = ReferenceLevelKind.SWING_LOW,
                method = "Confirmed 2-bar swing low",
                period = "Daily, last ${dailyBars.size} completed bars",
                source = source,
                timestampMillis = timestamp,
                status = supportStatus(price, currentPrice, timestamp, nowMillis),
                detail = "Recent completed swing low; possible reaction area, not a guarantee.",
            )
        }
        swingHighs.forEach { (price, timestamp) ->
            result += ReferenceLevel(
                price = price,
                kind = ReferenceLevelKind.SWING_HIGH,
                method = "Confirmed 2-bar swing high",
                period = "Daily, last ${dailyBars.size} completed bars",
                source = source,
                timestampMillis = timestamp,
                status = resistanceStatus(price, currentPrice, timestamp, nowMillis),
                detail = "Recent completed swing high; possible reaction area, not a forecast.",
            )
        }
        val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        val m5Bars = MarketDataValidator.validate(m5, nowMillis).completed.filter {
            Instant.ofEpochMilli(it.startMillis).atZone(zone).toLocalDate() == today
        }
        val vwap = TechnicalIndicatorCalculator.vwap(m5Bars)
        if (vwap != null && vwap > 0.0) {
            val timestamp = m5Bars.lastOrNull()?.startMillis
            result += ReferenceLevel(
                price = vwap,
                kind = ReferenceLevelKind.SESSION_VWAP,
                method = "Typical price × volume / volume",
                period = "Current regular session, ${m5Bars.size} completed 5m bars",
                source = "$source 5m",
                timestampMillis = timestamp,
                status = if (abs(currentPrice - vwap) / vwap <= 0.003) {
                    ReferenceLevelStatus.RETESTED
                } else {
                    ReferenceLevelStatus.CURRENT
                },
                detail = "Session VWAP reference; not a price target.",
            )
        }
        return result
            .filter { it.price.isFinite() && it.price > 0.0 }
            .distinctBy { it.kind to (it.price * 100).toLong() }
            .take(12)
    }

    private fun swingLevels(bars: List<Candle>, high: Boolean): List<Pair<Double, Long>> {
        if (bars.size < 5) return emptyList()
        val out = mutableListOf<Pair<Double, Long>>()
        for (i in 2 until bars.size - 2) {
            val c = bars[i]
            val before = bars[i - 1]
            val after = bars[i + 1]
            val value = if (high) c.high else c.low
            val isSwing = if (high) {
                value >= before.high && value >= after.high
            } else {
                value <= before.low && value <= after.low
            }
            if (isSwing) out += value to c.startMillis
        }
        return out
    }

    private fun supportStatus(
        level: Double,
        current: Double,
        timestamp: Long?,
        now: Long,
    ): ReferenceLevelStatus = when {
        timestamp != null && now - timestamp > 30L * 24 * 60 * 60_000L -> ReferenceLevelStatus.STALE
        current < level -> ReferenceLevelStatus.BROKEN
        abs(current - level) / level <= 0.003 -> ReferenceLevelStatus.RETESTED
        else -> ReferenceLevelStatus.CURRENT
    }

    private fun resistanceStatus(
        level: Double,
        current: Double,
        timestamp: Long?,
        now: Long,
    ): ReferenceLevelStatus = when {
        timestamp != null && now - timestamp > 30L * 24 * 60 * 60_000L -> ReferenceLevelStatus.STALE
        current > level -> ReferenceLevelStatus.BROKEN
        abs(current - level) / level <= 0.003 -> ReferenceLevelStatus.RETESTED
        else -> ReferenceLevelStatus.CURRENT
    }
}
