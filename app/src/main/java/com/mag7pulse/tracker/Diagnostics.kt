package com.mag7pulse.tracker

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class RefreshStatus { PENDING, FETCHING, SUCCESS, FAILED }

enum class LogCategory { REFRESH, PROVIDER, VALIDATION, ANALYSIS, ERROR }

data class LogEntry(
    val timestampMillis: Long,
    val category: LogCategory,
    val symbol: String?,
    val message: String,
)

data class TickerDiagnostics(
    val symbol: String,
    val status: RefreshStatus = RefreshStatus.PENDING,
    val startedAtMillis: Long? = null,
    val finishedAtMillis: Long? = null,
    val durationMs: Long? = null,
    val lastRegularSuccessMillis: Long? = null,
    val lastExtendedSuccessMillis: Long? = null,
    val regularProviderTimestampMillis: Long? = null,
    val extendedProviderTimestampMillis: Long? = null,
    val providerRegular: String? = null,
    val providerExtended: String? = null,
    val lastErrorCategory: String? = null,
    val lastError: String? = null,
)

data class RefreshDiagnostics(
    val refreshId: Long = 0L,
    val startedAtMillis: Long? = null,
    val finishedAtMillis: Long? = null,
    val durationMs: Long? = null,
    val isRefreshing: Boolean = false,
    val autoRefreshActive: Boolean = false,
    val successfulTickers: Int = 0,
    val failedTickers: Int = 0,
    val totalTickers: Int = TICKERS.size,
    val lastSuccessMillis: Long? = null,
    val lastError: String? = null,
    val tickers: Map<String, TickerDiagnostics> = TICKERS.associate { it.symbol to TickerDiagnostics(it.symbol) },
)

/**
 * Actual process tracking for refresh cycles. It records only timestamps,
 * providers, status and sanitized error categories/messages. No credentials or
 * request headers are stored.
 */
class DiagnosticsTracker(private val clock: () -> Long = System::currentTimeMillis) {
    private val lock = Any()
    private val _state = MutableStateFlow(RefreshDiagnostics())
    val state: StateFlow<RefreshDiagnostics> = _state.asStateFlow()
    private var refreshCounter = 0L

    /** Keep diagnostics aligned with the current default-plus-user watchlist. */
    fun setTickers(symbols: List<String>) {
        synchronized(lock) {
            val existing = _state.value.tickers
            val updated = symbols.distinct().associateWith { symbol ->
                existing[symbol] ?: TickerDiagnostics(symbol)
            }
            _state.value = _state.value.copy(
                totalTickers = updated.size,
                tickers = updated,
            )
        }
    }

    fun beginRefresh(now: Long = clock()) {
        synchronized(lock) {
            refreshCounter++
            val reset = _state.value.tickers.mapValues { (_, t) ->
                t.copy(
                    status = RefreshStatus.PENDING,
                    startedAtMillis = null,
                    finishedAtMillis = null,
                    durationMs = null,
                    lastErrorCategory = null,
                    lastError = null,
                )
            }
            _state.value = _state.value.copy(
                refreshId = refreshCounter,
                startedAtMillis = now,
                finishedAtMillis = null,
                durationMs = null,
                isRefreshing = true,
                successfulTickers = 0,
                failedTickers = 0,
                lastError = null,
                tickers = reset,
            )
        }
    }

    fun markFetching(symbol: String, now: Long = clock()) {
        synchronized(lock) {
            val t = _state.value.tickers[symbol] ?: TickerDiagnostics(symbol)
            _state.value = _state.value.copy(
                tickers = _state.value.tickers + (symbol to t.copy(
                    status = RefreshStatus.FETCHING,
                    startedAtMillis = now,
                    finishedAtMillis = null,
                    durationMs = null,
                )),
            )
        }
    }

    fun markSuccess(
        symbol: String,
        providerRegular: String?,
        providerExtended: String?,
        regularTimestampMillis: Long?,
        extendedTimestampMillis: Long?,
        now: Long = clock(),
    ) {
        synchronized(lock) {
            val t = _state.value.tickers[symbol] ?: TickerDiagnostics(symbol)
            val start = t.startedAtMillis ?: now
            _state.value = _state.value.copy(
                tickers = _state.value.tickers + (symbol to t.copy(
                    status = RefreshStatus.SUCCESS,
                    finishedAtMillis = now,
                    durationMs = (now - start).coerceAtLeast(0L),
                    lastRegularSuccessMillis = if (regularTimestampMillis != null) now else t.lastRegularSuccessMillis,
                    lastExtendedSuccessMillis = if (extendedTimestampMillis != null) now else t.lastExtendedSuccessMillis,
                    regularProviderTimestampMillis = regularTimestampMillis ?: t.regularProviderTimestampMillis,
                    extendedProviderTimestampMillis = extendedTimestampMillis ?: t.extendedProviderTimestampMillis,
                    providerRegular = providerRegular ?: t.providerRegular,
                    providerExtended = providerExtended ?: t.providerExtended,
                    lastErrorCategory = null,
                    lastError = null,
                )),
                successfulTickers = _state.value.tickers.count { it.value.status == RefreshStatus.SUCCESS } +
                    if (t.status != RefreshStatus.SUCCESS) 1 else 0,
            )
        }
    }

    fun markFailed(symbol: String, category: String, message: String, now: Long = clock()) {
        synchronized(lock) {
            val t = _state.value.tickers[symbol] ?: TickerDiagnostics(symbol)
            val start = t.startedAtMillis ?: now
            _state.value = _state.value.copy(
                tickers = _state.value.tickers + (symbol to t.copy(
                    status = RefreshStatus.FAILED,
                    finishedAtMillis = now,
                    durationMs = (now - start).coerceAtLeast(0L),
                    lastErrorCategory = category,
                    lastError = sanitize(message),
                )),
                failedTickers = _state.value.tickers.count { it.value.status == RefreshStatus.FAILED } +
                    if (t.status != RefreshStatus.FAILED) 1 else 0,
            )
        }
    }

    fun finishRefresh(now: Long = clock(), error: String? = null) {
        synchronized(lock) {
            val s = _state.value
            val success = s.tickers.values.count { it.status == RefreshStatus.SUCCESS }
            val failed = s.tickers.values.count { it.status == RefreshStatus.FAILED }
            val fullSuccess = failed == 0 && success == s.tickers.size
            _state.value = s.copy(
                finishedAtMillis = now,
                durationMs = s.startedAtMillis?.let { (now - it).coerceAtLeast(0L) },
                isRefreshing = false,
                successfulTickers = success,
                failedTickers = failed,
                lastSuccessMillis = if (fullSuccess) now else s.lastSuccessMillis,
                lastError = error?.let { sanitize(it) } ?: s.lastError,
            )
        }
    }

    fun markAllFailed(category: String, message: String, now: Long = clock()) {
        synchronized(lock) {
            val updated = _state.value.tickers.mapValues { (_, t) ->
                if (t.status == RefreshStatus.SUCCESS) t else t.copy(
                    status = RefreshStatus.FAILED,
                    finishedAtMillis = now,
                    durationMs = t.startedAtMillis?.let { (now - it).coerceAtLeast(0L) } ?: 0L,
                    lastErrorCategory = category,
                    lastError = sanitize(message),
                )
            }
            _state.value = _state.value.copy(
                tickers = updated,
                failedTickers = updated.values.count { it.status == RefreshStatus.FAILED },
                successfulTickers = updated.values.count { it.status == RefreshStatus.SUCCESS },
            )
        }
    }

    fun setAutoRefreshActive(active: Boolean) {
        synchronized(lock) { _state.value = _state.value.copy(autoRefreshActive = active) }
    }

    private fun sanitize(message: String): String =
        message.replace(Regex("(?i)(key|secret|token|authorization)\\s*[:=]\\s*\\S+"), "$1=[redacted]")
            .take(240)
}

object ProcessLogger {
    private const val MAX_ENTRIES = 200
    private val _entries = MutableStateFlow<List<LogEntry>>(emptyList())
    val entries: StateFlow<List<LogEntry>> = _entries.asStateFlow()

    fun log(category: LogCategory, message: String, symbol: String? = null, now: Long = System.currentTimeMillis()) {
        val safe = message.replace(Regex("(?i)(key|secret|token|authorization)\\s*[:=]\\s*\\S+"), "$1=[redacted]")
        _entries.value = (_entries.value + LogEntry(now, category, symbol, safe.take(300))).takeLast(MAX_ENTRIES)
    }

    fun clear() { _entries.value = emptyList() }
}
