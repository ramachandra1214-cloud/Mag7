package com.mag7pulse.tracker

import com.mag7pulse.tracker.analysis.HistoricalResearch
import com.mag7pulse.tracker.analysis.ResearchPeriod

data class ResearchUiState(
    val loading: Boolean = false,
    val research: HistoricalResearch? = null,
    val error: String? = null,
)

fun researchKey(symbol: String, period: ResearchPeriod): String = "$symbol:${period.name}"
