package com.enralocrain.alarm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNotEquals
import org.junit.Test

class BuiltInRingtoneCatalogTest {
    @Test fun catalogContainsExactlyOneHundredUniqueTones() {
        assertEquals(100, BuiltInRingtoneCatalog.all.size)
        assertEquals(100, BuiltInRingtoneCatalog.all.map { it.id }.distinct().size)
        assertEquals(10, BuiltInRingtoneCatalog.categories.size)
        assertTrue(BuiltInRingtoneCatalog.categories.all { category ->
            BuiltInRingtoneCatalog.all.count { it.category == category } == 10
        })
    }

    @Test fun everyToneHasAValidStableUri() {
        BuiltInRingtoneCatalog.all.forEach { tone ->
            assertEquals(tone.id, BuiltInRingtoneCatalog.idFromUri(BuiltInRingtoneCatalog.uri(tone.id)))
            assertNotNull(BuiltInRingtoneCatalog.find(tone.id))
        }
        assertEquals(null, BuiltInRingtoneCatalog.idFromUri("enral-tone://builtin/101"))
    }

    @Test fun toneMetadataHasUsefulNamesAndDurations() {
        assertTrue(BuiltInRingtoneCatalog.all.all {
            it.name.isNotBlank() && it.durationSeconds in 12..24
        })
    }

    @Test fun synthesizedToneIsAudibleAndWithinSafeDigitalPeak() {
        val pcm = BuiltInToneSynthesizer.render(BuiltInRingtoneCatalog.find(1)!!, sampleRate = 8_000)
        assertTrue(pcm.any { it != 0.toShort() })
        val peak = pcm.maxOf { kotlin.math.abs(it.toInt()) }
        assertTrue("Synthesized samples should retain headroom", peak <= (Short.MAX_VALUE * 0.75).toInt())
    }

    @Test fun differentToneProfilesProduceDifferentAudio() {
        val first = BuiltInToneSynthesizer.render(BuiltInRingtoneCatalog.find(1)!!, sampleRate = 8_000)
        val second = BuiltInToneSynthesizer.render(BuiltInRingtoneCatalog.find(2)!!, sampleRate = 8_000)
        assertNotEquals(first.toList(), second.toList())
    }

    @Test fun namesAreUniqueAndInvalidUrisAreRejected() {
        assertEquals(100, BuiltInRingtoneCatalog.all.map { it.name }.distinct().size)
        assertEquals(null, BuiltInRingtoneCatalog.idFromUri(null))
        assertEquals(null, BuiltInRingtoneCatalog.idFromUri("content://media/alarm/1"))
        assertEquals(null, BuiltInRingtoneCatalog.idFromUri("enral-tone://builtin/not-a-number"))
    }

    @Test fun synthesisIsDeterministicForOfflinePlayback() {
        val tone = BuiltInRingtoneCatalog.find(42)!!
        val first = BuiltInToneSynthesizer.render(tone, sampleRate = 8_000)
        val second = BuiltInToneSynthesizer.render(tone, sampleRate = 8_000)
        assertEquals(first.toList(), second.toList())
    }
}
