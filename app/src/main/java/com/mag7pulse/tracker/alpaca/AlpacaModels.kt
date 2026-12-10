package com.mag7pulse.tracker.alpaca

import com.mag7pulse.tracker.analysis.Candle
import com.mag7pulse.tracker.analysis.Timeframe
import org.json.JSONObject
import java.time.Instant

enum class AlpacaFeed(val apiValue: String, val label: String) {
    IEX("iex", "Alpaca IEX — partial-market real-time"),
    SIP("sip", "SIP — consolidated, 15-minute delayed"),
}

enum class AlpacaTimeframe(val apiValue: String, val timeframe: Timeframe) {
    M1("1Min", Timeframe.M1),
    M5("5Min", Timeframe.M5),
    M15("15Min", Timeframe.M15),
    H1("1Hour", Timeframe.H1),
    D1("1Day", Timeframe.DAILY),
}

data class AlpacaCredentials(val keyId: String, val secret: String) {
    val keyHint: String
        get() = if (keyId.length <= 6) "••••" else keyId.take(4) + "••••" + keyId.takeLast(2)

    override fun toString(): String = "AlpacaCredentials(keyId=$keyHint, secret=[redacted])"
}

data class AlpacaBarsPage(
    val bars: Map<String, List<Candle>>,
    val nextPageToken: String?,
)

class AlpacaApiException(val statusCode: Int, message: String) : Exception(message)

object AlpacaBarParser {
    fun parse(json: String): AlpacaBarsPage {
        val root = JSONObject(json)
        if (root.has("message") && !root.has("bars")) {
            throw AlpacaApiException(0, root.optString("message", "Alpaca API error"))
        }
        val barsObject = root.optJSONObject("bars") ?: return AlpacaBarsPage(emptyMap(), null)
        val result = mutableMapOf<String, List<Candle>>()
        val symbols = barsObject.keys()
        while (symbols.hasNext()) {
            val symbol = symbols.next()
            val array = barsObject.optJSONArray(symbol) ?: continue
            val candles = buildList {
                for (i in 0 until array.length()) {
                    val bar = array.optJSONObject(i) ?: continue
                    val t = bar.optString("t", "")
                    if (t.isBlank()) continue
                    val start = runCatching { Instant.parse(t).toEpochMilli() }.getOrNull() ?: continue
                    val open = bar.optDouble("o", Double.NaN)
                    val high = bar.optDouble("h", Double.NaN)
                    val low = bar.optDouble("l", Double.NaN)
                    val close = bar.optDouble("c", Double.NaN)
                    val volume = bar.optDouble("v", 0.0)
                    if (listOf(open, high, low, close).any { !it.isFinite() }) continue
                    add(Candle(start, open, high, low, close, volume))
                }
            }.sortedBy { it.startMillis }
            result[symbol] = candles
        }
        return AlpacaBarsPage(result, root.optString("next_page_token", "").takeIf { it.isNotBlank() })
    }
}
