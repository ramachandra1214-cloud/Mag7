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
import androidx.compose.runtime.LaunchedEffect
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
import com.mag7pulse.tracker.alpaca.AlpacaUiState
import com.mag7pulse.tracker.alpaca.CredentialState
import com.mag7pulse.tracker.analysis.HistoricalResearch
import com.mag7pulse.tracker.analysis.IntradayAnalysis
import com.mag7pulse.tracker.analysis.ResearchPeriod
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
    val alpaca by vm.alpacaState.collectAsStateWithLifecycle()
    val research by vm.research.collectAsStateWithLifecycle()
    var selected by remember { mutableStateOf<String?>(null) }
    var showDiagnostics by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    BackHandler(selected != null || showDiagnostics || showSettings) {
        when {
            showSettings -> showSettings = false
            showDiagnostics -> showDiagnostics = false
            else -> selected = null
        }
    }
    val selectedQuote = quotes.firstOrNull { it.symbol == selected }
    Box(Modifier.fillMaxSize().background(Bg)) {
        when {
            showSettings -> AlpacaSettingsScreen(
                state = alpaca,
                onSave = vm::saveAlpacaCredentials,
                onTest = vm::testAlpacaCredentials,
                onClear = vm::clearAlpacaCredentials,
                onBack = { showSettings = false },
            )
            showDiagnostics -> DiagnosticsScreen(diagnostics, logs, quotes, alpaca) { showDiagnostics = false }
            selectedQuote != null -> DetailScreen(
                q = selectedQuote,
                refresh = refresh,
                research = research,
                onLoadResearch = vm::loadResearch,
                onBack = { selected = null },
            )
            else -> MainScreen(
                quotes, refresh, alpaca,
                vm::refreshNow,
                { selected = it },
                { showDiagnostics = true },
                { showSettings = true },
            )
        }
    }
}

@Composable
fun MainScreen(
    quotes: List<Quote>,
    refresh: RefreshState,
    alpaca: AlpacaUiState,
    onRefresh: () -> Unit,
    onSelect: (String) -> Unit,
    onDiagnostics: () -> Unit,
    onSettings: () -> Unit,
) {
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        MainHeader(alpaca, onDiagnostics, onSettings)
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
fun MainHeader(alpaca: AlpacaUiState, onDiagnostics: () -> Unit, onSettings: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Mag 7 ", color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text("Pulse", color = Green, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.weight(1f))
        Text("11 tickers", color = TextSecondary, fontSize = 11.sp)
        Spacer(Modifier.width(8.dp))
        Text(
            if (alpaca.credentialState == CredentialState.VALID) "ALPACA" else "ALPACA OFF",
            color = if (alpaca.credentialState == CredentialState.VALID) Green else Yellow,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.clip(RoundedCornerShape(5.dp)).clickable { onSettings() }.padding(5.dp),
        )
        Text(
            "⚙", color = TextSecondary, fontSize = 15.sp,
            modifier = Modifier.clip(CircleShape).clickable { onDiagnostics() }.padding(5.dp),
        )
    }
}

@Composable
fun ColumnHeader() {
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
        Text("TICKER", Modifier.weight(.13f), color = TextSecondary, fontSize = 9.sp)
        Text("PRICE", Modifier.weight(.25f), color = TextSecondary, fontSize = 9.sp)
        Text("SIGNAL", Modifier.weight(.12f), color = TextSecondary, fontSize = 9.sp, textAlign = TextAlign.Center)
        Text("INTRADAY", Modifier.weight(.28f), color = TextSecondary, fontSize = 9.sp)
        Text("SUP / RES", Modifier.weight(.22f), color = TextSecondary, fontSize = 9.sp, textAlign = TextAlign.End)
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(Divider))
}

@Composable
fun QuoteRow(q: Quote, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onClick() }.padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(q.symbol, Modifier.weight(.13f), color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Column(Modifier.weight(.25f)) {
            Text(q.displayPrice?.let { "$" + f2(it) } ?: "—", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            extendedLine(q)?.let { Text(it, color = TextSecondary, fontSize = 8.sp, maxLines = 1) }
        }
        Box(Modifier.weight(.12f), contentAlignment = Alignment.Center) { SignalBadge(q.signal) }
        IntradayCell(q.intraday, Modifier.weight(.28f))
        Column(Modifier.weight(.22f), horizontalAlignment = Alignment.End) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("SUP ", color = TextSecondary, fontSize = 8.sp)
                Text(if (q.support > 0.0) f2(q.support) else "—", color = Red.copy(alpha = .9f), fontSize = 10.sp)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("RES ", color = TextSecondary, fontSize = 8.sp)
                Text(if (q.resistance > 0.0) f2(q.resistance) else "—", color = Green.copy(alpha = .9f), fontSize = 10.sp)
            }
        }
    }
}

@Composable
fun IntradayCell(a: IntradayAnalysis?, modifier: Modifier = Modifier) {
    Column(modifier) {
        if (a == null) {
            Text("—", color = TextSecondary, fontSize = 10.sp)
            Text("awaiting", color = TextSecondary, fontSize = 8.sp)
            return
        }
        if (!a.isAvailable) {
            Text("—", color = TextSecondary, fontSize = 10.sp)
            Text("no data", color = TextSecondary, fontSize = 8.sp, maxLines = 1)
            return
        }
        val c = when (a.direction) {
            com.mag7pulse.tracker.analysis.IntradayDirection.UP -> Green
            com.mag7pulse.tracker.analysis.IntradayDirection.DOWN -> Red
            else -> Yellow
        }
        val arrow = when (a.direction) {
            com.mag7pulse.tracker.analysis.IntradayDirection.UP -> "▲"
            com.mag7pulse.tracker.analysis.IntradayDirection.DOWN -> "▼"
            else -> "●"
        }
        Text(
            "$arrow ${a.change15m?.let { pct(it) } ?: "—"}",
            color = c, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1,
        )
        Text(
            a.classificationLabel,
            color = TextSecondary, fontSize = 8.sp, maxLines = 1,
        )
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
fun DetailScreen(
    q: Quote,
    refresh: RefreshState,
    research: Map<String, ResearchUiState>,
    onLoadResearch: (String, ResearchPeriod) -> Unit,
    onBack: () -> Unit,
) {
    val updated = refresh.lastSuccessMillis.takeIf { it > 0L } ?: q.displayTimestampMillis
    var period by remember { mutableStateOf(ResearchPeriod.D14) }
    LaunchedEffect(q.symbol, period) { onLoadResearch(q.symbol, period) }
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
        IntradaySection(q.intraday)
        Spacer(Modifier.height(18.dp))
        ResearchSection(
            symbol = q.symbol,
            period = period,
            onPeriod = { period = it },
            state = research[researchKey(q.symbol, period)],
        )
        Spacer(Modifier.height(18.dp))
        Text(
            "Signal uses the regular-session price only. Support is the previous completed trading day's Low; " +
                "resistance is its High. Extended-hours prices never change the signal. " +
                "Confidence is a heuristic score, not a probability. Informational only; not financial advice. " +
                "Intraday classifications are descriptive research outputs, not predictions or options instructions.",
            color = TextSecondary, fontSize = 10.sp, lineHeight = 15.sp,
        )
    }
}

@Composable
fun IntradaySection(a: IntradayAnalysis?) {
    Column(Modifier.fillMaxWidth().background(Surface, RoundedCornerShape(12.dp)).padding(14.dp)) {
        Text("INTRADAY INTELLIGENCE", color = TextSecondary, fontSize = 9.sp)
        Spacer(Modifier.height(5.dp))
        if (a == null) {
            Text("Awaiting Alpaca IEX data", color = Yellow, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Text("Configure Alpaca credentials in the ALPACA settings screen. The daily signal is unchanged.", color = TextSecondary, fontSize = 10.sp)
            return
        }
        Text(a.classificationLabel, color = when (a.direction) {
            com.mag7pulse.tracker.analysis.IntradayDirection.UP -> Green
            com.mag7pulse.tracker.analysis.IntradayDirection.DOWN -> Red
            else -> Yellow
        }, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Text("${a.directionLabel} · ${a.feedLabel}", color = TextSecondary, fontSize = 10.sp)
        if (a.flags.isNotEmpty()) Text(a.flagsLabel, color = Yellow, fontSize = 9.sp)
        Text(
            if (a.timeframeConflict) "TIMEFRAME CONFLICT — ${a.timeframeSummary}; primary metrics use ${a.usedTimeframe?.label ?: "—"}"
            else "Timeframes: ${a.timeframeSummary}",
            color = if (a.timeframeConflict) Yellow else TextSecondary,
            fontSize = 9.sp,
        )
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            MiniMetric("5m", a.change5m, Modifier.weight(1f))
            MiniMetric("10m", a.change10m, Modifier.weight(1f))
            MiniMetric("15m", a.change15m, Modifier.weight(1f))
            MiniMetric("30m", a.change30m, Modifier.weight(1f))
        }
        Spacer(Modifier.height(8.dp))
        Text("EMA9 ${a.ema9?.let { f2(it) } ?: "—"} · EMA20 ${a.ema20?.let { f2(it) } ?: "—"}", color = TextSecondary, fontSize = 10.sp)
        Text("RSI ${a.rsi?.let { f2(it) } ?: "—"} · VWAP ${a.sessionVwap?.let { f2(it) } ?: "—"} · RelVol ${a.relativeVolume?.let { String.format(Locale.US, "%.2fx", it) } ?: "—"}", color = TextSecondary, fontSize = 10.sp)
        Text("ATR ${a.atrPercent?.let { String.format(Locale.US, "%.2f%%", it) } ?: "—"} · Freshness ${a.freshnessMillis?.let { "${it / 1000}s" } ?: "—"}", color = TextSecondary, fontSize = 10.sp)
        Text("Completed ${a.completedBars} ${a.usedTimeframe?.label ?: "—"} bars · ${a.availableTimeframes.joinToString("/")} available", color = TextSecondary, fontSize = 9.sp)
        if (a.provisional) Text("PROVISIONAL — current candle is incomplete and excluded from the confirmed classification", color = Yellow, fontSize = 9.sp)
        Spacer(Modifier.height(6.dp))
        a.reasons.take(6).forEach { Text("• $it", color = TextSecondary, fontSize = 9.sp, lineHeight = 13.sp) }
        if (a.missingTimeframes.isNotEmpty()) Text("Missing: ${a.missingTimeframes.joinToString(", ")}", color = TextSecondary, fontSize = 9.sp)
    }
}

@Composable
fun MiniMetric(label: String, value: Double?, modifier: Modifier = Modifier) {
    Column(modifier.background(Bg, RoundedCornerShape(6.dp)).padding(6.dp)) {
        Text(label, color = TextSecondary, fontSize = 8.sp)
        Text(value?.let { pct(it) } ?: "—", color = TextPrimary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun ResearchSection(symbol: String, period: ResearchPeriod, onPeriod: (ResearchPeriod) -> Unit, state: ResearchUiState?) {
    Column(Modifier.fillMaxWidth().background(Surface, RoundedCornerShape(12.dp)).padding(14.dp)) {
        Text("HISTORICAL RESEARCH · $symbol", color = TextSecondary, fontSize = 9.sp)
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ResearchTab("14D", period == ResearchPeriod.D14) { onPeriod(ResearchPeriod.D14) }
            ResearchTab("30D", period == ResearchPeriod.D30) { onPeriod(ResearchPeriod.D30) }
        }
        Spacer(Modifier.height(8.dp))
        when {
            state == null || state.loading -> Text("Loading Alpaca SIP history…", color = TextSecondary, fontSize = 11.sp)
            state.error != null -> Text(state.error, color = Yellow, fontSize = 11.sp)
            state.research == null -> Text("No research data", color = TextSecondary, fontSize = 11.sp)
            else -> ResearchBody(state.research)
        }
    }
}

@Composable
fun ResearchTab(label: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        label,
        color = if (selected) Bg else TextPrimary,
        fontSize = 12.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.clip(RoundedCornerShape(6.dp))
            .background(if (selected) Green else Divider)
            .clickable { onClick() }.padding(horizontal = 16.dp, vertical = 7.dp),
    )
}

@Composable
fun ResearchBody(r: HistoricalResearch) {
    Text("${r.period.label} · ${r.actualRange} · ${r.sampleLabel}", color = TextSecondary, fontSize = 10.sp)
    Text("${r.feedLabel} · ${r.barsUsed} bars", color = TextSecondary, fontSize = 9.sp)
    if (r.insufficientSample) Text("INSUFFICIENT SAMPLE — no gaps filled", color = Yellow, fontSize = 9.sp)
    Spacer(Modifier.height(8.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        MiniValue("Volatility", r.historicalVolatilityPercent?.let { String.format(Locale.US, "%.1f%%", it) } ?: "—", Modifier.weight(1f))
        MiniValue("Avg range", r.averageDailyRangePercent?.let { String.format(Locale.US, "%.2f%%", it) } ?: "—", Modifier.weight(1f))
        MiniValue("Reversals", r.reversalFrequencyPercent?.let { String.format(Locale.US, "%.0f%%", it) } ?: "—", Modifier.weight(1f))
    }
    Spacer(Modifier.height(6.dp))
    Text("Avg up ${r.averageUpMovePercent?.let { pct(it) } ?: "—"} · Avg down ${r.averageDownMovePercent?.let { pct(it) } ?: "—"}", color = TextSecondary, fontSize = 10.sp)
    Text("Max up ${r.maximumUpMovePercent?.let { pct(it) } ?: "—"} · Max down ${r.maximumDownMovePercent?.let { pct(it) } ?: "—"}", color = TextSecondary, fontSize = 10.sp)
    Text("Avg absolute 30m ${r.averageAbsoluteMovePercent?.let { String.format(Locale.US, "%.2f%%", it) } ?: "—"} · ${r.reversalSessions}/${r.reversalSampleSessions} reversal sessions", color = TextSecondary, fontSize = 10.sp)
    Text("Support ${r.support?.let { f2(it) } ?: "—"} · Resistance ${r.resistance?.let { f2(it) } ?: "—"}", color = TextSecondary, fontSize = 10.sp)
    Spacer(Modifier.height(4.dp))
    Text("Descriptive statistics only; not a forecast or price target. No options instructions.", color = TextSecondary, fontSize = 9.sp)
}

@Composable
fun MiniValue(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier.background(Bg, RoundedCornerShape(6.dp)).padding(6.dp)) {
        Text(label, color = TextSecondary, fontSize = 8.sp)
        Text(value, color = TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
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
