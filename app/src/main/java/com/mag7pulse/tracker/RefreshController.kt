package com.mag7pulse.tracker

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withTimeout

data class FetchResult(
    val quotes: List<Quote>,
    val warnings: List<String> = emptyList(),
    val failures: Map<String, String> = emptyMap(),
)

data class RefreshState(
    val isRefreshing: Boolean = false,
    val lastSuccessMillis: Long = 0L,
    val lastError: String? = null,
    val warnings: List<String> = emptyList(),
    val lastCycleComplete: Boolean = false,
    val lastAttemptMillis: Long = 0L,
    val partial: Boolean = false,
    val timedOut: Boolean = false,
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
    private val timeoutMs: Long = 60_000L,
    private val diagnostics: DiagnosticsTracker? = null,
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
        diagnostics?.setAutoRefreshActive(true)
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
        diagnostics?.setAutoRefreshActive(false)
    }

    private suspend fun refreshOnce() {
        if (!gate.tryLock()) return
        val started = clock()
        diagnostics?.beginRefresh(started)
        _state.update { it.copy(isRefreshing = true, lastError = null, lastAttemptMillis = started, timedOut = false) }
        try {
            val result = withTimeout(timeoutMs) { fetch() }
            val now = clock()
            onSuccess(result, now)
            val complete = result.failures.isEmpty()
            val error = if (complete) null else buildString {
                append("${result.failures.size} ticker(s) failed")
                result.failures.entries.firstOrNull()?.let { (symbol, message) ->
                    append(": $symbol $message")
                }
            }
            _state.update {
                it.copy(
                    isRefreshing = false,
                    lastSuccessMillis = if (complete) now else it.lastSuccessMillis,
                    lastError = error,
                    warnings = result.warnings,
                    lastCycleComplete = complete,
                    partial = !complete,
                    timedOut = false,
                )
            }
            diagnostics?.finishRefresh(now, error)
        } catch (te: TimeoutCancellationException) {
            val now = clock()
            diagnostics?.markAllFailed("TIMEOUT", "Refresh timed out", now)
            diagnostics?.finishRefresh(now, "Refresh timed out")
            _state.update {
                it.copy(
                    isRefreshing = false,
                    lastError = "Refresh timed out",
                    lastCycleComplete = false,
                    partial = true,
                    timedOut = true,
                )
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            val now = clock()
            val message = t.message?.takeIf { m -> m.isNotBlank() } ?: "Refresh failed"
            diagnostics?.markAllFailed("REFRESH", message, now)
            diagnostics?.finishRefresh(now, message)
            _state.update {
                it.copy(
                    isRefreshing = false,
                    lastError = message,
                    lastCycleComplete = false,
                    partial = true,
                )
            }
        } finally {
            gate.unlock()
        }
    }
}
