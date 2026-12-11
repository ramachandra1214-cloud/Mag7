package com.mag7pulse.tracker

import com.mag7pulse.tracker.analysis.BacktestConfig
import com.mag7pulse.tracker.analysis.BacktestEngine
import com.mag7pulse.tracker.analysis.Timeframe
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNotNull
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Opt-in real-data backtest:
 *   MAG7_BACKTEST=1 ./gradlew testDebugUnitTest --tests '*BacktestIntegrationTest'
 *
 * Uses 2 years of Yahoo daily candles, a fixed policy configuration and a
 * chronological last-20% out-of-sample window. No threshold is fitted on the
 * test window.
 */
class BacktestIntegrationTest {
    @Test
    fun realDataBacktestAcrossAllElevenTickers() {
        assumeTrue("Set MAG7_BACKTEST=1 to run the real-data backtest", System.getenv("MAG7_BACKTEST") == "1")
        val config = BacktestConfig()
        val rows = mutableListOf<String>()
        TICKERS.forEach { t ->
            val json = runBlocking {
                runCatching {
                    httpText(
                        "https://query1.finance.yahoo.com/v8/finance/chart/${t.symbol}" +
                            "?interval=1d&range=2y&includePrePost=false",
                        15_000,
                    )
                }.getOrNull()
            }
            val series = json?.let { YahooChartParser.parseCandles(it, Timeframe.DAILY) }
            assertNotNull("Yahoo daily history missing for ${t.symbol}", series)
            val result = BacktestEngine.run(t.symbol, series!!.candles, config)
            rows += format(result)
        }
        println("BACKTEST_RESULTS_BEGIN")
        rows.forEach(::println)
        println("BACKTEST_RESULTS_END")
    }

    private fun format(r: com.mag7pulse.tracker.analysis.BacktestResult): String {
        fun m(x: com.mag7pulse.tracker.analysis.BacktestMetrics) = (
            "trades=${x.directionalSignals} call=${x.callSignals} put=${x.putSignals} " +
                "acc=%.1f%% callPrec=%.1f%% putPrec=%.1f%% false=%.1f%% freq=%.1f%% " +
                "ret=%.2f%% dd=%.2f%% sharpe=%.2f avg=%.3f%%"
            ).format(
                x.directionalAccuracy, x.callPrecision, x.putPrecision, x.falseSignalRate,
                x.signalFrequency, x.totalReturnPct, x.maxDrawdownPct, x.sharpe, x.averageTradePct,
            )
        return "${r.ticker} enhanced[${m(r.enhanced)}] baseline[${m(r.baseline)}] " +
            "testStart=${r.testStartIndex} testEnd=${r.testEndIndex}"
    }
}
