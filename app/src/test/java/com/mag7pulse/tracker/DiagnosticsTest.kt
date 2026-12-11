package com.mag7pulse.tracker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DiagnosticsTest {
    @Test fun fullCycleRecordsLastSuccessOnlyWhenAllTickersSucceed() {
        val d = DiagnosticsTracker(clock = { 100L })
        d.beginRefresh(100L)
        TICKERS.forEachIndexed { i, t ->
            d.markFetching(t.symbol, 101L + i)
            d.markSuccess(t.symbol, Sources.YAHOO, Sources.YAHOO_PRE, 10L + i, 20L + i, 110L + i)
        }
        d.finishRefresh(200L)
        val s = d.state.value
        assertEquals(11, s.successfulTickers)
        assertEquals(0, s.failedTickers)
        assertEquals(200L, s.lastSuccessMillis)
        assertEquals(100L, s.durationMs)
        assertFalse(s.isRefreshing)
    }

    @Test fun partialCycleDoesNotReplaceLastSuccessfulRefresh() {
        val d = DiagnosticsTracker(clock = { 100L })
        d.beginRefresh(100L)
        TICKERS.forEach { t ->
            d.markFetching(t.symbol, 101L)
            d.markSuccess(t.symbol, Sources.YAHOO, null, 10L, null, 110L)
        }
        d.finishRefresh(200L)
        d.beginRefresh(300L)
        d.markFetching("AAPL", 301L)
        d.markFailed("AAPL", "FETCH", "network down", 302L)
        d.finishRefresh(400L, "network down")
        val s = d.state.value
        assertEquals(200L, s.lastSuccessMillis)
        assertEquals(1, s.failedTickers)
        assertEquals("network down", s.lastError)
    }

    @Test fun errorsAreSanitized() {
        val d = DiagnosticsTracker(clock = { 0L })
        d.beginRefresh(0L)
        d.markFailed("AAPL", "AUTH", "api_key=SECRET123 token:abc", 10L)
        val e = d.state.value.tickers.getValue("AAPL")
        assertTrue(e.lastError!!.contains("[redacted]"))
        assertFalse(e.lastError!!.contains("SECRET123"))
        assertFalse(e.lastError!!.contains("abc"))
    }

    @Test fun autoRefreshFlagIsRecorded() {
        val d = DiagnosticsTracker(clock = { 0L })
        assertFalse(d.state.value.autoRefreshActive)
        d.setAutoRefreshActive(true)
        assertTrue(d.state.value.autoRefreshActive)
        d.setAutoRefreshActive(false)
        assertFalse(d.state.value.autoRefreshActive)
    }

    @Test fun markAllFailedLeavesSuccessfulTickersAlone() {
        val d = DiagnosticsTracker(clock = { 0L })
        d.beginRefresh(0L)
        d.markFetching("AAPL", 1L)
        d.markSuccess("AAPL", Sources.YAHOO, null, 5L, null, 2L)
        d.markFetching("MSFT", 1L)
        d.markAllFailed("REFRESH", "network down", 10L)
        val s = d.state.value
        assertEquals(RefreshStatus.SUCCESS, s.tickers.getValue("AAPL").status)
        assertEquals(RefreshStatus.FAILED, s.tickers.getValue("MSFT").status)
    }

    @Test fun loggerRedactsAndBoundsEntries() {
        ProcessLogger.clear()
        ProcessLogger.log(LogCategory.ERROR, "secret=abc123 failed")
        val entry = ProcessLogger.entries.value.last()
        assertTrue(entry.message.contains("[redacted]"))
        assertFalse(entry.message.contains("abc123"))
        repeat(250) { ProcessLogger.log(LogCategory.REFRESH, "entry $it") }
        assertTrue(ProcessLogger.entries.value.size <= 200)
        ProcessLogger.clear()
    }

    @Test fun initialDiagnosticsListsAllElevenTickers() {
        val s = DiagnosticsTracker(clock = { 0L }).state.value
        assertEquals(11, s.tickers.size)
        assertEquals(11, s.totalTickers)
        assertNull(s.lastSuccessMillis)
        assertTrue(s.tickers.values.all { it.status == RefreshStatus.PENDING })
    }
}
