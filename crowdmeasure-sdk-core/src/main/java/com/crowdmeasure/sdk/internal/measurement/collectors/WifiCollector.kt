package com.crowdmeasure.sdk.internal.measurement.collectors

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.ScanResult
import android.net.wifi.WifiInfo as AndroidWifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import androidx.annotation.RequiresApi
import com.crowdmeasure.sdk.model.WifiInfo
import com.crowdmeasure.sdk.model.WifiStandard
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

object WifiCollector {

    /** How long to wait for the network callback to deliver the current Wi-Fi details. */
    private const val CALLBACK_TIMEOUT_MS = 1_000L

    /**
     * Returns the connected Wi-Fi link, or null when there is none (for example Wi-Fi dropped
     * after the transport check) or reading it failed. A failure here never fails the measurement.
     */
    suspend fun collect(context: Context): WifiInfo? = try {
        collectOrThrow(context)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    private suspend fun collectOrThrow(context: Context): WifiInfo? {
        val info = resolveWifiInfo(context) ?: return null

        val rssiDbm = WifiCollectorLogic.validRssi(info.rssi)
        val frequencyMhz = WifiCollectorLogic.validFrequency(info.frequency)
        // Neither signal nor frequency is what Android returns when no Wi-Fi link is up.
        if (rssiDbm == null && frequencyMhz == null) return null

        val bssid = WifiCollectorLogic.validBssid(info.bssid)
        val scan = resolveScanResult(context, bssid, frequencyMhz)
        val channelWidthMhz = WifiCollectorLogic.channelWidthMhz(scan?.channelWidth)

        return WifiInfo(
            // Raw BSSID; the field keeps its historical name.
            bssidHash = bssid,
            ssid = WifiCollectorLogic.validSsid(info.ssid),
            standard = WifiCollectorLogic.deriveStandard(
                osStandard = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) info.wifiStandard else null,
                frequencyMhz = frequencyMhz,
                channelWidthMhz = channelWidthMhz,
            ),
            frequencyMhz = frequencyMhz,
            channelWidthMhz = channelWidthMhz,
            rssiDbm = rssiDbm,
            linkSpeedMbps = WifiCollectorLogic.validLinkSpeed(info.linkSpeed),
            txLinkSpeedMbps = WifiCollectorLogic.validLinkSpeed(info.txLinkSpeedMbps),
            rxLinkSpeedMbps = WifiCollectorLogic.validLinkSpeed(info.rxLinkSpeedMbps),
        )
    }

    private suspend fun resolveWifiInfo(context: Context): AndroidWifiInfo? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val cm = context.getSystemService(ConnectivityManager::class.java)
            if (cm != null) {
                awaitWifiInfoWithLocation(cm)?.let { return it }
            }
        }
        // API 29-30, or no callback answer in time: the deprecated getter still describes the
        // connected link (SSID/BSSID only with location access).
        @Suppress("DEPRECATION")
        return context.applicationContext.getSystemService(WifiManager::class.java)?.connectionInfo
    }

    /**
     * On API 31+ the [AndroidWifiInfo] in `getNetworkCapabilities(...).transportInfo` always has
     * SSID and BSSID redacted. Only a callback registered with `FLAG_INCLUDE_LOCATION_INFO`
     * receives them (still subject to location permission and location being on).
     */
    @RequiresApi(Build.VERSION_CODES.S)
    private suspend fun awaitWifiInfoWithLocation(cm: ConnectivityManager): AndroidWifiInfo? {
        // Prefer the active network when it is Wi-Fi itself; behind a VPN accept any Wi-Fi network.
        val preferred: Network? = cm.activeNetwork?.takeIf { network ->
            cm.getNetworkCapabilities(network)?.let {
                it.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
                    !it.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
            } == true
        }
        val result = CompletableDeferred<AndroidWifiInfo>()
        val callback = object : ConnectivityManager.NetworkCallback(FLAG_INCLUDE_LOCATION_INFO) {
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                if (preferred != null && network != preferred) return
                (caps.transportInfo as? AndroidWifiInfo)?.let { result.complete(it) }
            }
        }
        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .build()
        try {
            cm.registerNetworkCallback(request, callback)
        } catch (e: RuntimeException) {
            // For example TooManyRequestsException when the app holds too many callbacks.
            return null
        }
        return try {
            withTimeoutOrNull(CALLBACK_TIMEOUT_MS) { result.await() }
        } finally {
            runCatching { cm.unregisterNetworkCallback(callback) }
        }
    }

    /**
     * Cached scan result of the connected AP, used only for channel width. It is accepted only
     * when it was seen on the frequency the device is connected on, so an AP that has since
     * changed channel does not report its old width.
     */
    private fun resolveScanResult(context: Context, bssid: String?, frequencyMhz: Int?): ScanResult? {
        if (bssid == null) return null
        if (!PlatformChecks.hasFineLocation(context)) return null

        val wifiManager = context.applicationContext.getSystemService(WifiManager::class.java)
            ?: return null

        return try {
            @Suppress("MissingPermission")
            wifiManager.scanResults.firstOrNull {
                WifiCollectorLogic.scanMatches(it.BSSID, it.frequency, bssid, frequencyMhz)
            }
        } catch (e: Exception) {
            null
        }
    }
}

/** Value handling for [WifiCollector], free of Android objects so it can be unit tested. */
internal object WifiCollectorLogic {

    private val BSSID_PLACEHOLDER_VALUES = setOf(
        "00:00:00:00:00:00",
        "02:00:00:00:00:00",
    )

    /** `WifiInfo.MIN_RSSI`; Android's invalid value is -127. */
    private const val MIN_VALID_RSSI = -126

    private val BAND_6_GHZ = 5925..7125

    fun validRssi(rssi: Int): Int? = rssi.takeIf { it in MIN_VALID_RSSI..-1 }

    /** `WifiInfo.LINK_SPEED_UNKNOWN` (-1) and 0 mean "not known". */
    fun validLinkSpeed(mbps: Int): Int? = mbps.takeIf { it > 0 }

    fun validFrequency(mhz: Int): Int? = mhz.takeIf { it > 0 }

    fun validSsid(ssid: String?): String? = ssid
        ?.takeUnless { it == UNKNOWN_SSID }
        ?.removeSurrounding("\"")
        ?.takeUnless { it.isBlank() }

    fun validBssid(bssid: String?): String? = bssid
        ?.takeUnless { it.isBlank() || it.lowercase() in BSSID_PLACEHOLDER_VALUES }

    fun scanMatches(scanBssid: String?, scanFrequencyMhz: Int, bssid: String, frequencyMhz: Int?): Boolean =
        scanBssid.equals(bssid, ignoreCase = true) &&
            (frequencyMhz == null || scanFrequencyMhz == frequencyMhz)

    fun channelWidthMhz(scanChannelWidth: Int?): Int? = when (scanChannelWidth) {
        CHANNEL_WIDTH_20MHZ -> 20
        CHANNEL_WIDTH_40MHZ -> 40
        CHANNEL_WIDTH_80MHZ -> 80
        CHANNEL_WIDTH_160MHZ -> 160
        // 80+80 carries as much as a contiguous 160 MHz channel.
        CHANNEL_WIDTH_80MHZ_PLUS_MHZ -> 160
        CHANNEL_WIDTH_320MHZ -> 320
        else -> null
    }

    /**
     * The OS-reported standard (API 30+) wins. Without one, only what band and channel width
     * prove is reported, as a lower bound: 320 MHz exists only in Wi-Fi 7, 6 GHz needs at least
     * Wi-Fi 6, 80/160 MHz at least Wi-Fi 5, 40 MHz at least Wi-Fi 4. Anything else is UNKNOWN,
     * because 20 MHz on 2.4/5 GHz may also be 802.11a/b/g.
     */
    fun deriveStandard(osStandard: Int?, frequencyMhz: Int?, channelWidthMhz: Int?): WifiStandard {
        val is6Ghz = frequencyMhz != null && frequencyMhz in BAND_6_GHZ
        when (osStandard) {
            WIFI_STANDARD_11N -> return WifiStandard.WIFI_4
            WIFI_STANDARD_11AC -> return WifiStandard.WIFI_5
            WIFI_STANDARD_11AX -> return if (is6Ghz) WifiStandard.WIFI_6E else WifiStandard.WIFI_6
            WIFI_STANDARD_11BE -> return WifiStandard.WIFI_7
            // 802.11a/b/g and 60 GHz WiGig have no enum value.
            WIFI_STANDARD_LEGACY, WIFI_STANDARD_11AD -> return WifiStandard.UNKNOWN
        }
        if (frequencyMhz == null) return WifiStandard.UNKNOWN
        return when {
            channelWidthMhz == 320 -> WifiStandard.WIFI_7
            is6Ghz -> WifiStandard.WIFI_6E
            channelWidthMhz == 80 || channelWidthMhz == 160 -> WifiStandard.WIFI_5
            channelWidthMhz == 40 -> WifiStandard.WIFI_4
            else -> WifiStandard.UNKNOWN
        }
    }

    // Platform constant values, copied so this logic runs in plain JVM tests and on every API level.
    private const val UNKNOWN_SSID = "<unknown ssid>" // WifiManager.UNKNOWN_SSID
    private const val CHANNEL_WIDTH_20MHZ = 0 // ScanResult.CHANNEL_WIDTH_*
    private const val CHANNEL_WIDTH_40MHZ = 1
    private const val CHANNEL_WIDTH_80MHZ = 2
    private const val CHANNEL_WIDTH_160MHZ = 3
    private const val CHANNEL_WIDTH_80MHZ_PLUS_MHZ = 4
    private const val CHANNEL_WIDTH_320MHZ = 5 // API 33
    private const val WIFI_STANDARD_LEGACY = 1 // ScanResult.WIFI_STANDARD_*, API 30
    private const val WIFI_STANDARD_11N = 4
    private const val WIFI_STANDARD_11AC = 5
    private const val WIFI_STANDARD_11AX = 6
    private const val WIFI_STANDARD_11AD = 7
    private const val WIFI_STANDARD_11BE = 8 // API 33
}
