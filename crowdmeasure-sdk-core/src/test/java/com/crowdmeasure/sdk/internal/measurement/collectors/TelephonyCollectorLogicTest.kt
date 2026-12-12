package com.crowdmeasure.sdk.internal.measurement.collectors

import android.telephony.CellInfo
import android.telephony.TelephonyDisplayInfo
import android.telephony.TelephonyManager
import com.crowdmeasure.sdk.model.NrState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TelephonyCollectorLogicTest {
    @Test
    fun lteWithUnregisteredNrEvidenceDoesNotReportNsa() {
        val state = TelephonyCollectorLogic.deriveNrState(
            dataNetworkType = TelephonyManager.NETWORK_TYPE_LTE,
            displayNetworkType = null,
            displayOverrideNetworkType = null,
            hasRegisteredNr = false,
        )

        assertEquals(NrState.NONE, state)
    }

    @Test
    fun lteWithRegisteredNrReportsNsa() {
        val state = TelephonyCollectorLogic.deriveNrState(
            dataNetworkType = TelephonyManager.NETWORK_TYPE_LTE,
            displayNetworkType = null,
            displayOverrideNetworkType = null,
            hasRegisteredNr = true,
        )

        assertEquals(NrState.NSA, state)
    }

    @Test
    fun displayInfoNsaOverrideReportsNsa() {
        val state = TelephonyCollectorLogic.deriveNrState(
            dataNetworkType = TelephonyManager.NETWORK_TYPE_LTE,
            displayNetworkType = TelephonyManager.NETWORK_TYPE_LTE,
            displayOverrideNetworkType = TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_NR_NSA,
            hasRegisteredNr = false,
        )

        assertEquals(NrState.NSA, state)
    }

    @Test
    fun noLocationCoarseRatCanUseDataOrDisplayNetworkType() {
        assertEquals(
            "NR",
            TelephonyCollectorLogic.coarseRatName(
                dataNetworkType = TelephonyManager.NETWORK_TYPE_NR,
                displayNetworkType = null,
            ),
        )

        assertEquals(
            "NR",
            TelephonyCollectorLogic.coarseRatName(
                dataNetworkType = null,
                displayNetworkType = TelephonyManager.NETWORK_TYPE_NR,
            ),
        )

        assertNull(
            TelephonyCollectorLogic.coarseRatName(
                dataNetworkType = null,
                displayNetworkType = null,
            )
        )
    }

    @Test
    fun servingSelectionPrefersFreshRegisteredCompatibleCell() {
        val staleStrongLte = CellSelectionCandidate(
            rat = TelephonyRat.LTE,
            registered = true,
            connectionStatus = CellInfo.CONNECTION_PRIMARY_SERVING,
            ageMs = TelephonyCollectorLogic.MAX_CELL_AGE_MS + 1,
            signalDbm = -70,
        )
        val freshWeakLte = CellSelectionCandidate(
            rat = TelephonyRat.LTE,
            registered = true,
            connectionStatus = CellInfo.CONNECTION_PRIMARY_SERVING,
            ageMs = 1_000L,
            signalDbm = -110,
        )

        assertEquals(
            1,
            TelephonyCollectorLogic.selectServingIndex(
                nrState = NrState.NSA,
                candidates = listOf(staleStrongLte, freshWeakLte),
            ),
        )
    }

    @Test
    fun servingSelectionDoesNotFallbackToUnrelatedRatForSa() {
        val registeredLte = CellSelectionCandidate(
            rat = TelephonyRat.LTE,
            registered = true,
            connectionStatus = CellInfo.CONNECTION_PRIMARY_SERVING,
            ageMs = 1_000L,
            signalDbm = -70,
        )

        assertNull(
            TelephonyCollectorLogic.selectServingIndex(
                nrState = NrState.SA,
                candidates = listOf(registeredLte),
            )
        )
    }

    @Test
    fun servingSelectionPrefersPrimaryServingOverStrongerSecondary() {
        val primaryServing = CellSelectionCandidate(
            rat = TelephonyRat.LTE,
            registered = true,
            connectionStatus = CellInfo.CONNECTION_PRIMARY_SERVING,
            ageMs = 2_000L,
            signalDbm = -105,
        )
        val secondaryServing = CellSelectionCandidate(
            rat = TelephonyRat.LTE,
            registered = true,
            connectionStatus = CellInfo.CONNECTION_SECONDARY_SERVING,
            ageMs = 1_000L,
            signalDbm = -60,
        )

        assertEquals(
            0,
            TelephonyCollectorLogic.selectServingIndex(
                nrState = NrState.NSA,
                candidates = listOf(primaryServing, secondaryServing),
            ),
        )
    }

    private data class TestCell(val name: String, val plmn: String?, val registered: Boolean)

    private fun filter(cells: List<TestCell>, operator: String?) =
        TelephonyCollectorLogic.filterCellsOfOperator(cells, operator, { it.plmn }, { it.registered })
            .map { it.name }

    @Test
    fun dualSimDropsOtherOperatorsCells() {
        val cells = listOf(
            TestCell("ours", "40001", registered = true),
            TestCell("theirs", "40002", registered = true),
            TestCell("ourNeighbor", "40001", registered = false),
            TestCell("theirNeighbor", "40002", registered = false),
            TestCell("unknownNeighbor", null, registered = false),
        )

        assertEquals(listOf("ours", "ourNeighbor", "unknownNeighbor"), filter(cells, "40001"))
    }

    @Test
    fun keepsRegisteredCellsWhenNoneMatchTheOperator() {
        val cells = listOf(
            TestCell("shared", "40099", registered = true),
            TestCell("neighbor", "40099", registered = false),
        )

        assertEquals(listOf("shared"), filter(cells, "40001"))
    }

    @Test
    fun unknownOperatorKeepsEverything() {
        val cells = listOf(TestCell("a", "40001", true), TestCell("b", "40002", true))

        assertEquals(listOf("a", "b"), filter(cells, null))
        assertEquals(listOf("a", "b"), filter(cells, ""))
    }

    @Test
    fun requestsFreshCellsOnlyWhenCachedAreStaleOrDualSim() {
        val fresh = TelephonyCollectorLogic.MAX_CELL_AGE_MS
        val stale = TelephonyCollectorLogic.MAX_CELL_AGE_MS + 1

        assertEquals(false, TelephonyCollectorLogic.shouldRequestFreshCells(false, listOf(stale, fresh)))
        assertEquals(true, TelephonyCollectorLogic.shouldRequestFreshCells(false, listOf(stale, Long.MAX_VALUE)))
        assertEquals(true, TelephonyCollectorLogic.shouldRequestFreshCells(false, emptyList()))
        assertEquals(true, TelephonyCollectorLogic.shouldRequestFreshCells(true, listOf(fresh)))
    }
    @Test
    fun freshRequestDependsOnRegisteredCellsOnly() {
        val stale = TelephonyCollectorLogic.MAX_CELL_AGE_MS + 1
        // Callers pass only registered ages: a stale serving cell triggers a request.
        assertEquals(true, TelephonyCollectorLogic.shouldRequestFreshCells(false, listOf(stale)))
    }

    @Test
    fun staleNeighborsDroppedOnlyNextToFreshServing() {
        val fresh = 1_000L
        val stale = TelephonyCollectorLogic.MAX_CELL_AGE_MS + 1

        assertEquals(true, TelephonyCollectorLogic.isNeighborFreshEnough(fresh, servingAgeMs = fresh))
        assertEquals(false, TelephonyCollectorLogic.isNeighborFreshEnough(stale, servingAgeMs = fresh))
        assertEquals(true, TelephonyCollectorLogic.isNeighborFreshEnough(stale, servingAgeMs = stale))
        assertEquals(true, TelephonyCollectorLogic.isNeighborFreshEnough(stale, servingAgeMs = null))
    }

    @Test
    fun subscriptionInCallNeedsExactlyOneOffhookSim() {
        val offhook = TelephonyManager.CALL_STATE_OFFHOOK
        val idle = TelephonyManager.CALL_STATE_IDLE

        assertEquals(2, TelephonyCollectorLogic.subscriptionInCall(mapOf(1 to idle, 2 to offhook)))
        assertNull(TelephonyCollectorLogic.subscriptionInCall(mapOf(1 to idle, 2 to idle)))
        assertNull(TelephonyCollectorLogic.subscriptionInCall(mapOf(1 to offhook, 2 to offhook)))
        assertNull(TelephonyCollectorLogic.subscriptionInCall(mapOf(1 to null, 2 to TelephonyManager.CALL_STATE_RINGING)))
    }

    @Test
    fun unknownDataTypeDerivesNrStateFromRegisteredCells() {
        fun state(nr: Boolean, lte: Boolean) = TelephonyCollectorLogic.deriveNrState(
            dataNetworkType = null,
            displayNetworkType = null,
            displayOverrideNetworkType = null,
            hasRegisteredNr = nr,
            hasRegisteredLte = lte,
        )

        assertEquals(NrState.SA, state(nr = true, lte = false))
        assertEquals(NrState.NSA, state(nr = true, lte = true))
        assertEquals(NrState.NONE, state(nr = false, lte = true))
    }

    @Test
    fun knownNonLteDataTypeIgnoresRegisteredNr() {
        assertEquals(
            NrState.NONE,
            TelephonyCollectorLogic.deriveNrState(
                dataNetworkType = TelephonyManager.NETWORK_TYPE_UMTS,
                displayNetworkType = null,
                displayOverrideNetworkType = null,
                hasRegisteredNr = true,
                hasRegisteredLte = false,
            ),
        )
    }
}
