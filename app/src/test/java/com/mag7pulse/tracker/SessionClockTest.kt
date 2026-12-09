package com.mag7pulse.tracker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

class SessionClockTest {
    private val ny = ZoneId.of("America/New_York")

    private fun at(date: LocalDate, hour: Int, minute: Int = 0): java.time.Instant =
        ZonedDateTime.of(date, LocalTime.of(hour, minute), ny).toInstant()

    @Test fun preMarketBoundaries() {
        val d = LocalDate.of(2026, 12, 9)
        assertEquals(TradingSession.PRE_MARKET, SessionClock.sessionAt(at(d, 4, 0)))
        assertEquals(TradingSession.PRE_MARKET, SessionClock.sessionAt(at(d, 9, 29)))
        assertEquals(TradingSession.REGULAR, SessionClock.sessionAt(at(d, 9, 30)))
    }

    @Test fun regularAndAfterHoursBoundaries() {
        val d = LocalDate.of(2026, 12, 9)
        assertEquals(TradingSession.REGULAR, SessionClock.sessionAt(at(d, 9, 30)))
        assertEquals(TradingSession.REGULAR, SessionClock.sessionAt(at(d, 15, 59)))
        assertEquals(TradingSession.AFTER_HOURS, SessionClock.sessionAt(at(d, 16, 0)))
        assertEquals(TradingSession.AFTER_HOURS, SessionClock.sessionAt(at(d, 19, 59)))
        assertEquals(TradingSession.OVERNIGHT, SessionClock.sessionAt(at(d, 20, 0)))
    }

    @Test fun overnightContinuesUntilPreMarket() {
        val thursday = LocalDate.of(2026, 12, 10)
        assertEquals(TradingSession.OVERNIGHT, SessionClock.sessionAt(at(thursday, 3, 59)))
        assertEquals(TradingSession.PRE_MARKET, SessionClock.sessionAt(at(thursday, 4, 0)))
    }

    @Test fun fridayNightAndSaturdayAreClosed() {
        assertEquals(TradingSession.CLOSED, SessionClock.sessionAt(at(LocalDate.of(2026, 12, 11), 20, 0)))
        assertEquals(TradingSession.CLOSED, SessionClock.sessionAt(at(LocalDate.of(2026, 12, 12), 10, 0)))
        assertEquals(TradingSession.CLOSED, SessionClock.sessionAt(at(LocalDate.of(2026, 12, 12), 2, 0)))
    }

    @Test fun sundayNightStartsOvernight() {
        assertEquals(TradingSession.CLOSED, SessionClock.sessionAt(at(LocalDate.of(2026, 12, 13), 19, 59)))
        assertEquals(TradingSession.OVERNIGHT, SessionClock.sessionAt(at(LocalDate.of(2026, 12, 13), 20, 0)))
        assertEquals(TradingSession.OVERNIGHT, SessionClock.sessionAt(at(LocalDate.of(2026, 12, 14), 1, 0)))
    }

    @Test fun daylightSavingSpringForwardKeepsLocalSessionTimes() {
        val d = LocalDate.of(2026, 3, 9)
        assertEquals(TradingSession.REGULAR, SessionClock.sessionAt(at(d, 9, 30)))
        assertEquals(TradingSession.AFTER_HOURS, SessionClock.sessionAt(at(d, 16, 0)))
    }

    @Test fun daylightSavingFallBackKeepsLocalSessionTimes() {
        val d = LocalDate.of(2026, 11, 2)
        assertEquals(TradingSession.REGULAR, SessionClock.sessionAt(at(d, 9, 30)))
        assertEquals(TradingSession.AFTER_HOURS, SessionClock.sessionAt(at(d, 16, 0)))
    }

    @Test fun regularHelpers() {
        val d = LocalDate.of(2026, 12, 9)
        assertTrue(SessionClock.isRegular(at(d, 10, 0)))
        assertFalse(SessionClock.isRegular(at(d, 21, 0)))
        assertTrue(SessionClock.isOvernight(at(d, 21, 0)))
    }
}
