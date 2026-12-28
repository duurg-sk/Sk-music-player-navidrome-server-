package fr.flal.navipk.ui.theme

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

object ThemeMode {
    var isLight by mutableStateOf(false)
        private set
    fun set(mode: String) { isLight = mode == "light" }
}

private fun tone(dark: Long, light: Long): Color =
    Color(if (ThemeMode.isLight) light else dark)

val NearBlack get() = tone(0xFF100B1B, 0xFFF2EDF9)
val SkNavBg get() = tone(0xFF171020, 0xFFEEE6F7)
val SurfaceDark get() = tone(0xFF1C1429, 0xFFFFFBFF)
val SurfaceVariantDark get() = tone(0xFF251A35, 0xFFE9DFF6)
val CardDark get() = tone(0xFF30213F, 0xFFE5D9F3)
val SkCardBorder get() = tone(0x1FFFFFFF, 0x24281739)
val SkCardBorderStrong get() = tone(0x30FFFFFF, 0x40281739)
val TextPrimary get() = tone(0xFFF6F0FF, 0xFF281739)
val TextSecondary get() = tone(0xFFBEB0D0, 0xFF665378)
val TextMuted get() = tone(0xFF9485A6, 0xFF756487)

private var accent by mutableStateOf(Color(0xFFB696FF))
private var accentDark by mutableStateOf(Color(0xFF6652A8))
val AccentBlue get() = if (ThemeMode.isLight) lerp(accent, Color(0xFF30115C), 0.60f) else accent
val AccentBlueDark get() = accentDark

object AccentPalette {
    val presets = listOf("lime", "blue", "violet", "rose")
    fun apply(preset: String) {
        val colors = when (preset) {
            "blue" -> Color(0xFF79B8FF) to Color(0xFF285F99)
            "lime" -> Color(0xFFC4F078) to Color(0xFF477A43)
            "rose" -> Color(0xFFFF9FB2) to Color(0xFFA84562)
            else -> Color(0xFFB696FF) to Color(0xFF6652A8)
        }
        accent = colors.first
        accentDark = colors.second
    }
}
val AccentIndigo get() = tone(0xFF9E8BEB, 0xFF59429E)
val AccentPurple = Color(0xFF9B72F4)
val AccentPurpleLight get() = tone(0xFFC5A7FF, 0xFF6742A8)
val AccentEmerald = Color(0xFF58D6A0)
val AccentAmber = Color(0xFFFFC36B)
val AccentRose = Color(0xFFFF7894)
val MixCardStart get() = tone(0xFF302044, 0xFFE8DDF8)
val MixCardEnd get() = tone(0xFF1D152D, 0xFFF4EDFC)
val PlayerOverlay get() = tone(0xB3100B1B, 0xE6F2EDF9)
val OnPlayerPrimary get() = TextPrimary
val OnPlayerSecondary get() = TextSecondary
val OnPlayerTertiary get() = TextMuted
