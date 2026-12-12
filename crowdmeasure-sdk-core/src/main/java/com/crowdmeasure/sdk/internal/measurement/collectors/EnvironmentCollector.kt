package com.crowdmeasure.sdk.internal.measurement.collectors

import android.content.Context
import android.net.Network
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.annotation.WorkerThread
import com.crowdmeasure.sdk.model.EnvironmentInfo
import com.crowdmeasure.sdk.CrowdMeasureConfig
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import okhttp3.OkHttpClient

object EnvironmentCollector {

    @RequiresApi(Build.VERSION_CODES.Q)
    @WorkerThread
    suspend fun collect(
        context: Context,
        okHttp: OkHttpClient,
        config: CrowdMeasureConfig,
        allowNetworkRequests: Boolean = true,
        measurementStartElapsedRealtimeMs: Long? = null,
        network: Network? = null,
    ): EnvironmentInfo = coroutineScope {
        // Location can take several seconds; run it alongside the network collectors so the fix
        // and the cell reading describe the same moment instead of being up to ~12 s apart.
        val location = async {
            if (config.collectors.locationEnabled && PlatformChecks.hasCoarseLocation(context)) {
                LocationCollector.tryGetCoarseOneShot(context)
            } else null
        }

        val networkCollector = NetworkCollector.collect(
            context,
            okHttp,
            config,
            allowNetworkRequests,
            measurementStartElapsedRealtimeMs,
            network,
        )
        val diagnosticsCollector = DiagnosticsCollector.collect(context)

        EnvironmentInfo(
            location = location.await(),
            network = networkCollector,
            device = diagnosticsCollector,
        )
    }

}
