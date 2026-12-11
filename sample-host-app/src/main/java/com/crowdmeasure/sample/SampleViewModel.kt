package com.crowdmeasure.sample

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.crowdmeasure.sdk.CrowdMeasureResult
import com.crowdmeasure.sdk.CrowdMeasureSettings
import com.crowdmeasure.sdk.MeasurementRequirements
import com.crowdmeasure.sdk.background.BackgroundCollectionStatus
import com.crowdmeasure.sdk.background.BackgroundResult
import com.crowdmeasure.sdk.calls.CallSamplingResult
import com.crowdmeasure.sdk.calls.CallSamplingStatus
import com.crowdmeasure.sdk.calls.CallSession
import com.crowdmeasure.sdk.model.Measurement
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface UiEvent {
    data class Message(val text: String) : UiEvent
    data class Share(val uri: Uri, val title: String) : UiEvent
}

/** Uniform view of the SDK result types, so actions can be reported the same way. */
private sealed interface Outcome<out T> {
    data class Ok<T>(val value: T) : Outcome<T>
    data class Failed(val error: Any) : Outcome<Nothing>
}

private fun <T> CrowdMeasureResult<T>.outcome(): Outcome<T> = when (this) {
    is CrowdMeasureResult.Success -> Outcome.Ok(value)
    is CrowdMeasureResult.Failure -> Outcome.Failed(error)
}

private fun <T> BackgroundResult<T>.outcome(): Outcome<T> = when (this) {
    is BackgroundResult.Success -> Outcome.Ok(value)
    is BackgroundResult.Failure -> Outcome.Failed(error)
}

private fun <T> CallSamplingResult<T>.outcome(): Outcome<T> = when (this) {
    is CallSamplingResult.Success -> Outcome.Ok(value)
    is CallSamplingResult.Failure -> Outcome.Failed(error)
}

class SampleViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as SampleApplication
    private val sdk = app.sdk

    private val _requirements = MutableStateFlow(sdk.requirements.evaluateManualMeasurement())
    val requirements: StateFlow<MeasurementRequirements> = _requirements.asStateFlow()

    private val _measuring = MutableStateFlow(false)
    val measuring: StateFlow<Boolean> = _measuring.asStateFlow()

    val latest: StateFlow<Measurement?> = sdk.measurements.observeLatest().state(null)
    val history: StateFlow<List<Measurement>> =
        sdk.measurements.observeHistory(limit = HISTORY_LIMIT).state(emptyList())
    val settings: StateFlow<CrowdMeasureSettings?> = sdk.settings.observeSettings().state(null)

    val background: StateFlow<BackgroundCollectionStatus?> = app.background.observeStatus().state(null)

    val calls: StateFlow<CallSamplingStatus?> = app.calls.observeStatus().state(null)
    val callSessions: StateFlow<List<CallSession>> = app.calls.observeSessions(limit = 50).state(emptyList())

    private val _events = Channel<UiEvent>(Channel.BUFFERED)
    val events: Flow<UiEvent> = _events.receiveAsFlow()

    /** Requirements are a one-shot check; re-run after permission dialogs and on resume. */
    fun refreshRequirements() {
        _requirements.value = sdk.requirements.evaluateManualMeasurement()
    }

    // --- Measurements -------------------------------------------------------------------------

    fun runMeasurement() {
        if (_measuring.value) return
        _measuring.value = true
        viewModelScope.launch {
            try {
                report(sdk.measurements.runAndSave().outcome()) { "Measurement saved" }
            } finally {
                _measuring.value = false
            }
        }
    }

    fun exportMeasurements() = launch {
        when (val result = sdk.data.exportMeasurements(lastN = HISTORY_LIMIT).outcome()) {
            is Outcome.Ok -> _events.send(UiEvent.Share(result.value, "Share measurements"))
            is Outcome.Failed -> message("Export failed: ${result.error.describe()}")
        }
    }

    fun deleteMeasurements() = launch {
        report(sdk.data.deleteAllMeasurements().outcome()) { "All measurements deleted" }
    }

    fun setEndpoint(url: String) = launch {
        report(sdk.settings.setEndpointUrl(url.trim()).outcome()) { "Endpoint updated" }
    }

    fun setRetentionDays(days: Int) = launch {
        report(sdk.settings.setRetentionDays(days).outcome()) { "Keeping data for $days days" }
    }

    // --- Background collection ----------------------------------------------------------------

    fun setBackgroundEnabled(enabled: Boolean) = launch {
        val current = background.value?.settings
        val result = if (enabled) {
            app.background.enable(current?.intervalMinutes ?: DEFAULT_INTERVAL, current?.wifiOnly ?: false)
        } else {
            app.background.disable()
        }
        report(result.outcome()) { if (enabled) "Background collection on" else "Background collection off" }
    }

    fun setBackgroundInterval(minutes: Long) = launch {
        val wifiOnly = background.value?.settings?.wifiOnly ?: false
        report(app.background.enable(minutes, wifiOnly).outcome()) { "Collecting every ${formatInterval(minutes)}" }
    }

    fun runBackgroundNow() = launch {
        report(app.background.enqueueRunNow().outcome()) { "Background run queued" }
    }

    // --- Calls --------------------------------------------------------------------------------

    fun setCellularCalls(enabled: Boolean) = launch {
        report(app.calls.setCellularSamplingEnabled(enabled).outcome()) {
            if (enabled) "Cellular call sampling on" else "Cellular call sampling off"
        }
        app.calls.activateEnabledFeatures()
    }

    fun setVoipCalls(enabled: Boolean) = launch {
        report(app.calls.setVoipSamplingEnabled(enabled).outcome()) {
            if (enabled) "VoIP call sampling on" else "VoIP call sampling off"
        }
        app.calls.activateEnabledFeatures()
    }

    fun exportCalls() = launch {
        when (val result = app.calls.exportSessions().outcome()) {
            is Outcome.Ok -> _events.send(UiEvent.Share(result.value, "Share call sessions"))
            is Outcome.Failed -> message("Export failed: ${result.error.describe()}")
        }
    }

    fun deleteCalls() = launch {
        report(app.calls.deleteAll().outcome()) { "All call sessions deleted" }
    }

    // --- Helpers ------------------------------------------------------------------------------

    private fun <T> Flow<T>.state(initial: T): StateFlow<T> =
        stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)

    private fun launch(block: suspend () -> Unit) {
        viewModelScope.launch { block() }
    }

    private suspend fun message(text: String) = _events.send(UiEvent.Message(text))

    private suspend fun <T> report(outcome: Outcome<T>, success: (T) -> String) {
        message(
            when (outcome) {
                is Outcome.Ok -> success(outcome.value)
                is Outcome.Failed -> outcome.error.describe()
            }
        )
    }

    companion object {
        const val HISTORY_LIMIT = 200
        const val DEFAULT_INTERVAL = 60L
    }
}
