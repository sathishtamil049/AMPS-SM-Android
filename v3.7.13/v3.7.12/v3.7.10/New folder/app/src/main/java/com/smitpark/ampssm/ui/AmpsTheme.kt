package com.smitpark.ampssm.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

val AmpsNavy = Color(0xFF111827)
val AmpsNavyLight = Color(0xFF2563EB)
val AmpsNavyDark = Color(0xFF1E293B)
val AmpsTeal = Color(0xFF2563EB)
val AmpsTealDark = Color(0xFF1D4ED8)
val AmpsTealSoft = Color(0xFFEFF6FF)
val AmpsMint = Color(0xFF93C5FD)
val AmpsBg = Color(0xFFF8F9FB)
val AmpsSurface = Color(0xFFFFFFFF)
val AmpsSurfaceAlt = Color(0xFFF3F4F6)
val AmpsInk = Color(0xFF111827)
val AmpsMuted = Color(0xFF6B7280)
val AmpsBorder = Color(0xFFE5E7EB)
val AmpsBorderSoft = Color(0xFFF1F5F9)
val AmpsSuccess = Color(0xFF16A34A)
val AmpsSuccessSoft = Color(0xFFECFDF5)
val AmpsWarn = Color(0xFFF59E0B)
val AmpsWarnSoft = Color(0xFFFEF3C7)
val AmpsWarnBorder = Color(0xFFFBBF24)
val AmpsDanger = Color(0xFFDC2626)
val AmpsDangerSoft = Color(0xFFFEF2F2)
val AmpsInfo = Color(0xFF3B82F6)
val AmpsInfoSoft = Color(0xFFEFF6FF)
val AmpsIndigo = Color(0xFF5B5FC7)
val AmpsPurple = Color(0xFF6366F1)

private val AmpsLightScheme = lightColorScheme(
    primary = AmpsNavyLight,
    onPrimary = Color.White,
    primaryContainer = AmpsInfoSoft,
    onPrimaryContainer = AmpsNavy,
    secondary = AmpsIndigo,
    onSecondary = Color.White,
    secondaryContainer = AmpsTealSoft,
    onSecondaryContainer = AmpsTealDark,
    background = AmpsBg,
    onBackground = AmpsInk,
    surface = AmpsSurface,
    onSurface = AmpsInk,
    surfaceVariant = AmpsSurfaceAlt,
    onSurfaceVariant = AmpsMuted,
    outline = Color(0xFFD1D5DB),
    outlineVariant = AmpsBorder,
    error = AmpsDanger,
    onError = Color.White,
    errorContainer = AmpsDangerSoft,
    onErrorContainer = Color(0xFF991B1B)
)

private val AmpsShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp)
)

@Composable
fun AmpsTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = AmpsLightScheme,
        shapes = AmpsShapes,
        content = content
    )
}
