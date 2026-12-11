package com.crowdmeasure.sample.ui

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.automirrored.filled.CallMade
import androidx.compose.material.icons.automirrored.filled.CallReceived
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.crowdmeasure.sample.SampleViewModel
import com.crowdmeasure.sample.formatDateTime
import com.crowdmeasure.sample.formatDuration
import com.crowdmeasure.sample.label
import com.crowdmeasure.sdk.calls.CallSamplingRequirements
import com.crowdmeasure.sdk.calls.CallSession
import com.crowdmeasure.sdk.calls.CallSource
import com.crowdmeasure.sdk.calls.CallType

@Composable
fun CallsScreen(vm: SampleViewModel) {
    val status by vm.calls.collectAsStateWithLifecycle()
    val sessions by vm.callSessions.collectAsStateWithLifecycle()
    var confirmDelete by remember { mutableStateOf(false) }

    ScreenColumn {
        item {
            val s = status
            SectionCard(
                "Call sampling",
                subtitle = "Samples the serving cell every few seconds while a call is active.",
            ) {
                if (s?.activeSession != null) {
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                        StatusPill("Recording a call", LocalSignalColors.current.excellent)
                    }
                }
                SwitchRow(
                    "Cellular calls",
                    checked = s?.settings?.cellularEnabled == true,
                    onCheckedChange = vm::setCellularCalls,
                    supporting = "Regular phone calls",
                )
                SwitchRow(
                    "VoIP calls",
                    checked = s?.settings?.voipEnabled == true,
                    onCheckedChange = vm::setVoipCalls,
                    supporting = "WhatsApp and other apps using the call audio mode",
                )
                s?.lastMissedStart?.let {
                    InfoRow("Last missed start", "${it.code.label()} · ${formatDateTime(it.atUtcMs)}")
                }
            }
        }

        status?.requirements?.let { req ->
            if (!req.canStart) item { CallRequirementsCard(req) }
        }

        item {
            Text(
                if (sessions.isEmpty()) "No calls recorded yet" else "Recent calls",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(start = 4.dp, top = 8.dp),
            )
        }
        items(sessions, key = { it.sessionId }) { SessionRow(it) }

        if (sessions.isNotEmpty()) {
            item {
                SectionCard("Data") {
                    ActionRow("Export sessions", Icons.Filled.IosShare, vm::exportCalls, supporting = "Share as JSON")
                    ActionRow("Delete all sessions", Icons.Filled.DeleteOutline, { confirmDelete = true }, destructive = true)
                }
            }
        }
    }

    if (confirmDelete) {
        ConfirmDialog(
            title = "Delete call sessions?",
            text = "All recorded call sessions and their samples will be removed from this device.",
            confirmLabel = "Delete",
            onConfirm = vm::deleteCalls,
            onDismiss = { confirmDelete = false },
        )
    }
}

@Composable
private fun CallRequirementsCard(req: CallSamplingRequirements) {
    val context = LocalContext.current
    // Requirements are polled by the SDK every couple of seconds, so no refresh is needed here.
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {}

    SectionCard("Needed for call sampling") {
        if (!req.supportedAndroidVersion) RequirementRow("Supported Android version", met = false)
        RequirementRow("Phone state", req.phoneStateGranted, "Grant") {
            launcher.launch(arrayOf(Manifest.permission.READ_PHONE_STATE))
        }
        RequirementRow("Precise location", req.fineLocationGranted, "Grant") {
            launcher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
        }
        // Android only offers "Allow all the time" after foreground location is granted.
        if (req.fineLocationGranted) {
            RequirementRow("Location all the time", req.backgroundLocationGranted, "Grant") {
                launcher.launch(arrayOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION))
            }
        } else {
            RequirementRow("Location all the time", req.backgroundLocationGranted)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            RequirementRow("Notifications", req.notificationGranted, "Grant") {
                launcher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
            }
        }
        RequirementRow("Location services", req.locationServicesEnabled, "Turn on") {
            context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
        }
        if (!req.defaultDataMnoEligibility.allowsCollection) {
            RequirementRow("Eligible network (${req.defaultDataMnoEligibility.state.label()})", met = false)
        }
    }
}

@Composable
private fun SessionRow(session: CallSession) {
    val icon = when {
        session.callSource == CallSource.WHATSAPP_VIDEO -> Icons.Filled.Videocam
        session.callType == CallType.INCOMING -> Icons.AutoMirrored.Filled.CallReceived
        session.callType == CallType.OUTGOING -> Icons.AutoMirrored.Filled.CallMade
        else -> Icons.Filled.Call
    }
    val duration = session.endedAtUtcMs?.let { formatDuration(it - session.startedAtUtcMs) } ?: "In progress"
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        ListItem(
            leadingContent = { Icon(icon, contentDescription = session.callType.label()) },
            headlineContent = { Text(session.callSource.label()) },
            supportingContent = {
                Column {
                    Text(formatDateTime(session.startedAtUtcMs))
                    Text("$duration · ${session.sampleCount} samples")
                }
            },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            modifier = Modifier.padding(vertical = 2.dp),
        )
    }
}
