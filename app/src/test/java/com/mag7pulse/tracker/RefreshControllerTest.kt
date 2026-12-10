package com.mag7pulse.tracker

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RefreshControllerTest {
    @Test
    fun duplicateRefreshWhileRunningIsIgnored() = runTest {
        val gate = CompletableDeferred<FetchResult>()
        var calls = 0
        val controller = RefreshController(
            scope = this,
            fetch = { calls++; gate.await() },
            onSuccess = { _, _ -> },
        )
        controller.refreshNow()
        runCurrent()
        controller.refreshNow()
        runCurrent()
        assertEquals(1, calls)
        assertTrue(controller.state.value.isRefreshing)
        gate.complete(FetchResult(emptyList()))
        runCurrent()
        assertFalse(controller.state.value.isRefreshing)
        assertEquals(1, calls)
    }

    @Test
    fun successUpdatesLastSuccessAndWarnings() = runTest {
        var successAt = 0L
        val controller = RefreshController(
            scope = this,
            fetch = { FetchResult(emptyList(), listOf("Yahoo unavailable")) },
            onSuccess = { _, now -> successAt = now },
            clock = { 1_000L },
        )
        controller.refreshNow()
        runCurrent()
        assertEquals(1_000L, successAt)
        assertEquals(1_000L, controller.state.value.lastSuccessMillis)
        assertEquals(listOf("Yahoo unavailable"), controller.state.value.warnings)
        assertEquals(null, controller.state.value.lastError)
    }

    @Test
    fun partialFailureKeepsPreviousSuccessfulCycleTimestamp() = runTest {
        var fail = false
        val controller = RefreshController(
            scope = this,
            fetch = {
                if (fail) FetchResult(emptyList(), failures = mapOf("AAPL" to "no data"))
                else FetchResult(emptyList())
            },
            onSuccess = { _, _ -> },
            clock = { 2_000L },
        )
        controller.refreshNow()
        runCurrent()
        assertEquals(2_000L, controller.state.value.lastSuccessMillis)

        fail = true
        controller.refreshNow()
        runCurrent()
        assertEquals(2_000L, controller.state.value.lastSuccessMillis)
        assertTrue(controller.state.value.lastError!!.contains("1 ticker"))
        assertFalse(controller.state.value.lastCycleComplete)
    }

    @Test
    fun failureKeepsLastSuccessAndSetsError() = runTest {
        var fail = false
        val controller = RefreshController(
            scope = this,
            fetch = { if (fail) error("network down") else FetchResult(emptyList()) },
            onSuccess = { _, _ -> },
            clock = { 3_000L },
        )
        controller.refreshNow()
        runCurrent()
        assertEquals(3_000L, controller.state.value.lastSuccessMillis)

        fail = true
        controller.refreshNow()
        runCurrent()
        assertEquals(3_000L, controller.state.value.lastSuccessMillis)
        assertEquals("network down", controller.state.value.lastError)
        assertFalse(controller.state.value.isRefreshing)
    }

    @Test
    fun autoRefreshRunsEveryThirtySecondsAndTracksActive() = runTest {
        var calls = 0
        val diagnostics = DiagnosticsTracker(clock = { 0L })
        val controller = RefreshController(
            scope = this,
            fetch = { calls++; FetchResult(emptyList()) },
            onSuccess = { _, _ -> },
            intervalMs = 30_000L,
            diagnostics = diagnostics,
        )
        controller.startAutoRefresh()
        runCurrent()
        assertEquals(1, calls)
        assertTrue(diagnostics.state.value.autoRefreshActive)
        advanceTimeBy(30_000L)
        runCurrent()
        assertEquals(2, calls)
        controller.stop()
        assertFalse(diagnostics.state.value.autoRefreshActive)
    }


    @Test
    fun manualRefreshRunsWhileAutoRefreshRemainsActive() = runTest {
        var calls = 0
        val diagnostics = DiagnosticsTracker(clock = { 0L })
        val controller = RefreshController(
            scope = this,
            fetch = { calls++; FetchResult(emptyList()) },
            onSuccess = { _, _ -> },
            intervalMs = 30_000L,
            diagnostics = diagnostics,
        )
        controller.startAutoRefresh()
        runCurrent()
        assertEquals(1, calls)
        assertTrue(diagnostics.state.value.autoRefreshActive)

        controller.refreshNow()
        runCurrent()
        assertEquals(2, calls)
        assertTrue(diagnostics.state.value.autoRefreshActive)

        advanceTimeBy(30_000L)
        runCurrent()
        assertEquals(3, calls)
        controller.stop()
        assertFalse(diagnostics.state.value.autoRefreshActive)
    }

    @Test
    fun diagnosticsTracksPerTickerSuccessAndFailure() = runTest {
        val diagnostics = DiagnosticsTracker(clock = { 100L })
        val controller = RefreshController(
            scope = this,
            fetch = {
                diagnostics.markFetching("AAPL", 101L)
                diagnostics.markSuccess("AAPL", Sources.YAHOO, Sources.YAHOO_PRE, 10L, 20L, 102L)
                diagnostics.markFetching("MSFT", 101L)
                diagnostics.markFailed("MSFT", "NO_DATA", "no price", 103L)
                FetchResult(emptyList(), failures = mapOf("MSFT" to "no price"))
            },
            onSuccess = { _, _ -> },
            clock = { 200L },
            diagnostics = diagnostics,
        )
        controller.refreshNow()
        runCurrent()
        val s = diagnostics.state.value
        assertEquals(RefreshStatus.SUCCESS, s.tickers.getValue("AAPL").status)
        assertEquals(RefreshStatus.FAILED, s.tickers.getValue("MSFT").status)
        assertEquals("NO_DATA", s.tickers.getValue("MSFT").lastErrorCategory)
        assertEquals(1, s.successfulTickers)
        assertEquals(1, s.failedTickers)
        assertFalse(s.isRefreshing)
        assertEquals(200L, s.finishedAtMillis)
        assertEquals(0L, s.durationMs)
    }
}
