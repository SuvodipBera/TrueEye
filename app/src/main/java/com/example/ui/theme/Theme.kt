package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp

private val TrueEyeLightColorScheme = lightColorScheme(
    primary = TrueBlue,
    onPrimary = SurfaceWhite,
    primaryContainer = TrueBlueSoft,
    onPrimaryContainer = TrueBlueDark,
    secondary = RealGreen,
    onSecondary = SurfaceWhite,
    secondaryContainer = RealGreenSoft,
    onSecondaryContainer = RealGreenDark,
    error = AiRed,
    onError = SurfaceWhite,
    errorContainer = AiRedSoft,
    onErrorContainer = AiRedDark,
    background = SurfaceWhite,
    onBackground = InkPrimary,
    surface = SurfaceWhite,
    onSurface = InkPrimary,
    surfaceVariant = SurfaceSoft,
    onSurfaceVariant = InkSecondary,
    outline = SurfaceCardBorder
)

private val TrueEyeShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun TrueEyeTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = TrueEyeLightColorScheme,
        typography = TrueEyeTypography,
        shapes = TrueEyeShapes,
        content = content
    )
}
