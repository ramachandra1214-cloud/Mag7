package com.mag7pulse.tracker.alpaca

import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.Instant

data class AlpacaHttpResponse(val status: Int, val body: String)

fun interface AlpacaHttpTransport {
    fun execute(url: String, headers: Map<String, String>): AlpacaHttpResponse
}

class UrlConnectionTransport : AlpacaHttpTransport {
    override fun execute(url: String, headers: Map<String, String>): AlpacaHttpResponse {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15_000
            readTimeout = 20_000
            instanceFollowRedirects = false
            setRequestProperty("Accept", "application/json")
            headers.forEach { (name, value) -> setRequestProperty(name, value) }
        }
        return try {
            val status = connection.responseCode
            val body = (if (status in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader()?.use { it.readText() } ?: ""
            AlpacaHttpResponse(status, body)
        } finally {
            connection.disconnect()
        }
    }
}

/**
 * Read-only Alpaca market-data client. Trading, account and order endpoints are
 * deliberately absent. Credentials are supplied per request and never logged.
 */
class AlpacaClient(
    private val baseUrl: String = "https://data.alpaca.markets",
    private val credentialsProvider: () -> AlpacaCredentials?,
    private val transport: AlpacaHttpTransport = UrlConnectionTransport(),
) {
    fun fetchBars(
        symbols: List<String>,
        timeframe: AlpacaTimeframe,
        startMillis: Long,
        endMillis: Long,
        feed: AlpacaFeed,
        adjustment: String = "raw",
    ): AlpacaBarsPage {
        require(symbols.isNotEmpty()) { "At least one symbol is required" }
        require(endMillis > startMillis) { "End must be after start" }
        val credentials = credentialsProvider() ?: throw AlpacaApiException(401, "Alpaca credentials are not configured")
        var pageToken: String? = null
        val merged = mutableMapOf<String, MutableList<com.mag7pulse.tracker.analysis.Candle>>()
        var pages = 0
        do {
            val page = requestPage(symbols, timeframe, startMillis, endMillis, feed, adjustment, credentials, pageToken)
            page.bars.forEach { (symbol, candles) -> merged.getOrPut(symbol) { mutableListOf() }.addAll(candles) }
            pageToken = page.nextPageToken
            pages++
        } while (pageToken != null && pages < MAX_PAGES)
        val normalized = merged.mapValues { (_, candles) -> candles.distinctBy { it.startMillis }.sortedBy { it.startMillis } }
        return AlpacaBarsPage(normalized, null)
    }

    private fun requestPage(
        symbols: List<String>,
        timeframe: AlpacaTimeframe,
        startMillis: Long,
        endMillis: Long,
        feed: AlpacaFeed,
        adjustment: String,
        credentials: AlpacaCredentials,
        pageToken: String?,
    ): AlpacaBarsPage {
        val encodedSymbols = URLEncoder.encode(symbols.joinToString(","), "UTF-8")
        val builder = StringBuilder("$baseUrl/v2/stocks/bars")
            .append("?symbols=").append(encodedSymbols)
            .append("&timeframe=").append(timeframe.apiValue)
            .append("&start=").append(URLEncoder.encode(Instant.ofEpochMilli(startMillis).toString(), "UTF-8"))
            .append("&end=").append(URLEncoder.encode(Instant.ofEpochMilli(endMillis).toString(), "UTF-8"))
            .append("&limit=10000")
            .append("&adjustment=").append(adjustment)
            .append("&feed=").append(feed.apiValue)
        if (pageToken != null) builder.append("&page_token=").append(URLEncoder.encode(pageToken, "UTF-8"))
        val headers = mapOf(
            "APCA-API-KEY-ID" to credentials.keyId,
            "APCA-API-SECRET-KEY" to credentials.secret,
            "User-Agent" to "MagPulse/1.6.1",
        )
        val response = transport.execute(builder.toString(), headers)
        if (response.status !in 200..299) {
            val message = runCatching { org.json.JSONObject(response.body).optString("message") }.getOrDefault("")
            throw AlpacaApiException(response.status, message.ifBlank { "Alpaca HTTP ${response.status}" })
        }
        return AlpacaBarParser.parse(response.body)
    }

    private companion object {
        const val MAX_PAGES = 30
    }
}
