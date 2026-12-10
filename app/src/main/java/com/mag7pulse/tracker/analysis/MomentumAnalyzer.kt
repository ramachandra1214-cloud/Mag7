package com.mag7pulse.tracker.analysis

object MomentumAnalyzer {
    fun analyze(input: AnalysisInput, config: AnalysisConfig): MomentumAnalysis {
        val s = completedSeries(input.hourly, analysisNow(input, Timeframe.H1), config.minHourlyBars)
            ?: completedSeries(input.m15, analysisNow(input, Timeframe.M15), config.minM15Bars)
            ?: completedSeries(input.daily, analysisNow(input, Timeframe.DAILY), config.minDailyBars)
            ?: return MomentumAnalysis(null, null, null, null, null, null, null, MomentumStatus.UNKNOWN, 0.0, 0.0, false, emptyList(), listOf("Momentum timeframe unavailable"))
        val closes = s.closes()
        val rsi = TechnicalIndicatorCalculator.rsi(closes, config.rsiPeriod).lastOrNull { it != null }
        val macd = TechnicalIndicatorCalculator.macd(closes, config.macdFast, config.macdSlow, config.macdSignal)
        val hist = macd.histogram.lastOrNull { it != null }
        val prevHist = macd.histogram.dropLast(1).lastOrNull { it != null }
        val rising = if (hist != null && prevHist != null) hist > prevHist else null
        val roc5 = TechnicalIndicatorCalculator.roc(closes, 5)
        val roc10 = TechnicalIndicatorCalculator.roc(closes, 10)
        var bull = 0.0
        var bear = 0.0
        val reasonsFor = mutableListOf<String>()
        val reasonsAgainst = mutableListOf<String>()
        if (rsi != null) {
            when {
                rsi >= 55.0 && rsi <= 70.0 -> { bull += 22; reasonsFor += "RSI ${"%.1f".format(rsi)} shows bullish momentum" }
                rsi > 70.0 -> { bull += 10; reasonsAgainst += "RSI ${"%.1f".format(rsi)} is overbought" }
                rsi <= 45.0 && rsi >= 30.0 -> { bear += 22; reasonsAgainst += "RSI ${"%.1f".format(rsi)} shows bearish momentum" }
                rsi < 30.0 -> { bear += 10; reasonsFor += "RSI ${"%.1f".format(rsi)} is oversold" }
            }
        }
        if (hist != null) {
            if (hist > 1e-9) { bull += 20; reasonsFor += "MACD histogram is positive" }
            else if (hist < -1e-9) { bear += 20; reasonsAgainst += "MACD histogram is negative" }
            if (rising == true && prevHist != null && hist - prevHist > 1e-9) {
                bull += 10; reasonsFor += "MACD histogram is rising"
            } else if (rising == false && prevHist != null && prevHist - hist > 1e-9) {
                bear += 10; reasonsAgainst += "MACD histogram is falling"
            }
        }
        if (roc5 != null) {
            if (roc5 > 0) { bull += 12; reasonsFor += "5-bar ROC ${"%.2f".format(roc5)}%" }
            else { bear += 12; reasonsAgainst += "5-bar ROC ${"%.2f".format(roc5)}%" }
        }
        if (roc10 != null) {
            if (roc10 > 0) { bull += 10; reasonsFor += "10-bar ROC ${"%.2f".format(roc10)}%" }
            else { bear += 10; reasonsAgainst += "10-bar ROC ${"%.2f".format(roc10)}%" }
        }
        bull = clamp(bull)
        bear = clamp(bear)
        val status = when {
            bull - bear >= 15.0 -> MomentumStatus.BULLISH
            bear - bull >= 15.0 -> MomentumStatus.BEARISH
            else -> MomentumStatus.NEUTRAL
        }
        return MomentumAnalysis(
            rsi, macd.line.lastOrNull { it != null }, macd.signal.lastOrNull { it != null }, hist, rising,
            roc5, roc10, status, bull, bear, true, reasonsFor, reasonsAgainst,
        )
    }
}
