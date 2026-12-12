package fr.flal.navipk.player

import android.util.Log
import fr.flal.navipk.api.Song
import fr.flal.navipk.api.SubsonicClient
import fr.flal.navipk.api.isYoutube
import fr.flal.navipk.api.youtube.YoutubeClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Automatic queue refill based on the user's Python workflow:
 * 1. Start from the currently playing Navidrome song.
 * 2. Fetch recommendation candidates.
 * 3. Match candidates against the signed-in Navidrome library.
 * 4. Exclude the current song, tracks already queued, and recently played/recommended IDs.
 * 5. Append only real Navidrome tracks to the Media3 queue.
 *
 * Navidrome credentials are supplied by SubsonicClient, which is configured from
 * the credentials saved at app login. No second login or password prompt is used.
 */
object SmartAutoplayManager {
    private const val TAG = "SmartAutoplayManager"
    private const val QUEUE_REFILL_THRESHOLD = 3
    private const val MAX_RECOMMENDATIONS_BATCH = 10
    private const val MAX_RECENT_HISTORY = 60

    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private val mutex = Mutex()

    private val _isAutoplayEnabled = MutableStateFlow(true)
    val isAutoplayEnabled: StateFlow<Boolean> = _isAutoplayEnabled.asStateFlow()

    private val _isAutoQueueAdditionsAllowed = MutableStateFlow(true)
    val isAutoQueueAdditionsAllowed: StateFlow<Boolean> = _isAutoQueueAdditionsAllowed.asStateFlow()

    private val _isSaveToPlaylistEnabled = MutableStateFlow(false)
    val isSaveToPlaylistEnabled: StateFlow<Boolean> = _isSaveToPlaylistEnabled.asStateFlow()

    private val _isFetchingAutoplay = MutableStateFlow(false)
    val isFetchingAutoplay: StateFlow<Boolean> = _isFetchingAutoplay.asStateFlow()

    private val _lastRefillSummary = MutableStateFlow<String?>(null)
    val lastRefillSummary: StateFlow<String?> = _lastRefillSummary.asStateFlow()

    private val recentlyRecommendedIds = LinkedHashSet<String>()
    private val playedHistoryIds = LinkedHashSet<String>()

    fun setAutoplayEnabled(enabled: Boolean) {
        _isAutoplayEnabled.value = enabled
    }

    fun toggleAutoplay(): Boolean {
        val next = !_isAutoplayEnabled.value
        _isAutoplayEnabled.value = next
        return next
    }

    fun setAutoQueueAdditionsAllowed(allowed: Boolean) {
        _isAutoQueueAdditionsAllowed.value = allowed
    }

    fun setSaveToPlaylistEnabled(enabled: Boolean) {
        // Kept for compatibility with the existing settings screen.
        _isSaveToPlaylistEnabled.value = enabled
    }

    /** Called whenever the active track changes. */
    fun onTrackChanged(currentSong: Song?, queue: List<Song>, currentIndex: Int) {
        if (currentSong == null) return
        recordPlayed(currentSong.id)

        if (!_isAutoplayEnabled.value || !_isAutoQueueAdditionsAllowed.value) {
            Log.d(TAG, "Auto queue disabled: autoplay=${_isAutoplayEnabled.value}, additions=${_isAutoQueueAdditionsAllowed.value}")
            return
        }

        val remainingAhead = (queue.size - 1) - currentIndex
        Log.d(TAG, "Track changed: '${currentSong.title}', queueSize=${queue.size}, index=$currentIndex, remainingAhead=$remainingAhead")
        if (remainingAhead <= QUEUE_REFILL_THRESHOLD) {
            triggerRefill(currentSong, queue)
        }
    }

    fun triggerRefill(seedSong: Song, currentQueue: List<Song>) {
        if (!_isAutoplayEnabled.value || !_isAutoQueueAdditionsAllowed.value) return
        if (_isFetchingAutoplay.value) return

        scope.launch(Dispatchers.IO) {
            mutex.withLock {
                if (_isFetchingAutoplay.value) return@withLock
                _isFetchingAutoplay.value = true
                try {
                    _lastRefillSummary.value = "Fetching YouTube Music radio…"
                    Log.i(TAG, "Starting refill for '${seedSong.title}' with ${currentQueue.size} queue entries")
                    val matchedSongs = handleSong(seedSong, currentQueue)

                    if (matchedSongs.isEmpty()) {
                        Log.w(TAG, "No Navidrome matches found for '${seedSong.title}'")
                        return@withLock
                    }

                    // PlayerManager owns the Media3 controller; append on Main.
                    val accepted = withContext(Dispatchers.Main) {
                        PlayerManager.addAutoplaySongs(matchedSongs)
                    }
                    accepted.forEach { song ->
                        recentlyRecommendedIds.add(song.id)
                        trimHistory(recentlyRecommendedIds, MAX_RECENT_HISTORY)
                    }
                    _lastRefillSummary.value = if (accepted.isNotEmpty()) {
                        "Queued ${accepted.size} songs based on '${seedSong.title}'"
                    } else {
                        "Found ${matchedSongs.size} matches, but player accepted 0 new tracks"
                    }
                    if (accepted.isNotEmpty() && _isSaveToPlaylistEnabled.value) {
                        try {
                            saveRecommendationsToPlaylist(seedSong, accepted)
                            _lastRefillSummary.value = "Queued ${accepted.size} songs and saved them to Navidrome playlist."
                        } catch (e: Exception) {
                            Log.e(TAG, "Queue succeeded but playlist save failed: ${e.message}", e)
                            _lastRefillSummary.value = "Queued ${accepted.size} songs; playlist save failed: ${e.message}"
                        }
                    }
                    Log.i(TAG, "Candidates=${matchedSongs.size}, acceptedByPlayer=${accepted.size}")
                } catch (e: Exception) {
                    Log.e(TAG, "Auto-queue refill failed: ${e.message}", e)
                    val errorMessage = e.message ?: "unknown error"
                    _lastRefillSummary.value = "Auto-queue error: $errorMessage"
                } finally {
                    _isFetchingAutoplay.value = false
                }
            }
        }
    }

    /**
     * Equivalent to Python handle_song(): obtain recommendations, resolve each
     * recommendation to a library item, and return only unique Navidrome songs.
     */
    suspend fun handleSong(seedSong: Song, currentQueue: List<Song>): List<Song> {
        val seenIds = HashSet<String>().apply {
            add(seedSong.id)
            addAll(currentQueue.map { it.id })
            addAll(playedHistoryIds)
            addAll(recentlyRecommendedIds)
        }

        val matched = mutableListOf<Song>()

        // YouTube Music radio candidates are matched against Navidrome. Match them to
        // the user's own Navidrome catalogue before adding anything to the queue.
        _lastRefillSummary.value = "Requesting YouTube Music radio…"
        val recommendations = try {
            YoutubeClient.getRecommendations(seedSong.title, seedSong.artist.orEmpty())
        } catch (e: Exception) {
            _lastRefillSummary.value = "YouTube Music request failed: ${e.message ?: "unknown error"}"
            Log.e(TAG, "Recommendation fetch failed for seed: ${e.message}", e)
            throw e
        }
        _lastRefillSummary.value = "Received ${recommendations.size} YouTube Music candidates; matching Navidrome library…"
        Log.i(TAG, "Received ${recommendations.size} recommendation candidates for '${seedSong.title}'")

        for ((index, candidate) in recommendations.withIndex()) {
            if (matched.size >= MAX_RECOMMENDATIONS_BATCH) break
            try {
                val result = NavidromeCatalogIndex.searchNavidrome(
                    title = candidate.title,
                    artist = candidate.artist,
                    duration = candidate.duration
                )
                if (result == null) {
                    Log.d(TAG, "Candidate ${index + 1} not in Navidrome: '${candidate.title}'")
                    continue
                }
                if (result.isYoutube || result.id in seenIds) {
                    Log.d(TAG, "Candidate skipped (YouTube/duplicate/already played): '${result.title}'")
                    continue
                }

                seenIds.add(result.id)
                matched.add(result)
                Log.d(TAG, "Matched candidate: '${candidate.title}' -> '${result.title}' by ${result.artist}")
            } catch (e: Exception) {
                Log.w(TAG, "Failed matching candidate '${candidate.title}': ${e.message}", e)
            }
        }

        _lastRefillSummary.value = "Matched ${matched.size} Navidrome tracks from ${recommendations.size} YouTube Music candidates."
        Log.i(TAG, "Exact Navidrome title matching produced ${matched.size} unique tracks")
        return matched
    }

    private suspend fun saveRecommendationsToPlaylist(seedSong: Song, songs: List<Song>) {
        val api = SubsonicClient.getApi()
        val playlistName = "${seedSong.title} yt recommend"
        val existing = api.getPlaylists().subsonicResponse.playlists?.playlist
            .orEmpty().firstOrNull { it.name.equals(playlistName, ignoreCase = true) }
        val playlistId = existing?.id ?: run {
            api.createPlaylist(playlistName)
            api.getPlaylists().subsonicResponse.playlists?.playlist
                .orEmpty().firstOrNull { it.name.equals(playlistName, ignoreCase = true) }?.id
                ?: throw IllegalStateException("Navidrome did not return the created playlist")
        }
        val alreadySaved = api.getPlaylist(playlistId).subsonicResponse.playlist?.entry
            .orEmpty().map { it.id }.toSet()
        val toSave = songs.filterNot { it.id in alreadySaved }
        toSave.forEach { api.updatePlaylist(playlistId, it.id) }
        Log.i(TAG, "Saved ${toSave.size} new recommendations to playlist '$playlistName'")
    }

    fun recordPlayed(songId: String) {
        playedHistoryIds.add(songId)
        trimHistory(playedHistoryIds, MAX_RECENT_HISTORY)
    }

    private fun trimHistory(set: LinkedHashSet<String>, max: Int) {
        while (set.size > max) {
            set.remove(set.iterator().next())
        }
    }
}
