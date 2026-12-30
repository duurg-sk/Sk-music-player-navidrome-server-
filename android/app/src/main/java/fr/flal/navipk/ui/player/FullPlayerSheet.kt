package fr.flal.navipk.ui.player

import fr.flal.navipk.data.UiPrefs
import androidx.compose.foundation.combinedClickable
import androidx.compose.runtime.rememberUpdatedState
import androidx.activity.compose.BackHandler
import android.os.Build
import android.widget.Toast
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.filled.MoreVert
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
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import fr.flal.navipk.ui.components.CachedArtworkImage
import fr.flal.navipk.api.SubsonicClient
import fr.flal.navipk.api.coverArtUrl
import fr.flal.navipk.api.isYoutube
import fr.flal.navipk.data.CacheManager
import fr.flal.navipk.data.DownloadState
import fr.flal.navipk.data.YouTubeLibraryManager
import fr.flal.navipk.data.PreferencesManager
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
    sheet: PlayerSheetState,
    onDismiss: () -> Unit
) {
    var showQueue by rememberSaveable { mutableStateOf(false) }

    val song = playerState.currentSong
    val coverUrl = song?.coverArtUrl(500)

    val swipe = remember { PlayerSwipeState() }
    val swipeScope = rememberCoroutineScope()
    val lyricsState = remember { mutableStateOf(false) }
    val sleepState = remember { mutableStateOf(false) }
    val appContext = LocalContext.current
    val audio = remember { appContext.getSystemService(android.content.Context.AUDIO_SERVICE) as android.media.AudioManager }
    fun volume(direction: Int) = audio.adjustStreamVolume(
        android.media.AudioManager.STREAM_MUSIC, direction, android.media.AudioManager.FLAG_SHOW_UI
    )
    fun run(action: String) {
        when (action) {
            "lyrics" -> lyricsState.value = true
            "queue" -> showQueue = true
            "close" -> onDismiss()
            "play_pause" -> PlayerManager.togglePlayPause()
            "next" -> PlayerManager.next()
            "previous" -> PlayerManager.previous()
            "forward" -> PlayerManager.seekTo(
                (PlayerManager.getCurrentPosition() + 10_000).coerceAtMost(PlayerManager.getDuration().coerceAtLeast(0L))
            )
            "rewind" -> PlayerManager.seekTo((PlayerManager.getCurrentPosition() - 10_000).coerceAtLeast(0L))
            "volume_up" -> volume(android.media.AudioManager.ADJUST_RAISE)
            "volume_down" -> volume(android.media.AudioManager.ADJUST_LOWER)
            "sleep" -> sleepState.value = true
        }
    }
    // Rebuilt each composition so the gesture detectors always see the latest values.
    val latestRun = rememberUpdatedState<(String) -> Unit>({ run(it) })
    val latestState = rememberUpdatedState(playerState)

    // A closing swipe pulls the whole player back towards the song bar.
    LaunchedEffect(swipe, sheet) {
        snapshotFlow {
            if (swipe.action == "close") (kotlin.math.abs(swipe.offset.value) / sheet.travel).coerceIn(0f, 1f) else 0f
        }.collect { if (sheet.isOpen) sheet.pulledBack = it }
    }

    // How much of the queue sheet is on screen, from 0 to 1.
    val queueShown = remember { Animatable(if (showQueue) 1f else 0f) }
    val queueComposed by remember {
        derivedStateOf { showQueue || queueShown.value > 0f || swipe.action == "queue" }
    }
    LaunchedEffect(showQueue) { queueShown.animateTo(if (showQueue) 1f else 0f, settleSpring) }
    fun settleQueue(open: Boolean) {
        showQueue = open
        swipeScope.launch { queueShown.animateTo(if (open) 1f else 0f, settleSpring) }
    }
    val openQueue = rememberUpdatedState<suspend (Float) -> Unit>({ from ->
        queueShown.snapTo(from)
        settleQueue(true)
    })

    BackHandler {
        if (showQueue) showQueue = false else onDismiss()
    }
    // Use the activity's window so system-bar insets match the main app.
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(NearBlack)
            .playerGestures(swipe, swipeScope, latestState, !showQueue, latestRun, openQueue)
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
            if (!ThemeMode.isLight && coverUrl != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                Crossfade(targetState = coverUrl, label = "playerBackground") { url ->
                    CachedArtworkImage(
                        imageUrl = url,
                        cacheKey = "player-background-" + url,
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize().blur(60.dp)
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(PlayerOverlay)
            )

            Box(Modifier.fillMaxSize().followSwipe(swipe, playerState)) {
                NowPlayingContent(
                    playerState = playerState,
                    swipe = swipe,
                    lyricsState = lyricsState,
                    sleepState = sleepState,
                    onAction = { latestRun.value(it) },
                    onDismiss = onDismiss,
                    onQueueClick = { showQueue = true }
                )
            }
            SwipeLabel(swipe, swipeActionLabels)
            if (queueComposed) {
                QueueSheet(
                    playerState = playerState,
                    shown = queueShown,
                    visible = {
                        if (swipe.action == "queue") (kotlin.math.abs(swipe.offset.value) / swipe.extent).coerceIn(0f, 1f)
                        else queueShown.value
                    },
                    onSettle = { settleQueue(it) }
                )
            }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun NowPlayingContent(
    playerState: PlayerState,
    swipe: PlayerSwipeState,
    lyricsState: MutableState<Boolean>,
    sleepState: MutableState<Boolean>,
    onAction: (String) -> Unit,
    onDismiss: () -> Unit,
    onQueueClick: () -> Unit
) {
    val song = playerState.currentSong
    val appContext = LocalContext.current
    val playerPreferences = remember(appContext) { PreferencesManager(appContext) }
    val lyricsFontSize = when (playerPreferences.getLyricsTextSize()) {
        "small" -> 15f
        "large" -> 23f
        else -> 18f
    }
    val artworkStyle = playerPreferences.getPlayerArtworkStyle()
    var currentPosition by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    val ytFavIds by YouTubeLibraryManager.favoriteSongIds.collectAsState()
    var isStarred by remember(song?.id) { mutableStateOf(false) }
    var isHearted by remember(song?.id) { mutableStateOf(false) }

    LaunchedEffect(song?.id) {
        val currentSong = song ?: return@LaunchedEffect
        if (!currentSong.isYoutube) {
            try {
                val api = SubsonicClient.getApi()
                val details = api.getSong(currentSong.id).subsonicResponse.song
                isHearted = (details?.userRating ?: currentSong.userRating ?: 0) >= 5
                isStarred = api.getStarred2().subsonicResponse.starred2?.song
                    .orEmpty().any { it.id == currentSong.id }
            } catch (e: Exception) {
                isStarred = false
                isHearted = (currentSong.userRating ?: 0) >= 5
            }
        }
    }

    LaunchedEffect(song?.id, ytFavIds) {
        if (song?.isYoutube == true) {
            isHearted = song.id in ytFavIds
            isStarred = false
        }
    }
    val scope = rememberCoroutineScope()
    var showMoreOptions by remember { mutableStateOf(false) }
    var showSleepTimer by sleepState
    var showHistory by remember { mutableStateOf(false) }
    var showLyrics by lyricsState
    var customSleepMinutes by rememberSaveable { mutableStateOf("90") }
    var sleepAfterTracks by rememberSaveable { mutableStateOf("5") }
    val sleepTimer by fr.flal.navipk.player.PhaseTwoManager.sleepTimer.collectAsState()

    LaunchedEffect(playerState.isPlaying, playerState.currentSong) {
        while (true) {
            currentPosition = PlayerManager.getCurrentPosition()
            duration = PlayerManager.getDuration().coerceAtLeast(1L)
            delay(500)
        }
    }

    val coverUrl = song?.coverArtUrl(500)

    val artworkPanel: @Composable (Modifier) -> Unit = { panelModifier ->
        BoxWithConstraints(
            modifier = panelModifier,
            contentAlignment = Alignment.Center
        ) {
        val artSize = minOf(maxWidth * 0.82f, maxHeight * 0.94f) * UiPrefs.artSize.toFloat()

        val flipAngle by animateFloatAsState(
            targetValue = if (showLyrics) 180f else 0f,
            label = "artworkLyricsFlip"
        )
        val showLyricsFace = flipAngle > 90f
        val artworkShape = when (artworkStyle) {
            "circle" -> CircleShape
            "square" -> RoundedCornerShape(5.dp)
            else -> RoundedCornerShape(28.dp)
        }
        if (showLyrics) {
            Column(
                modifier = Modifier.fillMaxSize()
                    .padding(top = 12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CachedArtworkImage(
                        imageUrl = coverUrl,
                        cacheKey = "lyrics-cover-" + (song?.coverArt ?: song?.id ?: "empty"),
                        contentDescription = null,
                        modifier = Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)).background(CardDark)
                    )
                    Column(Modifier.weight(1f)) {
                        Text(song?.title.orEmpty(), color = OnPlayerPrimary, fontWeight = FontWeight.Bold,
                            fontSize = 17.sp, maxLines = 1)
                        Text(song?.artist ?: "Unknown artist", color = OnPlayerSecondary, fontSize = 13.sp, maxLines = 1)
                    }
                }
                LyricsPanel(
                    song = song,
                    positionMs = currentPosition,
                    onSeek = { PlayerManager.seekTo(it) },
                    fontSizeSp = lyricsFontSize,
                    modifier = Modifier.weight(1f)
                )
            }
        } else SwipePages(swipe, playerState, Modifier.fillMaxSize()) { pageSong ->
        val current = pageSong?.id == song?.id
        val pageCover = pageSong?.coverArtUrl(500)
        Box(
            modifier = Modifier
                .size(artSize)
                .graphicsLayer {
                    rotationY = if (current) flipAngle else 0f
                    cameraDistance = 20f * density
                }
                .clip(artworkShape)
                .combinedClickable(
                    onClickLabel = "Artwork action",
                    onClick = { onAction(UiPrefs.tap) },
                    onDoubleClick = if (UiPrefs.doubleTap == "none") null else ({ onAction(UiPrefs.doubleTap) }),
                    onLongClick = if (UiPrefs.longPress == "none") null else ({ onAction(UiPrefs.longPress) })
                )
                .background(CardDark)
                .border(1.dp, SkCardBorderStrong, artworkShape),
            contentAlignment = Alignment.Center
        ) {
            if (!current || !showLyricsFace) {
                CachedArtworkImage(
                    imageUrl = pageCover,
                    cacheKey = "player-cover-" + (pageSong?.coverArt ?: pageSong?.id ?: "empty") + "-500",
                    contentDescription = pageSong?.title,
                    modifier = Modifier.fillMaxSize().clip(artworkShape).background(CardDark)
                )
                if (current && (playerState.isBuffering || playerState.isLoadingYoutube || playerState.isRetryingPlayback)) {
                    Surface(
                        color = NearBlack.copy(alpha = 0.72f),
                        shape = RoundedCornerShape(18.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(9.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = AccentBlue
                            )
                            Text(
                                if (playerState.isLoadingYoutube) "Loading YouTube audio…"
                                else if (playerState.isRetryingPlayback) "Retrying…"
                                else "Buffering…",
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxSize().graphicsLayer { rotationY = 180f }.padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("LYRICS", color = AccentBlue, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
                            Text(song?.title.orEmpty(), color = OnPlayerPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        }
                        TextButton(onClick = { showLyrics = false }) {
                            Text("Artwork", color = AccentBlue)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    LyricsPanel(
                        song = song,
                        positionMs = currentPosition,
                        onSeek = { PlayerManager.seekTo(it) },
                        fontSizeSp = lyricsFontSize,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
        }
        }

    }
    val controlsPanel: @Composable (Modifier) -> Unit = { panelModifier ->
    Column(modifier = panelModifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(modifier = Modifier.height(12.dp))

        SwipePages(swipe, playerState, Modifier.fillMaxWidth()) { pageSong ->
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                // Fixed line counts keep the controls still while songs with longer names pass.
                Text(
                    text = pageSong?.title.orEmpty(),
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = OnPlayerPrimary,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = pageSong?.artist?.ifBlank { null } ?: "Unknown Artist",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = OnPlayerSecondary,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (UiPrefs.showAlbum == "on") {
                    Text(
                        text = pageSong?.album.orEmpty(),
                        fontSize = 12.sp,
                        color = OnPlayerTertiary,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        if (showHistory) {
            val history = fr.flal.navipk.player.PhaseTwoManager.getHistory().take(12)
            AlertDialog(
                onDismissRequest = { showHistory = false },
                title = { Text("Listening history") },
                text = {
                    Column {
                        if (history.isEmpty()) {
                            Text("Your listening history will appear here.")
                        } else {
                            history.forEach { entry ->
                                TextButton(
                                    onClick = {
                                        PlayerManager.playSong(entry.song, listOf(entry.song))
                                        showHistory = false
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.fillMaxWidth()) {
                                        Text(entry.song.title, maxLines = 1)
                                        Text(
                                            entry.song.artist.orEmpty(),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            fontSize = 11.sp,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { showHistory = false }) { Text("Close") } }
            )
        }
        if (showSleepTimer) {
            AlertDialog(
                containerColor = CardDark,
                onDismissRequest = { showSleepTimer = false },
                title = { Text("Sleep timer", color = TextPrimary) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Stop after a duration", color = TextSecondary, fontSize = 12.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            listOf(15, 30, 45, 60).forEach { minutes ->
                                FilterChip(
                                    selected = false,
                                    onClick = {
                                        fr.flal.navipk.player.PhaseTwoManager.setSleepTimer(minutes)
                                        showSleepTimer = false
                                    },
                                    label = { Text("$minutes m") }
                                )
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = customSleepMinutes,
                                onValueChange = { customSleepMinutes = it.filter(Char::isDigit).take(4) },
                                label = { Text("Custom minutes") },
                                modifier = Modifier.weight(1f),
                                singleLine = true
                            )
                            Button(
                                enabled = (customSleepMinutes.toIntOrNull() ?: 0) in 1..1440,
                                onClick = {
                                    fr.flal.navipk.player.PhaseTwoManager.setSleepTimer(customSleepMinutes.toInt())
                                    showSleepTimer = false
                                }
                            ) { Text("Set") }
                        }
                        HorizontalDivider(color = SkCardBorder)
                        Text("Stop after a number of songs", color = TextSecondary, fontSize = 12.sp)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = sleepAfterTracks,
                                onValueChange = { sleepAfterTracks = it.filter(Char::isDigit).take(3) },
                                label = { Text("Number of songs") },
                                modifier = Modifier.weight(1f),
                                singleLine = true
                            )
                            Button(
                                enabled = (sleepAfterTracks.toIntOrNull() ?: 0) in 1..999,
                                onClick = {
                                    fr.flal.navipk.player.PhaseTwoManager.setSleepAfterTracks(sleepAfterTracks.toInt())
                                    showSleepTimer = false
                                }
                            ) { Text("Set") }
                        }
                        TextButton(onClick = {
                            fr.flal.navipk.player.PhaseTwoManager.setSleepAtEndOfTrack()
                            showSleepTimer = false
                        }) { Text("At the end of this song") }
                        if (sleepTimer != null) {
                            TextButton(onClick = {
                                fr.flal.navipk.player.PhaseTwoManager.clearSleepTimer()
                                showSleepTimer = false
                            }) { Text("Cancel active timer", color = AccentRose) }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { showSleepTimer = false }) { Text("Done", color = AccentBlue) } }
            )
        }

        Spacer(modifier = Modifier.height(22.dp))

        // Seek slider with blue accent matching preview
        var isSeeking by remember(song?.id) { mutableStateOf(false) }
        var sliderFraction by remember(song?.id) { mutableFloatStateOf(0f) }
        Slider(
            value = if (isSeeking) sliderFraction
                else if (duration > 0) (currentPosition.toFloat() / duration.toFloat()).coerceIn(0f, 1f) else 0f,
            onValueChange = { fraction ->
                sliderFraction = fraction
                isSeeking = true
            },
            onValueChangeFinished = {
                if (isSeeking) {
                    PlayerManager.seekTo((sliderFraction * duration).toLong())
                    isSeeking = false
                }
            },
            modifier = Modifier.fillMaxWidth(),
            colors = SliderDefaults.colors(
                thumbColor = AccentBlue,
                activeTrackColor = AccentBlue,
                inactiveTrackColor = OnPlayerPrimary.copy(alpha = 0.2f)
            )
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = formatTime(if (isSeeking) (sliderFraction * duration).toLong() else currentPosition),
                fontSize = 11.sp,
                color = OnPlayerSecondary
            )
            Text(
                text = formatTime(duration),
                fontSize = 11.sp,
                color = OnPlayerSecondary
            )
        }

        if (playerState.isRetryingPlayback || playerState.playbackError != null) {
            Spacer(modifier = Modifier.height(8.dp))
            Surface(
                color = AccentRose.copy(alpha = 0.12f),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            if (playerState.isRetryingPlayback) "Retrying playback…" else "Playback interrupted",
                            color = TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        if (!playerState.isRetryingPlayback) {
                            Text(
                                playerState.playbackError.orEmpty(),
                                color = TextSecondary,
                                fontSize = 11.sp
                            )
                        }
                    }
                    if (!playerState.isRetryingPlayback) {
                        TextButton(onClick = { PlayerManager.retryCurrentPlayback() }) {
                            Text("Retry", color = AccentBlue)
                        }
                    } else {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = AccentBlue
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Transport controls
        Row(
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            val repeatMode = playerState.repeatMode
            if (UiPrefs.showModes == "on") IconButton(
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
                    containerColor = AccentBlue,
                    contentColor = NearBlack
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

            if (UiPrefs.showModes == "on") IconButton(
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

    }
    }
    val actionsPanel: @Composable (Modifier) -> Unit = { panelModifier ->
    Column(modifier = panelModifier, horizontalAlignment = Alignment.CenterHorizontally) {
        // Action bar
        val cachedSongIds by CacheManager.cachedSongIds.collectAsState()
        val downloadStates by CacheManager.downloadStates.collectAsState()
        val downloadErrors by CacheManager.downloadErrors.collectAsState()
        val downloadProgress by CacheManager.downloadProgress.collectAsState()
        val context = LocalContext.current
        LaunchedEffect(song?.id, song?.id?.let { downloadErrors[it] }) {
            val error = song?.id?.let { downloadErrors[it] }
            if (!error.isNullOrBlank()) {
                Toast.makeText(context, "Download failed: $error", Toast.LENGTH_LONG).show()
            }
        }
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
                .clip(RoundedCornerShape(22.dp))
                .background(OnPlayerPrimary.copy(alpha = 0.06f))
                .border(1.dp, SkCardBorder, RoundedCornerShape(22.dp))
                .padding(vertical = 4.dp)
        ) {
            IconButton(
                enabled = song != null && !song.isYoutube,
                onClick = {
                    val s = song ?: return@IconButton
                    scope.launch {
                        try {
                            val api = SubsonicClient.getApi()
                            val response = if (isStarred) api.unstar(s.id) else api.star(s.id)
                            if (response.subsonicResponse.status == "ok") isStarred = !isStarred
                        } catch (e: Exception) {
                            android.util.Log.e("FullPlayerSheet", "Could not update Navidrome star", e)
                        }
                    }
                }
            ) {
                Icon(
                    imageVector = if (isStarred) Icons.Default.Star else Icons.Default.StarBorder,
                    contentDescription = if (isStarred) "Remove star" else "Star this song",
                    tint = if (isStarred) AccentAmber else OnPlayerSecondary
                )
            }
            IconButton(
                onClick = {
                    val s = song ?: return@IconButton
                    if (s.isYoutube) {
                        YouTubeLibraryManager.toggleFavorite(s)
                    } else {
                        scope.launch {
                            try {
                                val nextRating = if (isHearted) 0 else 5
                                val response = SubsonicClient.getApi().setRating(s.id, nextRating)
                                if (response.subsonicResponse.status == "ok") isHearted = !isHearted
                            } catch (e: Exception) {
                                android.util.Log.e("FullPlayerSheet", "Could not update Navidrome heart rating", e)
                            }
                        }
                    }
                }
            ) {
                Icon(
                    imageVector = if (isHearted) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    contentDescription = if (isHearted) "Remove heart like" else "Like this song",
                    tint = if (isHearted) AccentRose else OnPlayerSecondary
                )
            }
            // YouTube streams are not downloadable in this app; keep offline downloads for Navidrome.
            if (song?.isYoutube != true) {
                IconButton(
                    enabled = song != null && !isDownloaded,
                    onClick = {
                        val s = song ?: return@IconButton
                        if (isDownloading) CacheManager.cancelDownload(s.id)
                        else CacheManager.enqueueDownload(s)
                    }
                ) {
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


        }

        if (song != null && !song.isYoutube && isDownloading) {
            val progress = downloadProgress[song.id]
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp)) {
                LinearProgressIndicator(
                    progress = { progress?.fraction ?: 0f },
                    modifier = Modifier.fillMaxWidth(),
                    color = AccentBlue
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        progress?.let {
                            if (it.totalBytes > 0L) "%.1f / %.1f MB".format(
                                it.downloadedBytes / 1048576.0, it.totalBytes / 1048576.0
                            ) else "%.1f MB downloaded".format(it.downloadedBytes / 1048576.0)
                        } ?: "Preparing download…",
                        color = OnPlayerSecondary,
                        fontSize = 11.sp
                    )
                    TextButton(onClick = { CacheManager.cancelDownload(song.id) }) {
                        Text("Cancel", color = AccentRose)
                    }
                }
            }
        } else if (song != null && downloadStates[song.id] == DownloadState.ERROR) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = { CacheManager.retryDownload(song) }) {
                    Text("Retry download", color = AccentBlue)
                }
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

    }
    }

    Column(
        Modifier.fillMaxSize().padding(horizontal = 16.dp)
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
                    .background(OnPlayerPrimary.copy(alpha = 0.08f))
            ) {
                Icon(
                    Icons.Default.KeyboardArrowDown,
                    contentDescription = "Minimize",
                    tint = OnPlayerPrimary,
                    modifier = Modifier.size(26.dp)
                )
            }

            Text(
                text = "Now playing",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = OnPlayerSecondary
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = onQueueClick,
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(OnPlayerPrimary.copy(alpha = 0.08f))
            ) {
                Icon(
                    Icons.Default.QueueMusic,
                    contentDescription = "Queue",
                    tint = OnPlayerPrimary,
                    modifier = Modifier.size(22.dp)
                )
            }
            Box {
                IconButton(onClick = { showMoreOptions = true }) {
                    Icon(Icons.Default.MoreVert, contentDescription = "More player options", tint = OnPlayerSecondary)
                }
                DropdownMenu(expanded = showMoreOptions, onDismissRequest = { showMoreOptions = false }) {
                    DropdownMenuItem(
                        text = { Text(if (showLyrics) "Show artwork" else "Lyrics") },
                        onClick = { showMoreOptions = false; showLyrics = !showLyrics }
                    )
                    DropdownMenuItem(
                        text = { Text("Listening history") },
                        onClick = { showMoreOptions = false; showHistory = true }
                    )
                    DropdownMenuItem(
                        text = { Text(if (sleepTimer != null) "Sleep timer · active" else "Sleep timer") },
                        onClick = { showMoreOptions = false; showSleepTimer = true }
                    )
                }
            }
            }
        }

        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            if (maxWidth > maxHeight) {
                Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    artworkPanel(Modifier.weight(0.44f).fillMaxHeight())
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(0.56f).fillMaxHeight()) {
                        val scroll = rememberScrollState()
                        val canScroll = scroll.canScrollForward || scroll.canScrollBackward
                        Box(Modifier.weight(1f).verticalScroll(scroll, enabled = canScroll)) {
                            controlsPanel(Modifier.fillMaxWidth())
                        }
                        actionsPanel(Modifier.fillMaxWidth())
                    }
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
                        val contentHeight = maxHeight.coerceAtLeast(400.dp)
                        val scrollable = maxHeight < contentHeight
                        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState(), enabled = scrollable).height(contentHeight)) {
                            artworkPanel(Modifier.fillMaxWidth().weight(1f))
                            controlsPanel(Modifier.fillMaxWidth())
                        }
                    }
                    actionsPanel(Modifier.fillMaxWidth())
                }
            }
        }
    }
}

private val swipeActionLabels = mapOf(
    "lyrics" to "Lyrics", "play_pause" to "Play / pause", "forward" to "Forward 10 s",
    "rewind" to "Back 10 s", "volume_up" to "Volume up", "volume_down" to "Volume down",
    "sleep" to "Sleep timer"
)

private fun formatTime(ms: Long): String {
    val totalSeconds = (ms / 1000).coerceAtLeast(0L)
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return "%d:%02d".format(minutes, seconds)
}
