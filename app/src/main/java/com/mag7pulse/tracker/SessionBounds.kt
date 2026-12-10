package com.mag7pulse.tracker

import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

data class SessionBounds(val openMillis: Long, val closeMillis: Long) {
    val isValid: Boolean get() = openMillis > 0L && closeMillis > openMillis
}

object MarketSession {
    private val NY: ZoneId = ZoneId.of("America/New_York")

    fun bounds(nowMillis: Long): SessionBounds {
        val dateTime = Instant.ofEpochMilli(nowMillis).atZone(NY)
        val date = dateTime.toLocalDate()
        val open = ZonedDateTime.of(date, LocalTime.of(9, 30), NY).toInstant().toEpochMilli()
        val close = ZonedDateTime.of(date, ExchangeCalendar.regularClose(date), NY).toInstant().toEpochMilli()
        return SessionBounds(open, close)
    }
}
