package com.enralocrain.alarm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RingtoneSequenceTest {
    @Test
    fun alternatesCompleteTracksInOrder() {
        var index = 0
        val sequence = mutableListOf<Int>()
        repeat(6) {
            sequence += index
            index = RingtoneSequence.nextIndex(index, 2)!!
        }
        assertEquals(listOf(0, 1, 0, 1, 0, 1), sequence)
    }

    @Test
    fun cyclesAcrossMoreThanTwoTracks() {
        assertEquals(1, RingtoneSequence.nextIndex(0, 3))
        assertEquals(2, RingtoneSequence.nextIndex(1, 3))
        assertEquals(0, RingtoneSequence.nextIndex(2, 3))
    }

    @Test
    fun singleTrackHasNoAlternatingSuccessor() {
        assertNull(RingtoneSequence.nextIndex(0, 1))
    }
}
