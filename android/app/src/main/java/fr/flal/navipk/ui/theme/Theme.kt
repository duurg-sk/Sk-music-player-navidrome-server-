package fr.flal.navipk.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val NaviPKShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

private fun skDarkScheme(): ColorScheme = darkColorScheme(
    primary = AccentBlue,
    onPrimary = NearBlack,
    primaryContainer = AccentBlueDark,
    onPrimaryContainer = Color.White,
    secondary = AccentIndigo,
    onSecondary = NearBlack,
    secondaryContainer = SurfaceVariantDark,
    onSecondaryContainer = TextPrimary,
    tertiary = AccentPurple,
    onTertiary = Color.White,
    background = NearBlack,
    onBackground = TextPrimary,
    surface = SurfaceDark,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceVariantDark,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = NearBlack,
    surfaceContainerLow = SkNavBg,
    surfaceContainer = SurfaceDark,
    surfaceContainerHigh = CardDark,
    surfaceContainerHighest = Color(0xFF263329),
    outline = SkCardBorderStrong,
    outlineVariant = SkCardBorder,
    error = AccentRose,
    onError = Color.White
)

@Composable
fun NaviPKTheme(
    seedColor: Color? = null,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (ThemeMode.isLight) lightColorScheme(
            primary = AccentBlue,
            onPrimary = Color.White,
            primaryContainer = CardDark,
            onPrimaryContainer = TextPrimary,
            secondary = AccentIndigo,
            onSecondary = Color.White,
            background = NearBlack,
            onBackground = TextPrimary,
            surface = SurfaceDark,
            onSurface = TextPrimary,
            surfaceVariant = SurfaceVariantDark,
            onSurfaceVariant = TextSecondary,
            surfaceContainerLowest = NearBlack,
            surfaceContainerLow = SkNavBg,
            surfaceContainer = SurfaceDark,
            surfaceContainerHigh = CardDark,
            outline = SkCardBorderStrong,
            outlineVariant = SkCardBorder,
            error = AccentRose
        ) else skDarkScheme(),
        typography = NaviPKTypography,
        shapes = NaviPKShapes,
        content = content
    )
}
