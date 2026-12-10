package com.mag7pulse.tracker

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val _quotes = MutableStateFlow<List<Quote>>(emptyList())
    val quotes: StateFlow<List<Quote>> = _quotes.asStateFlow()

    private val diagnosticsTracker = DiagnosticsTracker()
    val diagnostics: StateFlow<RefreshDiagnostics> = diagnosticsTracker.state
    val logs: StateFlow<List<LogEntry>> = ProcessLogger.entries

    private val refreshController = RefreshController(
        scope = viewModelScope,
        fetch = {
            Repository.fetchAll(diagnosticsTracker) { q -> publishPartial(q) }
        },
        onSuccess = { result, _ ->
            _quotes.value = result.quotes
            SignalNotifier.check(getApplication(), result.quotes)
        },
        diagnostics = diagnosticsTracker,
    )
    val refreshState: StateFlow<RefreshState> = refreshController.state

    init {
        ProcessLogger.log(LogCategory.REFRESH, "ViewModel started; auto-refresh every 30s")
        refreshController.startAutoRefresh()
    }

    private fun publishPartial(updated: Quote) {
        val existing = _quotes.value.associateBy { it.symbol }.toMutableMap()
        existing[updated.symbol] = updated
        _quotes.value = TICKERS.mapNotNull { existing[it.symbol] }
    }

    fun refreshNow() {
        ProcessLogger.log(LogCategory.REFRESH, "Manual refresh requested")
        refreshController.refreshNow()
    }

    override fun onCleared() {
        refreshController.stop()
        super.onCleared()
    }

    companion object {
        const val REFRESH_INTERVAL_MS = 30_000L
    }
}
