package com.mag7pulse.tracker

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random

/**
 * Data order (automatic fallback, never blank):
 *  1. Stooq CSV — labelled "DELAYED • Stooq".
 *  2. Yahoo Finance chart API — labelled "DELAYED • Yahoo".
 *  3. Mock random-walk data — labelled "MOCK DATA", only when both real
 *     sources fail. Mock and real data are never mixed for one ticker.
 *
 * Support/Resistance = the last completed trading day's Low/High before
 * today. Today's changing high/low are never used as yesterday's levels.
 */
object Repository {
    const val SOURCE_STOOQ = "DELAYED • Stooq"
    const val SOURCE_YAHOO = "DELAYED • Yahoo"
    const val SOURCE_MOCK = "MOCK DATA"
    const val ESTIMATED_LEVELS = " (est. levels)"

    private val NEW_YORK: ZoneId = ZoneId.of("America/New_York")
    private val levelsCache = ConcurrentHashMap<String, Pair<Long, Levels>>()
    private val history = mutableMapOf<String, MutableList<Pair<Long, Double>>>()
    private val mockPrices = ConcurrentHashMap<String, Double>()

    fun historyOf(symbol: String): List<Pair<Long, Double>> =
        synchronized(history) { history[symbol]?.toList() ?: emptyList() }

    private fun http(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 8000
        c.readTimeout = 8000
        c.setRequestProperty("User-Agent", "Mozilla/5.0 (Android) Mag7Pulse")
        try {
            if (c.responseCode !in 200..299) error("HTTP ${c.responseCode}")
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    internal fun isValidLive(l: Live): Boolean =
        l.price.isFinite() && l.open.isFinite() && l.high.isFinite() && l.low.isFinite() &&
            l.price > 0.0 && l.open > 0.0 && l.high > 0.0 && l.low > 0.0 &&
            l.high >= l.low && l.high >= l.price && l.low <= l.price

    // ---------- Source 1: Stooq ----------
    /** Columns: Symbol,Date,Time,Open,High,Low,Close,Volume */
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

    private data class DailyBar(val date: LocalDate, val levels: Levels)

    /** Columns: Date,Open,High,Low,Close,Volume. Picks the last completed day before [today]. */
    internal fun parseStooqDaily(csv: String, today: LocalDate = LocalDate.now(NEW_YORK)): Levels? =
        csv.lines().drop(1)
            .filter { it.isNotBlank() }
            .mapNotNull { line ->
                val p = line.split(",")
                if (p.size < 5) return@mapNotNull null
                val date = runCatching { LocalDate.parse(p[0].trim()) }.getOrNull()
                    ?: return@mapNotNull null
                if (!date.isBefore(today)) return@mapNotNull null
                val high = p[2].trim().toDoubleOrNull()
                val low = p[3].trim().toDoubleOrNull()
                val close = p[4].trim().toDoubleOrNull()
                if (high == null || low == null || close == null) return@mapNotNull null
                if (low <= 0.0 || high <= 0.0 || close <= 0.0 || low >= high) return@mapNotNull null
                DailyBar(date, Levels(low, high, close))
            }
            .maxByOrNull { it.date }
            ?.levels

    private fun stooqLive(): Map<String, Live> {
        val syms = TICKERS.joinToString(",") { it.symbol.lowercase() + ".us" }
        val csv = http("https://stooq.com/q/l/?s=$syms&f=sd2t2ohlcv&h&e=csv")
        val out = parseStooqCsv(csv)
        if (out.isEmpty()) error("Stooq returned no valid data")
        return out
    }

    private fun stooqLevels(sym: String): Levels {
        val csv = http("https://stooq.com/q/d/l/?s=${sym.lowercase()}.us&i=d")
        return parseStooqDaily(csv) ?: error("Stooq daily has no completed levels for $sym")
    }

    // ---------- Source 2: Yahoo ----------
    internal data class YahooQuote(
        val live: Live,
        val prevClose: Double?,
        val change1h: Double?,
        val marketTimeMillis: Long,
    )

    private fun chartResult(json: String): JSONObject? = runCatching {
        JSONObject(json).optJSONObject("chart")
            ?.optJSONArray("result")
            ?.optJSONObject(0)
    }.getOrNull()

    internal fun parseYahooLive(json: String): YahooQuote? {
        val r = chartResult(json) ?: return null
        val meta = r.optJSONObject("meta") ?: return null
        val price = meta.optDouble("regularMarketPrice", Double.NaN)
        if (!price.isFinite() || price <= 0.0) return null

        val q = r.optJSONObject("indicators")?.optJSONArray("quote")?.optJSONObject(0)
        val opens = q?.optJSONArray("open")
        var open = price
        if (opens != null) {
            for (i in 0 until opens.length()) {
                if (opens.isNull(i)) continue
                val v = opens.optDouble(i, Double.NaN)
                if (v.isFinite() && v > 0.0) {
                    open = v
                    break
                }
            }
        }

        val live = Live(
            price,
            open,
            meta.optDouble("regularMarketDayHigh", price),
            meta.optDouble("regularMarketDayLow", price),
        )
        if (!isValidLive(live)) return null

        var change1h: Double? = null
        val ts = r.optJSONArray("timestamp")
        val closes = q?.optJSONArray("close")
        if (ts != null && closes != null && ts.length() > 0) {
            val last = ts.optLong(ts.length() - 1, 0L)
            for (i in ts.length() - 1 downTo 0) {
                val t = ts.optLong(i, 0L)
                if (t in 1..(last - 3600) && !closes.isNull(i)) {
                    val base = closes.optDouble(i, Double.NaN)
                    if (base.isFinite() && base > 0.0) change1h = (price - base) / base * 100.0
                    break
                }
            }
        }

        val prevClose = meta.optDouble("chartPreviousClose", Double.NaN)
            .takeIf { it.isFinite() && it > 0.0 }
        return YahooQuote(
            live,
            prevClose,
            change1h,
            meta.optLong("regularMarketTime", 0L) * 1000L,
        )
    }

    /** Picks the last completed daily bar before [today] in the exchange timezone. */
    internal fun parseYahooDaily(json: String, today: LocalDate? = null): Levels? {
        val r = chartResult(json) ?: return null
        val meta = r.optJSONObject("meta")
        val zone = meta?.optString("exchangeTimezoneName")
            ?.takeIf { it.isNotBlank() }
            ?.let { runCatching { ZoneId.of(it) }.getOrNull() }
            ?: NEW_YORK
        val effectiveToday = today ?: LocalDate.now(zone)

        val ts = r.optJSONArray("timestamp") ?: return null
        val q = r.optJSONObject("indicators")?.optJSONArray("quote")?.optJSONObject(0) ?: return null
        val high = q.optJSONArray("high") ?: return null
        val low = q.optJSONArray("low") ?: return null
        val close = q.optJSONArray("close") ?: return null

        var bestDate: LocalDate? = null
        var best: Levels? = null
        for (i in 0 until ts.length()) {
            if (high.isNull(i) || low.isNull(i) || close.isNull(i)) continue
            val timestamp = ts.optLong(i, 0L)
            if (timestamp <= 0L) continue
            val date = Instant.ofEpochSecond(timestamp).atZone(zone).toLocalDate()
            if (!date.isBefore(effectiveToday)) continue
            val h = high.optDouble(i, Double.NaN)
            val l = low.optDouble(i, Double.NaN)
            val c = close.optDouble(i, Double.NaN)
            if (!h.isFinite() || !l.isFinite() || !c.isFinite()) continue
            if (l <= 0.0 || h <= 0.0 || c <= 0.0 || l >= h) continue
            if (bestDate == null || date.isAfter(bestDate)) {
                bestDate = date
                best = Levels(l, h, c)
            }
        }
        return best
    }

    private fun yahooLive(sym: String): YahooQuote =
        parseYahooLive(http("https://query1.finance.yahoo.com/v8/finance/chart/$sym?interval=1m&range=1d"))
            ?: error("Yahoo returned invalid quote for $sym")

    private fun yahooLevels(sym: String): Levels =
        parseYahooDaily(http("https://query1.finance.yahoo.com/v8/finance/chart/$sym?interval=1d&range=5d"))
            ?: error("Yahoo daily has no completed levels for $sym")

    private fun getLevels(sym: String): Levels? {
        val now = System.currentTimeMillis()
        levelsCache[sym]?.let { if (now - it.first < 30 * 60_000) return it.second }
        val lv = runCatching { yahooLevels(sym) }.getOrNull()
            ?: runCatching { stooqLevels(sym) }.getOrNull()
        if (lv != null) levelsCache[sym] = now to lv
        return lv
    }

    // ---------- Source 3: Mock ----------
    internal fun mockQuote(t: Ticker): Quote {
        val start = mockPrices.getOrPut(t.symbol) {
            t.base * (1 + (Random.nextDouble() - 0.5) * 0.04)
        }
        val np = (start * (1 + (Random.nextDouble() - 0.5) * 0.008)).coerceAtLeast(0.01)
        mockPrices[t.symbol] = np
        val sup = t.base * 0.99
        val res = t.base * 1.01
        val q = Quote(
            t.symbol, t.name, np, t.base,
            maxOf(np, res), minOf(np, sup),
            t.base, sup, res, null, SOURCE_MOCK,
            System.currentTimeMillis(),
        )
        return withHistory(q)
    }

    private fun withHistory(q: Quote): Quote {
        val now = System.currentTimeMillis()
        val list = synchronized(history) {
            val l = history.getOrPut(q.symbol) { mutableListOf() }
            l.add(now to q.price)
            l.removeAll { it.first < now - 3 * 3600_000L }
            l.toList()
        }
        if (q.change1h != null) return q
        val base = list.firstOrNull { it.first >= now - 3600_000L && now - it.first >= 60_000L }
        val ch = base?.let { (q.price - it.second) / it.second * 100.0 }
        return q.copy(change1h = ch)
    }

    internal fun buildQuote(
        t: Ticker,
        stooq: Map<String, Live>?,
        yahooQuote: (String) -> YahooQuote? = { runCatching { yahooLive(it) }.getOrNull() },
        levelsProvider: (String) -> Levels? = ::getLevels,
    ): Quote {
        var live = stooq?.get(t.symbol)
        var src = SOURCE_STOOQ
        var prevClose: Double? = null
        var change1h: Double? = null
        var fetchedAt = System.currentTimeMillis()

        if (live == null) {
            val y = yahooQuote(t.symbol)
            if (y != null) {
                live = y.live
                prevClose = y.prevClose
                change1h = y.change1h
                src = SOURCE_YAHOO
                if (y.marketTimeMillis > 0L) fetchedAt = y.marketTimeMillis
            }
        }
        val current = live ?: return mockQuote(t)

        val lv = levelsProvider(t.symbol)
        val pc = lv?.prevClose?.takeIf { it > 0.0 }
            ?: prevClose?.takeIf { it > 0.0 }
            ?: current.open
        val support = lv?.support ?: (pc * 0.99)
        val resistance = lv?.resistance ?: (pc * 1.01)
        if (lv == null) src += ESTIMATED_LEVELS

        return withHistory(
            Quote(
                t.symbol, t.name, current.price, current.open, current.high, current.low,
                pc, support, resistance, change1h, src, fetchedAt,
            )
        )
    }

    suspend fun fetchAll(): List<Quote> = withContext(Dispatchers.IO) {
        val stooq = runCatching { stooqLive() }.getOrNull()
        TICKERS.map { t -> async { buildQuote(t, stooq) } }.awaitAll()
    }
}
