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
 * SmartAutoplayManager migrates the Symfonium-style Python auto-queue recommendation
 * logic directly into the native Android app.
 *
 * Core Workflow:
 * 1. Checks current playback state (when remaining queue tracks <= QUEUE_REFILL_THRESHOLD).
 * 2. Formulates query from seed song: (title, artist).
 * 3. Retrieves up to 50 YouTube Music recommendations / watch playlist tracks.
 * 4. Normalizes titles (Unicode NFKC, bracketed strip, non-word strip, casefold) matching Python reference.
 * 5. Matches candidates against the Navidrome library catalogue (using normalized title primary, artist & duration secondary).
 * 6. Enforces deduplication: excludes current song, existing queue tracks, and 60-track recent history.
 * 7. Queues ONLY confirmed Navidrome tracks with stable IDs (never YouTube audio).
 * 8. Optionally saves recommendation batches to playlist "{title} yt recommend" (reusing existing playlist).
 */
object SmartAutoplayManager {
    private const val TAG = "SmartAutoplayManager"
    private const val QUEUE_REFILL_THRESHOLD = 3
    private const val MAX_RECOMMENDATIONS_BATCH = 10
    private const val MAX_RECENT_HISTORY = 60

    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private val mutex = Mutex()

    // State flows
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

    // Deduplication history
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
        _isSaveToPlaylistEnabled.value = enabled
    }

    /**
     * Called by PlayerManager when current track changes or queue progresses.
     */
    fun onTrackChanged(currentSong: Song?, queue: List<Song>, currentIndex: Int) {
        if (currentSong == null) return
        recordPlayed(currentSong.id)

        if (!_isAutoplayEnabled.value || !_isAutoQueueAdditionsAllowed.value) {
            return
        }

        val remainingAhead = (queue.size - 1) - currentIndex
        if (remainingAhead <= QUEUE_REFILL_THRESHOLD) {
            triggerRefill(currentSong, queue)
        }
    }

    /**
     * Triggers a recommendation refill based on the seed song and current queue.
     */
    fun triggerRefill(seedSong: Song, currentQueue: List<Song>) {
        if (_isFetchingAutoplay.value) return

        scope.launch(Dispatchers.IO) {
            mutex.withLock {
                if (_isFetchingAutoplay.value) return@withLock
                _isFetchingAutoplay.value = true

                try {
                    val matchedSongs = handleSong(seedSong, currentQueue)

                    if (matchedSongs.isNotEmpty()) {
                        Log.d(TAG, "Queueing ${matchedSongs.size} Navidrome tracks for seed '${seedSong.title}'")

                        // Add to playback queue on Main thread (Media3 requirement)
                        withContext(Dispatchers.Main) {
                            for (song in matchedSongs) {
                                recentlyRecommendedIds.add(song.id)
                                trimHistory(recentlyRecommendedIds, MAX_RECENT_HISTORY)
                                PlayerManager.addToQueue(song)
                            }
                        }

                        // Optional playlist persistence: f"{title} yt recommend"
                        if (_isSaveToPlaylistEnabled.value) {
                            saveRecommendationsToPlaylist(seedSong.title, matchedSongs)
                        }

                        _lastRefillSummary.value = "Queued ${matchedSongs.size} songs from '${seedSong.title}'"
                    } else {
                        Log.d(TAG, "No matching library songs found for '${seedSong.title}'")
                        _lastRefillSummary.value = "No unqueued library matches for '${seedSong.title}'"
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Refill error: ${e.message}", e)
                    _lastRefillSummary.value = "Auto-queue error: ${e.message}"
                } finally {
                    _isFetchingAutoplay.value = false
                }
            }
        }
    }

    /**
     * Native port of Python handle_song(song):
     * 1. Extracts seed title and artist.
     * 2. Calls YouTube recommendations (get_recommendations).
     * 3. For each candidate, searches Navidrome (search_navidrome).
     * 4. Enforces seen_ids, excluding current song, queue tracks, and recent history.
     * 5. Returns confident Navidrome library matches.
     */
    suspend fun handleSong(seedSong: Song, currentQueue: List<Song>): List<Song> {
        val seedTitle = seedSong.title
        val seedArtist = seedSong.artist ?: ""

        val matched = mutableListOf<Song>()
        val seenIds = HashSet<String>().apply {
            add(seedSong.id)
            addAll(currentQueue.map { it.id })
            addAll(playedHistoryIds)
            addAll(recentlyRecommendedIds)
        }

        // 1. Prefer Navidrome's own similarity endpoint for library tracks.
        // This avoids making queue refill depend on YouTube/NewPipe availability.
        if (!seedSong.isYoutube) {
            try {
                val similarRes = SubsonicClient.getApi().getSimilarSongs2(seedSong.id, 30)
                val similar = similarRes.subsonicResponse.similarSongs2?.song ?: emptyList()
                val vetted = similar.filter { !it.isYoutube && it.id !in seenIds }

                for (song in vetted.take(MAX_RECOMMENDATIONS_BATCH)) {
                    seenIds.add(song.id)
                    matched.add(song)
                }
                Log.d(TAG, "Navidrome similarity returned ${similar.size} tracks; queued candidates: ${matched.size}")
            } catch (e: Exception) {
                Log.w(TAG, "Navidrome getSimilarSongs2 failed for '$seedTitle': ${e.message}", e)
            }
        }

        // 2. Top up (or provide the fallback for YouTube seed tracks) with YouTube
        // recommendations matched back to real songs in the Navidrome library.
        if (matched.size < MAX_RECOMMENDATIONS_BATCH) {
            val recommendations = YoutubeClient.getRecommendations(seedTitle, seedArtist)
            Log.d(TAG, "Retrieved ${recommendations.size} YouTube recommendation candidates for '$seedTitle'")

            for (candidate in recommendations) {
                if (matched.size >= MAX_RECOMMENDATIONS_BATCH) break

                val result = NavidromeCatalogIndex.searchNavidrome(
                    title = candidate.title,
                    artist = candidate.artist,
                    duration = candidate.duration
                ) ?: continue

                if (result.isYoutube || result.id in seenIds) continue

                seenIds.add(result.id)
                matched.add(result)
            }
        }

        return matched
    }

    /**
     * Port of Python playlist behavior:
     * Saves recommendations to playlist named f"{title} yt recommend",
     * reusing existing playlist if one already exists.
     */
    private suspend fun saveRecommendationsToPlaylist(seedTitle: String, matchedSongs: List<Song>) {
        try {
            val playlistName = "$seedTitle yt recommend"
            val playlistsRes = SubsonicClient.getApi().getPlaylists()
            val existingList = playlistsRes.subsonicResponse.playlists?.playlist ?: emptyList()

            var playlistId = existingList.firstOrNull { it.name.equals(playlistName, ignoreCase = true) }?.id

            if (playlistId == null) {
                val createRes = SubsonicClient.getApi().createPlaylist(name = playlistName)
                playlistId = createRes.subsonicResponse.playlist?.id
            }

            if (playlistId != null) {
                for (song in matchedSongs) {
                    try {
                        SubsonicClient.getApi().updatePlaylist(playlistId = playlistId, songIdToAdd = song.id)
                    } catch (_: Exception) {}
                }
                Log.d(TAG, "Updated playlist '$playlistName' with ${matchedSongs.size} tracks")
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error updating playlist: ${e.message}")
        }
    }

    fun recordPlayed(songId: String) {
        playedHistoryIds.add(songId)
        trimHistory(playedHistoryIds, MAX_RECENT_HISTORY)
    }

    private fun trimHistory(set: LinkedHashSet<String>, max: Int) {
        while (set.size > max) {
            val first = set.iterator().next()
            set.remove(first)
        }
    }
}
