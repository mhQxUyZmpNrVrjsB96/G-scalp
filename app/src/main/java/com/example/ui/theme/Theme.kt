package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val QScalpColorScheme = darkColorScheme(
    primary = AcidLime,
    onPrimary = InkDark,
    primaryContainer = AcidLimeDim,
    onPrimaryContainer = AcidLime,
    secondary = SageDock,
    onSecondary = InkDark,
    secondaryContainer = ObsidianSurfaceElevated,
    onSecondaryContainer = InkWhite,
    tertiary = SignalGreen,
    onTertiary = InkDark,
    background = ObsidianBlack,
    onBackground = InkWhite,
    surface = ObsidianSurface,
    onSurface = InkWhite,
    surfaceVariant = ObsidianSurfaceElevated,
    onSurfaceVariant = InkMuted,
    outline = ObsidianBorder,
    outlineVariant = ObsidianHairline,
    error = SignalRed,
    onError = InkWhite
)

private val QScalpShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun QScalpTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = QScalpColorScheme,
        typography = QScalpTypography,
        shapes = QScalpShapes,
        content = content
    )
}
