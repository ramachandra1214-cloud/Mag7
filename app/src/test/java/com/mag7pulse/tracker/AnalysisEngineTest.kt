package com.mag7pulse.tracker

import com.mag7pulse.tracker.analysis.AnalysisConfig
import com.mag7pulse.tracker.analysis.Candle
import com.mag7pulse.tracker.analysis.CandleSeries
import com.mag7pulse.tracker.analysis.FactorWeights
import com.mag7pulse.tracker.analysis.MarketAnalysisEngine
import com.mag7pulse.tracker.analysis.MarketDataValidator
import com.mag7pulse.tracker.analysis.MarketRegime
import com.mag7pulse.tracker.analysis.Timeframe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AnalysisEngineTest {
    private val now = System.currentTimeMillis()

    private fun bullishInput(symbol: String = "AAPL") = TestData.input(
        symbol = symbol,
        price = 232.0,
        previousDayHigh = 230.5,
        previousDayLow = 228.5,
        daily = TestData.series(Timeframe.DAILY, 260, 100.0, 0.5, now),
        hourly = TestData.series(Timeframe.H1, 120, 200.0, 0.25, now),
        m15 = TestData.series(Timeframe.M15, 80, 220.0, 0.12, now),
        m5 = TestData.series(Timeframe.M5, 60, 225.0, 0.08, now),
        now = now,
    )

    private fun bearishInput(symbol: String = "AAPL") = TestData.input(
        symbol = symbol,
        price = 168.0,
        previousDayHigh = 171.5,
        previousDayLow = 169.5,
        daily = TestData.series(Timeframe.DAILY, 260, 300.0, -0.5, now),
        hourly = TestData.series(Timeframe.H1, 120, 200.0, -0.25, now),
        m15 = TestData.series(Timeframe.M15, 80, 180.0, -0.12, now),
        m5 = TestData.series(Timeframe.M5, 60, 175.0, -0.08, now),
        now = now,
    )

    @Test fun strongBullishScenarioProducesCall() {
        val a = MarketAnalysisEngine.analyze(bullishInput())
        assertEquals(Signal.CALL, a.signal)
        assertTrue(a.bullishScore > a.bearishScore)
        assertTrue(a.confidence >= 55.0)
        assertTrue(a.reasonsFor.isNotEmpty())
        assertTrue(a.dataQualityScore >= 55.0)
    }

    @Test fun strongBearishScenarioProducesPut() {
        val a = MarketAnalysisEngine.analyze(bearishInput())
        assertEquals(Signal.PUT, a.signal)
        assertTrue(a.bearishScore > a.bullishScore)
        assertTrue(a.reasonsAgainst.isNotEmpty())
    }

    @Test fun sidewaysMarketProducesWait() {
        val flatDaily = TestData.series(Timeframe.DAILY, 260, 100.0, 0.0, now)
        val flatHourly = TestData.series(Timeframe.H1, 120, 100.0, 0.0, now)
        val flatM15 = TestData.series(Timeframe.M15, 80, 100.0, 0.0, now)
        val flatM5 = TestData.series(Timeframe.M5, 60, 100.0, 0.0, now)
        val a = MarketAnalysisEngine.analyze(
            TestData.input("SPY", 100.0, 101.0, 99.0, flatDaily, flatHourly, flatM15, flatM5, now),
        )
        assertEquals(Signal.WAIT, a.signal)
        assertTrue(a.reasonsAgainst.isNotEmpty())
    }

    @Test fun conflictingTimeframesProduceWait() {
        val input = TestData.input(
            price = 232.0,
            previousDayHigh = 230.5,
            previousDayLow = 228.5,
            daily = TestData.series(Timeframe.DAILY, 260, 100.0, 0.5, now),
            hourly = TestData.series(Timeframe.H1, 120, 240.0, -0.25, now),
            m15 = TestData.series(Timeframe.M15, 80, 220.0, 0.12, now),
            m5 = TestData.series(Timeframe.M5, 60, 225.0, 0.08, now),
            now = now,
        )
        assertEquals(Signal.WAIT, MarketAnalysisEngine.analyze(input).signal)
    }

    @Test fun highVolatilityProducesWait() {
        val base = TestData.series(Timeframe.DAILY, 260, 100.0, 0.0, now)
        val wild = base.copy(candles = base.candles.map {
            it.copy(high = it.close + 15.0, low = it.close - 15.0)
        })
        val a = MarketAnalysisEngine.analyze(
            TestData.input(
                price = 110.0, previousDayHigh = 115.0, previousDayLow = 85.0,
                daily = wild,
                hourly = TestData.series(Timeframe.H1, 120, 100.0, 0.0, now),
                m15 = TestData.series(Timeframe.M15, 80, 100.0, 0.0, now),
                m5 = TestData.series(Timeframe.M5, 60, 100.0, 0.0, now),
                now = now,
            ),
        )
        assertEquals(Signal.WAIT, a.signal)
        assertEquals(MarketRegime.HIGH_VOLATILITY, a.regime)
    }

    @Test fun missingVolumeProducesWait() {
        val a = MarketAnalysisEngine.analyze(
            TestData.input(
                price = 232.0, previousDayHigh = 230.5, previousDayLow = 228.5,
                daily = TestData.series(Timeframe.DAILY, 260, 100.0, 0.5, now, volume = 0.0, lastVolumeMultiplier = 0.0),
                hourly = TestData.series(Timeframe.H1, 120, 200.0, 0.25, now, volume = 0.0, lastVolumeMultiplier = 0.0),
                m15 = TestData.series(Timeframe.M15, 80, 220.0, 0.12, now, volume = 0.0, lastVolumeMultiplier = 0.0),
                m5 = TestData.series(Timeframe.M5, 60, 225.0, 0.08, now, volume = 0.0, lastVolumeMultiplier = 0.0),
                now = now,
            ),
        )
        assertEquals(Signal.WAIT, a.signal)
        assertTrue(a.unavailableFactors.contains("Volume"))
    }

    @Test fun missingRequiredTimeframeProducesWait() {
        val a = MarketAnalysisEngine.analyze(
            TestData.input(
                price = 232.0, previousDayHigh = 230.5, previousDayLow = 228.5,
                daily = TestData.series(Timeframe.DAILY, 260, 100.0, 0.5, now),
                now = now,
            ),
        )
        assertEquals(Signal.WAIT, a.signal)
    }

    @Test fun staleAndInvalidDataProduceWait() {
        val stale = TestData.series(Timeframe.DAILY, 260, 100.0, 0.5, now - 30L * 24 * 60 * 60_000L)
        val a = MarketAnalysisEngine.analyze(
            TestData.input(
                price = 232.0, previousDayHigh = 230.5, previousDayLow = 228.5,
                daily = stale, hourly = stale, m15 = stale, m5 = stale, now = now,
            ),
        )
        assertEquals(Signal.WAIT, a.signal)
    }

    @Test fun invalidCandlesProduceWait() {
        val daily = TestData.series(Timeframe.DAILY, 260, 100.0, 0.5, now)
        val invalid = daily.copy(candles = daily.candles.toMutableList().also {
            it[100] = it[100].copy(high = 0.0)
        })
        val a = MarketAnalysisEngine.analyze(
            TestData.input(
                price = 232.0, previousDayHigh = 230.5, previousDayLow = 228.5,
                daily = invalid,
                hourly = TestData.series(Timeframe.H1, 120, 200.0, 0.25, now),
                m15 = TestData.series(Timeframe.M15, 80, 220.0, 0.12, now),
                m5 = TestData.series(Timeframe.M5, 60, 225.0, 0.08, now),
                now = now,
            ),
        )
        assertEquals(Signal.WAIT, a.signal)
    }

    @Test fun allElevenTickersUseTheSameEngine() {
        TICKERS.forEach { t ->
            val a = MarketAnalysisEngine.analyze(bullishInput(t.symbol))
            assertEquals(t.symbol, Signal.CALL, a.signal)
        }
    }

    @Test fun previousCompletedDayLevelsIgnoreTodayBar() {
        val duration = Timeframe.DAILY.durationMillis
        val yesterday = now - duration
        val today = now - duration / 2
        val candles = listOf(
            Candle(yesterday, 100.0, 110.0, 90.0, 105.0, 1000.0),
            Candle(today, 105.0, 120.0, 95.0, 118.0, 1000.0),
        )
        val levels = Repository.levelsFromSeries(CandleSeries(Timeframe.DAILY, candles), now)
        assertEquals(90.0, levels!!.support, 1e-9)
        assertEquals(110.0, levels.resistance, 1e-9)
    }

    @Test fun extendedHoursNeverAffectSignal() {
        val base = Quote("AAPL", "Apple", 150.0, 140.0, 155.0, 145.0, 148.0, 140.0, 145.0, null, "YAHOO")
        val withExt = base.copy(
            preMarket = PriceSnapshot(TradingSession.PRE_MARKET, 999.0, null, now, "YAHOO PRE", DataQuality.DELAYED),
            afterHours = PriceSnapshot(TradingSession.AFTER_HOURS, 1.0, null, now, "YAHOO AFTER", DataQuality.DELAYED),
            overnight = PriceSnapshot(TradingSession.OVERNIGHT, 500.0, null, now, "YAHOO OVERNIGHT", DataQuality.DELAYED),
        )
        assertEquals(base.signal, withExt.signal)
    }

    @Test fun factorWeightsMustSumToOne() {
        val w = FactorWeights()
        assertEquals(1.0, w.dailyTrend + w.hourlyTrend + w.intradayTrend + w.momentum + w.volume + w.supportResistance + w.volatility, 1e-9)
        var threw = false
        try { FactorWeights(dailyTrend = 0.9) } catch (_: IllegalArgumentException) { threw = true }
        assertTrue(threw)
    }

    @Test fun validatorAcceptsSyntheticSeries() {
        assertTrue(MarketDataValidator.validate(TestData.series(Timeframe.DAILY, 60, now = now), now).valid)
        assertTrue(AnalysisConfig().minTimeframesForDirectional >= 1)
    }
}
