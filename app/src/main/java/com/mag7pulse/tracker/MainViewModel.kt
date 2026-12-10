package com.mag7pulse.tracker

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.mag7pulse.tracker.alpaca.AlpacaApiException
import com.mag7pulse.tracker.alpaca.AlpacaClient
import com.mag7pulse.tracker.alpaca.AlpacaCredentialManager
import com.mag7pulse.tracker.alpaca.AlpacaFeed
import com.mag7pulse.tracker.alpaca.AlpacaProvider
import com.mag7pulse.tracker.alpaca.AlpacaUiState
import com.mag7pulse.tracker.alpaca.CredentialState
import com.mag7pulse.tracker.alpaca.KeystoreCredentialVault
import com.mag7pulse.tracker.analysis.HistoricalResearchEngine
import com.mag7pulse.tracker.analysis.IntradayInput
import com.mag7pulse.tracker.analysis.IntradayIntelligenceEngine
import com.mag7pulse.tracker.analysis.ResearchInput
import com.mag7pulse.tracker.analysis.ResearchPeriod
import com.mag7pulse.tracker.analysis.Timeframe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val _quotes = MutableStateFlow<List<Quote>>(emptyList())
    val quotes: StateFlow<List<Quote>> = _quotes.asStateFlow()

    private val tickerOrderRepository = TickerOrderRepository(SharedPreferencesTickerOrderStorage(app))
    private val _tickerOrder = MutableStateFlow(tickerOrderRepository.reconcile())
    val tickerOrder: StateFlow<List<String>> = _tickerOrder.asStateFlow()

    private val diagnosticsTracker = DiagnosticsTracker()
    val diagnostics: StateFlow<RefreshDiagnostics> = diagnosticsTracker.state
    val logs: StateFlow<List<LogEntry>> = ProcessLogger.entries

    private val credentialManager = AlpacaCredentialManager(KeystoreCredentialVault(app))
    private val alpacaClient = AlpacaClient(credentialsProvider = { credentialManager.current() })
    private val alpacaProvider = AlpacaProvider(alpacaClient)

    private val _alpacaState = MutableStateFlow(
        AlpacaUiState(
            credentialState = if (credentialManager.isConfigured()) CredentialState.CONFIGURED else CredentialState.NOT_CONFIGURED,
            keyHint = credentialManager.keyHint(),
            persistent = credentialManager.isPersistent,
            feedStatus = if (credentialManager.isConfigured()) "Alpaca configured; test connection" else "Alpaca not configured",
        ),
    )
    val alpacaState: StateFlow<AlpacaUiState> = _alpacaState.asStateFlow()

    private val _research = MutableStateFlow<Map<String, ResearchUiState>>(emptyMap())
    val research: StateFlow<Map<String, ResearchUiState>> = _research.asStateFlow()

    private val refreshController = RefreshController(
        scope = viewModelScope,
        fetch = {
            val result = Repository.fetchAll(diagnosticsTracker) { q -> publishPartial(q) }
            enrichWithAlpaca(result)
        },
        onSuccess = { result, _ ->
            _quotes.value = ordered(result.quotes)
            SignalNotifier.check(getApplication(), result.quotes)
        },
        diagnostics = diagnosticsTracker,
    )
    val refreshState: StateFlow<RefreshState> = refreshController.state

    init {
        _quotes.value = ordered(TICKERS.map { Repository.placeholderQuote(it) })
        ProcessLogger.log(LogCategory.REFRESH, "ViewModel started; auto-refresh every 30s")
        ProcessLogger.log(LogCategory.REFRESH, "Watchlist order: ${_tickerOrder.value.joinToString(", ")}")
        if (credentialManager.isConfigured()) {
            ProcessLogger.log(LogCategory.PROVIDER, "Stored Alpaca credentials loaded; live data still requires validation")
        }
    }

    fun startForegroundUpdates() {
        refreshController.startAutoRefresh()
    }

    fun stopForegroundUpdates() {
        refreshController.stop()
    }

    private fun publishPartial(updated: Quote) {
        val existing = _quotes.value.associateBy { it.symbol }.toMutableMap()
        existing[updated.symbol] = updated
        _quotes.value = ordered(existing.values)
    }

    private fun ordered(quotes: Collection<Quote>): List<Quote> {
        val bySymbol = quotes.associateBy { it.symbol }
        return _tickerOrder.value.mapNotNull { bySymbol[it] }
    }

    fun moveTicker(fromIndex: Int, toIndex: Int) {
        _tickerOrder.value = tickerOrderRepository.move(fromIndex, toIndex)
        _quotes.update { ordered(it) }
        ProcessLogger.log(LogCategory.REFRESH, "Watchlist reordered: ${_tickerOrder.value.joinToString(", ")}")
    }

    fun resetTickerOrder() {
        _tickerOrder.value = tickerOrderRepository.reset()
        _quotes.update { ordered(it) }
        ProcessLogger.log(LogCategory.REFRESH, "Watchlist order reset to default")
    }

    private suspend fun enrichWithAlpaca(result: FetchResult): FetchResult {
        if (!credentialManager.isConfigured()) {
            _alpacaState.update {
                it.copy(
                    credentialState = CredentialState.NOT_CONFIGURED,
                    feedStatus = "Alpaca not configured; intraday and 14D/30D unavailable",
                )
            }
            return result
        }
        return try {
            val now = System.currentTimeMillis()
            val session = sessionBounds(now)
            val bundles = withContext(Dispatchers.IO) {
                val one = alpacaProvider.fetchIexIntraday(TICKERS.map { it.providerSymbol }, session.first, now)
                val five = runCatching {
                    alpacaProvider.fetchIexBars(TICKERS.map { it.providerSymbol }, Timeframe.M5, session.first, now)
                }.getOrNull()
                val fifteen = runCatching {
                    alpacaProvider.fetchIexBars(TICKERS.map { it.providerSymbol }, Timeframe.M15, session.first, now)
                }.getOrNull()
                Triple(one, five, fifteen)
            }
            val bundle = bundles.first
            val analyses = TICKERS.associate { ticker ->
                val series = bundle.series[ticker.providerSymbol]
                val quote = result.quotes.firstOrNull { it.symbol == ticker.symbol }
                val input = IntradayInput(
                    symbol = ticker.symbol,
                    nowMillis = now,
                    sessionOpenMillis = session.first,
                    sessionCloseMillis = session.second,
                    previousDayHigh = quote?.resistance?.takeIf { it > 0.0 },
                    previousDayLow = quote?.support?.takeIf { it > 0.0 },
                    previousDayClose = quote?.prevClose,
                    oneMinute = series,
                    fiveMinute = bundles.second?.series?.get(ticker.providerSymbol),
                    fifteenMinute = bundles.third?.series?.get(ticker.providerSymbol),
                    feedLabel = AlpacaFeed.IEX.label,
                    providerTimestampMillis = bundle.providerTimestampMillis,
                    retrievalTimestampMillis = bundle.retrievalTimestampMillis,
                )
                ticker.symbol to IntradayIntelligenceEngine.analyze(input)
            }
            _alpacaState.update {
                it.copy(
                    credentialState = CredentialState.VALID,
                    feedStatus = "IEX partial-market live · ${analyses.values.count { a -> a.isAvailable }}/11 symbols analyzed",
                    message = null,
                )
            }
            val enriched = result.quotes.map { q -> q.copy(intraday = analyses[q.symbol]) }
            result.copy(quotes = enriched)
        } catch (e: AlpacaApiException) {
            _alpacaState.update {
                it.copy(
                    credentialState = if (e.statusCode == 401) CredentialState.INVALID else CredentialState.ERROR,
                    feedStatus = "Alpaca IEX unavailable: ${safeMessage(e)}",
                )
            }
            ProcessLogger.log(LogCategory.PROVIDER, "Alpaca IEX request failed: ${e.statusCode}")
            result
        } catch (e: Exception) {
            _alpacaState.update {
                it.copy(
                    credentialState = CredentialState.ERROR,
                    feedStatus = "Alpaca IEX unavailable: ${safeMessage(e)}",
                )
            }
            ProcessLogger.log(LogCategory.PROVIDER, "Alpaca IEX request failed: ${safeMessage(e)}")
            result
        }
    }

    fun saveAlpacaCredentials(keyId: String, secret: String, remember: Boolean) {
        try {
            credentialManager.save(keyId, secret, remember)
            _alpacaState.value = AlpacaUiState(
                credentialState = CredentialState.CONFIGURED,
                keyHint = credentialManager.keyHint(),
                persistent = credentialManager.isPersistent,
                feedStatus = "Alpaca configured; verifying credentials",
            )
            ProcessLogger.log(LogCategory.PROVIDER, "Alpaca credentials saved (${if (remember) "encrypted persistence" else "session only"})")
            testAlpacaCredentials()
        } catch (e: Exception) {
            _alpacaState.update { it.copy(credentialState = CredentialState.ERROR, message = safeMessage(e)) }
        }
    }

    fun clearAlpacaCredentials() {
        credentialManager.clear()
        _alpacaState.value = AlpacaUiState(
            credentialState = CredentialState.NOT_CONFIGURED,
            feedStatus = "Alpaca not configured; intraday and 14D/30D unavailable",
        )
        _research.value = emptyMap()
        ProcessLogger.log(LogCategory.PROVIDER, "Alpaca credentials cleared")
    }

    fun testAlpacaCredentials() {
        if (!credentialManager.isConfigured()) {
            _alpacaState.update {
                it.copy(credentialState = CredentialState.NOT_CONFIGURED, message = "Enter Alpaca credentials first")
            }
            return
        }
        viewModelScope.launch {
            _alpacaState.update { it.copy(credentialState = CredentialState.VALIDATING, verifying = true, message = null) }
            try {
                val now = System.currentTimeMillis()
                val verifications = withContext(Dispatchers.IO) {
                    alpacaProvider.verifySymbols(TICKERS.map { it.providerSymbol }, now)
                }
                val verified = verifications.count { it.verified }
                _alpacaState.update {
                    it.copy(
                        credentialState = CredentialState.VALID,
                        verifying = false,
                        verification = verifications.associateBy { v -> v.symbol },
                        lastVerifiedMillis = now,
                        message = "$verified/${verifications.size} symbols returned IEX bars. Each symbol is checked independently.",
                        feedStatus = "IEX verified independently per symbol; SIP historical remains 15-minute delayed",
                    )
                }
                ProcessLogger.log(LogCategory.PROVIDER, "Alpaca verification: $verified/${verifications.size} symbols with IEX bars")
            } catch (e: AlpacaApiException) {
                _alpacaState.update {
                    it.copy(
                        credentialState = if (e.statusCode == 401) CredentialState.INVALID else CredentialState.ERROR,
                        verifying = false,
                        message = "Alpaca verification failed: ${safeMessage(e)}",
                    )
                }
                ProcessLogger.log(LogCategory.PROVIDER, "Alpaca verification failed: HTTP ${e.statusCode}")
            } catch (e: Exception) {
                _alpacaState.update {
                    it.copy(credentialState = CredentialState.ERROR, verifying = false, message = "Alpaca verification failed: ${safeMessage(e)}")
                }
                ProcessLogger.log(LogCategory.PROVIDER, "Alpaca verification failed: ${safeMessage(e)}")
            }
        }
    }

    fun loadResearch(symbol: String, period: ResearchPeriod) {
        val key = researchKey(symbol, period)
        if (_research.value[key]?.research != null) return
        if (!credentialManager.isConfigured()) {
            _research.update {
                it + (key to ResearchUiState(error = "Alpaca credentials not configured. 14D/30D research requires Alpaca SIP history."))
            }
            return
        }
        _research.update { it + (key to ResearchUiState(loading = true)) }
        viewModelScope.launch {
            try {
                val now = System.currentTimeMillis()
                val days = period.sessions * 2L + 10L
                val start = now - days * 24 * 60 * 60_000L
                val five = withContext(Dispatchers.IO) {
                    alpacaProvider.fetchSipHistory(listOf(symbol), Timeframe.M5, start, now, now).series[symbol]
                }
                val fifteen = withContext(Dispatchers.IO) {
                    alpacaProvider.fetchSipHistory(listOf(symbol), Timeframe.M15, start, now, now).series[symbol]
                }
                val quote = _quotes.value.firstOrNull { it.symbol == symbol }
                val research = HistoricalResearchEngine.analyze(
                    ResearchInput(
                        symbol = symbol,
                        period = period,
                        nowMillis = now,
                        fiveMinute = five,
                        fifteenMinute = fifteen,
                        previousDayHigh = quote?.resistance?.takeIf { it > 0.0 },
                        previousDayLow = quote?.support?.takeIf { it > 0.0 },
                        feedLabel = AlpacaFeed.SIP.label,
                        retrievalTimestampMillis = now,
                    ),
                )
                _research.update { it + (key to ResearchUiState(research = research)) }
            } catch (e: AlpacaApiException) {
                _research.update { it + (key to ResearchUiState(error = "SIP history unavailable: ${safeMessage(e)}")) }
                ProcessLogger.log(LogCategory.PROVIDER, "Alpaca SIP request failed: HTTP ${e.statusCode}", symbol)
            } catch (e: Exception) {
                _research.update { it + (key to ResearchUiState(error = "SIP history unavailable: ${safeMessage(e)}")) }
                ProcessLogger.log(LogCategory.PROVIDER, "Alpaca SIP request failed: ${safeMessage(e)}", symbol)
            }
        }
    }

    fun refreshNow() {
        ProcessLogger.log(LogCategory.REFRESH, "Manual refresh requested")
        refreshController.refreshNow()
    }

    private fun sessionBounds(nowMillis: Long): Pair<Long, Long> {
        val zone = ZoneId.of("America/New_York")
        val dateTime = Instant.ofEpochMilli(nowMillis).atZone(zone)
        val date = dateTime.toLocalDate()
        val open = ZonedDateTime.of(date, LocalTime.of(9, 30), zone).toInstant().toEpochMilli()
        val close = ZonedDateTime.of(date, ExchangeCalendar.regularClose(date), zone).toInstant().toEpochMilli()
        return open to close
    }

    private fun safeMessage(t: Throwable): String {
        val raw = t.message?.takeIf { it.isNotBlank() } ?: "request failed"
        return raw.replace(Regex("(?i)(secret|token|authorization|key)\\s*[:=]\\s*\\S+"), "$1=[redacted]").take(160)
    }

    override fun onCleared() {
        refreshController.stop()
        super.onCleared()
    }

    companion object {
        const val REFRESH_INTERVAL_MS = 30_000L
    }
}
