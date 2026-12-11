package com.crowdmeasure.sample.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.crowdmeasure.sample.SampleViewModel
import com.crowdmeasure.sample.formatRelative
import com.crowdmeasure.sample.label
import com.crowdmeasure.sample.ms
import com.crowdmeasure.sample.networkTitle
import com.crowdmeasure.sample.pct
import com.crowdmeasure.sample.signalDbm
import com.crowdmeasure.sample.signalLevel
import com.crowdmeasure.sdk.MeasurementRequirements
import com.crowdmeasure.sdk.model.Measurement
import com.crowdmeasure.sdk.model.TransportType

@Composable
fun MeasureScreen(vm: SampleViewModel, onOpenMeasurement: (Measurement) -> Unit, onOpenHistory: () -> Unit) {
    val requirements by vm.requirements.collectAsStateWithLifecycle()
    val measuring by vm.measuring.collectAsStateWithLifecycle()
    val latest by vm.latest.collectAsStateWithLifecycle()
    val history by vm.history.collectAsStateWithLifecycle()
    val background by vm.background.collectAsStateWithLifecycle()

    ScreenColumn {
        item { RunCard(measuring = measuring, canRun = requirements.canRun, onRun = vm::runMeasurement) }

        if (!requirements.isComplete()) {
            item { SetupCard(requirements, onChanged = vm::refreshRequirements) }
        }

        item {
            val current = latest
            if (current == null) {
                SectionCard("Latest result") {
                    EmptyState(
                        Icons.Filled.NetworkCheck,
                        "No measurements yet",
                        "Run one above to see signal, latency and network details.",
                    )
                }
            } else {
                LatestCard(current, onClick = { onOpenMeasurement(current) })
            }
        }

        item {
            SectionCard("Activity") {
                InfoRow("Stored measurements", history.size.toString())
                InfoRow(
                    "Background collection",
                    background?.let { if (it.settings.enabled) it.workState.label() else "Off" },
                )
                background?.lastRun?.let { InfoRow("Last background run", formatRelative(it.completedAtUtcMs)) }
                if (history.isNotEmpty()) {
                    TextButton(onClick = onOpenHistory, modifier = Modifier.padding(horizontal = 8.dp)) {
                        Text("View history")
                        Spacer(Modifier.width(4.dp))
                        Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

private fun MeasurementRequirements.isComplete() =
    supportedAndroidVersion && locationServicesEnabled && missingPermissions.isEmpty()

@Composable
private fun RunCard(measuring: Boolean, canRun: Boolean, onRun: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Measure your network", style = MaterialTheme.typography.titleLarge)
            Text(
                if (measuring) "Collecting radio info and probing the endpoint. This takes a few seconds."
                else "Captures cell and Wi-Fi details, then runs a short latency probe.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Button(
                onClick = onRun,
                enabled = canRun && !measuring,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
            ) {
                if (measuring) {
                    CircularProgressIndicator(
                        Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Spacer(Modifier.width(12.dp))
                    Text("Measuring…")
                } else {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Run measurement")
                }
            }
            if (!canRun) {
                Text(
                    "Grant the permissions below to start measuring.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        }
    }
}

@Composable
private fun SetupCard(requirements: MeasurementRequirements, onChanged: () -> Unit) {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        onChanged()
    }
    val missing = requirements.missingPermissions
    SectionCard("Setup", subtitle = "The SDK reports what it needs; the app asks for it.") {
        if (!requirements.supportedAndroidVersion) {
            RequirementRow("Supported Android version", met = false)
        }
        RequirementRow(
            "Location permission",
            met = missing.none { it.contains("LOCATION") },
            fixLabel = "Grant",
            onFix = {
                launcher.launch(
                    arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
                )
            },
        )
        RequirementRow(
            "Phone state permission",
            met = Manifest.permission.READ_PHONE_STATE !in missing,
            fixLabel = "Grant",
            onFix = { launcher.launch(arrayOf(Manifest.permission.READ_PHONE_STATE)) },
        )
        RequirementRow(
            "Location services",
            met = requirements.locationServicesEnabled,
            fixLabel = "Turn on",
            onFix = { context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) },
        )
        TextButton(
            onClick = {
                context.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                )
            },
            modifier = Modifier.padding(horizontal = 8.dp),
        ) { Text("Open app settings") }
    }
}

@Composable
private fun LatestCard(m: Measurement, onClick: () -> Unit) {
    val signalColors = LocalSignalColors.current
    val dbm = m.signalDbm()
    val color = signalColors.forLevel(signalLevel(dbm, m.environment.network.transport == TransportType.WIFI))
    val perf = m.performance
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Latest result", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(m.networkTitle(), style = MaterialTheme.typography.titleLarge)
                    Text(
                        formatRelative(m.meta.timestampUtcMs),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        dbm?.toString() ?: "—",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = color,
                    )
                    Text("dBm", style = MaterialTheme.typography.labelSmall, color = color)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricTile("Ping", perf.pingAvgMs.ms(), Modifier.weight(1f))
                MetricTile("Latency", perf.httpLatencyAvgMs.ms(), Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricTile("Jitter", perf.jitterMs.ms(), Modifier.weight(1f))
                MetricTile("Loss", perf.pingPacketLossPct.pct(), Modifier.weight(1f))
            }
        }
    }
}

@Composable
fun MetricTile(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = MaterialTheme.shapes.medium,
        modifier = modifier,
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleMedium)
        }
    }
}
