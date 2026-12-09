package com.mag7pulse.tracker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class RepositoryParseTest {
    private val ny = ZoneId.of("America/New_York")

    private fun epoch(date: LocalDate): Long =
        date.atTime(9, 30).atZone(ny).toEpochSecond()

    private data class Bar(
        val date: LocalDate,
        val low: Double,
        val high: Double,
        val close: Double,
    )

    private fun yahooDailyJson(vararg bars: Bar): String {
        val ts = bars.joinToString(",") { epoch(it.date).toString() }
        val high = bars.joinToString(",") { it.high.toString() }
        val low = bars.joinToString(",") { it.low.toString() }
        val close = bars.joinToString(",") { it.close.toString() }
        return """
            {"chart":{"result":[{
              "meta":{"exchangeTimezoneName":"America/New_York"},
              "timestamp":[$ts],
              "indicators":{"quote":[{"high":[$high],"low":[$low],"close":[$close]}]}
            }]}}
        """.trimIndent()
    }

    private fun yahooLiveJson(
        price: Double = 352.27,
        open: Double = 350.0,
        high: Double = 353.845,
        low: Double = 348.14,
        prevClose: Double = 354.05,
        lastTs: Long = 1_796_850_000L,
        prePrice: Double = 353.62,
        postPrice: Double = 350.31,
        hasPrePost: Boolean = true,
        includePeriods: Boolean = true,
    ): String {
        val regularStart = lastTs - 23_400
        val preStart = regularStart - 19_800
        val postEnd = lastTs + 14_400
        val periods = if (includePeriods) {
            """
              "currentTradingPeriod":{
                "pre":{"start":$preStart,"end":$regularStart},
                "regular":{"start":$regularStart,"end":$lastTs},
                "post":{"start":$lastTs,"end":$postEnd}
              },
              "hasPrePostMarketData":$hasPrePost,
            """.trimIndent()
        } else {
            ""
        }
        return """
            {"chart":{"result":[{
              "meta":{
                "regularMarketPrice":$price,
                "chartPreviousClose":$prevClose,
                "regularMarketDayHigh":$high,
                "regularMarketDayLow":$low,
                "regularMarketTime":$lastTs,
                "exchangeTimezoneName":"America/New_York",
                $periods
                "symbol":"NVDA"
              },
              "timestamp":[$preStart,$regularStart,$lastTs,$lastTs],
              "indicators":{"quote":[{
                "open":[$prePrice,$open,$open,$postPrice],
                "high":[$prePrice,$high,$high,$postPrice],
                "low":[$prePrice,$low,$low,$postPrice],
                "close":[$prePrice,${price - 2.0},$price,$postPrice]
              }]}
            }]}}
        """.trimIndent()
    }

    private fun stooqDaily(vararg rows: String): String =
        "Date,Open,High,Low,Close,Volume\n" + rows.joinToString("\n")

    private val nvda = Ticker("NVDA", "NVIDIA", 140.0)
    private val levels = Levels(139.0, 142.0, 141.0, LocalDate.of(2026, 12, 8))

    // ---------- Stooq live CSV ----------

    @Test
    fun stooqCsvParsesAllEight() {
        val csv = "Symbol,Date,Time,Open,High,Low,Close,Volume\n" +
            "AAPL.US,2026-12-09,21:00:00,350.00,355.00,348.00,352.27,1000\n" +
            "MSFT.US,2026-12-09,21:00:00,430.00,435.00,428.00,432.10,1000\n"
        val out = Repository.parseStooqCsv(csv)
        assertEquals(352.27, out.getValue("AAPL").price, 0.001)
        assertEquals(432.10, out.getValue("MSFT").price, 0.001)
        assertEquals(355.00, out.getValue("AAPL").high, 0.001)
        assertEquals(348.00, out.getValue("AAPL").low, 0.001)
    }

    @Test
    fun stooqCsvSkipsInvalidRows() {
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

    @Test
    fun stooqCsvEmptyReturnsEmptyMap() {
        assertTrue(Repository.parseStooqCsv("Symbol,Date,Time,Open,High,Low,Close,Volume\n").isEmpty())
        assertTrue(Repository.parseStooqCsv("").isEmpty())
    }

    // ---------- Stooq daily levels ----------

    @Test
    fun stooqDailyPicksPreviousCompletedDayAndCarriesDate() {
        val csv = stooqDaily(
            "2026-12-05,100.0,101.0,99.0,100.5,1000",
            "2026-12-08,110.0,111.0,109.0,110.5,1000",
            "2026-12-09,120.0,121.0,119.0,120.5,1000",
        )
        val lv = Repository.parseStooqDaily(csv, LocalDate.of(2026, 12, 9))!!
        assertEquals(109.0, lv.support, 0.001)
        assertEquals(111.0, lv.resistance, 0.001)
        assertEquals(110.5, lv.prevClose, 0.001)
        assertEquals(LocalDate.of(2026, 12, 8), lv.date)
    }

    @Test
    fun stooqDailyReturnsNullWhenOnlyTodayIsPresent() {
        val csv = stooqDaily("2026-12-09,120.0,121.0,119.0,120.5,1000")
        assertNull(Repository.parseStooqDaily(csv, LocalDate.of(2026, 12, 9)))
    }

    @Test
    fun stooqDailySkipsInvalidRowsAndSortsByDate() {
        val csv = stooqDaily(
            "2026-12-09,120.0,121.0,119.0,120.5,1000",
            "2026-12-08,110.0,111.0,109.0,110.5,1000",
            "2026-12-07,bad,bad,bad,bad,1000",
            "2026-12-04,90.0,91.0,89.0,90.5,1000",
        )
        val lv = Repository.parseStooqDaily(csv, LocalDate.of(2026, 12, 9))!!
        assertEquals(109.0, lv.support, 0.001)
        assertEquals(111.0, lv.resistance, 0.001)
    }

    // ---------- Yahoo live / extended hours ----------

    @Test
    fun yahooLiveParsesQuoteOneHourChangeAndExtendedSessions() {
        val q = Repository.parseYahooLive(yahooLiveJson())!!
        assertEquals(352.27, q.live.price, 0.001)
        assertEquals(350.0, q.live.open, 0.001)
        assertEquals(353.845, q.live.high, 0.001)
        assertEquals(348.14, q.live.low, 0.001)
        assertEquals(354.05, q.prevClose!!, 0.001)
        assertEquals((352.27 - 350.27) / 350.27 * 100.0, q.change1h!!, 0.001)
        assertEquals(1_796_850_000_000L, q.marketTimeMillis)
        assertEquals(353.62, q.preMarket!!.price!!, 0.001)
        assertEquals(350.31, q.afterHours!!.price!!, 0.001)
        assertEquals(Sources.YAHOO_PRE, q.preMarket!!.source)
        assertEquals(Sources.YAHOO_POST, q.afterHours!!.source)
    }

    @Test
    fun yahooLiveWithoutPeriodsHasNoExtendedSessions() {
        val q = Repository.parseYahooLive(yahooLiveJson(includePeriods = false))!!
        assertNull(q.preMarket)
        assertNull(q.afterHours)
    }

    @Test
    fun yahooLiveWithPrePostDisabledHasNoExtendedSessions() {
        val q = Repository.parseYahooLive(yahooLiveJson(hasPrePost = false))!!
        assertNull(q.preMarket)
        assertNull(q.afterHours)
    }

    @Test
    fun yahooLiveRejectsInvalidPayloads() {
        assertNull(Repository.parseYahooLive(yahooLiveJson(price = 0.0)))
        assertNull(Repository.parseYahooLive("""{"chart":{"result":null,"error":"blocked"}}"""))
        assertNull(Repository.parseYahooLive("not json"))
        assertNull(Repository.parseYahooLive(yahooLiveJson(price = 400.0, high = 353.0, low = 348.0)))
    }

    // ---------- Yahoo daily levels ----------

    @Test
    fun yahooDailyPicksPreviousCompletedDayAndCarriesDate() {
        val json = yahooDailyJson(
            Bar(LocalDate.of(2026, 12, 5), low = 99.0, high = 101.0, close = 100.0),
            Bar(LocalDate.of(2026, 12, 8), low = 109.0, high = 111.0, close = 110.0),
            Bar(LocalDate.of(2026, 12, 9), low = 119.0, high = 121.0, close = 120.0),
        )
        val lv = Repository.parseYahooDaily(json, LocalDate.of(2026, 12, 9))!!
        assertEquals(109.0, lv.support, 0.001)
        assertEquals(111.0, lv.resistance, 0.001)
        assertEquals(110.0, lv.prevClose, 0.001)
        assertEquals(LocalDate.of(2026, 12, 8), lv.date)
    }

    @Test
    fun yahooDailyReturnsNullWhenOnlyTodayIsPresent() {
        val json = yahooDailyJson(
            Bar(LocalDate.of(2026, 12, 9), low = 119.0, high = 121.0, close = 120.0),
        )
        assertNull(Repository.parseYahooDaily(json, LocalDate.of(2026, 12, 9)))
    }

    // ---------- Signal freshness ----------

    @Test
    fun signalFreshnessAllowsDelayedYahooDuringRegularSession() {
        val now = Instant.parse("2026-12-09T15:00:00Z").toEpochMilli()
        assertTrue(Repository.isSignalFresh(now - 15 * 60_000L, now, TradingSession.REGULAR))
        assertFalse(Repository.isSignalFresh(now - 30 * 60_000L, now, TradingSession.REGULAR))
        assertFalse(Repository.isSignalFresh(0L, now, TradingSession.REGULAR))
    }

    @Test
    fun signalFreshnessAllowsLastRegularCloseOutsideRegularSession() {
        val now = Instant.parse("2026-12-09T22:00:00Z").toEpochMilli() // after hours
        assertTrue(Repository.isSignalFresh(now - 60 * 60_000L, now, TradingSession.AFTER_HOURS))
        assertFalse(Repository.isSignalFresh(now - 120 * 3600_000L, now, TradingSession.AFTER_HOURS))
    }

    @Test
    fun levelsFreshnessRejectsOldBars() {
        val now = Instant.parse("2026-12-09T15:00:00Z").toEpochMilli()
        assertTrue(Repository.isLevelsFresh(levels, now))
        assertFalse(Repository.isLevelsFresh(levels.copy(date = LocalDate.of(2026, 11, 1)), now))
        assertTrue(Repository.isLevelsFresh(levels.copy(date = null), now))
    }

    // ---------- Quote assembly ----------

    @Test
    fun yahooConsolidatedPriceIsSignalAndIexIsNotRequired() {
        val now = Instant.parse("2026-12-09T15:00:00Z").toEpochMilli()
        val yahoo = Repository.YahooQuote(
            Live(150.0, 145.0, 151.0, 144.0),
            prevClose = 141.0,
            change1h = 1.2,
            marketTimeMillis = now - 60_000L,
        )
        val q = Repository.buildQuote(
            nvda, null,
            yahooQuote = { yahoo },
            levelsProvider = { levels },
            now = now,
            session = TradingSession.REGULAR,
        )
        assertEquals(Sources.YAHOO, q.source)
        assertEquals(150.0, q.price, 0.001)
        assertEquals(Signal.CALL, q.signal)
        assertTrue(q.signalAvailable)
        assertEquals(Sources.YAHOO, q.display?.source)
        assertEquals(DataQuality.DELAYED, q.signalQuality)
    }

    @Test
    fun stooqDisplayFallbackNeverBecomesTheSignal() {
        val now = Instant.parse("2026-12-09T15:00:00Z").toEpochMilli()
        val q = Repository.buildQuote(
            nvda,
            mapOf("NVDA" to Live(145.0, 140.0, 146.0, 139.0)),
            yahooQuote = { null },
            levelsProvider = { levels },
            now = now,
            session = TradingSession.REGULAR,
        )
        assertEquals(0.0, q.price, 0.001)
        assertFalse(q.signalAvailable)
        assertEquals(Signal.WAIT, q.signal)
        assertEquals(Sources.STOOQ, q.display?.source)
        assertTrue(q.warnings.any { it.contains("Yahoo consolidated signal unavailable") })
    }

    @Test
    fun noDataMeansNoFabricatedPriceOrLevels() {
        val now = Instant.parse("2026-12-09T15:00:00Z").toEpochMilli()
        val q = Repository.buildQuote(
            nvda, null,
            yahooQuote = { null },
            levelsProvider = { null },
            now = now,
            session = TradingSession.REGULAR,
        )
        assertEquals(0.0, q.price, 0.001)
        assertEquals(0.0, q.support, 0.001)
        assertEquals(0.0, q.resistance, 0.001)
        assertNull(q.display)
        assertFalse(q.signalAvailable)
        assertTrue(q.warnings.any { it.contains("No market data") })
    }

    @Test
    fun missingLevelsMakesSignalUnavailableEvenWithYahooPrice() {
        val now = Instant.parse("2026-12-09T15:00:00Z").toEpochMilli()
        val yahoo = Repository.YahooQuote(
            Live(150.0, 145.0, 151.0, 144.0),
            prevClose = 141.0,
            change1h = null,
            marketTimeMillis = now - 60_000L,
        )
        val q = Repository.buildQuote(
            nvda, null,
            yahooQuote = { yahoo },
            levelsProvider = { null },
            now = now,
            session = TradingSession.REGULAR,
        )
        assertEquals(150.0, q.price, 0.001)
        assertFalse(q.signalAvailable)
        assertEquals(Signal.WAIT, q.signal)
        assertEquals(0.0, q.support, 0.001)
        assertTrue(q.warnings.any { it.contains("support/resistance unavailable") })
    }

    @Test
    fun missingLevelsStillShowsYahooDisplayWithDelayedQuality() {
        val now = Instant.parse("2026-12-09T15:00:00Z").toEpochMilli()
        val yahoo = Repository.YahooQuote(
            Live(150.0, 145.0, 151.0, 144.0),
            prevClose = 141.0,
            change1h = null,
            marketTimeMillis = now - 60_000L,
        )
        val q = Repository.buildQuote(
            nvda, null,
            yahooQuote = { yahoo },
            levelsProvider = { null },
            now = now,
            session = TradingSession.REGULAR,
        )
        assertFalse(q.signalAvailable)
        assertEquals(Sources.YAHOO, q.display?.source)
        assertEquals(DataQuality.DELAYED, q.display?.quality)
        assertEquals(150.0, q.displayPrice!!, 0.001)
    }

    @Test
    fun staleYahooSignalIsWaitAndNotLive() {
        val now = Instant.parse("2026-12-09T15:00:00Z").toEpochMilli()
        val yahoo = Repository.YahooQuote(
            Live(150.0, 145.0, 151.0, 144.0),
            prevClose = 141.0,
            change1h = null,
            marketTimeMillis = now - 30 * 60_000L,
        )
        val q = Repository.buildQuote(
            nvda, null,
            yahooQuote = { yahoo },
            levelsProvider = { levels },
            now = now,
            session = TradingSession.REGULAR,
        )
        assertEquals(DataQuality.STALE, q.signalQuality)
        assertFalse(q.signalAvailable)
        assertEquals(Signal.WAIT, q.signal)
        assertEquals(DataQuality.STALE, q.display?.quality)
    }

    @Test
    fun extendedPricesDoNotChangeSignal() {
        val now = Instant.parse("2026-12-09T15:00:00Z").toEpochMilli()
        val yahoo = Repository.YahooQuote(
            Live(141.0, 140.0, 142.0, 139.0),
            prevClose = 141.0,
            change1h = null,
            marketTimeMillis = now - 60_000L,
            preMarket = PriceSnapshot(
                TradingSession.PRE_MARKET, 200.0, 40.0, now - 3600_000L,
                Sources.YAHOO_PRE, DataQuality.DELAYED,
            ),
            afterHours = PriceSnapshot(
                TradingSession.AFTER_HOURS, 50.0, -60.0, now - 3600_000L,
                Sources.YAHOO_POST, DataQuality.DELAYED,
            ),
        )
        val q = Repository.buildQuote(
            nvda, null,
            yahooQuote = { yahoo },
            levelsProvider = { levels },
            now = now,
            session = TradingSession.REGULAR,
        )
        assertEquals(Signal.WAIT, q.signal)
        assertEquals(141.0, q.price, 0.001)
        assertEquals(200.0, q.preMarket!!.price!!, 0.001)
        assertEquals(50.0, q.afterHours!!.price!!, 0.001)
    }

    @Test
    fun mockQuoteIsDebugOnlyAndCannotProduceSignal() {
        val q = Repository.mockQuote(nvda)
        assertEquals(Sources.MOCK, q.source)
        assertEquals(DataQuality.MOCK, q.signalQuality)
        assertFalse(q.signalAvailable)
        assertEquals(Signal.WAIT, q.signal)
        assertEquals(DataQuality.MOCK, q.display?.quality)
    }

    @Test
    fun sourceLabelsAreExactAndIexIsClearlyQualified() {
        assertEquals("YAHOO • DELAYED", Sources.YAHOO)
        assertEquals("STOOQ • DELAYED", Sources.STOOQ)
        assertEquals("ALPACA IEX", Sources.IEX)
        assertEquals("IEX ONLY • NOT CONSOLIDATED", Sources.IEX_ONLY)
        assertEquals("ALPACA OVERNIGHT", Sources.OVERNIGHT)
        assertTrue(Sources.IEX_ONLY.contains("NOT CONSOLIDATED"))
    }
}
