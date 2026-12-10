package com.mag7pulse.tracker

import com.mag7pulse.tracker.analysis.Candle
import com.mag7pulse.tracker.analysis.CandleSeries
import com.mag7pulse.tracker.analysis.Timeframe
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

object TestData {
    val NY: ZoneId = ZoneId.of("America/New_York")

    fun series(
        timeframe: Timeframe,
        count: Int,
        startPrice: Double = 100.0,
        step: Double = 0.5,
        now: Long = System.currentTimeMillis(),
        volume: Double = 1_000.0,
        lastVolumeMultiplier: Double = 3.0,
    ): CandleSeries {
        val duration = timeframe.durationMillis
        val lastStart = now - 2 * duration
        val first = lastStart - (count - 1) * duration
        val candles = (0 until count).map { i ->
            val close = startPrice + step * i
            val open = close - step * 0.4
            val high = maxOf(open, close) + 1.0
            val low = minOf(open, close) - 1.0
            val v = if (i == count - 1) volume * lastVolumeMultiplier else volume
            Candle(first + i * duration, open, high, low, close, v)
        }
        return CandleSeries(timeframe, candles)
    }

    fun input(
        symbol: String = "AAPL",
        price: Double,
        previousDayHigh: Double,
        previousDayLow: Double,
        daily: CandleSeries? = null,
        hourly: CandleSeries? = null,
        m15: CandleSeries? = null,
        m5: CandleSeries? = null,
        now: Long = System.currentTimeMillis(),
        previousClose: Double? = null,
    ) = com.mag7pulse.tracker.analysis.AnalysisInput(
        symbol = symbol,
        nowMillis = now,
        regularPrice = price,
        previousClose = previousClose ?: (previousDayLow + previousDayHigh) / 2,
        previousDayHigh = previousDayHigh,
        previousDayLow = previousDayLow,
        daily = daily,
        hourly = hourly,
        m15 = m15,
        m5 = m5,
        regularTimestampMillis = now,
    )

    fun yahooChartJson(
        price: Double = 150.0,
        prevClose: Double = 145.0,
        regularTime: Long,
        bars: List<Triple<Long, Double, Double>>,
        hasPrePost: Boolean = true,
    ): String {
        val ts = bars.joinToString(",") { (it.first / 1000).toString() }
        val opens = bars.joinToString(",") { it.second.toString() }
        val closes = bars.joinToString(",") { it.third.toString() }
        val highs = bars.joinToString(",") { maxOf(it.second, it.third).toString() }
        val lows = bars.joinToString(",") { minOf(it.second, it.third).toString() }
        val volumes = bars.joinToString(",") { "1000" }
        return """
            {"chart":{"result":[{
              "meta":{
                "regularMarketPrice":$price,
                "chartPreviousClose":$prevClose,
                "regularMarketDayHigh":${price + 1},
                "regularMarketDayLow":${price - 1},
                "regularMarketTime":${regularTime / 1000},
                "hasPrePostMarketData":$hasPrePost,
                "exchangeTimezoneName":"America/New_York"
              },
              "timestamp":[$ts],
              "indicators":{"quote":[{
                "open":[$opens],"high":[$highs],"low":[$lows],"close":[$closes],"volume":[$volumes]
              }]}
            }]}}
        """.trimIndent()
    }

    fun at(date: LocalDate, hour: Int, minute: Int = 0): Long =
        date.atTime(LocalTime.of(hour, minute)).atZone(NY).toInstant().toEpochMilli()

    fun todayEt(): LocalDate = Instant.now().atZone(NY).toLocalDate()
}
