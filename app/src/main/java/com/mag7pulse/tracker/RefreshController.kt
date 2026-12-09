package com.mag7pulse.tracker

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex

data class FetchResult(
    val quotes: List<Quote>,
    val warnings: List<String> = emptyList(),
)

data class RefreshState(
    val isRefreshing: Boolean = false,
    val lastSuccessMillis: Long = 0L,
    val lastError: String? = null,
    val warnings: List<String> = emptyList(),
)

/**
 * Owns the single refresh gate. Manual and automatic refreshes share it, so a
 * second request is ignored while one is already running.
 */
class RefreshController(
    private val scope: CoroutineScope,
    private val fetch: suspend () -> FetchResult,
    private val onSuccess: (FetchResult, Long) -> Unit,
    private val clock: () -> Long = System::currentTimeMillis,
    private val intervalMs: Long = 30_000L,
) {
    private val gate = Mutex()
    private val _state = MutableStateFlow(RefreshState())
    val state: StateFlow<RefreshState> = _state.asStateFlow()
    private var autoJob: Job? = null

    fun refreshNow() {
        scope.launch { refreshOnce() }
    }

    fun startAutoRefresh() {
        if (autoJob?.isActive == true) return
        autoJob = scope.launch {
            while (isActive) {
                refreshOnce()
                delay(intervalMs)
            }
        }
    }

    fun stop() {
        autoJob?.cancel()
        autoJob = null
    }

    private suspend fun refreshOnce() {
        if (!gate.tryLock()) return
        _state.update { it.copy(isRefreshing = true, lastError = null) }
        try {
            val result = fetch()
            val now = clock()
            onSuccess(result, now)
            _state.update {
                it.copy(
                    isRefreshing = false,
                    lastSuccessMillis = now,
                    lastError = null,
                    warnings = result.warnings,
                )
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            _state.update {
                it.copy(
                    isRefreshing = false,
                    lastError = t.message?.takeIf { m -> m.isNotBlank() } ?: "Refresh failed",
                )
            }
        } finally {
            gate.unlock()
        }
    }
}
