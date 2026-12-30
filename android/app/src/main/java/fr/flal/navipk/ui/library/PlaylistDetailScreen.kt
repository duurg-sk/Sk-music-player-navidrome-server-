package fr.flal.navipk.ui.library

import fr.flal.navipk.ui.components.appear
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import fr.flal.navipk.api.Song
import fr.flal.navipk.api.SubsonicClient
import fr.flal.navipk.api.isYoutube
import fr.flal.navipk.api.youtubeId
import fr.flal.navipk.api.youtube.YoutubeClient
import fr.flal.navipk.data.CacheManager
import fr.flal.navipk.data.YouTubeLibraryManager
import fr.flal.navipk.player.PlayerManager
import fr.flal.navipk.ui.components.SkTopBar
import fr.flal.navipk.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch

@Composable
fun PlaylistDetailScreen(
    playlistId: String,
    onBack: () -> Unit,
    onPlaySong: (Song, List<Song>) -> Unit
) {
    val isYtPlaylist = playlistId.startsWith("ytpl:")
    var playlistName by remember { mutableStateOf("Playlist") }
    var songs by remember { mutableStateOf<List<Song>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var isResolvingUrls by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val cachedIds by CacheManager.cachedSongIds.collectAsState()

    LaunchedEffect(playlistId) {
        if (isYtPlaylist) {
            val pl = YouTubeLibraryManager.getPlaylist(playlistId)
            if (pl != null) {
                playlistName = pl.name
                songs = pl.songs
            }
            isLoading = false
        } else {
            try {
                val response = SubsonicClient.getApi().getPlaylist(playlistId)
                response.subsonicResponse.playlist?.let {
                    playlistName = it.name
                    songs = it.entry ?: emptyList()
                }
            } catch (_: Exception) {
            } finally {
                isLoading = false
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NearBlack)
    ) {
        SkTopBar(
            title = playlistName,
            showBack = true,
            onBack = onBack
        )

        if (isLoading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = AccentBlue)
            }
        } else {
            Box(modifier = Modifier.fillMaxSize()) {
                LazyColumn(
                    contentPadding = PaddingValues(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxSize().appear()
                ) {
                    item {
                        Button(
                            onClick = {
                                if (songs.isNotEmpty()) {
                                    val ytSongs = songs.filter { it.isYoutube }
                                    if (ytSongs.isNotEmpty()) {
                                        scope.launch {
                                            isResolvingUrls = true
                                            try {
                                                ytSongs.map { s ->
                                                    async(Dispatchers.IO) {
                                                        try { YoutubeClient.getStreamUrl(s.youtubeId) } catch (_: Exception) {}
                                                    }
                                                }.awaitAll()
                                                onPlaySong(songs.first(), songs)
                                            } finally {
                                                isResolvingUrls = false
                                            }
                                        }
                                    } else {
                                        onPlaySong(songs.first(), songs)
                                    }
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = AccentBlueDark),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Play All")
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = {
                                if (songs.isNotEmpty()) {
                                    val ytSongs = songs.filter { it.isYoutube }
                                    if (ytSongs.isNotEmpty()) {
                                        scope.launch {
                                            isResolvingUrls = true
                                            try {
                                                ytSongs.map { s ->
                                                    async(Dispatchers.IO) {
                                                        try { YoutubeClient.getStreamUrl(s.youtubeId) } catch (_: Exception) {}
                                                    }
                                                }.awaitAll()
                                                PlayerManager.shufflePlay(songs)
                                            } finally {
                                                isResolvingUrls = false
                                            }
                                        }
                                    } else {
                                        PlayerManager.shufflePlay(songs)
                                    }
                                }
                            },
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Shuffle, contentDescription = null, tint = TextPrimary)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Shuffle", color = TextPrimary)
                        }
                        run {
                            val navSongs = songs.filter { !it.isYoutube }
                            if (navSongs.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(8.dp))
                                val allCached = navSongs.all { it.id in cachedIds }
                                OutlinedButton(
                                    onClick = {
                                        CacheManager.enqueueDownloads(navSongs)
                                    },
                                    enabled = !allCached,
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(
                                        if (allCached) Icons.Default.CloudDone else Icons.Default.Download,
                                        contentDescription = null,
                                        tint = if (allCached) AccentEmerald else TextPrimary
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        if (allCached) "Downloaded" else "Download",
                                        color = if (allCached) AccentEmerald else TextPrimary
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        HorizontalDivider(color = SkCardBorder)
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
                                showThumbnail = isYtPlaylist,
                                onRemove = if (isYtPlaylist) ({
                                    YouTubeLibraryManager.removeSongFromPlaylist(playlistId, song.id)
                                    songs = songs.filter { it.id != song.id }
                                }) else null,
                                onClick = {
                                    val ytSongs = songs.filter { it.isYoutube }
                                    if (ytSongs.isNotEmpty()) {
                                        scope.launch {
                                            isResolvingUrls = true
                                            try {
                                                ytSongs.map { s ->
                                                    async(Dispatchers.IO) {
                                                        try { YoutubeClient.getStreamUrl(s.youtubeId) } catch (_: Exception) {}
                                                    }
                                                }.awaitAll()
                                                onPlaySong(song, songs)
                                            } finally {
                                                isResolvingUrls = false
                                            }
                                        }
                                    } else {
                                        onPlaySong(song, songs)
                                    }
                                }
                            )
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
}
