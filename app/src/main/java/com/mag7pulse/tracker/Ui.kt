package com.mag7pulse.tracker

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import com.mag7pulse.tracker.alpaca.AlpacaUiState
import com.mag7pulse.tracker.alpaca.CredentialState
import com.mag7pulse.tracker.analysis.HistoricalResearch
import com.mag7pulse.tracker.analysis.IntradayAnalysis
import com.mag7pulse.tracker.analysis.ReferenceLevel
import com.mag7pulse.tracker.analysis.ReferenceLevelStatus
import com.mag7pulse.tracker.analysis.ResearchPeriod
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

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
fun etTime(ms: Long) = SimpleDateFormat("h:mm:ss a", Locale.US).apply {
    timeZone = TimeZone.getTimeZone("America/New_York")
}.format(Date(ms))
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
    val signalHistory by vm.signalHistory.collectAsStateWithLifecycle()
    val signalChangeNotifications by vm.signalChangeNotifications.collectAsStateWithLifecycle()
    val watchlist by vm.watchlist.collectAsStateWithLifecycle()
    var selected by remember { mutableStateOf<String?>(null) }
    var showAddTicker by remember { mutableStateOf(false) }
    var showDiagnostics by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var showSignalHistory by remember { mutableStateOf(false) }
    BackHandler(selected != null || showDiagnostics || showSettings || showSignalHistory || showAddTicker) {
        when {
            showAddTicker -> showAddTicker = false
            showSignalHistory -> showSignalHistory = false
            showSettings -> showSettings = false
            showDiagnostics -> showDiagnostics = false
            else -> selected = null
        }
    }
    val selectedQuote = AppNavigation.selectedQuote(quotes, selected)
    Box(Modifier.fillMaxSize().background(Bg)) {
        when {
            showAddTicker -> AddTickerScreen(
                onAdd = vm::addTicker,
                onBack = { showAddTicker = false },
            )
            showSignalHistory -> SignalHistoryScreen(
                events = signalHistory,
                onClear = vm::clearSignalHistory,
                onBack = { showSignalHistory = false },
            )
            showSettings -> AlpacaSettingsScreen(
                state = alpaca,
                signalChangeNotifications = signalChangeNotifications,
                signalHistoryCount = signalHistory.size,
                onSignalChangeNotificationsChanged = vm::setSignalChangeNotifications,
                onOpenSignalHistory = { showSignalHistory = true },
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
                signalHistory = signalHistory,
                onLoadResearch = vm::loadResearch,
                onBack = { selected = null },
            )
            else -> MainScreen(
                quotes, refresh, alpaca,
                vm::refreshNow,
                { selected = it },
                { showDiagnostics = true },
                { showSettings = true },
                vm::moveTicker,
                vm::resetTickerOrder,
                watchlist.size,
                { showAddTicker = true },
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MainScreen(
    quotes: List<Quote>,
    refresh: RefreshState,
    alpaca: AlpacaUiState,
    onRefresh: () -> Unit,
    onSelect: (String) -> Unit,
    onDiagnostics: () -> Unit,
    onSettings: () -> Unit,
    onMove: (Int, Int) -> Unit,
    onResetOrder: () -> Unit,
    watchlistCount: Int,
    onAddTicker: () -> Unit,
) {
    var dragSymbol by remember { mutableStateOf<String?>(null) }
    var dragStartIndex by remember { mutableIntStateOf(-1) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    var dragJustFinished by remember { mutableStateOf(false) }
    LaunchedEffect(dragJustFinished) {
        if (dragJustFinished) {
            delay(250)
            dragJustFinished = false
        }
    }
    val rowHeightPx = with(LocalDensity.current) { 92.dp.toPx() }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        MainHeader(alpaca, refresh, onRefresh, onDiagnostics, onSettings, watchlistCount, onAddTicker)
        ColumnHeader()
        OrderHint(onResetOrder)
        HomeStateBanner(quotes, refresh)
        if (quotes.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Green, strokeWidth = 2.dp, modifier = Modifier.size(26.dp))
            }
        } else {
            LazyColumn(Modifier.weight(1f)) {
                itemsIndexed(quotes, key = { _, q -> q.symbol }) { index, q ->
                    val dragging = dragSymbol == q.symbol
                    QuoteRow(
                        q = q,
                        modifier = Modifier
                            .animateItemPlacement()
                            .zIndex(if (dragging) 1f else 0f)
                            .graphicsLayer { translationY = if (dragging) dragOffset else 0f }
                            .background(if (dragging) Surface else Color.Transparent)
                            .pointerInput(q.symbol, quotes.size) {
                                detectDragGesturesAfterLongPress(
                                    onDragStart = {
                                        dragSymbol = q.symbol
                                        dragStartIndex = index
                                        dragOffset = 0f
                                        dragJustFinished = false
                                    },
                                    onDrag = { change, amount ->
                                        change.consume()
                                        dragOffset += amount.y
                                    },
                                    onDragEnd = {
                                        val target = (dragStartIndex + (dragOffset / rowHeightPx).roundToInt())
                                            .coerceIn(0, quotes.lastIndex)
                                        if (target != dragStartIndex) onMove(dragStartIndex, target)
                                        dragSymbol = null
                                        dragStartIndex = -1
                                        dragOffset = 0f
                                        dragJustFinished = true
                                    },
                                    onDragCancel = {
                                        dragSymbol = null
                                        dragStartIndex = -1
                                        dragOffset = 0f
                                        dragJustFinished = true
                                    },
                                )
                            },
                        onClick = { if (!dragJustFinished && dragSymbol == null) onSelect(q.symbol) },
                    )
                    Box(Modifier.fillMaxWidth().height(1.dp).background(Divider))
                }
            }
        }
        RefreshFooter(refresh, onRefresh)
    }
}

@Composable
fun OrderHint(onResetOrder: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("HOLD + DRAG TO REORDER", color = TextSecondary, fontSize = 8.sp)
        Spacer(Modifier.weight(1f))
        Text(
            "RESET ORDER",
            color = Green,
            fontSize = 8.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.clip(RoundedCornerShape(4.dp)).clickable { onResetOrder() }.padding(4.dp),
        )
    }
}

@Composable
fun MainHeader(
    alpaca: AlpacaUiState,
    refresh: RefreshState,
    onRefresh: () -> Unit,
    onDiagnostics: () -> Unit,
    onSettings: () -> Unit,
    watchlistCount: Int,
    onAddTicker: () -> Unit,
) {
    Box(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, top = 14.dp, bottom = 14.dp, end = 52.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(
                painter = painterResource(R.drawable.logo_mag_pulse),
                contentDescription = "Mag Pulse mark",
                modifier = Modifier.size(26.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text("Mag ", color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text("Pulse", color = Green, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            Text("$watchlistCount tickers", color = TextSecondary, fontSize = 9.sp, maxLines = 1, softWrap = false)
            HeaderRefreshIcon(refresh, onRefresh)
            Spacer(Modifier.width(4.dp))
            val alpacaLabel = alpacaStatusLabel(alpaca.credentialState)
            Text(
                alpacaLabel.first,
                color = alpacaLabel.second,
                fontSize = 8.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.clip(RoundedCornerShape(5.dp)).clickable { onSettings() }.padding(4.dp),
            )
            Text(
                "⚙", color = TextSecondary, fontSize = 15.sp,
                modifier = Modifier.clip(CircleShape).clickable { onDiagnostics() }.padding(5.dp),
            )
        }
        Text(
            "+", color = Green, fontSize = 22.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 16.dp)
                .clip(CircleShape)
                .clickable { onAddTicker() }
                .padding(horizontal = 5.dp)
                .semantics { contentDescription = "Add ticker" },
        )
    }
}

fun alpacaStatusLabel(state: CredentialState): Pair<String, Color> = when (state) {
    CredentialState.VALID -> "ALPACA VALID" to Green
    CredentialState.VALIDATING -> "ALPACA VALIDATING" to Yellow
    CredentialState.INVALID -> "ALPACA INVALID" to Red
    CredentialState.ERROR -> "ALPACA ERROR" to Red
    CredentialState.CONFIGURED -> "ALPACA CONFIGURED" to Yellow
    CredentialState.NOT_CONFIGURED -> "ALPACA OFF" to Yellow
}

@Composable
fun ColumnHeader() {
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
        Text("TICKER", Modifier.weight(.19f), color = TextSecondary, fontSize = 9.sp)
        Text("PRICE", Modifier.weight(.37f), color = TextSecondary, fontSize = 9.sp)
        Text("SIGNAL", Modifier.weight(.14f), color = TextSecondary, fontSize = 9.sp, textAlign = TextAlign.Center)
        Text("S / R", Modifier.weight(.30f), color = TextSecondary, fontSize = 9.sp, textAlign = TextAlign.End)
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(Divider))
}

@Composable
fun HomeStateBanner(quotes: List<Quote>, refresh: RefreshState) {
    val failed = quotes.count { it.refreshError != null }
    val stale = quotes.count { it.displayPrice != null && it.freshness?.state == FreshnessState.STALE }
    val message = when (homeOverallState(quotes, refresh.isRefreshing)) {
        HomeOverallState.LOADING -> "Loading market data…" to Yellow
        HomeOverallState.WAITING -> "Waiting for first refresh…" to TextSecondary
        HomeOverallState.ALL_FAILED -> "No provider data. Latest refresh failed." to Red
        HomeOverallState.MOCK_FALLBACK -> "No provider data. Showing MOCK DATA fallback." to Yellow
        HomeOverallState.PARTIAL_FAILURE ->
            "$failed ticker(s) failed; showing last valid or MOCK DATA where available." to Yellow
        HomeOverallState.STALE ->
            "$stale stale quote(s); signals are WAIT until fresh data arrives." to Yellow
        HomeOverallState.OK -> null
    }
    message?.let { (text, color) ->
        Box(Modifier.fillMaxWidth().background(Surface).padding(horizontal = 14.dp, vertical = 5.dp)) {
            Text(text, color = color, fontSize = 10.sp, maxLines = 1)
        }
    }
}

@Composable
fun QuoteRow(q: Quote, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val summary = q.homeSummary()
    Row(
        modifier.fillMaxWidth().clickable { onClick() }.padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            summary.symbol, Modifier.weight(.19f), color = TextPrimary, fontSize = 13.sp,
            fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false,
        )
        Column(Modifier.weight(.37f)) {
            Text(summary.priceText, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Text(
                "${summary.source} · ${summary.quality} · ${summary.freshness} · ${summary.ageText}",
                color = if (summary.state == HomeDataState.NO_DATA) Red else TextSecondary,
                fontSize = 7.sp, maxLines = 1,
            )
            summary.extendedText?.let {
                Text(it, color = TextSecondary, fontSize = 7.sp, maxLines = 1)
            }
            when (summary.state) {
                HomeDataState.INITIAL_LOADING -> Text("LOADING", color = TextSecondary, fontSize = 7.sp)
                HomeDataState.NO_DATA -> Text("NO DATA", color = Red, fontSize = 7.sp)
                HomeDataState.PARTIAL_FAILURE -> Text("LAST REFRESH FAILED", color = Yellow, fontSize = 7.sp)
                HomeDataState.MOCK_FALLBACK -> Text("MOCK DATA FALLBACK", color = Yellow, fontSize = 7.sp)
                HomeDataState.STALE -> Text("STALE QUOTE", color = Yellow, fontSize = 7.sp)
                HomeDataState.OK -> Unit
            }
        }
        Box(Modifier.weight(.14f), contentAlignment = Alignment.Center) { SignalBadge(summary.signal) }
        Column(Modifier.weight(.30f), horizontalAlignment = Alignment.End) {
            Text("S ${summary.supportText}", color = Red.copy(alpha = .9f), fontSize = 9.sp, maxLines = 1)
            Text("R ${summary.resistanceText}", color = Green.copy(alpha = .9f), fontSize = 9.sp, maxLines = 1)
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
    Box(Modifier.background(c.copy(alpha = 0.18f), RoundedCornerShape(6.dp)).padding(horizontal = if (big) 16.dp else 5.dp, vertical = if (big) 7.dp else 4.dp)) {
        Text(
            s.name, color = c, fontSize = if (big) 18.sp else 9.sp,
            fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false,
        )
    }
}

@Composable
fun HeaderRefreshIcon(refresh: RefreshState, onRefresh: () -> Unit) {
    Box(
        Modifier.size(34.dp).clip(CircleShape)
            .clickable(enabled = !refresh.isRefreshing) { onRefresh() },
        contentAlignment = Alignment.Center,
    ) {
        if (refresh.isRefreshing) {
            CircularProgressIndicator(Modifier.size(20.dp), color = Green, strokeWidth = 2.dp)
        } else {
            Canvas(Modifier.size(20.dp)) {
                val stroke = 2.2.dp.toPx()
                drawArc(TextPrimary, -65f, 280f, false, style = Stroke(width = stroke, cap = StrokeCap.Round))
                val x = size.width * 0.82f
                val y = size.height * 0.18f
                drawLine(TextPrimary, Offset(x - 4.dp.toPx(), y), Offset(x, y), stroke, StrokeCap.Round)
                drawLine(TextPrimary, Offset(x, y), Offset(x, y + 5.dp.toPx()), stroke, StrokeCap.Round)
            }
        }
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
            Column {
                Text(if (refresh.lastSuccessMillis > 0L) "Updated ${hm(refresh.lastSuccessMillis)}" else "Updated —", color = TextSecondary, fontSize = 12.sp)
                refresh.lastError?.let { Text(it, color = Yellow, fontSize = 9.sp, maxLines = 1) }
            }
        }
    }
}

@Composable
fun DetailScreen(
    q: Quote,
    refresh: RefreshState,
    research: Map<String, ResearchUiState>,
    signalHistory: List<SignalChangeEvent>,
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
        q.intraday?.takeIf { it.isSignificantEvent }?.let {
            Spacer(Modifier.height(12.dp))
            IntradayAlertBanner(q, it)
        }
        Spacer(Modifier.height(12.dp))
        PriceChart(q)
        Spacer(Modifier.height(14.dp))
        Text("CURRENT SIGNAL", color = TextSecondary, fontSize = 9.sp)
        SignalBadge(q.signal, big = true)
        Text(
            "Daily ${q.signal.name} · quality ${q.display?.qualityLabel ?: q.displayQuality.name} · " +
                "source ${q.displaySource} · " +
                (q.displayTimestampMillis?.let { fullTime(it) } ?: "timestamp unavailable"),
            color = TextSecondary, fontSize = 10.sp,
        )
        q.refreshError?.let {
            val status = when {
                q.displayQuality == DataQuality.MOCK ->
                    "MOCK DATA fallback — no live provider quote. Provider error: $it."
                q.displayPrice == null ->
                    "No valid quote available: $it. No mock price is fabricated for this symbol."
                else ->
                    "Latest refresh failed: $it. Showing the last valid quote."
            }
            Text(status, color = Yellow, fontSize = 10.sp)
        }
        q.freshness?.let {
            Text(
                "${it.state.name} · ${WaitExplanation.ageLabel(it.ageMillis)} · " +
                    "provider ${q.displayTimestampMillis?.let { fullTime(it) } ?: "timestamp unavailable"}",
                color = if (it.isUsable) TextSecondary else Yellow,
                fontSize = 10.sp,
            )
        }
        if (q.signal == Signal.WAIT) {
            Text(WaitExplanation.full(q), color = Yellow, fontSize = 11.sp, lineHeight = 15.sp)
        }
        Spacer(Modifier.height(16.dp))
        TickerSignalHistorySection(
            symbol = q.symbol,
            events = SignalHistoryPresentation.lastForSymbol(signalHistory, q.symbol),
        )
        Spacer(Modifier.height(12.dp))
        DailyMetricsSection(q)
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ValueCard("Support", if (q.support > 0.0) "$" + f2(q.support) else "—", Red, Modifier.weight(1f))
            ValueCard("Resistance", if (q.resistance > 0.0) "$" + f2(q.resistance) else "—", Green, Modifier.weight(1f))
        }
        Text("Support = previous completed session low · Resistance = previous completed session high", color = TextSecondary, fontSize = 9.sp)
        Spacer(Modifier.height(10.dp))
        Text(updated?.let { "Last successful update ${fullTime(it)} · provider ${q.displaySource}" } ?: "Last successful update — · provider ${q.displaySource}", color = TextSecondary, fontSize = 11.sp)
        ExtendedHoursSection(q)
        Spacer(Modifier.height(18.dp))
        Text("DAILY SIGNAL & ANALYSIS", color = TextSecondary, fontSize = 9.sp)
        Text(
            "${q.signal.name} · ${q.distanceText} · confidence ${q.analysis?.confidence?.let { "%.0f".format(it) } ?: "—"}/100",
            color = sigColor(q.signal), fontSize = 11.sp, fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(6.dp))
        AnalysisSection(q.analysis)
        Spacer(Modifier.height(18.dp))
        IntradaySection(q)
        Spacer(Modifier.height(18.dp))
        ReferenceLevelsSection(q.referenceLevels)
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
fun TickerSignalHistorySection(symbol: String, events: List<SignalChangeEvent>) {
    Text("Last 5 Signal Changes", color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
    Text(
        "$symbol · recorded transitions only · newest first. The current signal is shown above.",
        color = TextSecondary, fontSize = 10.sp,
    )
    Spacer(Modifier.height(8.dp))
    if (events.isEmpty()) {
        Text(SignalHistoryPresentation.EMPTY_MESSAGE, color = TextSecondary, fontSize = 12.sp)
    } else {
        events.forEach { event ->
            SignalHistoryRow(event, showSymbol = false)
            Box(Modifier.fillMaxWidth().height(1.dp).background(Divider))
        }
    }
}

@Composable
fun SignalHistoryRow(event: SignalChangeEvent, showSymbol: Boolean) {
    Column(Modifier.fillMaxWidth().padding(vertical = 7.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                if (showSymbol) "${event.symbol} · ${fullTime(event.timestampMillis)}" else fullTime(event.timestampMillis),
                color = TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold,
            )
            Text(
                SignalHistoryPresentation.transitionText(event),
                color = sigColor(event.current), fontSize = 11.sp, fontWeight = FontWeight.Bold,
            )
        }
        Text(
            "Price ${SignalHistoryPresentation.priceText(event)} · " +
                "${SignalHistoryPresentation.sourceText(event)} · ${SignalHistoryPresentation.qualityText(event)}",
            color = TextSecondary, fontSize = 9.sp,
        )
        Text(event.explanation, color = TextSecondary, fontSize = 10.sp, lineHeight = 14.sp)
    }
}

@Composable
fun IntradayAlertBanner(q: Quote, a: IntradayAnalysis) {
    val color = when {
        a.falseBreakdown -> Yellow
        a.supportApproaching || a.supportRetest -> Yellow
        a.direction == com.mag7pulse.tracker.analysis.IntradayDirection.UP -> Green
        else -> Red
    }
    Column(
        Modifier.fillMaxWidth().background(color.copy(alpha = 0.12f), RoundedCornerShape(10.dp))
            .padding(12.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("INTRADAY ALERT · ${q.symbol}", color = color, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            Text("DAILY ${q.signal.name} UNCHANGED", color = TextSecondary, fontSize = 8.sp)
        }
        Text(a.dashboardLabel, color = color, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        val support = a.supportLevel?.let { "Support $${f2(it)} (${a.supportSource})" } ?: "Support unavailable"
        val actual = a.lastPrice?.let { "actual $${f2(it)}" } ?: "actual —"
        Text("$support · $actual · ${a.supportDistancePercent?.let { pct(it) } ?: "—"}",
            color = TextPrimary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        Text(
            "${a.usedTimeframe?.label ?: "—"} completed bars · " +
                "${a.supportBreakdownConfirmedAtMillis?.let { etTime(it) + " ET" } ?: a.lastCompletedBarMillis?.let { etTime(it) + " ET" } ?: "timestamp —"}",
            color = TextSecondary, fontSize = 9.sp,
        )
        Text(
            "Volume: ${a.volumeConfirmationLabel} · ${a.feedLabel}",
            color = if (a.volumeConfirmation == com.mag7pulse.tracker.analysis.IntradayVolumeConfirmation.CONFIRMED) Green else Yellow,
            fontSize = 9.sp,
        )
        if (a.supportBreakdownActive || a.falseBreakdown || a.supportRetest) {
            Text(
                if (a.falseBreakdown) {
                    "Recovered above support at ${a.supportRecoveryPrice?.let { "$${f2(it)}" } ?: "—"} · active breakdown cleared"
                } else if (a.supportRetest) {
                    "Broken support is being retested from below · breakdown remains active"
                } else {
                    "Confirmed by completed candles; watch for recovery above the level"
                },
                color = TextSecondary, fontSize = 9.sp,
            )
        }
    }
}
@Composable
fun IntradaySection(q: Quote) {
    val a = q.intraday
    Column(Modifier.fillMaxWidth().background(Surface, RoundedCornerShape(12.dp)).padding(14.dp)) {
        Text("INTRADAY INTELLIGENCE", color = TextSecondary, fontSize = 9.sp)
        Spacer(Modifier.height(5.dp))
        Text(
            "${WaitExplanation.providerLabel(q)} · ${q.intradayQuality?.name ?: "UNAVAILABLE"}" +
                (q.intradayFallbackFrom?.let { " · $it" } ?: ""),
            color = if (q.intradayProvider == IntradayProvider.NONE) Yellow else TextSecondary,
            fontSize = 10.sp,
        )
        if (a == null) {
            Text("Intraday data unavailable", color = Yellow, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Text(q.intradayReason ?: "Yahoo intraday data is not available for this ticker.", color = TextSecondary, fontSize = 10.sp)
            Text("The daily signal is unchanged.", color = TextSecondary, fontSize = 9.sp)
            return
        }
        if (a.classification == com.mag7pulse.tracker.analysis.IntradayClassification.INSUFFICIENT_DATA) {
            Text("INSUFFICIENT DATA", color = Yellow, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text("No completed, fresh candles are available. No intraday condition is confirmed.", color = TextSecondary, fontSize = 10.sp)
            a.reasons.firstOrNull()?.let { Text(it, color = TextSecondary, fontSize = 9.sp) }
            return
        }
        Text(a.dashboardLabel, color = when {
            a.falseBreakdown -> Yellow
            a.supportBreakdownActive -> Red
            a.direction == com.mag7pulse.tracker.analysis.IntradayDirection.UP -> Green
            a.direction == com.mag7pulse.tracker.analysis.IntradayDirection.DOWN -> Red
            else -> Yellow
        }, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Text("${a.directionLabel} · ${a.feedLabel}", color = TextSecondary, fontSize = 10.sp)
        if (a.flags.isNotEmpty()) Text(a.flagsLabel, color = Yellow, fontSize = 9.sp)
        if (a.supportLevel != null) {
            Spacer(Modifier.height(8.dp))
            Column(Modifier.fillMaxWidth().background(Bg, RoundedCornerShape(7.dp)).padding(9.dp)) {
                Text("SUPPORT BREAKDOWN MONITOR", color = TextSecondary, fontSize = 8.sp)
                Text(
                    "Support ${f2(a.supportLevel)} · ${a.supportSource}",
                    color = TextPrimary, fontSize = 10.sp, fontWeight = FontWeight.Bold,
                )
                Text(
                    "Actual ${a.lastPrice?.let { "$" + f2(it) } ?: "—"} · " +
                        "distance ${a.supportBreakdownPercent?.let { pct(it) } ?: "—"} · " +
                        "30m ${a.change30m?.let { pct(it) } ?: "—"}",
                    color = TextPrimary, fontSize = 10.sp,
                )
                when {
                    a.supportRetest -> Text(
                        "SUPPORT RETEST · broken support is being tested from below · breakdown remains active · " +
                            "${a.lastCompletedBarMillis?.let { etTime(it) } ?: "—"} ET · ${a.usedTimeframe?.label ?: "—"}",
                        color = Yellow, fontSize = 10.sp, fontWeight = FontWeight.Bold,
                    )
                    a.supportBreakdownActive -> Text(
                        "SUPPORT BREAKDOWN CONFIRMED · ${a.supportBreakdownConfirmedAtMillis?.let { etTime(it) } ?: "—"} ET · " +
                            "${a.usedTimeframe?.label ?: "—"} · ${a.feedLabel}",
                        color = Red, fontSize = 10.sp, fontWeight = FontWeight.Bold,
                    )
                    a.falseBreakdown -> Text(
                        "POSSIBLE FALSE BREAKDOWN · recovered ${a.supportRecoveryAtMillis?.let { etTime(it) } ?: "—"} ET " +
                            "at ${a.supportRecoveryPrice?.let { "$" + f2(it) } ?: "—"} " +
                            "(${a.supportRecoveryPercent?.let { pct(it) } ?: "—"} above support)",
                        color = Yellow, fontSize = 10.sp, fontWeight = FontWeight.Bold,
                    )
                    a.supportApproaching -> Text(
                        "SUPPORT APPROACHING · ${a.supportDistancePercent?.let { pct(it) } ?: "—"} above support · " +
                            "not yet confirmed as broken",
                        color = Yellow, fontSize = 10.sp, fontWeight = FontWeight.Bold,
                    )
                    else -> Text(
                        "No confirmed support breakdown. Last completed bar ${a.lastCompletedBarMillis?.let { etTime(it) } ?: "—"} ET.",
                        color = TextSecondary, fontSize = 10.sp,
                    )
                }
                if (a.downwardMomentum) {
                    Text(
                        "DOWNWARD MOMENTUM confirmed by completed ${a.usedTimeframe?.label ?: "—"} candles.",
                        color = Red, fontSize = 9.sp,
                    )
                }
                if (a.volumeConfirmation != com.mag7pulse.tracker.analysis.IntradayVolumeConfirmation.NOT_APPLICABLE) {
                    Text(
                        a.volumeConfirmationLabel,
                        color = if (a.volumeConfirmation == com.mag7pulse.tracker.analysis.IntradayVolumeConfirmation.CONFIRMED) Green else Yellow,
                        fontSize = 9.sp,
                    )
                }
                Text(
                    "First completed close below ${a.supportBreakdownAtMillis?.let { etTime(it) } ?: "—"} ET · " +
                        "confirmed ${a.supportBreakdownConfirmedAtMillis?.let { etTime(it) } ?: "—"} ET",
                    color = TextSecondary, fontSize = 8.sp,
                )
            }
        }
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
        Text("Directions: ${a.timeframeDirections.entries.joinToString(" · ") { "${it.key} ${it.value.name}" }.ifEmpty { "unavailable" }}", color = TextSecondary, fontSize = 9.sp)
        Text("EMA9 ${a.ema9?.let { f2(it) } ?: "—"} · EMA20 ${a.ema20?.let { f2(it) } ?: "—"} · MACD hist ${a.macdHistogram?.let { f2(it) } ?: "—"}", color = TextSecondary, fontSize = 10.sp)
        Text("RSI ${a.rsi?.let { f2(it) } ?: "—"} · VWAP ${a.sessionVwap?.let { f2(it) } ?: "—"} · RelVol ${a.relativeVolume?.let { String.format(Locale.US, "%.2fx", it) } ?: "—"}", color = TextSecondary, fontSize = 10.sp)
        Text("ATR ${a.atrPercent?.let { String.format(Locale.US, "%.2f%%", it) } ?: "—"} · Intraday high ${a.intradayHigh?.let { f2(it) } ?: "—"} · low ${a.intradayLow?.let { f2(it) } ?: "—"}", color = TextSecondary, fontSize = 10.sp)
        Text("Support ref ${a.support?.let { f2(it) } ?: "—"} · Resistance ref ${a.resistance?.let { f2(it) } ?: "—"}", color = TextSecondary, fontSize = 10.sp)
        Text("Breakout ${yesNo(a.breakout)} · Failed breakout ${yesNo(a.failedBreakout)} · Reversal ${yesNo(a.reversalDeveloping)}", color = TextSecondary, fontSize = 10.sp)
        Text("Completed ${a.completedBars} ${a.usedTimeframe?.label ?: "—"} bars · ${a.availableTimeframes.joinToString("/")} available", color = TextSecondary, fontSize = 9.sp)
        Text(
            "Confirmed using completed candles only · provider ${a.feedLabel} · bar ${a.lastCompletedBarMillis?.let { fullTime(it) } ?: "—"} · " +
                "retrieved ${fullTime(a.retrievalTimestampMillis)} · freshness ${a.freshnessMillis?.let { "${it / 1000}s" } ?: "—"}",
            color = TextSecondary, fontSize = 9.sp, lineHeight = 13.sp,
        )
        if (a.provisional) Text("PROVISIONAL — current candle is incomplete and excluded from the confirmed classification", color = Yellow, fontSize = 9.sp)
        Spacer(Modifier.height(6.dp))
        a.reasons.forEach { Text("• $it", color = TextSecondary, fontSize = 9.sp, lineHeight = 13.sp) }
        if (a.missingTimeframes.isNotEmpty()) Text("Missing: ${a.missingTimeframes.joinToString(", ")}", color = TextSecondary, fontSize = 9.sp)
    }
}

@Composable
fun yesNo(value: Boolean) = if (value) "yes" else "no"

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
    Text(
        "Sample: ${r.sessionsUsed}/${r.requestedSessions} sessions · ${r.barsUsed} completed bars · " +
            "first ${r.firstSession ?: "—"} · last ${r.lastSession ?: "—"}",
        color = TextSecondary, fontSize = 9.sp, lineHeight = 13.sp,
    )
    Text("${r.feedLabel} · retrieved ${fullTime(r.retrievalTimestampMillis)}", color = TextSecondary, fontSize = 9.sp)
    if (r.insufficientSample) Text("INSUFFICIENT SAMPLE — no gaps filled or extrapolated", color = Yellow, fontSize = 9.sp)
    Spacer(Modifier.height(8.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        MiniValue("Volatility", r.historicalVolatilityPercent?.let { String.format(Locale.US, "%.1f%%", it) } ?: "—", Modifier.weight(1f))
        MiniValue("Avg range", r.averageDailyRangePercent?.let { String.format(Locale.US, "%.2f%%", it) } ?: "—", Modifier.weight(1f))
        MiniValue("Reversals", r.reversalFrequencyPercent?.let { String.format(Locale.US, "%.0f%%", it) } ?: "—", Modifier.weight(1f))
    }
    Spacer(Modifier.height(6.dp))
    Text("Avg up ${r.averageUpMovePercent?.let { pct(it) } ?: "—"} · Avg down ${r.averageDownMovePercent?.let { pct(it) } ?: "—"}", color = TextSecondary, fontSize = 10.sp)
    Text("Max up ${r.maximumUpMovePercent?.let { pct(it) } ?: "—"} at ${r.maximumUpAtMillis?.let { fullTime(it) } ?: "—"}", color = TextSecondary, fontSize = 10.sp)
    Text("Max down ${r.maximumDownMovePercent?.let { pct(it) } ?: "—"} at ${r.maximumDownAtMillis?.let { fullTime(it) } ?: "—"}", color = TextSecondary, fontSize = 10.sp)
    Text("Avg absolute 30m ${r.averageAbsoluteMovePercent?.let { String.format(Locale.US, "%.2f%%", it) } ?: "—"} · ${r.reversalSessions}/${r.reversalSampleSessions} reversal sessions", color = TextSecondary, fontSize = 10.sp)
    Text("Support reference ${r.support?.let { f2(it) } ?: "—"} · Resistance reference ${r.resistance?.let { f2(it) } ?: "—"}", color = TextSecondary, fontSize = 10.sp)
    Spacer(Modifier.height(4.dp))
    r.reasons.forEach { Text("• $it", color = TextSecondary, fontSize = 9.sp, lineHeight = 13.sp) }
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
fun DailyMetricsSection(q: Quote) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        MiniValue("OPEN", q.open.takeIf { it > 0.0 }?.let { "$" + f2(it) } ?: "—", Modifier.weight(1f))
        MiniValue("DAY HIGH", q.dayHigh.takeIf { it > 0.0 }?.let { "$" + f2(it) } ?: "—", Modifier.weight(1f))
        MiniValue("DAY LOW", q.dayLow.takeIf { it > 0.0 }?.let { "$" + f2(it) } ?: "—", Modifier.weight(1f))
        MiniValue("PREV CLOSE", q.prevClose.takeIf { it > 0.0 }?.let { "$" + f2(it) } ?: "—", Modifier.weight(1f))
    }
}

@Composable
fun ExtendedHoursSection(q: Quote) {
    if (q.extendedSnapshots.isEmpty()) return
    Spacer(Modifier.height(10.dp))
    Column(Modifier.fillMaxWidth().background(Surface, RoundedCornerShape(10.dp)).padding(10.dp)) {
        Text("EXTENDED HOURS · VALID TIMESTAMPED PRICES ONLY", color = TextSecondary, fontSize = 8.sp)
        q.extendedSnapshots.forEach { s ->
            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(s.sessionLabel, color = TextSecondary, fontSize = 10.sp)
                Text(
                    (s.price?.let { "$" + f2(it) } ?: "—") +
                        (s.changePct?.let { " (" + pct(it) + ")" } ?: ""),
                    color = TextPrimary, fontSize = 10.sp, fontWeight = FontWeight.Bold,
                )
                Text(
                    "${s.timestampMillis?.let { hm(it) } ?: "—"} · ${s.source} · ${s.qualityLabel}",
                    color = TextSecondary, fontSize = 8.sp,
                )
            }
        }
        Text("Extended-hours prices never change the daily signal.", color = TextSecondary, fontSize = 8.sp)
    }
}

@Composable
fun ReferenceLevelsSection(levels: List<ReferenceLevel>) {
    Column(Modifier.fillMaxWidth().background(Surface, RoundedCornerShape(12.dp)).padding(12.dp)) {
        Text("HISTORICAL REFERENCE LEVELS", color = TextSecondary, fontSize = 9.sp)
        Text("Calculated context, not guaranteed bounce prices or forecasts.", color = TextSecondary, fontSize = 9.sp)
        if (levels.isEmpty()) {
            Text("Reference levels unavailable.", color = Yellow, fontSize = 11.sp)
            return
        }
        levels.take(10).forEach { level ->
            val color = when (level.status) {
                ReferenceLevelStatus.BROKEN -> Red
                ReferenceLevelStatus.RETESTED -> Yellow
                ReferenceLevelStatus.STALE -> TextSecondary
                ReferenceLevelStatus.CURRENT -> TextPrimary
            }
            Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("${level.kind.name.replace('_', ' ')} · $${f2(level.price)}", color = color, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    Text(level.status.name, color = color, fontSize = 9.sp)
                }
                Text("${level.method} · ${level.period}", color = TextSecondary, fontSize = 9.sp)
                Text(
                    "${level.source} · ${level.timestampMillis?.let { fullTime(it) } ?: "timestamp unavailable"} · ${level.detail}",
                    color = TextSecondary, fontSize = 8.sp, lineHeight = 12.sp,
                )
            }
        }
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
