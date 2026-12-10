package com.mag7pulse.tracker

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.mag7pulse.tracker.analysis.IntradayAnalysis
import com.mag7pulse.tracker.analysis.IntradayClassification
import java.time.Instant

object IntradayNotifier {
    private const val CHANNEL = "intraday"
    private const val PREFS = "mag7"
    private val significant = setOf(
        IntradayClassification.SUPPORT_APPROACHING,
        IntradayClassification.SUPPORT_BREAKDOWN,
        IntradayClassification.SUPPORT_RETEST,
        IntradayClassification.POSSIBLE_FALSE_BREAKDOWN,
        IntradayClassification.UPWARD_MOMENTUM,
        IntradayClassification.DOWNWARD_MOMENTUM,
        IntradayClassification.REVERSAL_DEVELOPING,
        IntradayClassification.VOLATILITY_EXPANSION,
        IntradayClassification.UNUSUAL_VOLUME,
    )

    /**
     * Notify once when a ticker enters a new significant intraday
     * classification. Repeated checks with the same classification are silent.
     */
    fun shouldNotify(previous: String?, current: IntradayClassification): Boolean =
        previous != null && previous != current.name && current in significant

    @Synchronized
    fun check(context: Context, analyses: Map<String, IntradayAnalysis>) {
        if (SessionClock.sessionAt(Instant.now()) != TradingSession.REGULAR) return
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val editor = prefs.edit()
        for ((symbol, analysis) in analyses) {
            val current = analysis.classification
            if (current !in significant || !analysis.isAvailable) continue
            val previous = prefs.getString("intra_$symbol", null)
            if (shouldNotify(previous, current)) {
                notify(context, symbol, analysis)
            }
            editor.putString("intra_$symbol", current.name)
        }
        editor.apply()
    }

    private fun notify(context: Context, symbol: String, a: IntradayAnalysis) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "Intraday alerts", NotificationManager.IMPORTANCE_HIGH),
        )
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pending = PendingIntent.getActivity(
            context, 1, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val text = "$symbol ${a.classificationLabel} · ${a.directionLabel} · 15m " +
            (a.change15m?.let { String.format(java.util.Locale.US, "%+.2f%%", it) } ?: "n/a")
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle("Mag Pulse intraday")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pending)
            .setAutoCancel(true)
            .build()
        manager.notify(("intra_" + symbol).hashCode() and 0x7fffffff, notification)
    }
}
