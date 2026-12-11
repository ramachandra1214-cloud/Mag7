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

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val _quotes = MutableStateFlow<List<Quote>>(emptyList())
    val quotes: StateFlow<List<Quote>> = _quotes.asStateFlow()

    private val watchlistRepository = WatchlistRepository(SharedPreferencesWatchlistStorage(app))
    private val _watchlist = MutableStateFlow(watchlistRepository.tickers())
    val watchlist: StateFlow<List<Ticker>> = _watchlist.asStateFlow()

    private val diagnosticsTracker = DiagnosticsTracker()
    val diagnostics: StateFlow<RefreshDiagnostics> = diagnosticsTracker.state
    val logs: StateFlow<List<LogEntry>> = ProcessLogger.entries

    private val credentialManager = AlpacaCredentialManager(KeystoreCredentialVault(app))
    private val alpacaClient = AlpacaClient(credentialsProvider = { credentialManager.current() })
    private val alpacaProvider = AlpacaProvider(alpacaClient)
    private val intradayCoordinator = IntradayCoordinator(alpacaProvider)
    private val signalChangeStore = SharedPreferencesSignalChangeStore(app)

    private val _signalHistory = MutableStateFlow(signalChangeStore.events())
    val signalHistory: StateFlow<List<SignalChangeEvent>> = _signalHistory.asStateFlow()
    private val _signalChangeNotifications = MutableStateFlow(SignalChangeMonitor.enabled(app))
    val signalChangeNotifications: StateFlow<Boolean> = _signalChangeNotifications.asStateFlow()

    private val _alpacaState = MutableStateFlow(
        AlpacaUiState(
            credentialState = if (credentialManager.isConfigured()) CredentialState.CONFIGURED else CredentialState.NOT_CONFIGURED,
            keyHint = credentialManager.keyHint(),
            persistent = credentialManager.isPersistent,
            feedStatus = if (credentialManager.isConfigured()) "Alpaca configured; test connection" else "Alpaca not configured; Yahoo intraday active",
        ),
    )
    val alpacaState: StateFlow<AlpacaUiState> = _alpacaState.asStateFlow()

    private val _research = MutableStateFlow<Map<String, ResearchUiState>>(emptyMap())
    val research: StateFlow<Map<String, ResearchUiState>> = _research.asStateFlow()

    private val refreshController = RefreshController(
        scope = viewModelScope,
        fetch = {
            val tickers = _watchlist.value
            val previous = _quotes.value.associateBy { it.symbol }
            val result = Repository.fetchAll(tickers, diagnosticsTracker, previous) { q -> publishPartial(q) }
            enrichWithAlpaca(result)
        },
        onSuccess = { result, now ->
            _quotes.value = ordered(result.quotes)
            if (result.failures.isEmpty()) {
                SignalChangeMonitor.check(getApplication(), result.quotes, true, now)
                _signalHistory.value = signalChangeStore.events()
            }
        },
        diagnostics = diagnosticsTracker,
    )
    val refreshState: StateFlow<RefreshState> = refreshController.state

    init {
        val initialTickers = _watchlist.value
        _quotes.value = ordered(initialTickers.map { Repository.placeholderQuote(it) })
        diagnosticsTracker.setTickers(initialTickers.map { it.symbol })
        ProcessLogger.log(LogCategory.REFRESH, "ViewModel started; auto-refresh every 30s")
        ProcessLogger.log(
            LogCategory.REFRESH,
            "Watchlist: ${initialTickers.size} symbols (${initialTickers.joinToString(", ") { it.symbol }})",
        )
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
        return _watchlist.value.mapNotNull { bySymbol[it.symbol] }
    }

    fun addTicker(raw: String): String? {
        return when (val result = watchlistRepository.add(raw)) {
            is AddTickerResult.Rejected -> result.message
            is AddTickerResult.Added -> {
                val tickers = watchlistRepository.tickers()
                _watchlist.value = tickers
                diagnosticsTracker.setTickers(tickers.map { it.symbol })
                val existing = _quotes.value.associateBy { it.symbol }.toMutableMap()
                existing.putIfAbsent(result.ticker.symbol, Repository.placeholderQuote(result.ticker))
                _quotes.value = ordered(existing.values)
                ProcessLogger.log(
                    LogCategory.REFRESH,
                    "Added ticker ${result.ticker.symbol}; watchlist now ${tickers.size} symbols",
                    result.ticker.symbol,
                )
                refreshController.refreshNow()
                null
            }
        }
    }

    fun moveTicker(fromIndex: Int, toIndex: Int) {
        val order = watchlistRepository.move(fromIndex, toIndex)
        _watchlist.value = watchlistRepository.tickers()
        _quotes.update { ordered(it) }
        ProcessLogger.log(LogCategory.REFRESH, "Watchlist reordered: ${order.joinToString(", ")}")
    }

    fun resetTickerOrder() {
        val order = watchlistRepository.reset()
        _watchlist.value = watchlistRepository.tickers()
        _quotes.update { ordered(it) }
        ProcessLogger.log(LogCategory.REFRESH, "Watchlist order reset: ${order.joinToString(", ")}")
    }

    fun setSignalChangeNotifications(enabled: Boolean) {
        SignalChangeMonitor.setEnabled(getApplication(), enabled)
        _signalChangeNotifications.value = enabled
    }

    fun clearSignalHistory() {
        signalChangeStore.clearHistory()
        _signalHistory.value = emptyList()
    }

    private suspend fun enrichWithAlpaca(result: FetchResult): FetchResult {
        if (!credentialManager.isConfigured()) {
            _alpacaState.update {
                it.copy(
                    credentialState = CredentialState.NOT_CONFIGURED,
                    feedStatus = "Alpaca not configured; Yahoo intraday active",
                )
            }
            return result
        }
        val now = System.currentTimeMillis()
        val enrichment = intradayCoordinator.enrich(result.quotes, now, _watchlist.value)
        if (enrichment.alpacaError != null) {
            val invalid = enrichment.alpacaErrorCode == 401
            _alpacaState.update {
                it.copy(
                    credentialState = if (invalid) CredentialState.INVALID else CredentialState.ERROR,
                    feedStatus = "Alpaca IEX unavailable: ${enrichment.alpacaError}; Yahoo intraday remains active",
                )
            }
            ProcessLogger.log(LogCategory.PROVIDER, "Alpaca IEX request failed: ${enrichment.alpacaErrorCode ?: "error"}")
        } else {
            _alpacaState.update {
                it.copy(
                    credentialState = CredentialState.VALID,
                    feedStatus = "IEX ${enrichment.alpacaAnalyzed}/${result.quotes.size}; Yahoo fallback ${enrichment.yahooFallback}",
                    message = null,
                )
            }
            ProcessLogger.log(
                LogCategory.PROVIDER,
                "Intraday route: IEX ${enrichment.alpacaAnalyzed}/${result.quotes.size}, Yahoo fallback ${enrichment.yahooFallback}",
            )
        }
        return result.copy(quotes = enrichment.quotes)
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
            feedStatus = "Alpaca not configured; Yahoo intraday active; 14D/30D research requires Alpaca",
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
                    alpacaProvider.verifySymbols(_watchlist.value.map { it.providerSymbol }, now)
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
