package com.mag7pulse.tracker

import com.mag7pulse.tracker.analysis.CandleSeries
import com.mag7pulse.tracker.analysis.Timeframe
import java.time.LocalDate

object V16TestData {
    val today: LocalDate = TestData.todayEt()
    val now: Long = TestData.at(today, 11, 0)

    fun yahooQuote(symbol: String = "AAPL", withIntraday: Boolean = true): Quote {
        val bars = (0 until 60).map { i ->
            val close = 100.0 + i * 0.02
            Triple(now - (61L - i) * 60_000L, close - 0.01, close)
        }
        val chart = YahooChartParser.parseChart(
            TestData.yahooChartJson(
                price = bars.last().third,
                prevClose = 100.0,
                regularTime = now - 30_000L,
                bars = bars,
            ),
            now,
        )!!
        val daily = TestData.series(Timeframe.DAILY, 80, 100.0, 0.1, now)
        val hourly = TestData.series(Timeframe.H1, 40, 100.0, 0.1, now)
        val m15 = TestData.series(Timeframe.M15, 40, 100.0, 0.1, now)
        val m5 = TestData.series(Timeframe.M5, 40, 100.0, 0.1, now)
        val q = Repository.buildQuote(
            Ticker(symbol, symbol, 100.0),
            stooq = null,
            chart = chart,
            levels = Levels(99.0, 101.0, 100.0, today.minusDays(1)),
            daily = daily,
            hourly = hourly,
            m15 = m15,
            m5 = m5,
            now = now,
            session = TradingSession.REGULAR,
        )
        return if (withIntraday) q else q.copy(
            intraday = null,
            intradayProvider = IntradayProvider.NONE,
            intradayQuality = DataQuality.UNAVAILABLE,
            intradayReason = "test: no Yahoo candles",
        )
    }

    fun quoteWithSignal(
        symbol: String = "AAPL",
        signal: Signal,
        freshness: FreshnessState = FreshnessState.FRESH,
        nowMillis: Long = now,
    ): Quote {
        val price = when (signal) {
            Signal.CALL -> 112.0
            Signal.PUT -> 88.0
            Signal.WAIT -> 100.0
        }
        val fresh = QuoteFreshness(
            state = freshness,
            timestampMillis = nowMillis - 30_000L,
            ageMillis = if (freshness == FreshnessState.UNAVAILABLE) null else 30_000L,
            thresholdMillis = 60_000L,
            session = TradingSession.REGULAR,
            reason = when (freshness) {
                FreshnessState.STALE -> "test stale quote"
                FreshnessState.UNAVAILABLE -> "test provider timestamp is missing"
                FreshnessState.DELAYED -> "test delayed quote"
                FreshnessState.FRESH -> "test fresh quote"
            },
        )
        return Quote(
            symbol = symbol,
            name = symbol,
            price = price,
            open = price,
            dayHigh = price + 1.0,
            dayLow = price - 1.0,
            prevClose = 100.0,
            support = 90.0,
            resistance = 110.0,
            change1h = null,
            source = Sources.YAHOO,
            display = PriceSnapshot(
                TradingSession.REGULAR, price, null, nowMillis - 30_000L,
                Sources.YAHOO, DataQuality.DELAYED, null, freshness,
            ),
            signalSource = Sources.YAHOO,
            signalQuality = DataQuality.DELAYED,
            freshness = fresh,
            refreshAttempted = true,
            lastRefreshSuccessMillis = nowMillis - 30_000L,
        )
    }

    fun series(timeframe: Timeframe, count: Int = 40, nowMillis: Long = now): CandleSeries =
        TestData.series(timeframe, count, 100.0, 0.1, nowMillis)
}
