package com.smitpark.ampssm.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

// Dark Dairy Green Design System (v3.8.0)
val AmpsDairyGreen = Color(0xFF084C3D)       // Primary top bars & main CTAs
val AmpsDairyGreenDark = Color(0xFF05382D)   // Deep status bar / gradient start
val AmpsDairyGreenLight = Color(0xFF0D6E57)  // Secondary accent green
val AmpsDairyGreenSoft = Color(0xFFE6F4F0)   // Soft green badge / chip fill
val AmpsDairyGold = Color(0xFFF59E0B)        // Warm amber "+ Add Member" / highlight CTA
val AmpsDairyGoldSoft = Color(0xFFFEF3C7)

// Theme tokens mapped cleanly to the Dark Dairy Green visual language
val AmpsNavy = Color(0xFF084C3D)
val AmpsNavyLight = Color(0xFF0D6E57)
val AmpsNavyDark = Color(0xFF05382D)
val AmpsTeal = Color(0xFF084C3D)
val AmpsTealDark = Color(0xFF05382D)
val AmpsTealSoft = Color(0xFFE6F4F0)
val AmpsMint = Color(0xFFA7F3D0)
val AmpsBg = Color(0xFFF4F6F8)
val AmpsSurface = Color(0xFFFFFFFF)
val AmpsSurfaceAlt = Color(0xFFF1F5F3)
val AmpsInk = Color(0xFF111827)
val AmpsMuted = Color(0xFF6B7280)
val AmpsBorder = Color(0xFFE2E8F0)
val AmpsBorderSoft = Color(0xFFEEF2F1)
val AmpsSuccess = Color(0xFF15803D)
val AmpsSuccessSoft = Color(0xFFECFDF5)
val AmpsWarn = Color(0xFFD97706)
val AmpsWarnSoft = Color(0xFFFEF3C7)
val AmpsWarnBorder = Color(0xFFFBBF24)
val AmpsDanger = Color(0xFFDC2626)
val AmpsDangerSoft = Color(0xFFFEF2F2)
val AmpsInfo = Color(0xFF0284C7)
val AmpsInfoSoft = Color(0xFFEFF6FF)
val AmpsIndigo = Color(0xFF4F46E5)
val AmpsPurple = Color(0xFF7C3AED)

private val AmpsLightScheme = lightColorScheme(
    primary = AmpsDairyGreen,
    onPrimary = Color.White,
    primaryContainer = AmpsDairyGreenSoft,
    onPrimaryContainer = AmpsDairyGreenDark,
    secondary = AmpsDairyGreenLight,
    onSecondary = Color.White,
    secondaryContainer = AmpsDairyGreenSoft,
    onSecondaryContainer = AmpsDairyGreenDark,
    background = AmpsBg,
    onBackground = AmpsInk,
    surface = AmpsSurface,
    onSurface = AmpsInk,
    surfaceVariant = AmpsSurfaceAlt,
    onSurfaceVariant = AmpsMuted,
    outline = Color(0xFFCBD5E1),
    outlineVariant = AmpsBorder,
    error = AmpsDanger,
    onError = Color.White,
    errorContainer = AmpsDangerSoft,
    onErrorContainer = Color(0xFF991B1B)
)

private val AmpsShapes = Shapes(
    extraSmall = RoundedCornerShape(14.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp)
)

@Composable
fun AmpsTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = AmpsLightScheme,
        shapes = AmpsShapes,
        content = content
    )
}
