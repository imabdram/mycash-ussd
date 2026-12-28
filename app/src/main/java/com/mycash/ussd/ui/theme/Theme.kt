package com.mycash.ussd.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

object MyCashColors {
    // Core brand colors from MyCash samples
    val Red = Color(0xFFE60012)
    val RedDark = Color(0xFFC4000F)
    val RedSoft = Color(0xFFFFE5E7)

    val Blue = Color(0xFF0033F5)
    val BlueDeep = Color(0xFF1A237E)
    val BlueMid = Color(0xFF1E40AF)
    val BlueSoft = Color(0xFFEEF2FF)

    val HeaderPurple = Color(0xFF8B3FA0)
    val HeaderRed = Color(0xFFE60012)

    val Amber = Color(0xFFF59E0B)
    val AmberSoft = Color(0xFFFEF3C7)

    val Green = Color(0xFF059669)
    val GreenSoft = Color(0xFFD1FAE5)

    val Surface = Color(0xFFFFFFFF)
    val Background = Color(0xFFF7F8FA)
    val SurfaceVariant = Color(0xFFF3F4F6)
    val Border = Color(0xFFE5E7EB)
    val TextPrimary = Color(0xFF111827)
    val TextSecondary = Color(0xFF6B7280)
    val TextMuted = Color(0xFF9CA3AF)

    val HeaderGradient: Brush
        get() = Brush.linearGradient(
            colors = listOf(HeaderPurple, Color(0xFFC2185B), HeaderRed)
        )

    val HeroCardGradient: Brush
        get() = Brush.linearGradient(
            colors = listOf(Blue, BlueMid, BlueDeep)
        )

    val SahalCardGradient: Brush
        get() = Brush.linearGradient(
            colors = listOf(Color(0xFF059669), Color(0xFF047857), Color(0xFF065F46))
        )
}

private val MyCashLightScheme = lightColorScheme(
    primary = MyCashColors.Red,
    onPrimary = Color.White,
    primaryContainer = MyCashColors.RedSoft,
    onPrimaryContainer = MyCashColors.RedDark,
    secondary = MyCashColors.Blue,
    onSecondary = Color.White,
    secondaryContainer = MyCashColors.BlueSoft,
    onSecondaryContainer = MyCashColors.BlueDeep,
    tertiary = MyCashColors.Green,
    onTertiary = Color.White,
    tertiaryContainer = MyCashColors.GreenSoft,
    onTertiaryContainer = Color(0xFF065F46),
    background = MyCashColors.Background,
    onBackground = MyCashColors.TextPrimary,
    surface = MyCashColors.Surface,
    onSurface = MyCashColors.TextPrimary,
    surfaceVariant = Color(0xFFF3F4F6),
    onSurfaceVariant = MyCashColors.TextSecondary,
    outline = MyCashColors.Border,
    error = MyCashColors.Red,
    onError = Color.White
)

private val MyCashShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun MyCashTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = MyCashLightScheme,
        shapes = MyCashShapes,
        content = content
    )
}
