package com.crowdmeasure.sdk.internal

import com.crowdmeasure.sdk.DefaultDataMnoEligibilityState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DefaultDataMnoEligibilityTest {
    @Test
    fun unrestrictedWhenNoTargetIsConfigured() {
        val result = classifyDefaultDataMnoEligibility(null, "40001")

        assertEquals(DefaultDataMnoEligibilityState.UNRESTRICTED, result.state)
        assertTrue(result.allowsCollection)
    }

    @Test
    fun trimsAndMatchesConfiguredTarget() {
        val result = classifyDefaultDataMnoEligibility(" 40001 ", "40001")

        assertEquals(DefaultDataMnoEligibilityState.MATCHED, result.state)
        assertTrue(result.allowsCollection)
        assertEquals("40001", result.requiredMnoId)
    }

    @Test
    fun blocksMismatchedOrUnavailableDefaultMno() {
        val mismatched = classifyDefaultDataMnoEligibility("40001", "40002")
        val unavailable = classifyDefaultDataMnoEligibility("40001", null)

        assertEquals(DefaultDataMnoEligibilityState.MISMATCHED, mismatched.state)
        assertFalse(mismatched.allowsCollection)
        assertEquals(DefaultDataMnoEligibilityState.UNAVAILABLE, unavailable.state)
        assertFalse(unavailable.allowsCollection)
    }

    @Test
    fun skipsTargetMnoWhenNotOnMobileData() {
        val onWifi = classifyDefaultDataMnoEligibility(
            requiredMnoId = "40001",
            defaultDataMnoId = "40002",
            activeNetworkIsCellular = false,
        )
        val onCellular = classifyDefaultDataMnoEligibility(
            requiredMnoId = "40001",
            defaultDataMnoId = "40002",
            activeNetworkIsCellular = true,
        )
        val unknownNetwork = classifyDefaultDataMnoEligibility(
            requiredMnoId = "40001",
            defaultDataMnoId = "40002",
            activeNetworkIsCellular = null,
        )

        assertEquals(DefaultDataMnoEligibilityState.NOT_ON_MOBILE_DATA, onWifi.state)
        assertTrue(onWifi.allowsCollection)
        assertEquals(DefaultDataMnoEligibilityState.MISMATCHED, onCellular.state)
        assertFalse(onCellular.allowsCollection)
        assertEquals(DefaultDataMnoEligibilityState.MISMATCHED, unknownNetwork.state)
    }

    @Test
    fun wifiIsNeverRestrictedEvenWhenRoaming() {
        val result = classifyDefaultDataMnoEligibility(
            requiredMnoId = "40001",
            defaultDataMnoId = null,
            requireNotRoaming = true,
            defaultDataRoaming = true,
            activeNetworkIsCellular = false,
        )

        assertEquals(DefaultDataMnoEligibilityState.NOT_ON_MOBILE_DATA, result.state)
        assertTrue(result.allowsCollection)
    }

    @Test
    fun roamingOnMobileDataBlocksEvenOnTargetMno() {
        val result = classifyDefaultDataMnoEligibility(
            requiredMnoId = "40001",
            defaultDataMnoId = "40001",
            requireNotRoaming = true,
            defaultDataRoaming = true,
            activeNetworkIsCellular = true,
        )

        assertEquals(DefaultDataMnoEligibilityState.ROAMING, result.state)
        assertFalse(result.allowsCollection)
    }

    @Test
    fun ineligibleNetworkNoLongerBlocksMeasurement() {
        val requirements = com.crowdmeasure.sdk.MeasurementRequirements(
            supportedAndroidVersion = true,
            locationServicesEnabled = true,
            missingPermissions = emptySet(),
            defaultDataMnoEligibility = classifyDefaultDataMnoEligibility("40001", "40002"),
        )

        assertTrue(requirements.canRun)
    }

    @Test
    fun blocksRoamingWhenRequired() {
        val roaming = classifyDefaultDataMnoEligibility(
            requiredMnoId = "40001",
            defaultDataMnoId = "40001",
            requireNotRoaming = true,
            defaultDataRoaming = true,
        )
        val notRoaming = classifyDefaultDataMnoEligibility(
            requiredMnoId = null,
            defaultDataMnoId = null,
            requireNotRoaming = true,
            defaultDataRoaming = false,
        )
        val unavailable = classifyDefaultDataMnoEligibility(
            requiredMnoId = null,
            defaultDataMnoId = null,
            requireNotRoaming = true,
            defaultDataRoaming = null,
        )

        assertEquals(DefaultDataMnoEligibilityState.ROAMING, roaming.state)
        assertFalse(roaming.allowsCollection)
        assertEquals(DefaultDataMnoEligibilityState.NOT_ROAMING, notRoaming.state)
        assertTrue(notRoaming.allowsCollection)
        assertEquals(DefaultDataMnoEligibilityState.UNAVAILABLE, unavailable.state)
        assertFalse(unavailable.allowsCollection)
    }
}
