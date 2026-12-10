package com.mag7pulse.tracker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SignalChangeTrackerTest {
    private val now = V16TestData.now

    @Test fun everyTransitionProducesOneEvent() {
        val pairs = listOf(
            Signal.CALL to Signal.WAIT,
            Signal.CALL to Signal.PUT,
            Signal.PUT to Signal.WAIT,
            Signal.PUT to Signal.CALL,
            Signal.WAIT to Signal.CALL,
            Signal.WAIT to Signal.PUT,
        )
        pairs.forEach { (previous, current) ->
            val store = InMemorySignalChangeStore()
            store.setPrevious("AAPL", previous)
            val events = SignalChangeTracker(store).evaluate(
                listOf(V16TestData.quoteWithSignal("AAPL", current)),
                refreshComplete = true,
                nowMillis = now,
            )
            assertEquals("transition $previous->$current", 1, events.size)
            assertEquals(previous, events.single().previous)
            assertEquals(current, events.single().current)
            assertEquals(current, store.previous("AAPL"))
        }
    }

    @Test fun firstSightAndRepeatedSignalDoNotNotify() {
        val store = InMemorySignalChangeStore()
        val tracker = SignalChangeTracker(store)
        assertTrue(tracker.evaluate(listOf(V16TestData.quoteWithSignal("AAPL", Signal.CALL)), true, now).isEmpty())
        assertTrue(tracker.evaluate(listOf(V16TestData.quoteWithSignal("AAPL", Signal.CALL)), true, now).isEmpty())
        assertEquals(Signal.CALL, store.previous("AAPL"))
    }

    @Test fun duplicateTransitionIsSuppressed() {
        val store = InMemorySignalChangeStore()
        store.setPrevious("AAPL", Signal.PUT)
        val tracker = SignalChangeTracker(store)
        assertEquals(1, tracker.evaluate(listOf(V16TestData.quoteWithSignal("AAPL", Signal.CALL)), true, now).size)
        assertTrue(tracker.evaluate(listOf(V16TestData.quoteWithSignal("AAPL", Signal.CALL)), true, now).isEmpty())
    }

    @Test fun recordedEventCarriesTransitionPriceAndFreshness() {
        val store = InMemorySignalChangeStore()
        store.setPrevious("AAPL", Signal.PUT)
        val events = SignalChangeTracker(store).evaluate(
            listOf(V16TestData.quoteWithSignal("AAPL", Signal.CALL)),
            true,
            now,
        )
        assertEquals(1, events.size)
        assertEquals(112.0, events.single().price!!, 0.0)
        assertEquals("FRESH", events.single().freshness)
        assertEquals(Sources.YAHOO, events.single().provider)
        assertEquals(DataQuality.DELAYED.name, events.single().quality)
    }

    @Test fun differentTickersNeverSharePreviousOrHistory() {
        val store = InMemorySignalChangeStore()
        store.setPrevious("AAPL", Signal.PUT)
        store.setPrevious("MSFT", Signal.WAIT)
        val tracker = SignalChangeTracker(store)
        val events = tracker.evaluate(
            listOf(
                V16TestData.quoteWithSignal("AAPL", Signal.CALL),
                V16TestData.quoteWithSignal("MSFT", Signal.PUT),
            ),
            true,
            now,
        )
        assertEquals(2, events.size)
        assertEquals(Signal.CALL, store.previous("AAPL"))
        assertEquals(Signal.PUT, store.previous("MSFT"))
        assertEquals(1, store.events().count { it.symbol == "AAPL" })
        assertEquals(1, store.events().count { it.symbol == "MSFT" })
    }

    @Test fun unavailableOrInvalidQuoteCannotCreateEvent() {
        val store = InMemorySignalChangeStore()
        store.setPrevious("AAPL", Signal.PUT)
        val tracker = SignalChangeTracker(store)
        val unavailable = tracker.evaluate(
            listOf(V16TestData.quoteWithSignal("AAPL", Signal.CALL, FreshnessState.UNAVAILABLE)),
            true,
            now,
        )
        assertTrue(unavailable.isEmpty())
        val invalid = V16TestData.quoteWithSignal("AAPL", Signal.CALL).copy(price = 0.0, display = null)
        assertTrue(tracker.evaluate(listOf(invalid), true, now).isEmpty())
        assertEquals(Signal.PUT, store.previous("AAPL"))
    }

    @Test fun staleQuoteDoesNotCreateEventOrReplacePrevious() {
        val store = InMemorySignalChangeStore()
        store.setPrevious("AAPL", Signal.PUT)
        val events = SignalChangeTracker(store).evaluate(
            listOf(V16TestData.quoteWithSignal("AAPL", Signal.CALL, FreshnessState.STALE)),
            true,
            now,
        )
        assertTrue(events.isEmpty())
        assertEquals(Signal.PUT, store.previous("AAPL"))
    }

    @Test fun failedRefreshSuppressesEvents() {
        val store = InMemorySignalChangeStore()
        store.setPrevious("AAPL", Signal.PUT)
        val events = SignalChangeTracker(store).evaluate(
            listOf(V16TestData.quoteWithSignal("AAPL", Signal.CALL)),
            refreshComplete = false,
            nowMillis = now,
        )
        assertTrue(events.isEmpty())
        assertEquals(Signal.PUT, store.previous("AAPL"))
    }

    @Test fun historyAndPreviousSurviveNewTrackerInstance() {
        val store = InMemorySignalChangeStore()
        store.setPrevious("AAPL", Signal.PUT)
        val first = SignalChangeTracker(store).evaluate(
            listOf(V16TestData.quoteWithSignal("AAPL", Signal.CALL)),
            true,
            now,
        )
        assertEquals(1, first.size)
        val restored = SignalChangeTracker(store)
        assertTrue(restored.evaluate(listOf(V16TestData.quoteWithSignal("AAPL", Signal.CALL)), true, now).isEmpty())
        assertEquals(1, store.events().size)
        assertEquals(Signal.CALL, store.previous("AAPL"))
    }

    @Test fun historyIsNewestFirstAndBounded() {
        val store = InMemorySignalChangeStore()
        repeat(205) { i ->
            store.append(
                SignalChangeEvent(
                    "AAPL", Signal.WAIT, Signal.CALL, now + i, Sources.YAHOO,
                    DataQuality.DELAYED.name, "test",
                ),
            )
        }
        assertEquals(200, store.events().size)
        assertTrue(store.events().first().timestampMillis > store.events().last().timestampMillis)
    }

    @Test fun notificationSettingDisabledSuppressesDelivery() {
        val event = SignalChangeEvent(
            "AAPL", Signal.PUT, Signal.CALL, now, Sources.YAHOO,
            DataQuality.DELAYED.name, "test",
        )
        assertFalse(SignalChangeMonitor.shouldNotify(false, event))
        assertTrue(SignalChangeMonitor.shouldNotify(true, event))
    }

    @Test fun eventJsonRoundTripsWithoutPersonalData() {
        val event = SignalChangeEvent(
            "NVDA", Signal.PUT, Signal.WAIT, now, Sources.YAHOO,
            DataQuality.DELAYED.name, "Bearish conditions are no longer confirmed.",
            price = 126.55, freshness = FreshnessState.DELAYED.name,
        )
        val restored = SignalChangeEvent.fromJson(event.toJson())
        assertEquals(event, restored)
        assertEquals(126.55, restored!!.price!!, 0.0)
        assertEquals("DELAYED", restored.freshness)
        assertFalse(event.toJson().toString().contains("account"))
    }
}
