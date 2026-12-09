package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp

private val WaveCraftColorScheme = darkColorScheme(
    primary = CoralStart,
    onPrimary = TextPrimary,
    primaryContainer = FrostedCardTop,
    onPrimaryContainer = TextPrimary,
    secondary = ProbeSageGreen,
    onSecondary = MatteBackground,
    tertiary = ProbeWarmAmber,
    onTertiary = MatteBackground,
    background = MatteBackground,
    onBackground = TextPrimary,
    surface = MatteSurface,
    onSurface = TextPrimary,
    surfaceVariant = MatteSurfaceElevated,
    onSurfaceVariant = TextSecondary,
    outline = MatteBorder,
    outlineVariant = MatteBorderSubtle,
    error = DrcErrorRed,
    onError = TextPrimary
)

val WaveCraftShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun WaveCraftTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = WaveCraftColorScheme,
        typography = WaveCraftTypography,
        shapes = WaveCraftShapes,
        content = content
    )
}
