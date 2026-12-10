package com.mag7pulse.tracker

import com.mag7pulse.tracker.analysis.AnalysisConfig
import com.mag7pulse.tracker.analysis.BacktestConfig
import com.mag7pulse.tracker.analysis.BacktestEngine
import com.mag7pulse.tracker.analysis.Candle
import com.mag7pulse.tracker.analysis.Timeframe
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

/**
 * Opt-in audit against real Yahoo history. It prints the rejection counts used
 * by the v1.3 root-cause report; it does not assert profitability.
 */
class EngineAuditIntegrationTest {
    private val ny = ZoneId.of("America/New_York")

    @Test
    fun dailyOnlyRejectionAudit() {
        assumeTrue(System.getenv("MAG7_AUDIT") == "1")
        TICKERS.forEach { t ->
            val daily = fetch(t.symbol, "1d", "5y")
            val result = BacktestEngine.run(t.symbol, daily, BacktestConfig())
            val d = result.enhancedDiagnostics
            println(
                "AUDIT_DAILY ${t.symbol} bars=${d.barsEvaluated} candidates=${d.candidateBullish + d.candidateBearish} " +
                    "bull=${d.candidateBullish} bear=${d.candidateBearish} none=${d.candidateNone} " +
                    "signals=${result.enhanced.directionalSignals} coverage=${d.timeframeCoverage}",
            )
            d.checkFailures.forEach { (id, count) -> println("AUDIT_DAILY_FAIL ${t.symbol} $id=$count") }
        }
    }

    @Test
    fun multiTimeframeRejectionAudit() {
        assumeTrue(System.getenv("MAG7_AUDIT") == "1")
        TICKERS.forEach { t ->
            val daily = fetch(t.symbol, "1d", "5y")
            val hourly = fetch(t.symbol, "1h", "2y")
            val m15 = fetch(t.symbol, "15m", "60d")
            val m5 = fetch(t.symbol, "5m", "60d")
            val firstIntraday = m5.first().startMillis
            val start = daily.indexOfFirst {
                it.startMillis >= firstIntraday && indexOfDaily(daily, it) >= 220
            }.let { if (it < 0) 220 else it }
            val result = BacktestEngine.runMultiTimeframe(
                t.symbol, daily, hourly, m15, m5,
                BacktestConfig(analysisConfig = AnalysisConfig()),
                evaluationStartIndex = start,
                evaluationEndIndex = daily.size - 2,
            )
            val d = result.enhancedDiagnostics
            println(
                "AUDIT_MTF ${t.symbol} bars=${d.barsEvaluated} candidates=${d.candidateBullish + d.candidateBearish} " +
                    "bull=${d.candidateBullish} bear=${d.candidateBearish} none=${d.candidateNone} " +
                    "signals=${result.enhanced.directionalSignals} coverage=${d.timeframeCoverage} mode=${result.timeframeMode}",
            )
            d.checkFailures.forEach { (id, count) -> println("AUDIT_MTF_FAIL ${t.symbol} $id=$count") }
        }
    }

    private fun indexOfDaily(candles: List<Candle>, candle: Candle): Int = candles.indexOf(candle)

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
