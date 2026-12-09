package com.mag7pulse.tracker

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotifierTest {

    @Test fun notifiesOnNewBreakoutAboveResistance() {
        assertTrue(SignalNotifier.shouldNotify(Signal.WAIT, Signal.CALL))
        assertTrue(SignalNotifier.shouldNotify(Signal.PUT, Signal.CALL))
    }

    @Test fun notifiesOnNewBreakoutBelowSupport() {
        assertTrue(SignalNotifier.shouldNotify(Signal.WAIT, Signal.PUT))
        assertTrue(SignalNotifier.shouldNotify(Signal.CALL, Signal.PUT))
    }

    @Test fun noNotificationOnFirstSight() {
        // No previous state recorded: do not spam on first load.
        assertFalse(SignalNotifier.shouldNotify(null, Signal.CALL))
        assertFalse(SignalNotifier.shouldNotify(null, Signal.PUT))
    }

    @Test fun noDuplicateNotificationForSameBreakout() {
        assertFalse(SignalNotifier.shouldNotify(Signal.CALL, Signal.CALL))
        assertFalse(SignalNotifier.shouldNotify(Signal.PUT, Signal.PUT))
    }

    @Test fun noNotificationForWait() {
        assertFalse(SignalNotifier.shouldNotify(Signal.CALL, Signal.WAIT))
        assertFalse(SignalNotifier.shouldNotify(null, Signal.WAIT))
        assertFalse(SignalNotifier.shouldNotify(Signal.WAIT, Signal.WAIT))
    }
}
