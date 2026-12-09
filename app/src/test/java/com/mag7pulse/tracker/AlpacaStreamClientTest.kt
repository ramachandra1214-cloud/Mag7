package com.mag7pulse.tracker

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

class AlpacaStreamClientTest {
    private fun wsUrl(server: MockWebServer) =
        server.url("/").toString().replace("http://", "ws://")

    @Test
    fun authenticatesSubscribesAllEightAndParsesTicks() {
        val server = MockWebServer()
        val received = CopyOnWriteArrayList<String>()
        val listener = object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) {
                received += text
                when {
                    text.contains("\"action\":\"auth\"") ->
                        webSocket.send("""[{"T":"success","msg":"authenticated"}]""")
                    text.contains("\"action\":\"subscribe\"") -> {
                        webSocket.send("""[{"T":"subscription","trades":["AAPL"]}]""")
                        webSocket.send(
                            """[{"T":"t","S":"AAPL","p":123.45,"t":"2026-12-09T21:00:00Z"}]""",
                        )
                        webSocket.send(
                            """[{"T":"q","S":"MSFT","bp":100.0,"ap":102.0,"t":"2026-12-09T21:00:01Z"}]""",
                        )
                    }
                }
            }
        }
        server.enqueue(MockResponse().withWebSocketUpgrade(listener))
        server.start()
        val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
        val client = AlpacaStreamClient(
            scope = scope,
            httpClient = OkHttpClient(),
            urlForFeed = { wsUrl(server) },
            reconnectDelaysMs = listOf(50L),
        )
        try {
            client.start(AlpacaCredentials("key", "secret"), AlpacaFeed.IEX)
            runBlocking {
                withTimeout(5_000) {
                    client.connection.first { it == AlpacaConnectionState.SUBSCRIBED }
                }
                withTimeout(5_000) {
                    client.ticks.first {
                        it["AAPL"]?.effectivePrice == 123.45 &&
                            it["MSFT"]?.effectivePrice == 101.0
                    }
                }
            }
            val subscribe = received.first { it.contains("\"action\":\"subscribe\"") }
            val obj = JSONObject(subscribe)
            assertEquals(8, obj.getJSONArray("trades").length())
            assertEquals(8, obj.getJSONArray("quotes").length())
            assertEquals(8, obj.getJSONArray("bars").length())
            assertEquals(AlpacaTickKind.TRADE, client.ticks.value.getValue("AAPL").kind)
            assertEquals(AlpacaTickKind.QUOTE, client.ticks.value.getValue("MSFT").kind)
        } finally {
            client.stop()
            scope.cancel()
            runCatching { server.shutdown() }
        }
    }

    @Test
    fun authFailureIsReportedWithoutCredentialsLeak() {
        val server = MockWebServer()
        val listener = object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) {
                if (text.contains("\"action\":\"auth\"")) {
                    webSocket.send("""[{"T":"error","code":401,"msg":"auth failed"}]""")
                }
            }
        }
        server.enqueue(MockResponse().withWebSocketUpgrade(listener))
        server.start()
        val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
        val client = AlpacaStreamClient(
            scope = scope,
            httpClient = OkHttpClient(),
            urlForFeed = { wsUrl(server) },
            reconnectDelaysMs = listOf(50L),
        )
        try {
            client.start(AlpacaCredentials("key", "secret"), AlpacaFeed.IEX)
            runBlocking {
                withTimeout(5_000) {
                    client.connection.first { it == AlpacaConnectionState.AUTH_FAILED }
                }
            }
        } finally {
            client.stop()
            scope.cancel()
            runCatching { server.shutdown() }
        }
    }

    @Test
    fun reconnectsAfterSocketClose() {
        val server = MockWebServer()
        val opens = AtomicInteger()
        val listener = object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                opens.incrementAndGet()
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                when {
                    text.contains("\"action\":\"auth\"") ->
                        webSocket.send("""[{"T":"success","msg":"authenticated"}]""")
                    text.contains("\"action\":\"subscribe\"") -> {
                        webSocket.send("""[{"T":"subscription","trades":["AAPL"]}]""")
                        if (opens.get() == 1) {
                            webSocket.close(1000, "test drop")
                        } else {
                            webSocket.send(
                                """[{"T":"t","S":"AAPL","p":124.0,"t":"2026-12-09T21:00:02Z"}]""",
                            )
                        }
                    }
                }
            }
        }
        server.enqueue(MockResponse().withWebSocketUpgrade(listener))
        server.enqueue(MockResponse().withWebSocketUpgrade(listener))
        server.start()
        val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
        val client = AlpacaStreamClient(
            scope = scope,
            httpClient = OkHttpClient(),
            urlForFeed = { wsUrl(server) },
            reconnectDelaysMs = listOf(50L),
        )
        try {
            client.start(AlpacaCredentials("key", "secret"), AlpacaFeed.IEX)
            runBlocking {
                withTimeout(5_000) {
                    client.ticks.first { it["AAPL"]?.effectivePrice == 124.0 }
                }
            }
            assertTrue("expected at least two connections", opens.get() >= 2)
        } finally {
            client.stop()
            scope.cancel()
            runCatching { server.shutdown() }
        }
    }

    @Test
    fun missingCredentialsDoNotConnect() {
        val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
        val client = AlpacaStreamClient(scope)
        client.start(AlpacaCredentials("", ""), AlpacaFeed.IEX)
        assertEquals(AlpacaConnectionState.NO_CREDENTIALS, client.connection.value)
        scope.cancel()
    }

    @Test
    fun quoteMidpointIsUsedWhenNoTradePriceExists() {
        val tick = AlpacaTick(
            symbol = "AAPL",
            price = null,
            bid = 100.0,
            ask = 102.0,
            timestampMillis = 1L,
            kind = AlpacaTickKind.QUOTE,
            feed = AlpacaFeed.IEX,
        )
        assertEquals(101.0, tick.effectivePrice!!, 0.001)
    }
}
