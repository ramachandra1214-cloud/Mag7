package com.mag7pulse.tracker.analysis

import kotlin.math.abs

internal fun completedSeries(series: CandleSeries?, now: Long, minBars: Int): CandleSeries? {
    val report = MarketDataValidator.validate(series, now)
    if (!report.valid || report.completed.size < minBars) return null
    return CandleSeries(report.timeframe, report.completed)
}

internal fun clamp(v: Double) = v.coerceIn(0.0, 100.0)

internal fun analysisNow(input: AnalysisInput, timeframe: Timeframe): Long =
    if (timeframe == Timeframe.DAILY) input.nowMillis else input.intradayNowMillis ?: input.nowMillis

object TrendAnalyzer {
    fun analyze(input: AnalysisInput, config: AnalysisConfig): TrendAnalysis {
        val daily = timeframeTrend(input.daily, Timeframe.DAILY, analysisNow(input, Timeframe.DAILY), config.minDailyBars, config)
        val hourly = timeframeTrend(input.hourly, Timeframe.H1, analysisNow(input, Timeframe.H1), config.minHourlyBars, config)
        val m15 = timeframeTrend(input.m15, Timeframe.M15, analysisNow(input, Timeframe.M15), config.minM15Bars, config)
        val m5 = timeframeTrend(input.m5, Timeframe.M5, analysisNow(input, Timeframe.M5), config.minM5Bars, config)
        val available = listOf(daily, hourly, m15, m5).filter { it.available }
        val dailyDir = daily.direction
        val hourlyDir = hourly.direction
        val direction = when {
            daily.available && hourly.available &&
                dailyDir == TrendDirection.BULLISH && hourlyDir == TrendDirection.BULLISH -> TrendDirection.BULLISH
            daily.available && hourly.available &&
                dailyDir == TrendDirection.BEARISH && hourlyDir == TrendDirection.BEARISH -> TrendDirection.BEARISH
            daily.available && dailyDir == TrendDirection.BULLISH && !hourly.available -> TrendDirection.BULLISH
            daily.available && dailyDir == TrendDirection.BEARISH && !hourly.available -> TrendDirection.BEARISH
            else -> TrendDirection.NEUTRAL
        }
        val strength = available.map { it.strength }.average().takeIf { it.isFinite() } ?: 0.0
        return TrendAnalysis(
            daily, hourly, m15, m5, direction, strength, available.size,
            available.flatMap { it.reasonsFor }.take(6),
            available.flatMap { it.reasonsAgainst }.take(6),
        )
    }

    private fun timeframeTrend(
        series: CandleSeries?,
        timeframe: Timeframe,
        now: Long,
        minBars: Int,
        config: AnalysisConfig,
    ): TimeframeTrend {
        val s = completedSeries(series, now, minBars)
            ?: return TimeframeTrend(timeframe, TrendDirection.UNKNOWN, 0.0, null, null, null, null, null, null, null, false)
        val closes = s.closes()
        val fast = TechnicalIndicatorCalculator.ema(closes, config.emaFast)
        val mid = TechnicalIndicatorCalculator.ema(closes, config.emaMid)
        val slow = TechnicalIndicatorCalculator.ema(closes, config.emaSlow)
        val long = TechnicalIndicatorCalculator.ema(closes, config.emaLong)
        val adx = TechnicalIndicatorCalculator.adx(s.candles, config.adxPeriod)
        val price = closes.last()
        val f = TechnicalIndicatorCalculator.last(fast)
        val m = TechnicalIndicatorCalculator.last(mid)
        val sl = TechnicalIndicatorCalculator.last(slow)
        val lg = TechnicalIndicatorCalculator.last(long)
        val adxV = TechnicalIndicatorCalculator.last(adx.adx)
        val pdi = TechnicalIndicatorCalculator.last(adx.plusDi)
        val mdi = TechnicalIndicatorCalculator.last(adx.minusDi)
        var bull = 0.0
        var bear = 0.0
        val reasonsFor = mutableListOf<String>()
        val reasonsAgainst = mutableListOf<String>()
        if (m != null) {
            if (price > m) { bull += 12; reasonsFor += "$timeframe price above EMA${config.emaMid}" }
            else { bear += 12; reasonsAgainst += "$timeframe price below EMA${config.emaMid}" }
        }
        if (f != null && m != null) {
            if (f > m) { bull += 16; reasonsFor += "$timeframe EMA${config.emaFast} above EMA${config.emaMid}" }
            else { bear += 16; reasonsAgainst += "$timeframe EMA${config.emaFast} below EMA${config.emaMid}" }
        }
        if (m != null && sl != null) {
            if (m > sl) { bull += 16; reasonsFor += "$timeframe EMA${config.emaMid} above EMA${config.emaSlow}" }
            else { bear += 16; reasonsAgainst += "$timeframe EMA${config.emaMid} below EMA${config.emaSlow}" }
        }
        if (sl != null && lg != null) {
            if (sl > lg) { bull += 14; reasonsFor += "$timeframe EMA${config.emaSlow} above EMA${config.emaLong}" }
            else { bear += 14; reasonsAgainst += "$timeframe EMA${config.emaSlow} below EMA${config.emaLong}" }
        }
        val slopeFast = TechnicalIndicatorCalculator.slope(fast, 5)
        if (slopeFast != null) {
            if (slopeFast > 0.05) { bull += 12; reasonsFor += "$timeframe EMA${config.emaFast} slope rising" }
            else if (slopeFast < -0.05) { bear += 12; reasonsAgainst += "$timeframe EMA${config.emaFast} slope falling" }
        }
        if (adxV != null && pdi != null && mdi != null) {
            if (adxV >= 20.0 && pdi > mdi) { bull += 16; reasonsFor += "$timeframe ADX ${"%.1f".format(adxV)} with +DI > -DI" }
            if (adxV >= 20.0 && mdi > pdi) { bear += 16; reasonsAgainst += "$timeframe ADX ${"%.1f".format(adxV)} with -DI > +DI" }
            if (adxV < 18.0) reasonsAgainst += "$timeframe ADX ${"%.1f".format(adxV)} is weak"
        }
        bull = clamp(bull)
        bear = clamp(bear)
        val direction = when {
            bull - bear >= 15.0 -> TrendDirection.BULLISH
            bear - bull >= 15.0 -> TrendDirection.BEARISH
            else -> TrendDirection.NEUTRAL
        }
        return TimeframeTrend(
            timeframe, direction, abs(bull - bear), adxV, pdi, mdi,
            f, m, sl, lg, true, reasonsFor, reasonsAgainst,
        )
    }
}
