package fr.flal.navipk.api.youtube

import android.util.Log
import fr.flal.navipk.api.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import java.util.concurrent.ConcurrentHashMap
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.playlist.PlaylistInfo
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory

object YoutubeClient {

    private const val TAG = "YoutubeClient"

    // Cache: videoUrl -> Pair(streamUrl, expiryTimestamp)
    private val streamUrlCache = ConcurrentHashMap<String, Pair<String, Long>>()
    // Signed YouTube CDN URLs can expire during long app sessions.
    private const val CACHE_DURATION_MS = 20 * 60 * 1000L // 20 minutes
    private const val YTM_API_KEY = "AIzaSyC9XL3ZjWddXya6X74dJoCTL-WEYFDNX30"
    private val ytmHttp = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .callTimeout(40, TimeUnit.SECONDS)
        .build()

    fun init() {
        NewPipe.init(YoutubeDownloader())
    }

    suspend fun search(query: String): List<Song> = withContext(Dispatchers.IO) {
        try {
            val extractor = ServiceList.YouTube.getSearchExtractor(
                query,
                listOf(YoutubeSearchQueryHandlerFactory.MUSIC_SONGS),
                ""
            )
            extractor.fetchPage()
            extractor.initialPage.items
                .filterIsInstance<StreamInfoItem>()
                .map { item ->
                    Song(
                        id = "yt:${item.url}",
                        title = item.name,
                        artist = item.uploaderName,
                        duration = item.duration.toInt(),
                        coverArt = item.thumbnails.lastOrNull()?.url
                    )
                }
        } catch (e: Exception) {
            Log.e(TAG, "Search failed for '$query'", e)
            throw e
        }
    }

    data class RecommendationCandidate(
        val title: String,
        val artist: String,
        val duration: Int = 0
    )

    /**
     * Retrieves YouTube Music recommendations for a seed song title and artist,
     * replicating the Python YTMusic().get_watch_playlist() logic.
     */
    /**
     * Mirrors ytmusicapi: search for the seed video, then call the YouTube Music
     * "next" endpoint with radio params (wAEB) to obtain the actual watch playlist.
     * NewPipe related videos are deliberately NOT used as recommendations.
     */
    suspend fun getRecommendations(title: String, artist: String): List<RecommendationCandidate> =
        withContext(Dispatchers.IO) {
            val query = "$title $artist".trim()
            val context = JSONObject().put("client", JSONObject()
                .put("clientName", "WEB_REMIX")
                .put("clientVersion", "1." + java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US)
                    .format(java.util.Date()) + ".01.00")
                .put("hl", "en")
                .put("gl", "IN")
            ).put("user", JSONObject())

            // Equivalent to ytmusicapi.search(query, filter="songs").
            val searchBody = JSONObject()
                .put("query", query)
                .put("params", "EgWKAQIIAWoMEA4QChADEAQQCRAF")
                .put("context", context)
            val searchRequest = Request.Builder()
                .url("https://music.youtube.com/youtubei/v1/search?alt=json&key=$YTM_API_KEY")
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/120.0.0.0 Mobile Safari/537.36")
                .header("Origin", "https://music.youtube.com")
                .header("Referer", "https://music.youtube.com/")
                .header("Content-Type", "application/json")
                .post(searchBody.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            val searchResponse = ytmHttp.newCall(searchRequest).execute()
            val searchText = searchResponse.body?.string().orEmpty()
            if (!searchResponse.isSuccessful) {
                throw IllegalStateException("YouTube Music song search returned HTTP ${searchResponse.code}: ${searchText.take(250)}")
            }
            val searchRoot = JSONObject(searchText)
            val songRenderers = mutableListOf<JSONObject>()
            collectRenderers(searchRoot, "musicResponsiveListItemRenderer", songRenderers)

            data class Seed(val videoId: String, val title: String, val artist: String)
            val seeds = songRenderers.mapNotNull { renderer ->
                val columns = renderer.optJSONArray("flexColumns") ?: return@mapNotNull null
                val songTitle = columnText(columns, 0)
                val songArtist = columnText(columns, 1).substringBefore(" • ").trim()
                val id = findStringValue(renderer, "videoId")
                if (songTitle.isBlank() || id.isBlank()) null else Seed(id, songTitle, songArtist)
            }
            if (seeds.isEmpty()) {
                throw IllegalStateException("YouTube Music song search returned no parseable song results for '$query'")
            }
            val titleVariants = fr.flal.navipk.player.TitleNormalizer.variants(title)
            val seed = seeds.firstOrNull { candidate ->
                fr.flal.navipk.player.TitleNormalizer.variants(candidate.title).any { it in titleVariants }
            } ?: seeds.maxByOrNull { candidate ->
                fr.flal.navipk.player.TitleNormalizer.scoreMatch(
                    title, artist, null, candidate.title, candidate.artist, null
                )
            }?.takeIf { candidate ->
                fr.flal.navipk.player.TitleNormalizer.scoreMatch(
                    title, artist, null, candidate.title, candidate.artist, null
                ) >= 0.88
            } ?: throw IllegalStateException("YouTube Music search did not return a sufficiently close seed song")

            val videoId = seed.videoId
            val body = JSONObject()
                .put("enablePersistentPlaylistPanel", true)
                .put("isAudioOnly", true)
                .put("tunerSettingValue", "AUTOMIX_SETTING_NORMAL")
                .put("videoId", videoId)
                .put("playlistId", "RDAMVM$videoId")
                .put("params", "wAEB")
                .put("context", context)

            val request = Request.Builder()
                .url("https://music.youtube.com/youtubei/v1/next?alt=json&key=$YTM_API_KEY")
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/120.0.0.0 Mobile Safari/537.36")
                .header("Origin", "https://music.youtube.com")
                .header("Referer", "https://music.youtube.com/")
                .header("Content-Type", "application/json")
                .post(body.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()

            val response = ytmHttp.newCall(request).execute()
            val responseText = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IllegalStateException("YouTube Music returned HTTP ${response.code}: ${responseText.take(300)}")
            }
            var pageRoot = JSONObject(responseText)
            val allRenderers = mutableListOf<JSONObject>()
            collectRenderers(pageRoot, "playlistPanelVideoRenderer", allRenderers)

            // ytmusicapi.get_watch_playlist(limit=100) follows radio continuations.
            var continuation = findStringValue(pageRoot, "continuation")
            var continuationPages = 0
            while (continuation.isNotBlank() && allRenderers.size < 100 && continuationPages < 5) {
                val continuationUrl = request.url.newBuilder()
                    .addQueryParameter("ctoken", continuation)
                    .addQueryParameter("continuation", continuation)
                    .build()
                val continuationRequest = request.newBuilder().url(continuationUrl).build()
                val continuationResponse = ytmHttp.newCall(continuationRequest).execute()
                val continuationText = continuationResponse.body?.string().orEmpty()
                if (!continuationResponse.isSuccessful) {
                    Log.w(TAG, "YouTube Music continuation failed with HTTP \${continuationResponse.code}")
                    break
                }
                pageRoot = JSONObject(continuationText)
                val previousSize = allRenderers.size
                collectRenderers(pageRoot, "playlistPanelVideoRenderer", allRenderers)
                val nextContinuation = findStringValue(pageRoot, "continuation")
                continuationPages++
                if (allRenderers.size == previousSize || nextContinuation.isBlank() || nextContinuation == continuation) break
                continuation = nextContinuation
            }

            val results = LinkedHashMap<String, RecommendationCandidate>()
            for (renderer in allRenderers) {
                val candidateVideoId = renderer.optString("videoId")
                val candidateTitle = renderer.optJSONObject("title")
                    ?.optJSONArray("runs")?.optJSONObject(0)?.optString("text")
                    ?: renderer.optJSONObject("title")?.optString("simpleText").orEmpty()
                if (candidateVideoId.isBlank() || candidateTitle.isBlank() || candidateVideoId == videoId) continue

                val byline = renderer.optJSONObject("longBylineText")
                    ?.optJSONArray("runs")?.let { runs ->
                        (0 until runs.length()).mapNotNull { runs.optJSONObject(it)?.optString("text") }
                            .filter { it.isNotBlank() }
                            .joinToString("")
                    }.orEmpty()
                val durationText = renderer.optJSONObject("lengthText")?.optString("simpleText").orEmpty()
                results.putIfAbsent(
                    candidateVideoId,
                    RecommendationCandidate(
                        title = candidateTitle,
                        artist = byline.substringBefore(" • ").trim(),
                        duration = parseDurationSeconds(durationText)
                    )
                )
                if (results.size >= 100) break
            }

            Log.i(TAG, "YouTube Music radio returned \${results.size} tracks across \${continuationPages + 1} pages for seed '\${seed.title}' ($videoId)")
            if (results.isEmpty()) {
                throw IllegalStateException("YouTube Music watch playlist contained no parseable tracks")
            }
            results.values.toList()
        }

    private fun columnText(columns: JSONArray, index: Int): String {
        val column = columns.optJSONObject(index)
            ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
            ?.optJSONObject("text") ?: return ""
        val runs = column.optJSONArray("runs") ?: return column.optString("simpleText")
        return (0 until runs.length()).mapNotNull { runs.optJSONObject(it)?.optString("text") }
            .joinToString("")
    }

    private fun findStringValue(value: Any?, key: String): String {
        when (value) {
            is JSONObject -> {
                if (value.has(key) && value.opt(key) is String) return value.optString(key)
                val keys = value.keys()
                while (keys.hasNext()) {
                    val found = findStringValue(value.opt(keys.next()), key)
                    if (found.isNotBlank()) return found
                }
            }
            is JSONArray -> {
                for (i in 0 until value.length()) {
                    val found = findStringValue(value.opt(i), key)
                    if (found.isNotBlank()) return found
                }
            }
        }
        return ""
    }

    private fun extractVideoId(url: String): String {
        val uri = android.net.Uri.parse(url)
        return uri.getQueryParameter("v")
            ?: uri.lastPathSegment?.takeIf { it.length == 11 }
            ?: Regex("""(?:youtu\.be/|/shorts/)([A-Za-z0-9_-]{11})""")
                .find(url)?.groupValues?.getOrNull(1).orEmpty()
    }

    private fun parseDurationSeconds(value: String): Int {
        if (value.isBlank()) return 0
        val parts = value.split(":").mapNotNull { it.toIntOrNull() }
        if (parts.isEmpty()) return 0
        return parts.fold(0) { total, part -> total * 60 + part }
    }

    private fun collectRenderers(value: Any?, key: String, output: MutableList<JSONObject>) {
        when (value) {
            is JSONObject -> {
                val keys = value.keys()
                while (keys.hasNext()) {
                    val childKey = keys.next()
                    val child = value.opt(childKey)
                    if (childKey == key && child is JSONObject) output.add(child)
                    else collectRenderers(child, key, output)
                }
            }
            is JSONArray -> for (i in 0 until value.length()) collectRenderers(value.opt(i), key, output)
        }
    }

    suspend fun getStreamUrl(videoUrl: String, forceRefresh: Boolean = false): String = withContext(Dispatchers.IO) {
        if (forceRefresh) streamUrlCache.remove(videoUrl)
        getCachedStreamUrl(videoUrl)?.let { return@withContext it }

        Log.d(TAG, "Resolving fresh stream URL for: $videoUrl")
        val info = try {
            StreamInfo.getInfo(ServiceList.YouTube, videoUrl)
        } catch (e: Exception) {
            Log.e(TAG, "NewPipe could not extract a YouTube stream for $videoUrl", e)
            val detail = e.cause?.localizedMessage ?: e.localizedMessage ?: e.javaClass.simpleName
            throw IllegalStateException("YouTube stream extraction failed: $detail", e)
        }

        Log.d(TAG, "Audio streams: ${info.audioStreams.size}, Video streams: ${info.videoStreams.size}")
        val selectedAudio = info.audioStreams.filter { it.content.isNotBlank() && it.isUrl }
            .sortedByDescending { it.averageBitrate }.firstOrNull()
        val streamUrl = selectedAudio?.content ?: info.videoStreams
            .filter { !it.isVideoOnly && it.content.isNotBlank() && it.isUrl }.firstOrNull()?.content
        if (streamUrl.isNullOrBlank()) throw IllegalStateException("YouTube returned no direct downloadable stream.")
        Log.d(TAG, "Stream URL resolved (${streamUrl.length} chars)")
        streamUrlCache[videoUrl] = Pair(streamUrl, System.currentTimeMillis() + CACHE_DURATION_MS)
        streamUrl
    }

    data class DownloadStream(val url: String, val suffix: String, val mimeType: String)

    /** Extract a fresh direct audio URL and retain NewPipe's authoritative media format. */
    suspend fun getDownloadStream(videoUrl: String): DownloadStream = withContext(Dispatchers.IO) {
        val info = try { StreamInfo.getInfo(ServiceList.YouTube, videoUrl) }
        catch (e: Exception) {
            Log.e(TAG, "Could not extract download stream for $videoUrl", e)
            throw IllegalStateException("YouTube could not prepare this download: ${e.cause?.localizedMessage ?: e.localizedMessage ?: e.javaClass.simpleName}", e)
        }
        val audio = info.audioStreams.filter { it.content.isNotBlank() && it.isUrl }
            .sortedByDescending { it.averageBitrate }.firstOrNull()
            ?: throw IllegalStateException("YouTube did not provide a direct audio-only download stream.")
        val format = audio.format ?: throw IllegalStateException("YouTube did not identify the audio format.")
        val suffix = format.suffix.lowercase().filter { it.isLetterOrDigit() }
        if (suffix.isBlank()) throw IllegalStateException("YouTube returned an unsupported audio format.")
        DownloadStream(audio.content, suffix, format.mimeType)
    }

    data class YouTubePlaylistResult(val name: String, val songs: List<Song>)

    suspend fun getPlaylistSongs(playlistUrl: String): YouTubePlaylistResult = withContext(Dispatchers.IO) {
        try {
            val info = PlaylistInfo.getInfo(ServiceList.YouTube, playlistUrl)
            val allItems = mutableListOf<StreamInfoItem>()
            // First page
            var page = info.relatedItems
            allItems.addAll(page.filterIsInstance<StreamInfoItem>())
            // Pagination
            var nextPage = info.nextPage
            while (nextPage != null) {
                val morePage = PlaylistInfo.getMoreItems(ServiceList.YouTube, playlistUrl, nextPage)
                allItems.addAll(morePage.items.filterIsInstance<StreamInfoItem>())
                nextPage = morePage.nextPage
            }
            val songs = allItems.map { item ->
                Song(
                    id = "yt:${item.url}",
                    title = item.name,
                    artist = item.uploaderName,
                    duration = item.duration.toInt(),
                    coverArt = item.thumbnails.lastOrNull()?.url
                )
            }
            YouTubePlaylistResult(name = info.name, songs = songs)
        } catch (e: Exception) {
            Log.e(TAG, "getPlaylistSongs failed for '$playlistUrl'", e)
            throw e
        }
    }

    fun getCachedStreamUrl(videoUrl: String): String? {
        val cached = streamUrlCache[videoUrl] ?: return null
        return if (System.currentTimeMillis() < cached.second) cached.first else {
            streamUrlCache.remove(videoUrl)
            null
        }
    }
}
