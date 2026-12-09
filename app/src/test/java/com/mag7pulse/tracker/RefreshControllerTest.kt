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
    fun failureKeepsLastSuccessAndSetsError() = runTest {
        var fail = false
        val controller = RefreshController(
            scope = this,
            fetch = {
                if (fail) error("network down") else FetchResult(emptyList())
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
        assertEquals("network down", controller.state.value.lastError)
        assertFalse(controller.state.value.isRefreshing)
    }

    @Test
    fun autoRefreshRunsEveryThirtySeconds() = runTest {
        var calls = 0
        val controller = RefreshController(
            scope = this,
            fetch = { calls++; FetchResult(emptyList()) },
            onSuccess = { _, _ -> },
            intervalMs = 30_000L,
        )
        controller.startAutoRefresh()
        runCurrent()
        assertEquals(1, calls)
        advanceTimeBy(30_000L)
        runCurrent()
        assertEquals(2, calls)
        controller.stop()
    }
}
