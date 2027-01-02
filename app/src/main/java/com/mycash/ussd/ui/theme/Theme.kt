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
    // Core brand colors
    val Red = Color(0xFFE60012)
    val RedDark = Color(0xFFC4000F)
    val RedSoft = Color(0xFFFFE8EA)

    val Blue = Color(0xFF1D4ED8)
    val BlueDeep = Color(0xFF0B1B3F)
    val BlueMid = Color(0xFF2563EB)
    val BlueSoft = Color(0xFFEEF2FF)

    val Indigo = Color(0xFF4F46E5)
    val IndigoSoft = Color(0xFFEEF0FF)

    val HeaderPurple = Color(0xFF1E1B4B)
    val HeaderRed = Color(0xFFE60012)

    val Amber = Color(0xFFF59E0B)
    val AmberSoft = Color(0xFFFEF3C7)

    val Green = Color(0xFF059669)
    val GreenSoft = Color(0xFFD1FAE5)
    val Teal = Color(0xFF0D9488)
    val TealSoft = Color(0xFFCCFBF1)

    // Fintech neutrals: deep ink for hero surfaces, cool gray page, clean white cards.
    val Ink = Color(0xFF0B1220)
    val InkSoft = Color(0xFF15223F)
    val Navy = Color(0xFF0E1B3A)

    val Surface = Color(0xFFFFFFFF)
    val SurfaceAlt = Color(0xFFF6F8FC)
    val Background = Color(0xFFF2F5FA)
    val SurfaceVariant = Color(0xFFEEF1F6)
    val Border = Color(0xFFE3E8F0)
    val ChartTrack = Color(0xFFE8EDF5)
    val TextPrimary = Color(0xFF0F172A)
    val TextSecondary = Color(0xFF64748B)
    val TextMuted = Color(0xFF94A3B8)

    val HeaderGradient: Brush
        get() = Brush.linearGradient(
            colors = listOf(MyCashColors.BlueDeep, MyCashColors.BlueMid, MyCashColors.Blue)
        )

    val HeroCardGradient: Brush
        get() = Brush.linearGradient(
            colors = listOf(Color(0xFF111C3A), Color(0xFF1B2F66), Color(0xFF2B3FB0))
        )

    val SahalCardGradient: Brush
        get() = Brush.linearGradient(
            colors = listOf(Color(0xFF0F766E), Color(0xFF065F46), Color(0xFF043F30))
        )
}

private val MyCashLightScheme = lightColorScheme(
    primary = MyCashColors.BlueMid,
    onPrimary = Color.White,
    primaryContainer = MyCashColors.BlueSoft,
    onPrimaryContainer = MyCashColors.BlueDeep,
    secondary = MyCashColors.Indigo,
    onSecondary = Color.White,
    secondaryContainer = MyCashColors.IndigoSoft,
    onSecondaryContainer = MyCashColors.Navy,
    tertiary = MyCashColors.Green,
    onTertiary = Color.White,
    tertiaryContainer = MyCashColors.GreenSoft,
    onTertiaryContainer = Color(0xFF065F46),
    background = MyCashColors.Background,
    onBackground = MyCashColors.TextPrimary,
    surface = MyCashColors.Surface,
    onSurface = MyCashColors.TextPrimary,
    surfaceVariant = MyCashColors.SurfaceVariant,
    onSurfaceVariant = MyCashColors.TextSecondary,
    outline = MyCashColors.Border,
    error = MyCashColors.Red,
    onError = Color.White
)

private val MyCashShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun MyCashTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = MyCashLightScheme,
        shapes = MyCashShapes,
        content = content
    )
}
