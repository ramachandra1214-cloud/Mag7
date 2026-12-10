package com.mag7pulse.tracker

import java.net.SocketTimeoutException
import java.net.UnknownHostException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QuoteRetentionTest {
    private val now = V16TestData.now

    private fun failedIncoming(symbol: String = "AAPL", message: String = "HTTP 503") =
        Repository.placeholderQuote(TICKERS.first { it.symbol == symbol }).copy(
            refreshAttempted = true,
            refreshError = message,
            lastRefreshFailedMillis = now + 30_000L,
        )

    @Test fun failedRefreshPreservesLastValidPriceAndSource() {
        val previous = V16TestData.quoteWithSignal("AAPL", Signal.CALL, FreshnessState.FRESH)
        val retained = Repository.retainLastKnown(previous, failedIncoming(), now + 30_000L, "HTTP 503")

        assertEquals(previous.displayPrice!!, retained.displayPrice!!, 0.001)
        assertEquals(previous.displaySource, retained.displaySource)
        assertEquals(previous.support, retained.support, 0.001)
        assertEquals(previous.resistance, retained.resistance, 0.001)
        assertEquals("HTTP 503", retained.refreshError)
        assertTrue(retained.refreshAttempted)
        assertTrue(retained.retainedAfterFailure)
        assertEquals(Signal.CALL, retained.signal)
    }

    @Test fun staleRetainedQuoteKeepsPriceButForcesWait() {
        val previous = V16TestData.quoteWithSignal("AAPL", Signal.CALL, FreshnessState.FRESH)
        val retained = Repository.retainLastKnown(
            previous,
            failedIncoming(message = "timeout"),
            now + 10 * 60_000L,
            "timeout",
        )

        assertEquals(previous.displayPrice!!, retained.displayPrice!!, 0.001)
        assertEquals(FreshnessState.STALE, retained.freshness?.state)
        assertEquals(DataQuality.STALE, retained.display?.quality)
        assertEquals(Signal.WAIT, retained.signal)
    }

    @Test fun successfulRecoveryReplacesRetainedQuote() {
        val previous = V16TestData.quoteWithSignal("AAPL", Signal.CALL, FreshnessState.FRESH)
        val retained = Repository.retainLastKnown(previous, failedIncoming(), now + 30_000L, "HTTP 503")
        val recovered = V16TestData.quoteWithSignal("AAPL", Signal.PUT, FreshnessState.FRESH, now + 60_000L)

        val result = Repository.retainLastKnown(retained, recovered, now + 60_000L, null)

        assertEquals(recovered.displayPrice!!, result.displayPrice!!, 0.001)
        assertNull(result.refreshError)
        assertEquals(Signal.PUT, result.signal)
        assertEquals(now + 60_000L, result.lastRefreshSuccessMillis)
    }

    @Test fun initialPlaceholderIsLoadingNotFailure() {
        val p = Repository.placeholderQuote(TICKERS.first())

        assertFalse(p.refreshAttempted)
        assertTrue(p.isInitialLoading)
        assertNull(p.refreshError)
        assertEquals(HomeDataState.INITIAL_LOADING, p.homeDataState())
        assertEquals("—", p.homeSummary().priceText)
    }

    @Test fun failedQuoteWithoutPreviousIsNoData() {
        val p = failedIncoming(message = "HTTP 503")

        assertFalse(p.isInitialLoading)
        assertFalse(p.retainedAfterFailure)
        assertEquals(HomeDataState.NO_DATA, p.homeDataState())
        assertEquals("—", p.homeSummary().priceText)
    }

    @Test fun retainedQuoteIsMarkedPartialFailure() {
        val previous = V16TestData.quoteWithSignal("AAPL", Signal.CALL, FreshnessState.FRESH)
        val retained = Repository.retainLastKnown(previous, failedIncoming(), now + 30_000L, "HTTP 503")

        assertEquals(HomeDataState.PARTIAL_FAILURE, retained.homeDataState())
        assertEquals("HTTP 503", retained.homeSummary().refreshError)
    }

    @Test fun mockFallbackIsClearlyLabelledAndNeverSignals() {
        val mock = Repository.mockQuote(TICKERS.first(), "HTTP 503", now)

        assertEquals(DataQuality.MOCK, mock.displayQuality)
        assertEquals("MOCK DATA", mock.display?.qualityLabel)
        assertEquals("MOCK DATA", mock.displaySource)
        assertEquals("$230.00", mock.homeSummary().priceText)
        assertEquals(HomeDataState.MOCK_FALLBACK, mock.homeDataState())
        assertEquals(Signal.WAIT, mock.signal)
        assertFalse(mock.signalAvailable)
        assertEquals("HTTP 503", mock.refreshError)
    }

    @Test fun mockFallbackIsUsedOnlyWhenNoLastValidQuoteExists() {
        val failed = failedIncoming(message = "HTTP 503")
        val mock = Repository.mockQuote(TICKERS.first(), "HTTP 503", now)
        val result = Repository.retainLastKnown(null, failed, now, "HTTP 503", mock)

        assertEquals(DataQuality.MOCK, result.displayQuality)
        assertEquals("MOCK DATA", result.displaySource)

        val previous = V16TestData.quoteWithSignal("AAPL", Signal.CALL, FreshnessState.FRESH)
        val retained = Repository.retainLastKnown(previous, failed, now, "HTTP 503", mock)
        assertEquals(Sources.YAHOO, retained.displaySource)
        assertFalse(retained.displayQuality == DataQuality.MOCK)

        val retainedMock = Repository.retainLastKnown(mock, failed, now + 60_000L, "HTTP 503", mock)
        assertEquals(DataQuality.MOCK, retainedMock.displayQuality)
        assertEquals(HomeDataState.MOCK_FALLBACK, retainedMock.homeDataState())
    }

    @Test fun aggregateHomeStateDistinguishesLoadingFailureAndPartialFailure() {
        val initial = TICKERS.map { Repository.placeholderQuote(it) }
        assertEquals(HomeOverallState.LOADING, homeOverallState(emptyList(), true))
        assertEquals(HomeOverallState.WAITING, homeOverallState(initial, false))

        val allFailed = initial.map { it.copy(refreshAttempted = true, refreshError = "HTTP 503") }
        assertEquals(HomeOverallState.ALL_FAILED, homeOverallState(allFailed, false))

        val mockAll = TICKERS.map { Repository.mockQuote(it, "HTTP 503", now) }
        assertEquals(HomeOverallState.MOCK_FALLBACK, homeOverallState(mockAll, false))

        val previous = V16TestData.quoteWithSignal("AAPL", Signal.CALL, FreshnessState.FRESH)
        val retained = Repository.retainLastKnown(previous, failedIncoming(), now + 30_000L, "HTTP 503")
        val partial = listOf(retained, allFailed[1])
        assertEquals(HomeOverallState.PARTIAL_FAILURE, homeOverallState(partial, false))

        val stale = V16TestData.quoteWithSignal("AAPL", Signal.CALL, FreshnessState.STALE)
        assertEquals(HomeOverallState.STALE, homeOverallState(listOf(stale), false))
    }

    @Test fun fetchErrorsAreClassifiedForDiagnostics() {
        assertEquals("HTTP", Repository.fetchErrorCategory(IllegalStateException("HTTP 429")))
        assertEquals("TIMEOUT", Repository.fetchErrorCategory(SocketTimeoutException("timeout")))
        assertEquals("NETWORK", Repository.fetchErrorCategory(UnknownHostException("no dns")))
        assertEquals("PARSER", Repository.fetchErrorCategory(IllegalStateException("could not parse chart")))
        assertEquals("FETCH", Repository.fetchErrorCategory(IllegalStateException("unexpected failure")))
    }
}
