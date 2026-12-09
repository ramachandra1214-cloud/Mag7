package com.mag7pulse.tracker

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.ZoneId
import kotlin.random.Random

/**
 * Data order (automatic fallback, never blank):
 *  1. Stooq CSV — labelled "DELAYED • Stooq". Stooq quotes are delayed /
 *     end-of-day style data, never presented as real-time.
 *  2. Yahoo Finance chart API — labelled "DELAYED • Yahoo". Yahoo's free
 *     chart endpoint is also delayed, never presented as real-time.
 *  3. Mock random-walk data — labelled "MOCK DATA", only when both real
 *     sources fail. Mock and real data are never mixed for one ticker:
 *     each Quote carries its own [Quote.source].
 * Support/Resistance = previous completed trading day's Low/High
 * (Yahoo daily bars first, then Stooq daily CSV). Today's changing
 * high/low are never used as yesterday's levels.
 */
object Repository {
    private val levelsCache = mutableMapOf<String, Pair<Long, Levels>>()
    private val history = mutableMapOf<String, MutableList<Pair<Long, Double>>>()
    private val mockPrices = mutableMapOf<String, Double>()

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

    private fun isValidLive(l: Live): Boolean =
        l.price > 0.0 && l.open > 0.0 && l.high > 0.0 && l.low > 0.0 &&
            l.high >= l.low && l.high >= l.price && l.low <= l.price

    // ---------- Source 1: Stooq ----------
    /** Pure CSV parser, exposed for unit tests. Columns: Symbol,Date,Time,Open,High,Low,Close,Volume */
    internal fun parseStooqCsv(csv: String): Map<String, Live> {
        val out = mutableMapOf<String, Live>()
        for (line in csv.lines().drop(1)) {
            if (line.isBlank()) continue
            val p = line.split(",")
            if (p.size < 8) continue
            val sym = p[0].substringBefore(".").uppercase()
            val o = p[3].toDoubleOrNull()
            val h = p[4].toDoubleOrNull()
            val l = p[5].toDoubleOrNull()
            val c = p[6].toDoubleOrNull()
            if (o != null && h != null && l != null && c != null) {
                val live = Live(c, o, h, l)
                if (isValidLive(live)) out[sym] = live
            }
        }
        return out
    }

    private fun stooqLive(): Map<String, Live> {
        val syms = TICKERS.joinToString(",") { it.symbol.lowercase() + ".us" }
        val csv = http("https://stooq.com/q/l/?s=$syms&f=sd2t2ohlcv&h&e=csv")
        val out = parseStooqCsv(csv)
        if (out.isEmpty()) error("Stooq returned no valid data")
        return out
    }

    private fun stooqLevels(sym: String): Levels {
        val csv = http("https://stooq.com/q/d/l/?s=${sym.lowercase()}.us&i=d")
        val rows = csv.lines().drop(1).filter { it.isNotBlank() }.map { it.split(",") }
        if (rows.isEmpty() || rows.last().size < 5) error("Stooq daily empty")
        val today = LocalDate.now(ZoneId.of("America/New_York")).toString()
        // If the last row is today (still trading), the previous completed day is the row before it.
        val prev = if (rows.size >= 2 && rows.last()[0] == today) rows[rows.size - 2] else rows.last()
        val support = prev[3].toDoubleOrNull()
        val resistance = prev[2].toDoubleOrNull()
        val prevClose = prev[4].toDoubleOrNull()
        if (support == null || resistance == null || prevClose == null ||
            support <= 0.0 || resistance <= 0.0 || prevClose <= 0.0 || support >= resistance
        ) error("Stooq daily has invalid levels for $sym")
        return Levels(support, resistance, prevClose)
    }

    // ---------- Source 2: Yahoo ----------
    private fun yahooChart(sym: String, interval: String, range: String): JSONObject {
        val body = http("https://query1.finance.yahoo.com/v8/finance/chart/$sym?interval=$interval&range=$range")
        return JSONObject(body).getJSONObject("chart").getJSONArray("result").getJSONObject(0)
    }

    private data class Y(val live: Live, val prevClose: Double, val ch1h: Double?, val marketTimeMillis: Long)

    private fun yahooLive(sym: String): Y {
        val r = yahooChart(sym, "1m", "1d")
        val meta = r.getJSONObject("meta")
        val price = meta.getDouble("regularMarketPrice")
        val ts = r.getJSONArray("timestamp")
        val q = r.getJSONObject("indicators").getJSONArray("quote").getJSONObject(0)
        val closes = q.getJSONArray("close")
        val opens = q.getJSONArray("open")
        var open = price
        for (i in 0 until opens.length()) {
            if (!opens.isNull(i)) { open = opens.getDouble(i); break }
        }
        var ch: Double? = null
        if (ts.length() > 0) {
            val last = ts.getLong(ts.length() - 1)
            for (i in ts.length() - 1 downTo 0) {
                if (ts.getLong(i) <= last - 3600 && !closes.isNull(i)) {
                    val b = closes.getDouble(i)
                    if (b > 0.0) ch = (price - b) / b * 100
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
        if (!isValidLive(live)) error("Yahoo returned invalid quote for $sym")
        return Y(
            live,
            meta.optDouble("chartPreviousClose", open),
            ch,
            meta.optLong("regularMarketTime", 0L) * 1000L,
        )
    }

    private fun yahooLevels(sym: String): Levels {
        val r = yahooChart(sym, "1d", "5d")
        val meta = r.getJSONObject("meta")
        val ts = r.getJSONArray("timestamp")
        val q = r.getJSONObject("indicators").getJSONArray("quote").getJSONObject(0)
        val hi = q.getJSONArray("high"); val lo = q.getJSONArray("low"); val cl = q.getJSONArray("close")
        val idx = mutableListOf<Int>()
        for (i in 0 until ts.length()) {
            if (!hi.isNull(i) && !lo.isNull(i) && !cl.isNull(i)) idx.add(i)
        }
        if (idx.isEmpty()) error("Yahoo daily empty")
        val lastDay = ts.getLong(idx.last()) / 86400
        val nowDay = meta.optLong("regularMarketTime", ts.getLong(idx.last())) / 86400
        // If the last bar is today, the previous completed day is the bar before it.
        val pick = if (idx.size >= 2 && lastDay == nowDay) idx[idx.size - 2] else idx.last()
        val support = lo.getDouble(pick)
        val resistance = hi.getDouble(pick)
        val prevClose = cl.getDouble(pick)
        if (support <= 0.0 || resistance <= 0.0 || prevClose <= 0.0 || support >= resistance) {
            error("Yahoo daily has invalid levels for $sym")
        }
        return Levels(support, resistance, prevClose)
    }

    private fun getLevels(sym: String): Levels? {
        val now = System.currentTimeMillis()
        levelsCache[sym]?.let { if (now - it.first < 30 * 60_000) return it.second }
        val lv = runCatching { yahooLevels(sym) }.getOrNull()
            ?: runCatching { stooqLevels(sym) }.getOrNull()
        if (lv != null) levelsCache[sym] = now to lv
        return lv
    }

    // ---------- Source 3: Mock ----------
    private fun mockQuote(t: Ticker): Quote {
        val start = mockPrices.getOrPut(t.symbol) { t.base * (1 + (Random.nextDouble() - 0.5) * 0.04) }
        val np = (start * (1 + (Random.nextDouble() - 0.5) * 0.008)).coerceAtLeast(0.01)
        mockPrices[t.symbol] = np
        val sup = t.base * 0.99
        val res = t.base * 1.01
        val q = Quote(
            t.symbol, t.name, np, t.base,
            maxOf(np, res), minOf(np, sup),
            t.base, sup, res, null, "MOCK DATA",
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
        val ch = base?.let { (q.price - it.second) / it.second * 100 }
        return q.copy(change1h = ch)
    }

    private fun buildQuote(t: Ticker, stooq: Map<String, Live>?): Quote {
        var live = stooq?.get(t.symbol)
        var src = "DELAYED • Stooq"
        var prevClose: Double? = null
        var ch1h: Double? = null
        var fetchedAt = System.currentTimeMillis()
        if (live == null) {
            val y = runCatching { yahooLive(t.symbol) }.getOrNull()
            if (y != null) {
                live = y.live; prevClose = y.prevClose; ch1h = y.ch1h
                src = "DELAYED • Yahoo"
                if (y.marketTimeMillis > 0L) fetchedAt = y.marketTimeMillis
            }
        }
        if (live == null) return mockQuote(t)
        val lv = getLevels(t.symbol)
        val pc = lv?.prevClose ?: prevClose ?: live.open
        val support = lv?.support ?: (pc * 0.99)
        val resistance = lv?.resistance ?: (pc * 1.01)
        if (lv == null) src += " (est. levels)"
        return withHistory(
            Quote(t.symbol, t.name, live.price, live.open, live.high, live.low, pc, support, resistance, ch1h, src, fetchedAt)
        )
    }

    suspend fun fetchAll(): List<Quote> = withContext(Dispatchers.IO) {
        val stooq = runCatching { stooqLive() }.getOrNull()
        TICKERS.map { t -> async { buildQuote(t, stooq) } }.awaitAll()
    }
}
