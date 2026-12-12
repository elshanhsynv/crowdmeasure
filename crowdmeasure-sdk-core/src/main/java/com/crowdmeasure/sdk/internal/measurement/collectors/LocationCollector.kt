package com.crowdmeasure.sdk.internal.measurement.collectors

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService
import com.crowdmeasure.sdk.model.Location as CoarseLocation
import com.google.android.gms.location.CurrentLocationRequest
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlin.time.Duration.Companion.milliseconds

/** Where a one-shot lookup can get a fix from, in the order [LocationSelection.selectFix] tries them. */
internal class FixSources<F : Any>(
    /** Fused provider's cached fix. */
    val lastFused: suspend () -> F?,
    /** Platform providers' cached fixes. */
    val lastPlatform: () -> List<F>,
    /** Fused "current location" (may itself be a recent cached fix). */
    val currentFused: suspend () -> F?,
    /** One platform NETWORK_PROVIDER update (devices without Google Play services). */
    val networkUpdate: suspend () -> F?,
    /** One fused update (active request). */
    val fusedUpdate: suspend () -> F?,
)

internal object LocationSelection {
    /**
     * A cached fix at most this old is used directly. An older one is never used: the stored
     * location carries no age, so it would be reported as current.
     */
    const val MAX_CACHED_AGE_MS = 2 * 60_000L

    /** Whole lookup, cached step included, so a measurement never waits longer than this. */
    const val TOTAL_TIMEOUT_MS = 12_000L
    const val CACHED_TIMEOUT_MS = 2_000L
    const val CURRENT_LOCATION_TIMEOUT_MS = 5_000L
    const val STRATEGY_TIMEOUT_MS = 4_000L

    fun isFresh(ageMs: Long?): Boolean = ageMs != null && ageMs in 0..MAX_CACHED_AGE_MS

    /** Index of the newest fix by age (unknown age counts as oldest), or null if none. */
    fun newestIndex(agesMs: List<Long?>): Int? =
        agesMs.indices.minByOrNull { agesMs[it]?.takeIf { age -> age >= 0 } ?: Long.MAX_VALUE }

    /**
     * Whether a fix can be stored. A fix without accuracy would be saved as `0 m` (looks perfect),
     * a mock fix is spoofed, and (0, 0) or out-of-range coordinates are provider glitches.
     */
    fun isTrustworthy(
        latitude: Double,
        longitude: Double,
        hasAccuracy: Boolean,
        accuracyMeters: Float,
        isMock: Boolean,
    ): Boolean =
        !isMock &&
            hasAccuracy && accuracyMeters.isFinite() && accuracyMeters > 0f &&
            latitude in -90.0..90.0 && longitude in -180.0..180.0 &&
            !(latitude == 0.0 && longitude == 0.0)

    /** Time a step may take: its own cap, but never past the overall deadline. */
    fun stepTimeoutMs(capMs: Long, remainingMs: Long): Long = minOf(capMs, remainingMs).coerceAtLeast(0L)

    /**
     * Picks a fix:
     *  1. The newest usable cached fix, if at most [MAX_CACHED_AGE_MS] old.
     *  2. Otherwise the first usable result of [FixSources.currentFused], [FixSources.networkUpdate]
     *     and [FixSources.fusedUpdate], each within its own cap and all within [TOTAL_TIMEOUT_MS].
     *  3. Otherwise null.
     */
    suspend fun <F : Any> selectFix(
        sources: FixSources<F>,
        ageMs: (F) -> Long?,
        isUsable: (F) -> Boolean,
        nowMs: () -> Long,
    ): F? {
        val deadline = nowMs() + TOTAL_TIMEOUT_MS
        fun timeout(capMs: Long) = stepTimeoutMs(capMs, deadline - nowMs()).milliseconds

        val cached = (
            listOfNotNull(withTimeoutOrNull(timeout(CACHED_TIMEOUT_MS)) { sources.lastFused() }) +
                sources.lastPlatform()
            ).filter(isUsable)
        val newestCached = newestIndex(cached.map(ageMs))?.let(cached::get)
        if (newestCached != null && isFresh(ageMs(newestCached))) return newestCached

        val steps = listOf(
            CURRENT_LOCATION_TIMEOUT_MS to sources.currentFused,
            STRATEGY_TIMEOUT_MS to sources.networkUpdate,
            STRATEGY_TIMEOUT_MS to sources.fusedUpdate,
        )
        for ((capMs, source) in steps) {
            withTimeoutOrNull(timeout(capMs)) { source() }?.takeIf(isUsable)?.let { return it }
        }
        return null
    }
}

object LocationCollector {
    /** A "current" fused fix may be served from cache; this bounds how old it can be. */
    private const val MAX_CURRENT_FIX_AGE_MS = 30_000L

    /**
     * Location callbacks run here rather than on the main thread, so a busy UI thread cannot delay
     * them past their timeout.
     */
    internal val callbackLooper: Looper by lazy {
        HandlerThread("CrowdMeasureLocation").apply { start() }.looper
    }
    internal val callbackExecutor: Executor by lazy {
        val handler = Handler(callbackLooper)
        Executor { handler.post(it) }
    }

    /**
     * Best-effort location, chosen by [LocationSelection.selectFix]. With fine permission new
     * fixes are requested at high accuracy (GPS); with coarse only, at balanced accuracy.
     *
     * Mock fixes, fixes without accuracy, invalid coordinates and cached fixes older than
     * [LocationSelection.MAX_CACHED_AGE_MS] are never returned. Returns null if permission is
     * missing, location services are off, or no usable fix exists. Never throws (cancellation aside).
     */
    suspend fun tryGetCoarseOneShot(context: Context): CoarseLocation? = try {
        collect(context)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    /**
     * Starts continuous location updates about every [intervalMs]; close the session to stop them.
     * Never throws: without permission or location services the session simply has no fixes.
     */
    internal fun startTracking(context: Context, intervalMs: Long): LocationTracker =
        LocationTracker(context.applicationContext, intervalMs).also { it.start() }

    private suspend fun collect(context: Context): CoarseLocation? {
        val hasFine = hasFineLocation(context)
        if (!hasFine && !hasCoarseLocation(context)) return null
        val lm = context.getSystemService<LocationManager>() ?: return null
        if (!runCatching { lm.isLocationEnabled }.getOrDefault(false)) return null

        val priority = priorityFor(hasFine)
        val fusedClient = LocationServices.getFusedLocationProviderClient(context)
        val sources = FixSources(
            lastFused = { awaitLastLocation(fusedClient) },
            lastPlatform = { platformLastKnown(lm) },
            currentFused = { awaitCurrentLocation(fusedClient, priority) },
            networkUpdate = { awaitPlatformNetworkSingleUpdate(lm) },
            fusedUpdate = { awaitFusedSingleUpdate(fusedClient, priority) },
        )
        return LocationSelection.selectFix(
            sources,
            ageMs = { it.ageMs() },
            isUsable = { it.isTrustworthy() },
            nowMs = SystemClock::elapsedRealtime,
        )?.toCoarse()
    }

    internal fun priorityFor(hasFine: Boolean): Int =
        if (hasFine) Priority.PRIORITY_HIGH_ACCURACY else Priority.PRIORITY_BALANCED_POWER_ACCURACY

    internal fun Location.ageMs(): Long? =
        elapsedRealtimeNanos.takeIf { it > 0 }?.let { nanos ->
            SystemClock.elapsedRealtime() - nanos / 1_000_000L
        }

    private fun Location.isMockFix(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            isMock
        } else {
            @Suppress("DEPRECATION")
            isFromMockProvider
        }

    internal fun Location.isTrustworthy(): Boolean =
        LocationSelection.isTrustworthy(latitude, longitude, hasAccuracy(), accuracy, isMockFix())

    internal fun hasFineLocation(context: Context): Boolean =
        hasPermission(context, Manifest.permission.ACCESS_FINE_LOCATION)

    internal fun hasCoarseLocation(context: Context): Boolean =
        hasPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION)

    private fun hasPermission(context: Context, permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    // -------------------------------------------------------------------------
    // Cached fixes: fused last location and platform last-known per provider
    // -------------------------------------------------------------------------

    @SuppressLint("MissingPermission")
    private suspend fun awaitLastLocation(client: FusedLocationProviderClient): Location? =
        suspendCancellableCoroutine { cont ->
            try {
                client.lastLocation
                    .addOnSuccessListener(callbackExecutor) { if (cont.isActive) cont.resume(it) }
                    .addOnFailureListener(callbackExecutor) { if (cont.isActive) cont.resume(null) }
            } catch (_: SecurityException) {
                if (cont.isActive) cont.resume(null)
            }
        }

    /**
     * Network, GPS and passive last-known fixes. GPS keeps working when network location (Google
     * Location Accuracy) is off; a provider that is missing or not permitted is skipped.
     */
    @SuppressLint("MissingPermission")
    internal fun platformLastKnown(lm: LocationManager): List<Location> =
        listOf(LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER, LocationManager.PASSIVE_PROVIDER)
            .mapNotNull { provider -> runCatching { lm.getLastKnownLocation(provider) }.getOrNull() }

    // -------------------------------------------------------------------------
    // Fresh fixes
    // -------------------------------------------------------------------------

    @SuppressLint("MissingPermission")
    private suspend fun awaitCurrentLocation(client: FusedLocationProviderClient, priority: Int): Location? =
        suspendCancellableCoroutine { cont ->
            val tokenSource = CancellationTokenSource()
            cont.invokeOnCancellation { tokenSource.cancel() }
            val request = CurrentLocationRequest.Builder()
                .setPriority(priority)
                .setMaxUpdateAgeMillis(MAX_CURRENT_FIX_AGE_MS)
                .setDurationMillis(LocationSelection.CURRENT_LOCATION_TIMEOUT_MS)
                .build()
            try {
                client.getCurrentLocation(request, tokenSource.token)
                    .addOnSuccessListener(callbackExecutor) { if (cont.isActive) cont.resume(it) }
                    .addOnFailureListener(callbackExecutor) { if (cont.isActive) cont.resume(null) }
            } catch (_: SecurityException) {
                if (cont.isActive) cont.resume(null)
            }
        }

    /** One active NETWORK_PROVIDER update; covers devices without Google Play services. */
    @SuppressLint("MissingPermission")
    private suspend fun awaitPlatformNetworkSingleUpdate(lm: LocationManager): Location? =
        suspendCancellableCoroutine { cont ->
            val done = AtomicBoolean(false)

            fun finish(loc: Location?) {
                if (done.compareAndSet(false, true)) cont.resume(loc)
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
                    callbackLooper,
                )
            }.onFailure { finish(null) }
        }

    /** One fused update (active request, highest latency/battery). */
    @SuppressLint("MissingPermission")
    private suspend fun awaitFusedSingleUpdate(client: FusedLocationProviderClient, priority: Int): Location? =
        suspendCancellableCoroutine { cont ->
            val done = AtomicBoolean(false)

            fun finish(loc: Location?) {
                if (done.compareAndSet(false, true)) cont.resume(loc)
            }

            val request = LocationRequest.Builder(priority, /* intervalMillis = */ 1_000L)
                .setMaxUpdates(1)
                .setMaxUpdateAgeMillis(MAX_CURRENT_FIX_AGE_MS)
                .build()

            val callback = object : LocationCallback() {
                override fun onLocationResult(result: LocationResult) {
                    client.removeLocationUpdates(this)
                    finish(result.lastLocation)
                }
            }

            cont.invokeOnCancellation { client.removeLocationUpdates(callback) }

            try {
                client.requestLocationUpdates(request, callbackExecutor, callback)
                    .addOnFailureListener(callbackExecutor) {
                        client.removeLocationUpdates(callback)
                        finish(null)
                    }
            } catch (_: SecurityException) {
                // Permission revoked mid-run: no location for this measurement, but keep the rest.
                client.removeLocationUpdates(callback)
                finish(null)
            }
        }

    internal fun Location.toCoarse(): CoarseLocation =
        CoarseLocation(latitude, longitude, accuracy)
}
