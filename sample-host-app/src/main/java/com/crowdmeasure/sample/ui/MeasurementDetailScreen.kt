package com.crowdmeasure.sample.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.crowdmeasure.sample.formatDateTime
import com.crowdmeasure.sample.label
import com.crowdmeasure.sample.typeName
import com.crowdmeasure.sdk.model.CarrierInfo
import com.crowdmeasure.sdk.model.CellRadio
import com.crowdmeasure.sdk.model.CellRadioSnapshot
import com.crowdmeasure.sdk.model.Measurement
import com.crowdmeasure.sdk.model.NrSignal
import java.util.Locale

/**
 * Every field of a [Measurement], grouped by what it describes. Missing values show as "—" so
 * it is clear the SDK reported nothing rather than the field being left out.
 */
@Composable
fun MeasurementDetailScreen(m: Measurement) {
    val net = m.environment.network
    val device = m.environment.device
    val perf = m.performance

    ScreenColumn {
        item {
            val meta = m.meta
            SectionCard("Device and app") {
                InfoRow("Model", meta.deviceModel)
                InfoRow("Brand", meta.brand)
                InfoRow("Manufacturer", meta.deviceManufacturer)
                InfoRow("Hardware", meta.hardware)
                InfoRow("Chipset", meta.chipset)
                InfoRow("Chipset maker", meta.chipsetManufacturer)
                InfoRow("Android", "${meta.androidRelease} (API ${meta.androidSdk})")
                InfoRow("OS", meta.deviceOS)
                InfoRow("Build ID", meta.buildID)
                InfoRow("Phone number", meta.userPhoneNumber)
                SubHeader("App")
                InfoRow("Name", meta.appName)
                InfoRow("Version", meta.appVersion)
                SubHeader("Record")
                InfoRow("Measured at", formatDateTime(meta.timestampUtcMs))
                InfoRow("Measurement ID", meta.measurementId)
            }
        }
        item {
            SectionCard("Device state") {
                InfoRow("Battery", device.batteryPct.unit("%"))
                InfoRow("Charging", device.charging.yesNo())
                InfoRow("Battery saver", device.batterySaver.yesNo())
                InfoRow("Screen on", device.screenOn.yesNo())
                InfoRow("Doze mode", device.dozeMode.yesNo())
                InfoRow("Data saver", device.dataSaver.yesNo())
                InfoRow("Thermal state", device.thermalState)
                InfoRow("CPU usage", device.cpuUsagePct.percent())
                InfoRow("Memory usage", device.memoryUsagePct.percent())
            }
        }


        item {
            SectionCard("Location") {
                val loc = m.environment.location
                InfoRow("Latitude", loc?.lat?.let { String.format(Locale.US, "%.6f", it) })
                InfoRow("Longitude", loc?.lon?.let { String.format(Locale.US, "%.6f", it) })
                InfoRow(
                    "Accuracy", loc?.accuracyMeters?.let { String.format(Locale.US, "%.0f m", it) })
            }
        }
        item {
            SectionCard("Network") {
                InfoRow("Transport", net.transport.label())
                InfoRow("Validated internet", net.validatedInternet.yesNo())
                InfoRow("Captive portal", net.captivePortal.yesNo())
                InfoRow("VPN", net.vpn.yesNo())
                InfoRow("Metered", net.metered.yesNo())
                SubHeader("Public IP")
                InfoRow("Address", net.ip.publicIp)
                InfoRow("ISP", net.ip.ispName)
                InfoRow("ASN", net.ip.asn?.let { "AS$it" })
            }
        }
        net.dataUsage?.let { usage ->
            item {
                SectionCard("Data usage") {
                    InfoRow("Downloaded", usage.dlMB.fixed(2, "MB"))
                    InfoRow("Uploaded", usage.ulMB.fixed(2, "MB"))
                    InfoRow("Download rate", usage.dlKbps.fixed(1, "kbps"))
                    InfoRow("Upload rate", usage.ulKbps.fixed(1, "kbps"))
                }
            }
        }

        net.wifi?.let { wifi ->
            item {
                SectionCard("Wi-Fi") {
                    InfoRow("SSID", wifi.ssid?.removeSurrounding("\""))
                    InfoRow("BSSID hash", wifi.bssidHash)
                    InfoRow("Standard", wifi.standard.label())
                    InfoRow("Frequency", wifi.frequencyMhz.unit("MHz"))
                    InfoRow("Channel width", wifi.channelWidthMhz.unit("MHz"))
                    InfoRow("RSSI", wifi.rssiDbm.unit("dBm"))
                    InfoRow("Link speed", wifi.linkSpeedMbps.unit("Mbps"))
                    InfoRow("TX link speed", wifi.txLinkSpeedMbps.unit("Mbps"))
                    InfoRow("RX link speed", wifi.rxLinkSpeedMbps.unit("Mbps"))
                }
            }
        }

        net.cell?.let { cell ->
            item {
                SectionCard("Cellular") {
                    InfoRow("Radio technology", cell.rat)
                    InfoRow("5G mode", cell.nrState.name)
                    InfoRow("Data network", cell.dataNetworkType)
                    InfoRow("Voice network", cell.voiceNetworkType)
                    InfoRow("Roaming", cell.roaming.yesNo())
                    InfoRow("Measured subscription", cell.collectedSubscriptionId?.toString())
                    InfoRow("Measured SIM slot", cell.collectedSimSlotIndex?.toString())
                }
            }
            cell.simCarriers.forEachIndexed { index, sim ->
                item { SimCard(index, sim) }
            }
            item {
                SectionCard("Serving cell") {
                    val serving = cell.serving
                    if (serving == null) InfoRow("Serving cell", null) else RadioFields(serving)
                }
            }
            if (cell.neighbors.isNotEmpty()) {
                item {
                    SectionCard("Neighbour cells", subtitle = "${cell.neighbors.size} reported") {
                        cell.neighbors.forEachIndexed { i, n ->
                            SubHeader("#${i + 1} · ${n.radio.typeName()}")
                            RadioFields(n, showType = false)
                        }
                    }
                }
            }
            item {
                SectionCard("Performance") {
                    InfoRow("Endpoint", perf.endpointId)
                    InfoRow("Protocol", perf.protocol.name)
                    SubHeader("Connection setup")
                    InfoRow("DNS lookup", perf.dnsMs.unit("ms"))
                    InfoRow("Connect", perf.connectMs.unit("ms"))
                    InfoRow("TLS handshake", perf.tlsMs.unit("ms"))
                    SubHeader("TCP ping")
                    InfoRow("Average", perf.pingAvgMs.unit("ms"))
                    InfoRow("Minimum", perf.pingMinMs.unit("ms"))
                    InfoRow("Maximum", perf.pingMaxMs.unit("ms"))
                    InfoRow("Jitter", perf.pingJitterMs.unit("ms"))
                    InfoRow("Packet loss", perf.pingPacketLossPct.percent())
                    SubHeader("HTTP probes")
                    InfoRow("Latency average", perf.httpLatencyAvgMs.unit("ms"))
                    InfoRow("Latency p95", perf.httpLatencyP95Ms.unit("ms"))
                    InfoRow("Jitter", perf.jitterMs.unit("ms"))
                    InfoRow("TTFB average", perf.ttfbAvgMs.unit("ms"))
                    InfoRow("TTFB p95", perf.ttfbP95Ms.unit("ms"))
                    InfoRow("Probes attempted", perf.probesAttempted.toString())
                    InfoRow("Probes succeeded", perf.probesSucceeded.toString())
                    InfoRow("Probes failed", perf.probesFailed.toString())
                    InfoRow("Probe failure rate", perf.probeFailurePct.percent())
                    InfoRow("Stalls", perf.stallsCount?.toString())
                    InfoRow("Longest stall", perf.maxStallMs.unit("ms"))
                    InfoRow("HTTP status", perf.httpStatus?.toString())
                    InfoRow("Server region", perf.serverRegion)
                    InfoRow("Response body started", perf.firstResponseBodyStarted.yesNo())
                }
            }
        }
    }
}

@Composable
private fun SimCard(index: Int, sim: CarrierInfo) {
    val roles = listOfNotNull(
        "data".takeIf { sim.isDefaultData == true },
        "voice".takeIf { sim.isDefaultVoice == true },
        "SMS".takeIf { sim.isDefaultSms == true },
    )
    SectionCard(
        title = "SIM ${sim.simSlotIndex?.let { it + 1 } ?: index + 1}" + (sim.displayName
            ?: sim.carrierName)?.let { " · $it" }.orEmpty(),
        subtitle = roles.takeIf { it.isNotEmpty() }?.joinToString(prefix = "Default for "),
    ) {
        InfoRow("Carrier", sim.carrierName)
        InfoRow("Display name", sim.displayName)
        InfoRow("SIM operator", sim.simOperatorName)
        InfoRow("SIM operator ID", sim.simOperatorId)
        InfoRow("MCC / MNC", "${sim.mcc ?: "—"} / ${sim.mnc ?: "—"}")
        InfoRow("Country", sim.countryIso?.uppercase())
        InfoRow("Carrier ID", sim.carrierId?.toString())
        InfoRow("Duplex mode", sim.duplexMode)
        InfoRow("Subscription ID", sim.subscriptionId?.toString())
        InfoRow("SIM slot index", sim.simSlotIndex?.toString())
        InfoRow("Card ID", sim.cardId?.toString())
        InfoRow("eSIM", sim.isEmbedded.yesNo())
        InfoRow("Data roaming", sim.dataRoaming.yesNo())
        InfoRow("Active data", sim.isActiveData.yesNo())
        InfoRow("Default data", sim.isDefaultData.yesNo())
        InfoRow("Default voice", sim.isDefaultVoice.yesNo())
        InfoRow("Default SMS", sim.isDefaultSms.yesNo())
    }
}

/** The cell snapshot fields followed by every technology-specific radio field. */
@Composable
private fun RadioFields(s: CellRadioSnapshot, showType: Boolean = true) {
    if (showType) InfoRow("Technology", s.radio.typeName())
    InfoRow("Registered", s.isRegistered.yesNo())
    InfoRow("Signal", s.dbm.unit("dBm"))
    InfoRow("ASU level", s.asuLevel?.toString())
    InfoRow("Signal level (0–4)", s.level?.toString())
    InfoRow("Subscription ID", s.subscriptionId?.toString())
    InfoRow("Observed after start", s.timestampOffsetMs.unit("ms"))
    when (val r = s.radio) {
        is CellRadio.Gsm -> {
            InfoRow("Cell ID", r.cellId?.toString())
            InfoRow("LAC", r.lac?.toString())
            InfoRow("BSIC", r.bsic?.toString())
            InfoRow("ARFCN", r.arfcn?.toString())
            InfoRow("RSSI", r.rssiDbm.unit("dBm"))
            InfoRow("Timing advance", r.timingAdvance?.toString())
        }

        is CellRadio.Wcdma -> {
            InfoRow("Cell ID", r.cellId?.toString())
            InfoRow("LAC", r.lac?.toString())
            InfoRow("PSC", r.psc?.toString())
            InfoRow("UARFCN", r.uarfcn?.toString())
            InfoRow("Ec/No", r.ecNoDb.unit("dB"))
        }

        is CellRadio.Lte -> {
            InfoRow("Cell ID", r.cellId?.toString())
            InfoRow("TAC", r.tac?.toString())
            InfoRow("PCI", r.pci?.toString())
            InfoRow("EARFCN", r.earfcn?.toString())
            InfoRow("Bands", r.bands.bands())
            InfoRow("Bandwidth", r.bandwidthKhz.unit("kHz"))
            InfoRow("RSRP", r.rsrpDbm.unit("dBm"))
            InfoRow("RSRQ", r.rsrqDb.unit("dB"))
            InfoRow("RSSNR", r.rssnrDb.unit("dB"))
            InfoRow("RSSI", r.rssiDbm.unit("dBm"))
            InfoRow("CQI", r.cqi?.toString())
            InfoRow("Timing advance", r.timingAdvance?.toString())
            InfoRow("MIMO layers", r.mimoLayers?.toString())
        }

        is CellRadio.Nr -> {
            InfoRow("Cell ID (NCI)", r.cellId?.toString())
            InfoRow("TAC", r.tac?.toString())
            InfoRow("PCI", r.pci?.toString())
            InfoRow("NR-ARFCN", r.nrarfcn?.toString())
            InfoRow("Bands", r.bands.bands())
            InfoRow("Bandwidth", r.bandwidthKhz.unit("kHz"))
            InfoRow("MIMO layers", r.mimoLayers?.toString())
            NrSignalRows("SS", r.ss)
            NrSignalRows("CSI", r.csi)
        }
    }
}

@Composable
private fun NrSignalRows(prefix: String, signal: NrSignal?) {
    InfoRow("$prefix-RSRP", signal?.rsrpDbm.unit("dBm"))
    InfoRow("$prefix-RSRQ", signal?.rsrqDb.unit("dB"))
    InfoRow("$prefix-SINR", signal?.sinrDb.unit("dB"))
}

@Composable
private fun SubHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 2.dp),
    )
}

private fun Boolean?.yesNo(): String? = this?.let { if (it) "Yes" else "No" }
private fun Number?.unit(unit: String): String? = this?.let { "$it $unit" }
private fun Double?.percent(): String? = this?.let { String.format(Locale.US, "%.1f %%", it) }
private fun Double?.fixed(decimals: Int, unit: String): String? =
    this?.let { String.format(Locale.US, "%.${decimals}f $unit", it) }

// An empty list means the device did not report bands, not that there are none.
private fun List<Int>.bands(): String? = takeIf { it.isNotEmpty() }?.joinToString()
