package com.crowdmeasure.sdk.internal.measurement.collectors

import com.crowdmeasure.sdk.model.TransportType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkCollectorLogicTest {

    private fun flags(
        wifi: Boolean = false,
        cellular: Boolean = false,
        vpn: Boolean = false,
        notMetered: Boolean = false,
        temporarilyNotMetered: Boolean = false,
    ) = NetworkFlags(
        wifi = wifi,
        cellular = cellular,
        vpn = vpn,
        validated = true,
        captivePortal = false,
        notMetered = notMetered,
        temporarilyNotMetered = temporarilyNotMetered,
    )

    @Test
    fun transportFollowsUnderlyingLinkAndVpnOverWifiIsWifi() {
        assertEquals(TransportType.NONE, NetworkCollectorLogic.transport(null))
        assertEquals(TransportType.WIFI, NetworkCollectorLogic.transport(flags(wifi = true)))
        assertEquals(TransportType.CELL, NetworkCollectorLogic.transport(flags(cellular = true)))
        assertEquals(TransportType.WIFI, NetworkCollectorLogic.transport(flags(wifi = true, vpn = true)))
        assertEquals(TransportType.CELL, NetworkCollectorLogic.transport(flags(cellular = true, vpn = true)))
        // Ethernet, USB, satellite, or a VPN that declares no underlying transport.
        assertEquals(TransportType.OTHER, NetworkCollectorLogic.transport(flags()))
        assertEquals(TransportType.OTHER, NetworkCollectorLogic.transport(flags(vpn = true)))
    }

    @Test
    fun temporarilyUnmeteredIsNotMetered() {
        assertTrue(NetworkCollectorLogic.metered(flags(cellular = true)))
        assertFalse(NetworkCollectorLogic.metered(flags(wifi = true, notMetered = true)))
        assertFalse(NetworkCollectorLogic.metered(flags(cellular = true, temporarilyNotMetered = true)))
    }

    @Test
    fun publicIpIsLookedUpOnlyOnWifi() {
        fun lookUp(transport: TransportType, allowed: Boolean = true, enabled: Boolean = true) =
            NetworkCollectorLogic.shouldLookUpPublicIp(transport, allowed, enabled)

        assertTrue(lookUp(TransportType.WIFI))
        assertFalse(lookUp(TransportType.CELL))
        assertFalse(lookUp(TransportType.OTHER))
        assertFalse(lookUp(TransportType.NONE))
        assertFalse(lookUp(TransportType.WIFI, allowed = false))
        assertFalse(lookUp(TransportType.WIFI, enabled = false))
    }
}

class IpCollectorLogicTest {

    @Test
    fun onlyIpLiteralsAreAccepted() {
        assertEquals("203.0.113.24", IpCollectorLogic.validIp(" 203.0.113.24 "))
        assertEquals("2001:db8::1", IpCollectorLogic.validIp("2001:db8::1"))
        assertNull(IpCollectorLogic.validIp(null))
        assertNull(IpCollectorLogic.validIp(""))
        assertNull(IpCollectorLogic.validIp("256.1.1.1"))
        assertNull(IpCollectorLogic.validIp("1.2.3"))
        assertNull(IpCollectorLogic.validIp("login.portal.example"))
        assertNull(IpCollectorLogic.validIp("<html>"))
    }

    @Test
    fun orgSplitsIntoAsnAndName() {
        assertEquals(64500 to "Example ISP Ltd", IpCollectorLogic.parseOrg("AS64500 Example ISP Ltd"))
        assertEquals(64500 to null, IpCollectorLogic.parseOrg("AS64500"))
        assertEquals(null to "Example ISP", IpCollectorLogic.parseOrg("Example ISP"))
        assertEquals(null to null, IpCollectorLogic.parseOrg(""))
        assertEquals(null to null, IpCollectorLogic.parseOrg(null))
    }
}
