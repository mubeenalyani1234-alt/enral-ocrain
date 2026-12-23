package com.enralocrain.alarm

/**
 * Android 12 (API 31) introduced the special exact-alarm access gate.
 * Below API 31, exact AlarmManager scheduling does not use this permission.
 */
object AlarmTimingPolicy {
    fun shouldUseInexactFallback(sdkInt: Int, canScheduleExactAlarms: Boolean): Boolean =
        sdkInt >= 31 && !canScheduleExactAlarms
}
