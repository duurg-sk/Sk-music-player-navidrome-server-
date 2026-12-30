package fr.flal.navipk.ui.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import fr.flal.navipk.ui.components.MOTION_MS
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.saveable.rememberSaveable
import fr.flal.navipk.data.UiPrefs
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ExitToApp
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.flal.navipk.api.SubsonicClient
import fr.flal.navipk.data.PreferencesManager
import fr.flal.navipk.player.SmartAutoplayManager
import fr.flal.navipk.player.PlayerManager
import fr.flal.navipk.ui.theme.*
import kotlinx.coroutines.launch

private val pages = listOf(
    Triple("look", "Appearance", "Theme, colour, corners, text size"),
    Triple("nav", "Navigation", "Choose and order bottom tabs"),
    Triple("player", "Now Playing", "Artwork, buttons, lyrics size"),
    Triple("gestures", "Gestures", "Taps and swipes on artwork"),
    Triple("playback", "Playback", "Autoplay and queue"),
    Triple("server", "Server and storage", "Connection, downloads, cache"),
    Triple("account", "Account and about", "Sign out, version")
)

private val actions = listOf(
    "none" to "Nothing", "lyrics" to "Lyrics", "queue" to "Queue", "close" to "Close player",
    "play_pause" to "Play / pause", "next" to "Next song", "previous" to "Previous song",
    "forward" to "Forward 10 s", "rewind" to "Back 10 s", "volume_up" to "Volume up",
    "volume_down" to "Volume down", "sleep" to "Sleep timer"
)

private val onOff = listOf("on" to "On", "off" to "Off")

private val tabChoices = listOf(
    "library" to "Home", "search" to "Search", "favorites" to "Favorites", "playlists" to "Playlists",
    "downloads" to "Downloads", "albums" to "Albums", "artists" to "Artists", "songs" to "Songs"
)

/** Puts [route] at [position]; a tab already in the bar trades places instead of appearing twice. */
private fun placeTab(tabs: List<String>, position: Int, route: String): List<String> {
    val result = tabs.toMutableList()
    val other = result.indexOf(route)
    if (other >= 0) result[other] = result[position]
    result[position] = route
    return result
}

/** Grows with unused tabs or shrinks from the end, always keeping Home. */
private fun resizeTabs(tabs: List<String>, count: Int): List<String> {
    if (count >= tabs.size) {
        return tabs + tabChoices.map { it.first }.filterNot { it in tabs }.take(count - tabs.size)
    }
    val kept = tabs.take(count)
    return if ("library" in kept) kept else kept.dropLast(1) + "library"
}

@Composable
private fun Choice(title: String, options: List<Pair<String, String>>, selected: String, onSelect: (String) -> Unit) {
    SettingsGroup {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                options.forEach { (value, label) ->
                    FilterChip(selected = selected == value, onClick = { onSelect(value) }, label = { Text(label) })
                }
            }
        }
    }
}

@Composable
private fun LinkRow(title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = TextSecondary, fontSize = 12.sp)
        }
        Icon(Icons.Default.ChevronRight, contentDescription = null, tint = TextMuted)
    }
}

@Composable
fun SettingsScreen(
    preferencesManager: PreferencesManager,
    onLogout: () -> Unit,
    onOpenDownloads: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val refillStatus by SmartAutoplayManager.lastRefillSummary.collectAsState()
    val isRefilling by SmartAutoplayManager.isFetchingAutoplay.collectAsState()
    var isTestingConnection by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<String?>(null) }
    var testSuccess by remember { mutableStateOf<Boolean?>(null) }

    var autoplayEnabled by remember { mutableStateOf(preferencesManager.isAutoplayEnabled()) }
    var autoQueueAllowed by remember { mutableStateOf(preferencesManager.isAutoQueueAdditionEnabled()) }
    var saveToPlaylistEnabled by remember { mutableStateOf(preferencesManager.isSaveToPlaylistEnabled()) }
    var lyricsTextSize by remember { mutableStateOf(preferencesManager.getLyricsTextSize()) }
    var page by rememberSaveable { mutableStateOf("") }
    BackHandler(enabled = page.isNotEmpty()) { page = "" }

    AnimatedContent(
        targetState = page,
        transitionSpec = {
            val forward = targetState.isNotEmpty()
            (slideInHorizontally(tween(MOTION_MS)) { if (forward) it else -it / 4 } + fadeIn(tween(MOTION_MS)))
                .togetherWith(slideOutHorizontally(tween(MOTION_MS)) { if (forward) -it / 4 else it } + fadeOut(tween(MOTION_MS)))
        },
        label = "settingsPage"
    ) { shown ->
    Column(
        modifier = Modifier.fillMaxSize().background(NearBlack)
            .verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (shown.isNotEmpty()) {
            TextButton(onClick = { page = "" }) { Text("\u2039 All settings", color = AccentBlue) }
            Text(pages.first { it.first == shown }.second, color = TextPrimary, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        }
        when (shown) {
            "" -> SettingsGroup {
                pages.forEach { (id, title, subtitle) -> LinkRow(title, subtitle) { page = id } }
            }
            "look" -> {
                Choice("Theme", listOf("dark" to "Dark", "light" to "Light"), if (ThemeMode.isLight) "light" else "dark") {
                    preferencesManager.setThemeMode(it); ThemeMode.set(it)
                }
                Choice("Pure black (dark theme)", onOff, UiPrefs.amoled) { UiPrefs.amoled = it }
                Choice("Accent colour", AccentPalette.presets.map { it to it.replaceFirstChar(Char::uppercase) }, UiPrefs.accent) {
                    UiPrefs.accent = it; AccentPalette.apply(it)
                }
                Choice("Corners", listOf("8" to "Sharp", "16" to "Soft", "24" to "Round"), UiPrefs.corner) { UiPrefs.corner = it }
                Choice("Text size", listOf("0.9" to "Small", "1.0" to "Normal", "1.15" to "Large"), UiPrefs.textScale) { UiPrefs.textScale = it }
            }
            "nav" -> {
                val chosen = UiPrefs.tabs.split(",").filter { route -> tabChoices.any { it.first == route } }
                Text(
                    "Pick how many tabs you want, then what goes in each position, left to right. " +
                        "Picking a tab that is already in use swaps the two. To move Home, pick it in another position.",
                    color = TextSecondary,
                    fontSize = 12.sp
                )
                Choice("Number of tabs", listOf("2", "3", "4", "5").map { it to it }, chosen.size.toString()) {
                    UiPrefs.tabs = resizeTabs(chosen, it.toInt()).joinToString(",")
                }
                chosen.forEachIndexed { position, current ->
                    // Home cannot be dropped, so its position can only swap with another tab in the bar.
                    val options = if (current == "library") tabChoices.filter { it.first in chosen } else tabChoices
                    Choice("Position ${position + 1}", options, current) {
                        UiPrefs.tabs = placeTab(chosen, position, it).joinToString(",")
                    }
                }
                Choice("Tab labels", onOff, UiPrefs.tabLabels) { UiPrefs.tabLabels = it }
            }
            "player" -> {
                var shape by remember { mutableStateOf(preferencesManager.getPlayerArtworkStyle()) }
                Choice("Artwork shape", listOf("rounded" to "Rounded", "square" to "Square", "circle" to "Circle"), shape) {
                    shape = it; preferencesManager.setPlayerArtworkStyle(it)
                }
                Choice("Artwork size", listOf("0.8" to "Small", "0.9" to "Medium", "1.0" to "Large"), UiPrefs.artSize) { UiPrefs.artSize = it }
                Choice("Album name", onOff, UiPrefs.showAlbum) { UiPrefs.showAlbum = it }
                Choice("Shuffle and repeat buttons", onOff, UiPrefs.showModes) { UiPrefs.showModes = it }
                Choice("Lyrics text size", listOf("small" to "Small", "medium" to "Medium", "large" to "Large"), lyricsTextSize) {
                    lyricsTextSize = it; preferencesManager.setLyricsTextSize(it)
                }
            }
            "gestures" -> {
                Choice("Tap", actions, UiPrefs.tap) { UiPrefs.tap = it }
                Choice("Double tap", actions, UiPrefs.doubleTap) { UiPrefs.doubleTap = it }
                Choice("Long press", actions, UiPrefs.longPress) { UiPrefs.longPress = it }
                Choice("Swipe up", actions, UiPrefs.swipeUp) { UiPrefs.swipeUp = it }
                Choice("Swipe down", actions, UiPrefs.swipeDown) { UiPrefs.swipeDown = it }
                Choice("Swipe left", actions, UiPrefs.swipeLeft) { UiPrefs.swipeLeft = it }
                Choice("Swipe right", actions, UiPrefs.swipeRight) { UiPrefs.swipeRight = it }
            }
            "playback" -> {
        SettingsGroup {
            SettingsToggleRow(
                title = "Smart Autoplay",
                subtitle = "Find matching songs when your queue gets low",
                icon = Icons.Default.AutoAwesome,
                iconTint = AccentPurpleLight,
                checked = autoplayEnabled,
                onCheckedChange = {
                    autoplayEnabled = it
                    preferencesManager.setAutoplayEnabled(it)
                    SmartAutoplayManager.setAutoplayEnabled(it)
                }
            )
            SettingsRowDivider()
            Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 15.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("Autoplay activity", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            refillStatus ?: "No refill has been attempted in this session.",
                            color = TextSecondary,
                            fontSize = 12.sp,
                            lineHeight = 17.sp
                        )
                    }
                    if (isRefilling) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = AccentPurpleLight)
                    }
                }
                Spacer(Modifier.height(12.dp))
                OutlinedButton(
                    onClick = { PlayerManager.requestAutoplayRefill() },
                    enabled = !isRefilling,
                    modifier = Modifier.fillMaxWidth().height(44.dp),
                    shape = RoundedCornerShape(14.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, AccentPurpleLight.copy(alpha = 0.55f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = AccentPurpleLight)
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (isRefilling) "Finding tracks…" else "Run autoplay now")
                }
            }
            SettingsRowDivider()
            SettingsToggleRow(
                title = "Automatic queue additions",
                subtitle = "Append recommended tracks before the queue ends",
                icon = Icons.Default.QueueMusic,
                iconTint = AccentBlue,
                checked = autoQueueAllowed,
                onCheckedChange = {
                    autoQueueAllowed = it
                    preferencesManager.setAutoQueueAdditionEnabled(it)
                    SmartAutoplayManager.setAutoQueueAdditionsAllowed(it)
                }
            )
            SettingsRowDivider()
            SettingsToggleRow(
                title = "Save recommendations to playlist",
                subtitle = "Save batches to a Navidrome recommendation playlist",
                icon = Icons.Default.PlaylistAdd,
                iconTint = AccentEmerald,
                checked = saveToPlaylistEnabled,
                onCheckedChange = {
                    saveToPlaylistEnabled = it
                    preferencesManager.setSaveToPlaylistEnabled(it)
                    SmartAutoplayManager.setSaveToPlaylistEnabled(it)
                }
            )
        }

            }
            "server" -> {
        SettingsGroup {
            Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(44.dp).clip(RoundedCornerShape(15.dp)).background(AccentBlue.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.LibraryMusic, contentDescription = null, tint = AccentBlue, modifier = Modifier.size(23.dp))
                    }
                    Spacer(Modifier.width(13.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("sk Music Cloud Server", color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Text("Connected as ${preferencesManager.getUsername()}", color = TextSecondary, fontSize = 12.sp)
                    }
                    Icon(Icons.Default.CheckCircle, contentDescription = "Configured", tint = AccentEmerald, modifier = Modifier.size(19.dp))
                }
                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = {
                        isTestingConnection = true
                        testResult = null
                        scope.launch {
                            val start = System.currentTimeMillis()
                            try {
                                val res = SubsonicClient.getApi().ping()
                                val elapsed = System.currentTimeMillis() - start
                                if (res.subsonicResponse.status == "ok") {
                                    testSuccess = true
                                    testResult = "Connected · ${elapsed} ms · Subsonic v${res.subsonicResponse.version}"
                                } else {
                                    testSuccess = false
                                    testResult = "Server error: ${res.subsonicResponse.error?.message}"
                                }
                            } catch (e: Exception) {
                                testSuccess = false
                                val detail = e.localizedMessage ?: "Unknown error"
                                testResult = "Connection failed: $detail"
                            } finally {
                                isTestingConnection = false
                            }
                        }
                    },
                    enabled = !isTestingConnection,
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = AccentBlue, contentColor = NearBlack)
                ) {
                    if (isTestingConnection) {
                        CircularProgressIndicator(Modifier.size(17.dp), strokeWidth = 2.dp, color = NearBlack)
                        Spacer(Modifier.width(9.dp))
                    } else {
                        Icon(Icons.Default.Wifi, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(9.dp))
                    }
                    Text(if (isTestingConnection) "Checking server…" else "Test connection", fontWeight = FontWeight.SemiBold)
                }
                if (testResult != null) {
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.size(7.dp).clip(CircleShape).background(if (testSuccess == true) AccentEmerald else AccentRose))
                        Text(testResult!!, color = if (testSuccess == true) AccentEmerald else AccentRose, fontSize = 12.sp)
                    }
                }
            }
        }

                SmartStorageSection(preferencesManager, onOpenDownloads)
            }
            "account" -> {
                SettingsGroup { LinkRow("Sign out", "Disconnect this account", onLogout) }
                Text("Version ${fr.flal.navipk.BuildConfig.VERSION_NAME} (${fr.flal.navipk.BuildConfig.VERSION_CODE})", color = TextSecondary, fontSize = 12.sp)
            }
        }
    }
    }
}

@Composable
internal fun SettingsSectionTitle(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
        Box(
            Modifier.size(38.dp).clip(RoundedCornerShape(13.dp)).background(accent.copy(alpha = 0.13f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(19.dp))
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, color = accent, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.25.sp)
            Text(subtitle, color = TextSecondary, fontSize = 12.sp)
        }
    }
}

@Composable
internal fun SettingsGroup(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(UiPrefs.corner.toInt().dp))
            .background(SurfaceDark)
            .border(1.dp, SkCardBorder, RoundedCornerShape(UiPrefs.corner.toInt().dp)),
        content = content
    )
}

@Composable
internal fun SettingsRowDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = 72.dp, end = 18.dp),
        color = SkCardBorder,
        thickness = 1.dp
    )
}

@Composable
internal fun SettingsToggleRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    iconTint: Color,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(42.dp).clip(RoundedCornerShape(14.dp)).background(iconTint.copy(alpha = 0.13f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(13.dp))
        Column(Modifier.weight(1f).padding(end = 8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = TextSecondary, fontSize = 12.sp, lineHeight = 17.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = NearBlack,
                checkedTrackColor = AccentBlue,
                checkedBorderColor = AccentBlue,
                uncheckedThumbColor = TextSecondary,
                uncheckedTrackColor = CardDark,
                uncheckedBorderColor = SkCardBorderStrong
            )
        )
    }
}
