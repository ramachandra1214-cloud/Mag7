package com.mag7pulse.tracker

import java.time.Instant

/** Merges Alpaca IEX streaming ticks into the Yahoo/Stooq REST snapshot. */
object MarketDataMerger {
    private const val REGULAR_FRESH_MS = 90_000L
    private const val EXTENDED_FRESH_MS = 120_000L
    private const val OVERNIGHT_FRESH_MS = 15 * 60_000L

    fun merge(
        base: Quote,
        ticks: Map<String, AlpacaTick>,
        now: Long = System.currentTimeMillis(),
    ): Quote {
        val session = SessionClock.sessionAt(Instant.ofEpochMilli(now))
        val tick = ticks[base.symbol]
        val stream = tick?.let { snapshotFor(it, session, now) }
        val streamSession = stream?.session

        val display = when {
            stream == null -> base.display
            session == TradingSession.PRE_MARKET && streamSession == TradingSession.PRE_MARKET ->
                newer(stream, base.display)
            session == TradingSession.AFTER_HOURS && streamSession == TradingSession.AFTER_HOURS ->
                newer(stream, base.afterHours)
            session == TradingSession.OVERNIGHT && streamSession == TradingSession.OVERNIGHT ->
                newer(stream, base.overnight)
            session == TradingSession.REGULAR && streamSession == TradingSession.REGULAR ->
                newer(stream, base.display)
            else -> base.display
        }

        val pre = if (session == TradingSession.PRE_MARKET && streamSession == TradingSession.PRE_MARKET) {
            newer(stream, base.preMarket)
        } else {
            base.preMarket
        }
        val after = if (session == TradingSession.AFTER_HOURS && streamSession == TradingSession.AFTER_HOURS) {
            newer(stream, base.afterHours)
        } else {
            base.afterHours
        }
        val overnight = if (session == TradingSession.OVERNIGHT && streamSession == TradingSession.OVERNIGHT) {
            newer(stream, base.overnight)
        } else {
            base.overnight
        }

        return base.copy(
            display = display,
            preMarket = pre,
            afterHours = after,
            overnight = overnight,
            marketState = session.name,
        )
    }

    private fun snapshotFor(tick: AlpacaTick, session: TradingSession, now: Long): PriceSnapshot? {
        val price = tick.effectivePrice ?: return null
        val tickSession = when {
            tick.feed == AlpacaFeed.OVERNIGHT -> TradingSession.OVERNIGHT
            session == TradingSession.PRE_MARKET -> TradingSession.PRE_MARKET
            session == TradingSession.AFTER_HOURS -> TradingSession.AFTER_HOURS
            else -> TradingSession.REGULAR
        }
        val ts = tick.timestampMillis
        val age = ts?.let { now - it }
        val maxAge = when (tickSession) {
            TradingSession.OVERNIGHT -> OVERNIGHT_FRESH_MS
            TradingSession.REGULAR -> REGULAR_FRESH_MS
            else -> EXTENDED_FRESH_MS
        }
        val fresh = age != null && age in -5_000L..maxAge
        val quality = when {
            tick.feed == AlpacaFeed.OVERNIGHT && tick.kind == AlpacaTickKind.QUOTE ->
                DataQuality.INDICATIVE
            tick.feed == AlpacaFeed.OVERNIGHT -> DataQuality.DELAYED
            fresh -> DataQuality.REALTIME
            else -> DataQuality.STALE
        }
        val source = if (tick.feed == AlpacaFeed.OVERNIGHT) Sources.OVERNIGHT else Sources.IEX
        val note = if (tick.feed == AlpacaFeed.OVERNIGHT) {
            if (tick.kind == AlpacaTickKind.QUOTE) "Indicative quote" else "15-minute delayed trade"
        } else {
            Sources.IEX_ONLY
        }
        return PriceSnapshot(tickSession, price, null, ts, source, quality, note)
    }

    private fun newer(a: PriceSnapshot?, b: PriceSnapshot?): PriceSnapshot? {
        if (a == null) return b
        if (b == null) return a
        val at = a.timestampMillis ?: 0L
        val bt = b.timestampMillis ?: 0L
        if (a.quality == DataQuality.STALE && b.quality != DataQuality.STALE) return b
        if (b.quality == DataQuality.STALE && a.quality != DataQuality.STALE) return a
        return if (at >= bt) a else b
    }
}
