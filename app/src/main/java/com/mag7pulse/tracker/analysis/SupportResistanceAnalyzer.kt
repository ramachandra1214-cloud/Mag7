package com.mag7pulse.tracker.analysis

import kotlin.math.abs

object SupportResistanceAnalyzer {
    fun analyze(input: AnalysisInput, config: AnalysisConfig): SupportResistanceAnalysis {
        val s = completedSeries(input.daily, input.nowMillis, config.minDailyBars)
        val daily = s?.candles
        val prevHigh = input.previousDayHigh ?: daily?.lastOrNull()?.high
        val prevLow = input.previousDayLow ?: daily?.lastOrNull()?.low
        val prevClose = input.previousClose ?: daily?.lastOrNull()?.close
        if (prevHigh == null || prevLow == null || prevHigh <= 0.0 || prevLow <= 0.0 || prevLow >= prevHigh) {
            return SupportResistanceAnalysis(null, null, prevClose, emptyList(), emptyList(), null, null, false, false, null, 0.0, 0.0, false, emptyList(), listOf("Previous completed day levels unavailable"))
        }
        val price = input.regularPrice
        val swingsHigh = daily?.let { TechnicalIndicatorCalculator.swingHighs(it, config.swingLookback) } ?: emptyList()
        val swingsLow = daily?.let { TechnicalIndicatorCalculator.swingLows(it, config.swingLookback) } ?: emptyList()
        val supportCandidates = (swingsLow + listOf(prevLow)).filter { it > 0.0 && it <= price }.sortedDescending()
        val resistanceCandidates = (swingsHigh + listOf(prevHigh)).filter { it > 0.0 && it >= price }.sorted()
        val nearestSupport = supportCandidates.firstOrNull()
        val nearestResistance = resistanceCandidates.firstOrNull()
        val atr = daily?.let { TechnicalIndicatorCalculator.atr(it, config.atrPeriod).lastOrNull { v -> v != null } }
        val breakout = price > prevHigh
        val failedBreakout = daily?.takeLast(config.failedBreakoutLookback.coerceAtLeast(1))
            ?.any { it.high > prevHigh && it.close < prevHigh } == true
        val opposingDistanceAtr = when {
            nearestResistance != null && atr != null && atr > 0.0 && nearestResistance > price ->
                (nearestResistance - price) / atr
            nearestSupport != null && atr != null && atr > 0.0 && nearestSupport < price ->
                (price - nearestSupport) / atr
            else -> null
        }
        var bull = 0.0
        var bear = 0.0
        val reasonsFor = mutableListOf<String>()
        val reasonsAgainst = mutableListOf<String>()
        if (breakout) { bull += 35; reasonsFor += "Regular price is above previous day's high (${"%.2f".format(prevHigh)})" }
        if (price < prevLow) { bear += 35; reasonsAgainst += "Regular price is below previous day's low (${"%.2f".format(prevLow)})" }
        if (failedBreakout) { bear += 25; reasonsAgainst += "Recent failed breakout above previous day's high" }
        if (!breakout && !failedBreakout && price in prevLow..prevHigh) {
            reasonsAgainst += "Price is inside previous day's range; no breakout"
        }
        if (nearestSupport != null && atr != null && atr > 0.0 && abs(price - nearestSupport) / atr < 0.5) {
            bull += 10; reasonsFor += "Price is near support ${"%.2f".format(nearestSupport)}"
        }
        if (nearestResistance != null && atr != null && atr > 0.0 && abs(nearestResistance - price) / atr < 0.5) {
            bear += 10; reasonsAgainst += "Price is near resistance ${"%.2f".format(nearestResistance)}"
        }
        if (opposingDistanceAtr != null && opposingDistanceAtr < config.maxDistanceToOpposingLevelAtr) {
            reasonsAgainst += "Price is too close to the next opposing level (${"%.2f".format(opposingDistanceAtr)} ATR)"
        }
        return SupportResistanceAnalysis(
            prevHigh, prevLow, prevClose, swingsHigh, swingsLow, nearestSupport, nearestResistance,
            breakout, failedBreakout, opposingDistanceAtr, clamp(bull), clamp(bear), true, reasonsFor, reasonsAgainst,
        )
    }
}
