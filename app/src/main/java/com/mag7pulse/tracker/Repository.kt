package com.mag7pulse.tracker

import com.mag7pulse.tracker.analysis.AnalysisInput
import com.mag7pulse.tracker.analysis.CandleSeries
import com.mag7pulse.tracker.analysis.MarketAnalysisEngine
import com.mag7pulse.tracker.analysis.MarketDataValidator
import com.mag7pulse.tracker.analysis.ReferenceLevelCalculator
import com.mag7pulse.tracker.analysis.Timeframe
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap

/**
 * Yahoo is the only production regular/extended and daily source. Stooq CSV
 * parsers remain for compatibility and parser tests, but no live Stooq request
 * is made. There is no mock or estimated price in the production path.
 */
object Repository {
    const val SOURCE_YAHOO = Sources.YAHOO
    const val SOURCE_STOOQ = Sources.STOOQ
    const val SOURCE_NONE = Sources.NONE
    const val SOURCE_YAHOO_PRE = Sources.YAHOO_PRE
    const val SOURCE_YAHOO_POST = Sources.YAHOO_POST
    const val SOURCE_YAHOO_OVERNIGHT = Sources.YAHOO_OVERNIGHT

    private val NEW_YORK: ZoneId = SessionClock.NEW_YORK
    private val levelsCache = ConcurrentHashMap<String, Pair<Long, Levels>>()

    internal fun isValidLive(l: Live): Boolean =
        l.price.isFinite() && l.open.isFinite() && l.high.isFinite() && l.low.isFinite() &&
            l.price > 0.0 && l.open > 0.0 && l.high > 0.0 && l.low > 0.0 &&
            l.high >= l.low && l.high >= l.price && l.low <= l.price

    // ---------- Stooq (regular session only) ----------
    internal fun parseStooqCsv(csv: String): Map<String, Live> {
        val out = mutableMapOf<String, Live>()
        for (line in csv.lines().drop(1)) {
            if (line.isBlank()) continue
            val p = line.split(",")
            if (p.size < 8) continue
            val sym = p[0].trim().substringBefore(".").uppercase()
            val o = p[3].trim().toDoubleOrNull()
            val h = p[4].trim().toDoubleOrNull()
            val l = p[5].trim().toDoubleOrNull()
            val c = p[6].trim().toDoubleOrNull()
            if (o != null && h != null && l != null && c != null) {
                val live = Live(c, o, h, l)
                if (isValidLive(live)) out[sym] = live
            }
        }
        return out
    }

    internal fun parseStooqDaily(csv: String, today: LocalDate = LocalDate.now(NEW_YORK)): Levels? =
        csv.lines().drop(1)
            .filter { it.isNotBlank() }
            .mapNotNull { line ->
                val p = line.split(",")
                if (p.size < 5) return@mapNotNull null
                val date = runCatching { LocalDate.parse(p[0].trim()) }.getOrNull() ?: return@mapNotNull null
                if (!date.isBefore(today)) return@mapNotNull null
                val high = p[2].trim().toDoubleOrNull()
                val low = p[3].trim().toDoubleOrNull()
                val close = p[4].trim().toDoubleOrNull()
                if (high == null || low == null || close == null) return@mapNotNull null
                if (low <= 0.0 || high <= 0.0 || close <= 0.0 || low >= high) return@mapNotNull null
                date to Levels(low, high, close, date)
            }
            .maxByOrNull { it.first }
            ?.second

    // ---------- Yahoo compatibility helpers and levels ----------
    internal data class YahooQuote(
        val live: Live,
        val prevClose: Double?,
        val change1h: Double?,
        val marketTimeMillis: Long,
        val preMarket: PriceSnapshot? = null,
        val afterHours: PriceSnapshot? = null,
        val overnight: PriceSnapshot? = null,
    )

    internal fun parseYahooLive(json: String, now: Long = System.currentTimeMillis()): YahooQuote? {
        val chart = YahooChartParser.parseChart(json, now) ?: return null
        val live = chart.live ?: return null
        return YahooQuote(
            live, chart.prevClose, chart.change1h, chart.marketTimeMillis,
            chart.preMarket, chart.afterHours, chart.overnight,
        )
    }

    internal fun parseYahooDaily(json: String, today: LocalDate? = null): Levels? {
        val series = YahooChartParser.parseCandles(json, Timeframe.DAILY) ?: return null
        val zone = NEW_YORK
        val effectiveToday = today ?: LocalDate.now(zone)
        return series.candles
            .filter { c ->
                val d = Instant.ofEpochMilli(c.startMillis).atZone(zone).toLocalDate()
                d.isBefore(effectiveToday)
            }
            .lastOrNull()
            ?.let { Levels(it.low, it.high, it.close, Instant.ofEpochMilli(it.startMillis).atZone(zone).toLocalDate()) }
    }

    internal fun levelsFromSeries(series: CandleSeries?, now: Long): Levels? {
        val report = MarketDataValidator.validate(series, now)
        val last = report.completed.lastOrNull() ?: return null
        if (last.low <= 0.0 || last.high <= 0.0 || last.close <= 0.0 || last.low >= last.high) return null
        val date = Instant.ofEpochMilli(last.startMillis).atZone(NEW_YORK).toLocalDate()
        return Levels(last.low, last.high, last.close, date)
    }

    private fun fetchYahooChart(symbol: String): YahooChart? {
        val url = "https://query1.finance.yahoo.com/v8/finance/chart/$symbol" +
            "?interval=1m&range=1d&includePrePost=true"
        return YahooChartParser.parseChart(httpText(url), System.currentTimeMillis())
    }

    // ---------- Quote assembly ----------
    internal fun buildQuote(
        t: Ticker,
        stooq: Map<String, Live>?,
        chart: YahooChart?,
        levels: Levels?,
        daily: CandleSeries? = null,
        hourly: CandleSeries? = null,
        m15: CandleSeries? = null,
        m5: CandleSeries? = null,
        now: Long = System.currentTimeMillis(),
        session: TradingSession = SessionClock.sessionAt(Instant.ofEpochMilli(now)),
    ): Quote {
        val y = chart?.live
        val s = stooq?.get(t.symbol)
        val regularPrice = y?.price ?: s?.price ?: 0.0
        val provider = when {
            y != null -> SOURCE_YAHOO
            s != null -> SOURCE_STOOQ
            else -> SOURCE_NONE
        }
        val regularTimestamp = chart?.marketTimeMillis?.takeIf { it > 0L }
            ?: if (s != null) now else null
        val freshness = FreshnessPolicy.DEFAULT.assess(
            session = session,
            providerTimestampMillis = regularTimestamp,
            nowMillis = now,
            providerDelayed = true,
            source = provider,
        )
        val displayQuality = when {
            y == null && s == null -> DataQuality.UNAVAILABLE
            freshness.state == FreshnessState.STALE -> DataQuality.STALE
            freshness.state == FreshnessState.UNAVAILABLE -> DataQuality.UNAVAILABLE
            else -> DataQuality.DELAYED
        }
        val display = when {
            y != null -> PriceSnapshot(
                TradingSession.REGULAR, y.price, null, regularTimestamp,
                SOURCE_YAHOO, displayQuality, "Yahoo regular-session price", freshness.state,
            )
            s != null -> PriceSnapshot(
                TradingSession.REGULAR, s.price, null, now,
                SOURCE_STOOQ, displayQuality, "Stooq regular-session price", freshness.state,
            )
            else -> null
        }
        val prevClose = levels?.prevClose ?: chart?.prevClose ?: 0.0
        val support = levels?.support ?: 0.0
        val resistance = levels?.resistance ?: 0.0
        val input = AnalysisInput(
            symbol = t.symbol,
            nowMillis = now,
            regularPrice = regularPrice,
            previousClose = prevClose.takeIf { it > 0.0 },
            previousDayHigh = resistance.takeIf { it > 0.0 },
            previousDayLow = support.takeIf { it > 0.0 },
            daily = daily,
            hourly = hourly,
            m15 = m15,
            m5 = m5,
            regularTimestampMillis = regularTimestamp,
        )
        val analysis = when {
            regularPrice <= 0.0 -> MarketAnalysisEngine.waitAnalysis(input, "Regular-session price is unavailable")
            levels == null -> MarketAnalysisEngine.waitAnalysis(input, "Previous completed day levels are unavailable")
            freshness.state == FreshnessState.STALE ->
                MarketAnalysisEngine.waitAnalysis(input, freshness.reason)
            freshness.state == FreshnessState.UNAVAILABLE ->
                MarketAnalysisEngine.waitAnalysis(input, freshness.reason)
            else -> MarketAnalysisEngine.analyze(input)
        }
        val warnings = buildList {
            if (y == null && s == null) add("No regular-session price")
            if (levels == null) add("Previous-day support/resistance unavailable")
            if (chart == null) add("Yahoo chart unavailable")
            if (freshness.state == FreshnessState.STALE) add(freshness.reason)
            if (freshness.state == FreshnessState.UNAVAILABLE) add(freshness.reason)
            if (analysis.unavailableFactors.isNotEmpty()) add("Unavailable factors: ${analysis.unavailableFactors.joinToString(", ")}")
        }
        val sparkline = daily
            ?.let { MarketDataValidator.validate(it, now).completed.takeLast(60).map { c -> c.close } }
            ?: emptyList()
        val base = Quote(
            symbol = t.symbol,
            name = t.name,
            price = regularPrice,
            open = y?.open ?: 0.0,
            dayHigh = y?.high ?: 0.0,
            dayLow = y?.low ?: 0.0,
            prevClose = prevClose,
            support = support,
            resistance = resistance,
            change1h = chart?.change1h,
            source = provider,
            fetchedAtMillis = regularTimestamp ?: 0L,
            display = display,
            preMarket = chart?.preMarket?.withFreshness(now, session),
            afterHours = chart?.afterHours?.withFreshness(now, session),
            overnight = chart?.overnight?.withFreshness(now, session),
            marketState = session.name,
            signalSource = provider,
            signalQuality = display?.quality ?: DataQuality.UNAVAILABLE,
            warnings = warnings,
            analysis = analysis,
            sparkline = sparkline,
            referenceLevels = ReferenceLevelCalculator.build(
                levels = levels,
                daily = daily,
                m5 = m5,
                currentPrice = regularPrice,
                nowMillis = now,
                source = provider,
            ),
            freshness = freshness,
        )
        val intraday = YahooIntradaySource.analyze(base, chart, m5, m15, now)
        val hasYahooCandles = chart?.oneMinute != null || m5 != null || m15 != null
        return YahooIntradaySource.apply(base, intraday, hasYahooCandles)
    }

    private fun PriceSnapshot.withFreshness(now: Long, session: TradingSession): PriceSnapshot {
        val f = FreshnessPolicy.DEFAULT.assess(
            session = session,
            providerTimestampMillis = timestampMillis,
            nowMillis = now,
            providerDelayed = true,
            source = source,
        )
        return copy(
            quality = if (f.state == FreshnessState.STALE) DataQuality.STALE else quality,
            freshness = f.state,
        )
    }

    private suspend fun fetchSeriesOrNull(symbol: String, timeframe: Timeframe): CandleSeries? =
        try {
            YahooHistoryClient.series(symbol, timeframe)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            null
        }

    suspend fun fetchAll(
        diagnostics: DiagnosticsTracker? = null,
        onQuote: ((Quote) -> Unit)? = null,
    ): FetchResult = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val session = SessionClock.sessionAt(Instant.ofEpochMilli(now))
        ProcessLogger.log(LogCategory.REFRESH, "Refresh started for ${TICKERS.size} tickers")
        val failures = java.util.concurrent.ConcurrentHashMap<String, String>()
        val quotes = TICKERS.map { t ->
            async {
                diagnostics?.markFetching(t.symbol)
                try {
                    val chart = try {
                        fetchYahooChart(t.symbol)
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (e: Exception) {
                        ProcessLogger.log(LogCategory.PROVIDER, "Yahoo live chart failed: ${e.message}", t.symbol)
                        null
                    }
                    val daily = fetchSeriesOrNull(t.symbol, Timeframe.DAILY)
                    val hourly = fetchSeriesOrNull(t.symbol, Timeframe.H1)
                    val m15 = fetchSeriesOrNull(t.symbol, Timeframe.M15)
                    val m5 = fetchSeriesOrNull(t.symbol, Timeframe.M5)
                    val levels = levelsFromSeries(daily, now) ?: run {
                        ProcessLogger.log(LogCategory.VALIDATION, "No completed levels for ${t.symbol}", t.symbol)
                        null
                    }
                    val q = buildQuote(t, null, chart, levels, daily, hourly, m15, m5, now, session)
                    val ext = q.extendedSnapshots.maxByOrNull { it.timestampMillis ?: 0L }
                    if (q.displayPrice != null) {
                        diagnostics?.markSuccess(
                            t.symbol,
                            q.display?.source,
                            ext?.source,
                            q.displayTimestampMillis,
                            ext?.timestampMillis,
                            System.currentTimeMillis(),
                        )
                        ProcessLogger.log(
                            LogCategory.ANALYSIS,
                            "Signal ${q.signal} bull=${"%.0f".format(q.analysis?.bullishScore ?: 0.0)} " +
                                "bear=${"%.0f".format(q.analysis?.bearishScore ?: 0.0)} " +
                                "conf=${"%.0f".format(q.analysis?.confidence ?: 0.0)}",
                            t.symbol,
                        )
                    } else {
                        failures[t.symbol] = "No valid regular-session price"
                        diagnostics?.markFailed(t.symbol, "NO_DATA", "No valid regular-session price")
                    }
                    onQuote?.invoke(q)
                    q
                } catch (ce: CancellationException) {
                    throw ce
                } catch (t2: Throwable) {
                    failures[t.symbol] = t2.message ?: "Fetch failed"
                    diagnostics?.markFailed(t.symbol, "FETCH", t2.message ?: "Fetch failed")
                    ProcessLogger.log(LogCategory.ERROR, "Ticker fetch failed: ${t2.message}", t.symbol)
                    emptyQuote(t).also { onQuote?.invoke(it) }
                }
            }
        }.awaitAll()
        val warnings = buildList {
            quotes.forEach { q -> q.warnings.forEach { add("${q.symbol}: $it") } }
        }.distinct()
        ProcessLogger.log(LogCategory.REFRESH, "Refresh finished: ${quotes.count { it.displayPrice != null }}/${TICKERS.size} with regular prices")
        FetchResult(quotes, warnings, failures.toMap())
    }

    internal fun placeholderQuote(t: Ticker): Quote = emptyQuote(t)

    private fun emptyQuote(t: Ticker): Quote {
        val input = AnalysisInput(t.symbol, System.currentTimeMillis(), 0.0, null, null, null, null, null, null, null, null)
        return Quote(
            t.symbol, t.name, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, null, SOURCE_NONE,
            display = null, signalQuality = DataQuality.UNAVAILABLE,
            warnings = listOf("Fetch failed"),
            analysis = MarketAnalysisEngine.waitAnalysis(input, "Fetch failed"),
            freshness = QuoteFreshness(
                FreshnessState.UNAVAILABLE, null, null, FreshnessPolicy.DEFAULT.regularStaleAfterMillis,
                TradingSession.CLOSED, "No provider quote",
            ),
            intradayProvider = IntradayProvider.NONE,
            intradayQuality = DataQuality.UNAVAILABLE,
            intradayReason = "Fetch failed",
        )
    }
}
