package com.devekene.haufa.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val HaufaLightColorScheme = lightColorScheme(
    primary = HaufaBluePrimary,
    onPrimary = Color.White,
    primaryContainer = HaufaBlueContainer,
    onPrimaryContainer = HaufaBlueOnContainer,
    secondary = HaufaSecondaryBlue,
    onSecondary = Color.White,
    secondaryContainer = HaufaSecondaryContainer,
    onSecondaryContainer = HaufaBlueOnContainer,
    tertiary = HaufaBlueBright,
    onTertiary = Color.White,
    background = HaufaBackgroundWhite,
    onBackground = HaufaTextPrimary,
    surface = HaufaSurfaceWhite,
    onSurface = HaufaTextPrimary,
    surfaceVariant = HaufaSurfaceVariant,
    onSurfaceVariant = HaufaTextSecondary,
    surfaceContainerLowest = HaufaBackgroundWhite,
    surfaceContainerLow = HaufaSurfaceSubtle,
    surfaceContainer = HaufaSurfaceVariant,
    outline = HaufaOutline,
    error = HaufaDangerRed,
    onError = Color.White
)

private val HaufaDarkColorScheme = darkColorScheme(
    primary = HaufaDarkBluePrimary,
    onPrimary = HaufaDarkBg,
    primaryContainer = HaufaDarkBlueContainer,
    onPrimaryContainer = Color.White,
    secondary = HaufaSecondaryBlue,
    onSecondary = Color.White,
    background = HaufaDarkBg,
    onBackground = Color.White,
    surface = HaufaDarkSurface,
    onSurface = Color.White,
    surfaceVariant = HaufaDarkSurfaceVariant,
    onSurfaceVariant = Color(0xFF94A3B8),
    outline = Color(0xFF334155),
    error = HaufaDangerRed,
    onError = Color.White
)

@Composable
fun HaufaTheme(
    darkTheme: Boolean = false, // White background + blue primary by default per design spec
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme && isSystemInDarkTheme()) {
        HaufaDarkColorScheme
    } else {
        HaufaLightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = HaufaTypography,
        content = content
    )
}
