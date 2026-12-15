package com.enralocrain.alarm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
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
}
