package com.mag7pulse.tracker

/** Freshness is assessed from the provider timestamp, never from the local fetch time. */
enum class FreshnessState { FRESH, DELAYED, STALE, UNAVAILABLE }

data class QuoteFreshness(
    val state: FreshnessState,
    val timestampMillis: Long?,
    val ageMillis: Long?,
    val thresholdMillis: Long,
    val session: TradingSession,
    val reason: String,
) {
    val isUsable: Boolean
        get() = state == FreshnessState.FRESH || state == FreshnessState.DELAYED
}

/**
 * Conservative quote-age policy. The regular threshold is deliberately kept
 * visible and configurable because Yahoo's quote delay is not guaranteed.
 */
data class FreshnessPolicy(
    val regularStaleAfterMillis: Long = 120_000L,
    val extendedStaleAfterMillis: Long = 5 * 60_000L,
) {
    fun assess(
        session: TradingSession,
        providerTimestampMillis: Long?,
        nowMillis: Long,
        providerDelayed: Boolean,
        source: String,
    ): QuoteFreshness {
        val threshold = if (session == TradingSession.REGULAR) {
            regularStaleAfterMillis
        } else {
            extendedStaleAfterMillis
        }
        if (providerTimestampMillis == null || providerTimestampMillis <= 0L) {
            return QuoteFreshness(
                state = FreshnessState.UNAVAILABLE,
                timestampMillis = null,
                ageMillis = null,
                thresholdMillis = threshold,
                session = session,
                reason = "$source provider timestamp is missing",
            )
        }
        val age = (nowMillis - providerTimestampMillis).coerceAtLeast(0L)
        val state = when {
            age > threshold -> FreshnessState.STALE
            providerDelayed -> FreshnessState.DELAYED
            else -> FreshnessState.FRESH
        }
        val reason = when (state) {
            FreshnessState.STALE ->
                "$source quote is stale: ${age / 1000}s old, threshold ${threshold / 1000}s"
            FreshnessState.DELAYED ->
                "$source quote is delayed: ${age / 1000}s old, threshold ${threshold / 1000}s"
            FreshnessState.FRESH ->
                "$source quote is fresh: ${age / 1000}s old, threshold ${threshold / 1000}s"
            FreshnessState.UNAVAILABLE ->
                "$source provider timestamp is missing"
        }
        return QuoteFreshness(state, providerTimestampMillis, age, threshold, session, reason)
    }

    companion object {
        val DEFAULT = FreshnessPolicy()
    }
}
