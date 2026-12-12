package fr.flal.navipk.player

import android.util.Log
import fr.flal.navipk.api.Song
import fr.flal.navipk.api.SubsonicClient
import fr.flal.navipk.api.isYoutube
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * A cached, paginated index of the signed-in user's Navidrome library.
 * Uses the same empty-search catalogue strategy as the Python reference,
 * rather than indexing only 500 random tracks.
 */
object NavidromeCatalogIndex {
    private const val TAG = "NavidromeCatalogIndex"
    private const val PAGE_SIZE = 500
    private const val CACHE_EXPIRY_MS = 10 * 60 * 1000L
    private const val FUZZY_CUTOFF = 0.88

    private val catalogMutex = Mutex()
    @Volatile private var localCatalog: List<Song> = emptyList()
    @Volatile private var lastIndexedTime = 0L

    suspend fun getOrLoadCatalog(forceRefresh: Boolean = false): List<Song> =
        withContext(Dispatchers.IO) {
            if (!forceRefresh && localCatalog.isNotEmpty() &&
                System.currentTimeMillis() - lastIndexedTime < CACHE_EXPIRY_MS
            ) return@withContext localCatalog

            catalogMutex.withLock {
                if (!forceRefresh && localCatalog.isNotEmpty() &&
                    System.currentTimeMillis() - lastIndexedTime < CACHE_EXPIRY_MS
                ) return@withLock localCatalog

                val loaded = loadAllSongs()
                if (loaded.isNotEmpty()) {
                    localCatalog = loaded.filterNot { it.isYoutube }.distinctBy { it.id }
                    lastIndexedTime = System.currentTimeMillis()
                    Log.i(TAG, "Cached ${localCatalog.size} Navidrome tracks")
                } else {
                    Log.w(TAG, "Full library search returned no songs; keeping previous cache")
                }
                localCatalog
            }
        }

    private suspend fun loadAllSongs(): List<Song> {
        // Navidrome's search3 empty-query behavior returns the user's library.
        // Some server versions behave better with a literal pair of quotes.
        for (query in listOf("", "\"\"")) {
            val all = mutableListOf<Song>()
            var offset = 0
            try {
                while (true) {
                    val response = SubsonicClient.getApi().search3(
                        query = query,
                        artistCount = 0,
                        albumCount = 0,
                        songCount = PAGE_SIZE,
                        songOffset = offset
                    )
                    val page = response.subsonicResponse.searchResult3?.song.orEmpty()
                    all.addAll(page)
                    if (page.size < PAGE_SIZE) break
                    offset += PAGE_SIZE
                    // Guard against a server ignoring songOffset and repeating a page.
                    if (offset > 100_000) break
                }
                if (all.isNotEmpty()) return all
            } catch (e: Exception) {
                Log.w(TAG, "Library page load failed for query '$query': ${e.message}", e)
            }
        }
        return emptyList()
    }

    /**
     * Resolve a YouTube Music candidate using Navidrome's own indexed search.
     * This mirrors the reference Python flow: search3 by candidate title, then
     * accept only an exact normalized title match (never a fuzzy wrong song).
     */
    suspend fun searchNavidrome(
        title: String,
        artist: String? = null,
        duration: Int? = null
    ): Song? = withContext(Dispatchers.IO) {
        val variants = TitleNormalizer.variants(title)
        if (variants.isEmpty()) return@withContext null
        searchLive(variants, title, artist, duration)
    }

    private fun rankMatches(
        songs: List<Song>,
        title: String,
        artist: String?,
        duration: Int?
    ): List<Song> = songs.sortedByDescending { song ->
        TitleNormalizer.scoreMatch(title, artist, duration, song.title, song.artist, song.duration)
    }

    private suspend fun searchLive(
        variants: List<String>,
        rawTitle: String,
        artist: String?,
        duration: Int?
    ): Song? {
        val queries = linkedSetOf<String>().apply {
            add(rawTitle)
            addAll(variants)
        }

        val exactMatches = LinkedHashMap<String, Song>()
        for (query in queries) {
            try {
                var offset = 0
                while (offset < 300) {
                    val response = SubsonicClient.getApi().search3(
                        query = query,
                        artistCount = 0,
                        albumCount = 0,
                        songCount = 100,
                        songOffset = offset
                    )
                    val page = response.subsonicResponse.searchResult3?.song.orEmpty()
                    for (song in page) {
                        if (song.isYoutube) continue
                        val songVariants = TitleNormalizer.variants(song.title)
                        if (songVariants.any { it in variants }) exactMatches.putIfAbsent(song.id, song)
                    }
                    if (page.size < 100) break
                    offset += page.size
                }
            } catch (e: Exception) {
                Log.w(TAG, "Navidrome title search failed for '$query': ${e.message}", e)
            }
            if (exactMatches.isNotEmpty()) break
        }

        return exactMatches.values
            .sortedByDescending { song ->
                TitleNormalizer.scoreMatch(rawTitle, artist, duration, song.title, song.artist, song.duration)
            }
            .firstOrNull()
    }

    fun clear() {
        localCatalog = emptyList()
        lastIndexedTime = 0L
    }
}
