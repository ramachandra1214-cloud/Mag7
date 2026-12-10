package com.mag7pulse.tracker.analysis

import com.mag7pulse.tracker.ExchangeCalendar
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlin.math.ln
import kotlin.math.sqrt

/**
 * Descriptive historical statistics over completed regular-session bars. It
 * never forecasts, fills gaps or treats a historical range as a price target.
 */
object HistoricalResearchEngine {
    private val zone: ZoneId = ZoneId.of("America/New_York")

    fun analyze(input: ResearchInput): HistoricalResearch {
        val fiveReport = MarketDataValidator.validate(input.fiveMinute, input.nowMillis)
        val fiveByDate = groupRegularSessions(fiveReport.completed)
        val dates = fiveByDate.keys.sorted().takeLast(input.period.sessions)
        if (dates.isEmpty()) {
            return empty(input, "No completed 5-minute regular-session history")
        }
        val selected = dates.associateWith { fiveByDate.getValue(it) }
        val allBars = selected.values.flatten().sortedBy { it.startMillis }
        if (allBars.size < 10) {
            return empty(input, "Insufficient completed 5-minute bars")
        }

        val dailyRanges = selected.values.mapNotNull { bars ->
            if (bars.isEmpty()) return@mapNotNull null
            val high = bars.maxOf { it.high }
            val low = bars.minOf { it.low }
            val close = bars.last().close
            if (close <= 0.0) null else (high - low) / close * 100.0
        }
        val averageDailyRange = dailyRanges.takeIf { it.isNotEmpty() }?.average()

        val moves = mutableListOf<Move>()
        for ((date, bars) in selected) {
            if (bars.size < 7) continue
            for (i in 0..bars.size - 7) {
                val start = bars[i]
                val end = bars[i + 6]
                if (start.close <= 0.0) continue
                moves += Move((end.close - start.close) / start.close * 100.0, end.startMillis, date)
            }
        }
        val positive = moves.filter { it.value > 0.0 }
        val negative = moves.filter { it.value < 0.0 }
        val maxUp = positive.maxByOrNull { it.value }
        val maxDown = negative.minByOrNull { it.value }
        val averageUp = positive.takeIf { it.isNotEmpty() }?.map { it.value }?.average()
        val averageDown = negative.takeIf { it.isNotEmpty() }?.map { it.value }?.average()
        val averageAbs = moves.takeIf { it.isNotEmpty() }?.map { kotlin.math.abs(it.value) }?.average()

        val volatility = realizedVolatility(selected)
        val reversal = reversalStats(input.fifteenMinute, dates, input.nowMillis)

        val previousHigh = input.previousDayHigh
        val previousLow = input.previousDayLow
        val lastSession = selected[dates.last()] ?: emptyList()
        val support = previousLow ?: lastSession.minOfOrNull { it.low }
        val resistance = previousHigh ?: lastSession.maxOfOrNull { it.high }

        val reasons = buildList {
            add("Completed regular-session 5m bars only; pre/post excluded")
            add("${dates.size} sessions selected; ${allBars.size} bars used")
            add("Actual range ${dates.first()} → ${dates.last()}")
            if (dates.size < input.period.sessions) {
                add("Requested ${input.period.sessions} sessions; only ${dates.size} valid sessions available")
            }
            if (volatility != null) add("Realized 5m volatility annualized from within-session returns")
            if (reversal != null) add("Reversal sessions counted by 15m EMA9/EMA20 crosses after 10:00 ET")
            add("Descriptive statistics only; not a forecast or price target")
        }

        return HistoricalResearch(
            symbol = input.symbol,
            period = input.period,
            requestedSessions = input.period.sessions,
            sessionsUsed = dates.size,
            barsUsed = allBars.size,
            firstSession = dates.first().toString(),
            lastSession = dates.last().toString(),
            historicalVolatilityPercent = volatility,
            averageDailyRangePercent = averageDailyRange,
            averageUpMovePercent = averageUp,
            averageDownMovePercent = averageDown,
            maximumUpMovePercent = maxUp?.value,
            maximumDownMovePercent = maxDown?.value,
            maximumUpAtMillis = maxUp?.atMillis,
            maximumDownAtMillis = maxDown?.atMillis,
            averageAbsoluteMovePercent = averageAbs,
            reversalFrequencyPercent = reversal?.frequencyPercent,
            reversalSessions = reversal?.reversalSessions ?: 0,
            reversalSampleSessions = reversal?.sampleSessions ?: 0,
            support = support,
            resistance = resistance,
            feedLabel = input.feedLabel,
            retrievalTimestampMillis = input.retrievalTimestampMillis,
            insufficientSample = dates.size < input.period.sessions,
            reasons = reasons,
        )
    }

    private fun groupRegularSessions(candles: List<Candle>): Map<LocalDate, List<Candle>> {
        val grouped = mutableMapOf<LocalDate, MutableList<Candle>>()
        for (candle in candles) {
            val dateTime = Instant.ofEpochMilli(candle.startMillis).atZone(zone)
            val date = dateTime.toLocalDate()
            if (!ExchangeCalendar.isTradingDay(date)) continue
            val close = ExchangeCalendar.regularClose(date)
            val time = dateTime.toLocalTime()
            if (time < LocalTime.of(9, 30) || time >= close) continue
            grouped.getOrPut(date) { mutableListOf() }.add(candle)
        }
        return grouped.mapValues { (_, value) -> value.sortedBy { it.startMillis } }
    }

    private fun realizedVolatility(selected: Map<LocalDate, List<Candle>>): Double? {
        val returns = mutableListOf<Double>()
        for (bars in selected.values) {
            for (i in 1 until bars.size) {
                val previous = bars[i - 1].close
                val current = bars[i].close
                if (previous > 0.0 && current > 0.0) returns += ln(current / previous)
            }
        }
        if (returns.size < 2) return null
        val mean = returns.average()
        val variance = returns.sumOf { (it - mean) * (it - mean) } / (returns.size - 1)
        return sqrt(variance) * sqrt(78.0 * 252.0) * 100.0
    }

    private fun reversalStats(series: CandleSeries?, dates: List<LocalDate>, nowMillis: Long): ReversalStats? {
        if (series == null) return null
        val report = MarketDataValidator.validate(series, nowMillis)
        val byDate = mutableMapOf<LocalDate, MutableList<Candle>>()
        for (candle in report.completed) {
            val dateTime = Instant.ofEpochMilli(candle.startMillis).atZone(zone)
            val date = dateTime.toLocalDate()
            if (date !in dates) continue
            val time = dateTime.toLocalTime()
            if (time < LocalTime.of(9, 30) || time >= ExchangeCalendar.regularClose(date)) continue
            byDate.getOrPut(date) { mutableListOf() }.add(candle)
        }
        var sample = 0
        var reversals = 0
        for ((_, bars) in byDate) {
            if (bars.size < 20) continue
            val closes = bars.map { it.close }
            val ema9 = TechnicalIndicatorCalculator.ema(closes, 9)
            val ema20 = TechnicalIndicatorCalculator.ema(closes, 20)
            var crossed = false
            for (i in 1 until bars.size) {
                val time = Instant.ofEpochMilli(bars[i].startMillis).atZone(zone).toLocalTime()
                if (time < LocalTime.of(10, 0) || time > LocalTime.of(15, 30)) continue
                val a = ema9[i]
                val b = ema20[i]
                val pa = ema9[i - 1]
                val pb = ema20[i - 1]
                if (a != null && b != null && pa != null && pb != null &&
                    ((pa <= pb && a > b) || (pa >= pb && a < b))
                ) {
                    crossed = true
                    break
                }
            }
            sample++
            if (crossed) reversals++
        }
        if (sample == 0) return null
        return ReversalStats(reversals, sample, reversals.toDouble() / sample * 100.0)
    }

    private fun empty(input: ResearchInput, reason: String): HistoricalResearch = HistoricalResearch(
        symbol = input.symbol,
        period = input.period,
        requestedSessions = input.period.sessions,
        sessionsUsed = 0,
        barsUsed = 0,
        firstSession = null,
        lastSession = null,
        historicalVolatilityPercent = null,
        averageDailyRangePercent = null,
        averageUpMovePercent = null,
        averageDownMovePercent = null,
        maximumUpMovePercent = null,
        maximumDownMovePercent = null,
        maximumUpAtMillis = null,
        maximumDownAtMillis = null,
        averageAbsoluteMovePercent = null,
        reversalFrequencyPercent = null,
        reversalSessions = 0,
        reversalSampleSessions = 0,
        support = input.previousDayLow,
        resistance = input.previousDayHigh,
        feedLabel = input.feedLabel,
        retrievalTimestampMillis = input.retrievalTimestampMillis,
        insufficientSample = true,
        reasons = listOf(reason, "No values were filled or extrapolated"),
    )

    private data class Move(val value: Double, val atMillis: Long, val date: LocalDate)
    private data class ReversalStats(val reversalSessions: Int, val sampleSessions: Int, val frequencyPercent: Double)
}
