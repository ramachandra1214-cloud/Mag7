package com.mag7pulse.tracker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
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
    ): String {
        val before = lastTs - 3600
        return """
            {"chart":{"result":[{
              "meta":{
                "regularMarketPrice":$price,
                "chartPreviousClose":$prevClose,
                "regularMarketDayHigh":$high,
                "regularMarketDayLow":$low,
                "regularMarketTime":$lastTs,
                "exchangeTimezoneName":"America/New_York"
              },
              "timestamp":[$before,$lastTs],
              "indicators":{"quote":[{
                "open":[$open,$open],
                "high":[$high,$high],
                "low":[$low,$low],
                "close":[350.0,$price]
              }]}
            }]}}
        """.trimIndent()
    }

    private fun stooqDaily(vararg rows: String): String =
        "Date,Open,High,Low,Close,Volume\n" + rows.joinToString("\n")

    private val nvda = Ticker("NVDA", "NVIDIA", 140.0)
    private val levels = Levels(139.0, 142.0, 141.0)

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

    @Test
    fun stooqCsvTrimsWhitespaceAndRejectsInconsistentBars() {
        val csv = "Symbol,Date,Time,Open,High,Low,Close,Volume\n" +
            " NVDA.US ,2026-12-09,21:00:00, 140.00 , 142.00 , 139.00 , 141.00 ,1000\n" +
            "AAPL.US,2026-12-09,21:00:00,350.00,348.00,355.00,352.27,1000\n"
        val out = Repository.parseStooqCsv(csv)
        assertEquals(1, out.size)
        assertEquals(141.00, out.getValue("NVDA").price, 0.001)
        assertNull(out["AAPL"])
    }

    // ---------- Stooq daily levels ----------

    @Test
    fun stooqDailyPicksPreviousCompletedDay() {
        val csv = stooqDaily(
            "2026-12-05,100.0,101.0,99.0,100.5,1000",
            "2026-12-08,110.0,111.0,109.0,110.5,1000",
            "2026-12-09,120.0,121.0,119.0,120.5,1000",
        )
        val lv = Repository.parseStooqDaily(csv, LocalDate.of(2026, 12, 9))!!
        assertEquals(109.0, lv.support, 0.001)
        assertEquals(111.0, lv.resistance, 0.001)
        assertEquals(110.5, lv.prevClose, 0.001)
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

    // ---------- Yahoo live ----------

    @Test
    fun yahooLiveParsesQuoteAndOneHourChange() {
        val q = Repository.parseYahooLive(yahooLiveJson())!!
        assertEquals(352.27, q.live.price, 0.001)
        assertEquals(350.0, q.live.open, 0.001)
        assertEquals(353.845, q.live.high, 0.001)
        assertEquals(348.14, q.live.low, 0.001)
        assertEquals(354.05, q.prevClose!!, 0.001)
        assertEquals((352.27 - 350.0) / 350.0 * 100.0, q.change1h!!, 0.001)
        assertEquals(1_796_850_000_000L, q.marketTimeMillis)
    }

    @Test
    fun yahooLiveRejectsZeroPrice() {
        assertNull(Repository.parseYahooLive(yahooLiveJson(price = 0.0)))
    }

    @Test
    fun yahooLiveRejectsMissingChartResult() {
        assertNull(Repository.parseYahooLive("""{"chart":{"result":null,"error":"blocked"}}"""))
        assertNull(Repository.parseYahooLive("not json"))
    }

    @Test
    fun yahooLiveRejectsInconsistentDayRange() {
        assertNull(Repository.parseYahooLive(yahooLiveJson(price = 400.0, high = 353.0, low = 348.0)))
    }

    // ---------- Yahoo daily levels ----------

    @Test
    fun yahooDailyPicksPreviousCompletedDay() {
        val json = yahooDailyJson(
            Bar(LocalDate.of(2026, 12, 5), low = 99.0, high = 101.0, close = 100.0),
            Bar(LocalDate.of(2026, 12, 8), low = 109.0, high = 111.0, close = 110.0),
            Bar(LocalDate.of(2026, 12, 9), low = 119.0, high = 121.0, close = 120.0),
        )
        val lv = Repository.parseYahooDaily(json, LocalDate.of(2026, 12, 9))!!
        assertEquals(109.0, lv.support, 0.001)
        assertEquals(111.0, lv.resistance, 0.001)
        assertEquals(110.0, lv.prevClose, 0.001)
    }

    @Test
    fun yahooDailyUsesLastCompletedDayWhenTodayHasNoBar() {
        val json = yahooDailyJson(
            Bar(LocalDate.of(2026, 12, 8), low = 109.0, high = 111.0, close = 110.0),
            Bar(LocalDate.of(2026, 12, 9), low = 119.0, high = 121.0, close = 120.0),
        )
        val lv = Repository.parseYahooDaily(json, LocalDate.of(2026, 12, 10))!!
        assertEquals(119.0, lv.support, 0.001)
        assertEquals(121.0, lv.resistance, 0.001)
    }

    @Test
    fun yahooDailyReturnsNullWhenOnlyTodayIsPresent() {
        val json = yahooDailyJson(
            Bar(LocalDate.of(2026, 12, 9), low = 119.0, high = 121.0, close = 120.0),
        )
        assertNull(Repository.parseYahooDaily(json, LocalDate.of(2026, 12, 9)))
    }

    @Test
    fun yahooDailySkipsNullAndInvalidBars() {
        val json = """
            {"chart":{"result":[{
              "meta":{"exchangeTimezoneName":"America/New_York"},
              "timestamp":[${epoch(LocalDate.of(2026, 12, 8))},${epoch(LocalDate.of(2026, 12, 9))}],
              "indicators":{"quote":[{
                "high":[111.0,null],
                "low":[109.0,null],
                "close":[110.0,null]
              }]}
            }]}}
        """.trimIndent()
        val lv = Repository.parseYahooDaily(json, LocalDate.of(2026, 12, 9))!!
        assertEquals(109.0, lv.support, 0.001)
        assertEquals(111.0, lv.resistance, 0.001)
    }

    // ---------- Source selection / fallback ----------

    @Test
    fun stooqSourceWinsWhenAvailable() {
        val q = Repository.buildQuote(
            nvda,
            mapOf("NVDA" to Live(145.0, 140.0, 146.0, 139.0)),
            yahooQuote = { error("Yahoo must not be called when Stooq succeeds") },
            levelsProvider = { levels },
        )
        assertEquals(Repository.SOURCE_STOOQ, q.source)
        assertEquals(145.0, q.price, 0.001)
        assertEquals(Signal.CALL, q.signal)
    }

    @Test
    fun yahooSourceUsedWhenStooqMissing() {
        val yahoo = Repository.YahooQuote(
            Live(150.0, 145.0, 151.0, 144.0),
            prevClose = 141.0,
            change1h = 1.2,
            marketTimeMillis = 1_796_850_000_000L,
        )
        val q = Repository.buildQuote(
            nvda,
            stooq = null,
            yahooQuote = { yahoo },
            levelsProvider = { levels },
        )
        assertEquals(Repository.SOURCE_YAHOO, q.source)
        assertEquals(150.0, q.price, 0.001)
        assertEquals(1.2, q.change1h!!, 0.001)
        assertEquals(Signal.CALL, q.signal)
    }

    @Test
    fun mockSourceWhenBothRealProvidersFail() {
        val q = Repository.buildQuote(
            nvda,
            stooq = null,
            yahooQuote = { null },
            levelsProvider = { null },
        )
        assertEquals(Repository.SOURCE_MOCK, q.source)
        assertTrue(q.isValid)
        assertTrue(q.price > 0.0)
    }

    @Test
    fun estimatedLevelsAreClearlyLabelled() {
        val q = Repository.buildQuote(
            nvda,
            mapOf("NVDA" to Live(145.0, 140.0, 146.0, 139.0)),
            yahooQuote = { null },
            levelsProvider = { null },
        )
        assertEquals(Repository.SOURCE_STOOQ + Repository.ESTIMATED_LEVELS, q.source)
        assertTrue(q.isValid)
        assertEquals(Signal.CALL, q.signal)
    }

    @Test
    fun zeroPreviousCloseIsReplacedWithOpen() {
        val yahoo = Repository.YahooQuote(
            Live(150.0, 145.0, 151.0, 144.0),
            prevClose = 0.0,
            change1h = null,
            marketTimeMillis = 0L,
        )
        val q = Repository.buildQuote(
            nvda,
            stooq = null,
            yahooQuote = { yahoo },
            levelsProvider = { null },
        )
        assertEquals(145.0, q.prevClose, 0.001)
        assertTrue(q.isValid)
    }

    @Test
    fun mockQuoteIsValidAndLabelled() {
        val q = Repository.mockQuote(nvda)
        assertEquals(Repository.SOURCE_MOCK, q.source)
        assertTrue(q.isValid)
        assertTrue(q.support < q.resistance)
        assertTrue(q.price > 0.0)
    }

    @Test
    fun sourceLabelsAreExact() {
        assertEquals("DELAYED • Stooq", Repository.SOURCE_STOOQ)
        assertEquals("DELAYED • Yahoo", Repository.SOURCE_YAHOO)
        assertEquals("MOCK DATA", Repository.SOURCE_MOCK)
        assertFalse(Repository.SOURCE_MOCK.contains("LIVE"))
        assertFalse(Repository.SOURCE_YAHOO.contains("LIVE"))
        assertFalse(Repository.SOURCE_STOOQ.contains("LIVE"))
    }
}
