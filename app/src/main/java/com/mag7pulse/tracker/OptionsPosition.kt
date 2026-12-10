package com.mag7pulse.tracker

import java.time.LocalDate

/**
 * Read-only reference model for a future options-position monitor. v1.6 has no
 * brokerage client, account access, order endpoint or execution path.
 */
data class OptionsContractReference(
    val contractSymbol: String,
    val type: Signal,
    val expiration: LocalDate,
    val strike: Double,
    val premium: Double? = null,
    val impliedVolatility: Double? = null,
    val timeDecay: Double? = null,
    val bidAskSpread: Double? = null,
    val contractValue: Double? = null,
)

/** No implementation may place, modify or execute an order. */
interface OptionsPositionMonitor {
    fun review(contract: OptionsContractReference, dailySignal: Signal): OptionsReview
}

data class OptionsReview(
    val contract: OptionsContractReference,
    val dailySignal: Signal,
    val note: String,
)
