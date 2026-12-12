package com.crowdmeasure.sdk.internal.measurement.collectors

import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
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

    @Test
    fun rejectsMockFixesFixesWithoutAccuracyAndInvalidCoordinates() {
        fun ok(lat: Double = 40.4, lon: Double = 49.8, has: Boolean = true, acc: Float = 12f, mock: Boolean = false) =
            LocationSelection.isTrustworthy(lat, lon, has, acc, mock)

        assertTrue(ok())
        assertFalse(ok(mock = true))
        assertFalse(ok(has = false))
        assertFalse(ok(acc = 0f))
        assertFalse(ok(acc = Float.NaN))
        assertFalse(ok(lat = 0.0, lon = 0.0))
        assertFalse(ok(lat = 91.0))
        assertFalse(ok(lon = Double.NaN))
    }

    @Test
    fun stepTimeoutNeverPassesTheDeadline() {
        assertEquals(4_000L, LocationSelection.stepTimeoutMs(4_000L, 10_000L))
        assertEquals(1_500L, LocationSelection.stepTimeoutMs(4_000L, 1_500L))
        assertEquals(0L, LocationSelection.stepTimeoutMs(4_000L, -200L))
    }

    // ---------------------------------------------------------------------------------------
    // selectFix: source order, freshness and time budget (virtual time)
    // ---------------------------------------------------------------------------------------

    private data class Fix(val name: String, val ageMs: Long? = 0L, val usable: Boolean = true)

    private val none: suspend () -> Fix? = { null }
    private val hang: suspend () -> Fix? = { awaitCancellation() }

    private fun sources(
        lastFused: suspend () -> Fix? = none,
        lastPlatform: List<Fix> = emptyList(),
        currentFused: suspend () -> Fix? = none,
        networkUpdate: suspend () -> Fix? = none,
        fusedUpdate: suspend () -> Fix? = none,
    ) = FixSources(lastFused, { lastPlatform }, currentFused, networkUpdate, fusedUpdate)

    private suspend fun TestScope.select(sources: FixSources<Fix>): Fix? =
        LocationSelection.selectFix(sources, ageMs = { it.ageMs }, isUsable = { it.usable }, nowMs = { currentTime })

    @Test
    fun freshCachedFixIsUsedWithoutRequestingANewOne() = runTest {
        var requested = false
        val result = select(
            sources(
                lastFused = { Fix("fused-cached", ageMs = 90_000) },
                lastPlatform = listOf(Fix("gps-cached", ageMs = 10_000)),
                currentFused = { requested = true; Fix("current") },
            ),
        )
        assertEquals("gps-cached", result?.name)
        assertFalse(requested)
    }

    @Test
    fun cachedFixOlderThanTwoMinutesIsNeverUsed() = runTest {
        val stale = Fix("stale", ageMs = LocationSelection.MAX_CACHED_AGE_MS + 1)
        assertNull(select(sources(lastFused = { stale }, lastPlatform = listOf(stale))))
        assertEquals("current", select(sources(lastFused = { stale }, currentFused = { Fix("current") }))?.name)
    }

    @Test
    fun unusableFixesAreSkippedInEveryStep() = runTest {
        val result = select(
            sources(
                lastFused = { Fix("mock-cached", usable = false) },
                currentFused = { Fix("mock-current", usable = false) },
                networkUpdate = { Fix("network") },
            ),
        )
        assertEquals("network", result?.name)
    }

    @Test
    fun triesCurrentThenNetworkThenFusedUpdate() = runTest {
        assertEquals("current", select(sources(currentFused = { Fix("current") }, networkUpdate = { Fix("network") }))?.name)
        assertEquals("network", select(sources(networkUpdate = { Fix("network") }, fusedUpdate = { Fix("fused") }))?.name)
        assertEquals("fused", select(sources(fusedUpdate = { Fix("fused") }))?.name)
        assertNull(select(sources()))
    }

    @Test
    fun hangingStepGivesUpAtItsCapAndTheNextStepRuns() = runTest {
        val result = select(sources(currentFused = hang, networkUpdate = { Fix("network") }))
        assertEquals("network", result?.name)
        assertEquals(LocationSelection.CURRENT_LOCATION_TIMEOUT_MS, currentTime)
    }

    @Test
    fun lastStepGetsOnlyWhatIsLeftOfTheTotalBudget() = runTest {
        // Cached 2 s + current 5 s + network 4 s leave 1 s for the fused update.
        val slow = select(sources(lastFused = hang, currentFused = hang, networkUpdate = hang, fusedUpdate = { delay(1_500); Fix("fused") }))
        assertNull(slow)
        assertEquals(LocationSelection.TOTAL_TIMEOUT_MS, currentTime)
    }

    @Test
    fun lastStepSucceedsWithinTheRemainingBudget() = runTest {
        val result = select(sources(lastFused = hang, currentFused = hang, networkUpdate = hang, fusedUpdate = { delay(500); Fix("fused") }))
        assertEquals("fused", result?.name)
    }

    // ---------------------------------------------------------------------------------------
    // LatestFix: continuous tracking during calls
    // ---------------------------------------------------------------------------------------

    private data class Tracked(val name: String, val fixTimeMs: Long)

    private fun TestScope.latestFix() =
        LatestFix<Tracked>(fixTimeNanos = { it.fixTimeMs * 1_000_000 }, ageMs = { currentTime - it.fixTimeMs })

    @Test
    fun keepsTheNewestFixEvenIfAnOlderOneArrivesLater() = runTest {
        val latest = latestFix()
        delay(10_000)
        latest.offer(Tracked("new", fixTimeMs = 9_000))
        latest.offer(Tracked("old", fixTimeMs = 1_000))
        assertEquals("new", latest.current(maxAgeMs = 30_000, timeoutMs = 0)?.name)
    }

    @Test
    fun tooOldFixIsNotReturned() = runTest {
        val latest = latestFix()
        latest.offer(Tracked("early", fixTimeMs = 0))
        delay(40_000)
        assertNull(latest.current(maxAgeMs = 30_000, timeoutMs = 0))
    }

    @Test
    fun waitsForAFreshFixUpToTheTimeout() = runTest {
        val latest = latestFix()
        backgroundScope.launch {
            delay(2_000)
            latest.offer(Tracked("arrived", fixTimeMs = 2_000))
        }
        val fix = latest.current(maxAgeMs = 30_000, timeoutMs = 5_000)
        assertEquals("arrived", fix?.name)
        assertEquals(2_000L, currentTime)

        val empty = latestFix()
        assertNull(empty.current(maxAgeMs = 30_000, timeoutMs = 5_000))
    }
}
