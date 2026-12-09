package com.mag7pulse.tracker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RepositoryParseTest {

    @Test fun stooqCsvParsesAllEight() {
        val csv = "Symbol,Date,Time,Open,High,Low,Close,Volume\n" +
            "AAPL.US,2026-12-09,21:00:00,350.00,355.00,348.00,352.27,1000\n" +
            "MSFT.US,2026-12-09,21:00:00,430.00,435.00,428.00,432.10,1000\n"
        val out = Repository.parseStooqCsv(csv)
        assertEquals(352.27, out.getValue("AAPL").price, 0.001)
        assertEquals(432.10, out.getValue("MSFT").price, 0.001)
        assertEquals(355.00, out.getValue("AAPL").high, 0.001)
        assertEquals(348.00, out.getValue("AAPL").low, 0.001)
    }

    @Test fun stooqCsvSkipsInvalidRows() {
        val csv = "Symbol,Date,Time,Open,High,Low,Close,Volume\n" +
            "AAPL.US,2026-12-09,21:00:00,N/D,N/D,N/D,N/D,1000\n" +
            "NVDA.US,2026-12-09,21:00:00,140.00,142.00,139.00,141.00,1000\n" +
            "TSLA.US,2026-12-09,21:00:00,0,0,0,0,1000\n"
        val out = Repository.parseStooqCsv(csv)
        assertEquals(1, out.size)
        assertTrue(out.containsKey("NVDA"))
        assertNull(out["AAPL"])
        assertNull(out["TSLA"])
    }

    @Test fun stooqCsvEmptyReturnsEmptyMap() {
        assertTrue(Repository.parseStooqCsv("Symbol,Date,Time,Open,High,Low,Close,Volume\n").isEmpty())
        assertTrue(Repository.parseStooqCsv("").isEmpty())
    }
}
