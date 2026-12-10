package com.mag7pulse.tracker

import com.mag7pulse.tracker.analysis.Candle
import com.mag7pulse.tracker.analysis.CandleSeries
import com.mag7pulse.tracker.analysis.IntradayClassification
import com.mag7pulse.tracker.analysis.IntradayFlag
import com.mag7pulse.tracker.analysis.IntradayInput
import com.mag7pulse.tracker.analysis.IntradayIntelligenceEngine
import com.mag7pulse.tracker.analysis.IntradayVolumeConfirmation
import com.mag7pulse.tracker.analysis.MarketAnalysisEngine
import com.mag7pulse.tracker.analysis.Timeframe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IntradaySupportBreakdownTest {
    private val today = TestData.todayEt()
    private val open = TestData.at(today, 9, 30)
    private val close = TestData.at(today, 16, 0)
    private val now = TestData.at(today, 11, 0)
    private val support = 713.0

    private fun bars(
        count: Int = 60,
        startPrice: Double = 724.0,
        step: Double = -0.4,
        recoveryAt: Int? = null,
        recoveryStep: Double = 0.5,
        volume: (Int) -> Double = { 1000.0 },
        extra: Candle? = null,
    ): CandleSeries {
        val duration = Timeframe.M1.durationMillis
        val lastStart = now - 2 * duration
        val first = lastStart - (count - 1) * duration
        val candles = (0 until count).map { i ->
            val closePrice = if (recoveryAt != null && i > recoveryAt) {
                startPrice + step * recoveryAt + recoveryStep * (i - recoveryAt)
            } else {
                startPrice + step * i
            }
            val openPrice = closePrice - step * 0.25
            val high = maxOf(openPrice, closePrice) + 0.4
            val low = minOf(openPrice, closePrice) - 0.4
            Candle(first + i * duration, openPrice, high, low, closePrice, volume(i))
        }.toMutableList()
        extra?.let { candles += it }
        return CandleSeries(Timeframe.M1, candles)
    }

    private fun intradayInput(
        series: CandleSeries = bars(volume = { if (it >= 29) 2400.0 else 1000.0 }),
        nowMillis: Long = now,
        provisional: Boolean = false,
    ) = IntradayInput(
        symbol = "SPY",
        nowMillis = nowMillis,
        sessionOpenMillis = open,
        sessionCloseMillis = close,
        previousDayHigh = 730.0,
        previousDayLow = support,
        previousDayClose = 720.0,
        oneMinute = series,
        fiveMinute = null,
        fifteenMinute = null,
        feedLabel = "IEX — partial-market real-time",
        providerTimestampMillis = nowMillis,
        retrievalTimestampMillis = nowMillis,
        provisional = provisional,
    )

    private fun dailyWait(): com.mag7pulse.tracker.analysis.SignalAnalysis {
        val flatDaily = TestData.series(Timeframe.DAILY, 260, 100.0, 0.0, now)
        val flatHourly = TestData.series(Timeframe.H1, 120, 100.0, 0.0, now)
        val flatM15 = TestData.series(Timeframe.M15, 80, 100.0, 0.0, now)
        val flatM5 = TestData.series(Timeframe.M5, 60, 100.0, 0.0, now)
        return MarketAnalysisEngine.analyze(
            TestData.input("SPY", 724.0, 730.0, support, flatDaily, flatHourly, flatM15, flatM5, now),
        )
    }

    private fun quote(analysis: com.mag7pulse.tracker.analysis.IntradayAnalysis): Quote = Quote(
        symbol = "SPY",
        name = "SPDR S&P 500 ETF Trust",
        price = 724.0,
        open = 724.0,
        dayHigh = 725.0,
        dayLow = 723.0,
        prevClose = 720.0,
        support = support,
        resistance = 730.0,
        change1h = null,
        source = "YAHOO",
        fetchedAtMillis = now,
        signalQuality = DataQuality.REALTIME,
        analysis = dailyWait(),
        intraday = analysis,
    )

    @Test
    fun spyScenarioConfirmsSupportBreakdownWithoutChangingDailyWait() {
        val daily = dailyWait()
        assertEquals(Signal.WAIT, daily.signal)

        val a = IntradayIntelligenceEngine.analyze(intradayInput())
        assertEquals(IntradayClassification.SUPPORT_BREAKDOWN, a.classification)
        assertTrue(a.supportBreakdownActive)
        assertFalse(a.falseBreakdown)
        assertEquals(support, a.supportLevel!!, 1e-9)
        assertEquals("Previous-day low", a.supportSource)
        assertEquals(713.0, a.supportLevel!!, 1e-9)
        assertTrue(a.lastPrice!! < support)
        assertTrue(a.supportBreakdownPercent!! < 0.0)
        assertTrue(a.change30m!! < -0.5)
        assertTrue(a.downwardMomentum)
        assertTrue(a.flags.contains(IntradayFlag.SUPPORT_BREAKDOWN))
        assertTrue(a.flags.contains(IntradayFlag.DOWNWARD_MOMENTUM))
        assertTrue(a.flags.contains(IntradayFlag.VOLUME_CONFIRMATION))
        assertTrue(a.isSignificantEvent)
        assertEquals("SUPPORT BREAKDOWN", a.dashboardLabel)
        assertEquals("SUPPORT BREAK", a.compactLabel)
        assertEquals(IntradayVolumeConfirmation.CONFIRMED, a.volumeConfirmation)
        assertNotNull(a.supportBreakdownAtMillis)
        assertNotNull(a.supportBreakdownConfirmedAtMillis)
        assertTrue(a.supportBreakdownConfirmedAtMillis!! >= a.supportBreakdownAtMillis!!)
        assertEquals(Timeframe.M1, a.usedTimeframe)
        assertTrue(a.feedLabel.contains("IEX"))

        val q = quote(a)
        assertEquals(Signal.WAIT, q.signal)
        assertEquals(IntradayClassification.SUPPORT_BREAKDOWN, q.intraday!!.classification)
        assertEquals("SUPPORT BREAKDOWN", q.intraday!!.dashboardLabel)
    }

    @Test
    fun priceApproachingSupportIsReportedWithoutClaimingBreakdown() {
        val a = IntradayIntelligenceEngine.analyze(
            intradayInput(series = bars(count = 60, startPrice = 724.0, step = -0.17, volume = { 1000.0 })),
        )
        assertEquals(IntradayClassification.SUPPORT_APPROACHING, a.classification)
        assertTrue(a.supportApproaching)
        assertFalse(a.supportBreakdownActive)
        assertTrue(a.supportDistancePercent!! in 0.0..0.5)
        assertTrue(a.flags.contains(IntradayFlag.SUPPORT_APPROACHING))
        assertTrue(a.isSignificantEvent)
        assertEquals("NEAR SUPPORT", a.compactLabel)
    }

    @Test
    fun brokenSupportRetestIsReportedWhileBreakdownRemainsActive() {
        val base = bars(count = 60, startPrice = 724.0, step = -0.4, volume = { 1000.0 })
        val candles = base.candles.toMutableList()
        val last = candles.last()
        candles[candles.lastIndex] = last.copy(open = 700.0, high = 713.2, low = 699.0, close = 712.0)
        val a = IntradayIntelligenceEngine.analyze(
            intradayInput(series = CandleSeries(Timeframe.M1, candles)),
        )
        assertEquals(IntradayClassification.SUPPORT_RETEST, a.classification)
        assertTrue(a.supportRetest)
        assertTrue(a.supportBreakdownActive)
        assertTrue(a.flags.contains(IntradayFlag.SUPPORT_RETEST))
        assertTrue(a.flags.contains(IntradayFlag.SUPPORT_BREAKDOWN))
        assertTrue(a.isSignificantEvent)
        assertEquals("SUPPORT RETEST", a.compactLabel)
    }

    @Test
    fun breakdownWithNormalVolumeIsReportedAsVolumeInsufficient() {
        val a = IntradayIntelligenceEngine.analyze(intradayInput(series = bars(volume = { 1000.0 })))
        assertEquals(IntradayClassification.SUPPORT_BREAKDOWN, a.classification)
        assertEquals(IntradayVolumeConfirmation.INSUFFICIENT, a.volumeConfirmation)
        assertFalse(a.flags.contains(IntradayFlag.VOLUME_CONFIRMATION))
        assertTrue(a.volumeConfirmationRatio!! < 1.2)
    }

    @Test
    fun incompleteCandleBelowSupportDoesNotConfirmBreakdown() {
        val completed = bars(count = 60, startPrice = 724.0, step = -0.1, volume = { 1000.0 })
        val incomplete = Candle(now - 30_000L, 700.0, 701.0, 699.0, 700.0, 9999.0)
        val a = IntradayIntelligenceEngine.analyze(
            intradayInput(
                series = CandleSeries(Timeframe.M1, completed.candles + incomplete),
                provisional = true,
            ),
        )
        assertFalse(a.supportBreakdownActive)
        assertFalse(a.falseBreakdown)
        assertTrue(a.flags.none { it == IntradayFlag.SUPPORT_BREAKDOWN })
        assertTrue(a.lastPrice!! > support)
    }

    @Test
    fun recoveryAboveSupportClearsActiveBreakdown() {
        val a = IntradayIntelligenceEngine.analyze(
            intradayInput(series = bars(recoveryAt = 31, recoveryStep = 0.5, volume = { 1000.0 })),
        )
        assertEquals(IntradayClassification.POSSIBLE_FALSE_BREAKDOWN, a.classification)
        assertFalse(a.supportBreakdownActive)
        assertTrue(a.falseBreakdown)
        assertTrue(a.supportRecovered)
        assertNotNull(a.supportRecoveryAtMillis)
        assertTrue(a.supportRecoveryPrice!! > support)
        assertTrue(a.supportRecoveryPercent!! > 0.0)
        assertTrue(a.flags.contains(IntradayFlag.POSSIBLE_FALSE_BREAKDOWN))
        assertFalse(a.flags.contains(IntradayFlag.SUPPORT_BREAKDOWN))
    }

    @Test
    fun staleBarsCannotConfirmSupportBreakdown() {
        val a = IntradayIntelligenceEngine.analyze(intradayInput(nowMillis = now + 10 * 60_000L))
        assertEquals(IntradayClassification.INSUFFICIENT_DATA, a.classification)
        assertFalse(a.supportBreakdownActive)
        assertFalse(a.falseBreakdown)
        assertEquals(null, a.supportLevel)
    }

    @Test
    fun missingBarsCannotConfirmSupportBreakdown() {
        val a = IntradayIntelligenceEngine.analyze(intradayInput(series = bars(count = 10)))
        assertEquals(IntradayClassification.INSUFFICIENT_DATA, a.classification)
        assertFalse(a.supportBreakdownActive)
        assertFalse(a.falseBreakdown)
    }
}
