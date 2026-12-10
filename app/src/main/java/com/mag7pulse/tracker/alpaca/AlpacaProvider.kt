package com.mag7pulse.tracker.alpaca

import com.mag7pulse.tracker.analysis.CandleSeries
import com.mag7pulse.tracker.analysis.Timeframe

data class AlpacaSeriesBundle(
    val series: Map<String, CandleSeries>,
    val feed: AlpacaFeed,
    val retrievalTimestampMillis: Long,
    val providerTimestampMillis: Long?,
)

data class AlpacaSymbolVerification(
    val symbol: String,
    val verified: Boolean,
    val bars: Int,
    val message: String,
)

/**
 * Coordinates the two Alpaca feeds without ever merging them. IEX is used only
 * for live intraday research; SIP is used only for delayed historical research.
 */
class AlpacaProvider(private val client: AlpacaClient) {
    fun fetchIexIntraday(
        symbols: List<String>,
        sessionOpenMillis: Long,
        nowMillis: Long,
    ): AlpacaSeriesBundle = fetchIexBars(symbols, Timeframe.M1, sessionOpenMillis, nowMillis)

    fun fetchIexBars(
        symbols: List<String>,
        timeframe: Timeframe,
        sessionOpenMillis: Long,
        nowMillis: Long,
    ): AlpacaSeriesBundle {
        val page = client.fetchBars(
            symbols = symbols,
            timeframe = when (timeframe) {
                Timeframe.M1 -> AlpacaTimeframe.M1
                Timeframe.M5 -> AlpacaTimeframe.M5
                Timeframe.M15 -> AlpacaTimeframe.M15
                Timeframe.H1 -> AlpacaTimeframe.H1
                Timeframe.DAILY -> AlpacaTimeframe.D1
            },
            startMillis = sessionOpenMillis,
            endMillis = nowMillis,
            feed = AlpacaFeed.IEX,
            adjustment = "raw",
        )
        val series = page.bars.mapValues { (_, candles) -> CandleSeries(timeframe, candles) }
        return AlpacaSeriesBundle(
            series = series,
            feed = AlpacaFeed.IEX,
            retrievalTimestampMillis = nowMillis,
            providerTimestampMillis = page.bars.values.flatten().maxOfOrNull { it.startMillis },
        )
    }

    fun fetchSipHistory(
        symbols: List<String>,
        timeframe: Timeframe,
        startMillis: Long,
        requestedEndMillis: Long,
        nowMillis: Long,
    ): AlpacaSeriesBundle {
        val alpacaTimeframe = when (timeframe) {
            Timeframe.M5 -> AlpacaTimeframe.M5
            Timeframe.M15 -> AlpacaTimeframe.M15
            Timeframe.H1 -> AlpacaTimeframe.H1
            Timeframe.DAILY -> AlpacaTimeframe.D1
            Timeframe.M1 -> AlpacaTimeframe.M1
        }
        val freePlanEnd = nowMillis - FIFTEEN_MINUTES
        val end = minOf(requestedEndMillis, freePlanEnd)
        require(end > startMillis) { "SIP history window is outside the free-plan delay" }
        val page = client.fetchBars(
            symbols = symbols,
            timeframe = alpacaTimeframe,
            startMillis = startMillis,
            endMillis = end,
            feed = AlpacaFeed.SIP,
            adjustment = "all",
        )
        val series = page.bars.mapValues { (_, candles) -> CandleSeries(timeframe, candles) }
        return AlpacaSeriesBundle(
            series = series,
            feed = AlpacaFeed.SIP,
            retrievalTimestampMillis = nowMillis,
            providerTimestampMillis = page.bars.values.flatten().maxOfOrNull { it.startMillis },
        )
    }

    /**
     * Each symbol is checked independently. An AAPL success does not mark the
     * other instruments verified.
     */
    fun verifySymbols(symbols: List<String>, nowMillis: Long): List<AlpacaSymbolVerification> {
        val start = nowMillis - 7 * 24 * 60 * 60_000L
        val page = client.fetchBars(
            symbols = symbols,
            timeframe = AlpacaTimeframe.M1,
            startMillis = start,
            endMillis = nowMillis,
            feed = AlpacaFeed.IEX,
            adjustment = "raw",
        )
        return symbols.map { symbol ->
            val bars = page.bars[symbol].orEmpty()
            AlpacaSymbolVerification(
                symbol = symbol,
                verified = bars.isNotEmpty(),
                bars = bars.size,
                message = if (bars.isEmpty()) "No IEX bars returned for this symbol" else "IEX bars available",
            )
        }
    }

    private companion object {
        const val FIFTEEN_MINUTES = 15 * 60_000L
    }
}
