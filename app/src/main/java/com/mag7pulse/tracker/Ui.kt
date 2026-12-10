package com.mag7pulse.tracker

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

val Bg = Color(0xFF08090B)
val Surface = Color(0xFF111318)
val Divider = Color(0xFF23262D)
val TextPrimary = Color(0xFFF3F5F9)
val TextSecondary = Color(0xFF8D94A3)
val Green = Color(0xFF4ADE80)
val Red = Color(0xFFFB5C5C)
val Yellow = Color(0xFFF4C542)

fun f2(v: Double) = String.format(Locale.US, "%,.2f", v)
fun pct(v: Double) = String.format(Locale.US, "%+.2f%%", v)
fun hm(ms: Long) = SimpleDateFormat("h:mm a", Locale.US).format(Date(ms))
fun fullTime(ms: Long) = SimpleDateFormat("MMM d, h:mm:ss a", Locale.US).format(Date(ms))
fun sigColor(s: Signal) = when (s) { Signal.CALL -> Green; Signal.PUT -> Red; Signal.WAIT -> Yellow }

@Composable
fun Mag7Theme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            background = Bg, surface = Surface, onBackground = TextPrimary,
            onSurface = TextPrimary, primary = Green,
        ),
        content = content,
    )
}

@Composable
fun App(vm: MainViewModel) {
    val quotes by vm.quotes.collectAsStateWithLifecycle()
    val refresh by vm.refreshState.collectAsStateWithLifecycle()
    val diagnostics by vm.diagnostics.collectAsStateWithLifecycle()
    val logs by vm.logs.collectAsStateWithLifecycle()
    var selected by remember { mutableStateOf<String?>(null) }
    var showDiagnostics by remember { mutableStateOf(false) }
    BackHandler(selected != null || showDiagnostics) {
        if (showDiagnostics) showDiagnostics = false else selected = null
    }
    val selectedQuote = quotes.firstOrNull { it.symbol == selected }
    Box(Modifier.fillMaxSize().background(Bg)) {
        when {
            showDiagnostics -> DiagnosticsScreen(diagnostics, logs, quotes) { showDiagnostics = false }
            selectedQuote != null -> DetailScreen(selectedQuote, refresh) { selected = null }
            else -> MainScreen(quotes, refresh, vm::refreshNow, { selected = it }, { showDiagnostics = true })
        }
    }
}

@Composable
fun MainScreen(
    quotes: List<Quote>,
    refresh: RefreshState,
    onRefresh: () -> Unit,
    onSelect: (String) -> Unit,
    onDiagnostics: () -> Unit,
) {
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        MainHeader(onDiagnostics)
        ColumnHeader()
        if (quotes.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Green, strokeWidth = 2.dp, modifier = Modifier.size(26.dp))
            }
        } else {
            LazyColumn(Modifier.weight(1f)) {
                items(quotes, key = { it.symbol }) { q ->
                    QuoteRow(q) { onSelect(q.symbol) }
                    Box(Modifier.fillMaxWidth().height(1.dp).background(Divider))
                }
            }
        }
        RefreshFooter(refresh, onRefresh)
    }
}

@Composable
fun MainHeader(onDiagnostics: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Mag 7 ", color = TextPrimary, fontSize = 21.sp, fontWeight = FontWeight.Bold)
        Text("Pulse", color = Green, fontSize = 21.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.weight(1f))
        Text("8 tickers", color = TextSecondary, fontSize = 12.sp)
        Spacer(Modifier.width(10.dp))
        Text(
            "⚙", color = TextSecondary, fontSize = 16.sp,
            modifier = Modifier.clip(CircleShape).clickable { onDiagnostics() }.padding(6.dp),
        )
    }
}

@Composable
fun ColumnHeader() {
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp)) {
        Text("TICKER", Modifier.weight(.18f), color = TextSecondary, fontSize = 10.sp)
        Text("PRICE", Modifier.weight(.30f), color = TextSecondary, fontSize = 10.sp)
        Text("SIGNAL", Modifier.weight(.17f), color = TextSecondary, fontSize = 10.sp, textAlign = TextAlign.Center)
        Text("SUP / RES", Modifier.weight(.35f), color = TextSecondary, fontSize = 10.sp, textAlign = TextAlign.End)
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(Divider))
}

@Composable
fun QuoteRow(q: Quote, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onClick() }.padding(horizontal = 20.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(q.symbol, Modifier.weight(.18f), color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        Column(Modifier.weight(.30f)) {
            Text(q.displayPrice?.let { "$" + f2(it) } ?: "—", color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            extendedLine(q)?.let { Text(it, color = TextSecondary, fontSize = 10.sp, maxLines = 1) }
        }
        Box(Modifier.weight(.17f), contentAlignment = Alignment.Center) { SignalBadge(q.signal) }
        Column(Modifier.weight(.35f), horizontalAlignment = Alignment.End) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("SUP ", color = TextSecondary, fontSize = 9.sp)
                Text(if (q.support > 0.0) f2(q.support) else "—", color = Red.copy(alpha = .9f), fontSize = 12.sp)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("RES ", color = TextSecondary, fontSize = 9.sp)
                Text(if (q.resistance > 0.0) f2(q.resistance) else "—", color = Green.copy(alpha = .9f), fontSize = 12.sp)
            }
        }
    }
}

fun extendedLine(q: Quote): String? {
    val parts = mutableListOf<String>()
    q.preMarket?.takeIf { it.available && it.hasTimestamp }?.let {
        parts += "Pre $" + f2(it.price!!) + (it.changePct?.let { c -> " (" + pct(c) + ")" } ?: "")
    }
    q.afterHours?.takeIf { it.available && it.hasTimestamp }?.let {
        parts += "After $" + f2(it.price!!) + (it.changePct?.let { c -> " (" + pct(c) + ")" } ?: "")
    }
    q.overnight?.takeIf { it.available && it.hasTimestamp }?.let {
        parts += "Overnight $" + f2(it.price!!) + (it.changePct?.let { c -> " (" + pct(c) + ")" } ?: "")
    }
    return parts.takeIf { it.isNotEmpty() }?.joinToString(" • ")
}

@Composable
fun SignalBadge(s: Signal, big: Boolean = false) {
    val c = sigColor(s)
    Box(Modifier.background(c.copy(alpha = 0.18f), RoundedCornerShape(6.dp)).padding(horizontal = if (big) 16.dp else 8.dp, vertical = if (big) 7.dp else 4.dp)) {
        Text(s.name, color = c, fontSize = if (big) 18.sp else 10.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun RefreshFooter(refresh: RefreshState, onRefresh: () -> Unit) {
    Box(Modifier.fillMaxWidth().background(Surface).navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(42.dp).clip(CircleShape).clickable(enabled = !refresh.isRefreshing) { onRefresh() }, contentAlignment = Alignment.Center) {
                if (refresh.isRefreshing) {
                    CircularProgressIndicator(Modifier.size(26.dp), color = Green, strokeWidth = 2.dp)
                } else {
                    Canvas(Modifier.size(24.dp)) {
                        val stroke = 2.4.dp.toPx()
                        drawArc(TextPrimary, -65f, 280f, false, style = Stroke(width = stroke, cap = StrokeCap.Round))
                        val x = size.width * 0.82f
                        val y = size.height * 0.18f
                        drawLine(TextPrimary, Offset(x - 4.dp.toPx(), y), Offset(x, y), stroke, StrokeCap.Round)
                        drawLine(TextPrimary, Offset(x, y), Offset(x, y + 5.dp.toPx()), stroke, StrokeCap.Round)
                    }
                }
            }
            Spacer(Modifier.width(12.dp))
            Text(if (refresh.lastSuccessMillis > 0L) "Updated ${hm(refresh.lastSuccessMillis)}" else "Updated —", color = TextSecondary, fontSize = 12.sp)
        }
    }
}

@Composable
fun DetailScreen(q: Quote, refresh: RefreshState, onBack: () -> Unit) {
    val updated = refresh.lastSuccessMillis.takeIf { it > 0L } ?: q.displayTimestampMillis
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().padding(horizontal = 20.dp, vertical = 14.dp)) {
        Text("‹ Back", color = Green, fontSize = 14.sp, modifier = Modifier.clickable { onBack() }.padding(vertical = 4.dp))
        Spacer(Modifier.height(10.dp))
        Text(q.symbol, color = TextPrimary, fontSize = 30.sp, fontWeight = FontWeight.Bold)
        Text(q.name, color = TextSecondary, fontSize = 12.sp)
        Spacer(Modifier.height(8.dp))
        Text(q.displayPrice?.let { "$" + f2(it) } ?: "—", color = TextPrimary, fontSize = 44.sp, fontWeight = FontWeight.Bold)
        extendedLine(q)?.let { Text(it, color = TextSecondary, fontSize = 12.sp) }
        Spacer(Modifier.height(12.dp))
        PriceChart(q)
        Spacer(Modifier.height(14.dp))
        SignalBadge(q.signal, big = true)
        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ValueCard("Support", if (q.support > 0.0) "$" + f2(q.support) else "—", Red, Modifier.weight(1f))
            ValueCard("Resistance", if (q.resistance > 0.0) "$" + f2(q.resistance) else "—", Green, Modifier.weight(1f))
        }
        Spacer(Modifier.height(10.dp))
        Text(updated?.let { "Last successful update ${fullTime(it)}" } ?: "Last successful update —", color = TextSecondary, fontSize = 11.sp)
        Spacer(Modifier.height(18.dp))
        AnalysisSection(q.analysis)
        Spacer(Modifier.height(18.dp))
        Text(
            "Signal uses the regular-session price only. Support is the previous completed trading day's Low; " +
                "resistance is its High. Extended-hours prices never change the signal. " +
                "Confidence is a heuristic score, not a probability. Informational only; not financial advice.",
            color = TextSecondary, fontSize = 10.sp, lineHeight = 15.sp,
        )
    }
}

@Composable
fun PriceChart(q: Quote) {
    val points = q.sparkline
    Column(Modifier.fillMaxWidth().background(Surface, RoundedCornerShape(12.dp)).padding(12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("PRICE", color = TextSecondary, fontSize = 9.sp)
            Text(
                if (points.size >= 2) "LAST ${points.size} DAILY CLOSES" else "DAILY CHART",
                color = TextSecondary, fontSize = 9.sp,
            )
        }
        Spacer(Modifier.height(8.dp))
        if (points.size < 2) {
            Text("Chart data unavailable", color = TextSecondary, fontSize = 12.sp)
        } else {
            val min = points.minOrNull()!!
            val max = points.maxOrNull()!!
            val rising = points.last() >= points.first()
            Box(Modifier.fillMaxWidth().height(120.dp)) {
                Canvas(Modifier.fillMaxSize()) {
                    val left = 0f
                    val top = 0f
                    val right = size.width
                    val bottom = size.height
                    val span = (max - min).coerceAtLeast(0.01)
                    fun x(i: Int) = left + (right - left) * i / (points.size - 1).toFloat()
                    fun y(v: Double) = bottom - ((v - min) / span * (bottom - top)).toFloat()
                    for (g in 1..3) {
                        val gy = top + (bottom - top) * g / 4f
                        drawLine(Divider, Offset(left, gy), Offset(right, gy), strokeWidth = 1f)
                    }
                    val path = Path()
                    points.forEachIndexed { i, v ->
                        if (i == 0) path.moveTo(x(i), y(v)) else path.lineTo(x(i), y(v))
                    }
                    drawPath(path, color = if (rising) Green else Red, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
                    drawCircle(if (rising) Green else Red, radius = 3.dp.toPx(), center = Offset(x(points.lastIndex), y(points.last())))
                }
            }
            Spacer(Modifier.height(4.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("$" + f2(min), color = TextSecondary, fontSize = 9.sp)
                Text("$" + f2(max), color = TextSecondary, fontSize = 9.sp)
            }
        }
    }
}

@Composable
fun ValueCard(label: String, value: String, accent: Color, modifier: Modifier = Modifier) {
    Column(modifier.background(Surface, RoundedCornerShape(10.dp)).padding(14.dp)) {
        Text(label.uppercase(), color = TextSecondary, fontSize = 9.sp)
        Spacer(Modifier.height(4.dp))
        Text(value, color = accent, fontSize = 20.sp, fontWeight = FontWeight.Bold)
    }
}
