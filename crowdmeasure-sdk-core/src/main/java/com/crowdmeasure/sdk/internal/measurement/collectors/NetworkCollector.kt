package com.crowdmeasure.sdk.internal.measurement.collectors

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.core.content.getSystemService
import com.crowdmeasure.sdk.CrowdMeasureConfig
import com.crowdmeasure.sdk.PublicIpPolicy
import com.crowdmeasure.sdk.model.IpInfo
import com.crowdmeasure.sdk.model.NetworkEnvironment
import com.crowdmeasure.sdk.model.TransportType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import okhttp3.OkHttpClient

object NetworkCollector {

    /**
     * The public IP lookup runs only on Wi-Fi (see [NetworkCollectorLogic.shouldLookUpPublicIp]);
     * [allowNetworkRequests] false also skips it.
     *
     * [network] is the network the measurement runs on (the one the HTTP client is bound to).
     * Null falls back to the current active network.
     *
     * A failure reading any part (capabilities, Wi-Fi, cell, public IP, data usage) leaves that
     * part null instead of failing the measurement.
     */
    @RequiresApi(Build.VERSION_CODES.Q)
    suspend fun collect(
        context: Context,
        okHttp: OkHttpClient,
        config: CrowdMeasureConfig,
        allowNetworkRequests: Boolean = true,
        measurementStartElapsedRealtimeMs: Long? = null,
        network: Network? = null,
    ): NetworkEnvironment = coroutineScope {
        val cm = context.getSystemService<ConnectivityManager>()
        val measured = network ?: safely { cm?.activeNetwork }
        val flags = cm?.let { readFlags(it, measured) }
        val transport = NetworkCollectorLogic.transport(flags)

        // Read before the IP lookup starts, so the lookup's own traffic is not counted.
        val dataUsage = safely { DataUsageCollector.collect() }

        // The lookup can take seconds; run it alongside the Wi-Fi and cell reads so those stay
        // next to the transport check instead of waiting for it.
        val ip = async {
            if (NetworkCollectorLogic.shouldLookUpPublicIp(
                    transport = transport,
                    allowNetworkRequests = allowNetworkRequests,
                    enabled = config.collectors.publicIpEnabled &&
                            config.publicIpPolicy == PublicIpPolicy.RAW,
                )
            ) {
                safely { IpCollector.collect(okHttp) } ?: IpInfo()
            } else IpInfo()
        }

        // Null when Wi-Fi dropped after the transport check or could not be read.
        val wifi = if (config.collectors.wifiEnabled && transport == TransportType.WIFI) {
            WifiCollector.collect(context)
        } else null
        // Cell radio info is read passively (no traffic), so it is collected on every transport.
        val cell = if (config.collectors.cellularEnabled) {
            safely {
                TelephonyCollector.collect(
                    context,
                    measurementStartElapsedRealtimeMs = measurementStartElapsedRealtimeMs,
                )
            }
        } else null

        val ipInfo = ip.await()

        // Android needs a few seconds to validate a network it just joined. If it was not yet
        // validated, re-read the validation and captive-portal flags now that the reads above
        // took their time; keep the first reading if the network is gone.
        val later = if (flags != null && !flags.validated && cm != null) {
            readFlags(cm, measured)
        } else null
        val validation = later ?: flags

        NetworkEnvironment(
            transport = transport,
            ip = ipInfo,
            validatedInternet = validation?.validated,
            captivePortal = validation?.captivePortal,
            vpn = flags?.vpn,
            metered = flags?.let(NetworkCollectorLogic::metered),
            wifi = wifi,
            cell = cell,
            dataUsage = dataUsage,
        )
    }

    private fun readFlags(cm: ConnectivityManager, network: Network?): NetworkFlags? {
        network ?: return null
        val caps = safely { cm.getNetworkCapabilities(network) } ?: return null
        return safely { caps.toFlags() }
    }

    private fun NetworkCapabilities.toFlags() = NetworkFlags(
        wifi = hasTransport(NetworkCapabilities.TRANSPORT_WIFI),
        cellular = hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR),
        vpn = hasTransport(NetworkCapabilities.TRANSPORT_VPN),
        validated = hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED),
        captivePortal = hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL),
        notMetered = hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED),
        temporarilyNotMetered = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            hasCapability(NetworkCapabilities.NET_CAPABILITY_TEMPORARILY_NOT_METERED),
    )

    private inline fun <T> safely(block: () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }
}

/** The capability bits the network snapshot uses, read once from [NetworkCapabilities]. */
internal data class NetworkFlags(
    val wifi: Boolean,
    val cellular: Boolean,
    val vpn: Boolean,
    val validated: Boolean,
    val captivePortal: Boolean,
    val notMetered: Boolean,
    val temporarilyNotMetered: Boolean,
)

internal object NetworkCollectorLogic {

    /**
     * Over a VPN, Android lists the VPN's underlying transports on the VPN network, so a VPN over
     * Wi-Fi is [TransportType.WIFI] (with `vpn = true`). Ethernet, USB, Bluetooth and satellite
     * are [TransportType.OTHER]; no network (or capabilities that could not be read) is NONE.
     */
    fun transport(flags: NetworkFlags?): TransportType = when {
        flags == null -> TransportType.NONE
        flags.wifi -> TransportType.WIFI
        flags.cellular -> TransportType.CELL
        else -> TransportType.OTHER
    }

    /**
     * The public IP is looked up only on Wi-Fi (a VPN over Wi-Fi included). On mobile data, any
     * other transport or no network it is skipped, whatever the operator.
     */
    fun shouldLookUpPublicIp(
        transport: TransportType,
        allowNetworkRequests: Boolean,
        enabled: Boolean,
    ): Boolean = enabled && allowNetworkRequests && transport == TransportType.WIFI

    /** A network the carrier made temporarily free (API 30+, e.g. some 5G plans) is not metered. */
    fun metered(flags: NetworkFlags): Boolean = !flags.notMetered && !flags.temporarilyNotMetered
}
