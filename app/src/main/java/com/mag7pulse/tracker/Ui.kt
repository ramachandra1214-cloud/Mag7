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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

val Green = Color(0xFF00E676)
val Red = Color(0xFFFF1744)
val Yellow = Color(0xFFFFD600)
val Grey = Color(0xFF9E9E9E)

fun f2(v: Double) = String.format(Locale.US, "%,.2f", v)
fun pct(v: Double) = String.format(Locale.US, "%+.2f%%", v)
fun clock(ms: Long) = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(ms))

fun sigColor(s: Signal) = when (s) { Signal.CALL -> Green; Signal.PUT -> Red; Signal.WAIT -> Yellow }
fun sourceColor(s: String) = if (s.startsWith("MOCK")) Yellow else Grey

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
    val lastUpdated by vm.lastUpdated.collectAsStateWithLifecycle()
    var selected by remember { mutableStateOf<String?>(null) }
    BackHandler(selected != null) { selected = null }
    val sel = quotes.firstOrNull { it.symbol == selected }

    Scaffold(
        containerColor = Color.Black,
        topBar = {
            TopAppBar(
                title = { Text("Mag 7 Pulse", fontWeight = FontWeight.Bold) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Black, titleContentColor = Color.White),
                actions = {
                    Text("Alerts", fontSize = 12.sp, color = Grey)
                    Switch(checked = notif, onCheckedChange = { vm.setNotif(it) }, modifier = Modifier.padding(horizontal = 8.dp))
                },
            )
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when {
                quotes.isEmpty() -> Column(
                    Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
                ) { CircularProgressIndicator(color = Green); Spacer(Modifier.height(12.dp)); Text("Loading market data…", color = Grey) }
                sel != null -> DetailScreen(sel) { selected = null }
                else -> TableScreen(quotes, lastUpdated) { selected = it }
            }
        }
    }
}

@Composable
fun TableScreen(quotes: List<Quote>, lastUpdated: Long, onClick: (String) -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp)) {
            Text("Ticker", Modifier.weight(.27f), color = Grey, fontSize = 11.sp)
            Text("Price", Modifier.weight(.27f), color = Grey, fontSize = 11.sp)
            Text("Signal", Modifier.weight(.2f), color = Grey, fontSize = 11.sp)
            Text("Support", Modifier.weight(.13f), color = Grey, fontSize = 11.sp)
            Text("Resist.", Modifier.weight(.13f), color = Grey, fontSize = 11.sp)
        }
        LazyColumn(Modifier.weight(1f)) {
            items(quotes, key = { it.symbol }) { q ->
                QuoteRow(q) { onClick(q.symbol) }
                HorizontalDivider(color = Color(0xFF222222))
            }
        }
        // Group by source and list the tickers using it, so mock and real
        // data are never mixed silently and every ticker's source is visible.
        val sources = quotes.groupBy { it.source }.entries.joinToString(" • ") { (src, qs) ->
            "$src: ${qs.joinToString(", ") { it.symbol }}"
        }
        val updated = if (lastUpdated > 0L) " • updated ${clock(lastUpdated)}" else ""
        Text(
            "Sources: $sources — data delayed, not real-time$updated • auto-refresh 30s",
            color = Grey, fontSize = 10.sp, modifier = Modifier.padding(10.dp),
        )
    }
}

@Composable
fun QuoteRow(q: Quote, onClick: () -> Unit) {
    val flash = remember { Animatable(Color.Transparent) }
    var last by remember { mutableStateOf(q.price) }
    LaunchedEffect(q.price) {
        if (q.price != last) {
            val c = if (q.price > last) Green else Red
            last = q.price
            flash.snapTo(c.copy(alpha = 0.45f))
            flash.animateTo(Color.Transparent, tween(1200))
        }
    }
    Row(
        Modifier.fillMaxWidth()
            .background(sigColor(q.signal).copy(alpha = 0.07f))
            .background(flash.value)
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(.27f)) {
            Text(q.symbol, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Text(q.name, fontSize = 10.sp, color = Grey, maxLines = 1)
        }
        Column(Modifier.weight(.27f)) {
            Text("$" + f2(q.price), fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Text(q.distanceText, fontSize = 9.sp, color = Grey)
        }
        Box(Modifier.weight(.2f)) { SignalBadge(q.signal) }
        Text(f2(q.support), Modifier.weight(.13f), fontSize = 11.sp, color = Red.copy(alpha = .85f))
        Text(f2(q.resistance), Modifier.weight(.13f), fontSize = 11.sp, color = Green.copy(alpha = .85f))
    }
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
            Text("$" + f2(q.price), fontSize = 38.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(14.dp))
            SignalBadge(q.signal, big = true)
        }
        Text(q.distanceText, color = Grey, fontSize = 12.sp)
        Spacer(Modifier.height(12.dp))

        Canvas(Modifier.fillMaxWidth().height(200.dp).background(Color(0xFF0D0D0D))) {
            val ys = hist.map { it.second } + listOf(q.support, q.resistance, q.price)
            val lo = ys.minOrNull() ?: 0.0
            val hi = ys.maxOrNull() ?: 0.0
            val pad = (hi - lo) * 0.12 + 1e-6
            fun y(v: Double): Float = (size.height * (1 - (v - (lo - pad)) / ((hi + pad) - (lo - pad)))).toFloat()
            val dash = PathEffect.dashPathEffect(floatArrayOf(16f, 10f))
            drawLine(Green, Offset(0f, y(q.resistance)), Offset(size.width, y(q.resistance)), 3f, pathEffect = dash)
            drawLine(Red, Offset(0f, y(q.support)), Offset(size.width, y(q.support)), 3f, pathEffect = dash)
            if (hist.size >= 2) {
                val path = Path()
                hist.forEachIndexed { i, p ->
                    val x = size.width * i / (hist.size - 1)
                    if (i == 0) path.moveTo(x, y(p.second)) else path.lineTo(x, y(p.second))
                }
                drawPath(path, Color.Cyan, style = Stroke(4f))
            }
            drawLine(Color.White, Offset(0f, y(q.price)), Offset(size.width, y(q.price)), 2f)
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("— Resistance ${f2(q.resistance)}", color = Green, fontSize = 11.sp)
            Text("— Price ${f2(q.price)}", color = Color.White, fontSize = 11.sp)
            Text("— Support ${f2(q.support)}", color = Red, fontSize = 11.sp)
        }
        Spacer(Modifier.height(8.dp))
        Stat("Day High", "$" + f2(q.dayHigh))
        Stat("Day Low", "$" + f2(q.dayLow))
        Stat("Open", "$" + f2(q.open))
        Stat("Previous Close", "$" + f2(q.prevClose))
        Stat("1h change", q.change1h?.let { pct(it) } ?: "—", q.change1h)
        Stat("Day change", pct(q.dayChangePct), q.dayChangePct)
        Spacer(Modifier.height(8.dp))
        Text("Source: ${q.source}", color = Grey, fontSize = 10.sp)
        Text("Support = previous day Low, Resistance = previous day High. Not financial advice.", color = Grey, fontSize = 10.sp)
    }
}

@Composable
fun Stat(label: String, value: String, delta: Double? = null) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = Grey)
        Text(
            value, fontWeight = FontWeight.Bold,
            color = when { delta == null -> Color.White; delta >= 0 -> Green; else -> Red },
        )
    }
}
