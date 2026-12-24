package fr.flal.navipk.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.flal.navipk.ui.components.CachedArtworkImage
import fr.flal.navipk.api.*
import fr.flal.navipk.api.youtube.YoutubeClient
import fr.flal.navipk.data.YouTubeLibraryManager
import fr.flal.navipk.player.PlayerManager
import fr.flal.navipk.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch

@Composable
fun FavoritesScreen(
    onAlbumClick: (String) -> Unit,
    onArtistClick: (String) -> Unit,
    onPlaySong: (Song, List<Song>) -> Unit
) {
    var artists by remember { mutableStateOf<List<Artist>>(emptyList()) }
    var albums by remember { mutableStateOf<List<Album>>(emptyList()) }
    var songs by remember { mutableStateOf<List<Song>>(emptyList()) }
    var heartSongs by remember { mutableStateOf<List<Song>>(emptyList()) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    val ytFavorites by YouTubeLibraryManager.favorites.collectAsState()
    var isResolvingUrls by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        try {
            val api = SubsonicClient.getApi()
            val response = api.getStarred2()
            val starred = response.subsonicResponse.starred2
            artists = starred?.artist ?: emptyList()
            albums = starred?.album ?: emptyList()
            songs = starred?.song ?: emptyList()

            // Navidrome exposes userRating on songs but has no separate
            // getRatedSongs endpoint. Use its documented empty-query search3
            // pagination to collect songs rated 5/5.
            val rated = LinkedHashMap<String, Song>()
            val pageSize = 500
            var offset = 0
            while (true) {
                val pageResponse = api.search3(
                    query = "",
                    artistCount = 0,
                    albumCount = 0,
                    songCount = pageSize,
                    songOffset = offset
                )
                val body = pageResponse.subsonicResponse
                if (body.status != "ok") {
                    throw IllegalStateException(body.error?.message ?: "Could not load heart-liked songs.")
                }
                val page = body.searchResult3?.song.orEmpty()
                page.filter { (it.userRating ?: 0) >= 5 }.forEach { rated.putIfAbsent(it.id, it) }
                if (page.size < pageSize) break
                offset += page.size
            }
            heartSongs = rated.values.toList()
        } catch (e: Exception) {
            loadError = e.localizedMessage ?: "Could not load your favorites."
        } finally {
            isLoading = false
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(NearBlack)
    ) {
        if (isLoading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = AccentBlue)
            }
        } else if (artists.isEmpty() && albums.isEmpty() && songs.isEmpty() && heartSongs.isEmpty() && ytFavorites.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    "No favorites yet",
                    fontSize = 14.sp,
                    color = TextSecondary
                )
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                if (loadError != null) {
                    item {
                        Text(loadError ?: "Could not load favorites", color = Color(0xFFFDA4AF), fontSize = 12.sp)
                    }
                }

                if (songs.isNotEmpty()) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = { onPlaySong(songs.first(), songs) },
                                colors = ButtonDefaults.buttonColors(containerColor = AccentBlueDark),
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Play All")
                            }
                            OutlinedButton(
                                onClick = { PlayerManager.shufflePlay(songs) },
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Shuffle, contentDescription = null, modifier = Modifier.size(18.dp), tint = TextPrimary)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Shuffle", color = TextPrimary)
                            }
                        }
                    }

                    item {
                        Text(
                            "Favorite Songs",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )
                    }
                    itemsIndexed(songs) { index, song ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(CardDark)
                                .border(1.dp, SkCardBorder, RoundedCornerShape(16.dp))
                        ) {
                            SongItem(
                                song = song,
                                trackNumber = index + 1,
                                onClick = { onPlaySong(song, songs) },
                                initialIsFavorite = true
                            )
                        }
                    }
                }

                if (heartSongs.isNotEmpty()) {
                    item {
                        Text(
                            "Heart-liked Songs",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = { onPlaySong(heartSongs.first(), heartSongs) },
                                colors = ButtonDefaults.buttonColors(containerColor = AccentRose.copy(alpha = 0.85f)),
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Play Hearts")
                            }
                            OutlinedButton(
                                onClick = { PlayerManager.shufflePlay(heartSongs) },
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Shuffle, contentDescription = null, modifier = Modifier.size(18.dp), tint = TextPrimary)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Shuffle", color = TextPrimary)
                            }
                        }
                    }
                    itemsIndexed(heartSongs, key = { _, item -> "heart:${item.id}" }) { index, song ->
                        Box(
                            modifier = Modifier.fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(CardDark)
                                .border(1.dp, SkCardBorder, RoundedCornerShape(16.dp))
                        ) {
                            SongItem(
                                song = song,
                                trackNumber = index + 1,
                                onClick = { onPlaySong(song, heartSongs) },
                                initialIsFavorite = true,
                                useHeartRating = true
                            )
                        }
                    }
                }

                if (albums.isNotEmpty()) {
                    item {
                        Text(
                            "Favorite Albums",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                    items(albums) { album ->
                        ListItem(
                            colors = ListItemDefaults.colors(
                                containerColor = CardDark,
                                headlineColor = TextPrimary,
                                supportingColor = TextSecondary
                            ),
                            headlineContent = {
                                Text(album.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            },
                            supportingContent = {
                                album.artist?.let { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                            },
                            leadingContent = {
                                CachedArtworkImage(
                                    imageUrl = album.coverArt?.let { SubsonicClient.getCoverArtUrl(it, 100) },
                                    cacheKey = "album-cover-" + (album.coverArt ?: album.id) + "-100",
                                    contentDescription = album.name,
                                    modifier = Modifier.size(48.dp).clip(RoundedCornerShape(10.dp))
                                )
                            },
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .border(1.dp, SkCardBorder, RoundedCornerShape(16.dp))
                                .clickable { onAlbumClick(album.id) }
                        )
                    }
                }

                if (artists.isNotEmpty()) {
                    item {
                        Text(
                            "Favorite Artists",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                    items(artists) { artist ->
                        ListItem(
                            colors = ListItemDefaults.colors(
                                containerColor = CardDark,
                                headlineColor = TextPrimary,
                                supportingColor = TextSecondary
                            ),
                            headlineContent = { Text(artist.name) },
                            supportingContent = {
                                artist.albumCount?.let { Text("$it albums") }
                            },
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .border(1.dp, SkCardBorder, RoundedCornerShape(16.dp))
                                .clickable { onArtistClick(artist.id) }
                        )
                    }
                }

                if (ytFavorites.isNotEmpty()) {
                    item {
                        Text(
                            "YouTube Favorites",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                    items(ytFavorites, key = { it.id }) { song ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(CardDark)
                                .border(1.dp, SkCardBorder, RoundedCornerShape(16.dp))
                        ) {
                            SongItem(
                                song = song,
                                trackNumber = 0,
                                showThumbnail = true,
                                onClick = {
                                    scope.launch {
                                        isResolvingUrls = true
                                        try {
                                            async(Dispatchers.IO) {
                                                try { YoutubeClient.getStreamUrl(song.youtubeId) } catch (_: Exception) {}
                                            }.await()
                                            onPlaySong(song, listOf(song))
                                        } finally {
                                            isResolvingUrls = false
                                        }
                                    }
                                },
                                initialIsFavorite = true
                            )
                        }
                    }
                }
            }

            if (isResolvingUrls) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = AccentBlue)
                }
            }
        }
    }
}
