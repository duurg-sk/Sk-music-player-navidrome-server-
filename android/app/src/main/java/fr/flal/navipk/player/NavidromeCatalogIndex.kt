package fr.flal.navipk.player

import android.util.Log
import fr.flal.navipk.api.Song
import fr.flal.navipk.api.SubsonicClient
import fr.flal.navipk.api.isYoutube
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Resolves each YouTube Music radio result through Navidrome search3.
 * This follows the reference Python flow and only accepts exact normalized
 * title matches; fuzzy matches are intentionally rejected to avoid queuing
 * a different recording with a similar name.
 */
object NavidromeCatalogIndex {
    private const val TAG = "NavidromeCatalogIndex"
    private const val PAGE_SIZE = 100
    private const val MAX_PAGES_PER_QUERY = 3

    suspend fun searchNavidrome(
        title: String,
        artist: String? = null,
        duration: Int? = null
    ): Song? = withContext(Dispatchers.IO) {
        val variants = TitleNormalizer.variants(title)
        if (variants.isEmpty()) return@withContext null

        val queries = linkedSetOf<String>().apply {
            add(title)
            addAll(variants)
        }
        val matches = LinkedHashMap<String, Song>()

        for (query in queries) {
            var offset = 0
            var pageNumber = 0
            try {
                while (pageNumber < MAX_PAGES_PER_QUERY) {
                    val response = SubsonicClient.getApi().search3(
                        query = query,
                        artistCount = 0,
                        albumCount = 0,
                        songCount = PAGE_SIZE,
                        songOffset = offset
                    )
                    val body = response.subsonicResponse
                    if (body.status != "ok") {
                        throw IllegalStateException(body.error?.message ?: "Navidrome search returned ${body.status}")
                    }
                    val page = body.searchResult3?.song.orEmpty()
                    page.filterNot { it.isYoutube }.forEach { song ->
                        if (TitleNormalizer.variants(song.title).any { it in variants }) {
                            matches.putIfAbsent(song.id, song)
                        }
                    }
                    pageNumber++
                    if (page.size < PAGE_SIZE) break
                    offset += page.size
                }
            } catch (e: Exception) {
                Log.w(TAG, "Navidrome search failed for '$query': ${e.message}", e)
            }
            if (matches.isNotEmpty()) break
        }

        val best = matches.values.maxByOrNull { song ->
            TitleNormalizer.scoreMatch(title, artist, duration, song.title, song.artist, song.duration)
        }
        Log.d(TAG, "Title '$title': exact matches=${matches.size}, selected=${best?.title}")
        best
    }

    /** Retained for callers that clear caches on logout; searches are uncached. */
    fun clear() = Unit
}
