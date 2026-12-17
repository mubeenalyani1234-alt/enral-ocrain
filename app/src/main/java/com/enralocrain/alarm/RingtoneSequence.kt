package com.enralocrain.alarm

/**
 * Returns the next track index for a dual-ringtone sequence.
 * A single ringtone has no alternating successor and is handled as a loop.
 */
internal object RingtoneSequence {
    fun nextIndex(currentIndex: Int, trackCount: Int): Int? {
        if (trackCount <= 1) return null
        return (currentIndex + 1).mod(trackCount)
    }
}
