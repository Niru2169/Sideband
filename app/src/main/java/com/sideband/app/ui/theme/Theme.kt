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

// Palette sampled directly from the updated Sideband adaptive icon
private val IconTeal = Color(0xFF07B9AA)
private val IconTealBright = Color(0xFF2CE5D4)
private val IconTealDeep = Color(0xFF006B62)
private val IconYellow = Color(0xFFFED666)
private val IconAmberDeep = Color(0xFF8C6600)
private val IconNavy = Color(0xFF0B0F18)

private val SidebandDarkScheme = darkColorScheme(
    primary = IconTealBright,
    onPrimary = Color(0xFF003732),
    primaryContainer = Color(0xFF005049),
    onPrimaryContainer = Color(0xFF9DF7EC),
    secondary = IconYellow,
    onSecondary = Color(0xFF3A2A00),
    secondaryContainer = Color(0xFF564000),
    onSecondaryContainer = Color(0xFFFFE599),
    tertiary = Color(0xFF66E8DB),
    onTertiary = Color(0xFF003731),
    background = IconNavy,
    onBackground = Color(0xFFE6ECF2),
    surface = IconNavy,
    onSurface = Color(0xFFE6ECF2),
    surfaceVariant = Color(0xFF1A2233),
    onSurfaceVariant = Color(0xFFB9C4D4),
    surfaceContainerLowest = Color(0xFF06090F),
    surfaceContainerLow = Color(0xFF121826),
    surfaceContainer = Color(0xFF151C2C),
    surfaceContainerHigh = Color(0xFF1B2437),
    surfaceContainerHighest = Color(0xFF232E45),
)

private val SidebandLightScheme = lightColorScheme(
    primary = IconTealDeep,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFA7F3EA),
    onPrimaryContainer = Color(0xFF00201D),
    secondary = IconAmberDeep,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFE599),
    onSecondaryContainer = Color(0xFF281B00),
    tertiary = IconTeal,
    onTertiary = Color(0xFF00201D),
    background = Color(0xFFF6F9F9),
    onBackground = Color(0xFF10161B),
    surface = Color(0xFFF6F9F9),
    onSurface = Color(0xFF10161B),
    surfaceVariant = Color(0xFFDEE7E6),
    onSurfaceVariant = Color(0xFF3E4A4B),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF0F5F5),
    surfaceContainer = Color(0xFFE9F0F0),
    surfaceContainerHigh = Color(0xFFE2EBEB),
    surfaceContainerHighest = Color(0xFFDCE5E5),
)

private val SidebandAmoledDarkScheme = darkColorScheme(
    primary = IconTealBright,
    onPrimary = Color(0xFF003732),
    primaryContainer = Color(0xFF004740),
    onPrimaryContainer = Color(0xFF9DF7EC),
    secondary = IconYellow,
    onSecondary = Color(0xFF3A2A00),
    secondaryContainer = Color(0xFF4D3900),
    onSecondaryContainer = Color(0xFFFFE599),
    tertiary = Color(0xFF66E8DB),
    onTertiary = Color(0xFF003731),
    background = Color.Black,
    onBackground = Color(0xFFEDF2F5),
    surface = Color.Black,
    onSurface = Color(0xFFEDF2F5),
    surfaceVariant = Color(0xFF141820),
    onSurfaceVariant = Color(0xFFB5BFC9),
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color(0xFF080A0F),
    surfaceContainer = Color(0xFF0F131B),
    surfaceContainerHigh = Color(0xFF161B26),
    surfaceContainerHighest = Color(0xFF1D2330),
)

private val SidebandHighContrastDarkScheme = darkColorScheme(
    primary = Color(0xFF64FFEF),
    onPrimary = Color.Black,
    primaryContainer = Color(0xFF004D45),
    onPrimaryContainer = Color.White,
    secondary = Color(0xFFFFE88A),
    onSecondary = Color.Black,
    secondaryContainer = Color(0xFF523C00),
    onSecondaryContainer = Color.White,
    tertiary = Color(0xFF99FFF5),
    onTertiary = Color.Black,
    background = Color.Black,
    onBackground = Color.White,
    surface = Color.Black,
    onSurface = Color.White,
    surfaceVariant = Color(0xFF1E1E1E),
    onSurfaceVariant = Color.White,
    outline = Color.White,
    outlineVariant = Color(0xFFBDBDBD),
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color(0xFF0E0E0E),
    surfaceContainer = Color(0xFF141414),
    surfaceContainerHigh = Color(0xFF1C1C1C),
    surfaceContainerHighest = Color(0xFF262626),
)

private val SidebandHighContrastLightScheme = lightColorScheme(
    primary = Color(0xFF00443D),
    onPrimary = Color.White,
    primaryContainer = Color(0xFF8FF5E8),
    onPrimaryContainer = Color.Black,
    secondary = Color(0xFF543B00),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFDF7A),
    onSecondaryContainer = Color.Black,
    tertiary = Color(0xFF003B35),
    onTertiary = Color.White,
    background = Color.White,
    onBackground = Color.Black,
    surface = Color.White,
    onSurface = Color.Black,
    surfaceVariant = Color(0xFFE6E6E6),
    onSurfaceVariant = Color.Black,
    outline = Color.Black,
    outlineVariant = Color(0xFF444444),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF5F5F5),
    surfaceContainer = Color(0xFFF0F0F0),
    surfaceContainerHigh = Color(0xFFE8E8E8),
    surfaceContainerHighest = Color(0xFFE0E0E0),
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
    val systemDark = isSystemInDarkTheme()
    val context = LocalContext.current

    val colorScheme = when (themeMode) {
        ThemeMode.HIGH_CONTRAST -> {
            // High contrast intentionally overrides dynamic color for guaranteed readability
            if (systemDark) SidebandHighContrastDarkScheme else SidebandHighContrastLightScheme
        }
        ThemeMode.AMOLED_DARK -> {
            if (dynamicColor) {
                dynamicDarkColorScheme(context).copy(
                    background = Color.Black,
                    surface = Color.Black,
                    surfaceContainerLowest = Color.Black,
                    surfaceContainerLow = Color(0xFF090B10),
                    surfaceContainer = Color(0xFF10131A),
                    surfaceContainerHigh = Color(0xFF171B24),
                    surfaceContainerHighest = Color(0xFF1F2430),
                )
            } else {
                SidebandAmoledDarkScheme
            }
        }
        ThemeMode.LIGHT -> {
            if (dynamicColor) dynamicLightColorScheme(context) else SidebandLightScheme
        }
        ThemeMode.DARK -> {
            if (dynamicColor) dynamicDarkColorScheme(context) else SidebandDarkScheme
        }
        ThemeMode.SYSTEM -> {
            if (dynamicColor) {
                if (systemDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            } else {
                if (systemDark) SidebandDarkScheme else SidebandLightScheme
            }
        }
    }

    MaterialExpressiveTheme(
        colorScheme = colorScheme,
        motionScheme = MotionScheme.expressive(),
        typography = SidebandTypography,
        content = content,
    )
}
