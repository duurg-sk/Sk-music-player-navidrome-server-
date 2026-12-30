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
import androidx.compose.ui.unit.Density
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.CompositionLocalProvider
import fr.flal.navipk.data.UiPrefs

private fun skShapes(): Shapes {
    val c = UiPrefs.corner.toInt()
    fun shape(f: Float) = RoundedCornerShape((c * f).dp)
    return Shapes(shape(0.33f), shape(0.5f), shape(0.67f), shape(0.92f), shape(1.17f))
}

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
    onTertiary = Color(0xFF201034),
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
    surfaceContainerHighest = CardDark,
    outline = SkCardBorderStrong,
    outlineVariant = SkCardBorder,
    error = AccentRose,
    onError = NearBlack
)

@Composable
fun NaviPKTheme(
    seedColor: Color? = null,
    content: @Composable () -> Unit
) {
    val density = LocalDensity.current
    val scaled = Density(density.density, density.fontScale * UiPrefs.textScale.toFloat())
    CompositionLocalProvider(LocalDensity provides scaled) {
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
        shapes = skShapes(),
        content = content
    )
    }
}
