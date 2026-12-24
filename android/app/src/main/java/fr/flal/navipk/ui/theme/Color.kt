package fr.flal.navipk.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.mutableStateOf

// Modern nocturnal palette: deep graphite with a vivid lime signature accent.
val NearBlack = Color(0xFF090D0B)
val SkNavBg = Color(0xFF0D130F)
val SurfaceDark = Color(0xFF121A15)
val SurfaceVariantDark = Color(0xFF17211A)
val CardDark = Color(0xFF1C2820)
val SkCardBorder = Color(0x1FFFFFFF)
val SkCardBorderStrong = Color(0x30FFFFFF)

// Brand and semantic accents.
private val accentBlueState = mutableStateOf(Color(0xFFC4F078))
private val accentBlueDarkState = mutableStateOf(Color(0xFF477A43))
val AccentBlue: Color get() = accentBlueState.value
val AccentBlueDark: Color get() = accentBlueDarkState.value

object AccentPalette {
    val presets = listOf("lime", "blue", "violet", "rose")
    fun apply(preset: String) {
        val colors = when (preset) {
            "blue" -> Color(0xFF79B8FF) to Color(0xFF285F99)
            "violet" -> Color(0xFFB6A8FF) to Color(0xFF6652A8)
            "rose" -> Color(0xFFFF9FB2) to Color(0xFFA84562)
            else -> Color(0xFFC4F078) to Color(0xFF477A43)
        }
        accentBlueState.value = colors.first
        accentBlueDarkState.value = colors.second
    }
}
val AccentIndigo = Color(0xFF8FCB82)     // fresh mint
val AccentPurple = Color(0xFF9B8CFF)
val AccentPurpleLight = Color(0xFFB6A8FF)
val AccentEmerald = Color(0xFF58D6A0)
val AccentAmber = Color(0xFFFFC36B)
val AccentRose = Color(0xFFFF7894)

// Curated mix surfaces.
val MixCardStart = Color(0xFF1C2A20)
val MixCardEnd = Color(0xFF17201C)

// Text hierarchy.
val TextPrimary = Color(0xFFF4F7F1)
val TextSecondary = Color(0xFFB1BDB3)
val TextMuted = Color(0xFF7E8B81)

// Full-player overlay palette.
val PlayerOverlay = Color(0xE6090D0B)
val OnPlayerPrimary = Color(0xFFF7FAF3)
val OnPlayerSecondary = Color(0xC8E5EDE2)
val OnPlayerTertiary = Color(0x85D1DCD2)
