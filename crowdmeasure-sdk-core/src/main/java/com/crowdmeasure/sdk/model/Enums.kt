package com.crowdmeasure.sdk.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
// OTHER: Ethernet, USB, Bluetooth, satellite and other non-Wi-Fi, non-cellular links.
// NONE: no active network, the network's details could not be read, or Android blocks this app's
// network access at that moment (e.g. Doze or Data Saver in the background).
// MIXED: reserved; the SDK does not produce it.
enum class TransportType { WIFI, CELL, OTHER, NONE, MIXED }

@Serializable
enum class RecordState { PENDING, UPLOADED, FAILED }

@Serializable
enum class ProtocolType { HTTP1_1, HTTP2, UNKNOWN }

@Serializable
enum class WifiStandard {
    // Without an OS-reported standard (API 29, or the OS says unknown) the value is a lower
    // bound proven by band and channel width; otherwise UNKNOWN. 802.11a/b/g is UNKNOWN.
    UNKNOWN,
    WIFI_4,   // 802.11n (or a 40 MHz channel without an OS-reported standard)
    WIFI_5,   // 802.11ac (or an 80/160 MHz channel without an OS-reported standard)
    WIFI_6,   // 802.11ax on 2.4/5 GHz
    WIFI_6E,  // 802.11ax on 6 GHz (or any 6 GHz link without an OS-reported standard)
    WIFI_7,   // 802.11be (OS-reported, or a 320 MHz channel, which only Wi-Fi 7 has)
}

/**
 * 5G NR operating mode.
 *
 * [NONE] — no NR component detected.
 * [NSA] — Non-Standalone: NR secondary cell anchored to LTE.
 * [SA]  — Standalone: NR serving cell with no LTE anchor.
 */
@Serializable
enum class NrState {
    @SerialName("none")
    NONE,

    @SerialName("nsa")
    NSA,

    @SerialName("sa")
    SA,
}

/**
 * Typed representation of [android.os.PowerManager] thermal status constants.
 *
 * Maps 1-to-1 to [android.os.PowerManager.THERMAL_STATUS_*] (API 29+).
 * [UNKNOWN] is used when the API is unavailable (< API 29) or returns an
 * unrecognized value.
 */
@Serializable
enum class ThermalStatus {
    @SerialName("none")
    NONE,        // THERMAL_STATUS_NONE     = 0

    @SerialName("light")
    LIGHT,       // THERMAL_STATUS_LIGHT    = 1

    @SerialName("moderate")
    MODERATE,    // THERMAL_STATUS_MODERATE = 2

    @SerialName("severe")
    SEVERE,      // THERMAL_STATUS_SEVERE   = 3

    @SerialName("critical")
    CRITICAL,    // THERMAL_STATUS_CRITICAL = 4

    @SerialName("emergency")
    EMERGENCY,  // THERMAL_STATUS_EMERGENCY= 5

    @SerialName("shutdown")
    SHUTDOWN,    // THERMAL_STATUS_SHUTDOWN = 6

    @SerialName("unknown")
    UNKNOWN,     // < API 29 or unrecognized value
}

