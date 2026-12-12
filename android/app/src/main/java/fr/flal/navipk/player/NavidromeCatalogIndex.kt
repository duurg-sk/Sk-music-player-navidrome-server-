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

    suspend fun searchNavidrome(
        title: String,
        artist: String? = null,
        duration: Int? = null
    ): Song? = withContext(Dispatchers.IO) {
        val variants = TitleNormalizer.variants(title)
        if (variants.isEmpty()) return@withContext null

        val catalog = getOrLoadCatalog()
        if (catalog.isEmpty()) {
            return@withContext searchLive(variants, title, artist, duration)
        }

        val wantedClean = variants.toSet()
        val wantedCompact = variants.map { it.replace(" ", "") }.toSet()

        // 1. Exact normalized title; artist/duration disambiguate duplicates.
        val exact = catalog.filter { song ->
            TitleNormalizer.variants(song.title).any { it in wantedClean }
        }
        if (exact.isNotEmpty()) {
            return@withContext rankMatches(exact, title, artist, duration).first()
        }

        // 2. Match ignoring spaces, hyphens, accents and punctuation.
        val compact = catalog.filter { song ->
            TitleNormalizer.variants(song.title).any {
                it.replace(" ", "") in wantedCompact
            }
        }
        if (compact.isNotEmpty()) {
            return@withContext rankMatches(compact, title, artist, duration).first()
        }

        // 3. Conservative fuzzy matching, equivalent to difflib cutoff=0.88.
        val compactCandidates = catalog.mapNotNull { song ->
            val best = TitleNormalizer.variants(song.title)
                .map { TitleNormalizer.similarity(it.replace(" ", ""), wantedCompact.first()) }
                .maxOrNull() ?: 0.0
            if (best >= FUZZY_CUTOFF) song to best else null
        }
        val bestFuzzy = compactCandidates
            .sortedByDescending { it.second }
            .take(5)
            .map { it.first }
        if (bestFuzzy.isNotEmpty()) {
            return@withContext rankMatches(bestFuzzy, title, artist, duration).first()
        }

        // The catalogue is complete, but do a live query for unusual Navidrome
        // search implementations and tracks added while the cache was being built.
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
            addAll(variants)
            add(rawTitle)
            variants.firstOrNull()?.split(" ")
                ?.maxByOrNull { it.length }
                ?.takeIf { it.length >= 3 }
                ?.let(::add)
        }

        for (query in queries) {
            try {
                val response = SubsonicClient.getApi().search3(
                    query = query,
                    artistCount = 0,
                    albumCount = 0,
                    songCount = 100
                )
                val songs = response.subsonicResponse.searchResult3?.song.orEmpty()
                    .filterNot { it.isYoutube }
                val ranked = rankMatches(
                    songs.filter { candidate ->
                        TitleNormalizer.variants(candidate.title).any { candidateVariant ->
                            variants.any { wanted ->
                                candidateVariant == wanted ||
                                    candidateVariant.replace(" ", "") == wanted.replace(" ", "") ||
                                    TitleNormalizer.similarity(
                                        candidateVariant.replace(" ", ""),
                                        wanted.replace(" ", "")
                                    ) >= FUZZY_CUTOFF
                            }
                        }
                    },
                    rawTitle,
                    artist,
                    duration
                )
                if (ranked.isNotEmpty()) return ranked.first()
            } catch (e: Exception) {
                Log.w(TAG, "Live Navidrome search failed for '$query': ${e.message}")
            }
        }
        return null
    }

    fun clear() {
        localCatalog = emptyList()
        lastIndexedTime = 0L
    }
}
