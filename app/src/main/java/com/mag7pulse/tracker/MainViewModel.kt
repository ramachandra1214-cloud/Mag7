package com.mag7pulse.tracker

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.Instant

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val credentialStore: CredentialStore = KeystoreCredentialStore(app)
    private val alpaca = AlpacaStreamClient(viewModelScope)

    private val _quotes = MutableStateFlow<List<Quote>>(emptyList())
    val quotes: StateFlow<List<Quote>> = _quotes.asStateFlow()

    private val _notif = MutableStateFlow(SignalNotifier.enabled(app))
    val notif: StateFlow<Boolean> = _notif.asStateFlow()

    private val _connection = MutableStateFlow(AlpacaConnectionState.NO_CREDENTIALS)
    val connection: StateFlow<AlpacaConnectionState> = _connection.asStateFlow()

    private val refreshController = RefreshController(
        scope = viewModelScope,
        fetch = { Repository.fetchAll() },
        onSuccess = { result, now ->
            baseQuotes = result.quotes
            publish(now)
            SignalNotifier.check(getApplication(), _quotes.value)
        },
    )
    val refreshState: StateFlow<RefreshState> = refreshController.state

    private var baseQuotes: List<Quote> = emptyList()
    private var ticks: Map<String, AlpacaTick> = emptyMap()
    private var credentials: AlpacaCredentials? = null
    private var currentFeed: AlpacaFeed? = null

    init {
        viewModelScope.launch {
            alpaca.connection.collect { _connection.value = it }
        }
        viewModelScope.launch {
            alpaca.ticks.collect { latest ->
                ticks = latest
                publish()
            }
        }
        credentials = credentialStore.load()
        if (credentials != null) {
            startAlpaca()
        } else {
            _connection.value = AlpacaConnectionState.NO_CREDENTIALS
        }
        refreshController.startAutoRefresh()
        viewModelScope.launch {
            while (isActive) {
                checkFeed()
                delay(30_000L)
            }
        }
    }

    private fun publish(now: Long = System.currentTimeMillis()) {
        _quotes.value = baseQuotes.map { MarketDataMerger.merge(it, ticks, now) }
    }

    private fun startAlpaca() {
        val c = credentials ?: return
        val feed = feedForSession(SessionClock.sessionAt(Instant.now()))
        currentFeed = feed
        alpaca.start(c, feed)
    }

    private fun checkFeed() {
        if (credentials == null) return
        val feed = feedForSession(SessionClock.sessionAt(Instant.now()))
        if (feed != currentFeed) {
            currentFeed = feed
            alpaca.switchFeed(feed)
        }
    }

    private fun feedForSession(session: TradingSession): AlpacaFeed =
        if (session == TradingSession.OVERNIGHT) AlpacaFeed.OVERNIGHT else AlpacaFeed.IEX

    fun refreshNow() {
        refreshController.refreshNow()
    }

    fun saveAlpacaCredentials(keyId: String, secret: String) {
        val c = AlpacaCredentials(keyId.trim(), secret.trim())
        if (!c.configured) {
            clearAlpacaCredentials()
            return
        }
        credentialStore.save(c)
        credentials = c
        alpaca.stop()
        currentFeed = null
        startAlpaca()
        refreshNow()
    }

    fun clearAlpacaCredentials() {
        credentialStore.clear()
        credentials = null
        currentFeed = null
        alpaca.stop()
        _connection.value = AlpacaConnectionState.NO_CREDENTIALS
        publish()
    }

    fun setNotif(on: Boolean) {
        SignalNotifier.setEnabled(getApplication(), on)
        _notif.value = on
    }

    override fun onCleared() {
        refreshController.stop()
        alpaca.stop()
        super.onCleared()
    }

    companion object {
        const val REFRESH_INTERVAL_MS = 30_000L
    }
}
