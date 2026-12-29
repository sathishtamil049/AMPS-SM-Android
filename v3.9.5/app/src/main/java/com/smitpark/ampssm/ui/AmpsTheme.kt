package com.smitpark.ampssm.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Modern Indian Dairy Management ERP Design Tokens (v3.8.3)
val AmpsDairyGreen = Color(0xFF005344)       // Primary dark green toolbar & core brand
val AmpsDairyGreenDark = Color(0xFF003D32)   // Deep status/nav bar & gradient anchor
val AmpsDairyGreenLight = Color(0xFF08745A)  // Action green buttons & focus borders
val AmpsDairyGreenSoft = Color(0xFFEAF5EA)   // Light green tinted badges, chips & tiles
val AmpsDairyGold = Color(0xFFF59E0B)        // Warm amber highlight / "+ Add Member"
val AmpsDairyGoldSoft = Color(0xFFFEF3C7)

// Unified semantic tokens mapped cleanly across all screens
val AmpsNavy = Color(0xFF005344)
val AmpsNavyLight = Color(0xFF08745A)
val AmpsNavyDark = Color(0xFF003D32)
val AmpsTeal = Color(0xFF08745A)
val AmpsTealDark = Color(0xFF005344)
val AmpsTealSoft = Color(0xFFEAF5EA)
val AmpsMint = Color(0xFFC7EED2)
val AmpsBg = Color(0xFFF5F7F6)
val AmpsSurface = Color(0xFFFFFFFF)
val AmpsSurfaceAlt = Color(0xFFEAF5EA)
val AmpsInk = Color(0xFF111827)
val AmpsMuted = Color(0xFF5B6763)
val AmpsBorder = Color(0xFFDCE7E1)
val AmpsBorderSoft = Color(0xFFEDF3F0)
val AmpsSuccess = Color(0xFF08745A)
val AmpsSuccessSoft = Color(0xFFEAF5EA)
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
    outline = Color(0xFFC7DDD2),
    outlineVariant = AmpsBorder,
    error = AmpsDanger,
    onError = Color.White,
    errorContainer = AmpsDangerSoft,
    onErrorContainer = Color(0xFF991B1B)
)

private val AmpsTypography = Typography(
    titleLarge = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = AmpsInk),
    titleMedium = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Bold, color = AmpsInk),
    bodyMedium = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Normal, color = AmpsInk),
    labelMedium = TextStyle(fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = AmpsMuted)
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
        typography = AmpsTypography,
        shapes = AmpsShapes,
        content = content
    )
}
