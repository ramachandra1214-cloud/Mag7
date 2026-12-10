package com.mag7pulse.tracker.analysis

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Deterministic technical indicators. Every value at index i uses only data at
 * or before i. No function reads future bars.
 */
object TechnicalIndicatorCalculator {
    fun sma(values: List<Double>, period: Int): List<Double?> {
        if (period <= 0 || values.isEmpty()) return List(values.size) { null }
        val out = MutableList<Double?>(values.size) { null }
        var sum = 0.0
        for (i in values.indices) {
            sum += values[i]
            if (i >= period) sum -= values[i - period]
            if (i >= period - 1) out[i] = sum / period
        }
        return out
    }

    fun ema(values: List<Double>, period: Int): List<Double?> {
        if (period <= 0 || values.isEmpty()) return List(values.size) { null }
        val out = MutableList<Double?>(values.size) { null }
        if (values.size < period) return out
        val seed = values.take(period).average()
        out[period - 1] = seed
        val alpha = 2.0 / (period + 1.0)
        var prev = seed
        for (i in period until values.size) {
            prev = values[i] * alpha + prev * (1.0 - alpha)
            out[i] = prev
        }
        return out
    }

    fun rsi(values: List<Double>, period: Int = 14): List<Double?> {
        val out = MutableList<Double?>(values.size) { null }
        if (values.size <= period || period <= 0) return out
        var gain = 0.0
        var loss = 0.0
        for (i in 1..period) {
            val d = values[i] - values[i - 1]
            if (d >= 0) gain += d else loss += -d
        }
        var avgGain = gain / period
        var avgLoss = loss / period
        out[period] = if (avgLoss == 0.0) 100.0 else 100.0 - 100.0 / (1.0 + avgGain / avgLoss)
        for (i in period + 1 until values.size) {
            val d = values[i] - values[i - 1]
            val g = if (d > 0) d else 0.0
            val l = if (d < 0) -d else 0.0
            avgGain = (avgGain * (period - 1) + g) / period
            avgLoss = (avgLoss * (period - 1) + l) / period
            out[i] = if (avgLoss == 0.0) 100.0 else 100.0 - 100.0 / (1.0 + avgGain / avgLoss)
        }
        return out
    }

    data class MacdResult(
        val line: List<Double?>,
        val signal: List<Double?>,
        val histogram: List<Double?>,
    )

    fun macd(values: List<Double>, fast: Int = 12, slow: Int = 26, signalPeriod: Int = 9): MacdResult {
        val fastEma = ema(values, fast)
        val slowEma = ema(values, slow)
        val line = List(values.size) { i ->
            val f = fastEma[i]
            val s = slowEma[i]
            if (f != null && s != null) f - s else null
        }
        val compact = line.filterNotNull()
        val compactSignal = ema(compact, signalPeriod)
        val signal = MutableList<Double?>(values.size) { null }
        var j = 0
        for (i in line.indices) {
            if (line[i] != null) {
                signal[i] = compactSignal.getOrNull(j)
                j++
            }
        }
        val histogram = List(values.size) { i ->
            val l = line[i]
            val s = signal[i]
            if (l != null && s != null) l - s else null
        }
        return MacdResult(line, signal, histogram)
    }

    fun trueRange(candles: List<Candle>): List<Double> =
        candles.mapIndexed { i, c ->
            if (i == 0) c.high - c.low
            else maxOf(c.high - c.low, abs(c.high - candles[i - 1].close), abs(c.low - candles[i - 1].close))
        }

    fun atr(candles: List<Candle>, period: Int = 14): List<Double?> {
        val tr = trueRange(candles)
        val out = MutableList<Double?>(candles.size) { null }
        if (tr.size < period || period <= 0) return out
        var prev = tr.take(period).average()
        out[period - 1] = prev
        for (i in period until tr.size) {
            prev = (prev * (period - 1) + tr[i]) / period
            out[i] = prev
        }
        return out
    }

    data class BollingerResult(
        val middle: List<Double?>,
        val upper: List<Double?>,
        val lower: List<Double?>,
        val width: List<Double?>,
    )

    fun bollinger(values: List<Double>, period: Int = 20, multiplier: Double = 2.0): BollingerResult {
        val mid = sma(values, period)
        val upper = MutableList<Double?>(values.size) { null }
        val lower = MutableList<Double?>(values.size) { null }
        val width = MutableList<Double?>(values.size) { null }
        for (i in values.indices) {
            val m = mid[i] ?: continue
            val window = values.subList(i - period + 1, i + 1)
            val variance = window.sumOf { (it - m) * (it - m) } / period
            val sd = sqrt(variance)
            upper[i] = m + multiplier * sd
            lower[i] = m - multiplier * sd
            width[i] = if (m > 0.0) (2.0 * multiplier * sd) / m else null
        }
        return BollingerResult(mid, upper, lower, width)
    }

    data class AdxResult(
        val adx: List<Double?>,
        val plusDi: List<Double?>,
        val minusDi: List<Double?>,
    )

    fun adx(candles: List<Candle>, period: Int = 14): AdxResult {
        val n = candles.size
        val adxOut = MutableList<Double?>(n) { null }
        val plusOut = MutableList<Double?>(n) { null }
        val minusOut = MutableList<Double?>(n) { null }
        if (n <= period) return AdxResult(adxOut, plusOut, minusOut)
        val tr = trueRange(candles)
        val plusDm = MutableList(n) { 0.0 }
        val minusDm = MutableList(n) { 0.0 }
        for (i in 1 until n) {
            val up = candles[i].high - candles[i - 1].high
            val down = candles[i - 1].low - candles[i].low
            plusDm[i] = if (up > down && up > 0) up else 0.0
            minusDm[i] = if (down > up && down > 0) down else 0.0
        }
        var trSm = tr.drop(1).take(period).sum()
        var plusSm = plusDm.drop(1).take(period).sum()
        var minusSm = minusDm.drop(1).take(period).sum()
        fun di(): Pair<Double, Double> {
            val p = if (trSm > 0) 100.0 * plusSm / trSm else 0.0
            val m = if (trSm > 0) 100.0 * minusSm / trSm else 0.0
            return p to m
        }
        var dxSum = 0.0
        var dxCount = 0
        for (i in period until n) {
            if (i > period) {
                trSm = trSm - trSm / period + tr[i]
                plusSm = plusSm - plusSm / period + plusDm[i]
                minusSm = minusSm - minusSm / period + minusDm[i]
            }
            val (p, m) = di()
            plusOut[i] = p
            minusOut[i] = m
            val denom = p + m
            val dx = if (denom > 0) 100.0 * abs(p - m) / denom else 0.0
            dxSum += dx
            dxCount++
            if (dxCount == period) {
                adxOut[i] = dxSum / period
            } else if (dxCount > period) {
                adxOut[i] = ((adxOut[i - 1] ?: dxSum / dxCount) * (period - 1) + dx) / period
            }
        }
        return AdxResult(adxOut, plusOut, minusOut)
    }

    fun roc(values: List<Double>, period: Int): Double? {
        if (period <= 0 || values.size <= period) return null
        val prev = values[values.size - 1 - period]
        return if (prev > 0.0) (values.last() - prev) / prev * 100.0 else null
    }

    fun relativeVolume(volumes: List<Double>, period: Int = 20): Double? {
        if (volumes.size < period + 1) return null
        val avg = volumes.dropLast(1).takeLast(period).filter { it > 0.0 }.average().takeIf { it.isFinite() && it > 0.0 }
            ?: return null
        return volumes.last() / avg
    }

    fun vwap(candles: List<Candle>): Double? {
        var pv = 0.0
        var v = 0.0
        for (c in candles) {
            if (c.volume <= 0.0) continue
            pv += c.typicalPrice * c.volume
            v += c.volume
        }
        return if (v > 0.0) pv / v else null
    }

    fun swingHighs(candles: List<Candle>, lookback: Int = 2): List<Double> {
        if (candles.size < lookback * 2 + 1) return emptyList()
        return (lookback until candles.size - lookback).mapNotNull { i ->
            val h = candles[i].high
            val isSwing = (i - lookback until i).all { candles[it].high < h } &&
                (i + 1..i + lookback).all { candles[it].high < h }
            if (isSwing) h else null
        }
    }

    fun swingLows(candles: List<Candle>, lookback: Int = 2): List<Double> {
        if (candles.size < lookback * 2 + 1) return emptyList()
        return (lookback until candles.size - lookback).mapNotNull { i ->
            val l = candles[i].low
            val isSwing = (i - lookback until i).all { candles[it].low > l } &&
                (i + 1..i + lookback).all { candles[it].low > l }
            if (isSwing) l else null
        }
    }

    fun slope(values: List<Double?>, lookback: Int = 5): Double? {
        val compact = values.takeLast(lookback).mapNotNull { it }
        if (compact.size < 2) return null
        val first = compact.first()
        val last = compact.last()
        return if (first > 0.0) (last - first) / first * 100.0 else null
    }

    fun last(values: List<Double?>): Double? = values.lastOrNull { it != null }

    fun lastFinite(values: List<Double?>): Double? = values.lastOrNull { it != null && it.isFinite() }
}
