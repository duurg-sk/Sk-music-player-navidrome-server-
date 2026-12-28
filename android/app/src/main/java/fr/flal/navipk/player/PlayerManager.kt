package fr.flal.navipk.player

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.MoreExecutors
import fr.flal.navipk.api.Song
import fr.flal.navipk.api.SubsonicClient
import fr.flal.navipk.api.coverArtUrl
import fr.flal.navipk.api.isYoutube
import fr.flal.navipk.api.youtubeId
import fr.flal.navipk.api.youtube.YoutubeClient
import fr.flal.navipk.data.CacheManager
import fr.flal.navipk.data.MusicLibrary
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import retrofit2.HttpException

data class PlayerState(
    val currentSong: Song? = null,
    val isPlaying: Boolean = false,
    val currentPosition: Long = 0L,
    val duration: Long = 0L,
    val queue: List<Song> = emptyList(),
    val currentIndex: Int = 0,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val isShuffled: Boolean = false,
    val isLoadingYoutube: Boolean = false,
    val isAutoplayEnabled: Boolean = true,
    val playbackError: String? = null,
    val isRetryingPlayback: Boolean = false,
    val isBuffering: Boolean = false
)

object PlayerManager {

    private var mediaController: MediaController? = null
    private val _state = MutableStateFlow(PlayerState())
    val state: StateFlow<PlayerState> = _state.asStateFlow()

    private var originalQueue: List<Song> = emptyList()
    @Volatile private var isSwitchingMediaQueue = false
    @Volatile private var mediaQueueSwitchGeneration = 0
    private val automaticRetryAttempts = mutableMapOf<String, Int>()
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    @Volatile private var autoplayMonitorStarted = false
    // Only Navidrome tracks are reported; YouTube IDs are not known to the server.
    private var reportedSong: Song? = null
    private var lastReportedPositionMs: Long = 0L
    // Preserve event order: a late playing/paused request must not arrive after stopped.
    private val playbackReportMutex = Mutex()
    // Older Navidrome releases return HTTP 404 for the OpenSubsonic playbackReport extension.
    // Fall back to the universally supported Subsonic scrobble endpoint in that case.
    @Volatile private var playbackReportSupported: Boolean? = null
    @Volatile private var reportedSongStartedAtMillis: Long? = null
    @Volatile private var lastLegacyNowPlayingAtMillis: Long = 0L

    private fun sendPlaybackReport(song: Song?, state: String, positionMs: Long) {
        if (song == null || song.isYoutube) return
        if (state == "starting") {
            reportedSongStartedAtMillis = System.currentTimeMillis()
            lastLegacyNowPlayingAtMillis = 0L
        }
        scope.launch {
            playbackReportMutex.withLock {
                if (playbackReportSupported == false) {
                    when (state) {
                        "starting", "playing" -> reportLegacyNowPlaying(song, positionMs)
                        "stopped" -> submitLegacyScrobble(song, positionMs)
                    }
                    return@withLock
                }
                try {
                    val response = SubsonicClient.getApi().reportPlayback(
                        mediaId = song.id,
                        mediaType = "song",
                        positionMs = positionMs.coerceAtLeast(0L),
                        state = state,
                        ignoreScrobble = false
                    )
                    playbackReportSupported = true
                    val body = response.subsonicResponse
                    if (body.status != "ok") {
                        val error = body.error
                        val detail = "code=${error?.code}, message=${error?.message ?: "unknown server error"}"
                        PlaybackReportDiagnostics.record(song.id, state, positionMs, "REJECTED", detail)
                        Log.e("PlayerManager", "Navidrome rejected playback report: state=$state, songId=${song.id}, $detail")
                    } else {
                        PlaybackReportDiagnostics.record(song.id, state, positionMs, "ACCEPTED")
                        Log.d("PlayerManager", "Navidrome accepted playback report: state=$state, songId=${song.id}, positionMs=$positionMs")
                    }
                } catch (e: Exception) {
                    if (e is HttpException && e.code() == 404) {
                        playbackReportSupported = false
                        PlaybackReportDiagnostics.record(
                            song.id, state, positionMs, "FALLBACK",
                            "reportPlayback is unavailable (HTTP 404); switching to Subsonic scrobble"
                        )
                        Log.w("PlayerManager", "Navidrome does not support reportPlayback; using scrobble endpoint")
                        when (state) {
                            "starting", "playing" -> reportLegacyNowPlaying(song, positionMs)
                            "stopped" -> submitLegacyScrobble(song, positionMs)
                        }
                    } else {
                        val detail = "${e.javaClass.simpleName}: ${e.localizedMessage ?: "no message"}"
                        PlaybackReportDiagnostics.record(song.id, state, positionMs, "REQUEST FAILED", detail)
                        Log.e("PlayerManager", "Navidrome playback report request failed: state=$state, songId=${song.id}", e)
                    }
                }
            }
        }
    }

    /**
     * Keep Navidrome/ListenBrainz "now playing" updated on servers without reportPlayback.
     * submission=false is a notification only; it must never increment play counts.
     */
    private suspend fun reportLegacyNowPlaying(song: Song, positionMs: Long) {
        val now = System.currentTimeMillis()
        if (now - lastLegacyNowPlayingAtMillis < 30_000L) return
        lastLegacyNowPlayingAtMillis = now
        try {
            val response = SubsonicClient.getApi().scrobble(
                id = song.id,
                time = now,
                submission = false,
                position = positionMs.coerceAtLeast(0L) / 1000L
            )
            val body = response.subsonicResponse
            if (body.status == "ok") {
                PlaybackReportDiagnostics.record(
                    song.id, "now playing", positionMs, "ACCEPTED",
                    "Legacy Subsonic now-playing notification accepted by Navidrome"
                )
            } else {
                val error = body.error
                PlaybackReportDiagnostics.record(
                    song.id, "now playing", positionMs, "REJECTED",
                    "code=${error?.code}, message=${error?.message ?: "unknown server error"}"
                )
            }
        } catch (e: Exception) {
            PlaybackReportDiagnostics.record(
                song.id, "now playing", positionMs, "REQUEST FAILED",
                "${e.javaClass.simpleName}: ${e.localizedMessage ?: "no message"}"
            )
            Log.e("PlayerManager", "Legacy Navidrome now-playing update failed for songId=${song.id}", e)
        }
    }

    /** Older Navidrome versions lack reportPlayback; submit a scrobble once a play qualifies. */
    private suspend fun submitLegacyScrobble(song: Song, positionMs: Long) {
        val durationMs = (song.duration?.toLong() ?: 0L) * 1000L
        val thresholdMs = if (durationMs > 0L) minOf(durationMs / 2L, 240_000L) else 240_000L
        if (positionMs < thresholdMs) {
            PlaybackReportDiagnostics.record(
                song.id, "stopped", positionMs, "NOT SCROBBLED",
                "Played position did not reach the client-side threshold of ${thresholdMs}ms"
            )
            return
        }
        try {
            val startedAt = reportedSongStartedAtMillis ?: (System.currentTimeMillis() / 1000L)
            val response = SubsonicClient.getApi().scrobble(
                id = song.id,
                time = startedAt,
                submission = true
            )
            val body = response.subsonicResponse
            if (body.status == "ok") {
                PlaybackReportDiagnostics.record(song.id, "scrobble", positionMs, "ACCEPTED", "Legacy Subsonic scrobble accepted by Navidrome")
            } else {
                val error = body.error
                PlaybackReportDiagnostics.record(
                    song.id, "scrobble", positionMs, "REJECTED",
                    "code=${error?.code}, message=${error?.message ?: "unknown server error"}"
                )
            }
        } catch (e: Exception) {
            PlaybackReportDiagnostics.record(
                song.id, "scrobble", positionMs, "REQUEST FAILED",
                "${e.javaClass.simpleName}: ${e.localizedMessage ?: "no message"}"
            )
            Log.e("PlayerManager", "Legacy Navidrome scrobble failed for songId=${song.id}", e)
        }
    }

    private fun reportCurrentPlayback(state: String) {
        val controller = mediaController ?: return
        val song = _state.value.currentSong ?: return
        if (song.isYoutube) return
        lastReportedPositionMs = controller.currentPosition.coerceAtLeast(0L)
        reportedSong = song
        sendPlaybackReport(song, state, lastReportedPositionMs)
    }

    private fun finishReportedPlayback(positionMs: Long = lastReportedPositionMs) {
        val previous = reportedSong ?: return
        sendPlaybackReport(previous, "stopped", positionMs)
        reportedSong = null
        lastReportedPositionMs = 0L
    }

    /** Poll like the Python reference script; player callbacks alone are not reliable enough. */
    private fun startAutoplayMonitor() {
        if (autoplayMonitorStarted) return
        autoplayMonitorStarted = true
        scope.launch {
            while (true) {
                delay(10_000L)
                val controller = mediaController ?: continue
                if (!controller.isPlaying) continue
                syncQueueFromController()
                val queue = _state.value.queue
                val index = controller.currentMediaItemIndex
                val song = queue.getOrNull(index) ?: _state.value.currentSong
                countPlay(song, controller.currentPosition)
                Log.d("PlayerManager", "Autoplay poll: playing=${song?.title}, controllerCount=${controller.mediaItemCount}, stateCount=${queue.size}, index=$index")
                SmartAutoplayManager.onTrackChanged(song, queue, index)
                persistQueueSnapshot()
                if (song != null && !song.isYoutube) {
                    if (reportedSong?.id != song.id) {
                        // Close the previous track using its last known position,
                        // not the new track's position.
                        finishReportedPlayback(lastReportedPositionMs)
                        reportedSong = song
                        lastReportedPositionMs = controller.currentPosition.coerceAtLeast(0L)
                        sendPlaybackReport(song, "starting", 0L)
                    } else {
                        lastReportedPositionMs = controller.currentPosition.coerceAtLeast(0L)
                    }
                    sendPlaybackReport(song, "playing", lastReportedPositionMs)
                }
            }
        }
    }

    private var countedSongId: String? = null
    private var listenedMs = 0L
    private var lastTickPosition = 0L
    private var playCounted = false

    /** Feeds Smart Downloads: a play counts after about 30 s, or half of a shorter track. */
    private fun countPlay(song: Song?, positionMs: Long) {
        if (song == null || song.isYoutube) return
        // A large jump back to the start means the track is being played again.
        val restarted = playCounted && positionMs < 10_000L && lastTickPosition > positionMs
        if (song.id != countedSongId || restarted) {
            countedSongId = song.id
            listenedMs = 0L
            playCounted = false
        }
        lastTickPosition = positionMs
        if (playCounted) return
        listenedMs += 10_000L
        val half = (song.duration ?: 60) * 500L
        if (listenedMs >= minOf(30_000L, half)) {
            playCounted = true
            scope.launch { runCatching { MusicLibrary.recordPlay(song) } }
        }
    }

    fun connect(context: Context) {
        PhaseTwoManager.init(context)
        val sessionToken = SessionToken(
            context,
            ComponentName(context, PlaybackService::class.java)
        )
        val controllerFuture = MediaController.Builder(context, sessionToken).buildAsync()
        controllerFuture.addListener({
            mediaController = controllerFuture.get()
            setupListener()
            restorePersistedQueue()
            startAutoplayMonitor()
        }, MoreExecutors.directExecutor())
    }

    private fun setupListener() {
        mediaController?.addListener(object : Player.Listener {
            override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
                syncQueueFromController()
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isSwitchingMediaQueue) return
                _state.value = _state.value.copy(isPlaying = isPlaying)
                if (!isPlaying) persistQueueSnapshot()
                val song = _state.value.currentSong
                if (isPlaying && song != null) {
                    PhaseTwoManager.addHistory(song, mediaController?.currentPosition ?: 0L)
                }
                if (song != null && !song.isYoutube) {
                    if (reportedSong?.id != song.id) {
                        finishReportedPlayback()
                        reportedSong = song
                        lastReportedPositionMs = mediaController?.currentPosition?.coerceAtLeast(0L) ?: 0L
                        sendPlaybackReport(song, "starting", lastReportedPositionMs)
                    }
                    reportCurrentPlayback(if (isPlaying) "playing" else "paused")
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                _state.value = _state.value.copy(isBuffering = playbackState == Player.STATE_BUFFERING)
                if (playbackState == Player.STATE_ENDED) {
                    if (PhaseTwoManager.onTrackEnded()) return
                    val controller = mediaController ?: return
                    // STATE_ENDED can reset currentPosition; report the full duration
                    // so Navidrome can apply its stopped-state scrobble threshold.
                    val finalPosition = controller.duration.takeIf { it > 0L }
                        ?: controller.currentPosition.coerceAtLeast(0L)
                    finishReportedPlayback(finalPosition)
                    val state = _state.value
                    if (state.repeatMode == Player.REPEAT_MODE_ALL && state.queue.isNotEmpty()) {
                        controller.seekTo(0, 0L)
                        controller.play()
                    } else if (state.isAutoplayEnabled && state.queue.isNotEmpty()) {
                        val lastSong = state.queue.lastOrNull()
                        if (lastSong != null) {
                            SmartAutoplayManager.triggerRefill(lastSong, state.queue)
                        }
                    }
                }
            }

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                Log.e("PlayerManager", "ExoPlayer playback error: ${error.message}", error)
                val song = _state.value.currentSong ?: return
                // Drop cached bytes only when they are unreadable (3000-3999 are parsing errors) or
                // no longer match the file. A network failure must keep them for offline reuse.
                val badData = error.errorCode in 3000..3999 ||
                    error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE
                if (badData && !song.isYoutube) StreamCache.invalidate(song.id)
                val attempts = automaticRetryAttempts[song.id] ?: 0
                if (attempts < 1) {
                    automaticRetryAttempts[song.id] = attempts + 1
                    retryPlayback(song)
                } else {
                    _state.value = _state.value.copy(
                        isRetryingPlayback = false,
                        isBuffering = false,
                        playbackError = "Couldn't play \"${song.title}\". ${error.message ?: "Please try again."}"
                    )
                }
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                if (isSwitchingMediaQueue) return
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT ||
                    reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO
                ) {
                    PhaseTwoManager.onTrackEnded()
                }
                val controller = mediaController
                if (reportedSong != null && reportedSong?.id != mediaItem?.mediaId) {
                    finishReportedPlayback(lastReportedPositionMs)
                }
                syncQueueFromController()
                val index = controller?.currentMediaItemIndex ?: 0
                val queue = _state.value.queue
                val song = if (index in queue.indices) queue[index] else null
                if (song != null) {
                    controller?.takeIf { it.isPlaying }?.let {
                        PhaseTwoManager.addHistory(song, it.currentPosition.coerceAtLeast(0L))
                    }
                }
                if (song != null && !song.isYoutube && reportedSong?.id != song.id) {
                    reportedSong = song
                    lastReportedPositionMs = controller?.currentPosition?.coerceAtLeast(0L) ?: 0L
                    sendPlaybackReport(song, "starting", lastReportedPositionMs)
                    sendPlaybackReport(song, if (controller?.isPlaying == true) "playing" else "paused", lastReportedPositionMs)
                }
                if (song != null) automaticRetryAttempts.remove(song.id)
                CacheManager.markPlayed(song?.id)
                persistQueueSnapshot()
                _state.value = _state.value.copy(
                    currentSong = song,
                    currentIndex = index,
                    duration = mediaController?.duration ?: 0L,
                    playbackError = null,
                    isRetryingPlayback = false,
                    isBuffering = mediaController?.playbackState == Player.STATE_BUFFERING
                )
                // Trigger Smart Autoplay when queue is short
                SmartAutoplayManager.onTrackChanged(song, queue, index)
                // Pre-resolve next YouTube songs
                preResolveUpcoming(index)
            }
        })
    }

    /** Retry the current item manually after an automatic retry has failed. */
    fun retryCurrentPlayback() {
        val song = _state.value.currentSong ?: return
        automaticRetryAttempts.remove(song.id)
        retryPlayback(song)
    }

    private fun retryPlayback(song: Song) {
        val controller = mediaController ?: return
        _state.value = _state.value.copy(playbackError = null, isRetryingPlayback = true, isBuffering = true)
        scope.launch {
            try {
                // Re-resolve expiring YouTube URLs; Navidrome streams are rebuilt from current credentials.
                val uri = if (song.isYoutube) {
                    withContext(Dispatchers.IO) { YoutubeClient.getStreamUrl(song.youtubeId, forceRefresh = true) }
                } else {
                    CacheManager.getPlaybackUri(song.id)
                }
                if (uri.isBlank()) throw IllegalStateException("The audio source returned an empty stream URL.")
                val queue = _state.value.queue.ifEmpty { listOf(song) }
                val index = queue.indexOfFirst { it.id == song.id }.coerceAtLeast(0)
                val resumePosition = if (controller.currentMediaItem?.mediaId == song.id) {
                    controller.currentPosition.coerceAtLeast(0L)
                } else 0L
                val mediaItems = queue.map { queuedSong ->
                    val item = buildMediaItem(queuedSong)
                    if (queuedSong.id == song.id) item.buildUpon().setUri(uri).build() else item
                }
                // Rebuild the timeline as well as the stream URL. The initial YouTube
                // extraction may have failed before the new queue was ever installed.
                controller.setMediaItems(mediaItems, index, resumePosition)
                controller.prepare()
                controller.play()
                _state.value = _state.value.copy(playbackError = null, isRetryingPlayback = false)
            } catch (e: Exception) {
                Log.e("PlayerManager", "Could not retry playback for ${song.id}", e)
                _state.value = _state.value.copy(
                    isRetryingPlayback = false,
                    isBuffering = false,
                    playbackError = "Couldn't reload \"${song.title}\". ${e.localizedMessage ?: "Check your connection and retry."}"
                )
            }
        }
    }

    private fun preResolveUpcoming(currentIndex: Int) {
        val queue = _state.value.queue
        val upcoming = queue.drop(currentIndex + 1).take(3)
        for (song in upcoming) {
            if (song.isYoutube && YoutubeClient.getCachedStreamUrl(song.youtubeId) == null) {
                scope.launch {
                    try {
                        withContext(Dispatchers.IO) { YoutubeClient.getStreamUrl(song.youtubeId) }
                        val controller = mediaController ?: return@launch
                        val mediaIndex = (0 until controller.mediaItemCount)
                            .firstOrNull { controller.getMediaItemAt(it).mediaId == song.id }
                            ?: return@launch
                        // The queue may have been prepared with an empty URI before extraction
                        // finished. Replace that item so it is actually playable when reached.
                        controller.replaceMediaItem(mediaIndex, buildMediaItem(song))
                    } catch (e: Exception) {
                        Log.w("PlayerManager", "Could not prepare upcoming YouTube track ${song.title}: ${e.localizedMessage}")
                    }
                }
            }
        }
    }

    private fun buildMediaItem(s: Song): MediaItem {
        val uri = if (s.isYoutube) {
            val cached = YoutubeClient.getCachedStreamUrl(s.youtubeId)
            if (cached.isNullOrBlank()) {
                Log.w("PlayerManager", "No cached stream URL for: ${s.title}")
            }
            cached ?: ""
        } else {
            CacheManager.getPlaybackUri(s.id)
        }
        return MediaItem.Builder()
            .setMediaId(s.id)
            .setUri(uri)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(s.title)
                    .setArtist(s.artist)
                    .setAlbumTitle(s.album)
                    .setArtworkUri(s.coverArtUrl(500)?.let { Uri.parse(it) })
                    .build()
            )
            .build()
    }

    fun shufflePlay(songs: List<Song>) {
        if (songs.isEmpty()) return
        originalQueue = songs
        val shuffled = songs.shuffled()
        playSong(shuffled.first(), shuffled, isShuffled = true)
    }

    fun playSong(song: Song, queue: List<Song>, isShuffled: Boolean = false) {
        val controller = mediaController ?: return
        if (!isShuffled) originalQueue = queue

        val startIndex = queue.indexOfFirst { it.id == song.id }.coerceAtLeast(0)
        // A fresh playback request supersedes any queue switch still resolving remote URLs.
        mediaQueueSwitchGeneration++
        isSwitchingMediaQueue = false
        PhaseTwoManager.startNewMediaQueue(
            PhaseTwoManager.QueueSnapshot(
                songs = queue,
                currentIndex = startIndex,
                positionMs = 0L,
                repeatMode = controller.repeatMode,
                shuffled = isShuffled,
                wasPlaying = true,
                originalQueue = if (isShuffled && originalQueue.isNotEmpty()) originalQueue else queue
            ),
            song.album?.takeIf { it.isNotBlank() }
                ?: song.artist?.takeIf { it.isNotBlank() }?.let { "$it mix" }
                ?: "Music queue"
        )
        val hasYoutube = queue.any { it.isYoutube }
        if (hasYoutube) {
            controller.pause()
            _state.value = _state.value.copy(
                currentSong = song,
                queue = queue,
                currentIndex = startIndex,
                isPlaying = false,
                isLoadingYoutube = true,
                isBuffering = true,
                playbackError = null,
                isRetryingPlayback = false,
                isShuffled = isShuffled
            )
            scope.launch {
                try {
                    val toResolve = queue.filterIndexed { i, item ->
                        item.isYoutube && i >= startIndex && i < startIndex + 4
                    }
                    val resolutionResults = toResolve.map { item ->
                        async(Dispatchers.IO) {
                            item.id to runCatching { YoutubeClient.getStreamUrl(item.youtubeId) }
                        }
                    }.awaitAll().toMap()

                    if (song.isYoutube) {
                        val currentResult = resolutionResults[song.id]
                            ?: runCatching { YoutubeClient.getStreamUrl(song.youtubeId) }
                        currentResult.getOrElse { throw it }
                    }

                    val mediaItems = queue.map { buildMediaItem(it) }
                    controller.setMediaItems(mediaItems, startIndex, 0L)
                    controller.prepare()
                    controller.play()

                    _state.value = _state.value.copy(
                        currentSong = song,
                        queue = queue,
                        currentIndex = startIndex,
                        isPlaying = true,
                        isShuffled = isShuffled,
                        isLoadingYoutube = false,
                        isBuffering = controller.playbackState == Player.STATE_BUFFERING,
                        playbackError = null,
                        isRetryingPlayback = false
                    )
                    SmartAutoplayManager.onTrackChanged(song, queue, startIndex)

                    val remaining = queue.filterIndexed { i, item ->
                        item.isYoutube && (i < startIndex || i >= startIndex + 4)
                    }
                    for (item in remaining) {
                        scope.launch(Dispatchers.IO) {
                            try { YoutubeClient.getStreamUrl(item.youtubeId) } catch (e: Exception) {
                                Log.w("PlayerManager", "Could not pre-resolve queued YouTube track ${item.title}: ${e.localizedMessage}")
                            }
                        }
                    }
                } catch (e: Exception) {
                    Log.e("PlayerManager", "Failed to prepare YouTube playback for ${song.title}", e)
                    _state.value = _state.value.copy(
                        isPlaying = false,
                        isLoadingYoutube = false,
                        isBuffering = false,
                        isRetryingPlayback = false,
                        playbackError = "Couldn't load YouTube audio for \"${song.title}\". ${e.cause?.localizedMessage ?: e.localizedMessage ?: "Try again later."}"
                    )
                }
            }
        } else {
            val mediaItems = queue.map { buildMediaItem(it) }
            controller.setMediaItems(mediaItems, startIndex, 0L)
            controller.prepare()
            controller.play()

            _state.value = _state.value.copy(
                currentSong = song,
                queue = queue,
                currentIndex = startIndex,
                isPlaying = true,
                isShuffled = isShuffled,
                isBuffering = controller.playbackState == Player.STATE_BUFFERING,
                playbackError = null,
                isRetryingPlayback = false
            )
            SmartAutoplayManager.onTrackChanged(song, queue, startIndex)
        }
    }

    fun playNext(song: Song) {
        val controller = mediaController ?: return
        val currentQueue = _state.value.queue.toMutableList()
        val currentIndex = controller.currentMediaItemIndex
        val insertIndex = currentIndex + 1

        if (song.isYoutube) {
            scope.launch {
                try {
                    YoutubeClient.getStreamUrl(song.youtubeId)
                } catch (_: Exception) {}
                val mediaItem = buildMediaItem(song)
                controller.addMediaItem(insertIndex, mediaItem)
                currentQueue.add(insertIndex, song)
                _state.value = _state.value.copy(queue = currentQueue)
                persistQueueSnapshot()
            }
        } else {
            val mediaItem = buildMediaItem(song)
            controller.addMediaItem(insertIndex, mediaItem)
            currentQueue.add(insertIndex, song)
            _state.value = _state.value.copy(queue = currentQueue)
            persistQueueSnapshot()
        }
    }

    /**
     * Append Navidrome tracks to the actual Media3 timeline, then rebuild the
     * UI queue from that timeline. The controller timeline is the source of truth.
     */
    suspend fun addAutoplaySongs(songs: List<Song>): List<Song> {
        val controller = mediaController ?: run {
            Log.e("PlayerManager", "Auto-queue rejected: MediaController is not connected")
            return emptyList()
        }
        syncQueueFromController()
        val stateQueue = _state.value.queue
        val controllerIds = (0 until controller.mediaItemCount)
            .mapNotNull { controller.getMediaItemAt(it).mediaId.takeIf(String::isNotBlank) }
            .toSet()
        val existingIds = controllerIds + stateQueue.map { it.id }
        val additions = songs.filter { !it.isYoutube && it.id !in existingIds }
        if (additions.isEmpty()) {
            Log.w("PlayerManager", "Auto-queue rejected: no new Navidrome tracks")
            return emptyList()
        }

        try {
            // MediaController commands cross the session boundary; the timeline
            // callback can arrive after addMediaItems() returns. Verify asynchronously.
            controller.addMediaItems(additions.map { buildMediaItem(it) })
            _state.value = _state.value.copy(queue = stateQueue + additions)

            withTimeoutOrNull(3_000L) {
                while (true) {
                    syncQueueFromController(additions)
                    val liveIds = (0 until controller.mediaItemCount)
                        .map { controller.getMediaItemAt(it).mediaId }.toSet()
                    if (additions.all { it.id in liveIds }) break
                    delay(100L)
                }
            }

            syncQueueFromController(additions)
            val liveIds = (0 until controller.mediaItemCount)
                .map { controller.getMediaItemAt(it).mediaId }.toSet()
            val confirmed = additions.filter { it.id in liveIds }
            Log.i("PlayerManager", "Auto-queue confirmed \${confirmed.size}/\${additions.size}; timeline=\${controller.mediaItemCount}, state=\${_state.value.queue.size}")
            if (confirmed.isEmpty()) {
                Log.e("PlayerManager", "MediaController timeline did not contain any requested autoplay IDs after timeout")
            }
            return confirmed
        } catch (e: Exception) {
            syncQueueFromController()
            Log.e("PlayerManager", "Auto-queue insertion failed: \${e.message}", e)
            return emptyList()
        }
    }

    private fun syncQueueFromController(extraSongs: List<Song> = emptyList()) {
        val controller = mediaController ?: return
        val knownSongs = _state.value.queue.associateBy { it.id }.toMutableMap()
        _state.value.currentSong?.let { knownSongs[it.id] = it }
        extraSongs.forEach { knownSongs[it.id] = it }
        val synchronized = (0 until controller.mediaItemCount).mapNotNull { index ->
            val item = controller.getMediaItemAt(index)
            val id = item.mediaId
            if (id.isBlank()) return@mapNotNull null
            knownSongs[id] ?: Song(
                id = id,
                title = item.mediaMetadata.title?.toString().orEmpty(),
                artist = item.mediaMetadata.artist?.toString()
            )
        }
        val index = controller.currentMediaItemIndex
        val current = synchronized.getOrNull(index)
        _state.value = _state.value.copy(
            queue = synchronized,
            currentIndex = index.coerceAtLeast(0),
            currentSong = current ?: _state.value.currentSong
        )
        persistQueueSnapshot()
    }

    fun addToQueue(song: Song) {
        val controller = mediaController ?: return
        val currentQueue = _state.value.queue.toMutableList()

        if (song.isYoutube) {
            scope.launch {
                try {
                    YoutubeClient.getStreamUrl(song.youtubeId)
                } catch (_: Exception) {}
                val mediaItem = buildMediaItem(song)
                controller.addMediaItem(mediaItem)
                currentQueue.add(song)
                _state.value = _state.value.copy(queue = currentQueue)
                persistQueueSnapshot()
            }
        } else {
            val mediaItem = buildMediaItem(song)
            controller.addMediaItem(mediaItem)
            currentQueue.add(song)
            _state.value = _state.value.copy(queue = currentQueue)
            persistQueueSnapshot()
        }
    }

    fun removeFromQueue(index: Int) {
        val controller = mediaController ?: return
        val currentQueue = _state.value.queue.toMutableList()
        if (index !in currentQueue.indices) return
        controller.removeMediaItem(index)
        currentQueue.removeAt(index)
        val newIndex = controller.currentMediaItemIndex
        val newSong = if (newIndex in currentQueue.indices) currentQueue[newIndex] else null
        _state.value = _state.value.copy(
            queue = currentQueue,
            currentIndex = newIndex,
            currentSong = newSong
        )
        persistQueueSnapshot()
    }

    fun playAtIndex(index: Int) {
        val controller = mediaController ?: return
        val queue = _state.value.queue
        if (index !in queue.indices) return
        controller.seekTo(index, 0L)
        controller.play()
    }

    fun toggleShuffle() {
        val controller = mediaController ?: return
        val currentState = _state.value
        val currentSong = currentState.currentSong ?: return

        if (currentState.isShuffled) {
            val restoredQueue = originalQueue
            val newIndex = restoredQueue.indexOfFirst { it.id == currentSong.id }.coerceAtLeast(0)
            val mediaItems = restoredQueue.map { buildMediaItem(it) }
            val position = controller.currentPosition
            controller.setMediaItems(mediaItems, newIndex, position)
            controller.prepare()
            controller.play()
            _state.value = currentState.copy(
                queue = restoredQueue,
                currentIndex = newIndex,
                isShuffled = false
            )
            persistQueueSnapshot()
        } else {
            originalQueue = currentState.queue
            val others = currentState.queue.filterIndexed { i, _ -> i != currentState.currentIndex }.shuffled()
            val shuffledQueue = mutableListOf<Song>()
            shuffledQueue.add(currentSong)
            shuffledQueue.addAll(others)
            val mediaItems = shuffledQueue.map { buildMediaItem(it) }
            val position = controller.currentPosition
            controller.setMediaItems(mediaItems, 0, position)
            controller.prepare()
            controller.play()
            _state.value = currentState.copy(
                queue = shuffledQueue,
                currentIndex = 0,
                isShuffled = true
            )
            persistQueueSnapshot()
        }
    }

    fun moveInQueue(from: Int, to: Int) {
        val controller = mediaController ?: return
        val currentQueue = _state.value.queue.toMutableList()
        if (from !in currentQueue.indices || to !in currentQueue.indices) return
        controller.moveMediaItem(from, to)
        val song = currentQueue.removeAt(from)
        currentQueue.add(to, song)
        val newIndex = controller.currentMediaItemIndex
        _state.value = _state.value.copy(
            queue = currentQueue,
            currentIndex = newIndex
        )
        persistQueueSnapshot()
    }

    private fun persistQueueSnapshot() {
        if (isSwitchingMediaQueue) return
        val controller = mediaController ?: return
        val queue = _state.value.queue
        if (queue.isEmpty()) return
        PhaseTwoManager.saveQueue(
            PhaseTwoManager.QueueSnapshot(
                songs = queue,
                currentIndex = controller.currentMediaItemIndex.coerceIn(0, queue.lastIndex),
                positionMs = controller.currentPosition.coerceAtLeast(0L),
                repeatMode = controller.repeatMode,
                shuffled = _state.value.isShuffled,
                wasPlaying = controller.isPlaying,
                originalQueue = if (_state.value.isShuffled && originalQueue.isNotEmpty()) originalQueue else queue
            )
        )
    }

    private fun restorePersistedQueue() {
        val controller = mediaController ?: return
        if (controller.mediaItemCount > 0) return
        val snapshot = PhaseTwoManager.getActiveQueueSnapshot() ?: return
        if (snapshot.songs.isEmpty()) return
        val index = snapshot.currentIndex.coerceIn(0, snapshot.songs.lastIndex)
        scope.launch {
            // Resolve the current YouTube item and a few upcoming items before rebuilding
            // the timeline; otherwise their saved MediaItems would contain empty URIs.
            snapshot.songs.filterIndexed { itemIndex, song ->
                song.isYoutube && itemIndex in index..(index + 3).coerceAtMost(snapshot.songs.lastIndex)
            }.map { song ->
                async(Dispatchers.IO) { runCatching { YoutubeClient.getStreamUrl(song.youtubeId) } }
            }.awaitAll()
            if (mediaController !== controller || controller.mediaItemCount > 0) return@launch
            val items = snapshot.songs.map { buildMediaItem(it) }
            controller.setMediaItems(items, index, snapshot.positionMs.coerceAtLeast(0L))
            controller.repeatMode = snapshot.repeatMode
            controller.prepare()
            originalQueue = snapshot.originalQueue.orEmpty().ifEmpty { snapshot.songs }
            _state.value = _state.value.copy(
                queue = snapshot.songs,
                currentIndex = index,
                currentSong = snapshot.songs[index],
                repeatMode = snapshot.repeatMode,
                isShuffled = snapshot.shuffled,
                isPlaying = snapshot.wasPlaying
            )
            if (snapshot.wasPlaying) controller.play()
        }
    }

    /** Switch to a saved media queue without creating a new one. Each queue keeps its own position and modes. */
    fun switchMediaQueue(queueId: String) {
        val controller = mediaController ?: return
        val snapshot = PhaseTwoManager.getMediaQueueSnapshot(queueId) ?: return
        if (snapshot.songs.isEmpty()) return
        val index = snapshot.currentIndex.coerceIn(0, snapshot.songs.lastIndex)
        val switchGeneration = ++mediaQueueSwitchGeneration
        scope.launch {
            persistQueueSnapshot()
            isSwitchingMediaQueue = true
            try {
                snapshot.songs.filterIndexed { itemIndex, queuedSong ->
                    queuedSong.isYoutube && itemIndex in index..(index + 3).coerceAtMost(snapshot.songs.lastIndex)
                }.map { queuedSong ->
                    async(Dispatchers.IO) { runCatching { YoutubeClient.getStreamUrl(queuedSong.youtubeId) } }
                }.awaitAll()
                if (mediaController !== controller || switchGeneration != mediaQueueSwitchGeneration) return@launch
                val items = snapshot.songs.map { buildMediaItem(it) }
                controller.setMediaItems(items, index, snapshot.positionMs.coerceAtLeast(0L))
                controller.repeatMode = snapshot.repeatMode
                controller.prepare()
                originalQueue = snapshot.originalQueue.orEmpty().ifEmpty { snapshot.songs }
                _state.value = _state.value.copy(
                    queue = snapshot.songs,
                    currentIndex = index,
                    currentSong = snapshot.songs[index],
                    repeatMode = snapshot.repeatMode,
                    isShuffled = snapshot.shuffled,
                    isPlaying = snapshot.wasPlaying,
                    isLoadingYoutube = false,
                    isBuffering = controller.playbackState == Player.STATE_BUFFERING,
                    playbackError = null,
                    isRetryingPlayback = false
                )
                if (snapshot.wasPlaying) controller.play() else controller.pause()
                PhaseTwoManager.activateMediaQueue(queueId)
                preResolveUpcoming(index)
            } catch (error: Exception) {
                Log.e("PlayerManager", "Could not switch media queue $queueId", error)
                _state.value = _state.value.copy(
                    isLoadingYoutube = false,
                    isBuffering = false,
                    playbackError = "Couldn't restore this queue. ${error.localizedMessage ?: "Try again."}"
                )
            } finally {
                if (switchGeneration == mediaQueueSwitchGeneration) {
                    isSwitchingMediaQueue = false
                    persistQueueSnapshot()
                }
            }
        }
    }

    fun pauseForSleepTimer() {
        mediaController?.pause()
    }

    fun togglePlayPause() {
        val controller = mediaController ?: return
        if (controller.isPlaying) controller.pause() else controller.play()
    }

    fun next() {
        mediaController?.seekToNextMediaItem()
    }

    fun previous() {
        mediaController?.seekToPreviousMediaItem()
    }

    fun toggleRepeatMode() {
        val controller = mediaController ?: return
        val newMode = when (controller.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
        controller.repeatMode = newMode
        _state.value = _state.value.copy(repeatMode = newMode)
        persistQueueSnapshot()
    }

    fun seekTo(position: Long) {
        mediaController?.seekTo(position)
        persistQueueSnapshot()
    }

    fun getCurrentPosition(): Long {
        return mediaController?.currentPosition ?: 0L
    }

    fun getDuration(): Long {
        return mediaController?.duration ?: 0L
    }

    fun requestAutoplayRefill() {
        val current = _state.value.currentSong ?: return
        syncQueueFromController()
        SmartAutoplayManager.triggerRefill(current, _state.value.queue)
    }

    fun toggleAutoplay() {
        val next = SmartAutoplayManager.toggleAutoplay()
        _state.value = _state.value.copy(isAutoplayEnabled = next)
        val curSong = _state.value.currentSong
        if (next && curSong != null) {
            SmartAutoplayManager.triggerRefill(curSong, _state.value.queue)
        }
    }
}
