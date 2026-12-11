package com.mag7pulse.tracker

import android.content.Context
import java.util.Locale

/** Validation and normalization shared by the Add Ticker UI and the repository. */
object TickerSymbol {
    private val FORMAT = Regex("^[A-Z][A-Z0-9]{0,9}([.-][A-Z0-9]{1,4})?$")

    fun normalize(raw: String): String =
        raw.trim().uppercase(Locale.US).removePrefix("$").trim()

    fun validationError(raw: String): String? {
        val symbol = normalize(raw)
        return when {
            symbol.isEmpty() -> "Enter a ticker symbol."
            symbol.length > 10 -> "Ticker symbols are at most 10 characters."
            !FORMAT.matches(symbol) -> "Use 1–10 letters or numbers; dots and hyphens are allowed."
            else -> null
        }
    }
}

sealed interface AddTickerResult {
    data class Added(val ticker: Ticker) : AddTickerResult
    data class Rejected(val message: String) : AddTickerResult
}

interface WatchlistStorage {
    fun loadOrder(): List<String>
    fun saveOrder(order: List<String>)
    fun loadCustomSymbols(): List<String>
    fun saveCustomSymbols(symbols: List<String>)
}

class SharedPreferencesWatchlistStorage(context: Context) : WatchlistStorage {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    override fun loadOrder(): List<String> = readList(KEY_ORDER)
    override fun saveOrder(order: List<String>) {
        prefs.edit().putString(KEY_ORDER, order.joinToString(",")).apply()
    }

    override fun loadCustomSymbols(): List<String> = readList(KEY_CUSTOM)
    override fun saveCustomSymbols(symbols: List<String>) {
        prefs.edit().putString(KEY_CUSTOM, symbols.joinToString(",")).apply()
    }

    private fun readList(key: String): List<String> =
        prefs.getString(key, null)?.split(",")?.filter { it.isNotBlank() }.orEmpty()

    private companion object {
        // Keep the existing preference file/key so v1.6.2 order is migrated, not discarded.
        const val PREFS = "mag_pulse_order"
        const val KEY_ORDER = "ticker_order"
        const val KEY_CUSTOM = "custom_symbols"
    }
}

/**
 * Owns the default watchlist, user-added symbols and display order.
 *
 * The default 11 are always present. A stored order is preserved; any missing
 * defaults are appended, followed by user-added symbols in insertion order.
 * Adding a symbol never removes or resets an existing one.
 */
class WatchlistRepository(
    private val storage: WatchlistStorage,
    private val defaults: List<Ticker> = DEFAULT_TICKERS,
) {
    private val defaultSymbols: List<String> = defaults.map { it.symbol }
    private var customSymbols: List<String> = sanitizeCustom(storage.loadCustomSymbols())
    private var currentOrder: List<String> = sanitize(storage.loadOrder())

    init {
        persist()
    }

    fun order(): List<String> = currentOrder

    fun tickers(): List<Ticker> = currentOrder.mapNotNull { tickerFor(it) }

    fun customSymbols(): List<String> = customSymbols.toList()

    fun add(raw: String): AddTickerResult {
        TickerSymbol.validationError(raw)?.let { return AddTickerResult.Rejected(it) }
        val symbol = TickerSymbol.normalize(raw)
        if (symbol in currentOrder) {
            return AddTickerResult.Rejected("$symbol is already in your watchlist.")
        }
        if (symbol in defaultSymbols || symbol in customSymbols) {
            return AddTickerResult.Rejected("$symbol is already in your watchlist.")
        }
        customSymbols = customSymbols + symbol
        currentOrder = sanitize(currentOrder + symbol)
        persist()
        return AddTickerResult.Added(tickerFor(symbol) ?: userTicker(symbol))
    }

    fun move(fromIndex: Int, toIndex: Int): List<String> {
        if (fromIndex !in currentOrder.indices || toIndex !in currentOrder.indices || fromIndex == toIndex) {
            return currentOrder
        }
        val mutable = currentOrder.toMutableList()
        val item = mutable.removeAt(fromIndex)
        mutable.add(toIndex, item)
        currentOrder = sanitize(mutable)
        persist()
        return currentOrder
    }

    /** Reset order to the 11 defaults plus the user's added symbols; never deletes added symbols. */
    fun reset(): List<String> {
        currentOrder = defaultSymbols + customSymbols
        persist()
        return currentOrder
    }

    fun reconcile(): List<String> {
        val reconciled = sanitize(currentOrder)
        if (reconciled != currentOrder) {
            currentOrder = reconciled
            persist()
        }
        return currentOrder
    }

    fun tickerFor(symbol: String): Ticker? =
        defaults.firstOrNull { it.symbol == symbol } ?: customSymbols.firstOrNull { it == symbol }?.let(::userTicker)

    private fun sanitize(raw: List<String>): List<String> {
        val known = (defaultSymbols + customSymbols).toSet()
        val kept = raw.filter { it in known }.distinct()
        val missingDefaults = defaultSymbols.filterNot { it in kept }
        val missingCustom = customSymbols.filterNot { it in kept }
        return kept + missingDefaults + missingCustom
    }

    private fun sanitizeCustom(raw: List<String>): List<String> {
        val defaultSet = defaultSymbols.toSet()
        return raw.mapNotNull { value ->
            TickerSymbol.normalize(value).takeIf { it.isNotEmpty() && TickerSymbol.validationError(it) == null }
        }.filterNot { it in defaultSet }.distinct()
    }

    private fun persist() {
        storage.saveOrder(currentOrder)
        storage.saveCustomSymbols(customSymbols)
    }

    private fun userTicker(symbol: String): Ticker =
        Ticker(symbol, symbol, 0.0, exchange = "US", isUserAdded = true)
}
