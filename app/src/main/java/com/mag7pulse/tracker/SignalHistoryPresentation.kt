package com.mag7pulse.tracker

/** Presentation rules for the per-ticker and global signal history. */
object SignalHistoryPresentation {
    const val LIMIT = 5
    const val EMPTY_MESSAGE = "No recorded signal changes yet."

    fun lastForSymbol(
        events: List<SignalChangeEvent>,
        symbol: String,
        limit: Int = LIMIT,
    ): List<SignalChangeEvent> =
        events.asSequence()
            .filter { it.symbol == symbol }
            .sortedByDescending { it.timestampMillis }
            .take(limit)
            .toList()

    fun priceText(event: SignalChangeEvent): String =
        event.price?.takeIf { it.isFinite() && it > 0.0 }?.let { "$" + f2(it) } ?: "—"

    fun transitionText(event: SignalChangeEvent): String =
        "${event.previous.name} → ${event.current.name}"

    fun sourceText(event: SignalChangeEvent): String =
        event.provider

    fun qualityText(event: SignalChangeEvent): String =
        listOfNotNull(event.quality.takeIf { it.isNotBlank() }, event.freshness?.takeIf { it.isNotBlank() })
            .joinToString(" · ")
            .ifBlank { "UNKNOWN" }
}
