package com.mag7pulse.tracker

import com.mag7pulse.tracker.analysis.CandleSeries
import com.mag7pulse.tracker.analysis.Timeframe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class RepositoryTest {
    private val today = TestData.todayEt()
    private val now = TestData.at(today, 23, 0)

    private fun chartJson(
        price: Double = 150.0,
        hasPrePost: Boolean = true,
        includeOvernight: Boolean = true,
    ): String {
        val bars = mutableListOf(
            Triple(TestData.at(today, 8, 0), 147.0, 148.0),
            Triple(TestData.at(today, 10, 0), 149.0, 150.0),
            Triple(TestData.at(today, 17, 0), 150.0, 151.0),
        )
        if (includeOvernight) bars += Triple(TestData.at(today, 22, 0), 151.0, 152.0)
        return TestData.yahooChartJson(
            price = price,
            prevClose = 145.0,
            regularTime = TestData.at(today, 10, 0),
            bars = bars,
            hasPrePost = hasPrePost,
        )
    }

    @Test fun stooqCsvParsesSampleRows() {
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

    @Test fun stooqDailyPicksPreviousCompletedDay() {
        val csv = "Date,Open,High,Low,Close,Volume\n" +
            "2026-12-05,100.0,101.0,99.0,100.5,1000\n" +
            "2026-12-08,110.0,111.0,109.0,110.5,1000\n" +
            "2026-12-09,120.0,121.0,119.0,120.5,1000\n"
        val lv = Repository.parseStooqDaily(csv, LocalDate.of(2026, 12, 9))!!
        assertEquals(109.0, lv.support, 0.001)
        assertEquals(111.0, lv.resistance, 0.001)
        assertEquals(110.5, lv.prevClose, 0.001)
        assertEquals(LocalDate.of(2026, 12, 8), lv.date)
    }

    @Test fun stooqDailyReturnsNullWhenOnlyTodayIsPresent() {
        val csv = "Date,Open,High,Low,Close,Volume\n2026-12-09,120.0,121.0,119.0,120.5,1000\n"
        assertNull(Repository.parseStooqDaily(csv, LocalDate.of(2026, 12, 9)))
    }

    @Test fun yahooLiveParsesRegularPreAfterAndOvernight() {
        val q = Repository.parseYahooLive(chartJson(), now)!!
        assertEquals(150.0, q.live.price, 0.001)
        assertEquals(145.0, q.prevClose!!, 0.001)
        assertEquals(148.0, q.preMarket!!.price!!, 0.001)
        assertEquals(151.0, q.afterHours!!.price!!, 0.001)
        assertEquals(152.0, q.overnight!!.price!!, 0.001)
        assertTrue(q.overnight!!.timestampMillis!! > 0L)
        assertEquals(Sources.YAHOO_OVERNIGHT, q.overnight!!.source)
    }

    @Test fun yahooLiveWithoutPrePostHasNoExtendedSessions() {
        val q = Repository.parseYahooLive(chartJson(hasPrePost = false), now)!!
        assertNull(q.preMarket)
        assertNull(q.afterHours)
        assertNull(q.overnight)
    }

    @Test fun yahooOvernightRequiresEightPmToFourAm() {
        val bars = listOf(
            Triple(TestData.at(today, 10, 0), 149.0, 150.0),
            Triple(TestData.at(today, 19, 0), 150.0, 151.0),
        )
        val json = TestData.yahooChartJson(regularTime = TestData.at(today, 10, 0), bars = bars)
        val q = Repository.parseYahooLive(json, now)!!
        assertNull(q.overnight)
        assertNotNull(q.afterHours)
        assertTrue(YahooChartParser.isOvernightTimestamp(TestData.at(today, 21, 0)))
        assertFalse(YahooChartParser.isOvernightTimestamp(TestData.at(today, 12, 0)))
    }

    @Test fun yahooRejectsInvalidPayloads() {
        assertNull(Repository.parseYahooLive(chartJson(price = 0.0), now))
        assertNull(Repository.parseYahooLive("""{"chart":{"result":null}}""", now))
        assertNull(Repository.parseYahooLive("not json", now))
    }

    @Test fun yahooDailyPicksPreviousCompletedDay() {
        val bars = listOf(
            Triple(TestData.at(today.minusDays(2), 9, 30), 99.0, 100.0),
            Triple(TestData.at(today.minusDays(1), 9, 30), 109.0, 110.0),
            Triple(TestData.at(today, 9, 30), 119.0, 120.0),
        )
        val json = TestData.yahooChartJson(regularTime = TestData.at(today, 9, 30), bars = bars)
        val lv = Repository.parseYahooDaily(json, today)!!
        assertEquals(109.0, lv.support, 0.001)
        assertEquals(110.0, lv.resistance, 0.001)
        assertEquals(LocalDate.from(today.minusDays(1)), lv.date)
    }

    @Test fun stooqRegularWithYahooExtendedHours() {
        val chart = YahooChartParser.parseChart(chartJson(price = 0.0), now)!!
        assertNull(chart.live)
        val q = Repository.buildQuote(
            Ticker("AAPL", "Apple", 230.0),
            stooq = mapOf("AAPL" to Live(150.0, 149.0, 151.0, 148.0)),
            chart = chart,
            levels = Levels(145.0, 149.0, 148.0, today.minusDays(1)),
            now = now,
        )
        assertEquals(Sources.STOOQ, q.display!!.source)
        assertEquals(150.0, q.displayPrice!!, 0.001)
        assertEquals(148.0, q.preMarket!!.price!!, 0.001)
        assertEquals(151.0, q.afterHours!!.price!!, 0.001)
        assertEquals(152.0, q.overnight!!.price!!, 0.001)
    }

    @Test fun noDataDoesNotFabricateMockPrices() {
        val q = Repository.buildQuote(
            Ticker("AAPL", "Apple", 230.0), null, null, null, now = now,
        )
        assertNull(q.displayPrice)
        assertEquals(0.0, q.price, 0.001)
        assertEquals(Signal.WAIT, q.signal)
        assertEquals(Sources.NONE, q.source)
        assertTrue(q.warnings.isNotEmpty())
    }

    @Test fun buildQuoteCarriesDailyChartSeries() {
        val daily = TestData.series(Timeframe.DAILY, 80, now = now)
        val q = Repository.buildQuote(
            Ticker("AAPL", "Apple", 230.0), null, null, null, daily = daily, now = now,
        )
        assertEquals(60, q.sparkline.size)
        assertEquals(daily.candles.last().close, q.sparkline.last(), 1e-9)
    }

    @Test fun extendedLineHidesUnavailableSessions() {
        val q = Quote(
            "AAPL", "Apple", 150.0, 149.0, 151.0, 148.0, 145.0, 144.0, 149.0, null, Sources.YAHOO,
            display = PriceSnapshot(TradingSession.REGULAR, 150.0, null, now, Sources.YAHOO, DataQuality.DELAYED),
            preMarket = PriceSnapshot.unavailable(TradingSession.PRE_MARKET),
            afterHours = PriceSnapshot(TradingSession.AFTER_HOURS, 151.0, 0.7, now, Sources.YAHOO_POST, DataQuality.DELAYED),
            overnight = PriceSnapshot(TradingSession.OVERNIGHT, 152.0, 1.3, null, Sources.YAHOO_OVERNIGHT, DataQuality.DELAYED),
        )
        val line = extendedLine(q)!!
        assertTrue(line.contains("After"))
        assertFalse(line.contains("Pre"))
        assertFalse(line.contains("Overnight"))
        assertFalse(line.contains("NOT AVAILABLE"))
    }

    @Test fun parseCandlesBuildsSeries() {
        val bars = (0 until 10).map { i ->
            Triple(TestData.at(today, 9, 30) + i * Timeframe.M5.durationMillis, 100.0 + i, 101.0 + i)
        }
        val json = TestData.yahooChartJson(regularTime = bars.last().first, bars = bars)
        val s = YahooChartParser.parseCandles(json, Timeframe.M5)
        assertNotNull(s)
        assertEquals(10, s!!.candles.size)
        assertEquals(100.0, s.candles.first().open, 1e-9)
    }

    @Test fun levelsFromSeriesExcludesUnfinishedTodayBar() {
        val s = TestData.series(Timeframe.DAILY, 10, now = now)
        val levels = Repository.levelsFromSeries(s, now)
        assertNotNull(levels)
        assertTrue(levels!!.date!!.isBefore(today))
    }

    @Test fun onlyElevenDefaultTickers() {
        assertEquals(11, DEFAULT_TICKERS.size)
        assertEquals(
            listOf("AAPL", "MSFT", "NVDA", "AMZN", "META", "GOOGL", "TSLA", "SPY", "GLD", "SLV", "VEEV"),
            DEFAULT_TICKERS.map { it.symbol },
        )
    }
}
