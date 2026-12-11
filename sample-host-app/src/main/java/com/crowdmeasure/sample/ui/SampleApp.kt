package com.crowdmeasure.sample.ui

import android.content.ClipData
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DataObject
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.unit.dp
import com.crowdmeasure.sample.formatDateTime
import kotlinx.coroutines.launch
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.crowdmeasure.sample.SampleViewModel
import com.crowdmeasure.sample.UiEvent

private enum class Tab(val title: String, val icon: ImageVector) {
    Measure("Measure", Icons.Filled.NetworkCheck), History(
        "History", Icons.Filled.History
    ),
    Calls("Calls", Icons.Filled.Call), Settings("Settings", Icons.Filled.Settings),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SampleApp(vm: SampleViewModel) {
    var tab by rememberSaveable { mutableStateOf(Tab.Measure) }
    var openId by rememberSaveable { mutableStateOf<String?>(null) }
    var showJson by rememberSaveable { mutableStateOf(false) }
    val history by vm.history.collectAsStateWithLifecycle()
    val latest by vm.latest.collectAsStateWithLifecycle()
    val opened = openId?.let { id ->
        history.firstOrNull { it.meta.measurementId == id }
            ?: latest?.takeIf { it.meta.measurementId == id }
    }

    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()

    // Permissions and location services change outside the app.
    LifecycleResumeEffect(Unit) {
        vm.refreshRequirements()
        onPauseOrDispose { }
    }

    LaunchedEffect(Unit) {
        vm.events.collect { event ->
            when (event) {
                is UiEvent.Message -> snackbar.showSnackbar(event.text)
                is UiEvent.Share -> {
                    val send = Intent(Intent.ACTION_SEND).setType("application/json")
                        .putExtra(Intent.EXTRA_STREAM, event.uri)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    context.startActivity(Intent.createChooser(send, event.title))
                }
            }
        }
    }

    val json = remember(opened) { opened?.toPrettyJson() }
    val closeDetail = { if (showJson) showJson = false else openId = null }

    BackHandler(enabled = opened != null, onBack = closeDetail)
    BackHandler(enabled = opened == null && tab != Tab.Measure) { tab = Tab.Measure }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    if (opened != null) {
                        Column {
                            Text(if (showJson) "Raw JSON" else "Measurement")
                            Text(
                                formatDateTime(opened.meta.timestampUtcMs),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    } else {
                        Text(if (tab == Tab.Measure) "CrowdMeasure" else tab.title)
                    }
                },
                navigationIcon = {
                    if (opened != null) {
                        IconButton(onClick = closeDetail) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    }
                },
                actions = {
                    if (opened != null && json != null) {
                        if (showJson) {
                            IconButton(onClick = {
                                scope.launch {
                                    clipboard.setClipEntry(
                                        ClipEntry(
                                            ClipData.newPlainText(
                                                "measurement", json
                                            )
                                        )
                                    )
                                    snackbar.showSnackbar("JSON copied")
                                }
                            }) { Icon(Icons.Filled.ContentCopy, contentDescription = "Copy JSON") }
                            IconButton(onClick = {
                                val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                                    .putExtra(Intent.EXTRA_TEXT, json)
                                context.startActivity(
                                    Intent.createChooser(
                                        send, "Share measurement"
                                    )
                                )
                            }) { Icon(Icons.Filled.Share, contentDescription = "Share JSON") }
                        } else {
                            FilledTonalButton(
                                onClick = { showJson = true },
                                contentPadding = PaddingValues(horizontal = 14.dp),
                                modifier = Modifier.padding(end = 8.dp),
                            ) {
                                Icon(
                                    Icons.Filled.DataObject,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("JSON")
                            }
                        }
                    }
                },
            )
        },
        bottomBar = {
            if (opened == null) {
                NavigationBar {
                    Tab.entries.forEach { t ->
                        NavigationBarItem(
                            selected = t == tab,
                            onClick = { tab = t },
                            icon = { Icon(t.icon, contentDescription = null) },
                            label = { Text(t.title) },
                        )
                    }
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        androidx.compose.foundation.layout.Box(Modifier.padding(padding)) {
            if (opened != null && showJson && json != null) {
                JsonViewerScreen(json)
            } else if (opened != null) {
                MeasurementDetailScreen(opened)
            } else {
                val open = { id: String -> openId = id; showJson = false }
                when (tab) {
                    Tab.Measure -> MeasureScreen(
                        vm,
                        onOpenMeasurement = { open(it.meta.measurementId) },
                        onOpenHistory = { tab = Tab.History },
                    )

                    Tab.History -> HistoryScreen(
                        vm, onOpenMeasurement = { open(it.meta.measurementId) })

                    Tab.Calls -> CallsScreen(vm)
                    Tab.Settings -> SettingsScreen(vm)
                }
            }
        }
    }
}
