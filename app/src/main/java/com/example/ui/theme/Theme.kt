package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val StudioDarkColorScheme = darkColorScheme(
    primary = CobaltAccent,
    onPrimary = Color(0xFF061633),
    primaryContainer = CobaltAccentMuted,
    onPrimaryContainer = Color(0xFFD9E6FF),
    secondary = IndigoSecondary,
    onSecondary = Color(0xFF0D1429),
    secondaryContainer = StudioElevatedSurface,
    onSecondaryContainer = TextPrimaryDark,
    tertiary = AmberBurn,
    onTertiary = Color(0xFF291800),
    background = StudioObsidian,
    onBackground = TextPrimaryDark,
    surface = StudioCharcoal,
    onSurface = TextPrimaryDark,
    surfaceVariant = StudioNavySurface,
    onSurfaceVariant = TextSecondaryDark,
    surfaceContainerLowest = StudioObsidian,
    surfaceContainerLow = StudioCharcoal,
    surfaceContainer = StudioNavySurface,
    surfaceContainerHigh = StudioElevatedSurface,
    outline = StudioBorder,
    outlineVariant = Color(0xFF1F293D),
    error = CrimsonDanger,
    onError = Color(0xFF310707),
)

private val StudioLightColorScheme = lightColorScheme(
    primary = Color(0xFF2563EB),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDBEAFE),
    onPrimaryContainer = Color(0xFF1E3A8A),
    secondary = Color(0xFF4F46E5),
    onSecondary = Color.White,
    secondaryContainer = StudioLightSurfaceVariant,
    onSecondaryContainer = TextPrimaryLight,
    tertiary = Color(0xFFD97706),
    onTertiary = Color.White,
    background = StudioLightBackground,
    onBackground = TextPrimaryLight,
    surface = StudioLightSurface,
    onSurface = TextPrimaryLight,
    surfaceVariant = StudioLightSurfaceVariant,
    onSurfaceVariant = TextSecondaryLight,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = StudioLightBackground,
    surfaceContainer = StudioLightSurface,
    surfaceContainerHigh = StudioLightSurfaceVariant,
    outline = StudioLightBorder,
    outlineVariant = Color(0xFFE2E8F0),
    error = Color(0xFFDC2626),
    onError = Color.White,
)

val StudioShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

@Composable
fun SubBurnStudioTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) StudioDarkColorScheme else StudioLightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        shapes = StudioShapes,
        content = content
    )
}
