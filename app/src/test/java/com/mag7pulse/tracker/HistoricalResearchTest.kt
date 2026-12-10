package com.mag7pulse.tracker

import com.mag7pulse.tracker.analysis.Candle
import com.mag7pulse.tracker.analysis.CandleSeries
import com.mag7pulse.tracker.analysis.HistoricalResearchEngine
import com.mag7pulse.tracker.analysis.ResearchInput
import com.mag7pulse.tracker.analysis.ResearchPeriod
import com.mag7pulse.tracker.analysis.Timeframe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import kotlin.math.sin

class HistoricalResearchTest {
    private val sessions = 30

    private fun sessionDates(count: Int): List<LocalDate> {
        var date = LocalDate.of(2026, 9, 1)
        val out = mutableListOf<LocalDate>()
        while (out.size < count) {
            if (ExchangeCalendar.isTradingDay(date)) out += date
            date = date.plusDays(1)
        }
        return out
    }

    private fun bars(date: LocalDate, count: Int = 78): List<Candle> {
        val start = TestData.at(date, 9, 30)
        return (0 until count).map { i ->
            val close = 100.0 + 2.0 * sin(i / 5.0)
            Candle(start + i * Timeframe.M5.durationMillis, close - 0.05, close + 0.1, close - 0.1, close, 1000.0)
        }
    }

    private fun series(timeframe: Timeframe, dates: List<LocalDate>, count: Int = 78): CandleSeries {
        val duration = timeframe.durationMillis
        val candles = dates.flatMapIndexed { dateIndex, date ->
            val start = TestData.at(date, 9, 30)
            (0 until count).map { i ->
                val close = 100.0 + dateIndex * 0.1 + 2.0 * sin(i / 5.0)
                Candle(start + i * duration, close - 0.05, close + 0.1, close - 0.1, close, 1000.0)
            }
        }
        return CandleSeries(timeframe, candles)
    }

    private fun input(period: ResearchPeriod, dates: List<LocalDate> = sessionDates(sessions)): ResearchInput {
        val last = dates.last()
        val now = TestData.at(last, 16, 0) + 60 * 60_000L
        return ResearchInput(
            symbol = "AAPL",
            period = period,
            nowMillis = now,
            fiveMinute = series(Timeframe.M5, dates),
            fifteenMinute = series(Timeframe.M15, dates, 26),
            previousDayHigh = 110.0,
            previousDayLow = 90.0,
            feedLabel = "SIP — consolidated, delayed at least 15 minutes",
            retrievalTimestampMillis = now,
        )
    }

    @Test fun fourteenDayResearchUsesOnlyFourteenSessions() {
        val r = HistoricalResearchEngine.analyze(input(ResearchPeriod.D14))
        assertEquals(14, r.sessionsUsed)
        assertEquals(14, r.requestedSessions)
        assertFalse(r.insufficientSample)
        assertNotNull(r.historicalVolatilityPercent)
        assertNotNull(r.averageDailyRangePercent)
        assertEquals(14 * 78, r.barsUsed)
    }

    @Test fun thirtyDayResearchUsesThirtySessions() {
        val r = HistoricalResearchEngine.analyze(input(ResearchPeriod.D30))
        assertEquals(30, r.sessionsUsed)
        assertEquals(30, r.requestedSessions)
        assertFalse(r.insufficientSample)
        assertEquals(30 * 78, r.barsUsed)
        assertTrue(r.actualRange.contains("→"))
    }

    @Test fun insufficientHistoryIsMarkedAndNotFilled() {
        val r = HistoricalResearchEngine.analyze(input(ResearchPeriod.D30, sessionDates(8)))
        assertEquals(8, r.sessionsUsed)
        assertTrue(r.insufficientSample)
        assertEquals(8 * 78, r.barsUsed)
        assertTrue(r.reasons.any { it.contains("only 8 valid sessions") })
    }

    @Test fun gapsAreNotFilled() {
        val dates = sessionDates(sessions).filterIndexed { i, _ -> i != 10 }
        val r = HistoricalResearchEngine.analyze(input(ResearchPeriod.D30, dates))
        assertEquals(29, r.sessionsUsed)
        assertTrue(r.insufficientSample)
    }

    @Test fun researchExcludesPreAndPostMarketBars() {
        val date = sessionDates(1).first()
        val pre = Candle(TestData.at(date, 8, 0), 50.0, 200.0, 40.0, 150.0, 9999.0)
        val post = Candle(TestData.at(date, 18, 0), 50.0, 200.0, 40.0, 150.0, 9999.0)
        val r = HistoricalResearchEngine.analyze(
            ResearchInput(
                symbol = "AAPL",
                period = ResearchPeriod.D14,
                nowMillis = TestData.at(date, 20, 0),
                fiveMinute = CandleSeries(Timeframe.M5, bars(date) + pre + post),
                fifteenMinute = null,
                previousDayHigh = null,
                previousDayLow = null,
                feedLabel = "SIP",
                retrievalTimestampMillis = TestData.at(date, 20, 0),
            ),
        )
        assertEquals(1, r.sessionsUsed)
        assertEquals(78, r.barsUsed)
        assertTrue(r.insufficientSample)
    }

    @Test fun maximumUpAndDownAreFromCompletedMoves() {
        val r = HistoricalResearchEngine.analyze(input(ResearchPeriod.D14))
        assertNotNull(r.maximumUpMovePercent)
        assertNotNull(r.maximumDownMovePercent)
        assertTrue(r.maximumUpMovePercent!! > 0.0)
        assertTrue(r.maximumDownMovePercent!! < 0.0)
    }
}
