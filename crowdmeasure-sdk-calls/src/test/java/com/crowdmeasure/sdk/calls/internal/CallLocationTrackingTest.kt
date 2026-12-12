package com.crowdmeasure.sdk.calls.internal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CallLocationTrackingTest {
    @Test
    fun trackingIntervalFollowsSampleIntervalWithinBounds() {
        assertEquals(5_000L, trackingIntervalMs(1))
        assertEquals(5_000L, trackingIntervalMs(5))
        assertEquals(10_000L, trackingIntervalMs(10))
        assertEquals(15_000L, trackingIntervalMs(300))
    }

    @Test
    fun trackedFixMaxAgeCoversTheSlowestUpdateInterval() {
        assertTrue(CALL_LOCATION_MAX_AGE_MS >= 2 * trackingIntervalMs(300))
    }
}
