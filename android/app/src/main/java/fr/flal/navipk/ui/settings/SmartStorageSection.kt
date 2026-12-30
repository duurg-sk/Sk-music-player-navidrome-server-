package fr.flal.navipk.ui.settings

import android.content.Context
import android.os.StatFs
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.flal.navipk.data.Artwork
import fr.flal.navipk.data.CacheManager
import fr.flal.navipk.data.MusicLibrary
import fr.flal.navipk.data.PreferencesManager
import fr.flal.navipk.data.SmartWork
import fr.flal.navipk.player.StreamCache
import fr.flal.navipk.ui.library.formatSize
import fr.flal.navipk.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class Usage(
    val metadata: Long = 0, val artwork: Long = 0, val lyrics: Long = 0, val audio: Long = 0,
    val downloads: Long = 0, val total: Long = 0, val free: Long = 0, val songs: Int = 0, val lyricSongs: Int = 0
)

private fun measure(context: Context): Usage = Usage(
    metadata = MusicLibrary.metadataBytes(),
    artwork = Artwork.sizeBytes(context),
    lyrics = MusicLibrary.lyricsBytes(),
    audio = StreamCache.sizeBytes(),
    downloads = CacheManager.getCacheSizeBytes(),
    total = context.dataDir.walkBottomUp().filter { it.isFile }.sumOf { it.length() },
    free = StatFs(context.filesDir.path).availableBytes,
    songs = MusicLibrary.songCount(),
    lyricSongs = MusicLibrary.lyricsCount()
)

private class Confirmation(val title: String, val message: String, val action: suspend () -> Unit)

private fun sizeLabel(mb: Int) = if (mb >= 1024) "${mb / 1024} GB" else "$mb MB"

@Composable
fun SmartStorageSection(preferences: PreferencesManager, onOpenDownloads: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var refresh by remember { mutableIntStateOf(0) }
    var usage by remember { mutableStateOf(Usage()) }
    var confirmation by remember { mutableStateOf<Confirmation?>(null) }
    val lyricsRevision by MusicLibrary.revision.collectAsState()
    val downloadedIds by CacheManager.cachedSongIds.collectAsState()

    var audioEnabled by remember { mutableStateOf(preferences.isAudioCacheEnabled()) }
    var audioMb by remember { mutableIntStateOf(preferences.getAudioCacheMb()) }
    var artworkMb by remember { mutableIntStateOf(preferences.getArtworkCacheMb()) }
    var autoCleanup by remember { mutableStateOf(preferences.isAutoCleanupEnabled()) }
    var smart by remember { mutableStateOf(preferences.isSmartDownloadsEnabled()) }
    var smartMb by remember { mutableIntStateOf(preferences.getSmartMaxMb()) }
    var smartSongs by remember { mutableIntStateOf(preferences.getSmartMaxSongs()) }
    var minPlays by remember { mutableIntStateOf(preferences.getSmartMinPlays()) }
    var wifiOnly by remember { mutableStateOf(preferences.isSmartWifiOnly()) }
    var recent by remember { mutableStateOf(preferences.isSmartRecentEnabled()) }
    var frequent by remember { mutableStateOf(preferences.isSmartFrequentEnabled()) }
    var smartCleanup by remember { mutableStateOf(preferences.isSmartCleanupEnabled()) }
    var indexRequested by remember { mutableStateOf(false) }

    LaunchedEffect(refresh, lyricsRevision, downloadedIds) {
        delay(300) // lyrics indexing reports many changes in a row
        usage = withContext(Dispatchers.IO) { runCatching { measure(context) }.getOrDefault(usage) }
    }

    fun reschedule() = SmartWork.schedule(context, preferences)

    confirmation?.let { pending ->
        AlertDialog(
            containerColor = CardDark,
            onDismissRequest = { confirmation = null },
            title = { Text(pending.title, color = TextPrimary) },
            text = { Text(pending.message, color = TextSecondary) },
            confirmButton = {
                TextButton(onClick = {
                    confirmation = null
                    scope.launch {
                        pending.action()
                        refresh++
                    }
                }) { Text("Delete", color = AccentRose) }
            },
            dismissButton = {
                TextButton(onClick = { confirmation = null }) { Text("Cancel", color = TextSecondary) }
            }
        )
    }

    SettingsSectionTitle(
        title = "SMART STORAGE",
        subtitle = "What is saved on this device",
        icon = Icons.Default.Storage,
        accent = AccentEmerald
    )
    SettingsGroup {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("App storage: ${formatSize(usage.total)}", color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text("${formatSize(usage.free)} free on this device", color = TextSecondary, fontSize = 12.sp)
            val parts = listOf(
                usage.metadata to AccentBlue, usage.artwork to AccentPurpleLight, usage.lyrics to AccentAmber,
                usage.audio to AccentRose, usage.downloads to AccentEmerald
            )
            Row(Modifier.fillMaxWidth().height(9.dp).clip(RoundedCornerShape(5.dp)).background(CardDark)) {
                parts.filter { it.first > 0 }.forEach { (bytes, color) ->
                    // A minimum weight keeps very small categories visible.
                    val total = parts.sumOf { it.first }.coerceAtLeast(1)
                    Box(Modifier.weight((bytes.toFloat() / total).coerceAtLeast(0.01f)).fillMaxHeight().background(color))
                }
            }
            UsageRow("Metadata · ${usage.songs} songs", usage.metadata, AccentBlue) {
                confirmation = Confirmation(
                    "Clear metadata cache?",
                    "The saved song list is deleted and fetched again from your server when needed. Music and playlists are not affected."
                ) { MusicLibrary.clearMetadata() }
            }
            UsageRow("Artwork", usage.artwork, AccentPurpleLight) {
                confirmation = Confirmation(
                    "Clear artwork cache?",
                    "Saved cover images are deleted and downloaded again as you browse."
                ) { withContext(Dispatchers.IO) { Artwork.clear(context) } }
            }
            UsageRow("Lyrics · ${usage.lyricSongs} songs", usage.lyrics, AccentAmber) {
                confirmation = Confirmation(
                    "Clear lyrics cache?",
                    "All saved lyrics are deleted. Lyrics search finds nothing until they are fetched again."
                ) { MusicLibrary.clearLyrics() }
            }
            UsageRow("Temporary audio", usage.audio, AccentRose) {
                confirmation = Confirmation(
                    "Clear temporary audio?",
                    "Recently streamed audio is deleted, except the current track. Your downloads are not affected."
                ) { withContext(Dispatchers.IO) { StreamCache.clear() } }
            }
            UsageRow("Offline downloads", usage.downloads, AccentEmerald, onClear = null)
            TextButton(onClick = { SmartWork.indexLyrics(context, userRequested = true); indexRequested = true }) {
                Text(if (indexRequested) "Indexing lyrics in the background" else "Index lyrics for search", color = AccentBlue)
            }
            Text(
                "Lyrics from your server are indexed automatically in the background. Lyrics search covers saved lyrics.",
                color = TextSecondary, fontSize = 12.sp
            )
        }
        SettingsRowDivider()
        SettingsToggleRow(
            title = "Temporary audio cache",
            subtitle = "Reuse recently streamed audio instead of downloading it again",
            icon = Icons.Default.Repeat,
            iconTint = AccentRose,
            checked = audioEnabled,
            onCheckedChange = {
                audioEnabled = it
                preferences.setAudioCacheEnabled(it)
                StreamCache.setEnabled(it)
            }
        )
        Choices("Audio cache limit", listOf(256, 512, 1024, 2048), audioMb, ::sizeLabel) {
            audioMb = it
            preferences.setAudioCacheMb(it)
            scope.launch(Dispatchers.IO) {
                StreamCache.setMaxMb(it)
                withContext(Dispatchers.Main) { refresh++ }
            }
        }
        Choices("Artwork cache limit (after restart)", listOf(128, 256, 512), artworkMb, ::sizeLabel) {
            artworkMb = it
            preferences.setArtworkCacheMb(it)
        }
        SettingsToggleRow(
            title = "Automatic cache cleanup",
            subtitle = "Remove streamed audio unused for 30 days when the app starts",
            icon = Icons.Default.DeleteSweep,
            iconTint = AccentBlue,
            checked = autoCleanup,
            onCheckedChange = { autoCleanup = it; preferences.setAutoCleanupEnabled(it) }
        )
    }

    SettingsSectionTitle(
        title = "SMART DOWNLOADS",
        subtitle = "Keep your favourites available offline",
        icon = Icons.Default.Download,
        accent = AccentEmerald
    )
    SettingsGroup {
        SettingsToggleRow(
            title = "Smart Downloads",
            subtitle = "Download the songs you play often. Your own downloads are never removed",
            icon = Icons.Default.AutoAwesome,
            iconTint = AccentEmerald,
            checked = smart,
            onCheckedChange = { smart = it; preferences.setSmartDownloadsEnabled(it); reschedule() }
        )
        if (smart) {
            Choices("Storage for smart downloads", listOf(512, 1024, 2048, 5120, 10240), smartMb, ::sizeLabel) {
                smartMb = it; preferences.setSmartMaxMb(it); reschedule()
            }
            Choices("Maximum songs", listOf(50, 100, 200, 500), smartSongs, Int::toString) {
                smartSongs = it; preferences.setSmartMaxSongs(it); reschedule()
            }
            SettingsToggleRow("Wi-Fi only", "Wait for an unmetered connection", Icons.Default.Wifi, AccentBlue, wifiOnly) {
                wifiOnly = it; preferences.setSmartWifiOnly(it); reschedule()
            }
            SettingsToggleRow("Recently played", "Songs played twice or more in the last week", Icons.Default.History, AccentPurpleLight, recent) {
                recent = it; preferences.setSmartRecentEnabled(it); reschedule()
            }
            SettingsToggleRow("Frequently played", "Songs that reach the play count below", Icons.Default.Repeat, AccentAmber, frequent) {
                frequent = it; preferences.setSmartFrequentEnabled(it); reschedule()
            }
            Choices("Minimum plays", listOf(3, 5, 10, 20), minPlays, Int::toString) {
                minPlays = it; preferences.setSmartMinPlays(it); reschedule()
            }
            SettingsToggleRow(
                "Automatic cleanup", "Replace less played smart downloads when space is needed",
                Icons.Default.DeleteSweep, AccentRose, smartCleanup
            ) { smartCleanup = it; preferences.setSmartCleanupEnabled(it); reschedule() }
        }
        SettingsRowDivider()
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onOpenDownloads).padding(horizontal = 18.dp, vertical = 17.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("Manage downloads", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Text("Progress, pause, retry and removal", color = TextSecondary, fontSize = 12.sp)
            }
            Icon(Icons.Default.ChevronRight, contentDescription = null, tint = TextMuted)
        }
    }
}

@Composable
private fun UsageRow(label: String, bytes: Long, color: Color, onClear: (() -> Unit)?) {
    Row(Modifier.fillMaxWidth().heightIn(min = 36.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(9.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(9.dp))
        Text(label, color = TextPrimary, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Text(formatSize(bytes), color = TextSecondary, fontSize = 12.sp)
        if (onClear != null) {
            TextButton(onClick = onClear) { Text("Clear", color = AccentRose, fontSize = 12.sp) }
        } else Spacer(Modifier.width(64.dp))
    }
}

@Composable
private fun Choices(title: String, options: List<Int>, selected: Int, label: (Int) -> String, onSelect: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp)) {
        Text(title, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { option ->
                FilterChip(selected = selected == option, onClick = { onSelect(option) }, label = { Text(label(option)) })
            }
        }
    }
}
