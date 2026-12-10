package com.mag7pulse.tracker

import com.mag7pulse.tracker.analysis.SignalAnalysis

/** Human-readable explanations built from actual decision diagnostics. */
object WaitExplanation {
    fun short(q: Quote): String? {
        if (q.signal != Signal.WAIT) return null
        q.freshness?.let {
            if (it.state == FreshnessState.STALE) return "Stale quote"
            if (it.state == FreshnessState.UNAVAILABLE) return "Quote timestamp unavailable"
        }
        val a = q.analysis ?: return "Data unavailable"
        val d = a.decisionDiagnostics ?: return "Conditions not met"
        if (d.candidate == "NONE") return "Inside prior-day range"
        val failed = d.failedChecks
        if (failed.isEmpty()) return "Conditions not met"
        return when {
            failed.any { it.id == "volume" } -> "Volume weak"
            failed.any { it.id == "confidence" } -> "Confidence below 55"
            failed.any { it.id == "distance" } -> "Too close to level"
            failed.any { it.id == "daily_trend" } -> "Daily trend opposes"
            failed.any { it.id == "regime" } -> "High volatility"
            failed.any { it.id == "momentum" } -> "Momentum not confirmed"
            failed.any { it.id == "bearish_score" || it.id == "bullish_score" } -> "Score below 58"
            failed.any { it.id == "score_difference" } -> "Bull/bear gap below 12"
            failed.any { it.id == "hourly_trend" } -> "1-hour trend opposes"
            failed.any { it.id == "data_quality" } -> "Data quality below 55"
            else -> "Conditions not met"
        }
    }

    fun full(q: Quote): String {
        q.freshness?.let {
            if (it.state == FreshnessState.STALE || it.state == FreshnessState.UNAVAILABLE) {
                return it.reason
            }
        }
        val a = q.analysis ?: return "Daily analysis is unavailable."
        return full(a)
    }

    fun full(a: SignalAnalysis): String {
        if (a.signal != Signal.WAIT) return "${a.signal.name} conditions are satisfied."
        val d = a.decisionDiagnostics ?: return "Decision diagnostics are unavailable."
        if (d.candidate == "NONE") {
            return "Candidate: NONE. Price is inside the previous completed day's range; " +
                "non-breakout directional setups are disabled by policy."
        }
        val failed = d.failedChecks
        if (failed.isEmpty()) return "Candidate: ${d.candidate}. Conditions are not met."
        return "Candidate: ${d.candidate} (${d.basis}). WAIT because: " +
            failed.joinToString("; ") { it.detail } + "."
    }

    fun change(previous: Signal, current: Signal): String = when {
        previous == Signal.CALL && current == Signal.WAIT ->
            "Bullish conditions are no longer confirmed. Review market conditions."
        previous == Signal.PUT && current == Signal.WAIT ->
            "Bearish conditions are no longer confirmed. Review market conditions."
        previous == Signal.WAIT && current == Signal.CALL ->
            "Bullish breakout conditions are now confirmed. Review market conditions."
        previous == Signal.WAIT && current == Signal.PUT ->
            "Bearish breakdown conditions are now confirmed. Review market conditions."
        previous == Signal.CALL && current == Signal.PUT ->
            "The daily signal reversed from bullish to bearish. Review market conditions."
        previous == Signal.PUT && current == Signal.CALL ->
            "The daily signal reversed from bearish to bullish. Review market conditions."
        else -> "The daily signal changed. Review market conditions."
    }

    fun providerLabel(q: Quote): String = when (q.intradayProvider) {
        IntradayProvider.YAHOO ->
            if (q.intradayFallbackFrom != null) "Yahoo fallback — Alpaca unavailable"
            else "Yahoo — delayed"
        IntradayProvider.ALPACA_IEX -> "Alpaca IEX — partial-market real-time"
        IntradayProvider.NONE -> "Unavailable — ${q.intradayReason ?: "no intraday data"}"
    }

    fun qualityLabel(q: Quote): String =
        q.intradayQuality?.name ?: q.displayQuality.name

    fun ageLabel(millis: Long?): String {
        if (millis == null) return "age —"
        val seconds = millis / 1000
        return when {
            seconds < 60 -> "age ${seconds}s"
            seconds < 3600 -> "age ${seconds / 60}m"
            else -> "age ${seconds / 3600}h"
        }
    }
}
