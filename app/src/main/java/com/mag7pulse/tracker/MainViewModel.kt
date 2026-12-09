package com.mag7pulse.tracker

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val _quotes = MutableStateFlow<List<Quote>>(emptyList())
    val quotes: StateFlow<List<Quote>> = _quotes.asStateFlow()

    private val _notif = MutableStateFlow(SignalNotifier.enabled(app))
    val notif: StateFlow<Boolean> = _notif.asStateFlow()

    init {
        // Foreground auto-refresh every 30 seconds, lifecycle-aware via viewModelScope.
        // No refresh button is needed; the loop fetches immediately, then every 30 s.
        viewModelScope.launch {
            while (true) {
                runCatching {
                    val q = Repository.fetchAll()
                    SignalNotifier.check(getApplication(), q)
                    _quotes.value = q
                }
                delay(30_000)
            }
        }
    }

    fun setNotif(on: Boolean) {
        SignalNotifier.setEnabled(getApplication(), on)
        _notif.value = on
    }
}
