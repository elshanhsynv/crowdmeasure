package com.crowdmeasure.sdk.internal.measurement.collectors

import com.crowdmeasure.sdk.model.WifiStandard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WifiCollectorLogicTest {

    @Test
    fun placeholderValuesBecomeNull() {
        assertNull(WifiCollectorLogic.validRssi(-127))
        assertNull(WifiCollectorLogic.validRssi(0))
        assertEquals(-54, WifiCollectorLogic.validRssi(-54))
        assertEquals(-126, WifiCollectorLogic.validRssi(-126))

        assertNull(WifiCollectorLogic.validLinkSpeed(-1))
        assertNull(WifiCollectorLogic.validLinkSpeed(0))
        assertEquals(866, WifiCollectorLogic.validLinkSpeed(866))

        assertNull(WifiCollectorLogic.validFrequency(-1))
        assertEquals(5180, WifiCollectorLogic.validFrequency(5180))
    }

    @Test
    fun ssidIsUnquotedAndRedactedOrEmptyIsNull() {
        assertEquals("Office WiFi", WifiCollectorLogic.validSsid("\"Office WiFi\""))
        assertNull(WifiCollectorLogic.validSsid("<unknown ssid>"))
        assertNull(WifiCollectorLogic.validSsid("\"\""))
        assertNull(WifiCollectorLogic.validSsid(null))
    }

    @Test
    fun placeholderBssidIsNullAndRealBssidIsKeptRaw() {
        assertNull(WifiCollectorLogic.validBssid("02:00:00:00:00:00"))
        assertNull(WifiCollectorLogic.validBssid("00:00:00:00:00:00"))
        assertNull(WifiCollectorLogic.validBssid(""))
        assertEquals("A4:2B:B0:C1:7E:19", WifiCollectorLogic.validBssid("A4:2B:B0:C1:7E:19"))
    }

    @Test
    fun scanMustMatchBssidAndConnectedFrequency() {
        assertTrue(WifiCollectorLogic.scanMatches("a4:2b:b0:c1:7e:19", 5180, "A4:2B:B0:C1:7E:19", 5180))
        assertFalse(WifiCollectorLogic.scanMatches("a4:2b:b0:c1:7e:19", 5500, "a4:2b:b0:c1:7e:19", 5180))
        assertFalse(WifiCollectorLogic.scanMatches("a4:2b:b0:c1:7e:20", 5180, "a4:2b:b0:c1:7e:19", 5180))
        assertTrue(WifiCollectorLogic.scanMatches("a4:2b:b0:c1:7e:19", 5500, "a4:2b:b0:c1:7e:19", null))
    }

    @Test
    fun channelWidthMapsEightyPlusEightyToOneSixty() {
        assertEquals(20, WifiCollectorLogic.channelWidthMhz(0))
        assertEquals(80, WifiCollectorLogic.channelWidthMhz(2))
        assertEquals(160, WifiCollectorLogic.channelWidthMhz(4))
        assertEquals(320, WifiCollectorLogic.channelWidthMhz(5))
        assertNull(WifiCollectorLogic.channelWidthMhz(null))
        assertNull(WifiCollectorLogic.channelWidthMhz(99))
    }

    @Test
    fun osReportedStandardWins() {
        assertEquals(WifiStandard.WIFI_6, WifiCollectorLogic.deriveStandard(6, 5180, 80))
        assertEquals(WifiStandard.WIFI_6E, WifiCollectorLogic.deriveStandard(6, 5975, 160))
        assertEquals(WifiStandard.WIFI_7, WifiCollectorLogic.deriveStandard(8, 5180, 80))
        assertEquals(WifiStandard.WIFI_4, WifiCollectorLogic.deriveStandard(4, 2437, 20))
    }

    @Test
    fun legacyIsNotGuessedFromBand() {
        assertEquals(WifiStandard.UNKNOWN, WifiCollectorLogic.deriveStandard(1, 5180, 20))
        assertEquals(WifiStandard.UNKNOWN, WifiCollectorLogic.deriveStandard(1, 2437, 20))
        assertEquals(WifiStandard.UNKNOWN, WifiCollectorLogic.deriveStandard(7, 60480, null))
    }

    @Test
    fun withoutOsStandardOnlyProvenLowerBoundIsReported() {
        assertEquals(WifiStandard.UNKNOWN, WifiCollectorLogic.deriveStandard(null, 5180, 20))
        assertEquals(WifiStandard.UNKNOWN, WifiCollectorLogic.deriveStandard(0, 2437, null))
        assertEquals(WifiStandard.WIFI_4, WifiCollectorLogic.deriveStandard(null, 2437, 40))
        assertEquals(WifiStandard.WIFI_5, WifiCollectorLogic.deriveStandard(null, 5180, 80))
        assertEquals(WifiStandard.WIFI_6E, WifiCollectorLogic.deriveStandard(null, 5975, 160))
        assertEquals(WifiStandard.WIFI_7, WifiCollectorLogic.deriveStandard(0, 5975, 320))
        assertEquals(WifiStandard.UNKNOWN, WifiCollectorLogic.deriveStandard(null, null, 80))
    }
}
