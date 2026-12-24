package fr.flal.navipk.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.People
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
import fr.flal.navipk.api.Artist
import fr.flal.navipk.api.SubsonicClient
import fr.flal.navipk.ui.components.LibrarySection
import fr.flal.navipk.ui.components.LibrarySegmentedSwitcher
import fr.flal.navipk.ui.theme.*

@Composable
fun ArtistsScreen(
    onBack: () -> Unit,
    onArtistClick: (String) -> Unit,
    onNavigateToSongs: () -> Unit = {},
    onNavigateToAlbums: () -> Unit = {},
    onNavigateToYears: () -> Unit = {}
) {
    var artists by remember { mutableStateOf<List<Artist>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        val api = SubsonicClient.getApi()
        try {
            val response = api.getArtists()
            artists = response.subsonicResponse.artists?.index
                ?.flatMap { it.artist ?: emptyList() }
                .orEmpty()
                .distinctBy { it.id }
        } catch (e: Exception) {
            android.util.Log.w("ArtistsScreen", "getArtists failed; trying search3 artist index", e)
        }

        // Empty-query search3 artist results are unreliable across Subsonic servers.
        // Build the artist index from the paginated song catalogue instead.
        if (artists.isEmpty()) {
            try {
                val allSongs = mutableListOf<fr.flal.navipk.api.Song>()
                var offset = 0
                var hasMore = true
                while (hasMore && offset < 10000) {
                    val page = api.search3(
                        query = "",
                        artistCount = 0,
                        albumCount = 0,
                        songCount = 500,
                        songOffset = offset
                    ).subsonicResponse.searchResult3?.song.orEmpty()
                    allSongs.addAll(page)
                    offset += page.size
                    hasMore = page.size == 500
                }
                artists = allSongs.mapNotNull { song ->
                    val name = song.artist?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                    Artist(id = song.artistId?.takeIf { it.isNotBlank() } ?: "name:$name", name = name)
                }.distinctBy { it.name.lowercase() }.sortedBy { it.name.lowercase() }
            } catch (e: Exception) {
                loadError = e.localizedMessage ?: "Could not load artists from your song catalogue."
                android.util.Log.e("ArtistsScreen", "Song-catalogue artist fallback failed", e)
            }
        }
        if (artists.isEmpty() && loadError == null) {
            loadError = "Your server returned no artist entries. Check that your music files have artist metadata."
        }
        isLoading = false
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NearBlack)
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        LibrarySegmentedSwitcher(
            active = LibrarySection.ARTISTS,
            onNavigateToSongs = onNavigateToSongs,
            onNavigateToArtists = {},
            onNavigateToAlbums = onNavigateToAlbums,
            onNavigateToYears = onNavigateToYears
        )

        Spacer(modifier = Modifier.height(12.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(Brush.linearGradient(listOf(AccentBlueDark, AccentIndigo))),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.People, contentDescription = null, tint = Color.White)
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column {
                Text(
                    text = "All Artists",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
                Text(
                    text = "${artists.size} artists in library",
                    fontSize = 11.sp,
                    color = TextSecondary
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (isLoading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = AccentBlue)
            }
        } else if (artists.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(loadError ?: "No artists found", color = TextSecondary, fontSize = 13.sp)
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(artists, key = { it.id }) { artist ->
                    ListItem(
                        colors = ListItemDefaults.colors(
                            containerColor = CardDark,
                            headlineColor = TextPrimary,
                            supportingColor = TextSecondary
                        ),
                        leadingContent = {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(AccentBlue.copy(alpha = 0.15f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = artist.name.take(1).uppercase(),
                                    color = AccentBlue,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp
                                )
                            }
                        },
                        headlineContent = { Text(artist.name, fontWeight = FontWeight.SemiBold) },
                        supportingContent = {
                            artist.albumCount?.let {
                                Text(if (it == 1) "1 album" else "$it albums")
                            }
                        },
                        modifier = Modifier
                            .clip(RoundedCornerShape(22.dp))
                            .border(1.dp, SkCardBorder, RoundedCornerShape(22.dp))
                            .clickable { onArtistClick(artist.id) }
                    )
                }
            }
        }
    }
}
