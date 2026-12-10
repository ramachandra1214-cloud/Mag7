package com.mag7pulse.tracker

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mag7pulse.tracker.alpaca.AlpacaUiState
import com.mag7pulse.tracker.alpaca.CredentialState
import com.mag7pulse.tracker.analysis.MarketRegime
import com.mag7pulse.tracker.analysis.SignalAnalysis

fun regimeLabel(r: MarketRegime): String = when (r) {
    MarketRegime.STRONG_UPTREND -> "Strong uptrend"
    MarketRegime.WEAK_UPTREND -> "Weak uptrend"
    MarketRegime.STRONG_DOWNTREND -> "Strong downtrend"
    MarketRegime.WEAK_DOWNTREND -> "Weak downtrend"
    MarketRegime.SIDEWAYS -> "Sideways / consolidating"
    MarketRegime.HIGH_VOLATILITY -> "High volatility / unstable"
    MarketRegime.UNKNOWN -> "Unknown"
}

fun statusColor(s: RefreshStatus) = when (s) {
    RefreshStatus.SUCCESS -> Green
    RefreshStatus.FAILED -> Red
    RefreshStatus.FETCHING -> Yellow
    RefreshStatus.PENDING -> TextSecondary
}

@Composable
fun AnalysisSection(a: SignalAnalysis?) {
    if (a == null) {
        Text("Analysis unavailable. Signal is WAIT.", color = TextSecondary, fontSize = 12.sp)
        return
    }
    Text("Analysis", color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
    Spacer(Modifier.height(8.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ScoreCard("Bullish", "%.0f".format(a.bullishScore), Green, Modifier.weight(1f))
        ScoreCard("Bearish", "%.0f".format(a.bearishScore), Red, Modifier.weight(1f))
        ScoreCard("Confidence", "%.0f".format(a.confidence), Yellow, Modifier.weight(1f))
    }
    Spacer(Modifier.height(10.dp))
    Text("Market regime: ${regimeLabel(a.regime)}", color = TextPrimary, fontSize = 12.sp)
    Text("Trend: ${a.trendDirection.name.lowercase().replaceFirstChar { it.uppercase() }}", color = TextSecondary, fontSize = 12.sp)
    Text("Momentum: ${a.momentumStatus.name.lowercase().replaceFirstChar { it.uppercase() }}", color = TextSecondary, fontSize = 12.sp)
    Text("Volume: ${a.volumeStatus.name.lowercase().replace('_', ' ')}", color = TextSecondary, fontSize = 12.sp)
    Text("Data quality: ${"%.0f".format(a.dataQualityScore)}/100", color = TextSecondary, fontSize = 12.sp)
    if (a.unavailableFactors.isNotEmpty()) {
        Text("Unavailable factors: ${a.unavailableFactors.joinToString(", ")}", color = TextSecondary, fontSize = 11.sp)
    }
    Spacer(Modifier.height(12.dp))
    if (a.reasonsFor.isNotEmpty()) {
        Text("Supporting evidence", color = Green, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        a.reasonsFor.forEach { Text("• $it", color = TextSecondary, fontSize = 11.sp, lineHeight = 16.sp) }
        Spacer(Modifier.height(8.dp))
    }
    if (a.reasonsAgainst.isNotEmpty()) {
        Text("Reasons for caution / WAIT", color = Yellow, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        a.reasonsAgainst.forEach { Text("• $it", color = TextSecondary, fontSize = 11.sp, lineHeight = 16.sp) }
        Spacer(Modifier.height(8.dp))
    }
    val dd = a.decisionDiagnostics
    if (dd != null) {
        Spacer(Modifier.height(12.dp))
        Text("Decision diagnostics", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Text("Candidate: ${dd.candidate} • basis: ${dd.basis} • failed checks: ${dd.failedChecks.size}", color = TextSecondary, fontSize = 11.sp)
        dd.checks.forEach { c ->
            Text(
                "${if (c.passed) "✓" else "✕"} ${c.label}: ${c.detail}",
                color = if (c.passed) TextSecondary else Yellow,
                fontSize = 10.sp, lineHeight = 14.sp,
            )
        }
        Spacer(Modifier.height(8.dp))
        Text("Applied thresholds", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        dd.appliedThresholds.forEach { Text("• $it", color = TextSecondary, fontSize = 10.sp) }
    }
    Spacer(Modifier.height(12.dp))
    Text("Factor scores (bullish / bearish)", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    a.factorScores.forEach { f ->
        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(f.name, color = TextSecondary, fontSize = 11.sp)
            Text(
                if (f.available) "${"%.0f".format(f.bullish)} / ${"%.0f".format(f.bearish)}" else "unavailable",
                color = if (f.available) TextPrimary else TextSecondary,
                fontSize = 11.sp,
            )
        }
    }
}

@Composable
fun ScoreCard(label: String, value: String, color: Color, modifier: Modifier = Modifier) {
    Column(modifier.background(Surface, RoundedCornerShape(10.dp)).padding(12.dp)) {
        Text(label, color = TextSecondary, fontSize = 9.sp)
        Text(value, color = color, fontSize = 22.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun DiagnosticsScreen(
    diag: RefreshDiagnostics,
    logs: List<LogEntry>,
    quotes: List<Quote>,
    alpaca: AlpacaUiState,
    onBack: () -> Unit,
) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding()
            .padding(horizontal = 20.dp, vertical = 14.dp),
    ) {
        Text("‹ Back", color = Green, fontSize = 14.sp, modifier = Modifier.clickable { onBack() }.padding(vertical = 4.dp))
        Text("Mag Pulse · Diagnostics", color = TextPrimary, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Text("Actual refresh process state · v1.6.2", color = TextSecondary, fontSize = 11.sp)
        Spacer(Modifier.height(14.dp))
        Column(Modifier.fillMaxWidth().background(Surface, RoundedCornerShape(10.dp)).padding(14.dp)) {
            Text(
                if (diag.isRefreshing) "Refresh running" else "Refresh idle",
                color = if (diag.isRefreshing) Yellow else Green,
                fontSize = 13.sp, fontWeight = FontWeight.Bold,
            )
            val latest = when {
                diag.isRefreshing -> "in progress"
                diag.startedAtMillis == null -> "not started"
                diag.failedTickers > 0 -> "partial failure"
                diag.successfulTickers == diag.totalTickers -> "success"
                else -> "incomplete"
            }
            Text("Latest refresh: $latest", color = TextSecondary, fontSize = 11.sp)
            if (quotes.none { it.refreshAttempted }) {
                Text("No refresh attempt has completed yet. Showing initial loading placeholders.", color = Yellow, fontSize = 11.sp)
            }
            Text("Auto-refresh: ${if (diag.autoRefreshActive) "active (30s foreground)" else "inactive"}", color = TextSecondary, fontSize = 11.sp)
            Text("Background WorkManager: minimum 15-minute periodic checks; not 30-second background updates.", color = TextSecondary, fontSize = 10.sp)
            Text("Started: ${diag.startedAtMillis?.let(::fullTime) ?: "—"}", color = TextSecondary, fontSize = 11.sp)
            Text("Finished: ${diag.finishedAtMillis?.let(::fullTime) ?: "—"}", color = TextSecondary, fontSize = 11.sp)
            Text("Duration: ${diag.durationMs?.let { "$it ms" } ?: "—"}", color = TextSecondary, fontSize = 11.sp)
            Text("Tickers: ${diag.successfulTickers} success, ${diag.failedTickers} failed, ${diag.totalTickers} total", color = TextSecondary, fontSize = 11.sp)
            Text("Last successful refresh: ${diag.lastSuccessMillis?.let(::fullTime) ?: "—"}", color = TextSecondary, fontSize = 11.sp)
            diag.lastError?.let { Text("Last error: $it", color = Red, fontSize = 11.sp) }
        }
        Spacer(Modifier.height(14.dp))
        AlpacaDiagnostics(alpaca)
        Spacer(Modifier.height(14.dp))
        Text("Tickers", color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        TICKERS.forEach { t ->
            val d = diag.tickers[t.symbol] ?: TickerDiagnostics(t.symbol)
            Column(Modifier.fillMaxWidth().padding(vertical = 7.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(t.symbol, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Text(d.status.name, color = statusColor(d.status), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                Text("Duration: ${d.durationMs?.let { "$it ms" } ?: "—"}", color = TextSecondary, fontSize = 10.sp)
                Text("Regular: ${d.providerRegular ?: "—"} • provider ts ${d.regularProviderTimestampMillis?.let(::fullTime) ?: "—"}", color = TextSecondary, fontSize = 10.sp)
                val q = quotes.firstOrNull { it.symbol == t.symbol }
                q?.let {
                    Text(
                        "Price: ${it.displayPrice?.let { p -> "$" + f2(p) } ?: "—"} • " +
                            "source ${it.displaySource} • quality ${it.displayQuality.name}",
                        color = if (it.displayPrice == null) Red else TextSecondary,
                        fontSize = 10.sp,
                    )
                    if (it.refreshError != null) {
                        Text(
                            "Latest refresh failed: ${it.refreshError}" +
                                if (it.displayPrice != null) " (showing last valid quote)" else "",
                            color = Yellow, fontSize = 10.sp,
                        )
                    }
                    Text(
                        "Freshness: ${it.freshness?.state ?: "—"} • ${WaitExplanation.ageLabel(it.freshness?.ageMillis)}",
                        color = if (it.freshness?.isUsable == true) TextSecondary else Yellow,
                        fontSize = 10.sp,
                    )
                    Text(
                        "Intraday: ${WaitExplanation.providerLabel(it)} • ${it.intradayQuality?.name ?: "—"}",
                        color = if (it.intradayProvider == IntradayProvider.NONE) Yellow else TextSecondary,
                        fontSize = 10.sp,
                    )
                }
                Text("Extended: ${d.providerExtended ?: "—"} • provider ts ${d.extendedProviderTimestampMillis?.let(::fullTime) ?: "—"}", color = TextSecondary, fontSize = 10.sp)
                Text("Last regular success: ${d.lastRegularSuccessMillis?.let(::fullTime) ?: "—"}", color = TextSecondary, fontSize = 10.sp)
                Text("Last extended success: ${d.lastExtendedSuccessMillis?.let(::fullTime) ?: "—"}", color = TextSecondary, fontSize = 10.sp)
                if (d.lastError != null) {
                    Text("Error [${d.lastErrorCategory ?: "?"}]: ${d.lastError}", color = Red, fontSize = 10.sp)
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Divider))
        }
        Spacer(Modifier.height(14.dp))
        Text("Signal decision diagnostics", color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        Text("Candidate and failed policy checks from the latest analysis", color = TextSecondary, fontSize = 10.sp)
        quotes.forEach { q ->
            val dd = q.analysis?.decisionDiagnostics
            Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(q.symbol, color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Text(q.signal.name, color = sigColor(q.signal), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                if (dd == null) {
                    Text("Decision diagnostics unavailable", color = TextSecondary, fontSize = 10.sp)
                } else {
                    Text("Candidate ${dd.candidate} • basis ${dd.basis} • failed ${dd.failedChecks.size}", color = TextSecondary, fontSize = 10.sp)
                    if (dd.failedChecks.isEmpty()) {
                        Text("All policy checks passed", color = Green, fontSize = 10.sp)
                    } else {
                        dd.failedChecks.forEach { c ->
                            Text("✕ ${c.label}: ${c.detail}", color = Yellow, fontSize = 10.sp, lineHeight = 14.sp)
                        }
                    }
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Divider))
        }
        quotes.firstOrNull()?.analysis?.decisionDiagnostics?.appliedThresholds?.let { thresholds ->
            Spacer(Modifier.height(8.dp))
            Text("Applied thresholds (current policy)", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            thresholds.forEach { Text("• $it", color = TextSecondary, fontSize = 10.sp) }
        }
        Spacer(Modifier.height(14.dp))
        Text("Recent structured log", color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        logs.takeLast(25).reversed().forEach { e ->
            Text(
                "${hm(e.timestampMillis)} ${e.category.name}${e.symbol?.let { " [$it]" } ?: ""}: ${e.message}",
                color = TextSecondary, fontSize = 10.sp, lineHeight = 14.sp,
            )
        }
        Spacer(Modifier.height(20.dp))
    }
}


@Composable
fun AlpacaDiagnostics(a: AlpacaUiState) {
    Column(Modifier.fillMaxWidth().background(Surface, RoundedCornerShape(10.dp)).padding(14.dp)) {
        Text("Alpaca market data", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Text(
            "Credential: ${a.credentialState.name.replace('_', ' ')}" +
                (a.keyHint?.let { " ($it)" } ?: ""),
            color = when (a.credentialState) {
                CredentialState.VALID -> Green
                CredentialState.INVALID, CredentialState.ERROR -> Red
                else -> TextSecondary
            },
            fontSize = 11.sp,
        )
        Text("Feed: ${a.feedStatus}", color = TextSecondary, fontSize = 10.sp)
        Text("IEX: partial-market real-time · SIP: consolidated, delayed at least 15 minutes", color = TextSecondary, fontSize = 10.sp)
        Text("Last verification: ${a.lastVerifiedMillis?.let(::fullTime) ?: "—"}", color = TextSecondary, fontSize = 10.sp)
        if (a.verification.isNotEmpty()) {
            val verified = a.verification.values.count { it.verified }
            Text("Independent symbols verified: $verified/${a.verification.size}", color = if (verified == a.verification.size) Green else Yellow, fontSize = 10.sp)
            a.verification.values.sortedBy { it.symbol }.forEach { v ->
                Text(
                    "${v.symbol}: ${if (v.verified) "IEX ${v.bars} bars" else "unavailable"} — ${v.message}",
                    color = if (v.verified) TextSecondary else Yellow,
                    fontSize = 9.sp,
                )
            }
        }
    }
}
