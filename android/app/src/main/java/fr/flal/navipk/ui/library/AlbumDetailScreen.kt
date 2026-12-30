package fr.flal.navipk.ui.library

import fr.flal.navipk.ui.components.appear
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.flal.navipk.ui.components.CachedArtworkImage
import fr.flal.navipk.api.AlbumWithSongs
import fr.flal.navipk.api.Song
import fr.flal.navipk.api.SubsonicClient
import fr.flal.navipk.api.coverArtUrl
import fr.flal.navipk.api.isYoutube
import fr.flal.navipk.data.CacheManager
import fr.flal.navipk.data.DownloadState
import fr.flal.navipk.data.YouTubeLibraryManager
import fr.flal.navipk.player.PlayerManager
import fr.flal.navipk.player.RadioManager
import fr.flal.navipk.ui.components.SkTopBar
import fr.flal.navipk.ui.theme.*
import kotlinx.coroutines.launch

@Composable
fun AlbumDetailScreen(
    albumId: String,
    onBack: () -> Unit,
    onPlaySong: (Song, List<Song>) -> Unit
) {
    var album by remember { mutableStateOf<AlbumWithSongs?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    val scope = rememberCoroutineScope()
    val cachedIds by CacheManager.cachedSongIds.collectAsState()

    LaunchedEffect(albumId) {
        try {
            val response = SubsonicClient.getApi().getAlbum(albumId)
            album = response.subsonicResponse.album
        } catch (_: Exception) {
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
            title = album?.name ?: "Album",
            showBack = true,
            onBack = onBack
        )

        if (isLoading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = AccentBlue)
            }
        } else {
            album?.let { alb ->
                val songs = alb.song ?: emptyList()
                LazyColumn(
                    modifier = Modifier.fillMaxSize().appear()
                ) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(260.dp)
                        ) {
                            CachedArtworkImage(
                                imageUrl = alb.coverArt?.let { SubsonicClient.getCoverArtUrl(it, 500) },
                                cacheKey = "album-cover-" + (alb.coverArt ?: alb.id) + "-500",
                                contentDescription = alb.name,
                                modifier = Modifier.fillMaxSize()
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.verticalGradient(
                                            colors = listOf(Color.Transparent, NearBlack),
                                            startY = 120f
                                        )
                                    )
                            )
                            Column(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(16.dp)
                            ) {
                                Text(
                                    alb.name,
                                    fontSize = 22.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                                alb.artist?.let {
                                    Text(
                                        it,
                                        fontSize = 15.sp,
                                        color = Color.White.copy(alpha = 0.85f)
                                    )
                                }
                                Text(
                                    "${songs.size} tracks",
                                    fontSize = 12.sp,
                                    color = Color.White.copy(alpha = 0.65f)
                                )
                            }
                        }
                    }

                    item {
                        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Button(
                                    onClick = {
                                        if (songs.isNotEmpty()) {
                                            onPlaySong(songs.first(), songs)
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = AccentBlueDark),
                                    shape = RoundedCornerShape(22.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Play All")
                                }
                                OutlinedButton(
                                    onClick = {
                                        if (songs.isNotEmpty()) {
                                            PlayerManager.shufflePlay(songs)
                                        }
                                    },
                                    shape = RoundedCornerShape(22.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.Shuffle, contentDescription = null, modifier = Modifier.size(18.dp), tint = TextPrimary)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Shuffle", color = TextPrimary)
                                }
                            }

                            val downloadableSongs = songs.filterNot { it.isYoutube }
                            if (downloadableSongs.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(8.dp))
                                val allCached = downloadableSongs.all { it.id in cachedIds }
                                OutlinedButton(
                                    onClick = { CacheManager.enqueueDownloads(downloadableSongs) },
                                    enabled = !allCached,
                                    shape = RoundedCornerShape(22.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(
                                        if (allCached) Icons.Default.CloudDone else Icons.Default.Download,
                                        contentDescription = null,
                                        tint = if (allCached) AccentEmerald else TextPrimary
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        if (allCached) "Downloaded" else "Download Album",
                                        color = if (allCached) AccentEmerald else TextPrimary
                                    )
                                }
                            }
                        }
                        HorizontalDivider(color = SkCardBorder)
                    }

                    itemsIndexed(songs, key = { _, song -> song.id }) { index, song ->
                        SongItem(
                            song = song,
                            trackNumber = index + 1,
                            onClick = { onPlaySong(song, songs) },
                            modifier = Modifier.animateItem()
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun SongItem(
    song: Song,
    trackNumber: Int,
    onClick: () -> Unit,
    initialIsFavorite: Boolean = false,
    useHeartRating: Boolean = false,
    showThumbnail: Boolean = false,
    onRemove: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var showMenu by remember { mutableStateOf(false) }
    val isYt = song.isYoutube
    val ytFavIds by YouTubeLibraryManager.favoriteSongIds.collectAsState()
    var isFavorite by remember { mutableStateOf(if (isYt) song.id in ytFavIds else initialIsFavorite) }
    if (isYt) {
        isFavorite = song.id in ytFavIds
    }
    var showPlaylistDialog by remember { mutableStateOf(false) }
    var showYtPlaylistDialog by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val cachedIds by CacheManager.cachedSongIds.collectAsState()
    val downloadStates by CacheManager.downloadStates.collectAsState()
    val isCached = song.id in cachedIds
    val dlState = downloadStates[song.id]

    ListItem(
        colors = ListItemDefaults.colors(
            containerColor = SurfaceVariantDark.copy(alpha = 0.72f),
            headlineColor = TextPrimary,
            supportingColor = TextSecondary,
            trailingIconColor = TextSecondary
        ),
        headlineContent = {
            Text(
                text = song.title,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        supportingContent = {
            Text(
                text = song.artist ?: "Unknown Artist",
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        leadingContent = {
            if (showThumbnail) {
                CachedArtworkImage(
                    imageUrl = song.coverArtUrl(100),
                    cacheKey = "song-cover-" + (song.coverArt ?: song.id) + "-100",
                    contentDescription = song.title,
                    modifier = Modifier.size(48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(CardDark)
                )
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "$trackNumber",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                    if (isCached) {
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(
                            Icons.Default.CloudDone,
                            contentDescription = "Offline",
                            modifier = Modifier.size(16.dp),
                            tint = AccentEmerald
                        )
                    }
                }
            }
        },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                song.duration?.let {
                    Text(
                        text = formatDuration(it),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
                Box {
                    IconButton(onClick = { showMenu = true }) {
                        Icon(
                            Icons.Default.MoreVert,
                            contentDescription = "More",
                            modifier = Modifier.size(20.dp),
                            tint = TextSecondary
                        )
                    }
                    DropdownMenu(
                        expanded = showMenu,
                        onDismissRequest = { showMenu = false },
                        containerColor = CardDark
                    ) {
                        DropdownMenuItem(
                            text = { Text("Play Next", color = TextPrimary) },
                            onClick = {
                                PlayerManager.playNext(song)
                                showMenu = false
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Add to Queue", color = TextPrimary) },
                            onClick = {
                                PlayerManager.addToQueue(song)
                                showMenu = false
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Start Radio", color = TextPrimary) },
                            leadingIcon = {
                                Icon(Icons.Default.Radio, contentDescription = null, tint = AccentPurpleLight)
                            },
                            onClick = {
                                showMenu = false
                                RadioManager.startRadio(song)
                            }
                        )
                        if (onRemove != null) {
                            DropdownMenuItem(
                                text = { Text("Remove from playlist", color = AccentRose) },
                                leadingIcon = {
                                    Icon(Icons.Default.Delete, contentDescription = null, tint = AccentRose)
                                },
                                onClick = {
                                    showMenu = false
                                    onRemove()
                                }
                            )
                        }
                        if (!isYt) {
                            DropdownMenuItem(
                                text = { Text("Navidrome Playlist", color = TextPrimary) },
                                leadingIcon = {
                                    Icon(Icons.Default.PlaylistAdd, contentDescription = null, tint = AccentBlue)
                                },
                                onClick = {
                                    showMenu = false
                                    showPlaylistDialog = true
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Local Playlist", color = TextPrimary) },
                            leadingIcon = {
                                Icon(Icons.Default.PlaylistAdd, contentDescription = null, tint = TextSecondary)
                            },
                            onClick = {
                                showMenu = false
                                showYtPlaylistDialog = true
                            }
                        )
                        if (!isYt) {
                            if (isCached) {
                                DropdownMenuItem(
                                    text = { Text("Remove from cache", color = AccentRose) },
                                    leadingIcon = {
                                        Icon(Icons.Default.Delete, contentDescription = null, tint = AccentRose)
                                    },
                                    onClick = {
                                        CacheManager.removeSong(song.id)
                                        showMenu = false
                                    }
                                )
                            } else {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            when (dlState) {
                                                DownloadState.DOWNLOADING -> "Downloading..."
                                                DownloadState.ERROR -> "Retry download"
                                                else -> "Download"
                                            },
                                            color = TextPrimary
                                        )
                                    },
                                    leadingIcon = {
                                        if (dlState == DownloadState.DOWNLOADING) {
                                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = AccentBlue)
                                        } else {
                                            Icon(Icons.Default.Download, contentDescription = null, tint = TextSecondary)
                                        }
                                    },
                                    enabled = dlState != DownloadState.DOWNLOADING,
                                    onClick = {
                                        CacheManager.enqueueDownload(song)
                                        showMenu = false
                                    }
                                )
                            }
                        }
                        DropdownMenuItem(
                            text = {
                                Text(
                                    when {
                                        useHeartRating && isFavorite -> "Remove heart like"
                                        useHeartRating -> "Heart this song"
                                        isFavorite -> "Remove star"
                                        else -> "Star this song"
                                    },
                                    color = TextPrimary
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    when {
                                        useHeartRating && isFavorite -> Icons.Default.Favorite
                                        useHeartRating -> Icons.Default.FavoriteBorder
                                        isFavorite -> Icons.Default.Star
                                        else -> Icons.Default.StarBorder
                                    },
                                    contentDescription = null,
                                    tint = if (isFavorite) {
                                        if (useHeartRating) AccentRose else AccentAmber
                                    } else TextSecondary
                                )
                            },
                            onClick = {
                                if (isYt) {
                                    YouTubeLibraryManager.toggleFavorite(song)
                                } else {
                                    scope.launch {
                                        try {
                                            val api = SubsonicClient.getApi()
                                            val response = if (useHeartRating) {
                                                api.setRating(song.id, if (isFavorite) 0 else 5)
                                            } else if (isFavorite) {
                                                api.unstar(song.id)
                                            } else {
                                                api.star(song.id)
                                            }
                                            if (response.subsonicResponse.status == "ok") {
                                                isFavorite = !isFavorite
                                            }
                                        } catch (e: Exception) {
                                            android.util.Log.e("SongItem", "Could not update song favorite state", e)
                                        }
                                    }
                                }
                                showMenu = false
                            }
                        )
                    }
                }
            }
        },
        modifier = modifier
            .padding(vertical = 3.dp)
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
    )

    if (showPlaylistDialog) {
        PlaylistPickerDialog(
            songId = song.id,
            onDismiss = { showPlaylistDialog = false }
        )
    }

    if (showYtPlaylistDialog) {
        YouTubePlaylistPickerDialog(
            song = song,
            onDismiss = { showYtPlaylistDialog = false }
        )
    }
}

@Composable
fun PlaylistPickerDialog(songId: String, onDismiss: () -> Unit) {
    var playlists by remember { mutableStateOf<List<fr.flal.navipk.api.Playlist>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        try {
            val response = SubsonicClient.getApi().getPlaylists()
            playlists = response.subsonicResponse.playlists?.playlist ?: emptyList()
        } catch (_: Exception) {}
        isLoading = false
    }

    AlertDialog(
        containerColor = CardDark,
        onDismissRequest = onDismiss,
        title = { Text("Add to playlist", color = TextPrimary) },
        text = {
            if (isLoading) {
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = AccentBlue)
                }
            } else if (playlists.isEmpty()) {
                Text("No playlists found", color = TextSecondary)
            } else {
                LazyColumn {
                    itemsIndexed(playlists) { _, playlist ->
                        ListItem(
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent, headlineColor = TextPrimary, supportingColor = TextSecondary),
                            headlineContent = { Text(playlist.name) },
                            supportingContent = {
                                Text("${playlist.songCount ?: 0} tracks")
                            },
                            modifier = Modifier.clickable {
                                scope.launch {
                                    try {
                                        SubsonicClient.getApi().updatePlaylist(playlist.id, songId)
                                    } catch (_: Exception) {}
                                }
                                onDismiss()
                            }
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = AccentBlue) }
        }
    )
}

@Composable
fun YouTubePlaylistPickerDialog(song: Song, onDismiss: () -> Unit) {
    val ytPlaylists by YouTubeLibraryManager.playlists.collectAsState()
    var showCreate by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }

    AlertDialog(
        containerColor = CardDark,
        onDismissRequest = onDismiss,
        title = { Text("Add to local playlist", color = TextPrimary) },
        text = {
            Column {
                if (ytPlaylists.isEmpty() && !showCreate) {
                    Text("No local playlists", color = TextSecondary)
                }
                ytPlaylists.forEach { playlist ->
                    ListItem(
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent, headlineColor = TextPrimary, supportingColor = TextSecondary),
                        headlineContent = { Text(playlist.name) },
                        supportingContent = { Text("${playlist.songs.size} tracks") },
                        modifier = Modifier.clickable {
                            YouTubeLibraryManager.addSongToPlaylist(playlist.id, song)
                            onDismiss()
                        }
                    )
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = SkCardBorder)
                if (showCreate) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        label = { Text("Playlist name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(
                        onClick = {
                            val name = newName.trim()
                            if (name.isNotEmpty()) {
                                val pl = YouTubeLibraryManager.createPlaylist(name)
                                YouTubeLibraryManager.addSongToPlaylist(pl.id, song)
                                onDismiss()
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = AccentBlueDark),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Create and add")
                    }
                } else {
                    TextButton(
                        onClick = { showCreate = true },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.PlaylistAdd, contentDescription = null, tint = AccentBlue)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("New playlist", color = AccentBlue)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = TextSecondary) }
        }
    )
}

fun formatDuration(seconds: Int): String {
    val safeSec = seconds.coerceAtLeast(0)
    val min = safeSec / 60
    val sec = safeSec % 60
    return "%d:%02d".format(min, sec)
}
