package com.crowdmeasure.sample

import android.app.Application
import com.crowdmeasure.sdk.CrowdMeasureConfig
import com.crowdmeasure.sdk.CrowdMeasureSdk
import com.crowdmeasure.sdk.background.BackgroundCollectionClient
import com.crowdmeasure.sdk.background.BackgroundConfig
import com.crowdmeasure.sdk.background.CrowdMeasureBackground
import com.crowdmeasure.sdk.calls.CallSamplingClient
import com.crowdmeasure.sdk.calls.CallSamplingConfig
import com.crowdmeasure.sdk.calls.CrowdMeasureCalls
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Local-only integration: measurements and call sessions stay on the device. Nothing is uploaded;
 * data leaves the device only when the user exports it.
 */
class SampleApplication : Application() {
    lateinit var sdk: CrowdMeasureSdk
        private set
    lateinit var background: BackgroundCollectionClient
        private set
    lateinit var calls: CallSamplingClient
        private set

    override fun onCreate() {
        super.onCreate()
        sdk = CrowdMeasureSdk.create(
            this,
            CrowdMeasureConfig(defaultEndpointUrl = "https://www.bakcell.com/"),
        )
        background = CrowdMeasureBackground.install(
            this, sdk, config = BackgroundConfig(
                defaultEnabled = false
            )
        )
        calls = CrowdMeasureCalls.install(
            context = this,
            sdk = sdk,
            config = CallSamplingConfig(
                notificationIconResId = R.drawable.crowdmeasure_sample_notification,
            ),
        )
        // Installing schedules nothing. Re-apply the saved settings on every start so the
        // switches in the UI match what is actually scheduled (a no-op for disabled features).
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            background.reschedule()
            calls.activateEnabledFeatures()
        }
    }
}
