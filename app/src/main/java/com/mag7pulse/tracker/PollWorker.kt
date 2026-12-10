package com.mag7pulse.tracker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.mag7pulse.tracker.alpaca.AlpacaClient
import com.mag7pulse.tracker.alpaca.AlpacaCredentialManager
import com.mag7pulse.tracker.alpaca.AlpacaFeed
import com.mag7pulse.tracker.alpaca.AlpacaProvider
import com.mag7pulse.tracker.alpaca.KeystoreCredentialVault
import com.mag7pulse.tracker.analysis.IntradayInput
import com.mag7pulse.tracker.analysis.IntradayIntelligenceEngine
import com.mag7pulse.tracker.analysis.Timeframe
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * WorkManager is the background safety net. Its minimum periodic interval is 15
 * minutes; the 30-second cadence belongs to the foreground app. Alpaca network
 * work runs only when the user explicitly stored credentials on the device.
 */
class PollWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        return try {
            val daily = Repository.fetchAll()
            SignalNotifier.check(applicationContext, daily.quotes)
            runAlpacaBackgroundCheck(daily.quotes)
            Result.success()
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            ProcessLogger.log(LogCategory.ERROR, "Background refresh failed: ${safe(e)}")
            Result.retry()
        }
    }

    private suspend fun runAlpacaBackgroundCheck(quotes: List<Quote>) {
        val credentials = AlpacaCredentialManager(KeystoreCredentialVault(applicationContext))
        if (!credentials.isPersistent) return
        val provider = AlpacaProvider(AlpacaClient(credentialsProvider = { credentials.current() }))
        try {
            val now = System.currentTimeMillis()
            val zone = ZoneId.of("America/New_York")
            val date = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
            val open = ZonedDateTime.of(date, LocalTime.of(9, 30), zone).toInstant().toEpochMilli()
            val close = ZonedDateTime.of(date, ExchangeCalendar.regularClose(date), zone).toInstant().toEpochMilli()
            if (now < open || now > close) return
            val one = withContext(Dispatchers.IO) {
                provider.fetchIexIntraday(TICKERS.map { it.providerSymbol }, open, now)
            }
            val five = withContext(Dispatchers.IO) {
                runCatching { provider.fetchIexBars(TICKERS.map { it.providerSymbol }, Timeframe.M5, open, now) }.getOrNull()
            }
            val fifteen = withContext(Dispatchers.IO) {
                runCatching { provider.fetchIexBars(TICKERS.map { it.providerSymbol }, Timeframe.M15, open, now) }.getOrNull()
            }
            val analyses = TICKERS.associate { ticker ->
                val quote = quotes.firstOrNull { it.symbol == ticker.symbol }
                ticker.symbol to IntradayIntelligenceEngine.analyze(
                    IntradayInput(
                        symbol = ticker.symbol,
                        nowMillis = now,
                        sessionOpenMillis = open,
                        sessionCloseMillis = close,
                        previousDayHigh = quote?.resistance?.takeIf { it > 0.0 },
                        previousDayLow = quote?.support?.takeIf { it > 0.0 },
                        previousDayClose = quote?.prevClose,
                        oneMinute = one.series[ticker.providerSymbol],
                        fiveMinute = five?.series?.get(ticker.providerSymbol),
                        fifteenMinute = fifteen?.series?.get(ticker.providerSymbol),
                        feedLabel = AlpacaFeed.IEX.label,
                        providerTimestampMillis = one.providerTimestampMillis,
                        retrievalTimestampMillis = one.retrievalTimestampMillis,
                    ),
                )
            }
            IntradayNotifier.check(applicationContext, analyses)
        } catch (e: Exception) {
            ProcessLogger.log(LogCategory.PROVIDER, "Background Alpaca check skipped: ${safe(e)}")
        }
    }

    private fun safe(t: Throwable): String =
        (t.message ?: "request failed")
            .replace(Regex("(?i)(secret|token|authorization|key)\\s*[:=]\\s*\\S+"), "$1=[redacted]")
            .take(160)
}
