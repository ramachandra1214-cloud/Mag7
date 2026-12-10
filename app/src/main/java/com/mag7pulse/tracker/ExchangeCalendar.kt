package com.mag7pulse.tracker

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime

/**
 * Minimal NYSE calendar for the 2026-2027 research window. It is intentionally
 * conservative: unknown dates fall back to the normal weekday session. This is
 * not a complete historical exchange calendar.
 */
object ExchangeCalendar {
    private val holidays = setOf(
        LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 19), LocalDate.of(2026, 2, 16),
        LocalDate.of(2026, 4, 3), LocalDate.of(2026, 5, 25), LocalDate.of(2026, 6, 19),
        LocalDate.of(2026, 7, 3), LocalDate.of(2026, 9, 7), LocalDate.of(2026, 11, 26),
        LocalDate.of(2026, 12, 25),
        LocalDate.of(2027, 1, 1), LocalDate.of(2027, 1, 18), LocalDate.of(2027, 2, 15),
        LocalDate.of(2027, 3, 26), LocalDate.of(2027, 5, 31), LocalDate.of(2027, 6, 18),
        LocalDate.of(2027, 7, 5), LocalDate.of(2027, 9, 6), LocalDate.of(2027, 11, 25),
        LocalDate.of(2027, 12, 24),
    )

    private val earlyCloses = setOf(
        LocalDate.of(2026, 7, 2), LocalDate.of(2026, 11, 27), LocalDate.of(2026, 12, 24),
        LocalDate.of(2027, 11, 26),
    )

    fun isTradingDay(date: LocalDate): Boolean =
        date.dayOfWeek != DayOfWeek.SATURDAY &&
            date.dayOfWeek != DayOfWeek.SUNDAY &&
            date !in holidays

    fun isEarlyClose(date: LocalDate): Boolean = date in earlyCloses

    fun regularClose(date: LocalDate): LocalTime =
        if (isEarlyClose(date)) LocalTime.of(13, 0) else LocalTime.of(16, 0)

    fun regularSession(date: LocalDate): ClosedRange<LocalTime>? {
        if (!isTradingDay(date)) return null
        return LocalTime.of(9, 30)..regularClose(date)
    }
}
