package com.mag7pulse.tracker

enum class HomeDataState { INITIAL_LOADING, OK, STALE, PARTIAL_FAILURE, MOCK_FALLBACK, NO_DATA }

enum class HomeOverallState { LOADING, WAITING, ALL_FAILED, MOCK_FALLBACK, PARTIAL_FAILURE, STALE, OK }

fun homeOverallState(quotes: List<Quote>, isRefreshing: Boolean): HomeOverallState {
    val attempted = quotes.any { it.refreshAttempted }
    return when {
        quotes.isEmpty() || (!attempted && isRefreshing) -> HomeOverallState.LOADING
        !attempted -> HomeOverallState.WAITING
        quotes.all { it.displayPrice == null } -> HomeOverallState.ALL_FAILED
        quotes.all { it.displayQuality == DataQuality.MOCK } -> HomeOverallState.MOCK_FALLBACK
        quotes.any { it.refreshError != null } -> HomeOverallState.PARTIAL_FAILURE
        quotes.any { it.displayPrice != null && it.freshness?.state == FreshnessState.STALE } ->
            HomeOverallState.STALE
        else -> HomeOverallState.OK
    }
}

/** Compact home-page data. Explanations and history belong to the detail screen. */
data class HomeQuoteSummary(
    val symbol: String,
    val priceText: String,
    val signal: Signal,
    val source: String,
    val quality: String,
    val freshness: String,
    val ageText: String,
    val supportText: String,
    val resistanceText: String,
    val extendedText: String?,
    val refreshError: String?,
    val state: HomeDataState,
)

fun Quote.homeDataState(): HomeDataState = when {
    isInitialLoading -> HomeDataState.INITIAL_LOADING
    displayPrice == null -> HomeDataState.NO_DATA
    displayQuality == DataQuality.MOCK -> HomeDataState.MOCK_FALLBACK
    refreshError != null -> HomeDataState.PARTIAL_FAILURE
    freshness?.state == FreshnessState.STALE ||
        freshness?.state == FreshnessState.UNAVAILABLE -> HomeDataState.STALE
    else -> HomeDataState.OK
}

fun Quote.homeSummary(): HomeQuoteSummary = HomeQuoteSummary(
    symbol = symbol,
    priceText = displayPrice?.let { "$" + f2(it) } ?: "—",
    signal = signal,
    source = displaySource,
    quality = display?.qualityLabel ?: displayQuality.name,
    freshness = freshness?.state?.name ?: displayQuality.name,
    ageText = WaitExplanation.ageLabel(freshness?.ageMillis),
    supportText = if (support.isFinite() && support > 0.0) "$" + f2(support) else "—",
    resistanceText = if (resistance.isFinite() && resistance > 0.0) "$" + f2(resistance) else "—",
    extendedText = extendedLine(this),
    refreshError = refreshError,
    state = homeDataState(),
)

object AppNavigation {
    fun selectedQuote(quotes: List<Quote>, symbol: String?): Quote? =
        symbol?.let { selected -> quotes.firstOrNull { it.symbol == selected } }
}
