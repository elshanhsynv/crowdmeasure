package com.crowdmeasure.sample.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.crowdmeasure.sample.SampleViewModel
import com.crowdmeasure.sample.formatInterval
import com.crowdmeasure.sample.formatRelative
import com.crowdmeasure.sample.label

private val IntervalChoices = listOf(30L, 60L, 180L, 360L, 720L)
private val RetentionChoices = listOf(1, 7, 14, 30, 90)

@Composable
fun SettingsScreen(vm: SampleViewModel) {
    val background by vm.background.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    var confirmDelete by remember { mutableStateOf(false) }

    ScreenColumn {
        item {
            val bg = background
            SectionCard("Background collection", subtitle = "Runs a measurement periodically with WorkManager.") {
                SwitchRow(
                    "Collect in background",
                    checked = bg?.settings?.enabled == true,
                    onCheckedChange = vm::setBackgroundEnabled,
                    enabled = bg != null,
                )
                if (bg?.settings?.enabled == true) {
                    ChoiceChips(
                        label = "Every",
                        choices = IntervalChoices,
                        selected = bg.settings.intervalMinutes,
                        text = ::formatInterval,
                        onSelect = vm::setBackgroundInterval,
                    )
                    InfoRow("Worker", bg.workState.label())
                    bg.lastRun?.let {
                        InfoRow("Last run", "${it.code.label()} · ${formatRelative(it.completedAtUtcMs)}")
                    }
                    ActionRow("Run now", Icons.Filled.PlayArrow, vm::runBackgroundNow)
                }
            }
        }

        settings?.let { s ->
            item {
                SectionCard("Measurement") {
                    EndpointField(current = s.endpointUrl, onSave = vm::setEndpoint)
                    ChoiceChips(
                        label = "Keep data for",
                        choices = RetentionChoices,
                        selected = s.retentionDays,
                        text = { "$it d" },
                        onSelect = vm::setRetentionDays,
                    )
                }
            }
        }

        item {
            SectionCard("Data") {
                Notice("Everything stays on this device. Export to share it with another app.")
                ActionRow("Export measurements", Icons.Filled.IosShare, vm::exportMeasurements, supporting = "Share the latest ${SampleViewModel.HISTORY_LIMIT} as JSON")
                ActionRow(
                    "Delete all measurements",
                    Icons.Filled.DeleteOutline,
                    { confirmDelete = true },
                    destructive = true,
                )
            }
        }
    }

    if (confirmDelete) {
        ConfirmDialog(
            title = "Delete all measurements?",
            text = "Every saved measurement will be removed from this device. This cannot be undone.",
            confirmLabel = "Delete",
            onConfirm = vm::deleteMeasurements,
            onDismiss = { confirmDelete = false },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> ChoiceChips(label: String, choices: List<T>, selected: T, text: (T) -> String, onSelect: (T) -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val options = if (selected in choices) choices else (choices + selected)
            options.forEach { choice ->
                FilterChip(
                    selected = choice == selected,
                    onClick = { if (choice != selected) onSelect(choice) },
                    label = { Text(text(choice)) },
                )
            }
        }
    }
}

@Composable
private fun EndpointField(current: String, onSave: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf(current) }
    LaunchedEffect(current) { text = current }
    val focus = LocalFocusManager.current
    val dirty = text.trim() != current
    val save = { onSave(text); focus.clearFocus() }

    OutlinedTextField(
        value = text,
        onValueChange = { text = it },
        label = { Text("Probe endpoint (HTTPS)") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { if (dirty) save() }),
        trailingIcon = if (dirty) {
            { TextButton(onClick = save) { Text("Save") } }
        } else null,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

@Composable
private fun Notice(text: String) {
    Row(
        Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(
            Icons.Outlined.Info,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.tertiary,
            modifier = Modifier.padding(end = 12.dp, top = 2.dp),
        )
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
