package fr.flal.navipk.ui.player

import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import coil.compose.AsyncImage
import fr.flal.navipk.api.SubsonicClient
import fr.flal.navipk.api.coverArtUrl
import fr.flal.navipk.api.isYoutube
import fr.flal.navipk.data.CacheManager
import fr.flal.navipk.data.DownloadState
import fr.flal.navipk.data.YouTubeLibraryManager
import fr.flal.navipk.player.PlayerManager
import fr.flal.navipk.player.PlayerState
import fr.flal.navipk.player.RadioManager
import fr.flal.navipk.ui.library.PlaylistPickerDialog
import fr.flal.navipk.ui.library.YouTubePlaylistPickerDialog
import fr.flal.navipk.ui.theme.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FullPlayerSheet(
    playerState: PlayerState,
    onDismiss: () -> Unit
) {
    var showQueue by rememberSaveable { mutableStateOf(false) }

    val song = playerState.currentSong
    val coverUrl = song?.coverArtUrl(500)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color(0xFF0E0E13),
        contentColor = OnPlayerPrimary,
        dragHandle = null
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF0E0E13))
                .statusBarsPadding()
        ) {
            if (coverUrl != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                AsyncImage(
                    model = coverUrl,
                    contentDescription = null,
                    modifier = Modifier
                        .fillMaxSize()
                        .blur(60.dp),
                    contentScale = ContentScale.Crop,
                    alpha = 0.35f
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(PlayerOverlay)
            )

            AnimatedContent(
                targetState = showQueue,
                label = "playerQueueSwitch"
            ) { isQueue ->
                if (isQueue) {
                    QueueScreen(
                        playerState = playerState,
                        onBack = { showQueue = false },
                        isOverlay = true
                    )
                } else {
                    NowPlayingContent(
                        playerState = playerState,
                        onDismiss = onDismiss,
                        onQueueClick = { showQueue = true }
                    )
                }
            }
        }
    }
}

@Composable
private fun NowPlayingContent(
    playerState: PlayerState,
    onDismiss: () -> Unit,
    onQueueClick: () -> Unit
) {
    val song = playerState.currentSong
    var currentPosition by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    val ytFavIds by YouTubeLibraryManager.favoriteSongIds.collectAsState()
    var isFavorite by remember {
        mutableStateOf(
            if (song?.isYoutube == true) YouTubeLibraryManager.isFavorite(song.id) else false
        )
    }
    if (song?.isYoutube == true) {
        isFavorite = song.id in ytFavIds
    }
    val scope = rememberCoroutineScope()

    LaunchedEffect(playerState.isPlaying, playerState.currentSong) {
        while (true) {
            currentPosition = PlayerManager.getCurrentPosition()
            duration = PlayerManager.getDuration().coerceAtLeast(1L)
            delay(500)
        }
    }

    val coverUrl = song?.coverArtUrl(500)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp)
            .navigationBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Header row matching preview
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.08f))
            ) {
                Icon(
                    Icons.Default.KeyboardArrowDown,
                    contentDescription = "Minimize",
                    tint = OnPlayerPrimary,
                    modifier = Modifier.size(26.dp)
                )
            }

            Text(
                text = "NOW PLAYING",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.2.sp,
                color = OnPlayerSecondary
            )

            IconButton(
                onClick = onQueueClick,
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.08f))
            ) {
                Icon(
                    Icons.Default.QueueMusic,
                    contentDescription = "Queue",
                    tint = OnPlayerPrimary,
                    modifier = Modifier.size(22.dp)
                )
            }
        }

        Spacer(modifier = Modifier.weight(1f))

        Crossfade(
            targetState = coverUrl,
            label = "albumArt"
        ) { url ->
            AsyncImage(
                model = url,
                contentDescription = song?.title,
                modifier = Modifier
                    .fillMaxWidth(0.76f)
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(24.dp))
                    .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(24.dp))
                    .background(Color(0xFF1A1A24)),
                contentScale = ContentScale.Crop
            )
        }

        Spacer(modifier = Modifier.height(28.dp))

        AnimatedContent(
            targetState = song?.title ?: "",
            label = "title"
        ) { title ->
            Text(
                text = title,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = OnPlayerPrimary,
                textAlign = TextAlign.Center,
                maxLines = 2
            )
        }

        Spacer(modifier = Modifier.height(4.dp))

        AnimatedContent(
            targetState = song?.artist ?: "",
            label = "artist"
        ) { artist ->
            Text(
                text = artist.ifBlank { "Unknown Artist" },
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = OnPlayerSecondary,
                textAlign = TextAlign.Center,
                maxLines = 1
            )
        }

        if (!song?.album.isNullOrBlank()) {
            Text(
                text = song?.album ?: "",
                fontSize = 12.sp,
                color = OnPlayerTertiary,
                textAlign = TextAlign.Center,
                maxLines = 1,
                modifier = Modifier.padding(top = 2.dp)
            )
        }

        Spacer(modifier = Modifier.height(22.dp))

        // Seek slider with blue accent matching preview
        Slider(
            value = if (duration > 0) currentPosition.toFloat() / duration.toFloat() else 0f,
            onValueChange = { fraction ->
                PlayerManager.seekTo((fraction * duration).toLong())
            },
            modifier = Modifier.fillMaxWidth(),
            colors = SliderDefaults.colors(
                thumbColor = AccentBlue,
                activeTrackColor = AccentBlue,
                inactiveTrackColor = Color.White.copy(alpha = 0.2f)
            )
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = formatTime(currentPosition),
                fontSize = 11.sp,
                color = OnPlayerSecondary
            )
            Text(
                text = formatTime(duration),
                fontSize = 11.sp,
                color = OnPlayerSecondary
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Transport controls
        Row(
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            val repeatMode = playerState.repeatMode
            IconButton(
                onClick = { PlayerManager.toggleRepeatMode() },
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = if (repeatMode == Player.REPEAT_MODE_ONE) Icons.Default.RepeatOne
                    else Icons.Default.Repeat,
                    contentDescription = "Repeat",
                    modifier = Modifier.size(26.dp),
                    tint = if (repeatMode == Player.REPEAT_MODE_OFF) OnPlayerTertiary else AccentBlue
                )
            }

            IconButton(
                onClick = { PlayerManager.previous() },
                modifier = Modifier.size(60.dp)
            ) {
                Icon(
                    Icons.Default.SkipPrevious,
                    contentDescription = "Previous",
                    modifier = Modifier.size(38.dp),
                    tint = OnPlayerPrimary
                )
            }

            FilledIconButton(
                onClick = { PlayerManager.togglePlayPause() },
                modifier = Modifier.size(68.dp),
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = Color.White,
                    contentColor = Color.Black
                )
            ) {
                Crossfade(
                    targetState = playerState.isPlaying,
                    label = "playPauseBtn"
                ) { isPlaying ->
                    Icon(
                        imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = if (isPlaying) "Pause" else "Play",
                        modifier = Modifier.size(36.dp)
                    )
                }
            }

            IconButton(
                onClick = { PlayerManager.next() },
                modifier = Modifier.size(60.dp)
            ) {
                Icon(
                    Icons.Default.SkipNext,
                    contentDescription = "Next",
                    modifier = Modifier.size(38.dp),
                    tint = OnPlayerPrimary
                )
            }

            IconButton(
                onClick = { PlayerManager.toggleShuffle() },
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Shuffle,
                    contentDescription = "Shuffle",
                    modifier = Modifier.size(26.dp),
                    tint = if (playerState.isShuffled) AccentBlue else OnPlayerTertiary
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Action bar
        val cachedSongIds by CacheManager.cachedSongIds.collectAsState()
        val downloadStates by CacheManager.downloadStates.collectAsState()
        val isDownloaded = song != null && (song.id in cachedSongIds || downloadStates[song.id] == DownloadState.DONE)
        val isDownloading = song != null && downloadStates[song.id] == DownloadState.DOWNLOADING

        var showPlaylistDialog by remember { mutableStateOf(false) }
        var showYtPlaylistDialog by remember { mutableStateOf(false) }
        var showPlaylistTypeChooser by remember { mutableStateOf(false) }
        val isRadioLoading by RadioManager.isLoading.collectAsState()

        Row(
            horizontalArrangement = Arrangement.SpaceEvenly,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Color.White.copy(alpha = 0.06f))
                .border(1.dp, SkCardBorder, RoundedCornerShape(16.dp))
                .padding(vertical = 4.dp)
        ) {
            IconButton(onClick = {
                val s = song ?: return@IconButton
                if (s.isYoutube) {
                    YouTubeLibraryManager.toggleFavorite(s)
                } else {
                    scope.launch {
                        try {
                            if (isFavorite) {
                                SubsonicClient.getApi().unstar(s.id)
                            } else {
                                SubsonicClient.getApi().star(s.id)
                            }
                            isFavorite = !isFavorite
                        } catch (_: Exception) {}
                    }
                }
            }) {
                Icon(
                    imageVector = if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    contentDescription = if (isFavorite) "Remove from favorites" else "Add to favorites",
                    tint = if (isFavorite) AccentRose else OnPlayerSecondary
                )
            }
            IconButton(onClick = {
                val s = song ?: return@IconButton
                if (!isDownloaded && !isDownloading) {
                    scope.launch {
                        CacheManager.downloadSong(s)
                    }
                }
            }) {
                if (isDownloading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        strokeWidth = 2.dp,
                        color = AccentBlue
                    )
                } else if (isDownloaded) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = "Downloaded",
                        tint = AccentEmerald
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.Download,
                        contentDescription = "Download",
                        tint = OnPlayerSecondary
                    )
                }
            }

            IconButton(onClick = {
                val s = song ?: return@IconButton
                if (s.isYoutube) showYtPlaylistDialog = true else showPlaylistTypeChooser = true
            }) {
                Icon(
                    Icons.Default.PlaylistAdd,
                    contentDescription = "Add to playlist",
                    tint = OnPlayerSecondary
                )
            }

            IconButton(
                onClick = {
                    val s = song ?: return@IconButton
                    RadioManager.startRadio(s)
                },
                enabled = !isRadioLoading
            ) {
                if (isRadioLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        strokeWidth = 2.dp,
                        color = AccentPurpleLight
                    )
                } else {
                    Icon(
                        Icons.Default.Radio,
                        contentDescription = "Start radio",
                        tint = AccentPurpleLight
                    )
                }
            }

            IconButton(onClick = onQueueClick) {
                Icon(
                    Icons.Default.QueueMusic,
                    contentDescription = "Queue",
                    tint = OnPlayerSecondary
                )
            }
        }

        if (showPlaylistTypeChooser && song != null) {
            AlertDialog(
                containerColor = CardDark,
                onDismissRequest = { showPlaylistTypeChooser = false },
                title = { Text("Playlist Type", color = TextPrimary) },
                text = {
                    Column {
                        ListItem(
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent, headlineColor = TextPrimary),
                            headlineContent = { Text("Navidrome Playlist") },
                            modifier = Modifier.clickable {
                                showPlaylistTypeChooser = false
                                showPlaylistDialog = true
                            }
                        )
                        ListItem(
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent, headlineColor = TextPrimary),
                            headlineContent = { Text("Local Playlist") },
                            modifier = Modifier.clickable {
                                showPlaylistTypeChooser = false
                                showYtPlaylistDialog = true
                            }
                        )
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showPlaylistTypeChooser = false }) { Text("Cancel", color = AccentBlue) }
                }
            )
        }

        if (showPlaylistDialog && song != null) {
            PlaylistPickerDialog(
                songId = song.id,
                onDismiss = { showPlaylistDialog = false }
            )
        }

        if (showYtPlaylistDialog && song != null) {
            YouTubePlaylistPickerDialog(
                song = song,
                onDismiss = { showYtPlaylistDialog = false }
            )
        }

        Spacer(modifier = Modifier.weight(1f))
    }
}

private fun formatTime(ms: Long): String {
    val totalSeconds = (ms / 1000).coerceAtLeast(0L)
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return "%d:%02d".format(minutes, seconds)
}
