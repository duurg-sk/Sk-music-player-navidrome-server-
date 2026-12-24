package fr.flal.navipk.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.flal.navipk.api.Song
import fr.flal.navipk.api.SubsonicClient
import fr.flal.navipk.player.PlayerManager
import fr.flal.navipk.ui.components.LibrarySection
import fr.flal.navipk.ui.components.LibrarySegmentedSwitcher
import fr.flal.navipk.ui.theme.*
import kotlinx.coroutines.launch

private enum class SongSortOption(val label: String) {
    TITLE_ASC("Title (A-Z)"),
    ARTIST("Artist"),
    ALBUM("Album"),
    YEAR("Newest"),
    DURATION("Duration")
}

@Composable
fun SongsScreen(
    onNavigateToArtists: () -> Unit,
    onNavigateToAlbums: () -> Unit,
    onNavigateToYears: () -> Unit,
    onPlaySong: (Song, List<Song>) -> Unit
) {
    var songs by remember { mutableStateOf<List<Song>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var sortOption by remember { mutableStateOf(SongSortOption.TITLE_ASC) }
    val scope = rememberCoroutineScope()

    fun loadSongs() {
        scope.launch {
            isLoading = true
            loadError = null
            try {
                val api = SubsonicClient.getApi()
                val allSongs = LinkedHashMap<String, Song>()
                val pageSize = 500
                var offset = 0
                while (true) {
                    // Navidrome does not implement getSongList2. Its documented
                    // full-library sync path is search3 with an empty query.
                    val response = api.search3(
                        query = "",
                        artistCount = 0,
                        albumCount = 0,
                        songCount = pageSize,
                        songOffset = offset
                    )
                    val body = response.subsonicResponse
                    if (body.status != "ok") {
                        throw IllegalStateException(body.error?.message ?: "The server could not load the song catalogue.")
                    }
                    val page = body.searchResult3?.song.orEmpty()
                    if (page.isEmpty()) break
                    val previousCount = allSongs.size
                    page.forEach { song -> allSongs.putIfAbsent(song.id, song) }
                    if (allSongs.size == previousCount || page.size < pageSize) break
                    offset += page.size
                }
                songs = allSongs.values.toList()
                if (songs.isEmpty()) loadError = "Your server returned an empty song catalogue."
            } catch (e: Exception) {
                loadError = e.localizedMessage ?: "Could not load your songs. Check your connection and try again."
            } finally {
                isLoading = false
            }
        }
    }

    LaunchedEffect(Unit) {
        loadSongs()
    }

    val displayedSongs = remember(songs, searchQuery, sortOption) {
        val q = searchQuery.trim().lowercase()
        val filtered = if (q.isEmpty()) songs else songs.filter { s ->
            s.title.lowercase().contains(q) ||
                (s.artist?.lowercase()?.contains(q) == true) ||
                (s.album?.lowercase()?.contains(q) == true) ||
                (s.genre?.lowercase()?.contains(q) == true) ||
                (s.year?.toString()?.contains(q) == true)
        }
        when (sortOption) {
            SongSortOption.TITLE_ASC -> filtered.sortedBy { it.title.lowercase() }
            SongSortOption.ARTIST -> filtered.sortedBy { (it.artist ?: "").lowercase() }
            SongSortOption.ALBUM -> filtered.sortedBy { (it.album ?: "").lowercase() }
            SongSortOption.YEAR -> filtered.sortedByDescending { it.year ?: 0 }
            SongSortOption.DURATION -> filtered.sortedByDescending { it.duration ?: 0 }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NearBlack)
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        LibrarySegmentedSwitcher(
            active = LibrarySection.SONGS,
            onNavigateToSongs = {},
            onNavigateToArtists = onNavigateToArtists,
            onNavigateToAlbums = onNavigateToAlbums,
            onNavigateToYears = onNavigateToYears
        )

        Spacer(modifier = Modifier.height(12.dp))

        // Header card
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Brush.linearGradient(listOf(AccentBlueDark, AccentIndigo))),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.MusicNote, contentDescription = null, tint = Color.White)
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = "Songs Library",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                    Text(
                        text = "${displayedSongs.size} songs in catalogue",
                        fontSize = 11.sp,
                        color = TextSecondary
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (displayedSongs.isNotEmpty()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(AccentBlueDark)
                            .clickable { onPlaySong(displayedSongs.first(), displayedSongs) }
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Icon(
                            Icons.Default.PlayArrow,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Play All", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }

                    IconButton(
                        onClick = { PlayerManager.shufflePlay(displayedSongs) },
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.White.copy(alpha = 0.06f))
                    ) {
                        Icon(Icons.Default.Shuffle, contentDescription = "Shuffle", tint = AccentBlue, modifier = Modifier.size(18.dp))
                    }
                }

                IconButton(
                    onClick = { loadSongs() },
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.White.copy(alpha = 0.06f))
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = TextSecondary, modifier = Modifier.size(18.dp))
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Search input
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Filter by title, artist, album, or year...", fontSize = 12.sp, color = TextMuted) },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(18.dp)) },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { searchQuery = "" }) {
                        Icon(Icons.Default.Clear, contentDescription = "Clear", tint = TextSecondary, modifier = Modifier.size(18.dp))
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = SurfaceVariantDark,
                unfocusedContainerColor = SurfaceVariantDark,
                focusedBorderColor = AccentBlue,
                unfocusedBorderColor = SkCardBorder,
                focusedTextColor = TextPrimary,
                unfocusedTextColor = TextPrimary
            ),
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(10.dp))

        // Sort chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SongSortOption.entries.forEach { option ->
                val selected = sortOption == option
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) AccentBlueDark else Color.White.copy(alpha = 0.06f))
                        .border(1.dp, if (selected) AccentBlue else SkCardBorder, RoundedCornerShape(10.dp))
                        .clickable { sortOption = option }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = option.label,
                        fontSize = 11.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (selected) Color.White else TextSecondary
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        when {
            isLoading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = AccentBlue)
                }
            }
            loadError != null -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(loadError ?: "Could not load songs", color = TextSecondary, fontSize = 14.sp)
                        Spacer(modifier = Modifier.height(10.dp))
                        TextButton(onClick = { loadSongs() }) {
                            Text("Try again", color = AccentBlue)
                        }
                    }
                }
            }
            displayedSongs.isEmpty() -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("No songs found", color = TextSecondary, fontSize = 14.sp)
                }
            }
            else -> {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(22.dp))
                        .background(CardDark)
                        .border(1.dp, SkCardBorder, RoundedCornerShape(22.dp))
                ) {
                    itemsIndexed(displayedSongs, key = { index, song -> "${song.id}-$index" }) { index, song ->
                        SongItem(
                            song = song,
                            trackNumber = index + 1,
                            showThumbnail = true,
                            onClick = { onPlaySong(song, displayedSongs) }
                        )
                    }
                }
            }
        }
    }
}
