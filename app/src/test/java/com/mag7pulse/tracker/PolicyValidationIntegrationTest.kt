package com.mag7pulse.tracker

import com.mag7pulse.tracker.analysis.AnalysisConfig
import com.mag7pulse.tracker.analysis.BacktestConfig
import com.mag7pulse.tracker.analysis.BacktestEngine
import com.mag7pulse.tracker.analysis.BacktestMetrics
import com.mag7pulse.tracker.analysis.BacktestResult
import com.mag7pulse.tracker.analysis.Candle
import com.mag7pulse.tracker.analysis.Timeframe
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Opt-in chronological policy comparison on real Yahoo data.
 *   MAG7_POLICY=1 ./gradlew testDebugUnitTest --tests '*PolicyValidationIntegrationTest'
 *
 * The last segment is never used to choose a policy. Intraday history is
 * limited by Yahoo's free 60-day window for 15m/5m data.
 */
class PolicyValidationIntegrationTest {
    private data class Policy(
        val name: String,
        val lookback: Int = 1,
        val confidence: Double = 55.0,
        val distance: Double = 0.75,
        val trend: Boolean = false,
    )

    private val policies = listOf(
        Policy("v12", lookback = 3),
        Policy("lookback1"),
        Policy("lookback1_conf50", confidence = 50.0),
        Policy("lookback1_dist1", distance = 1.0),
        Policy("lookback1_dist15", distance = 1.5),
        Policy("lookback1_trend", trend = true),
        Policy("lookback1_trend_dist1", distance = 1.0, trend = true),
        Policy("lookback1_trend_dist15", distance = 1.5, trend = true),
        Policy("lookback1_trend_conf50_dist1", confidence = 50.0, distance = 1.0, trend = true),
    )

    @Test
    fun chronologicalPolicyComparison() {
        assumeTrue(System.getenv("MAG7_POLICY") == "1")
        TICKERS.forEach { t ->
            val daily = fetch(t.symbol, "1d", "5y")
            val hourly = fetch(t.symbol, "1h", "2y")
            val m15 = fetch(t.symbol, "15m", "60d")
            val m5 = fetch(t.symbol, "5m", "60d")
            println("POLICY_MTF_DATA ${t.symbol} daily=${daily.size} h1=${hourly.size} m15=${m15.size} m5=${m5.size}")
            val mtfStart = daily.indexOfFirst { it.startMillis >= m5.first().startMillis }.coerceAtLeast(220)
            val mtfEnd = daily.size - 2
            val mtfBars = mtfEnd - mtfStart + 1
            val splits = listOf(
                "train" to (mtfStart to mtfStart + mtfBars * 60 / 100 - 1),
                "validation" to (mtfStart + mtfBars * 60 / 100 to mtfStart + mtfBars * 80 / 100 - 1),
                "test" to (mtfStart + mtfBars * 80 / 100 to mtfEnd),
            )
            policies.forEach { p ->
                splits.forEach { (split, range) ->
                    val r = BacktestEngine.runMultiTimeframe(
                        t.symbol, daily, hourly, m15, m5,
                        mtfConfig(p), range.first, range.second,
                    )
                    println("POLICY_MTF ${p.name} ${t.symbol} $split ${line(r)}")
                }
            }

            val dailyStart = (daily.size * 60 / 100).coerceAtLeast(220)
            val dailyEnd = daily.size - 2
            val dailySplits = listOf(
                "train" to (dailyStart to dailyStart + (dailyEnd - dailyStart) * 60 / 100 - 1),
                "validation" to (dailyStart + (dailyEnd - dailyStart) * 60 / 100 to dailyStart + (dailyEnd - dailyStart) * 80 / 100 - 1),
                "test" to (dailyStart + (dailyEnd - dailyStart) * 80 / 100 to dailyEnd),
            )
            policies.forEach { p ->
                dailySplits.forEach { (split, range) ->
                    val r = BacktestEngine.run(
                        t.symbol, daily, dailyConfig(p), range.first, range.second,
                    )
                    println("POLICY_DAILY ${p.name} ${t.symbol} $split ${line(r)}")
                }
            }
        }
    }

    private fun mtfConfig(p: Policy): BacktestConfig = BacktestConfig(
        analysisConfig = AnalysisConfig(
            minConfidence = p.confidence,
            maxDistanceToOpposingLevelAtr = p.distance,
            failedBreakoutLookback = p.lookback,
            allowNonBreakoutDirectional = p.trend,
        ),
    )

    private fun dailyConfig(p: Policy): BacktestConfig = BacktestConfig(
        analysisConfig = BacktestConfig().analysisConfig.copy(
            minConfidence = p.confidence,
            maxDistanceToOpposingLevelAtr = p.distance,
            failedBreakoutLookback = p.lookback,
            allowNonBreakoutDirectional = p.trend,
        ),
    )

    private fun line(r: BacktestResult): String {
        val x = r.enhanced
        return "signals=${x.directionalSignals} call=${x.callSignals} put=${x.putSignals} " +
            "acc=${"%.1f".format(x.directionalAccuracy)} callP=${"%.1f".format(x.callPrecision)} " +
            "putP=${"%.1f".format(x.putPrecision)} false=${"%.1f".format(x.falseSignalRate)} " +
            "freq=${"%.1f".format(x.signalFrequency)} ret=${"%.2f".format(x.totalReturnPct)} " +
            "dd=${"%.2f".format(x.maxDrawdownPct)} sharpe=${"%.2f".format(x.sharpe)} " +
            "candidates=${r.enhancedDiagnostics.candidateBullish + r.enhancedDiagnostics.candidateBearish}"
    }

    private fun fetch(symbol: String, interval: String, range: String): List<Candle> {
        val url = "https://query1.finance.yahoo.com/v8/finance/chart/$symbol" +
            "?interval=$interval&range=$range&includePrePost=false"
        val json = httpText(url, timeoutMs = 30_000)
        return YahooChartParser.parseCandles(json, when (interval) {
            "1d" -> Timeframe.DAILY
            "1h" -> Timeframe.H1
            "15m" -> Timeframe.M15
            else -> Timeframe.M5
        })?.candles ?: error("No candles for $symbol $interval")
    }
}
