package com.crowdmeasure.sdk.internal.measurement.collectors

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import androidx.core.content.getSystemService
import com.crowdmeasure.sdk.LocationTrackingSession
import com.crowdmeasure.sdk.internal.measurement.collectors.LocationCollector.ageMs
import com.crowdmeasure.sdk.internal.measurement.collectors.LocationCollector.isTrustworthy
import com.crowdmeasure.sdk.internal.measurement.collectors.LocationCollector.toCoarse
import com.crowdmeasure.sdk.model.Location as CoarseLocation
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.time.Duration.Companion.milliseconds

/** Keeps the newest fix of a stream; newer means a later fix time, not a later arrival. */
internal class LatestFix<F : Any>(
    private val fixTimeNanos: (F) -> Long,
    private val ageMs: (F) -> Long?,
) {
    private val state = MutableStateFlow<F?>(null)

    fun offer(fix: F) {
        state.update { current ->
            if (current == null || fixTimeNanos(fix) >= fixTimeNanos(current)) fix else current
        }
    }

    /** The newest fix at most [maxAgeMs] old, waiting up to [timeoutMs] for one; null if none. */
    suspend fun current(maxAgeMs: Long, timeoutMs: Long): F? {
        fun fresh(fix: F?): F? = fix?.takeIf { f -> ageMs(f)?.let { it in 0..maxAgeMs } == true }
        fresh(state.value)?.let { return it }
        return withTimeoutOrNull(timeoutMs.coerceAtLeast(0L).milliseconds) {
            state.mapNotNull { fresh(it) }.first()
        }
    }
}

/**
 * Continuous location for a session such as a call: one request for the whole session, so each
 * sample reads the newest fix instead of starting its own lookup. Uses the fused provider, and the
 * platform network (and GPS, with fine permission) providers when Google Play services fails.
 * Only fixes that pass [LocationSelection.isTrustworthy] are kept.
 */
internal class LocationTracker(
    private val context: Context,
    private val intervalMs: Long,
) : LocationTrackingSession {
    private val latest = LatestFix<Location>(
        fixTimeNanos = { it.elapsedRealtimeNanos },
        ageMs = { it.ageMs() },
    )
    private val closed = AtomicBoolean(false)
    private val fused = LocationServices.getFusedLocationProviderClient(context)
    private val lm: LocationManager? = context.getSystemService()

    private val callback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            result.locations.forEach(::offer)
        }
    }

    private val listener = object : LocationListener {
        override fun onLocationChanged(location: Location) = offer(location)

        // On API 29 (our minSdk) every LocationListener method is abstract; without these
        // overrides a provider being disabled crashes with AbstractMethodError.
        override fun onProviderEnabled(provider: String) = Unit

        override fun onProviderDisabled(provider: String) = Unit

        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) = Unit
    }

    @SuppressLint("MissingPermission")
    internal fun start() {
        val hasFine = LocationCollector.hasFineLocation(context)
        if (!hasFine && !LocationCollector.hasCoarseLocation(context)) return
        val manager = lm ?: return
        if (!runCatching { manager.isLocationEnabled }.getOrDefault(false)) return

        // Seed with recent cached fixes so the first sample need not wait for a new one.
        LocationCollector.platformLastKnown(manager).forEach(::offer)
        try {
            fused.lastLocation.addOnSuccessListener(LocationCollector.callbackExecutor) { it?.let(::offer) }
        } catch (_: SecurityException) {
        }

        val request = LocationRequest.Builder(LocationCollector.priorityFor(hasFine), intervalMs)
            .setMinUpdateIntervalMillis(intervalMs / 2)
            .build()
        try {
            fused.requestLocationUpdates(request, LocationCollector.callbackExecutor, callback)
                .addOnFailureListener(LocationCollector.callbackExecutor) { startPlatform(hasFine) }
        } catch (_: SecurityException) {
            // Permission revoked: the session has no fixes.
        }
    }

    @SuppressLint("MissingPermission")
    private fun startPlatform(hasFine: Boolean) {
        val manager = lm ?: return
        if (closed.get()) return
        val providers = buildList {
            add(LocationManager.NETWORK_PROVIDER)
            if (hasFine) add(LocationManager.GPS_PROVIDER)
        }
        providers.forEach { provider ->
            runCatching {
                @Suppress("DEPRECATION")
                manager.requestLocationUpdates(provider, intervalMs, 0f, listener, LocationCollector.callbackLooper)
            }
        }
        // close() may have run while the requests were being made.
        if (closed.get()) runCatching { manager.removeUpdates(listener) }
    }

    private fun offer(location: Location) {
        if (!closed.get() && location.isTrustworthy()) latest.offer(location)
    }

    override suspend fun current(maxAgeMs: Long, timeoutMs: Long): CoarseLocation? =
        latest.current(maxAgeMs, timeoutMs)?.toCoarse()

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        runCatching { fused.removeLocationUpdates(callback) }
        runCatching { lm?.removeUpdates(listener) }
    }
}
