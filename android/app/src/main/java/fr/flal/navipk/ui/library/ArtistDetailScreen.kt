package fr.flal.navipk.ui.library

import fr.flal.navipk.ui.components.appear
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.flal.navipk.api.Album
import fr.flal.navipk.api.Song
import fr.flal.navipk.api.SubsonicClient
import fr.flal.navipk.player.PlayerManager
import fr.flal.navipk.ui.components.SkTopBar
import fr.flal.navipk.ui.theme.*
import kotlinx.coroutines.launch

@Composable
fun ArtistDetailScreen(
    artistId: String,
    onBack: () -> Unit,
    onAlbumClick: (String) -> Unit
) {
    var artistName by remember { mutableStateOf("Artist") }
    var albums by remember { mutableStateOf<List<Album>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(artistId) {
        try {
            val api = SubsonicClient.getApi()
            if (artistId.startsWith("name:")) {
                artistName = artistId.removePrefix("name:")
                albums = api.search3(
                    query = artistName,
                    artistCount = 0,
                    albumCount = 500,
                    songCount = 0
                ).subsonicResponse.searchResult3?.album.orEmpty()
                    .filter { it.artist.equals(artistName, ignoreCase = true) }
            } else {
                val response = api.getArtist(artistId)
                response.subsonicResponse.artist?.let {
                    artistName = it.name
                    albums = it.album ?: emptyList()
                }
            }
        } catch (e: Exception) {
            android.util.Log.e("ArtistDetailScreen", "Could not load artist $artistId", e)
        } finally {
            isLoading = false
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NearBlack)
    ) {
        SkTopBar(
            title = artistName,
            showBack = true,
            onBack = onBack
        )

        if (isLoading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = AccentBlue)
            }
        } else {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${albums.size} albums",
                        fontSize = 13.sp,
                        color = TextSecondary
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(22.dp))
                            .background(AccentBlueDark)
                            .border(1.dp, AccentBlue, RoundedCornerShape(22.dp))
                            .clickable {
                                scope.launch {
                                    try {
                                        val allSongs = mutableListOf<Song>()
                                        for (album in albums) {
                                            val resp = SubsonicClient.getApi().getAlbum(album.id)
                                            resp.subsonicResponse.album?.song?.let { allSongs.addAll(it) }
                                        }
                                        PlayerManager.shufflePlay(allSongs)
                                    } catch (_: Exception) {}
                                }
                            }
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Icon(
                            Icons.Default.Shuffle,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Shuffle Artist", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                    }
                }

                LazyVerticalGrid(
                    columns = GridCells.Adaptive(150.dp),
                    contentPadding = PaddingValues(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize().appear()
                ) {
                    items(albums) { album ->
                        AlbumCard(album = album, onClick = { onAlbumClick(album.id) })
                    }
                }
            }
        }
    }
}
