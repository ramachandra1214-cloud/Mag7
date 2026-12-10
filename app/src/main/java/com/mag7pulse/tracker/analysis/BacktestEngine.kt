package com.mag7pulse.tracker.analysis

import com.mag7pulse.tracker.Signal
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import kotlin.math.sqrt

data class BacktestConfig(
    val warmupBars: Int = 220,
    val commissionBps: Double = 5.0,
    val slippageBps: Double = 2.0,
    val annualization: Int = 252,
    val analysisConfig: AnalysisConfig = AnalysisConfig(
        minDataQuality = 50.0,
        minConfidence = 50.0,
        minBullishScore = 55.0,
        minBearishScore = 55.0,
        minScoreDifference = 10.0,
        minTimeframesForDirectional = 1,
        allowDailyOnly = true,
        requireVolumeConfirmation = true,
        requireMomentumConfirmation = true,
    ),
)

data class BacktestTrade(
    val index: Int,
    val signal: Signal,
    val nextReturn: Double,
    val netReturn: Double,
    val correct: Boolean,
)

data class BacktestMetrics(
    val ticker: String,
    val barsEvaluated: Int,
    val directionalSignals: Int,
    val callSignals: Int,
    val putSignals: Int,
    val waitSignals: Int,
    val directionalAccuracy: Double,
    val callPrecision: Double,
    val callRecall: Double,
    val putPrecision: Double,
    val putRecall: Double,
    val falseSignalRate: Double,
    val signalFrequency: Double,
    val totalReturnPct: Double,
    val maxDrawdownPct: Double,
    val sharpe: Double,
    val averageTradePct: Double,
)

/** Counts are for bars where price was outside the previous-day range, unless stated otherwise. */
data class BacktestDiagnostics(
    val ticker: String,
    val barsEvaluated: Int,
    val candidateBullish: Int,
    val candidateBearish: Int,
    val candidateNone: Int,
    val checkFailures: Map<String, Int>,
    val checkLabels: Map<String, String>,
    val timeframeCoverage: Map<String, Int>,
)

data class BacktestResult(
    val ticker: String,
    val enhanced: BacktestMetrics,
    val baseline: BacktestMetrics,
    val enhancedTrades: List<BacktestTrade>,
    val baselineTrades: List<BacktestTrade>,
    val testStartIndex: Int,
    val testEndIndex: Int,
    val enhancedDiagnostics: BacktestDiagnostics,
    val timeframeMode: String = "daily-only",
)

object BacktestEngine {
    private val NY = ZoneId.of("America/New_York")

    fun run(
        ticker: String,
        daily: List<Candle>,
        config: BacktestConfig = BacktestConfig(),
        evaluationStartIndex: Int? = null,
        evaluationEndIndex: Int? = null,
    ): BacktestResult = runInternal(
        ticker, daily, null, null, null, config, evaluationStartIndex, evaluationEndIndex, "daily-only",
    )

    /**
     * Supplies the same four timeframe inputs as the live engine. Intraday
     * series must already be real historical data; no bars are synthesized.
     */
    fun runMultiTimeframe(
        ticker: String,
        daily: List<Candle>,
        hourly: List<Candle>,
        m15: List<Candle>,
        m5: List<Candle>,
        config: BacktestConfig = BacktestConfig(),
        evaluationStartIndex: Int? = null,
        evaluationEndIndex: Int? = null,
    ): BacktestResult = runInternal(
        ticker, daily, hourly, m15, m5, config, evaluationStartIndex, evaluationEndIndex, "daily+h1+15m+5m",
    )

    private fun runInternal(
        ticker: String,
        daily: List<Candle>,
        hourly: List<Candle>?,
        m15: List<Candle>?,
        m5: List<Candle>?,
        config: BacktestConfig,
        evaluationStartIndex: Int?,
        evaluationEndIndex: Int?,
        timeframeMode: String,
    ): BacktestResult {
        require(daily.size > config.warmupBars + 2) { "Not enough daily candles for backtest" }
        val ordered = daily.sortedBy { it.startMillis }
        val h1 = hourly?.sortedBy { it.startMillis }
        val q15 = m15?.sortedBy { it.startMillis }
        val q5 = m5?.sortedBy { it.startMillis }
        val start = (evaluationStartIndex ?: (ordered.size * 0.8).toInt()).coerceAtLeast(config.warmupBars)
        val end = (evaluationEndIndex ?: (ordered.size - 1)).coerceAtMost(ordered.size - 2)
        require(end > start) { "Evaluation range is empty" }
        val enhanced = mutableListOf<BacktestTrade>()
        val baseline = mutableListOf<BacktestTrade>()
        val candidates = mutableMapOf("BULLISH" to 0, "BEARISH" to 0, "NONE" to 0)
        val failures = mutableMapOf<String, Int>()
        val labels = mutableMapOf<String, String>()
        val coverage = mutableMapOf("daily" to 0, "h1" to 0, "m15" to 0, "m5" to 0)

        for (i in start..end) {
            val prefix = ordered.subList(0, i + 1)
            val candle = ordered[i]
            val prev = ordered[i - 1]
            val now = candle.startMillis + Timeframe.DAILY.durationMillis
            val dayEnd = sessionClose(candle)
            val input = AnalysisInput(
                symbol = ticker,
                nowMillis = now,
                regularPrice = candle.close,
                previousClose = prev.close,
                previousDayHigh = prev.high,
                previousDayLow = prev.low,
                daily = CandleSeries(Timeframe.DAILY, prefix),
                hourly = slice(h1, dayEnd, Timeframe.H1),
                m15 = slice(q15, dayEnd, Timeframe.M15),
                m5 = slice(q5, dayEnd, Timeframe.M5),
                regularTimestampMillis = dayEnd,
                intradayNowMillis = if (h1 != null || q15 != null || q5 != null) dayEnd else null,
            )
            val analysis = MarketAnalysisEngine.analyze(input, config.analysisConfig)
            val dd = analysis.decisionDiagnostics
            if (dd != null) {
                candidates[dd.candidate] = (candidates[dd.candidate] ?: 0) + 1
                if (dd.candidate != "NONE") {
                    dd.failedChecks.forEach {
                        failures[it.id] = (failures[it.id] ?: 0) + 1
                        labels[it.id] = it.label
                    }
                }
            }
            if (analysis.trend?.daily?.available == true) coverage["daily"] = coverage.getValue("daily") + 1
            if (analysis.trend?.hourly?.available == true) coverage["h1"] = coverage.getValue("h1") + 1
            if (analysis.trend?.m15?.available == true) coverage["m15"] = coverage.getValue("m15") + 1
            if (analysis.trend?.m5?.available == true) coverage["m5"] = coverage.getValue("m5") + 1

            val nextReturn = if (candle.close > 0.0) (ordered[i + 1].close - candle.close) / candle.close else 0.0
            val cost = (config.commissionBps + config.slippageBps) / 10_000.0
            if (analysis.signal == Signal.CALL || analysis.signal == Signal.PUT) {
                val direction = if (analysis.signal == Signal.CALL) 1.0 else -1.0
                val net = direction * nextReturn - cost
                enhanced += BacktestTrade(i, analysis.signal, nextReturn, net, net > 0.0)
            }
            val simple = when {
                candle.close > prev.high -> Signal.CALL
                candle.close < prev.low -> Signal.PUT
                else -> Signal.WAIT
            }
            if (simple == Signal.CALL || simple == Signal.PUT) {
                val direction = if (simple == Signal.CALL) 1.0 else -1.0
                val net = direction * nextReturn - cost
                baseline += BacktestTrade(i, simple, nextReturn, net, net > 0.0)
            }
        }
        val enhancedMetrics = metrics(ticker, enhanced, end - start + 1, ordered, start, end)
        val baselineMetrics = metrics(ticker, baseline, end - start + 1, ordered, start, end)
        val diagnostics = BacktestDiagnostics(
            ticker, end - start + 1, candidates.getValue("BULLISH"), candidates.getValue("BEARISH"),
            candidates.getValue("NONE"), failures.toSortedMap(), labels, coverage,
        )
        return BacktestResult(
            ticker, enhancedMetrics, baselineMetrics, enhanced, baseline, start, end, diagnostics, timeframeMode,
        )
    }

    private fun sessionClose(candle: Candle): Long {
        val date = Instant.ofEpochMilli(candle.startMillis).atZone(NY).toLocalDate()
        return date.atTime(LocalTime.of(16, 0)).atZone(NY).toInstant().toEpochMilli()
    }

    private fun slice(candles: List<Candle>?, dayEnd: Long, timeframe: Timeframe): CandleSeries? {
        if (candles == null) return null
        val part = candles.takeWhile { it.startMillis < dayEnd }
        return part.takeIf { it.isNotEmpty() }?.let { CandleSeries(timeframe, it) }
    }

    private fun metrics(
        ticker: String,
        trades: List<BacktestTrade>,
        bars: Int,
        candles: List<Candle>,
        start: Int,
        end: Int,
    ): BacktestMetrics {
        val calls = trades.filter { it.signal == Signal.CALL }
        val puts = trades.filter { it.signal == Signal.PUT }
        val correct = trades.count { it.correct }
        val upDays = (start..end).count { i -> i + 1 < candles.size && candles[i + 1].close > candles[i].close }
        val downDays = (start..end).count { i -> i + 1 < candles.size && candles[i + 1].close < candles[i].close }
        val callCorrect = calls.count { it.correct }
        val putCorrect = puts.count { it.correct }
        val equity = mutableListOf(1.0)
        var eq = 1.0
        var maxDd = 0.0
        var peak = 1.0
        for (t in trades) {
            eq *= (1.0 + t.netReturn)
            peak = maxOf(peak, eq)
            maxDd = maxOf(maxDd, (peak - eq) / peak)
            equity += eq
        }
        val returns = equity.zipWithNext { a, b -> if (a > 0.0) (b - a) / a else 0.0 }
        val mean = returns.average().takeIf { it.isFinite() } ?: 0.0
        val sd = if (returns.size > 1) {
            sqrt(returns.sumOf { (it - mean) * (it - mean) } / (returns.size - 1))
        } else 0.0
        val sharpe = if (sd > 0.0) mean / sd * sqrt(252.0) else 0.0
        return BacktestMetrics(
            ticker = ticker,
            barsEvaluated = bars,
            directionalSignals = trades.size,
            callSignals = calls.size,
            putSignals = puts.size,
            waitSignals = (bars - trades.size).coerceAtLeast(0),
            directionalAccuracy = if (trades.isNotEmpty()) correct.toDouble() / trades.size * 100.0 else 0.0,
            callPrecision = if (calls.isNotEmpty()) callCorrect.toDouble() / calls.size * 100.0 else 0.0,
            callRecall = if (upDays > 0) callCorrect.toDouble() / upDays * 100.0 else 0.0,
            putPrecision = if (puts.isNotEmpty()) putCorrect.toDouble() / puts.size * 100.0 else 0.0,
            putRecall = if (downDays > 0) putCorrect.toDouble() / downDays * 100.0 else 0.0,
            falseSignalRate = if (trades.isNotEmpty()) (trades.size - correct).toDouble() / trades.size * 100.0 else 0.0,
            signalFrequency = if (bars > 0) trades.size.toDouble() / bars * 100.0 else 0.0,
            totalReturnPct = (eq - 1.0) * 100.0,
            maxDrawdownPct = maxDd * 100.0,
            sharpe = sharpe,
            averageTradePct = if (trades.isNotEmpty()) trades.map { it.netReturn }.average() * 100.0 else 0.0,
        )
    }
}
