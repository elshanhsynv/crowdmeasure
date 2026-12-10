package com.crowdmeasure.sdk.internal.measurement.collectors

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import androidx.annotation.RequiresPermission
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService
import com.crowdmeasure.sdk.model.Location as CoarseLocation
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlin.time.Duration.Companion.milliseconds

internal object LocationSelection {
    /** A cached fix younger than this is used directly, without asking for a new one. */
    const val MAX_CACHED_AGE_MS = 2 * 60_000L

    fun isFresh(ageMs: Long?): Boolean = ageMs != null && ageMs in 0..MAX_CACHED_AGE_MS

    /** Index of the newest fix by age (unknown age counts as oldest), or null if none. */
    fun newestIndex(agesMs: List<Long?>): Int? =
        agesMs.indices.minByOrNull { agesMs[it]?.takeIf { age -> age >= 0 } ?: Long.MAX_VALUE }
}

object LocationCollector {
    private const val CACHED_TIMEOUT_MS = 3_000L
    private const val OVERALL_TIMEOUT_MS = 10_000L
    private const val STRATEGY_TIMEOUT_MS = 6_000L
    private const val CURRENT_LOCATION_TIMEOUT_MS = 5_000L

    /**
     * Best-effort coarse location, preferring a fresh fix:
     *  1. A cached fix (fused or platform network last-known) younger than
     *     [LocationSelection.MAX_CACHED_AGE_MS] is used as is.
     *  2. Otherwise a new fix is requested (fused current, platform network single update, fused
     *     single update) within [OVERALL_TIMEOUT_MS].
     *  3. If none arrives, the newest cached fix is used, however old, rather than none.
     *
     * Returns null if permission is missing, location services are off, or no fix exists at all.
     * Permission must be checked by the caller; this re-checks defensively and never throws.
     */
    @SuppressLint("MissingPermission")
    suspend fun tryGetCoarseOneShot(context: Context): CoarseLocation? {
        if (!hasCoarsePermission(context)) return null
        if (!isLocationServicesEnabled(context)) return null

        val fusedClient = LocationServices.getFusedLocationProviderClient(context)
        val cached = listOfNotNull(
            withTimeoutOrNull(CACHED_TIMEOUT_MS.milliseconds) { awaitLastLocation(context, fusedClient) },
            platformLastKnown(context),
        )
        val newestCached = LocationSelection.newestIndex(cached.map { it.ageMs() })?.let(cached::get)
        if (newestCached != null && LocationSelection.isFresh(newestCached.ageMs())) {
            return newestCached.toCoarse()
        }

        val fresh = withTimeoutOrNull(OVERALL_TIMEOUT_MS.milliseconds) {
            awaitCurrentLocation(context, fusedClient)?.toCoarse()
                ?: tryPlatformNetworkSingleUpdate(context)
                ?: tryFusedSingleUpdate(context)
        }
        return fresh ?: newestCached?.toCoarse()
    }

    private fun Location.ageMs(): Long? =
        elapsedRealtimeNanos.takeIf { it > 0 }?.let { nanos ->
            android.os.SystemClock.elapsedRealtime() - nanos / 1_000_000L
        }

    private fun hasCoarsePermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED

    private fun isLocationServicesEnabled(context: Context): Boolean =
        context.getSystemService<LocationManager>()
            ?.runCatching { isLocationEnabled }
            ?.getOrDefault(false)
            ?: false

    // -------------------------------------------------------------------------
    // Fused Provider: last-known (cached) and current (fresh)
    // -------------------------------------------------------------------------

    private suspend fun awaitLastLocation(
        context: Context,
        client: FusedLocationProviderClient,
    ): Location? = suspendCancellableCoroutine { cont ->

        val hasPermission =
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED ||
                    ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.ACCESS_COARSE_LOCATION
                    ) == PackageManager.PERMISSION_GRANTED

        if (!hasPermission) {
            cont.resume(null)
            return@suspendCancellableCoroutine
        }

        try {
            client.lastLocation
                .addOnSuccessListener { location ->
                    if (cont.isActive) cont.resume(location)
                }
                .addOnFailureListener {
                    if (cont.isActive) cont.resume(null)
                }
        } catch (e: SecurityException) {
            if (cont.isActive) cont.resume(null)
        }
    }

    private suspend fun awaitCurrentLocation(
        context: Context,
        client: FusedLocationProviderClient,
    ): Location? = withTimeoutOrNull(CURRENT_LOCATION_TIMEOUT_MS.milliseconds) {

        val hasPermission =
            ContextCompat.checkSelfPermission(
                context, Manifest.permission.ACCESS_COARSE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED ||
                    ContextCompat.checkSelfPermission(
                        context, Manifest.permission.ACCESS_FINE_LOCATION
                    ) == PackageManager.PERMISSION_GRANTED

        if (!hasPermission) return@withTimeoutOrNull null

        suspendCancellableCoroutine { cont ->
            val tokenSource = CancellationTokenSource()

            cont.invokeOnCancellation {
                tokenSource.cancel()
            }

            try {
                client.getCurrentLocation(
                    Priority.PRIORITY_BALANCED_POWER_ACCURACY,
                    tokenSource.token
                )
                    .addOnSuccessListener { location ->
                        if (cont.isActive) cont.resume(location)
                    }
                    .addOnFailureListener {
                        if (cont.isActive) cont.resume(null)
                    }

            } catch (e: SecurityException) {
                if (cont.isActive) cont.resume(null)
            }
        }
    }
    // -------------------------------------------------------------------------
    // Strategy 2: Platform LocationManager / NETWORK_PROVIDER
    // -------------------------------------------------------------------------

    @SuppressLint("MissingPermission")
    private fun platformLastKnown(context: Context): Location? =
        runCatching {
            context.getSystemService<LocationManager>()
                ?.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
        }.getOrNull()

    /** One active NETWORK_PROVIDER update with a timeout. */
    @RequiresPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
    private suspend fun tryPlatformNetworkSingleUpdate(context: Context): CoarseLocation? {
        val lm = context.getSystemService<LocationManager>() ?: return null
        return withTimeoutOrNull(STRATEGY_TIMEOUT_MS.milliseconds) {
            suspendCancellableCoroutine { cont ->
                val done = AtomicBoolean(false)

                fun finish(loc: Location?) {
                    if (done.compareAndSet(false, true)) {
                        cont.resume(loc?.toCoarse())
                    }
                }

                val listener = object : LocationListener {
                    override fun onLocationChanged(location: Location) {
                        runCatching { lm.removeUpdates(this) }
                        finish(location)
                    }

                    // On API 29 (our minSdk) every LocationListener method is abstract; the
                    // provider callbacks only became default methods in API 30. Without these
                    // overrides the system's immediate onProviderDisabled call (provider off,
                    // e.g. Google Location Accuracy disabled) crashes with AbstractMethodError.
                    override fun onProviderEnabled(provider: String) = Unit

                    override fun onProviderDisabled(provider: String) {
                        // No network fix is coming: move straight on to the next strategy.
                        // finish() is idempotent, so a later timeout/cancel is harmless.
                        runCatching { lm.removeUpdates(this) }
                        finish(null)
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onStatusChanged(
                        provider: String?,
                        status: Int,
                        extras: android.os.Bundle?,
                    ) = Unit
                }

                cont.invokeOnCancellation { runCatching { lm.removeUpdates(listener) } }

                runCatching {
                    @Suppress("DEPRECATION")
                    lm.requestLocationUpdates(
                        LocationManager.NETWORK_PROVIDER,
                        /* minTimeMs = */ 0L,
                        /* minDistanceM = */ 0f,
                        listener,
                        Looper.getMainLooper(),
                    )
                }.onFailure { finish(null) }
            }
        }
    }

    // -------------------------------------------------------------------------
    // Strategy 3: Fused single-update (active scan — highest latency/battery)
    // -------------------------------------------------------------------------

    @RequiresPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
    private suspend fun tryFusedSingleUpdate(context: Context): CoarseLocation? {
        val client = LocationServices.getFusedLocationProviderClient(context)

        return withTimeoutOrNull(STRATEGY_TIMEOUT_MS.milliseconds) {
            suspendCancellableCoroutine { cont ->
                val done = AtomicBoolean(false)

                fun finish(loc: Location?) {
                    if (done.compareAndSet(false, true)) {
                        cont.resume(loc?.toCoarse())
                    }
                }

                val request = LocationRequest.Builder(
                    Priority.PRIORITY_BALANCED_POWER_ACCURACY,
                    /* intervalMillis = */ 2_000L,
                ).setMaxUpdates(1).build()

                val callback = object : com.google.android.gms.location.LocationCallback() {
                    override fun onLocationResult(
                        result: com.google.android.gms.location.LocationResult,
                    ) {
                        client.removeLocationUpdates(this)
                        finish(result.lastLocation)
                    }
                }

                cont.invokeOnCancellation { client.removeLocationUpdates(callback) }

                try {
                    client.requestLocationUpdates(request, callback, Looper.getMainLooper())
                        .addOnFailureListener {
                            client.removeLocationUpdates(callback)
                            finish(null)
                        }
                } catch (_: SecurityException) {
                    // Permission revoked mid-run: no location for this measurement, but keep the rest.
                    client.removeLocationUpdates(callback)
                    finish(null)
                }
            }
        }
    }

    private fun Location.toCoarse(): CoarseLocation =
        CoarseLocation(latitude, longitude, accuracy)
}