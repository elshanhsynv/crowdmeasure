package com.crowdmeasure.sdk.internal.measurement.collectors

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocationSelectionTest {
    @Test
    fun cachedFixIsFreshOnlyWithinMaxAge() {
        assertTrue(LocationSelection.isFresh(0))
        assertTrue(LocationSelection.isFresh(LocationSelection.MAX_CACHED_AGE_MS))
        assertFalse(LocationSelection.isFresh(LocationSelection.MAX_CACHED_AGE_MS + 1))
        assertFalse(LocationSelection.isFresh(null))
        assertFalse(LocationSelection.isFresh(-1))
    }

    @Test
    fun picksNewestFixAndTreatsUnknownAgeAsOldest() {
        assertEquals(1, LocationSelection.newestIndex(listOf(600_000L, 30_000L)))
        assertEquals(1, LocationSelection.newestIndex(listOf(null, 3_600_000L)))
        assertEquals(0, LocationSelection.newestIndex(listOf(null)))
        assertNull(LocationSelection.newestIndex(emptyList()))
    }
}
