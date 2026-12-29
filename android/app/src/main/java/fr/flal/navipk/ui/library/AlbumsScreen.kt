package fr.flal.navipk.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.DiscFull
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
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
import fr.flal.navipk.api.Album
import fr.flal.navipk.api.SubsonicClient
import fr.flal.navipk.ui.components.LibrarySection
import fr.flal.navipk.ui.components.LibrarySegmentedSwitcher
import fr.flal.navipk.ui.theme.*
import kotlinx.coroutines.launch

private enum class AlbumSortOption(val label: String) {
    NAME_ASC("A - Z"),
    YEAR_DESC("Newest"),
    ARTIST("Artist"),
    SONG_COUNT("Most Tracks")
}

@Composable
fun AlbumsScreen(
    onAlbumClick: (String) -> Unit,
    onNavigateToSongs: () -> Unit,
    onNavigateToArtists: () -> Unit,
    onNavigateToYears: () -> Unit
) {
    var albums by remember { mutableStateOf<List<Album>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var searchQuery by remember { mutableStateOf("") }
    var sortOption by remember { mutableStateOf(AlbumSortOption.NAME_ASC) }
    val scope = rememberCoroutineScope()

    fun loadAlbums() {
        scope.launch {
            isLoading = true
            try {
                val res = SubsonicClient.getApi().getAlbumList2(type = "alphabeticalByName", size = 500, offset = 0)
                albums = res.subsonicResponse.albumList2?.album.orEmpty()
            } catch (_: Exception) {
            } finally {
                isLoading = false
            }
        }
    }

    LaunchedEffect(Unit) {
        loadAlbums()
    }

    val displayedAlbums = remember(albums, searchQuery, sortOption) {
        val q = searchQuery.trim().lowercase()
        val filtered = if (q.isEmpty()) albums else albums.filter { a ->
            a.name.lowercase().contains(q) ||
                (a.artist?.lowercase()?.contains(q) == true) ||
                (a.year?.toString()?.contains(q) == true)
        }
        when (sortOption) {
            AlbumSortOption.NAME_ASC -> filtered.sortedBy { it.name.lowercase() }
            AlbumSortOption.YEAR_DESC -> filtered.sortedByDescending { it.year ?: 0 }
            AlbumSortOption.ARTIST -> filtered.sortedBy { (it.artist ?: "").lowercase() }
            AlbumSortOption.SONG_COUNT -> filtered.sortedByDescending { it.songCount ?: 0 }
        }
    }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(150.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        modifier = Modifier.fillMaxSize().background(NearBlack)
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(Modifier.fillMaxWidth()) {
        LibrarySegmentedSwitcher(
            active = LibrarySection.ALBUMS,
            onNavigateToSongs = onNavigateToSongs,
            onNavigateToArtists = onNavigateToArtists,
            onNavigateToAlbums = {},
            onNavigateToYears = onNavigateToYears
        )

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(Brush.linearGradient(listOf(AccentIndigo, AccentPurple))),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.DiscFull, contentDescription = null, tint = Color.White)
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = "All Albums",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                    Text(
                        text = "${displayedAlbums.size} albums in collection",
                        fontSize = 11.sp,
                        color = TextSecondary
                    )
                }
            }

            IconButton(
                onClick = { loadAlbums() },
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(TextPrimary.copy(alpha = 0.06f))
            ) {
                Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = TextSecondary, modifier = Modifier.size(18.dp))
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Search albums by title, artist, or year...", fontSize = 12.sp, color = TextMuted) },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(18.dp)) },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { searchQuery = "" }) {
                        Icon(Icons.Default.Clear, contentDescription = "Clear", tint = TextSecondary, modifier = Modifier.size(18.dp))
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(22.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = SurfaceVariantDark,
                unfocusedContainerColor = SurfaceVariantDark,
                focusedBorderColor = AccentIndigo,
                unfocusedBorderColor = SkCardBorder,
                focusedTextColor = TextPrimary,
                unfocusedTextColor = TextPrimary
            ),
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AlbumSortOption.entries.forEach { option ->
                val selected = sortOption == option
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) AccentIndigo else TextPrimary.copy(alpha = 0.06f))
                        .border(1.dp, if (selected) AccentIndigo else SkCardBorder, RoundedCornerShape(10.dp))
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

        Spacer(modifier = Modifier.height(12.dp))

            }
        }
        when {
            isLoading -> {
                item(span = { GridItemSpan(maxLineSpan) }) { Box(modifier = Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = AccentIndigo)
                } }
            }
            displayedAlbums.isEmpty() -> {
                item(span = { GridItemSpan(maxLineSpan) }) { Box(modifier = Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) {
                    Text("No albums found", color = TextSecondary, fontSize = 14.sp)
                } }
            }
            else -> {
                items(displayedAlbums, key = { it.id }) { album ->
                    AlbumCard(album = album, onClick = { onAlbumClick(album.id) }, modifier = Modifier.animateItem())
                }
            }
        }
    }
}
