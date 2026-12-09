package com.mag7pulse.tracker

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.util.concurrent.TimeUnit

enum class AlpacaFeed(val path: String) {
    IEX("v2/iex"),
    OVERNIGHT("v1beta1/overnight"),
}

enum class AlpacaConnectionState {
    NO_CREDENTIALS,
    CONNECTING,
    AUTHENTICATING,
    SUBSCRIBED,
    RECONNECTING,
    AUTH_FAILED,
    DISCONNECTED,
    ERROR,
}

enum class AlpacaTickKind { TRADE, QUOTE, BAR }

data class AlpacaTick(
    val symbol: String,
    val price: Double?,
    val bid: Double?,
    val ask: Double?,
    val timestampMillis: Long?,
    val kind: AlpacaTickKind,
    val feed: AlpacaFeed,
) {
    val effectivePrice: Double?
        get() {
            price?.takeIf { it.isFinite() && it > 0.0 }?.let { return it }
            val b = bid?.takeIf { it.isFinite() && it > 0.0 } ?: return null
            val a = ask?.takeIf { it.isFinite() && it > 0.0 } ?: return null
            return if (a >= b) (a + b) / 2.0 else null
        }
}

/**
 * Alpaca Basic free WebSocket client. It authenticates with credentials entered
 * at runtime, subscribes only to the eight app symbols, and reconnects with
 * bounded exponential backoff. No key is stored in this class or in the APK.
 */
class AlpacaStreamClient(
    private val scope: CoroutineScope,
    private val httpClient: OkHttpClient = defaultHttpClient(),
    private val urlForFeed: (AlpacaFeed) -> String = { feed ->
        "wss://stream.data.alpaca.markets/${feed.path}"
    },
    private val reconnectDelaysMs: List<Long> = listOf(1_000, 2_000, 4_000, 8_000, 16_000, 30_000),
) {
    private val symbols = TICKERS.map { it.symbol }
    private val _connection = MutableStateFlow(AlpacaConnectionState.NO_CREDENTIALS)
    val connection: StateFlow<AlpacaConnectionState> = _connection.asStateFlow()

    private val _ticks = MutableStateFlow<Map<String, AlpacaTick>>(emptyMap())
    val ticks: StateFlow<Map<String, AlpacaTick>> = _ticks.asStateFlow()

    private var credentials: AlpacaCredentials? = null
    private var feed: AlpacaFeed = AlpacaFeed.IEX
    private var socket: WebSocket? = null
    private var reconnectJob: Job? = null
    private var generation = 0
    private var active = false
    private var attempt = 0

    fun start(credentials: AlpacaCredentials, feed: AlpacaFeed) {
        if (!credentials.configured) {
            this.credentials = null
            active = false
            _connection.value = AlpacaConnectionState.NO_CREDENTIALS
            return
        }
        this.credentials = credentials
        this.feed = feed
        active = true
        attempt = 0
        _ticks.value = emptyMap()
        reconnectJob?.cancel()
        generation++
        socket?.close(1000, "restart")
        socket = null
        connect()
    }

    fun switchFeed(newFeed: AlpacaFeed) {
        if (feed == newFeed && socket != null && active) return
        feed = newFeed
        if (credentials == null) return
        // A feed-specific failure (for example, no overnight entitlement) must
        // not permanently disable the normal IEX feed at the next session.
        active = true
        attempt = 0
        reconnectJob?.cancel()
        generation++
        socket?.close(1000, "feed switch")
        socket = null
        _ticks.value = emptyMap()
        connect()
    }

    fun stop() {
        active = false
        generation++
        reconnectJob?.cancel()
        reconnectJob = null
        socket?.close(1000, "stopped")
        socket = null
        _connection.value = AlpacaConnectionState.DISCONNECTED
    }

    private fun connect() {
        val creds = credentials ?: run {
            _connection.value = AlpacaConnectionState.NO_CREDENTIALS
            return
        }
        val gen = ++generation
        _connection.value = AlpacaConnectionState.CONNECTING
        val request = Request.Builder().url(urlForFeed(feed)).build()
        socket = httpClient.newWebSocket(request, listener(gen, creds))
    }

    private fun listener(gen: Int, creds: AlpacaCredentials) = object : WebSocketListener() {
        private var ended = false

        private fun end() {
            if (gen != generation || ended) return
            ended = true
            disconnected()
        }

        override fun onOpen(webSocket: WebSocket, response: Response) {
            if (gen != generation) return
            _connection.value = AlpacaConnectionState.AUTHENTICATING
            val auth = JSONObject()
                .put("action", "auth")
                .put("key", creds.keyId)
                .put("secret", creds.secret)
            webSocket.send(auth.toString())
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            if (gen != generation) return
            runCatching {
                val array = JSONArray(text)
                for (i in 0 until array.length()) {
                    val o = array.optJSONObject(i) ?: continue
                    handleMessage(webSocket, o)
                }
            }
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            webSocket.close(1000, null)
            end()
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            end()
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            end()
        }
    }

    private fun handleMessage(webSocket: WebSocket, o: JSONObject) {
        when (o.optString("T")) {
            "success" -> {
                if (o.optString("msg").contains("authenticated", ignoreCase = true)) {
                    subscribe(webSocket)
                }
            }
            "subscription" -> {
                _connection.value = AlpacaConnectionState.SUBSCRIBED
                attempt = 0
            }
            "error" -> {
                val code = o.optInt("code", 0)
                if (code == 401 || code == 403) {
                    active = false
                    _connection.value = AlpacaConnectionState.AUTH_FAILED
                    webSocket.close(1000, "auth failed")
                } else {
                    _connection.value = AlpacaConnectionState.ERROR
                }
            }
            "t" -> parseTrade(o)
            "q" -> parseQuote(o)
            "b", "u", "d" -> parseBar(o)
        }
    }

    private fun subscribe(webSocket: WebSocket) {
        val list = JSONArray().apply { symbols.forEach { put(it) } }
        val request = JSONObject()
            .put("action", "subscribe")
            .put("trades", list)
            .put("quotes", list)
            .put("bars", list)
        webSocket.send(request.toString())
        _connection.value = AlpacaConnectionState.SUBSCRIBED
    }

    private fun parseTrade(o: JSONObject) {
        val symbol = o.optString("S").uppercase()
        val price = o.optDouble("p", Double.NaN).takeIf { it.isFinite() && it > 0.0 }
        if (symbol.isBlank() || price == null) return
        val prev = _ticks.value[symbol]
        publish(
            AlpacaTick(
                symbol = symbol,
                price = price,
                bid = prev?.bid,
                ask = prev?.ask,
                timestampMillis = timestamp(o),
                kind = AlpacaTickKind.TRADE,
                feed = feed,
            ),
        )
    }

    private fun parseQuote(o: JSONObject) {
        val symbol = o.optString("S").uppercase()
        if (symbol.isBlank()) return
        val bid = o.optDouble("bp", Double.NaN).takeIf { it.isFinite() && it > 0.0 }
        val ask = o.optDouble("ap", Double.NaN).takeIf { it.isFinite() && it > 0.0 }
        if (bid == null && ask == null) return
        val prev = _ticks.value[symbol]
        publish(
            AlpacaTick(
                symbol = symbol,
                price = prev?.price,
                bid = bid ?: prev?.bid,
                ask = ask ?: prev?.ask,
                timestampMillis = timestamp(o),
                kind = AlpacaTickKind.QUOTE,
                feed = feed,
            ),
        )
    }

    private fun parseBar(o: JSONObject) {
        val symbol = o.optString("S").uppercase()
        val close = o.optDouble("c", Double.NaN).takeIf { it.isFinite() && it > 0.0 }
        if (symbol.isBlank() || close == null) return
        val prev = _ticks.value[symbol]
        publish(
            AlpacaTick(
                symbol = symbol,
                price = close,
                bid = prev?.bid,
                ask = prev?.ask,
                timestampMillis = timestamp(o),
                kind = AlpacaTickKind.BAR,
                feed = feed,
            ),
        )
    }

    private fun publish(tick: AlpacaTick) {
        _ticks.update { it + (tick.symbol to tick) }
    }

    private fun timestamp(o: JSONObject): Long? {
        val raw = o.optString("t").takeIf { it.isNotBlank() } ?: return null
        return runCatching { Instant.parse(raw).toEpochMilli() }.getOrNull()
    }

    private fun disconnected() {
        if (!active) return
        _connection.value = AlpacaConnectionState.RECONNECTING
        val delayMs = reconnectDelaysMs[attempt.coerceAtMost(reconnectDelaysMs.lastIndex)]
        attempt++
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            delay(delayMs)
            if (active) connect()
        }
    }

    private companion object {
        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .pingInterval(20, TimeUnit.SECONDS)
            .build()
    }
}
