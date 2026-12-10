package com.mag7pulse.tracker

import com.mag7pulse.tracker.analysis.IntradayClassification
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

    @Test fun noNotificationOnFirstSightOrSameSignal() {
        assertFalse(SignalNotifier.shouldNotify(null, Signal.CALL))
        assertFalse(SignalNotifier.shouldNotify(Signal.CALL, Signal.CALL))
        assertFalse(SignalNotifier.shouldNotify(Signal.PUT, Signal.PUT))
    }

    @Test fun intradaySupportEventsAreSignificantAndDuplicatesAreSuppressed() {
        assertFalse(IntradayNotifier.shouldNotify(null, IntradayClassification.SUPPORT_BREAKDOWN))
        assertTrue(IntradayNotifier.shouldNotify("NO_CLEAR_INTRADAY_DIRECTION", IntradayClassification.SUPPORT_APPROACHING))
        assertTrue(IntradayNotifier.shouldNotify("SUPPORT_BREAKDOWN", IntradayClassification.SUPPORT_RETEST))
        assertTrue(IntradayNotifier.shouldNotify("SUPPORT_BREAKDOWN", IntradayClassification.POSSIBLE_FALSE_BREAKDOWN))
        assertFalse(IntradayNotifier.shouldNotify("SUPPORT_BREAKDOWN", IntradayClassification.SUPPORT_BREAKDOWN))
        assertFalse(IntradayNotifier.shouldNotify(null, IntradayClassification.NO_CLEAR_INTRADAY_DIRECTION))
    }

    @Test fun noNotificationForWait() {
        assertFalse(SignalNotifier.shouldNotify(Signal.CALL, Signal.WAIT))
        assertFalse(SignalNotifier.shouldNotify(null, Signal.WAIT))
        assertFalse(SignalNotifier.shouldNotify(Signal.WAIT, Signal.WAIT))
    }
}
