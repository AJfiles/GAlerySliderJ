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

enum class ThemeMode {
    SYSTEM,
    OLED_DARK,
    LIGHT
}

private val OledDarkColorScheme = darkColorScheme(
    primary = EmeraldKeep,
    onPrimary = OledBlack,
    primaryContainer = Color(0xFF003828),
    onPrimaryContainer = EmeraldKeep,
    secondary = ElectricBlueCloud,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF102447),
    onSecondaryContainer = Color(0xFFDBEAFE),
    tertiary = AmberMetric,
    onTertiary = OledBlack,
    tertiaryContainer = Color(0xFF3B2705),
    onTertiaryContainer = Color(0xFFFDE68A),
    error = CoralDelete,
    onError = Color.White,
    errorContainer = Color(0xFF3E1016),
    onErrorContainer = Color(0xFFFFD9DD),
    background = OledBlack,
    onBackground = OledTextPrimary,
    surface = OledBlack,
    onSurface = OledTextPrimary,
    surfaceVariant = OledSurfaceContainer,
    onSurfaceVariant = OledTextSecondary,
    surfaceContainerLowest = OledBlack,
    surfaceContainerLow = Color(0xFF07070A),
    surfaceContainer = OledSurfaceContainer,
    surfaceContainerHigh = OledSurfaceElevated,
    surfaceContainerHighest = Color(0xFF24242E),
    outline = OledOutline,
    outlineVariant = Color(0xFF1A1A22)
)

private val MinimalLightColorScheme = lightColorScheme(
    primary = EmeraldKeepDark,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD1FAE5),
    onPrimaryContainer = Color(0xFF002116),
    secondary = ElectricBlueCloud,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDBEAFE),
    onSecondaryContainer = Color(0xFF0E2954),
    tertiary = AmberMetric,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFEF3C7),
    onTertiaryContainer = Color(0xFF451A03),
    error = CoralDelete,
    onError = Color.White,
    errorContainer = Color(0xFFFFE4E6),
    onErrorContainer = Color(0xFF580712),
    background = LightCanvas,
    onBackground = LightTextPrimary,
    surface = LightSurface,
    onSurface = LightTextPrimary,
    surfaceVariant = LightSurfaceContainer,
    onSurfaceVariant = LightTextSecondary,
    surfaceContainerLowest = LightSurface,
    surfaceContainerLow = LightCanvas,
    surfaceContainer = LightSurfaceContainer,
    surfaceContainerHigh = LightSurfaceElevated,
    surfaceContainerHighest = Color(0xFFDCDFE9),
    outline = LightOutline,
    outlineVariant = Color(0xFFECEDF3)
)

val KuroShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun KuroGalleryTheme(
    themeMode: ThemeMode = ThemeMode.OLED_DARK,
    content: @Composable () -> Unit
) {
    val useDarkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.OLED_DARK -> true
        ThemeMode.LIGHT -> false
    }
    val colorScheme = if (useDarkTheme) OledDarkColorScheme else MinimalLightColorScheme

    val view = androidx.compose.ui.platform.LocalView.current
    if (!view.isInEditMode) {
        androidx.compose.runtime.SideEffect {
            val window = (view.context as? android.app.Activity)?.window
            if (window != null) {
                val controller = androidx.core.view.WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !useDarkTheme
                controller.isAppearanceLightNavigationBars = !useDarkTheme
            }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = AppTypography,
        shapes = KuroShapes,
        content = content
    )
}
