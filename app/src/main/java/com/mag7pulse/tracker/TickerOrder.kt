package com.mag7pulse.tracker

import android.content.Context

/**
 * Stable, user-controlled watchlist order. Unknown or duplicate symbols are
 * removed and any newly added default symbols are appended in default order.
 */
object TickerOrderRules {
    val defaultOrder: List<String> = TICKERS.map { it.symbol }

    fun sanitize(raw: List<String>?): List<String> {
        val known = defaultOrder.toSet()
        val kept = raw.orEmpty().filter { it in known }.distinct()
        return kept + defaultOrder.filterNot { it in kept }
    }
}

interface TickerOrderStorage {
    fun load(): List<String>
    fun save(order: List<String>)
}

class SharedPreferencesTickerOrderStorage(context: Context) : TickerOrderStorage {
    private val prefs = context.getSharedPreferences("mag_pulse_order", Context.MODE_PRIVATE)

    override fun load(): List<String> =
        prefs.getString(KEY, null)?.split(",")?.filter { it.isNotBlank() }.orEmpty()

    override fun save(order: List<String>) {
        prefs.edit().putString(KEY, order.joinToString(",")).apply()
    }

    private companion object {
        const val KEY = "ticker_order"
    }
}

class TickerOrderRepository(private val storage: TickerOrderStorage) {
    private var current: List<String> = TickerOrderRules.sanitize(storage.load())

    fun order(): List<String> = current

    fun move(fromIndex: Int, toIndex: Int): List<String> {
        if (fromIndex !in current.indices || toIndex !in current.indices || fromIndex == toIndex) {
            return current
        }
        val mutable = current.toMutableList()
        val item = mutable.removeAt(fromIndex)
        mutable.add(toIndex, item)
        current = TickerOrderRules.sanitize(mutable)
        storage.save(current)
        return current
    }

    fun reset(): List<String> {
        current = TickerOrderRules.defaultOrder
        storage.save(current)
        return current
    }

    fun reconcile(): List<String> {
        val reconciled = TickerOrderRules.sanitize(current)
        if (reconciled != current) {
            current = reconciled
            storage.save(current)
        }
        return current
    }
}
