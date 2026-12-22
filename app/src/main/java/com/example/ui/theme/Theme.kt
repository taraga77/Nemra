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

private val LightColorScheme = lightColorScheme(
    primary = EmeraldPrimary,
    onPrimary = Color.White,
    primaryContainer = EmeraldLightContainer,
    onPrimaryContainer = EmeraldOnLightContainer,
    secondary = GoldAccent,
    onSecondary = Color.White,
    secondaryContainer = GoldContainer,
    onSecondaryContainer = GoldOnContainer,
    tertiary = NileBlue,
    onTertiary = Color.White,
    tertiaryContainer = NileBlueContainer,
    onTertiaryContainer = NileBlueOnContainer,
    background = SurfaceBgLight,
    onBackground = TextPrimaryLight,
    surface = SurfaceWhite,
    onSurface = TextPrimaryLight,
    surfaceVariant = SurfaceVariantLight,
    onSurfaceVariant = TextSecondaryLight,
    outline = OutlineLight,
    error = AlertRed,
    onError = Color.White,
    errorContainer = AlertRedContainer,
    onErrorContainer = AlertRedOnContainer
)

private val DarkColorScheme = darkColorScheme(
    primary = Color(0xFF5BD489),
    onPrimary = Color(0xFF003919),
    primaryContainer = Color(0xFF0E4F28),
    onPrimaryContainer = Color(0xFFC5F4D6),
    secondary = Color(0xFFF3C655),
    onSecondary = Color(0xFF3E2900),
    secondaryContainer = Color(0xFF5A3F00),
    onSecondaryContainer = Color(0xFFFFE6A1),
    tertiary = Color(0xFF8EC5FF),
    onTertiary = Color(0xFF00315E),
    tertiaryContainer = Color(0xFF0A4A8A),
    onTertiaryContainer = Color(0xFFD6E9FF),
    background = SurfaceBgDark,
    onBackground = TextPrimaryDark,
    surface = SurfaceCardDark,
    onSurface = TextPrimaryDark,
    surfaceVariant = SurfaceVariantDark,
    onSurfaceVariant = TextSecondaryDark,
    outline = OutlineDark,
    error = Color(0xFFFF8A80),
    onError = Color(0xFF5C0000),
    errorContainer = Color(0xFF7F1D1D),
    onErrorContainer = Color(0xFFFFDAD6)
)

private val Dawr61Shapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun Dawr61Theme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Dawr61Typography,
        shapes = Dawr61Shapes,
        content = content
    )
}
