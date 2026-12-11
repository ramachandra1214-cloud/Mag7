package com.mag7pulse.tracker

import com.mag7pulse.tracker.alpaca.AlpacaApiException
import com.mag7pulse.tracker.alpaca.AlpacaFeed
import com.mag7pulse.tracker.alpaca.AlpacaProvider
import com.mag7pulse.tracker.analysis.CandleSeries
import com.mag7pulse.tracker.analysis.IntradayAnalysis
import com.mag7pulse.tracker.analysis.IntradayInput
import com.mag7pulse.tracker.analysis.IntradayIntelligenceEngine
import com.mag7pulse.tracker.analysis.Timeframe
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Builds the default Yahoo intraday view from data already fetched for the
 * daily analysis. The 1-minute series comes from the existing chart payload;
 * 5-minute and 15-minute series are the existing history requests.
 */
object YahooIntradaySource {
    const val FEED_LABEL = "Yahoo 1m/5m/15m — delayed"

    fun analyze(
        quote: Quote,
        chart: YahooChart?,
        fiveMinute: CandleSeries?,
        fifteenMinute: CandleSeries?,
        nowMillis: Long,
    ): IntradayAnalysis {
        val bounds = MarketSession.bounds(nowMillis)
        val one = chart?.oneMinute
        val providerTimestamp = listOfNotNull(
            one?.candles?.lastOrNull()?.startMillis,
            fiveMinute?.candles?.lastOrNull()?.startMillis,
            fifteenMinute?.candles?.lastOrNull()?.startMillis,
        ).maxOrNull()
        return IntradayIntelligenceEngine.analyze(
            IntradayInput(
                symbol = quote.symbol,
                nowMillis = nowMillis,
                sessionOpenMillis = bounds.openMillis,
                sessionCloseMillis = bounds.closeMillis,
                previousDayHigh = quote.resistance.takeIf { it > 0.0 },
                previousDayLow = quote.support.takeIf { it > 0.0 },
                previousDayClose = quote.prevClose.takeIf { it > 0.0 },
                oneMinute = one,
                fiveMinute = fiveMinute,
                fifteenMinute = fifteenMinute,
                feedLabel = FEED_LABEL,
                providerTimestampMillis = providerTimestamp,
                retrievalTimestampMillis = nowMillis,
            ),
        )
    }

    fun apply(quote: Quote, analysis: IntradayAnalysis, hasYahooCandles: Boolean): Quote = quote.copy(
        intraday = analysis,
        intradayProvider = if (hasYahooCandles) IntradayProvider.YAHOO else IntradayProvider.NONE,
        intradayQuality = if (hasYahooCandles) DataQuality.DELAYED else DataQuality.UNAVAILABLE,
        intradayReason = analysis.reasons.firstOrNull()
            ?: if (!hasYahooCandles) "Yahoo returned no intraday candles" else null,
        intradayFallbackFrom = null,
    )
}

data class IntradayEnrichment(
    val quotes: List<Quote>,
    val alpacaError: String? = null,
    val alpacaErrorCode: Int? = null,
    val alpacaAnalyzed: Int = 0,
    val yahooFallback: Int = 0,
)

/**
 * Selects one provider per ticker. Alpaca IEX is preferred only when its
 * completed-bar analysis is available; otherwise the already-built Yahoo
 * analysis is retained. Bars from the two providers are never combined.
 */
class IntradayCoordinator(private val alpacaProvider: AlpacaProvider?) {
    suspend fun enrich(
        quotes: List<Quote>,
        nowMillis: Long,
        tickers: List<Ticker> = TICKERS,
    ): IntradayEnrichment = withContext(Dispatchers.IO) {
        val provider = alpacaProvider
            ?: return@withContext IntradayEnrichment(
                quotes = quotes,
                yahooFallback = quotes.count { it.intradayProvider == IntradayProvider.YAHOO },
            )
        val bounds = MarketSession.bounds(nowMillis)
        if (!bounds.isValid) {
            return@withContext IntradayEnrichment(quotes, alpacaError = "Invalid regular-session bounds")
        }
        try {
            val one = provider.fetchIexIntraday(tickers.map { it.providerSymbol }, bounds.openMillis, nowMillis)
            val five = runCatching {
                provider.fetchIexBars(tickers.map { it.providerSymbol }, Timeframe.M5, bounds.openMillis, nowMillis)
            }.getOrNull()
            val fifteen = runCatching {
                provider.fetchIexBars(tickers.map { it.providerSymbol }, Timeframe.M15, bounds.openMillis, nowMillis)
            }.getOrNull()
            var analyzed = 0
            var fallback = 0
            val updated = quotes.map { quote ->
                val ticker = tickers.firstOrNull { it.symbol == quote.symbol }
                val providerSymbol = ticker?.providerSymbol ?: quote.symbol
                val alpaAnalysis = IntradayIntelligenceEngine.analyze(
                    IntradayInput(
                        symbol = quote.symbol,
                        nowMillis = nowMillis,
                        sessionOpenMillis = bounds.openMillis,
                        sessionCloseMillis = bounds.closeMillis,
                        previousDayHigh = quote.resistance.takeIf { it > 0.0 },
                        previousDayLow = quote.support.takeIf { it > 0.0 },
                        previousDayClose = quote.prevClose.takeIf { it > 0.0 },
                        oneMinute = one.series[providerSymbol],
                        fiveMinute = five?.series?.get(providerSymbol),
                        fifteenMinute = fifteen?.series?.get(providerSymbol),
                        feedLabel = AlpacaFeed.IEX.label,
                        providerTimestampMillis = one.providerTimestampMillis,
                        retrievalTimestampMillis = one.retrievalTimestampMillis,
                    ),
                )
                if (alpaAnalysis.isAvailable) {
                    analyzed++
                    quote.copy(
                        intraday = alpaAnalysis,
                        intradayProvider = IntradayProvider.ALPACA_IEX,
                        intradayQuality = DataQuality.REALTIME,
                        intradayReason = null,
                        intradayFallbackFrom = null,
                    )
                } else {
                    val yahoo = quote.intraday
                    if (yahoo?.isAvailable == true) {
                        fallback++
                        quote.copy(
                            intraday = yahoo,
                            intradayProvider = IntradayProvider.YAHOO,
                            intradayQuality = DataQuality.DELAYED,
                            intradayReason = null,
                            intradayFallbackFrom = "Alpaca IEX unavailable for this symbol",
                        )
                    } else {
                        quote.copy(
                            intraday = alpaAnalysis,
                            intradayProvider = IntradayProvider.ALPACA_IEX,
                            intradayQuality = DataQuality.REALTIME,
                            intradayReason = alpaAnalysis.reasons.firstOrNull()
                                ?: "Alpaca IEX has insufficient completed bars",
                            intradayFallbackFrom = null,
                        )
                    }
                }
            }
            IntradayEnrichment(
                quotes = updated,
                alpacaAnalyzed = analyzed,
                yahooFallback = fallback,
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: AlpacaApiException) {
            IntradayEnrichment(
                quotes = withAlpacaFailure(quotes, e.message ?: "Alpaca IEX request failed"),
                alpacaError = sanitize(e.message ?: "Alpaca IEX request failed"),
                alpacaErrorCode = e.statusCode,
                yahooFallback = quotes.count { it.intradayProvider == IntradayProvider.YAHOO },
            )
        } catch (e: Exception) {
            val message = sanitize(e.message ?: "Alpaca IEX request failed")
            IntradayEnrichment(
                quotes = withAlpacaFailure(quotes, message),
                alpacaError = message,
                yahooFallback = quotes.count { it.intradayProvider == IntradayProvider.YAHOO },
            )
        }
    }

    private fun withAlpacaFailure(quotes: List<Quote>, message: String): List<Quote> =
        quotes.map { q ->
            if (q.intradayProvider == IntradayProvider.YAHOO && q.intraday != null) q
            else q.copy(intradayReason = "Alpaca IEX unavailable: $message")
        }

    private fun sanitize(message: String): String =
        message.replace(Regex("(?i)(secret|token|authorization|key)\\s*[:=]\\s*\\S+"), "$1=[redacted]")
            .take(160)
}
