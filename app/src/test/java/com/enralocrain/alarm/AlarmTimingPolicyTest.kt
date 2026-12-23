package com.enralocrain.alarm

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AlarmTimingPolicyTest {
    @Test fun androidEightDoesNotRequireExactAlarmSpecialAccess() {
        assertFalse(AlarmTimingPolicy.shouldUseInexactFallback(26, false))
    }

    @Test fun androidElevenDoesNotRequireExactAlarmSpecialAccess() {
        assertFalse(AlarmTimingPolicy.shouldUseInexactFallback(30, false))
    }

    @Test fun androidTwelveUsesFallbackWhenExactAccessIsDenied() {
        assertTrue(AlarmTimingPolicy.shouldUseInexactFallback(31, false))
    }

    @Test fun androidTwelveKeepsExactSchedulingWhenAccessIsGranted() {
        assertFalse(AlarmTimingPolicy.shouldUseInexactFallback(31, true))
    }

    @Test fun newerAndroidUsesFallbackWhenExactAccessIsDenied() {
        assertTrue(AlarmTimingPolicy.shouldUseInexactFallback(35, false))
    }
}
