package com.mag7pulse.tracker

import java.util.Locale

enum class Signal { CALL, PUT, WAIT }

data class Ticker(val symbol: String, val name: String, val base: Double)

// The ONLY eight tickers this app may ever show. Do not add others here.
val TICKERS = listOf(
    Ticker("AAPL", "Apple", 230.0),
    Ticker("MSFT", "Microsoft", 430.0),
    Ticker("NVDA", "NVIDIA", 140.0),
    Ticker("AMZN", "Amazon", 205.0),
    Ticker("META", "Meta Platforms", 600.0),
    Ticker("GOOGL", "Alphabet", 175.0),
    Ticker("TSLA", "Tesla", 350.0),
    Ticker("SPY", "S&P 500 ETF", 600.0),
)

data class Levels(val support: Double, val resistance: Double, val prevClose: Double)
data class Live(val price: Double, val open: Double, val high: Double, val low: Double)

data class Quote(
    val symbol: String,
    val name: String,
    val price: Double,
    val open: Double,
    val dayHigh: Double,
    val dayLow: Double,
    val prevClose: Double,
    val support: Double,
    val resistance: Double,
    val change1h: Double?,
    val source: String,
    /** Epoch millis when this quote was fetched. 0 = unknown. */
    val fetchedAtMillis: Long = 0L,
) {
    /** True only when every value a signal depends on is a real, positive price. */
    val isValid: Boolean
        get() = price.isFinite() && support.isFinite() && resistance.isFinite() &&
            prevClose.isFinite() && price > 0.0 && support > 0.0 &&
            resistance > 0.0 && support < resistance && prevClose > 0.0

    /**
     * Exact signal rule (previous completed trading day):
     * support = previous day's Low, resistance = previous day's High.
     * price > resistance = CALL, price < support = PUT, otherwise WAIT.
     * Invalid / zero prices never produce CALL or PUT — they are WAIT.
     */
    val signal: Signal
        get() = when {
            !isValid -> Signal.WAIT
            price > resistance -> Signal.CALL
            price < support -> Signal.PUT
            else -> Signal.WAIT
        }

    val dayChangePct: Double
        get() = if (price.isFinite() && prevClose.isFinite() && prevClose > 0.0) {
            (price - prevClose) / prevClose * 100
        } else 0.0

    val distanceText: String
        get() {
            if (!isValid) return "—"
            fun p(v: Double) = String.format(Locale.US, "%.1f", v)
            return when (signal) {
                Signal.CALL -> "${p((price - resistance) / resistance * 100)}% above Resistance"
                Signal.PUT -> "${p((support - price) / support * 100)}% below Support"
                Signal.WAIT ->
                    if (price - support <= resistance - price)
                        "${p((price - support) / support * 100)}% above Support"
                    else
                        "${p((resistance - price) / resistance * 100)}% below Resistance"
            }
        }
}
