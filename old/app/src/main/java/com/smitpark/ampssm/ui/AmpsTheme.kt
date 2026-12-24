package com.smitpark.ampssm.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val AmpsNavy = Color(0xFF0F2942)
val AmpsNavyDark = Color(0xFF0B1E33)
val AmpsTeal = Color(0xFF0F766E)
val AmpsTealSoft = Color(0xFFCCFBF1)
val AmpsMint = Color(0xFF5EEAD4)
val AmpsBg = Color(0xFFF1F5F9)
val AmpsSurface = Color(0xFFFFFFFF)
val AmpsSurfaceAlt = Color(0xFFF8FAFC)
val AmpsInk = Color(0xFF0F172A)
val AmpsMuted = Color(0xFF475569)
val AmpsBorder = Color(0xFFCBD5E1)
val AmpsSuccess = Color(0xFF16A34A)
val AmpsWarn = Color(0xFFD97706)
val AmpsDanger = Color(0xFFDC2626)

private val AmpsLightScheme = lightColorScheme(
    primary = AmpsNavy,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE0F2FE),
    onPrimaryContainer = AmpsNavy,
    secondary = AmpsTeal,
    onSecondary = Color.White,
    secondaryContainer = AmpsTealSoft,
    onSecondaryContainer = Color(0xFF064E3B),
    background = AmpsBg,
    onBackground = AmpsInk,
    surface = AmpsSurface,
    onSurface = AmpsInk,
    surfaceVariant = Color(0xFFE2E8F0),
    onSurfaceVariant = AmpsMuted,
    outline = Color(0xFF94A3B8),
    outlineVariant = AmpsBorder,
    error = AmpsDanger,
    onError = Color.White,
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF991B1B)
)

@Composable
fun AmpsTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = AmpsLightScheme,
        content = content
    )
}
