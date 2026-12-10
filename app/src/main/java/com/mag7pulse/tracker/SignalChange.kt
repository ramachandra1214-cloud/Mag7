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
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class SignalChangeEvent(
    val symbol: String,
    val previous: Signal,
    val current: Signal,
    val timestampMillis: Long,
    val provider: String,
    val quality: String,
    val explanation: String,
    /** Price at the transition. Null for records created before v1.6.1. */
    val price: Double? = null,
    /** Freshness state at the transition, when recorded. */
    val freshness: String? = null,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("symbol", symbol)
        .put("previous", previous.name)
        .put("current", current.name)
        .put("timestamp", timestampMillis)
        .put("provider", provider)
        .put("quality", quality)
        .put("explanation", explanation)
        .put("price", price ?: JSONObject.NULL)
        .put("freshness", freshness ?: JSONObject.NULL)

    companion object {
        fun fromJson(o: JSONObject): SignalChangeEvent? = runCatching {
            SignalChangeEvent(
                symbol = o.getString("symbol"),
                previous = Signal.valueOf(o.getString("previous")),
                current = Signal.valueOf(o.getString("current")),
                timestampMillis = o.getLong("timestamp"),
                provider = o.optString("provider", "UNKNOWN"),
                quality = o.optString("quality", "UNKNOWN"),
                explanation = o.optString("explanation", ""),
                price = o.optDouble("price", Double.NaN).takeIf { it.isFinite() && it > 0.0 },
                freshness = o.optString("freshness", "").takeIf { it.isNotBlank() },
            )
        }.getOrNull()
    }
}

interface SignalChangeStore {
    fun previous(symbol: String): Signal?
    fun setPrevious(symbol: String, signal: Signal)
    fun events(): List<SignalChangeEvent>
    fun append(event: SignalChangeEvent)
    fun clearHistory()
    fun clearPrevious()
}

class InMemorySignalChangeStore : SignalChangeStore {
    private val prev = mutableMapOf<String, Signal>()
    private val list = mutableListOf<SignalChangeEvent>()

    override fun previous(symbol: String): Signal? = prev[symbol]
    override fun setPrevious(symbol: String, signal: Signal) { prev[symbol] = signal }
    override fun events(): List<SignalChangeEvent> = list.toList()
    override fun append(event: SignalChangeEvent) {
        list.add(0, event)
        while (list.size > 200) list.removeAt(list.lastIndex)
    }
    override fun clearHistory() { list.clear() }
    override fun clearPrevious() { prev.clear() }
}

class SharedPreferencesSignalChangeStore(context: Context) : SignalChangeStore {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    override fun previous(symbol: String): Signal? =
        prefs.getString(KEY_PREV + symbol, null)?.let { runCatching { Signal.valueOf(it) }.getOrNull() }

    override fun setPrevious(symbol: String, signal: Signal) {
        prefs.edit().putString(KEY_PREV + symbol, signal.name).apply()
    }

    override fun events(): List<SignalChangeEvent> {
        val raw = prefs.getString(KEY_EVENTS, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    array.optJSONObject(i)?.let { SignalChangeEvent.fromJson(it) }?.let { add(it) }
                }
            }
        }.getOrDefault(emptyList())
    }

    override fun append(event: SignalChangeEvent) {
        val updated = (listOf(event) + events()).take(MAX_EVENTS)
        val array = JSONArray()
        updated.forEach { array.put(it.toJson()) }
        prefs.edit().putString(KEY_EVENTS, array.toString()).apply()
    }

    override fun clearHistory() { prefs.edit().remove(KEY_EVENTS).apply() }
    override fun clearPrevious() {
        val e = prefs.edit()
        prefs.all.keys.filter { it.startsWith(KEY_PREV) }.forEach { e.remove(it) }
        e.apply()
    }

    private companion object {
        const val PREFS = "mag_pulse_signal_changes"
        const val KEY_EVENTS = "events"
        const val KEY_PREV = "prev_"
        const val MAX_EVENTS = 200
    }
}

class SignalChangeTracker(private val store: SignalChangeStore) {
    fun evaluate(
        quotes: List<Quote>,
        refreshComplete: Boolean,
        nowMillis: Long,
    ): List<SignalChangeEvent> {
        if (!refreshComplete) return emptyList()
        val out = mutableListOf<SignalChangeEvent>()
        for (q in quotes) {
            if (!q.signalAvailable) continue
            if (q.freshness?.isUsable != true) continue
            val previous = store.previous(q.symbol)
            val current = q.signal
            if (previous == null) {
                store.setPrevious(q.symbol, current)
                continue
            }
            if (previous == current) continue
            val event = SignalChangeEvent(
                symbol = q.symbol,
                previous = previous,
                current = current,
                timestampMillis = nowMillis,
                provider = q.displaySource,
                quality = q.displayQuality.name,
                explanation = WaitExplanation.change(previous, current),
                price = q.displayPrice,
                freshness = q.freshness.let { it.state.name },
            )
            store.setPrevious(q.symbol, current)
            store.append(event)
            out += event
        }
        return out
    }
}

object SignalChangeMonitor {
    private const val CHANNEL = "signal_changes"
    private const val PREFS = "mag_pulse_signal_changes"
    private const val KEY_ENABLED = "signal_change_notifications"

    fun enabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ENABLED, true)

    fun setEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_ENABLED, enabled).apply()
    }

    fun history(context: Context): List<SignalChangeEvent> =
        SharedPreferencesSignalChangeStore(context).events()

    fun clearHistory(context: Context) {
        SharedPreferencesSignalChangeStore(context).clearHistory()
    }

    @Synchronized
    fun check(
        context: Context,
        quotes: List<Quote>,
        refreshComplete: Boolean,
        nowMillis: Long = System.currentTimeMillis(),
    ): List<SignalChangeEvent> {
        val events = SignalChangeTracker(SharedPreferencesSignalChangeStore(context))
            .evaluate(quotes, refreshComplete, nowMillis)
        val deliver = enabled(context)
        events.forEach { if (shouldNotify(deliver, it)) notify(context, it) }
        return events
    }

    fun shouldNotify(notificationsEnabled: Boolean, event: SignalChangeEvent): Boolean =
        notificationsEnabled && event.previous != event.current


    private fun notify(context: Context, e: SignalChangeEvent) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "Daily signal changes", NotificationManager.IMPORTANCE_HIGH),
        )
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pending = PendingIntent.getActivity(
            context, 2, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val time = SimpleDateFormat("MMM d, h:mm:ss a", Locale.US).format(Date(e.timestampMillis))
        val text = "${e.symbol}: ${e.previous.name} → ${e.current.name}. ${e.explanation}"
        val detail = "$text\n$time · ${e.provider} · ${e.quality} · Informational only; not financial advice."
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Mag Pulse signal change")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(detail))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pending)
            .setAutoCancel(true)
            .build()
        manager.notify(("change_" + e.symbol).hashCode() and 0x7fffffff, notification)
    }
}
