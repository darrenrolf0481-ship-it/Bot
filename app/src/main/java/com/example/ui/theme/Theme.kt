package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.example.core.ThemeMode

private val GrokDarkColorScheme = darkColorScheme(
    primary = MoltenAmber,
    onPrimary = OnMoltenAmber,
    primaryContainer = MoltenAmberContainer,
    onPrimaryContainer = OnMoltenAmberContainer,
    secondary = PlasmaCyan,
    onSecondary = OnPlasmaCyan,
    secondaryContainer = PlasmaCyanContainer,
    onSecondaryContainer = OnPlasmaCyanContainer,
    tertiary = SolarCoral,
    onTertiary = OnSolarCoral,
    tertiaryContainer = SolarCoralContainer,
    onTertiaryContainer = OnSolarCoralContainer,
    background = ObsidianBackground,
    onBackground = CosmicInk,
    surface = ObsidianSurface,
    onSurface = CosmicInk,
    surfaceVariant = ObsidianSurfaceVariant,
    onSurfaceVariant = CosmicInkMuted,
    surfaceContainerHigh = ObsidianSurfaceHigh,
    outline = ObsidianOutline,
    outlineVariant = ObsidianOutlineSubtle,
)

private val GrokLightColorScheme = lightColorScheme(
    primary = LightAmber,
    onPrimary = OnLightAmber,
    primaryContainer = LightAmberContainer,
    onPrimaryContainer = OnLightAmberContainer,
    secondary = LightCyan,
    onSecondary = OnLightCyan,
    secondaryContainer = LightCyanContainer,
    onSecondaryContainer = OnLightCyanContainer,
    tertiary = LightCoral,
    onTertiary = OnLightCoral,
    tertiaryContainer = LightCoralContainer,
    onTertiaryContainer = OnLightCoralContainer,
    background = PaperBackground,
    onBackground = PaperInk,
    surface = PaperSurface,
    onSurface = PaperInk,
    surfaceVariant = PaperSurfaceVariant,
    onSurfaceVariant = PaperInkMuted,
    surfaceContainerHigh = PaperSurfaceHigh,
    outline = PaperOutline,
    outlineVariant = PaperOutlineSubtle,
)

private val GrokBotShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun GrokBotTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    content: @Composable () -> Unit,
) {
    val useDark = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val colorScheme = if (useDark) GrokDarkColorScheme else GrokLightColorScheme

    val view = LocalView.current
    if (!view.isInEditMode) {
        LaunchedEffect(useDark) {
            val window = (view.context as? Activity)?.window ?: return@LaunchedEffect
            val insetsController = WindowCompat.getInsetsController(window, view)
            insetsController.isAppearanceLightStatusBars = !useDark
            insetsController.isAppearanceLightNavigationBars = !useDark
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = GrokBotTypography,
        shapes = GrokBotShapes,
        content = content,
    )
}
