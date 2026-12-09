package com.mag7pulse.tracker

import java.time.LocalDate
import java.util.Locale

enum class Signal { CALL, PUT, WAIT }

enum class TradingSession { PRE_MARKET, REGULAR, AFTER_HOURS, OVERNIGHT, CLOSED }

enum class DataQuality { REALTIME, DELAYED, INDICATIVE, STALE, UNAVAILABLE, CLOSED, MOCK }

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

data class Levels(
    val support: Double,
    val resistance: Double,
    val prevClose: Double,
    /** Date of the completed bar these levels came from. Null means unknown. */
    val date: LocalDate? = null,
)

data class Live(val price: Double, val open: Double, val high: Double, val low: Double)

/**
 * A single session price. [price] is null when the provider did not return a
 * valid value; callers must render NOT AVAILABLE rather than substitute
 * another session's price.
 */
data class PriceSnapshot(
    val session: TradingSession,
    val price: Double?,
    val changePct: Double? = null,
    val timestampMillis: Long? = null,
    val source: String,
    val quality: DataQuality,
    val note: String? = null,
) {
    val available: Boolean
        get() = price != null && price.isFinite() && price > 0.0 &&
            quality != DataQuality.UNAVAILABLE

    val sessionLabel: String
        get() = when (session) {
            TradingSession.PRE_MARKET -> "PRE-MARKET"
            TradingSession.REGULAR -> "REGULAR"
            TradingSession.AFTER_HOURS -> "AFTER-HOURS"
            TradingSession.OVERNIGHT -> "OVERNIGHT"
            TradingSession.CLOSED -> "CLOSED"
        }

    val qualityLabel: String
        get() = when (quality) {
            DataQuality.REALTIME -> "REAL-TIME"
            DataQuality.DELAYED -> "DELAYED"
            DataQuality.INDICATIVE -> "INDICATIVE"
            DataQuality.STALE -> "STALE"
            DataQuality.UNAVAILABLE -> "NOT AVAILABLE"
            DataQuality.CLOSED -> "CLOSED"
            DataQuality.MOCK -> "MOCK DATA"
        }

    companion object {
        fun unavailable(
            session: TradingSession,
            source: String = "NOT AVAILABLE",
            note: String? = null,
        ) = PriceSnapshot(session, null, null, null, source, DataQuality.UNAVAILABLE, note)
    }
}

data class Quote(
    val symbol: String,
    val name: String,
    /** Consolidated Yahoo regular-session price used for the signal. 0 = unavailable. */
    val price: Double,
    val open: Double,
    val dayHigh: Double,
    val dayLow: Double,
    val prevClose: Double,
    val support: Double,
    val resistance: Double,
    val change1h: Double?,
    val source: String,
    /** Epoch millis when the signal price was reported. 0 = unknown. */
    val fetchedAtMillis: Long = 0L,
    /** Streaming/display price, normally Alpaca IEX. Never used for the signal. */
    val display: PriceSnapshot? = null,
    val preMarket: PriceSnapshot? = null,
    val afterHours: PriceSnapshot? = null,
    val overnight: PriceSnapshot? = null,
    val marketState: String = "UNKNOWN",
    val signalSource: String = source,
    val signalQuality: DataQuality = DataQuality.DELAYED,
    val warnings: List<String> = emptyList(),
) {
    /** True only when every value a signal depends on is a real, positive price. */
    val isValid: Boolean
        get() = price.isFinite() && support.isFinite() && resistance.isFinite() &&
            prevClose.isFinite() && price > 0.0 && support > 0.0 &&
            resistance > 0.0 && support < resistance && prevClose > 0.0

    /**
     * The signal is deliberately regular-session only. Stale, unavailable and
     * mock signal inputs never produce CALL or PUT.
     */
    val signalAvailable: Boolean
        get() = isValid && signalQuality != DataQuality.STALE &&
            signalQuality != DataQuality.UNAVAILABLE &&
            signalQuality != DataQuality.MOCK &&
            signalQuality != DataQuality.INDICATIVE

    /**
     * Exact signal rule (previous completed trading day):
     * support = previous day's Low, resistance = previous day's High.
     * price > resistance = CALL, price < support = PUT, otherwise WAIT.
     */
    val signal: Signal
        get() = when {
            !signalAvailable -> Signal.WAIT
            price > resistance -> Signal.CALL
            price < support -> Signal.PUT
            else -> Signal.WAIT
        }

    val signalUnavailableText: String
        get() = "WAIT — SIGNAL DATA UNAVAILABLE"

    val displayPrice: Double?
        get() = display?.takeIf { it.available }?.price ?: price.takeIf { isValid }

    val displaySource: String
        get() = display?.source ?: source

    val displayQuality: DataQuality
        get() = display?.quality ?: signalQuality

    val displayTimestampMillis: Long?
        get() = display?.timestampMillis ?: fetchedAtMillis.takeIf { it > 0L }

    val dayChangePct: Double
        get() = if (price.isFinite() && prevClose.isFinite() && prevClose > 0.0) {
            (price - prevClose) / prevClose * 100
        } else 0.0

    val distanceText: String
        get() {
            if (!signalAvailable) return "—"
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
