package com.crowdmeasure.sample.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.SignalCellularAlt
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.crowdmeasure.sample.SampleViewModel
import com.crowdmeasure.sample.formatDateTime
import com.crowdmeasure.sample.ms
import com.crowdmeasure.sample.networkTitle
import com.crowdmeasure.sample.signalDbm
import com.crowdmeasure.sample.signalLevel
import com.crowdmeasure.sample.transport
import com.crowdmeasure.sdk.model.Measurement
import com.crowdmeasure.sdk.model.TransportType

@Composable
fun HistoryScreen(vm: SampleViewModel, onOpenMeasurement: (Measurement) -> Unit) {
    val history by vm.history.collectAsStateWithLifecycle()

    ScreenColumn {
        if (history.isEmpty()) {
            item {
                EmptyState(
                    Icons.Filled.History,
                    "Nothing here yet",
                    "Measurements you run, and those collected in the background, show up here.",
                )
            }
        } else {
            item {
                Text(
                    "${history.size} measurements, newest first",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
            items(history, key = { it.meta.measurementId }) { m ->
                HistoryRow(m, onClick = { onOpenMeasurement(m) })
            }
        }
    }
}

@Composable
private fun HistoryRow(m: Measurement, onClick: () -> Unit) {
    val wifi = m.transport == TransportType.WIFI
    val dbm = m.signalDbm()
    val color = LocalSignalColors.current.forLevel(signalLevel(dbm, wifi))
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                when (m.transport) {
                    TransportType.WIFI -> Icons.Filled.Wifi
                    TransportType.NONE -> Icons.Filled.WifiOff
                    else -> Icons.Filled.SignalCellularAlt
                },
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(28.dp),
            )
            Column(
                Modifier
                    .weight(1f)
                    .padding(horizontal = 16.dp)
            ) {
                Text(m.networkTitle(), style = MaterialTheme.typography.titleSmall)
                Text(
                    formatDateTime(m.meta.timestampUtcMs),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    dbm?.let { "$it dBm" } ?: "—",
                    style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                    color = color,
                )
                Text(
                    m.performance.pingAvgMs.ms(),
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
