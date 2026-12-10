package com.mag7pulse.tracker

/** Compact home-page data. Explanations and history belong to the detail screen. */
data class HomeQuoteSummary(
    val symbol: String,
    val priceText: String,
    val signal: Signal,
    val source: String,
    val quality: String,
    val freshness: String,
)

fun Quote.homeSummary(): HomeQuoteSummary = HomeQuoteSummary(
    symbol = symbol,
    priceText = displayPrice?.let { "$" + f2(it) } ?: "—",
    signal = signal,
    source = displaySource,
    quality = display?.qualityLabel ?: displayQuality.name,
    freshness = freshness?.state?.name ?: displayQuality.name,
)

object AppNavigation {
    fun selectedQuote(quotes: List<Quote>, symbol: String?): Quote? =
        symbol?.let { selected -> quotes.firstOrNull { it.symbol == selected } }
}
