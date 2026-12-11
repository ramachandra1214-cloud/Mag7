package com.mag7pulse.tracker

import com.mag7pulse.tracker.analysis.Candle
import com.mag7pulse.tracker.analysis.CandleSeries
import com.mag7pulse.tracker.analysis.Timeframe
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.time.LocalTime
import java.util.concurrent.ConcurrentHashMap

internal val YAHOO_HOSTS = listOf("query2.finance.yahoo.com", "query1.finance.yahoo.com")

internal fun httpText(url: String, timeoutMs: Int = 8_000): String {
    val c = URL(url).openConnection() as HttpURLConnection
    c.connectTimeout = timeoutMs
    c.readTimeout = timeoutMs
    c.setRequestProperty("User-Agent", "Mozilla/5.0 (Android) MagPulse/1.6.2")
    try {
        if (c.responseCode !in 200..299) error("HTTP ${c.responseCode}")
        return c.inputStream.bufferedReader().use { it.readText() }
    } finally {
        c.disconnect()
    }
}

/** Yahoo occasionally rate-limits one edge host; try both before failing the refresh. */
internal fun yahooText(pathAndQuery: String, timeoutMs: Int = 8_000): String {
    var last: Throwable? = null
    for (host in YAHOO_HOSTS) {
        try {
            return httpText("https://$host$pathAndQuery", timeoutMs)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            last = e
        }
    }
    throw last ?: IllegalStateException("Yahoo request failed")
}

data class YahooChart(
    val live: Live?,
    val prevClose: Double?,
    val change1h: Double?,
    val marketTimeMillis: Long,
    val preMarket: PriceSnapshot? = null,
    val afterHours: PriceSnapshot? = null,
    val overnight: PriceSnapshot? = null,
    val oneMinute: CandleSeries? = null,
)

object YahooChartParser {
    private val NY by lazy { SessionClock.NEW_YORK }

    private fun chartResult(json: String): JSONObject? = runCatching {
        JSONObject(json).optJSONObject("chart")
            ?.optJSONArray("result")
            ?.optJSONObject(0)
    }.getOrNull()

    fun parseChart(json: String, nowMillis: Long): YahooChart? {
        val r = chartResult(json) ?: return null
        val meta = r.optJSONObject("meta") ?: return null
        val price = meta.optDouble("regularMarketPrice", Double.NaN)
        val hasPrePost = meta.optBoolean("hasPrePostMarketData", true)
        val q = r.optJSONObject("indicators")?.optJSONArray("quote")?.optJSONObject(0)
        val ts = r.optJSONArray("timestamp")
        val opens = q?.optJSONArray("open")
        val highs = q?.optJSONArray("high")
        val lows = q?.optJSONArray("low")
        val closes = q?.optJSONArray("close")
        val volumes = q?.optJSONArray("volume")

        var open = meta.optDouble("regularMarketOpen", Double.NaN).takeIf { it.isFinite() && it > 0.0 }
        var lastRegularBarTs = 0L
        if (ts != null && opens != null && closes != null) {
            for (i in 0 until ts.length()) {
                if (opens.isNull(i) || closes.isNull(i)) continue
                val t = ts.optLong(i, 0L) * 1000L
                if (!isRegularTime(t)) continue
                lastRegularBarTs = t
                val o = opens.optDouble(i, Double.NaN)
                if (open == null && o.isFinite() && o > 0.0) open = o
            }
        }
        val live = if (price.isFinite() && price > 0.0) {
            val o = open ?: price
            val h = meta.optDouble("regularMarketDayHigh", price).takeIf { it.isFinite() && it > 0.0 } ?: price
            val l = meta.optDouble("regularMarketDayLow", price).takeIf { it.isFinite() && it > 0.0 } ?: price
            val candidate = Live(price, o, maxOf(h, price, o), minOf(l, price, o))
            candidate.takeIf { Repository.isValidLive(it) }
        } else null

        val prevClose = meta.optDouble("chartPreviousClose", Double.NaN)
            .takeIf { it.isFinite() && it > 0.0 }
        val regularTime = meta.optLong("regularMarketTime", 0L) * 1000L
        val marketTime = regularTime.takeIf { it > 0L } ?: lastRegularBarTs

        var pre: Pair<Long, Double>? = null
        var after: Pair<Long, Double>? = null
        var overnight: Pair<Long, Double>? = null
        if (hasPrePost && ts != null && closes != null) {
            for (i in 0 until ts.length()) {
                if (closes.isNull(i)) continue
                val t = ts.optLong(i, 0L) * 1000L
                val c = closes.optDouble(i, Double.NaN)
                if (t <= 0L || !c.isFinite() || c <= 0.0) continue
                when {
                    isPreMarketTime(t) -> pre = t to c
                    isAfterHoursTime(t) -> after = t to c
                    isOvernightTime(t) && nowMillis - t in -5 * 60_000L..18 * 60 * 60_000L -> overnight = t to c
                }
            }
        }
        val base = live?.price ?: prevClose
        val preSnap = pre?.let { (t, c) ->
            PriceSnapshot(
                TradingSession.PRE_MARKET, c,
                prevClose?.takeIf { it > 0.0 }?.let { (c - it) / it * 100.0 },
                t, Sources.YAHOO_PRE, DataQuality.DELAYED, "Yahoo pre-market 1-minute bar",
            )
        }
        val afterSnap = after?.let { (t, c) ->
            PriceSnapshot(
                TradingSession.AFTER_HOURS, c,
                base?.takeIf { it > 0.0 }?.let { (c - it) / it * 100.0 },
                t, Sources.YAHOO_POST, DataQuality.DELAYED, "Yahoo after-hours 1-minute bar",
            )
        }
        val overnightSnap = overnight?.let { (t, c) ->
            PriceSnapshot(
                TradingSession.OVERNIGHT, c,
                base?.takeIf { it > 0.0 }?.let { (c - it) / it * 100.0 },
                t, Sources.YAHOO_OVERNIGHT, DataQuality.DELAYED, "Yahoo overnight 1-minute bar (20:00-04:00 ET)",
            )
        }

        var change1h: Double? = null
        if (ts != null && closes != null && ts.length() > 0 && live != null) {
            val last = ts.optLong(ts.length() - 1, 0L)
            for (i in ts.length() - 1 downTo 0) {
                val t = ts.optLong(i, 0L)
                if (t in 1..(last - 3600) && !closes.isNull(i)) {
                    val b = closes.optDouble(i, Double.NaN)
                    if (b.isFinite() && b > 0.0) change1h = (live.price - b) / b * 100.0
                    break
                }
            }
        }
        val oneMinute = if (ts != null && opens != null && highs != null && lows != null && closes != null) {
            val candles = buildList {
                for (i in 0 until ts.length()) {
                    if (opens.isNull(i) || highs.isNull(i) || lows.isNull(i) || closes.isNull(i)) continue
                    val t = ts.optLong(i, 0L) * 1000L
                    val o = opens.optDouble(i, Double.NaN)
                    val h = highs.optDouble(i, Double.NaN)
                    val l = lows.optDouble(i, Double.NaN)
                    val c = closes.optDouble(i, Double.NaN)
                    val v = volumes?.takeIf { !it.isNull(i) }?.optDouble(i, 0.0) ?: 0.0
                    val candle = Candle(t, o, h, l, c, if (v.isFinite() && v >= 0.0) v else 0.0)
                    if (t > 0L && candle.validOhlc) add(candle)
                }
            }
            if (candles.isEmpty()) null else CandleSeries(Timeframe.M1, candles)
        } else null
        return YahooChart(live, prevClose, change1h, marketTime, preSnap, afterSnap, overnightSnap, oneMinute)
    }

    fun parseCandles(json: String, timeframe: Timeframe): CandleSeries? {
        val r = chartResult(json) ?: return null
        val ts = r.optJSONArray("timestamp") ?: return null
        val q = r.optJSONObject("indicators")?.optJSONArray("quote")?.optJSONObject(0) ?: return null
        val open = q.optJSONArray("open") ?: return null
        val high = q.optJSONArray("high") ?: return null
        val low = q.optJSONArray("low") ?: return null
        val close = q.optJSONArray("close") ?: return null
        val volume = q.optJSONArray("volume")
        val out = mutableListOf<Candle>()
        for (i in 0 until ts.length()) {
            if (open.isNull(i) || high.isNull(i) || low.isNull(i) || close.isNull(i)) continue
            val t = ts.optLong(i, 0L) * 1000L
            val o = open.optDouble(i, Double.NaN)
            val h = high.optDouble(i, Double.NaN)
            val l = low.optDouble(i, Double.NaN)
            val c = close.optDouble(i, Double.NaN)
            val v = volume?.takeIf { !it.isNull(i) }?.optDouble(i, 0.0) ?: 0.0
            val candle = Candle(t, o, h, l, c, if (v.isFinite() && v >= 0.0) v else 0.0)
            if (t > 0L && candle.validOhlc) out += candle
        }
        return if (out.isEmpty()) null else CandleSeries(timeframe, out)
    }

    private fun isRegularTime(ms: Long): Boolean {
        val t = Instant.ofEpochMilli(ms).atZone(NY).toLocalTime()
        return !t.isBefore(LocalTime.of(9, 30)) && t.isBefore(LocalTime.of(16, 0))
    }

    private fun isPreMarketTime(ms: Long): Boolean {
        val t = Instant.ofEpochMilli(ms).atZone(NY).toLocalTime()
        return !t.isBefore(LocalTime.of(4, 0)) && t.isBefore(LocalTime.of(9, 30))
    }

    private fun isAfterHoursTime(ms: Long): Boolean {
        val t = Instant.ofEpochMilli(ms).atZone(NY).toLocalTime()
        return !t.isBefore(LocalTime.of(16, 0)) && t.isBefore(LocalTime.of(20, 0))
    }

    fun isOvernightTimestamp(ms: Long): Boolean = isOvernightTime(ms)

    private fun isOvernightTime(ms: Long): Boolean {
        val t = Instant.ofEpochMilli(ms).atZone(NY).toLocalTime()
        return !t.isBefore(LocalTime.of(20, 0)) || t.isBefore(LocalTime.of(4, 0))
    }
}

/** Yahoo historical candles, cached separately from the live/extended quote. */
object YahooHistoryClient {
    private data class Key(val symbol: String, val timeframe: Timeframe)
    private data class Entry(val fetchedAt: Long, val series: CandleSeries)
    private val cache = ConcurrentHashMap<Key, Entry>()
    private val permits = Semaphore(4)

    fun clearCache() = cache.clear()

    suspend fun series(symbol: String, timeframe: Timeframe, force: Boolean = false): CandleSeries? =
        withContext(Dispatchers.IO) {
            val key = Key(symbol, timeframe)
            val now = System.currentTimeMillis()
            cache[key]?.let { if (!force && now - it.fetchedAt < timeframe.cacheTtlMillis) return@withContext it.series }
            permits.withPermit {
                val path = "/v8/finance/chart/$symbol" +
                    "?interval=${timeframe.yahooInterval}&range=${timeframe.yahooRange}&includePrePost=false"
                val json = try {
                    yahooText(path)
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    ProcessLogger.log(LogCategory.PROVIDER, "Yahoo ${timeframe.label} request failed: ${e.message}", symbol)
                    return@withPermit null
                }
                val series = YahooChartParser.parseCandles(json, timeframe)
                if (series != null) cache[key] = Entry(now, series)
                series
            }
        }
}
