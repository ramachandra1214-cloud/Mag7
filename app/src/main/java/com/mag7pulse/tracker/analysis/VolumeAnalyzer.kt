package com.mag7pulse.tracker.analysis

object VolumeAnalyzer {
    fun analyze(input: AnalysisInput, config: AnalysisConfig): VolumeAnalysis {
        val s = completedSeries(input.m15, analysisNow(input, Timeframe.M15), config.minM15Bars)
            ?: completedSeries(input.hourly, analysisNow(input, Timeframe.H1), config.minHourlyBars)
            ?: completedSeries(input.daily, analysisNow(input, Timeframe.DAILY), config.minDailyBars)
            ?: return VolumeAnalysis(null, null, null, VolumeStatus.UNAVAILABLE, 0.0, 0.0, false, emptyList(), listOf("Volume timeframe unavailable"))
        val volumes = s.volumes()
        if (volumes.all { it <= 0.0 }) {
            return VolumeAnalysis(null, null, null, VolumeStatus.UNAVAILABLE, 0.0, 0.0, false, emptyList(), listOf("Volume unavailable from provider"))
        }
        val rel = TechnicalIndicatorCalculator.relativeVolume(volumes, config.volumeAveragePeriod)
        val vwap = TechnicalIndicatorCalculator.vwap(s.candles.takeLast(78))
        val price = s.candles.last().close
        val above = vwap?.let { price > it }
        var bull = 0.0
        var bear = 0.0
        val reasonsFor = mutableListOf<String>()
        val reasonsAgainst = mutableListOf<String>()
        if (rel != null) {
            if (rel >= 1.2) {
                if (above == true) { bull += 30; reasonsFor += "Relative volume ${"%.2f".format(rel)}x with price above VWAP" }
                if (above == false) { bear += 30; reasonsAgainst += "Relative volume ${"%.2f".format(rel)}x with price below VWAP" }
                if (above == null) {
                    val last = s.candles.last()
                    if (last.close >= last.open) { bull += 20; reasonsFor += "Relative volume ${"%.2f".format(rel)}x on an up bar" }
                    else { bear += 20; reasonsAgainst += "Relative volume ${"%.2f".format(rel)}x on a down bar" }
                }
            } else {
                reasonsAgainst += "Relative volume ${"%.2f".format(rel)}x is below 1.2x confirmation"
            }
        }
        if (above == true) { bull += 15; reasonsFor += "Price above intraday VWAP" }
        if (above == false) { bear += 15; reasonsAgainst += "Price below intraday VWAP" }
        val status = when {
            rel != null && rel >= 1.2 && above == true -> VolumeStatus.CONFIRMED_BULLISH
            rel != null && rel >= 1.2 && above == false -> VolumeStatus.CONFIRMED_BEARISH
            rel != null && rel >= 1.2 -> if (s.candles.last().close >= s.candles.last().open) VolumeStatus.CONFIRMED_BULLISH else VolumeStatus.CONFIRMED_BEARISH
            else -> VolumeStatus.WEAK
        }
        return VolumeAnalysis(rel, vwap, above, status, clamp(bull), clamp(bear), true, reasonsFor, reasonsAgainst)
    }
}
