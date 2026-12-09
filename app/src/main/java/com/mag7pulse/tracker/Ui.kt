package com.mag7pulse.tracker

import androidx.activity.compose.BackHandler
import androidx.compose.animation.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale

val Green = Color(0xFF00E676)
val Red = Color(0xFFFF1744)
val Yellow = Color(0xFFFFD600)
val Cyan = Color(0xFF00E5FF)
val Grey = Color(0xFF9E9E9E)

fun f2(v: Double) = String.format(Locale.US, "%,.2f", v)
fun pct(v: Double) = String.format(Locale.US, "%+.2f%%", v)
fun clock(ms: Long) = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(ms))
fun etClock(ms: Long): String =
    Instant.ofEpochMilli(ms).atZone(SessionClock.NEW_YORK)
        .format(DateTimeFormatter.ofPattern("HH:mm:ss", Locale.US))

fun sigColor(s: Signal) = when (s) { Signal.CALL -> Green; Signal.PUT -> Red; Signal.WAIT -> Yellow }

fun sourceColor(s: String) = when {
    s.startsWith("ALPACA IEX") -> Green
    s.startsWith("ALPACA OVERNIGHT") -> Cyan
    s.startsWith("MOCK") -> Yellow
    else -> Grey
}

fun qualityColor(q: DataQuality) = when (q) {
    DataQuality.REALTIME -> Green
    DataQuality.INDICATIVE -> Cyan
    DataQuality.DELAYED -> Grey
    DataQuality.STALE -> Yellow
    DataQuality.UNAVAILABLE -> Red.copy(alpha = .8f)
    DataQuality.CLOSED -> Grey
    DataQuality.MOCK -> Yellow
}

fun connectionText(c: AlpacaConnectionState): String = when (c) {
    AlpacaConnectionState.NO_CREDENTIALS -> "ALPACA KEYS NOT CONFIGURED • YAHOO/STOOQ FALLBACK"
    AlpacaConnectionState.CONNECTING -> "IEX STREAM • CONNECTING…"
    AlpacaConnectionState.AUTHENTICATING -> "IEX STREAM • AUTHENTICATING…"
    AlpacaConnectionState.SUBSCRIBED -> "IEX STREAM • REAL-TIME • IEX ONLY • NOT CONSOLIDATED"
    AlpacaConnectionState.RECONNECTING -> "IEX STREAM • RECONNECTING…"
    AlpacaConnectionState.AUTH_FAILED -> "ALPACA AUTH FAILED • FALLBACK"
    AlpacaConnectionState.DISCONNECTED -> "IEX STREAM • OFFLINE • FALLBACK"
    AlpacaConnectionState.ERROR -> "IEX STREAM • ERROR • FALLBACK"
}

fun connectionColor(c: AlpacaConnectionState) = when (c) {
    AlpacaConnectionState.SUBSCRIBED -> Green
    AlpacaConnectionState.CONNECTING,
    AlpacaConnectionState.AUTHENTICATING,
    AlpacaConnectionState.RECONNECTING -> Yellow
    AlpacaConnectionState.AUTH_FAILED,
    AlpacaConnectionState.ERROR -> Red
    else -> Grey
}

@Composable
fun Mag7Theme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            background = Color.Black, surface = Color.Black,
            onBackground = Color.White, onSurface = Color.White, primary = Green,
        ),
        content = content,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun App(vm: MainViewModel) {
    val quotes by vm.quotes.collectAsStateWithLifecycle()
    val notif by vm.notif.collectAsStateWithLifecycle()
    val refresh by vm.refreshState.collectAsStateWithLifecycle()
    val connection by vm.connection.collectAsStateWithLifecycle()
    var selected by remember { mutableStateOf<String?>(null) }
    var showSettings by remember { mutableStateOf(false) }
    BackHandler(selected != null) { selected = null }
    val sel = quotes.firstOrNull { it.symbol == selected }

    Scaffold(
        containerColor = Color.Black,
        topBar = {
            TopAppBar(
                title = { Text("Mag 7 Pulse", fontWeight = FontWeight.Bold) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Black,
                    titleContentColor = Color.White,
                ),
                actions = {
                    TextButton(onClick = { showSettings = true }) {
                        Text("Keys", fontSize = 12.sp, color = Grey)
                    }
                    Text("Alerts", fontSize = 12.sp, color = Grey)
                    Switch(
                        checked = notif,
                        onCheckedChange = { vm.setNotif(it) },
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                },
            )
        },
        bottomBar = {
            if (sel == null) RefreshBar(refresh) { vm.refreshNow() }
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when {
                quotes.isEmpty() -> Column(
                    Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    CircularProgressIndicator(color = Green)
                    Spacer(Modifier.height(12.dp))
                    Text("Loading market data…", color = Grey)
                }
                sel != null -> DetailScreen(sel) { selected = null }
                else -> TableScreen(quotes, refresh, connection) { selected = it }
            }
        }
    }

    if (showSettings) {
        SettingsDialog(
            onSave = { key, secret ->
                vm.saveAlpacaCredentials(key, secret)
                showSettings = false
            },
            onClear = {
                vm.clearAlpacaCredentials()
                showSettings = false
            },
            onDismiss = { showSettings = false },
        )
    }
}

@Composable
fun TableScreen(
    quotes: List<Quote>,
    refresh: RefreshState,
    connection: AlpacaConnectionState,
    onClick: (String) -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        ConnectionBanner(connection, refresh)
        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp)) {
            Text("Ticker", Modifier.weight(.25f), color = Grey, fontSize = 11.sp)
            Text("Display", Modifier.weight(.27f), color = Grey, fontSize = 11.sp)
            Text("Signal", Modifier.weight(.18f), color = Grey, fontSize = 11.sp)
            Text("Support", Modifier.weight(.15f), color = Grey, fontSize = 11.sp)
            Text("Resist.", Modifier.weight(.15f), color = Grey, fontSize = 11.sp)
        }
        LazyColumn(Modifier.weight(1f)) {
            items(quotes, key = { it.symbol }) { q ->
                QuoteRow(q) { onClick(q.symbol) }
                HorizontalDivider(color = Color(0xFF222222))
            }
        }
        val sources = quotes.groupBy { it.displaySource }.entries.joinToString(" • ") { (src, qs) ->
            "$src: ${qs.joinToString(", ") { it.symbol }}"
        }
        Text(
            "Display: $sources\nSignal: Yahoo consolidated regular-session price. " +
                "IEX is a single venue (~2.5% of US volume), not consolidated. " +
                "Yahoo/Stooq are fallbacks.",
            color = Grey, fontSize = 9.sp, modifier = Modifier.padding(10.dp),
        )
    }
}

@Composable
fun ConnectionBanner(connection: AlpacaConnectionState, refresh: RefreshState) {
    val updated = if (refresh.lastSuccessMillis > 0L) {
        " • last refresh ${clock(refresh.lastSuccessMillis)}"
    } else {
        ""
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 5.dp)) {
        Text(
            connectionText(connection) + updated,
            color = connectionColor(connection),
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
        )
        refresh.lastError?.let {
            Text("Refresh failed: $it", color = Red, fontSize = 10.sp, maxLines = 2)
        }
        if (refresh.warnings.isNotEmpty()) {
            Text(
                "Data notes: ${refresh.warnings.take(2).joinToString(" • ")}" +
                    if (refresh.warnings.size > 2) " (+${refresh.warnings.size - 2})" else "",
                color = Yellow,
                fontSize = 9.sp,
                maxLines = 2,
            )
        }
    }
}

@Composable
fun QuoteRow(q: Quote, onClick: () -> Unit) {
    val flash = remember { Animatable(Color.Transparent) }
    var last by remember { mutableStateOf(q.displayPrice ?: 0.0) }
    LaunchedEffect(q.displayPrice) {
        val now = q.displayPrice ?: return@LaunchedEffect
        if (now != last) {
            val c = if (now > last) Green else Red
            last = now
            flash.snapTo(c.copy(alpha = 0.45f))
            flash.animateTo(Color.Transparent, tween(1200))
        }
    }
    Row(
        Modifier.fillMaxWidth()
            .background(sigColor(q.signal).copy(alpha = 0.07f))
            .background(flash.value)
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Column(Modifier.weight(.25f)) {
            Text(q.symbol, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Text(q.name, fontSize = 10.sp, color = Grey, maxLines = 1)
        }
        Column(Modifier.weight(.27f)) {
            val shown = q.displayPrice
            Text(
                if (shown != null) "$" + f2(shown) else "—",
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
            )
            val d = q.display
            Text(d?.source ?: q.source, fontSize = 8.sp, color = sourceColor(d?.source ?: q.source))
            if (d?.source == Sources.IEX) {
                Text(Sources.IEX_ONLY, fontSize = 7.sp, color = Yellow, maxLines = 1)
            }
            d?.quality?.let { quality ->
                Text(d.qualityLabel, fontSize = 7.sp, color = qualityColor(quality))
            }
        }
        Column(Modifier.weight(.18f)) {
            SignalBadge(q.signal)
            Text(
                if (q.signalAvailable) q.distanceText else q.signalUnavailableText,
                fontSize = 8.sp,
                color = if (q.signalAvailable) Grey else Yellow,
                maxLines = 2,
            )
        }
        Text(
            if (q.support > 0.0) f2(q.support) else "—",
            Modifier.weight(.15f),
            fontSize = 11.sp,
            color = Red.copy(alpha = .85f),
        )
        Text(
            if (q.resistance > 0.0) f2(q.resistance) else "—",
            Modifier.weight(.15f),
            fontSize = 11.sp,
            color = Green.copy(alpha = .85f),
        )
    }
    Column(Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, bottom = 6.dp)) {
        SessionLine("PRE", q.preMarket)
        SessionLine("POST", q.afterHours)
        SessionLine("OVN", q.overnight)
    }
}

@Composable
fun SessionLine(label: String, p: PriceSnapshot?) {
    if (p == null || !p.available) {
        Text("$label NOT AVAILABLE", fontSize = 8.sp, color = Grey)
        return
    }
    val price = p.price ?: return
    val change = p.changePct?.let { " " + pct(it) } ?: ""
    val time = p.timestampMillis?.let { " " + etClock(it) + " ET" } ?: ""
    Text(
        "$label $${f2(price)}$change$time • ${p.source} • ${p.qualityLabel}" +
            (p.note?.let { " • $it" } ?: ""),
        fontSize = 8.sp,
        color = qualityColor(p.quality),
        maxLines = 2,
    )
}

@Composable
fun SignalBadge(s: Signal, big: Boolean = false) {
    val (txt, col) = when (s) {
        Signal.CALL -> "▲ CALL" to Green
        Signal.PUT -> "▼ PUT" to Red
        Signal.WAIT -> "● WAIT" to Yellow
    }
    Box(
        Modifier.background(col.copy(alpha = 0.22f), RoundedCornerShape(6.dp))
            .padding(horizontal = if (big) 14.dp else 6.dp, vertical = if (big) 6.dp else 3.dp),
    ) {
        Text(txt, color = col, fontWeight = FontWeight.Bold, fontSize = if (big) 20.sp else 11.sp)
    }
}

@Composable
fun DetailScreen(q: Quote, onBack: () -> Unit) {
    val hist = remember(q.price, q.fetchedAtMillis) { Repository.historyOf(q.symbol) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        TextButton(onClick = onBack) { Text("← Back", color = Green) }
        Text("${q.symbol} • ${q.name}", color = Grey)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                q.displayPrice?.let { "$" + f2(it) } ?: "—",
                fontSize = 38.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.width(14.dp))
            SignalBadge(q.signal, big = true)
        }
        val displayQualityLabel = q.display?.qualityLabel ?: q.signalQuality.name
        Text(
            "${q.displaySource} • $displayQualityLabel",
            color = Grey,
            fontSize = 11.sp,
        )
        if (q.display?.source == Sources.IEX) {
            Text(Sources.IEX_ONLY, color = Yellow, fontSize = 10.sp)
        }
        Spacer(Modifier.height(8.dp))
        Text(
            if (q.signalAvailable) {
                "Signal price: ${q.signalSource} regular $${f2(q.price)}"
            } else {
                q.signalUnavailableText
            },
            color = if (q.signalAvailable) Grey else Yellow,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
        )
        Text(q.distanceText, color = Grey, fontSize = 12.sp)
        Spacer(Modifier.height(12.dp))

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SessionCard("PRE-MARKET", q.preMarket, Modifier.weight(1f))
            SessionCard("AFTER-HOURS", q.afterHours, Modifier.weight(1f))
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SessionCard("OVERNIGHT", q.overnight, Modifier.weight(1f))
            SessionCard("CURRENT", q.display, Modifier.weight(1f))
        }
        Spacer(Modifier.height(12.dp))

        Text("Regular signal-price history (Yahoo consolidated)", color = Grey, fontSize = 10.sp)
        if (hist.size >= 2) {
            Canvas(Modifier.fillMaxWidth().height(180.dp).background(Color(0xFF0D0D0D))) {
                val ys = hist.map { it.second } + listOfNotNull(
                    q.support.takeIf { it > 0.0 },
                    q.resistance.takeIf { it > 0.0 },
                    q.price.takeIf { it > 0.0 },
                )
                val lo = ys.minOrNull() ?: 0.0
                val hi = ys.maxOrNull() ?: 0.0
                val pad = (hi - lo) * 0.12 + 1e-6
                fun y(v: Double): Float =
                    (size.height * (1 - (v - (lo - pad)) / ((hi + pad) - (lo - pad)))).toFloat()
                val dash = PathEffect.dashPathEffect(floatArrayOf(16f, 10f))
                if (q.resistance > 0.0) {
                    drawLine(Green, Offset(0f, y(q.resistance)), Offset(size.width, y(q.resistance)), 3f, pathEffect = dash)
                }
                if (q.support > 0.0) {
                    drawLine(Red, Offset(0f, y(q.support)), Offset(size.width, y(q.support)), 3f, pathEffect = dash)
                }
                val path = Path()
                hist.forEachIndexed { i, p ->
                    val x = size.width * i / (hist.size - 1)
                    if (i == 0) path.moveTo(x, y(p.second)) else path.lineTo(x, y(p.second))
                }
                drawPath(path, Cyan, style = Stroke(4f))
                if (q.price > 0.0) {
                    drawLine(Color.White, Offset(0f, y(q.price)), Offset(size.width, y(q.price)), 2f)
                }
            }
        } else {
            Text("No regular-session history available.", color = Grey, fontSize = 11.sp)
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("— Resistance " + if (q.resistance > 0.0) f2(q.resistance) else "—", color = Green, fontSize = 11.sp)
            Text("— Signal " + if (q.price > 0.0) f2(q.price) else "—", color = Color.White, fontSize = 11.sp)
            Text("— Support " + if (q.support > 0.0) f2(q.support) else "—", color = Red, fontSize = 11.sp)
        }
        Spacer(Modifier.height(8.dp))
        Stat("Day High (Yahoo)", if (q.dayHigh > 0.0) "$" + f2(q.dayHigh) else "—")
        Stat("Day Low (Yahoo)", if (q.dayLow > 0.0) "$" + f2(q.dayLow) else "—")
        Stat("Open (Yahoo)", if (q.open > 0.0) "$" + f2(q.open) else "—")
        Stat("Previous Close", if (q.prevClose > 0.0) "$" + f2(q.prevClose) else "—")
        Stat("1h change", q.change1h?.let { pct(it) } ?: "—", q.change1h)
        Stat("Day change", pct(q.dayChangePct), q.dayChangePct)
        Spacer(Modifier.height(8.dp))
        Text("Signal source: ${q.signalSource}", color = Grey, fontSize = 10.sp)
        Text("Display source: ${q.displaySource}", color = Grey, fontSize = 10.sp)
        Text(
            "Support = previous completed trading day Low, Resistance = previous completed trading day High. " +
                "IEX is a single venue and is not consolidated. Extended-hours prices never feed the signal. " +
                "Not financial advice.",
            color = Grey,
            fontSize = 10.sp,
        )
    }
}

@Composable
fun SessionCard(label: String, p: PriceSnapshot?, modifier: Modifier = Modifier) {
    Column(
        modifier.background(Color(0xFF0D0D0D), RoundedCornerShape(8.dp))
            .padding(10.dp),
    ) {
        Text(label, color = Grey, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        if (p == null || !p.available) {
            Text("NOT AVAILABLE", color = Red.copy(alpha = .8f), fontSize = 13.sp, fontWeight = FontWeight.Bold)
            return@Column
        }
        Text("$" + f2(p.price!!), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        p.changePct?.let { Text(pct(it), color = if (it >= 0) Green else Red, fontSize = 11.sp) }
        Text(p.timestampMillis?.let { etClock(it) + " ET" } ?: "timestamp unavailable", color = Grey, fontSize = 9.sp)
        Text(p.source, color = sourceColor(p.source), fontSize = 9.sp)
        Text(p.qualityLabel, color = qualityColor(p.quality), fontSize = 9.sp, fontWeight = FontWeight.Bold)
        p.note?.let { Text(it, color = Grey, fontSize = 8.sp, maxLines = 2) }
    }
}

@Composable
fun Stat(label: String, value: String, delta: Double? = null) {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = Grey)
        Text(
            value,
            fontWeight = FontWeight.Bold,
            color = when { delta == null -> Color.White; delta >= 0 -> Green; else -> Red },
        )
    }
}

@Composable
fun RefreshBar(refresh: RefreshState, onRefresh: () -> Unit) {
    Surface(color = Color(0xFF111111)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    if (refresh.lastSuccessMillis > 0L)
                        "Last refresh ${clock(refresh.lastSuccessMillis)}"
                    else "Not refreshed yet",
                    color = Grey,
                    fontSize = 10.sp,
                )
                refresh.lastError?.let {
                    Text("Refresh failed: $it", color = Red, fontSize = 9.sp, maxLines = 2)
                }
                if (refresh.warnings.isNotEmpty()) {
                    Text(
                        "Data notes: ${refresh.warnings.take(2).joinToString(" • ")}" +
                            if (refresh.warnings.size > 2) " (+${refresh.warnings.size - 2})" else "",
                        color = Yellow,
                        fontSize = 9.sp,
                        maxLines = 2,
                    )
                }
            }
            if (refresh.isRefreshing) {
                CircularProgressIndicator(
                    Modifier.size(22.dp),
                    color = Green,
                    strokeWidth = 2.dp,
                )
                Spacer(Modifier.width(8.dp))
            }
            TextButton(onClick = onRefresh, enabled = !refresh.isRefreshing) {
                Text("↻", fontSize = 26.sp, color = if (refresh.isRefreshing) Grey else Green)
                Text("Refresh", fontSize = 11.sp, color = if (refresh.isRefreshing) Grey else Green)
            }
        }
    }
}

@Composable
fun SettingsDialog(
    onSave: (String, String) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
) {
    var key by remember { mutableStateOf("") }
    var secret by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Alpaca API keys") },
        text = {
            Column {
                Text(
                    "Optional. Use a free Alpaca paper account for IEX streaming. " +
                        "Keys are stored encrypted on this device and are never committed to the repository.",
                    color = Grey,
                    fontSize = 11.sp,
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = key,
                    onValueChange = { key = it },
                    label = { Text("API key ID") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = secret,
                    onValueChange = { secret = it },
                    label = { Text("Secret") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "Without keys the app uses Yahoo/Stooq fallbacks. " +
                        "No account is created by this app.",
                    color = Grey,
                    fontSize = 10.sp,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(key, secret) }) { Text("Save") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onClear) { Text("Clear", color = Red) }
                TextButton(onClick = onDismiss) { Text("Close") }
            }
        },
    )
}
