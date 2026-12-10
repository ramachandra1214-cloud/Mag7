package com.mag7pulse.tracker

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RefreshTimeoutTest {
    @Test fun hangingRequestTimesOutAndReleasesGate() = runTest {
        var attempt = 0
        val controller = RefreshController(
            scope = this,
            fetch = {
                attempt++
                if (attempt == 1) delay(10_000L)
                FetchResult(emptyList())
            },
            onSuccess = { _, _ -> },
            clock = { 5_000L },
            timeoutMs = 1_000L,
        )
        controller.refreshNow()
        runCurrent()
        advanceTimeBy(1_000L)
        runCurrent()
        assertFalse(controller.state.value.isRefreshing)
        assertTrue(controller.state.value.timedOut)
        assertEquals("Refresh timed out", controller.state.value.lastError)
        assertEquals(0L, controller.state.value.lastSuccessMillis)

        controller.refreshNow()
        runCurrent()
        assertFalse(controller.state.value.timedOut)
        assertEquals(5_000L, controller.state.value.lastSuccessMillis)
        assertEquals(2, attempt)
    }

    @Test fun partialFailureDoesNotUpdateCompleteTimestamp() = runTest {
        val controller = RefreshController(
            scope = this,
            fetch = { FetchResult(emptyList(), failures = mapOf("AAPL" to "timeout")) },
            onSuccess = { _, _ -> },
            clock = { 7_000L },
        )
        controller.refreshNow()
        runCurrent()
        assertEquals(0L, controller.state.value.lastSuccessMillis)
        assertTrue(controller.state.value.partial)
        assertNotNull(controller.state.value.lastError)
    }
}
