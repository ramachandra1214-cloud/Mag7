package com.mag7pulse.tracker.analysis

import kotlin.math.abs

object VolatilityAnalyzer {
    fun analyze(input: AnalysisInput, config: AnalysisConfig): VolatilityAnalysis {
        val s = completedSeries(input.daily, input.nowMillis, config.minDailyBars)
            ?: return VolatilityAnalysis(null, null, null, null, null, false, 0.0, false, emptyList(), listOf("Daily volatility data unavailable"))
        val closes = s.closes()
        val atr = TechnicalIndicatorCalculator.atr(s.candles, config.atrPeriod).lastOrNull { it != null }
        val price = closes.last()
        val atrPct = if (atr != null && price > 0.0) atr / price * 100.0 else null
        val bb = TechnicalIndicatorCalculator.bollinger(closes, config.bollingerPeriod, config.bollingerStdDev)
        val width = bb.width.lastOrNull { it != null }
        val widthAvg = bb.width.takeLast(20).mapNotNull { it }.average().takeIf { it.isFinite() }
        val expanding = if (width != null && widthAvg != null && widthAvg > 0.0) width > widthAvg * 1.1 else null
        val last = s.candles.last()
        val prev = s.candles.getOrNull(s.candles.size - 2)
        val abnormal = (atrPct != null && atrPct > config.maxAtrPercent) ||
            (prev != null && prev.close > 0.0 && atrPct != null &&
                abs(last.close - prev.close) / prev.close * 100.0 > atrPct * 2.2)
        val suitability = when {
            atrPct == null -> 0.0
            abnormal -> 20.0
            atrPct < config.minAtrPercent -> 45.0
            atrPct > config.maxAtrPercent * 0.75 -> 55.0
            else -> 100.0
        }
        val reasonsFor = mutableListOf<String>()
        val reasonsAgainst = mutableListOf<String>()
        if (atrPct != null) reasonsFor += "ATR is ${"%.2f".format(atrPct)}% of price"
        if (expanding == true) reasonsAgainst += "Volatility is expanding"
        if (abnormal) reasonsAgainst += "Abnormal price movement or excessive volatility"
        if (atrPct != null && atrPct < config.minAtrPercent) reasonsAgainst += "Volatility is too low for reliable confirmation"
        return VolatilityAnalysis(atr, atrPct, width, widthAvg, expanding, abnormal, suitability, true, reasonsFor, reasonsAgainst)
    }
}
