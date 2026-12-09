package com.mag7pulse.tracker

import org.junit.Assert.assertEquals
import org.junit.Test

class UiFormatTest {
    @Test
    fun priceFormattingUsesTwoDecimalsAndThousandsSeparator() {
        assertEquals("1,234.50", f2(1234.5))
        assertEquals("0.00", f2(0.0))
    }

    @Test
    fun percentFormattingAlwaysShowsSign() {
        assertEquals("+1.23%", pct(1.234))
        assertEquals("-2.00%", pct(-2.0))
        assertEquals("+0.00%", pct(0.0))
    }

    @Test
    fun signalColorsAreDistinct() {
        assertEquals(Green, sigColor(Signal.CALL))
        assertEquals(Red, sigColor(Signal.PUT))
        assertEquals(Yellow, sigColor(Signal.WAIT))
    }
}
