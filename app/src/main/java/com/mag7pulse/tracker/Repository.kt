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
 * Yahoo is the consolidated regular-session signal source. Stooq is a
 * regular-session display/history fallback only. Alpaca IEX is merged into the
 * display separately by MarketDataMerger and is never used for the signal.
 *
 * There is no automatic mock or estimated-level fallback in the production
 * path. Missing data is rendered as NOT AVAILABLE.
 */
object Repository {
    const val SOURCE_YAHOO = Sources.YAHOO
    const val SOURCE_STOOQ = Sources.STOOQ
    const val SOURCE_NONE = Sources.NONE
    const val SOURCE_MOCK = Sources.MOCK
    const val SOURCE_YAHOO_PRE = Sources.YAHOO_PRE
    const val SOURCE_YAHOO_POST = Sources.YAHOO_POST

    private val NEW_YORK: ZoneId = SessionClock.NEW_YORK
    private val levelsCache = ConcurrentHashMap<String, Pair<Long, Levels>>()
    private val history = mutableMapOf<String, MutableList<Pair<Long, Double>>>()
    private val mockPrices = ConcurrentHashMap<String, Double>()

    private const val SIGNAL_MAX_AGE_REGULAR_MS = 20 * 60_000L
    private const val SIGNAL_MAX_AGE_OTHER_MS = 96 * 3600_000L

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

    // ---------- Source: Stooq (regular session only) ----------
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
                DailyBar(date, Levels(low, high, close, date))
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

    // ---------- Source: Yahoo chart (consolidated regular + pre/post) ----------
    internal data class YahooQuote(
        val live: Live,
        val prevClose: Double?,
        val change1h: Double?,
        val marketTimeMillis: Long,
        val preMarket: PriceSnapshot? = null,
        val afterHours: PriceSnapshot? = null,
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
        val ts = r.optJSONArray("timestamp")
        val closes = q?.optJSONArray("close")

        val hasPrePost = meta.optBoolean("hasPrePostMarketData", true)
        val period = meta.optJSONObject("currentTradingPeriod")
        val preStart = period?.optJSONObject("pre")?.optLong("start", 0L) ?: 0L
        val regularStart = period?.optJSONObject("regular")?.optLong("start", 0L) ?: 0L
        val regularEnd = period?.optJSONObject("regular")?.optLong("end", 0L) ?: 0L
        val postStart = period?.optJSONObject("post")?.optLong("start", 0L) ?: 0L
        val postEnd = period?.optJSONObject("post")?.optLong("end", 0L) ?: 0L

        var open = meta.optDouble("regularMarketOpen", Double.NaN)
            .takeIf { it.isFinite() && it > 0.0 }
        if (open == null && opens != null && ts != null && regularStart > 0) {
            for (i in 0 until opens.length()) {
                if (opens.isNull(i)) continue
                val t = ts.optLong(i, 0L)
                val v = opens.optDouble(i, Double.NaN)
                if (t >= regularStart && v.isFinite() && v > 0.0) {
                    open = v
                    break
                }
            }
        }
        if (open == null && opens != null) {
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
            open ?: price,
            meta.optDouble("regularMarketDayHigh", price),
            meta.optDouble("regularMarketDayLow", price),
        )
        if (!isValidLive(live)) return null

        var change1h: Double? = null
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

        var lastPre: Pair<Long, Double>? = null
        var lastPost: Pair<Long, Double>? = null
        if (hasPrePost && ts != null && closes != null && preStart > 0 && regularStart > 0) {
            for (i in 0 until ts.length()) {
                if (closes.isNull(i)) continue
                val t = ts.optLong(i, 0L)
                val c = closes.optDouble(i, Double.NaN)
                if (t <= 0L || !c.isFinite() || c <= 0.0) continue
                if (t >= preStart && t < regularStart) lastPre = t to c
                if (postStart > 0 && postEnd > 0 && t >= regularEnd && t < postEnd) lastPost = t to c
            }
        }
        val pre = lastPre?.let { (t, c) ->
            val pct = prevClose?.takeIf { it > 0.0 }?.let { (c - it) / it * 100.0 }
            PriceSnapshot(
                TradingSession.PRE_MARKET, c, pct, t * 1000L,
                SOURCE_YAHOO_PRE, DataQuality.DELAYED, "Yahoo chart pre-market bar",
            )
        }
        val post = lastPost?.let { (t, c) ->
            val pct = (c - price) / price * 100.0
            PriceSnapshot(
                TradingSession.AFTER_HOURS, c, pct, t * 1000L,
                SOURCE_YAHOO_POST, DataQuality.DELAYED, "Yahoo chart after-hours bar",
            )
        }

        return YahooQuote(
            live,
            prevClose,
            change1h,
            meta.optLong("regularMarketTime", 0L) * 1000L,
            pre,
            post,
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
                best = Levels(l, h, c, date)
            }
        }
        return best
    }

    private fun yahooLive(sym: String): YahooQuote =
        parseYahooLive(
            http(
                "https://query1.finance.yahoo.com/v8/finance/chart/$sym" +
                    "?interval=1m&range=1d&includePrePost=true",
            ),
        ) ?: error("Yahoo returned invalid quote for $sym")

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

    // ---------- Signal freshness ----------
    internal fun isSignalFresh(
        marketTimeMillis: Long,
        now: Long,
        session: TradingSession,
    ): Boolean {
        if (marketTimeMillis <= 0L) return false
        val age = now - marketTimeMillis
        if (age < -5 * 60_000L) return false
        val maxAge = if (session == TradingSession.REGULAR) {
            SIGNAL_MAX_AGE_REGULAR_MS
        } else {
            SIGNAL_MAX_AGE_OTHER_MS
        }
        return age <= maxAge
    }

    internal fun isLevelsFresh(levels: Levels, now: Long): Boolean {
        val date = levels.date ?: return true
        val today = Instant.ofEpochMilli(now).atZone(NEW_YORK).toLocalDate()
        return !date.isBefore(today.minusDays(7))
    }

    // ---------- Quote assembly ----------
    internal fun buildQuote(
        t: Ticker,
        stooq: Map<String, Live>?,
        yahooQuote: (String) -> YahooQuote? = { runCatching { yahooLive(it) }.getOrNull() },
        levelsProvider: (String) -> Levels? = ::getLevels,
        now: Long = System.currentTimeMillis(),
        session: TradingSession = SessionClock.sessionAt(Instant.ofEpochMilli(now)),
    ): Quote {
        val y = yahooQuote(t.symbol)
        val s = stooq?.get(t.symbol)
        val lv = levelsProvider(t.symbol)
        val levelsFresh = lv != null && isLevelsFresh(lv, now)
        val signalFresh = y != null && isSignalFresh(y.marketTimeMillis, now, session)
        val signalAvailable = y != null && lv != null && levelsFresh && signalFresh
        val signalQuality = when {
            y == null || lv == null -> DataQuality.UNAVAILABLE
            !signalFresh || !levelsFresh -> DataQuality.STALE
            else -> DataQuality.DELAYED
        }

        val signalPrice = y?.live?.price ?: 0.0
        val prevClose = lv?.prevClose?.takeIf { it > 0.0 }
            ?: y?.prevClose?.takeIf { it > 0.0 }
            ?: 0.0
        val displayQuality = when {
            y == null -> DataQuality.UNAVAILABLE
            !signalFresh -> DataQuality.STALE
            else -> DataQuality.DELAYED
        }
        val display = when {
            y != null -> {
                val pct = prevClose.takeIf { it > 0.0 }?.let {
                    (y.live.price - it) / it * 100.0
                }
                PriceSnapshot(
                    TradingSession.REGULAR, y.live.price, pct, y.marketTimeMillis,
                    SOURCE_YAHOO, displayQuality, "Consolidated Yahoo regular-session price",
                )
            }
            s != null -> PriceSnapshot(
                TradingSession.REGULAR, s.price, null, now,
                SOURCE_STOOQ, DataQuality.DELAYED, "Stooq regular-session fallback",
            )
            else -> null
        }

        val warnings = buildList {
            if (y == null) add("Yahoo consolidated signal unavailable")
            if (lv == null) add("Previous-day support/resistance unavailable")
            if (y != null && !signalFresh) add("Yahoo signal price stale")
            if (lv != null && !levelsFresh) add("Support/resistance stale")
            if (y == null && s != null) add("Stooq display fallback")
            if (y == null && s == null) add("No market data")
        }

        val q = Quote(
            symbol = t.symbol,
            name = t.name,
            price = signalPrice,
            open = y?.live?.open ?: 0.0,
            dayHigh = y?.live?.high ?: 0.0,
            dayLow = y?.live?.low ?: 0.0,
            prevClose = prevClose,
            support = lv?.support ?: 0.0,
            resistance = lv?.resistance ?: 0.0,
            change1h = y?.change1h,
            source = if (y != null) SOURCE_YAHOO else SOURCE_NONE,
            fetchedAtMillis = y?.marketTimeMillis ?: 0L,
            display = display,
            preMarket = y?.preMarket,
            afterHours = y?.afterHours,
            overnight = null,
            marketState = session.name,
            signalSource = if (y != null) SOURCE_YAHOO else SOURCE_NONE,
            signalQuality = signalQuality,
            warnings = warnings,
        )
        return if (signalAvailable) withHistory(q) else q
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

    suspend fun fetchAll(): FetchResult = withContext(Dispatchers.IO) {
        val stooq = runCatching { stooqLive() }.getOrNull()
        val now = System.currentTimeMillis()
        val session = SessionClock.sessionAt(Instant.ofEpochMilli(now))
        val quotes = TICKERS.map { t ->
            async { buildQuote(t, stooq, now = now, session = session) }
        }.awaitAll()
        val warnings = buildList {
            if (stooq == null) add("Stooq unavailable")
            quotes.forEach { q -> q.warnings.forEach { add("${q.symbol}: $it") } }
        }.distinct()
        FetchResult(quotes, warnings)
    }

    // ---------- Debug/test only ----------
    /** Kept isolated for tests and a future debug-only demo mode; never called by fetchAll. */
    internal fun mockQuote(t: Ticker): Quote {
        val start = mockPrices.getOrPut(t.symbol) {
            t.base * (1 + (Random.nextDouble() - 0.5) * 0.04)
        }
        val np = (start * (1 + (Random.nextDouble() - 0.5) * 0.008)).coerceAtLeast(0.01)
        mockPrices[t.symbol] = np
        val sup = t.base * 0.99
        val res = t.base * 1.01
        return withHistory(
            Quote(
                t.symbol, t.name, np, t.base,
                maxOf(np, res), minOf(np, sup),
                t.base, sup, res, null, SOURCE_MOCK,
                System.currentTimeMillis(),
                display = PriceSnapshot(
                    TradingSession.REGULAR, np, null, System.currentTimeMillis(),
                    SOURCE_MOCK, DataQuality.MOCK, "Debug mock data",
                ),
                signalQuality = DataQuality.MOCK,
            ),
        )
    }
}
