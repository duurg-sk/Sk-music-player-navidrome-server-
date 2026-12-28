package fr.flal.navipk.ui.settings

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
    var accentPreset by remember { mutableStateOf(preferencesManager.getAccentPreset()) }
    var lyricsTextSize by remember { mutableStateOf(preferencesManager.getLyricsTextSize()) }
    var artworkTapAction by remember { mutableStateOf(preferencesManager.getArtworkTapAction()) }
    var artworkStyle by remember { mutableStateOf(preferencesManager.getPlayerArtworkStyle()) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NearBlack)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp)
            .padding(top = 10.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                "Your listening setup",
                color = TextPrimary,
                fontSize = 25.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.6).sp
            )
            Text(
                "Manage your music server and playback experience.",
                color = TextSecondary,
                fontSize = 13.sp
            )
        }

        SettingsSectionTitle(
            title = "MUSIC SERVER",
            subtitle = "Your connected library",
            icon = Icons.Default.Cloud,
            accent = AccentBlue
        )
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

        SettingsSectionTitle(
            title = "PLAYBACK EXPERIENCE",
            subtitle = "Keep the music flowing",
            icon = Icons.Default.AutoAwesome,
            accent = AccentPurpleLight
        )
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

        SettingsSectionTitle(
            title = "APPEARANCE",
            subtitle = "Theme, artwork and lyrics",
            icon = Icons.Default.AutoAwesome,
            accent = AccentBlue
        )
        SettingsGroup {
            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Appearance", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("dark", "light").forEach { mode ->
                        FilterChip(
                            selected = ThemeMode.isLight == (mode == "light"),
                            onClick = {
                                preferencesManager.setThemeMode(mode)
                                ThemeMode.set(mode)
                            },
                            label = { Text(mode.replaceFirstChar { it.uppercase() }) }
                        )
                    }
                }
                HorizontalDivider(color = SkCardBorder)
                Text("Accent colour", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                ) {
                    listOf(
                        "lime" to Color(0xFFC4F078),
                        "blue" to Color(0xFF79B8FF),
                        "violet" to Color(0xFFB6A8FF),
                        "rose" to Color(0xFFFF9FB2)
                    ).forEach { (preset, color) ->
                        FilterChip(
                            selected = accentPreset == preset,
                            onClick = {
                                accentPreset = preset
                                preferencesManager.setAccentPreset(preset)
                                AccentPalette.apply(preset)
                            },
                            label = { Text(preset.replaceFirstChar { it.uppercase() }) },
                            leadingIcon = {
                                Box(Modifier.size(10.dp).clip(CircleShape).background(color))
                            }
                        )
                    }
                }
                Text(
                    "The accent is applied across the player controls and Material components.",
                    color = TextSecondary,
                    fontSize = 12.sp
                )
            }
        }
        SettingsGroup {
            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Player display", color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Text("Lyrics text size", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("small", "medium", "large").forEach { size ->
                        FilterChip(
                            selected = lyricsTextSize == size,
                            onClick = {
                                lyricsTextSize = size
                                preferencesManager.setLyricsTextSize(size)
                            },
                            label = { Text(size.replaceFirstChar { it.uppercase() }) }
                        )
                    }
                }
                HorizontalDivider(color = SkCardBorder)
                Text("Album artwork shape", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("rounded", "square", "circle").forEach { style ->
                        FilterChip(
                            selected = artworkStyle == style,
                            onClick = {
                                artworkStyle = style
                                preferencesManager.setPlayerArtworkStyle(style)
                            },
                            label = { Text(style.replaceFirstChar { it.uppercase() }) }
                        )
                    }
                }
                HorizontalDivider(color = SkCardBorder)
                Text("Tap album art", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Text("Choose what happens when you tap the artwork in Now Playing.", color = TextSecondary, fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("lyrics" to "Show lyrics", "none" to "Do nothing").forEach { (action, label) ->
                        FilterChip(
                            selected = artworkTapAction == action,
                            onClick = {
                                artworkTapAction = action
                                preferencesManager.setArtworkTapAction(action)
                            },
                            label = { Text(label) }
                        )
                    }
                }
            }
        }

        SmartStorageSection(preferencesManager, onOpenDownloads)

        SettingsSectionTitle(
            title = "ACCOUNT",
            subtitle = "Manage this device session",
            icon = Icons.Default.ExitToApp,
            accent = AccentRose
        )
        SettingsGroup {
            Row(
                modifier = Modifier.fillMaxWidth().clickable(onClick = onLogout).padding(horizontal = 18.dp, vertical = 17.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier.size(42.dp).clip(RoundedCornerShape(14.dp)).background(AccentRose.copy(alpha = 0.13f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.ExitToApp, contentDescription = null, tint = AccentRose)
                }
                Spacer(Modifier.width(13.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("Sign out", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Text("Disconnect this account from NaviPK", color = TextSecondary, fontSize = 12.sp)
                }
                Icon(Icons.Default.ChevronRight, contentDescription = null, tint = TextMuted)
            }
        }

        Text(
            "NaviPK  ·  Powered by Navidrome and YouTube Music Autoplay",
            fontSize = 11.sp,
            color = TextMuted,
            modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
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
            .clip(RoundedCornerShape(24.dp))
            .background(SurfaceDark)
            .border(1.dp, SkCardBorder, RoundedCornerShape(24.dp)),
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
