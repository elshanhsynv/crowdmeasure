package com.crowdmeasure.sample.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val LightColors = lightColorScheme(
    primary = Color(0xFF006A6A),
    onPrimary = Color.White,
    primaryContainer = Color(0xFF9CF1F0),
    onPrimaryContainer = Color(0xFF002020),
    secondary = Color(0xFF4A6363),
    secondaryContainer = Color(0xFFCCE8E7),
    tertiary = Color(0xFF4B607C),
    tertiaryContainer = Color(0xFFD3E4FF),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF80D5D4),
    onPrimary = Color(0xFF003737),
    primaryContainer = Color(0xFF004F4F),
    onPrimaryContainer = Color(0xFF9CF1F0),
    secondary = Color(0xFFB0CCCB),
    secondaryContainer = Color(0xFF324B4B),
    tertiary = Color(0xFFB3C8E8),
    tertiaryContainer = Color(0xFF334863),
)

/** Signal quality colours, independent of the dynamic scheme so they always read the same. */
@Immutable
data class SignalColors(val excellent: Color, val good: Color, val fair: Color, val poor: Color, val none: Color) {
    fun forLevel(level: Int): Color = when (level) {
        4 -> excellent; 3 -> good; 2 -> fair; 1 -> poor; else -> none
    }
}

private val LightSignal = SignalColors(
    excellent = Color(0xFF1B873F), good = Color(0xFF5E9E1F), fair = Color(0xFFC77700),
    poor = Color(0xFFC62828), none = Color(0xFF8A8A8A),
)
private val DarkSignal = SignalColors(
    excellent = Color(0xFF6DD58C), good = Color(0xFFA8D86C), fair = Color(0xFFFFB74D),
    poor = Color(0xFFFF8A80), none = Color(0xFF9E9E9E),
)

val LocalSignalColors = staticCompositionLocalOf { LightSignal }

@Composable
fun SampleTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val colors = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        dark -> DarkColors
        else -> LightColors
    }
    androidx.compose.runtime.CompositionLocalProvider(
        LocalSignalColors provides if (dark) DarkSignal else LightSignal,
    ) {
        MaterialTheme(colorScheme = colors, content = content)
    }
}
