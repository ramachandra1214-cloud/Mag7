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
import java.time.Instant
import java.util.Locale

object SignalNotifier {
    private const val CHANNEL = "signals"
    private const val PREFS = "mag7"

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    fun enabled(c: Context) = prefs(c).getBoolean("notif", true)
    fun setEnabled(c: Context, v: Boolean) = prefs(c).edit().putBoolean("notif", v).apply()

    /**
     * Notify only on a NEW breakout: a transition into CALL or PUT from a
     * different, previously recorded signal. No notification on first sight,
     * none while the signal stays the same, and none for WAIT.
     */
    fun shouldNotify(previous: Signal?, current: Signal): Boolean =
        previous != null && previous != current && current != Signal.WAIT

    /** Fires a notification when a ticker newly breaks Support or Resistance. */
    @Synchronized
    fun check(c: Context, quotes: List<Quote>) {
        // Breakout alerts are regular-session only. Extended-hours moves never
        // change the stored regular-session signal state.
        if (SessionClock.sessionAt(Instant.now()) != TradingSession.REGULAR) return
        val p = prefs(c)
        val e = p.edit()
        for (q in quotes) {
            val prevName = p.getString("sig_${q.symbol}", null)
            val prev = prevName?.let { runCatching { Signal.valueOf(it) }.getOrNull() }
            val current = if (q.signalAvailable) q.signal else Signal.WAIT
            if (q.signalAvailable && shouldNotify(prev, current) && enabled(c)) {
                val text = if (current == Signal.CALL)
                    "${q.symbol} broke Resistance $${fmt(q.resistance)} – CALL signal"
                else
                    "${q.symbol} broke Support $${fmt(q.support)} – PUT signal"
                notify(c, q.symbol.hashCode() and 0x7fffffff, text)
            }
            e.putString("sig_${q.symbol}", current.name)
        }
        e.apply()
    }

    private fun fmt(v: Double) = String.format(Locale.US, "%.2f", v)

    private fun notify(c: Context, id: Int, text: String) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(c, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) return
        val nm = c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Signal alerts", NotificationManager.IMPORTANCE_HIGH)
        )
        val openApp = Intent(c, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentIntent = PendingIntent.getActivity(
            c, 0, openApp,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val n = NotificationCompat.Builder(c, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle("Mag 7 Pulse")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(contentIntent)
            .setAutoCancel(true)
            .build()
        nm.notify(id, n)
    }
}
