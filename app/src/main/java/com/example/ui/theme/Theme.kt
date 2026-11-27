package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

val LocalFolioDarkTheme = staticCompositionLocalOf { false }

private val LightColorScheme = lightColorScheme(
    primary = CrimsonPrimary,
    onPrimary = Color.White,
    primaryContainer = CrimsonContainer,
    onPrimaryContainer = OnCrimsonContainer,
    secondary = SlateSecondary,
    onSecondary = Color.White,
    secondaryContainer = SlateContainer,
    onSecondaryContainer = InkPrimary,
    tertiary = AmberAccent,
    onTertiary = Color.White,
    tertiaryContainer = AmberContainer,
    onTertiaryContainer = OnAmberContainer,
    background = PaperBackground,
    onBackground = InkPrimary,
    surface = PaperSurfaceElevated,
    onSurface = InkPrimary,
    surfaceVariant = PaperSurface,
    onSurfaceVariant = InkSecondary,
    surfaceContainerLowest = PaperSurfaceElevated,
    surfaceContainerLow = PaperBackground,
    surfaceContainer = PaperSurface,
    surfaceContainerHigh = PaperDeskCanvas,
    outline = HairlineOutline,
    outlineVariant = HairlineOutline.copy(alpha = 0.6f)
)

private val DarkColorScheme = darkColorScheme(
    primary = CrimsonLight,
    onPrimary = Color(0xFF410002),
    primaryContainer = CrimsonDarkContainer,
    onPrimaryContainer = OnCrimsonDarkContainer,
    secondary = DarkInkSecondary,
    onSecondary = Color(0xFF1C1917),
    secondaryContainer = DarkSurfaceElevated,
    onSecondaryContainer = DarkInkPrimary,
    tertiary = AmberLight,
    onTertiary = Color(0xFF451A03),
    tertiaryContainer = AmberDarkContainer,
    onTertiaryContainer = OnAmberDarkContainer,
    background = DarkDeskBackground,
    onBackground = DarkInkPrimary,
    surface = DarkSurface,
    onSurface = DarkInkPrimary,
    surfaceVariant = DarkSurfaceElevated,
    onSurfaceVariant = DarkInkSecondary,
    surfaceContainerLowest = DarkDeskCanvas,
    surfaceContainerLow = DarkDeskBackground,
    surfaceContainer = DarkSurface,
    surfaceContainerHigh = DarkSurfaceElevated,
    outline = DarkOutline,
    outlineVariant = DarkOutline.copy(alpha = 0.6f)
)

val FolioShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun FolioPdfTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    CompositionLocalProvider(LocalFolioDarkTheme provides darkTheme) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = FolioTypography,
            shapes = FolioShapes,
            content = content
        )
    }
}
