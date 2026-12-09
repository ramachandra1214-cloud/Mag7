package com.mag7pulse.tracker

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/** US equity session windows in the exchange timezone. */
object SessionClock {
    val NEW_YORK: ZoneId = ZoneId.of("America/New_York")

    private val preOpen = LocalTime.of(4, 0)
    private val regularOpen = LocalTime.of(9, 30)
    private val regularClose = LocalTime.of(16, 0)
    private val afterClose = LocalTime.of(20, 0)
    private val overnightClose = LocalTime.of(4, 0)

    fun sessionAt(now: Instant, zone: ZoneId = NEW_YORK): TradingSession {
        val z = now.atZone(zone)
        val t = z.toLocalTime()
        val day = z.dayOfWeek
        // No regular/pre/after sessions on Saturday or Sunday before the
        // Sunday-evening overnight open.
        if (day == DayOfWeek.SATURDAY) return TradingSession.CLOSED
        if (day == DayOfWeek.SUNDAY && t < afterClose) return TradingSession.CLOSED
        return when {
            t >= preOpen && t < regularOpen -> TradingSession.PRE_MARKET
            t >= regularOpen && t < regularClose -> TradingSession.REGULAR
            t >= regularClose && t < afterClose -> TradingSession.AFTER_HOURS
            t >= afterClose -> if (day in setOf(
                    DayOfWeek.SUNDAY,
                    DayOfWeek.MONDAY,
                    DayOfWeek.TUESDAY,
                    DayOfWeek.WEDNESDAY,
                    DayOfWeek.THURSDAY,
                )
            ) TradingSession.OVERNIGHT else TradingSession.CLOSED
            t < overnightClose -> if (day in setOf(
                    DayOfWeek.MONDAY,
                    DayOfWeek.TUESDAY,
                    DayOfWeek.WEDNESDAY,
                    DayOfWeek.THURSDAY,
                    DayOfWeek.FRIDAY,
                )
            ) TradingSession.OVERNIGHT else TradingSession.CLOSED
            else -> TradingSession.CLOSED
        }
    }

    fun isRegular(now: Instant, zone: ZoneId = NEW_YORK): Boolean =
        sessionAt(now, zone) == TradingSession.REGULAR

    fun isOvernight(now: Instant, zone: ZoneId = NEW_YORK): Boolean =
        sessionAt(now, zone) == TradingSession.OVERNIGHT

    fun local(now: Instant, zone: ZoneId = NEW_YORK): ZonedDateTime = now.atZone(zone)
}
