package fr.flal.navipk.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val NaviPKShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

private val SkDarkScheme: ColorScheme = darkColorScheme(
    primary = AccentBlue,
    onPrimary = Color.White,
    primaryContainer = AccentBlueDark,
    onPrimaryContainer = Color.White,
    secondary = AccentIndigo,
    onSecondary = Color.White,
    secondaryContainer = SurfaceVariantDark,
    onSecondaryContainer = Color.White,
    tertiary = AccentPurple,
    onTertiary = Color.White,
    background = NearBlack,
    onBackground = TextPrimary,
    surface = NearBlack,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceVariantDark,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = NearBlack,
    surfaceContainerLow = SkNavBg,
    surfaceContainer = SurfaceDark,
    surfaceContainerHigh = CardDark,
    surfaceContainerHighest = Color(0xFF1E1E2B),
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
        colorScheme = SkDarkScheme,
        typography = NaviPKTypography,
        shapes = NaviPKShapes,
        content = content
    )
}
