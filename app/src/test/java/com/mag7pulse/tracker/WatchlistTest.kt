package com.mag7pulse.tracker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchlistTest {
    private class MemoryStorage(
        var order: List<String> = emptyList(),
        var custom: List<String> = emptyList(),
    ) : WatchlistStorage {
        override fun loadOrder(): List<String> = order
        override fun saveOrder(order: List<String>) { this.order = order }
        override fun loadCustomSymbols(): List<String> = custom
        override fun saveCustomSymbols(symbols: List<String>) { custom = symbols }
    }

    private val defaultSymbols = listOf(
        "AAPL", "MSFT", "NVDA", "AMZN", "META", "GOOGL", "TSLA", "SPY", "GLD", "SLV", "VEEV",
    )

    @Test fun defaultWatchlistContainsAllElevenSymbols() {
        val repository = WatchlistRepository(MemoryStorage())
        assertEquals(defaultSymbols, repository.order())
        assertEquals(defaultSymbols, repository.tickers().map { it.symbol })
        assertEquals(11, repository.tickers().size)
    }

    @Test fun oldEightSymbolOrderGainsRestoredDefaultsWithoutLosingOrder() {
        val oldOrder = listOf("SPY", "NVDA", "AAPL", "MSFT", "AMZN", "META", "GOOGL", "TSLA")
        val repository = WatchlistRepository(MemoryStorage(order = oldOrder))
        assertEquals(oldOrder + listOf("GLD", "SLV", "VEEV"), repository.order())
        assertEquals(11, repository.tickers().size)
    }

    @Test fun addingValidTickerNormalizesAndAppendsIt() {
        val repository = WatchlistRepository(MemoryStorage())
        val result = repository.add(" brk.b ")
        assertTrue(result is AddTickerResult.Added)
        val added = result as AddTickerResult.Added
        assertEquals("BRK.B", added.ticker.symbol)
        assertTrue(added.ticker.isUserAdded)
        assertEquals("BRK.B", repository.order().last())
        assertEquals("BRK.B", repository.tickers().last().symbol)
    }

    @Test fun duplicateDefaultOrAddedSymbolIsRejected() {
        val repository = WatchlistRepository(MemoryStorage())
        assertTrue(repository.add(" aapl ") is AddTickerResult.Rejected)
        assertTrue(repository.add("AMD") is AddTickerResult.Added)
        assertTrue(repository.add("amd") is AddTickerResult.Rejected)
    }

    @Test fun emptyAndInvalidSymbolsAreRejected() {
        val repository = WatchlistRepository(MemoryStorage())
        listOf("", "  ", "123", "A B", "A.", "TOOLONGSYMBOL").forEach { value ->
            assertTrue("$value should be rejected", repository.add(value) is AddTickerResult.Rejected)
        }
        assertEquals(11, repository.tickers().size)
    }

    @Test fun addedTickerPersistsAcrossRepositoryRecreation() {
        val storage = MemoryStorage()
        val first = WatchlistRepository(storage)
        assertTrue(first.add("amd") is AddTickerResult.Added)

        val reopened = WatchlistRepository(storage)
        assertEquals(12, reopened.tickers().size)
        assertEquals("AMD", reopened.order().last())
        assertEquals(listOf("AMD"), reopened.customSymbols())
        assertTrue(reopened.tickers().last().isUserAdded)
    }

    @Test fun resetRestoresDefaultOrderButKeepsAddedSymbols() {
        val storage = MemoryStorage()
        val repository = WatchlistRepository(storage)
        repository.add("AMD")
        repository.move(repository.order().lastIndex, 0)
        assertEquals("AMD", repository.order().first())

        assertEquals(defaultSymbols + "AMD", repository.reset())
        assertEquals(defaultSymbols + "AMD", WatchlistRepository(storage).order())
    }

    @Test fun movingKeepsCustomSymbolAndOrderStable() {
        val repository = WatchlistRepository(MemoryStorage())
        repository.add("AMD")
        val moved = repository.move(repository.order().lastIndex, 0)
        assertEquals("AMD", moved.first())
        assertEquals(12, moved.size)
        assertEquals(moved, repository.reconcile())
    }

    @Test fun userAddedSymbolWithoutProviderDataGetsNoMockQuote() {
        val custom = Ticker("ZZZZ", "ZZZZ", 0.0, isUserAdded = true)
        val incoming = Repository.placeholderQuote(custom)
        val result = Repository.retainLastKnown(
            previous = null,
            incoming = incoming,
            now = V16TestData.now,
            failure = "No provider data — ZZZZ may be unsupported or unavailable from Stooq/Yahoo",
            fallback = null,
        )
        assertNull(result.displayPrice)
        assertNull(result.display)
        assertEquals(Sources.NONE, result.displaySource)
        assertFalse(result.displayQuality == DataQuality.MOCK)
        assertTrue(result.refreshError!!.contains("unsupported"))
    }

    @Test fun defaultSymbolStillHasExplicitMockFallback() {
        val mock = Repository.fallbackQuote(DEFAULT_TICKERS.first(), "HTTP 503", V16TestData.now)!!
        assertEquals(DataQuality.MOCK, mock.displayQuality)
        assertEquals("MOCK DATA", mock.displaySource)
        assertEquals(Signal.WAIT, mock.signal)
        assertNull(Repository.fallbackQuote(Ticker("ZZZZ", "ZZZZ", 0.0, isUserAdded = true), "HTTP 503", V16TestData.now))
    }

    @Test fun diagnosticsCanTrackAnAddedSymbolIndependently() {
        val diagnostics = DiagnosticsTracker(clock = { 0L })
        diagnostics.setTickers(listOf("AAPL", "AMD"))
        diagnostics.beginRefresh(1L)
        diagnostics.markFetching("AMD", 2L)
        diagnostics.markFailed("AMD", "NO_DATA", "unsupported symbol", 3L)
        val state = diagnostics.state.value
        assertEquals(2, state.totalTickers)
        assertEquals(RefreshStatus.FAILED, state.tickers.getValue("AMD").status)
        assertEquals(RefreshStatus.PENDING, state.tickers.getValue("AAPL").status)
    }

    @Test fun signalHistoryIsIndependentForAnAddedSymbol() {
        val store = InMemorySignalChangeStore()
        store.setPrevious("AMD", Signal.PUT)
        val events = SignalChangeTracker(store).evaluate(
            listOf(V16TestData.quoteWithSignal("AMD", Signal.CALL)),
            refreshComplete = true,
            nowMillis = V16TestData.now,
        )
        assertEquals(1, events.size)
        assertEquals("AMD", events.single().symbol)
        assertEquals(Signal.PUT, events.single().previous)
        assertEquals(Signal.CALL, events.single().current)
        assertEquals(Signal.CALL, store.previous("AMD"))
    }

    @Test fun everyWatchlistSymbolHasAnIndependentDetailNavigationTarget() {
        val quotes = DEFAULT_TICKERS.map { Repository.placeholderQuote(it) }
        assertEquals(11, quotes.size)
        DEFAULT_TICKERS.forEach { ticker ->
            assertEquals(ticker.symbol, AppNavigation.selectedQuote(quotes, ticker.symbol)?.symbol)
        }
    }
}
