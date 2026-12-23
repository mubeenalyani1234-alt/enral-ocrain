package com.enralocrain.alarm

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SnoozePolicyTest {
    @Test fun permitsSnoozeBelowConfiguredLimit() {
        assertFalse(SnoozePolicy.isLimitReached(0, 3))
        assertFalse(SnoozePolicy.isLimitReached(2, 3))
    }

    @Test fun blocksAtAndAboveConfiguredLimit() {
        assertTrue(SnoozePolicy.isLimitReached(3, 3))
        assertTrue(SnoozePolicy.isLimitReached(4, 3))
    }

    @Test fun invalidNegativeCountIsTreatedAsZero() {
        assertFalse(SnoozePolicy.isLimitReached(-1, 3))
    }

    @Test fun invalidMaximumIsClampedToOne() {
        assertTrue(SnoozePolicy.isLimitReached(1, 0))
        assertFalse(SnoozePolicy.isLimitReached(0, 0))
    }
}
