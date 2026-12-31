package com.sideband.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import com.sideband.app.domain.model.ThemeMode

// Fallback palette seeded from Sideband's adaptive icon (indigo + teal on deep navy)
private val IndigoPrimary = Color(0xFF5865F2)
private val IndigoLight = Color(0xFFBCC2FF)
private val TealSecondary = Color(0xFF1DE9C6)
private val TealDark = Color(0xFF006B5B)
private val NavySurface = Color(0xFF0D111A)
private val NavySurfaceVariant = Color(0xFF192030)

private val SidebandDarkScheme = darkColorScheme(
    primary = IndigoLight,
    onPrimary = Color(0xFF1B2478),
    primaryContainer = Color(0xFF3440B2),
    onPrimaryContainer = Color(0xFFE0E2FF),
    secondary = TealSecondary,
    onSecondary = Color(0xFF00372E),
    secondaryContainer = Color(0xFF005144),
    onSecondaryContainer = Color(0xFF6EFCE1),
    background = NavySurface,
    onBackground = Color(0xFFE4E7F0),
    surface = NavySurface,
    onSurface = Color(0xFFE4E7F0),
    surfaceVariant = NavySurfaceVariant,
    onSurfaceVariant = Color(0xFFC2C8DA),
)

private val SidebandLightScheme = lightColorScheme(
    primary = IndigoPrimary,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE0E2FF),
    onPrimaryContainer = Color(0xFF121966),
    secondary = TealDark,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFB3F5E7),
    onSecondaryContainer = Color(0xFF00201A),
    background = Color(0xFFF8F9FD),
    onBackground = Color(0xFF141824),
    surface = Color(0xFFF8F9FD),
    onSurface = Color(0xFF141824),
    surfaceVariant = Color(0xFFE4E7F2),
    onSurfaceVariant = Color(0xFF42485B),
)

private val baseTypography = Typography()

private val SidebandTypography = Typography(
    displayLarge = baseTypography.displayLarge.copy(fontWeight = FontWeight.Bold),
    displayMedium = baseTypography.displayMedium.copy(fontWeight = FontWeight.Bold),
    displaySmall = baseTypography.displaySmall.copy(fontWeight = FontWeight.SemiBold),
    headlineLarge = baseTypography.headlineLarge.copy(fontWeight = FontWeight.Bold),
    headlineMedium = baseTypography.headlineMedium.copy(fontWeight = FontWeight.Bold),
    headlineSmall = baseTypography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
    titleLarge = baseTypography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
    titleMedium = baseTypography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    titleSmall = baseTypography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
    bodyLarge = baseTypography.bodyLarge,
    bodyMedium = baseTypography.bodyMedium,
    bodySmall = baseTypography.bodySmall,
    labelLarge = baseTypography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
    labelMedium = baseTypography.labelMedium,
    labelSmall = baseTypography.labelSmall,
)

@Composable
fun SidebandTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val darkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val context = LocalContext.current
    val colorScheme = when {
        dynamicColor -> if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        darkTheme -> SidebandDarkScheme
        else -> SidebandLightScheme
    }

    MaterialExpressiveTheme(
        colorScheme = colorScheme,
        motionScheme = MotionScheme.expressive(),
        typography = SidebandTypography,
        content = content,
    )
}
