package com.enralocrain.alarm

/** Shared snooze-limit rule used by both the ringing screen and notification receiver. */
object SnoozePolicy {
    fun isLimitReached(usedSnoozes: Int, maximumSnoozes: Int): Boolean =
        usedSnoozes.coerceAtLeast(0) >= maximumSnoozes.coerceAtLeast(1)
}
