package com.crowdmeasure.sample

import android.text.format.DateUtils
import com.crowdmeasure.sdk.CrowdMeasureError
import com.crowdmeasure.sdk.background.BackgroundError
import com.crowdmeasure.sdk.calls.CallSamplingError
import com.crowdmeasure.sdk.model.CarrierInfo
import com.crowdmeasure.sdk.model.CellRadio
import com.crowdmeasure.sdk.model.CellRadioSnapshot
import com.crowdmeasure.sdk.model.Measurement
import com.crowdmeasure.sdk.model.NrState
import com.crowdmeasure.sdk.model.TransportType
import java.text.DateFormat
import java.util.Date
import java.util.Locale

/** Turns any SDK error into a short sentence for a snackbar. */
fun Any.describe(): String = when (this) {
    is CrowdMeasureError.MissingPermissions ->
        "Missing permissions: ${permissions.joinToString { it.substringAfterLast('.') }}"
    CrowdMeasureError.UnsupportedAndroidVersion -> "This Android version is not supported"
    CrowdMeasureError.LocationServicesDisabled -> "Location services are off"
    is CrowdMeasureError.CollectionFailed -> "Collection failed: ${cause.message ?: cause.javaClass.simpleName}"
    is CrowdMeasureError.PersistenceFailed -> "Could not save: ${cause.message ?: cause.javaClass.simpleName}"
    is CrowdMeasureError.ExportFailed -> "Export failed: ${cause.message ?: cause.javaClass.simpleName}"
    is CrowdMeasureError.InvalidConfiguration -> message
    is CrowdMeasureError.DefaultDataMnoNotEligible -> "Network not eligible (${eligibility.state})"

    is BackgroundError.InvalidInterval -> "Interval of $intervalMinutes min is not allowed"
    is BackgroundError.SchedulingFailed -> "Scheduling failed: ${cause.message}"

    CallSamplingError.Disabled -> "Call sampling is disabled"
    CallSamplingError.NotInstalled -> "Call sampling is not installed"
    is CallSamplingError.MissingRequirements -> "Call sampling needs more permissions"
    is CallSamplingError.DefaultDataMnoNotEligible -> "Network not eligible (${eligibility.state})"
    is CallSamplingError.InvalidConfiguration -> message
    is CallSamplingError.SerializationFailure -> "Could not encode sessions${cause.suffix()}"
    is CallSamplingError.PersistenceFailure -> "Could not update storage${cause.suffix()}"
    is CallSamplingError.SchedulingFailure -> "Scheduling failed: ${cause.message}"
    is CallSamplingError.ExportFailure -> "Export failed: ${cause.message}"

    else -> toString()
}

private fun Throwable?.suffix(): String {
    val text = this?.message ?: this?.javaClass?.simpleName ?: return ""
    return ": ${text.lineSequence().first().take(120)}"
}

fun formatInterval(minutes: Long): String = when {
    minutes % (24 * 60) == 0L -> "${minutes / (24 * 60)} d"
    minutes % 60 == 0L -> "${minutes / 60} h"
    else -> "$minutes min"
}

fun formatDateTime(utcMs: Long): String =
    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(utcMs))

fun formatRelative(utcMs: Long): String {
    val now = System.currentTimeMillis()
    if (now - utcMs in 0 until DateUtils.MINUTE_IN_MILLIS) return "Just now"
    return DateUtils.getRelativeTimeSpanString(utcMs, now, DateUtils.MINUTE_IN_MILLIS).toString()
}

fun formatDuration(ms: Long): String {
    val totalSeconds = ms / 1000
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return if (minutes > 0) "${minutes}m ${seconds}s" else "${seconds}s"
}

fun Long?.ms(): String = this?.let { "$it ms" } ?: "—"
fun Int?.dbm(): String = this?.let { "$it dBm" } ?: "—"
fun Double?.pct(): String = this?.let { String.format(Locale.US, "%.1f %%", it) } ?: "—"

/** Turns ENUM_NAMES into "Enum names" for status labels. */
fun Enum<*>.label(): String = when (this) {
    TransportType.WIFI -> "Wi-Fi"
    TransportType.CELL -> "Cellular"
    else -> name.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() }
}

// --- Measurement summaries -------------------------------------------------------------------

val Measurement.cell get() = environment.network.cell
val Measurement.wifi get() = environment.network.wifi
val Measurement.transport get() = environment.network.transport

/** The SIM carrying mobile data, or the first one the device reports. */
val Measurement.dataCarrier: CarrierInfo?
    get() = cell?.simCarriers?.let { sims -> sims.firstOrNull { it.isDefaultData == true } ?: sims.firstOrNull() }

/** "Wi-Fi · HomeNet", "LTE · Azercell", "5G NSA · Bakcell". */
fun Measurement.networkTitle(): String {
    val ssid = wifi?.ssid?.removeSurrounding("\"")?.takeIf { it.isNotBlank() && it != "<unknown ssid>" }
    val carrier = dataCarrier?.let { it.carrierName ?: it.simOperatorName }
    return when (transport) {
        TransportType.WIFI -> listOfNotNull("Wi-Fi", ssid).joinToString(" · ")
        TransportType.CELL -> listOfNotNull(radioGeneration(), carrier).joinToString(" · ")
        TransportType.NONE -> "Offline"
        else -> transport.label()
    }
}

fun Measurement.radioGeneration(): String {
    val cell = cell ?: return "Cellular"
    return when (cell.nrState) {
        NrState.SA -> "5G SA"
        NrState.NSA -> "5G NSA"
        NrState.NONE -> when (cell.serving?.radio) {
            is CellRadio.Nr -> "5G"
            is CellRadio.Lte -> "4G LTE"
            is CellRadio.Wcdma -> "3G"
            is CellRadio.Gsm -> "2G"
            null -> cell.rat ?: "Cellular"
        }
    }
}

/** The headline signal number for the active link. */
fun Measurement.signalDbm(): Int? = when (transport) {
    TransportType.WIFI -> wifi?.rssiDbm
    else -> cell?.serving?.primaryDbm()
}

fun CellRadioSnapshot.primaryDbm(): Int? = when (val r = radio) {
    is CellRadio.Lte -> r.rsrpDbm
    is CellRadio.Nr -> r.ss?.rsrpDbm ?: r.csi?.rsrpDbm
    is CellRadio.Gsm -> r.rssiDbm
    is CellRadio.Wcdma -> null
} ?: dbm

fun CellRadio.typeName(): String = when (this) {
    is CellRadio.Gsm -> "GSM"
    is CellRadio.Wcdma -> "WCDMA"
    is CellRadio.Lte -> "LTE"
    is CellRadio.Nr -> "NR"
}

/** Rough signal quality bucket, 0 (none) to 4 (excellent), for colouring. */
fun signalLevel(dbm: Int?, wifi: Boolean): Int = when {
    dbm == null -> 0
    wifi -> when {
        dbm >= -55 -> 4; dbm >= -67 -> 3; dbm >= -75 -> 2; else -> 1
    }
    else -> when {
        dbm >= -85 -> 4; dbm >= -100 -> 3; dbm >= -110 -> 2; else -> 1
    }
}
