package fr.flal.navipk.player

import android.util.Log
import fr.flal.navipk.api.Song
import fr.flal.navipk.api.SubsonicClient
import fr.flal.navipk.api.isYoutube
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Indexes the Navidrome library catalogue locally and provides candidate matching
 * based on the Python script's search_navidrome logic.
 */
object NavidromeCatalogIndex {
    private const val TAG = "NavidromeCatalogIndex"
    private val localCatalog = mutableListOf<Song>()
    private var isIndexing = false
    private var lastIndexedTime = 0L
    private const val CACHE_EXPIRY_MS = 30 * 60 * 1000L // 30 minutes

    /**
     * Preloads or retrieves the cached Navidrome catalogue.
     */
    suspend fun getOrLoadCatalog(): List<Song> = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        if (localCatalog.isNotEmpty() && (now - lastIndexedTime < CACHE_EXPIRY_MS)) {
            return@withContext synchronized(localCatalog) { localCatalog.toList() }
        }
        if (isIndexing) {
            return@withContext synchronized(localCatalog) { localCatalog.toList() }
        }

        isIndexing = true
        try {
            val res = SubsonicClient.getApi().getRandomSongs(size = 500)
            val songs = res.subsonicResponse.randomSongs?.song
            if (!songs.isNullOrEmpty()) {
                synchronized(localCatalog) {
                    localCatalog.clear()
                    localCatalog.addAll(songs.filter { !it.isYoutube })
                    lastIndexedTime = System.currentTimeMillis()
                }
                Log.d(TAG, "Indexed ${localCatalog.size} songs from Navidrome library")
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to index catalogue: ${e.message}")
        } finally {
            isIndexing = false
        }

        synchronized(localCatalog) { localCatalog.toList() }
    }

    /**
     * Searches the local index and Navidrome API for a song matching the candidate.
     * Matches normalized title as primary signal, artist and duration as secondary signals.
     */
    suspend fun searchNavidrome(
        title: String,
        artist: String? = null,
        duration: Int? = null
    ): Song? = withContext(Dispatchers.IO) {
        val wantedTitle = TitleNormalizer.cleanTitle(title)
        if (wantedTitle.isBlank()) return@withContext null

        // 1. Check local catalog index
        val catalog = getOrLoadCatalog()
        val exactMatches = catalog.filter { TitleNormalizer.cleanTitle(it.title) == wantedTitle }

        if (exactMatches.isNotEmpty()) {
            if (exactMatches.size == 1) return@withContext exactMatches[0]
            // Multiple tracks share the exact normalized title -> rank using artist & duration
            val best = exactMatches.maxByOrNull { song ->
                TitleNormalizer.scoreMatch(
                    candidateTitle = title,
                    candidateArtist = artist,
                    candidateDurationSec = duration,
                    songTitle = song.title,
                    songArtist = song.artist,
                    songDurationSec = song.duration
                )
            }
            if (best != null) return@withContext best
        }

        // 2. Fall back to Navidrome search3 API for both clean title and raw title (Python reference logic)
        val queries = linkedSetOf(wantedTitle, title)
        for (query in queries) {
            if (query.isBlank()) continue
            try {
                val res = SubsonicClient.getApi().search3(
                    query = query,
                    artistCount = 5,
                    albumCount = 5,
                    songCount = 100
                )
                val songs = res.subsonicResponse.searchResult3?.song ?: emptyList()
                val apiMatches = songs.filter { !it.isYoutube && TitleNormalizer.cleanTitle(it.title) == wantedTitle }

                if (apiMatches.isNotEmpty()) {
                    val best = if (apiMatches.size == 1) apiMatches[0] else {
                        apiMatches.maxByOrNull { song ->
                            TitleNormalizer.scoreMatch(
                                candidateTitle = title,
                                candidateArtist = artist,
                                candidateDurationSec = duration,
                                songTitle = song.title,
                                songArtist = song.artist,
                                songDurationSec = song.duration
                            )
                        } ?: apiMatches[0]
                    }

                    // Cache discovered song into local catalogue
                    synchronized(localCatalog) {
                        if (localCatalog.none { it.id == best.id }) {
                            localCatalog.add(best)
                        }
                    }
                    return@withContext best
                }
            } catch (e: Exception) {
                Log.w(TAG, "Navidrome search API error for query '$query': ${e.message}")
            }
        }

        null
    }

    fun clear() {
        synchronized(localCatalog) {
            localCatalog.clear()
            lastIndexedTime = 0L
        }
    }
}
