package com.crowdmeasure.sample

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.crowdmeasure.sample.ui.SampleApp
import com.crowdmeasure.sample.ui.SampleTheme

/**
 * Host-app integration lives in [SampleApplication] (SDK setup) and [SampleViewModel] (every SDK
 * call the UI makes). The `ui` package is plain Compose and has no SDK logic of its own.
 */
class MainActivity : ComponentActivity() {
    private val viewModel: SampleViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            SampleTheme { SampleApp(viewModel) }
        }
    }
}
