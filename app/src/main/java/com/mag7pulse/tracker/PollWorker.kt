package com.mag7pulse.tracker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.mag7pulse.tracker.alpaca.AlpacaClient
import com.mag7pulse.tracker.alpaca.AlpacaCredentialManager
import com.mag7pulse.tracker.alpaca.AlpacaProvider
import com.mag7pulse.tracker.alpaca.KeystoreCredentialVault
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * WorkManager is the background safety net. Its minimum periodic interval is 15
 * minutes; the 30-second cadence belongs to the foreground app. Alpaca network
 * work runs only when the user explicitly stored credentials on the device.
 */
class PollWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        return try {
            val watchlist = WatchlistRepository(SharedPreferencesWatchlistStorage(applicationContext)).tickers()
            val daily = Repository.fetchAll(watchlist)
            val quotes = daily.quotes
            SignalChangeMonitor.check(applicationContext, quotes, daily.failures.isEmpty())
            withContext(Dispatchers.IO) {
                val credentials = AlpacaCredentialManager(KeystoreCredentialVault(applicationContext))
                val provider = if (credentials.isPersistent) {
                    AlpacaProvider(AlpacaClient(credentialsProvider = { credentials.current() }))
                } else {
                    null
                }
                val enriched = IntradayCoordinator(provider).enrich(quotes, System.currentTimeMillis(), watchlist)
                val analyses = enriched.quotes.mapNotNull { q ->
                    q.intraday?.let { q.symbol to it }
                }.toMap()
                IntradayNotifier.check(applicationContext, analyses)
            }
            Result.success()
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            ProcessLogger.log(LogCategory.ERROR, "Background refresh failed: ${safe(e)}")
            Result.retry()
        }
    }

    private fun safe(t: Throwable): String =
        (t.message ?: "request failed")
            .replace(Regex("(?i)(secret|token|authorization|key)\\s*[:=]\\s*\\S+"), "$1=[redacted]")
            .take(160)
}
