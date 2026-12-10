package com.mag7pulse.tracker.analysis

object MarketRegimeAnalyzer {
    fun analyze(trend: TrendAnalysis, volatility: VolatilityAnalysis): MarketRegimeAnalysis {
        val adx = trend.daily.adx
        val atrPct = volatility.atrPercent
        val reasons = mutableListOf<String>()
        val regime = when {
            volatility.abnormalMove || (atrPct != null && atrPct > 8.0) -> {
                reasons += "Volatility is abnormal"
                MarketRegime.HIGH_VOLATILITY
            }
            trend.daily.direction == TrendDirection.BULLISH && adx != null && adx >= 25.0 -> {
                reasons += "Daily uptrend with ADX ${"%.1f".format(adx)}"
                MarketRegime.STRONG_UPTREND
            }
            trend.daily.direction == TrendDirection.BULLISH -> {
                reasons += "Daily uptrend but ADX confirmation is weak"
                MarketRegime.WEAK_UPTREND
            }
            trend.daily.direction == TrendDirection.BEARISH && adx != null && adx >= 25.0 -> {
                reasons += "Daily downtrend with ADX ${"%.1f".format(adx)}"
                MarketRegime.STRONG_DOWNTREND
            }
            trend.daily.direction == TrendDirection.BEARISH -> {
                reasons += "Daily downtrend but ADX confirmation is weak"
                MarketRegime.WEAK_DOWNTREND
            }
            adx != null && adx < 18.0 -> {
                reasons += "ADX ${"%.1f".format(adx)} indicates a sideways market"
                MarketRegime.SIDEWAYS
            }
            else -> {
                reasons += "Trend direction is unclear"
                MarketRegime.SIDEWAYS
            }
        }
        return MarketRegimeAnalysis(regime, trend.daily.direction, adx, atrPct, reasons)
    }
}
