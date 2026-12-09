package com.mag7pulse.tracker

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val _quotes = MutableStateFlow<List<Quote>>(emptyList())
    val quotes: StateFlow<List<Quote>> = _quotes.asStateFlow()

    private val _lastUpdated = MutableStateFlow(0L)
    val lastUpdated: StateFlow<Long> = _lastUpdated.asStateFlow()

    private val _notif = MutableStateFlow(SignalNotifier.enabled(app))
    val notif: StateFlow<Boolean> = _notif.asStateFlow()

    init {
        // Foreground auto-refresh every 30 seconds. The loop lives in
        // viewModelScope and stops when the ViewModel is cleared.
        viewModelScope.launch {
            while (isActive) {
                refreshOnce()
                delay(REFRESH_INTERVAL_MS)
            }
        }
    }

    private suspend fun refreshOnce() {
        try {
            val q = Repository.fetchAll()
            SignalNotifier.check(getApplication(), q)
            _quotes.value = q
            _lastUpdated.value = System.currentTimeMillis()
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            // Keep the last good quotes on screen; the next tick retries.
        }
    }

    fun setNotif(on: Boolean) {
        SignalNotifier.setEnabled(getApplication(), on)
        _notif.value = on
    }

    companion object {
        const val REFRESH_INTERVAL_MS = 30_000L
    }
}
