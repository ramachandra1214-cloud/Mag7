package com.mag7pulse.tracker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class ExchangeCalendarTest {
    @Test fun weekendsAndKnownHolidayAreClosed() {
        assertFalse(ExchangeCalendar.isTradingDay(LocalDate.of(2026, 12, 12)))
        assertFalse(ExchangeCalendar.isTradingDay(LocalDate.of(2026, 12, 25)))
        assertNull(ExchangeCalendar.regularSession(LocalDate.of(2026, 12, 25)))
    }

    @Test fun normalWeekdayClosesAtFour() {
        assertTrue(ExchangeCalendar.isTradingDay(LocalDate.of(2026, 12, 9)))
        assertEquals(LocalTime.of(16, 0), ExchangeCalendar.regularClose(LocalDate.of(2026, 12, 9)))
    }

    @Test fun earlyCloseIsOnePm() {
        assertEquals(LocalTime.of(13, 0), ExchangeCalendar.regularClose(LocalDate.of(2026, 11, 27)))
        assertEquals(LocalTime.of(13, 0), ExchangeCalendar.regularClose(LocalDate.of(2026, 12, 24)))
    }
}
