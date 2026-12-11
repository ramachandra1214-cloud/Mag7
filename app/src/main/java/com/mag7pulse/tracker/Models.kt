package com.mag7pulse.tracker

import com.mag7pulse.tracker.analysis.ReferenceLevel
import com.mag7pulse.tracker.analysis.SignalAnalysis
import java.time.LocalDate
import java.util.Locale

enum class Signal { CALL, PUT, WAIT }

enum class TradingSession { PRE_MARKET, REGULAR, AFTER_HOURS, OVERNIGHT, CLOSED }

enum class DataQuality { REALTIME, DELAYED, INDICATIVE, PARTIAL, STALE, UNAVAILABLE, CLOSED, MOCK }

enum class AssetCategory { EQUITY, BROAD_MARKET_ETF, COMMODITY_TRUST }

enum class IntradayProvider { NONE, YAHOO, ALPACA_IEX }

data class Ticker(
    val symbol: String,
    val name: String,
    val base: Double,
    val category: AssetCategory = AssetCategory.EQUITY,
    val exchange: String = "US",
    val currency: String = "USD",
    val providerSymbol: String = symbol,
    /** User-added symbols may be unsupported by both providers; never fabricate a quote for them. */
    val isUserAdded: Boolean = false,
) {
    val allowMockFallback: Boolean
        get() = !isUserAdded
}

/** The original default watchlist. User-added symbols are persisted separately. */
val DEFAULT_TICKERS = listOf(
    Ticker("AAPL", "Apple Inc.", 230.0, exchange = "NasdaqGS"),
    Ticker("MSFT", "Microsoft Corporation", 430.0, exchange = "NasdaqGS"),
    Ticker("NVDA", "NVIDIA Corporation", 140.0, exchange = "NasdaqGS"),
    Ticker("AMZN", "Amazon.com, Inc.", 205.0, exchange = "NasdaqGS"),
    Ticker("META", "Meta Platforms, Inc.", 600.0, exchange = "NasdaqGS"),
    Ticker("GOOGL", "Alphabet Inc.", 175.0, exchange = "NasdaqGS"),
    Ticker("TSLA", "Tesla, Inc.", 350.0, exchange = "NasdaqGS"),
    Ticker("SPY", "State Street SPDR S&P 500 ETF Trust", 600.0, AssetCategory.BROAD_MARKET_ETF, "NYSEArca"),
    Ticker("GLD", "SPDR Gold Shares", 352.0, AssetCategory.COMMODITY_TRUST, "NYSEArca"),
    Ticker("SLV", "iShares Silver Trust", 42.0, AssetCategory.COMMODITY_TRUST, "NYSEArca"),
    Ticker("VEEV", "Veeva Systems Inc.", 276.0, exchange = "NYSE"),
)

/** Compatibility alias for the default watchlist. Runtime code uses WatchlistRepository. */
val TICKERS = DEFAULT_TICKERS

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
 * valid value. The UI hides unavailable extended-hours values.
 */
data class PriceSnapshot(
    val session: TradingSession,
    val price: Double?,
    val changePct: Double? = null,
    val timestampMillis: Long? = null,
    val source: String,
    val quality: DataQuality,
    val note: String? = null,
    val freshness: FreshnessState? = null,
) {
    val available: Boolean
        get() = price != null && price.isFinite() && price > 0.0 &&
            quality != DataQuality.UNAVAILABLE

    val hasTimestamp: Boolean
        get() = timestampMillis != null && timestampMillis > 0L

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
            DataQuality.REALTIME -> "LIVE"
            DataQuality.DELAYED -> "DELAYED"
            DataQuality.INDICATIVE -> "INDICATIVE"
            DataQuality.PARTIAL -> "PARTIAL"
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
    /** Regular-session price used by the signal engine. 0 = unavailable. */
    val price: Double,
    val open: Double,
    val dayHigh: Double,
    val dayLow: Double,
    val prevClose: Double,
    val support: Double,
    val resistance: Double,
    val change1h: Double?,
    val source: String,
    /** Epoch millis when the regular price was reported. 0 = unknown. */
    val fetchedAtMillis: Long = 0L,
    /** Regular-session display snapshot. */
    val display: PriceSnapshot? = null,
    val preMarket: PriceSnapshot? = null,
    val afterHours: PriceSnapshot? = null,
    val overnight: PriceSnapshot? = null,
    val marketState: String = "UNKNOWN",
    val signalSource: String = source,
    val signalQuality: DataQuality = DataQuality.DELAYED,
    val warnings: List<String> = emptyList(),
    /** Multi-factor analysis. The main screen shows only its final signal. */
    val analysis: SignalAnalysis? = null,
    /** Last 60 completed daily closes, oldest first, for the detail chart. */
    val sparkline: List<Double> = emptyList(),
    /** Independent intraday research layer. Never changes the daily signal. */
    val intraday: com.mag7pulse.tracker.analysis.IntradayAnalysis? = null,
    /** Calculated historical reference levels, with method and status. */
    val referenceLevels: List<ReferenceLevel> = emptyList(),
    /** Provider-timestamp freshness for the regular quote. */
    val freshness: QuoteFreshness? = null,
    /** Actual intraday source; never inferred from the daily signal. */
    val intradayProvider: IntradayProvider = IntradayProvider.NONE,
    val intradayQuality: DataQuality? = null,
    val intradayReason: String? = null,
    val intradayFallbackFrom: String? = null,
    /** False only for the initial placeholders before the first refresh attempt. */
    val refreshAttempted: Boolean = false,
    /** Latest refresh failure for this ticker, or null when the latest refresh succeeded. */
    val refreshError: String? = null,
    val lastRefreshFailedMillis: Long? = null,
    val lastRefreshSuccessMillis: Long? = null,
) {
    /** True only when every value a signal depends on is a real, positive price. */
    val isValid: Boolean
        get() = price.isFinite() && support.isFinite() && resistance.isFinite() &&
            prevClose.isFinite() && price > 0.0 && support > 0.0 &&
            resistance > 0.0 && support < resistance && prevClose > 0.0

    val signalAvailable: Boolean
        get() {
            if (freshness?.state == FreshnessState.STALE ||
                freshness?.state == FreshnessState.UNAVAILABLE
            ) return false
            return analysis?.let { it.signal != Signal.WAIT || it.dataQualityScore > 0.0 }
                ?: (isValid && signalQuality != DataQuality.STALE &&
                    signalQuality != DataQuality.UNAVAILABLE &&
                    signalQuality != DataQuality.MOCK &&
                    signalQuality != DataQuality.INDICATIVE)
        }

    /** Fallback simple rule used only when no analysis was attached. */
    val simpleSignal: Signal
        get() = when {
            !isValid -> Signal.WAIT
            price > resistance -> Signal.CALL
            price < support -> Signal.PUT
            else -> Signal.WAIT
        }

    val signal: Signal
        get() = when {
            freshness?.state == FreshnessState.STALE ||
                freshness?.state == FreshnessState.UNAVAILABLE -> Signal.WAIT
            displayQuality == DataQuality.MOCK ||
                signalQuality == DataQuality.MOCK ||
                displayQuality == DataQuality.STALE ||
                signalQuality == DataQuality.STALE ||
                displayQuality == DataQuality.UNAVAILABLE ||
                signalQuality == DataQuality.UNAVAILABLE ||
                displayQuality == DataQuality.INDICATIVE ||
                signalQuality == DataQuality.INDICATIVE -> Signal.WAIT
            else -> analysis?.signal ?: if (signalAvailable) simpleSignal else Signal.WAIT
        }

    val signalUnavailableText: String
        get() = "WAIT — SIGNAL DATA UNAVAILABLE"

    val displayPrice: Double?
        get() = display?.takeIf { it.available }?.price ?: price.takeIf { it.isFinite() && it > 0.0 }

    val isInitialLoading: Boolean
        get() = !refreshAttempted && displayPrice == null

    val retainedAfterFailure: Boolean
        get() = refreshError != null && displayPrice != null

    val displaySource: String
        get() = display?.source ?: source

    val displayQuality: DataQuality
        get() = display?.quality ?: signalQuality

    val displayTimestampMillis: Long?
        get() = display?.timestampMillis ?: fetchedAtMillis.takeIf { it > 0L }

    val dayChangePct: Double
        get() {
            val p = displayPrice ?: return 0.0
            return if (prevClose.isFinite() && prevClose > 0.0) (p - prevClose) / prevClose * 100 else 0.0
        }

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

    /** Actual provider-returned extended prices only. No placeholders. */
    val extendedSnapshots: List<PriceSnapshot>
        get() = listOfNotNull(preMarket, afterHours, overnight).filter { it.available && it.hasTimestamp }
}
