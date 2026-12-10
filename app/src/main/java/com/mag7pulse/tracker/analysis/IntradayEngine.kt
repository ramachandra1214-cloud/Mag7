package com.mag7pulse.tracker.analysis

import java.util.Locale
import kotlin.math.abs

/**
 * Deterministic intraday movement detector. It consumes only completed bars and
 * never mutates the daily signal. Classifications are descriptive, not
 * predictions.
 */
object IntradayIntelligenceEngine {
    fun analyze(input: IntradayInput, config: IntradayConfig = IntradayConfig()): IntradayAnalysis {
        val available = buildList {
            if (input.oneMinute != null) add("1m")
            if (input.fiveMinute != null) add("5m")
            if (input.fifteenMinute != null) add("15m")
        }
        val missing = listOf("1m", "5m", "15m").filterNot { it in available }
        if (input.sessionOpenMillis <= 0L || input.sessionCloseMillis <= input.sessionOpenMillis) {
            return insufficient(input, available, missing, "Invalid session boundaries")
        }
        val sessionClosed = input.nowMillis > input.sessionCloseMillis
        if (input.nowMillis < input.sessionOpenMillis || sessionClosed) {
            return insufficient(
                input, available, missing,
                if (sessionClosed) "Regular session is closed" else "Regular session has not opened",
                sessionClosed = sessionClosed,
            )
        }

        val oneReport = MarketDataValidator.validate(input.oneMinute, input.nowMillis)
        val fiveReport = MarketDataValidator.validate(input.fiveMinute, input.nowMillis)
        val oneBars = sessionBars(oneReport.completed, input.sessionOpenMillis, input.sessionCloseMillis)
        val fiveBars = sessionBars(fiveReport.completed, input.sessionOpenMillis, input.sessionCloseMillis)
        val useOne = oneBars.size >= config.minOneMinuteBars &&
            freshness(input.nowMillis, oneBars.lastOrNull(), Timeframe.M1) <= config.maxOneMinuteAgeMillis
        val useFive = fiveBars.size >= config.minFiveMinuteBars &&
            freshness(input.nowMillis, fiveBars.lastOrNull(), Timeframe.M5) <= config.maxFiveMinuteAgeMillis
        val bars = when {
            useOne -> oneBars
            useFive -> fiveBars
            else -> return insufficient(
                input, available, missing,
                if (oneBars.isEmpty() && fiveBars.isEmpty()) "No completed intraday candles"
                else "Not enough fresh completed intraday candles",
            )
        }
        val timeframe = if (useOne) Timeframe.M1 else Timeframe.M5
        val report = if (useOne) oneReport else fiveReport
        val timeframeDirections = buildMap {
            if (input.oneMinute != null) put("1m", directionFromSeries(input.oneMinute, input.nowMillis, input.sessionOpenMillis, input.sessionCloseMillis))
            if (input.fiveMinute != null) put("5m", directionFromSeries(input.fiveMinute, input.nowMillis, input.sessionOpenMillis, input.sessionCloseMillis))
            if (input.fifteenMinute != null) put("15m", directionFromSeries(input.fifteenMinute, input.nowMillis, input.sessionOpenMillis, input.sessionCloseMillis))
        }
        val timeframeConflict = timeframeDirections.values.contains(IntradayDirection.UP) &&
            timeframeDirections.values.contains(IntradayDirection.DOWN)
        val timeframeSummary = timeframeDirections.entries.joinToString(" · ") { "${it.key} ${it.value.name}" }
        val last = bars.last()
        val closes = bars.map { it.close }
        val lastClose = last.close

        val change5 = change(bars, 5)
        val change10 = change(bars, 10)
        val change15 = change(bars, 15)
        val change30 = change(bars, 30)
        val prior5 = changeEndingAt(bars, 10, 5)
        val acceleration = if (change5 != null && prior5 != null) change5 - prior5 else null
        val consecutive = consecutiveDirection(bars)

        val ema9 = TechnicalIndicatorCalculator.ema(closes, 9).lastOrNull { it != null }
        val ema20 = TechnicalIndicatorCalculator.ema(closes, 20).lastOrNull { it != null }
        val rsiValues = TechnicalIndicatorCalculator.rsi(closes, 14)
        val rsi = rsiValues.lastOrNull { it != null }
        val rsiChange = if (rsi != null) {
            rsiValues.dropLast(1).takeLast(3).lastOrNull { it != null }?.let { rsi - it }
        } else null
        val macd = TechnicalIndicatorCalculator.macd(closes)
        val hist = macd.histogram.lastOrNull { it != null }
        val histChange = if (hist != null) {
            macd.histogram.dropLast(1).takeLast(3).lastOrNull { it != null }?.let { hist - it }
        } else null

        val vwap = TechnicalIndicatorCalculator.vwap(bars)
        val vwapDistance = if (vwap != null && vwap > 0.0) (lastClose - vwap) / vwap * 100.0 else null
        val relVolume = TechnicalIndicatorCalculator.relativeVolume(bars.map { it.volume }, 20)
        val atrValues = TechnicalIndicatorCalculator.atr(bars, 14)
        val atr = atrValues.lastOrNull { it != null }
        val atrPercent = if (atr != null && lastClose > 0.0) atr / lastClose * 100.0 else null
        val atrBaseline = atrValues.dropLast(1).takeLast(20).filterNotNull().takeIf { it.isNotEmpty() }?.average()
        val atrRatio = if (atr != null && atrBaseline != null && atrBaseline > 0.0) atr / atrBaseline else null
        val ranges = bars.map { it.high - it.low }
        val rangeBaseline = ranges.dropLast(1).takeLast(20).takeIf { it.isNotEmpty() }?.average()
        val rangeRatio = if (rangeBaseline != null && rangeBaseline > 0.0) ranges.last() / rangeBaseline else null

        val sessionHigh = bars.maxOf { it.high }
        val sessionLow = bars.minOf { it.low }
        val prevHigh = input.previousDayHigh
        val prevLow = input.previousDayLow
        val breakout = prevHigh != null && lastClose > prevHigh
        val failedBreakout = prevHigh != null &&
            bars.dropLast(1).lastOrNull()?.high?.let { it > prevHigh } == true && lastClose < prevHigh
        val rejection = (prevHigh != null && last.high > prevHigh && lastClose < prevHigh) ||
            (prevLow != null && last.low < prevLow && lastClose > prevLow)

        val swingsHigh = TechnicalIndicatorCalculator.swingHighs(bars, 2)
        val swingsLow = TechnicalIndicatorCalculator.swingLows(bars, 2)
        val resistance = (listOfNotNull(prevHigh) + swingsHigh.filter { it > lastClose }).minOrNull()
        val support = (listOfNotNull(prevLow) + swingsLow.filter { it < lastClose }).maxOrNull()

        val reversal = reversalDeveloping(change30, change10, ema9, ema20, rsi, config)
        val weakening = momentumWeakening(change30, change5, rsiChange, histChange, config)
        val up = (change15 ?: 0.0) >= config.directionalThresholdPercent &&
            ema9 != null && ema20 != null && ema9 > ema20 &&
            countTrue(
                rsi != null && rsi >= 55.0,
                hist != null && hist > 0.0,
                vwap != null && lastClose > vwap,
            ) >= 2
        val down = (change15 ?: 0.0) <= -config.directionalThresholdPercent &&
            ema9 != null && ema20 != null && ema9 < ema20 &&
            countTrue(
                rsi != null && rsi <= 45.0,
                hist != null && hist < 0.0,
                vwap != null && lastClose < vwap,
            ) >= 2
        val volatilityExpansion = (atrRatio != null && atrRatio >= config.volatilityAtrRatio) ||
            (rangeRatio != null && rangeRatio >= config.volatilityAtrRatio)
        val unusualVolume = relVolume != null && relVolume >= config.unusualVolumeRatio &&
            abs(change5 ?: 0.0) >= config.unusualVolumeMinMovePercent

        val flags = buildList {
            if (volatilityExpansion) add(IntradayFlag.VOLATILITY_EXPANSION)
            if (unusualVolume) add(IntradayFlag.UNUSUAL_VOLUME)
            if (breakout) add(IntradayFlag.BREAKOUT)
            if (failedBreakout) add(IntradayFlag.FAILED_BREAKOUT)
            if (rejection) add(
                if (prevHigh != null && last.high > prevHigh) IntradayFlag.RESISTANCE_REJECTION
                else IntradayFlag.SUPPORT_REJECTION,
            )
        }

        val classification = when {
            reversal -> IntradayClassification.REVERSAL_DEVELOPING
            weakening -> IntradayClassification.MOMENTUM_WEAKENING
            up -> IntradayClassification.UPWARD_MOMENTUM
            down -> IntradayClassification.DOWNWARD_MOMENTUM
            volatilityExpansion -> IntradayClassification.VOLATILITY_EXPANSION
            unusualVolume -> IntradayClassification.UNUSUAL_VOLUME
            else -> IntradayClassification.NO_CLEAR_INTRADAY_DIRECTION
        }
        val direction = when (classification) {
            IntradayClassification.UPWARD_MOMENTUM -> IntradayDirection.UP
            IntradayClassification.DOWNWARD_MOMENTUM -> IntradayDirection.DOWN
            else -> when {
                (change15 ?: 0.0) > 0.05 -> IntradayDirection.UP
                (change15 ?: 0.0) < -0.05 -> IntradayDirection.DOWN
                else -> IntradayDirection.FLAT
            }
        }

        val reasons = buildList {
            add("Completed ${bars.size} ${timeframe.label} bars; last ${time(last.startMillis)}")
            add("5m ${pct(change5)} · 10m ${pct(change10)} · 15m ${pct(change15)} · 30m ${pct(change30)}")
            if (ema9 != null && ema20 != null) add("EMA9 ${num(ema9)} vs EMA20 ${num(ema20)}")
            if (rsi != null) add("RSI ${num(rsi)} (Δ ${pctPoint(rsiChange)})")
            if (hist != null) add("MACD histogram ${num(hist)} (Δ ${num(histChange)})")
            if (vwap != null) add("Session VWAP ${num(vwap)} (distance ${pct(vwapDistance)})")
            if (relVolume != null) add("Relative volume ${num(relVolume)}x")
            if (atrPercent != null) add("ATR ${num(atrPercent)}% of price")
            if (reversal) add("Short-term direction changed against the prior 30m move")
            if (weakening) add("Momentum weakened against the prior 30m move")
            if (breakout) add("Price is above the prior-day high")
            if (failedBreakout) add("Failed breakout: traded above prior-day high and closed back below")
            if (rejection) add("Rejection at a prior-day level")
            if (volatilityExpansion) add("Volatility expansion versus its recent baseline")
            if (unusualVolume) add("Unusual volume versus its 20-bar baseline")
            if (timeframeConflict) add("TIMEFRAME CONFLICT: $timeframeSummary; primary metrics use ${timeframe.label}")
        }

        return IntradayAnalysis(
            symbol = input.symbol,
            classification = classification,
            direction = direction,
            flags = flags,
            usedTimeframe = timeframe,
            completedBars = bars.size,
            availableTimeframes = available,
            missingTimeframes = missing,
            change5m = change5,
            change10m = change10,
            change15m = change15,
            change30m = change30,
            consecutiveCandles = consecutive,
            ema9 = ema9,
            ema20 = ema20,
            rsi = rsi,
            rsiChange = rsiChange,
            macdHistogram = hist,
            macdHistogramChange = histChange,
            sessionVwap = vwap,
            vwapDistancePercent = vwapDistance,
            relativeVolume = relVolume,
            atr = atr,
            atrPercent = atrPercent,
            acceleration = acceleration,
            intradayHigh = sessionHigh,
            intradayLow = sessionLow,
            support = support,
            resistance = resistance,
            breakout = breakout,
            failedBreakout = failedBreakout,
            rejection = rejection,
            reversalDeveloping = reversal,
            lastCompletedBarMillis = last.startMillis,
            providerTimestampMillis = input.providerTimestampMillis ?: last.startMillis,
            retrievalTimestampMillis = input.retrievalTimestampMillis,
            freshnessMillis = freshness(input.nowMillis, last, timeframe),
            dataQuality = report.dataQuality,
            feedLabel = input.feedLabel,
            provisional = input.provisional,
            reasons = reasons,
            timeframeDirections = timeframeDirections,
            timeframeConflict = timeframeConflict,
            timeframeSummary = timeframeSummary,
            sessionClosed = false,
        )
    }

    private fun insufficient(
        input: IntradayInput,
        available: List<String>,
        missing: List<String>,
        reason: String,
        sessionClosed: Boolean = false,
    ): IntradayAnalysis = IntradayAnalysis(
        symbol = input.symbol,
        classification = IntradayClassification.INSUFFICIENT_DATA,
        direction = IntradayDirection.UNKNOWN,
        flags = emptyList(),
        usedTimeframe = null,
        completedBars = 0,
        availableTimeframes = available,
        missingTimeframes = missing,
        change5m = null,
        change10m = null,
        change15m = null,
        change30m = null,
        consecutiveCandles = 0,
        ema9 = null,
        ema20 = null,
        rsi = null,
        rsiChange = null,
        macdHistogram = null,
        macdHistogramChange = null,
        sessionVwap = null,
        vwapDistancePercent = null,
        relativeVolume = null,
        atr = null,
        atrPercent = null,
        acceleration = null,
        intradayHigh = null,
        intradayLow = null,
        support = input.previousDayLow,
        resistance = input.previousDayHigh,
        breakout = false,
        failedBreakout = false,
        rejection = false,
        reversalDeveloping = false,
        lastCompletedBarMillis = null,
        providerTimestampMillis = input.providerTimestampMillis,
        retrievalTimestampMillis = input.retrievalTimestampMillis,
        freshnessMillis = null,
        dataQuality = 0.0,
        feedLabel = input.feedLabel,
        provisional = input.provisional,
        reasons = listOf(reason),
        timeframeDirections = emptyMap(),
        timeframeConflict = false,
        timeframeSummary = "unavailable",
        sessionClosed = sessionClosed,
    )

    private fun sessionBars(candles: List<Candle>, open: Long, close: Long): List<Candle> =
        candles.filter { it.startMillis >= open && it.startMillis < close }

    private fun directionFromSeries(
        series: CandleSeries,
        nowMillis: Long,
        sessionOpenMillis: Long,
        sessionCloseMillis: Long,
    ): IntradayDirection {
        val bars = sessionBars(MarketDataValidator.validate(series, nowMillis).completed, sessionOpenMillis, sessionCloseMillis)
        if (bars.size < 4) return IntradayDirection.UNKNOWN
        val last = bars.last()
        val reference = bars[bars.size - 4]
        if (reference.close <= 0.0) return IntradayDirection.UNKNOWN
        val change = (last.close - reference.close) / reference.close * 100.0
        return when {
            change > 0.05 -> IntradayDirection.UP
            change < -0.05 -> IntradayDirection.DOWN
            else -> IntradayDirection.FLAT
        }
    }

    private fun freshness(now: Long, last: Candle?, timeframe: Timeframe): Long =
        if (last == null) Long.MAX_VALUE else (now - (last.startMillis + timeframe.durationMillis)).coerceAtLeast(0L)

    private fun change(bars: List<Candle>, minutes: Int): Double? {
        if (bars.size < 2) return null
        val last = bars.last()
        val target = last.startMillis - minutes * 60_000L
        val reference = bars.lastOrNull { it.startMillis <= target } ?: return null
        if (reference.close <= 0.0) return null
        return (last.close - reference.close) / reference.close * 100.0
    }

    private fun changeEndingAt(bars: List<Candle>, endMinutesAgo: Int, startMinutesAgo: Int): Double? {
        if (bars.size < 2) return null
        val last = bars.last()
        val end = bars.lastOrNull { it.startMillis <= last.startMillis - endMinutesAgo * 60_000L } ?: return null
        val start = bars.lastOrNull { it.startMillis <= last.startMillis - startMinutesAgo * 60_000L } ?: return null
        if (start.close <= 0.0) return null
        return (end.close - start.close) / start.close * 100.0
    }

    private fun consecutiveDirection(bars: List<Candle>): Int {
        if (bars.isEmpty()) return 0
        val sign = when {
            bars.last().close > bars.last().open -> 1
            bars.last().close < bars.last().open -> -1
            else -> 0
        }
        if (sign == 0) return 0
        var count = 0
        for (bar in bars.asReversed()) {
            val s = when {
                bar.close > bar.open -> 1
                bar.close < bar.open -> -1
                else -> 0
            }
            if (s != sign) break
            count++
        }
        return count * sign
    }

    private fun reversalDeveloping(
        change30: Double?,
        change10: Double?,
        ema9: Double?,
        ema20: Double?,
        rsi: Double?,
        config: IntradayConfig,
    ): Boolean {
        if (change30 == null || change10 == null) return false
        val opposite = (change30 > 0 && change10 < 0) || (change30 < 0 && change10 > 0)
        if (!opposite) return false
        if (abs(change30) < config.directionalThresholdPercent || abs(change10) < config.reversalThresholdPercent) return false
        val cross = ema9 != null && ema20 != null &&
            ((change30 > 0 && ema9 < ema20) || (change30 < 0 && ema9 > ema20))
        val rsiCross = rsi != null && ((change30 > 0 && rsi < 50.0) || (change30 < 0 && rsi > 50.0))
        return cross || rsiCross
    }

    private fun momentumWeakening(
        change30: Double?,
        change5: Double?,
        rsiChange: Double?,
        histChange: Double?,
        config: IntradayConfig,
    ): Boolean {
        if (change30 == null || change5 == null) return false
        if (abs(change30) < config.directionalThresholdPercent) return false
        val opposite = (change30 > 0 && change5 <= 0.0) || (change30 < 0 && change5 >= 0.0)
        if (!opposite) return false
        val rsiFalling = rsiChange != null && abs(rsiChange) >= config.weakeningRsiDelta
        val histFalling = histChange != null &&
            ((change30 > 0 && histChange < 0.0) || (change30 < 0 && histChange > 0.0))
        return rsiFalling || histFalling
    }

    private fun countTrue(vararg values: Boolean): Int = values.count { it }

    private fun num(value: Double?): String = value?.let { String.format(Locale.US, "%.2f", it) } ?: "n/a"
    private fun pct(value: Double?): String = value?.let { String.format(Locale.US, "%+.2f%%", it) } ?: "n/a"
    private fun pctPoint(value: Double?): String = value?.let { String.format(Locale.US, "%+.2f", it) } ?: "n/a"
    private fun time(millis: Long): String = java.time.Instant.ofEpochMilli(millis)
        .atZone(java.time.ZoneId.of("America/New_York"))
        .format(java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss"))
}
