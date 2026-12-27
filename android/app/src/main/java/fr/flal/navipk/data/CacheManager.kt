package fr.flal.navipk.data

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import fr.flal.navipk.api.Song
import fr.flal.navipk.api.SubsonicClient
import fr.flal.navipk.api.isYoutube
import fr.flal.navipk.api.youtubeId
import fr.flal.navipk.api.youtube.YoutubeClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

enum class DownloadState { DOWNLOADING, DONE, ERROR }

data class DownloadProgress(val downloadedBytes: Long, val totalBytes: Long) {
    val fraction: Float get() = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes).coerceIn(0f, 1f) else 0f
}

data class CacheEntry(
    val songId: String,
    val title: String,
    val artist: String?,
    val album: String?,
    val albumId: String?,
    val coverArt: String?,
    val duration: Int?,
    val suffix: String?,
    val fileName: String,
    val cachedAt: Long,
    // Older index.json files do not contain this field; loadIndex migrates them.
    val lastAccessedAt: Long = cachedAt
)

object CacheManager {

    private lateinit var cacheDir: File
    private lateinit var indexFile: File
    private val gson = Gson()
    private val index = mutableMapOf<String, CacheEntry>()
    private val downloadMutex = Mutex()
    // Downloads must outlive the Compose screen that started them (e.g. closing the player sheet).
    private val downloadScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeDownloads = java.util.concurrent.ConcurrentHashMap<String, kotlinx.coroutines.Job>()
    private val activeCalls = java.util.concurrent.ConcurrentHashMap<String, okhttp3.Call>()
    private val _downloadProgress = MutableStateFlow<Map<String, DownloadProgress>>(emptyMap())
    val downloadProgress: StateFlow<Map<String, DownloadProgress>> = _downloadProgress.asStateFlow()
    private val _downloadTasks = MutableStateFlow<Map<String, Song>>(emptyMap())
    val downloadTasks: StateFlow<Map<String, Song>> = _downloadTasks.asStateFlow()
    @Volatile private var maxCacheSizeBytes: Long = 1024L * 1024L * 1024L
    @Volatile private var currentlyPlayingSongId: String? = null

    private val _cachedSongIds = MutableStateFlow<Set<String>>(emptySet())
    val cachedSongIds: StateFlow<Set<String>> = _cachedSongIds.asStateFlow()

    private val _downloadStates = MutableStateFlow<Map<String, DownloadState>>(emptyMap())
    val downloadStates: StateFlow<Map<String, DownloadState>> = _downloadStates.asStateFlow()
    private val _downloadErrors = MutableStateFlow<Map<String, String>>(emptyMap())
    val downloadErrors: StateFlow<Map<String, String>> = _downloadErrors.asStateFlow()

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .callTimeout(10, TimeUnit.MINUTES)
        .build()

    fun init(context: Context, maxCacheSizeMb: Int = 1024) {
        cacheDir = File(context.filesDir, "audio_cache")
        cacheDir.mkdirs()
        indexFile = File(cacheDir, "index.json")
        setMaxCacheSizeMb(maxCacheSizeMb)
        loadIndex()
        enforceCacheLimit()
    }

    fun setMaxCacheSizeMb(sizeMb: Int) {
        maxCacheSizeBytes = if (sizeMb <= 0) 0L else sizeMb.toLong() * 1024L * 1024L
        enforceCacheLimit()
    }

    private fun loadIndex() {
        if (indexFile.exists()) {
            try {
                val type = object : TypeToken<Map<String, CacheEntry>>() {}.type
                val loaded: Map<String, CacheEntry> = gson.fromJson(indexFile.readText(), type)
                synchronized(index) {
                    index.clear()
                    loaded.forEach { (id, entry) ->
                        // Discard stale index records: otherwise the player marks a missing
                        // audio file as downloaded and disables the Download button.
                        val cachedFile = File(cacheDir, entry.fileName)
                        val fileExists = cachedFile.exists() && cachedFile.length() > 0L
                        // Remove legacy YouTube entries that were marked DONE without checking
                        // whether their contents were actually playable audio.
                        val validYoutubeAudio = if (fileExists && id.startsWith("yt:")) {
                            runCatching { validateYoutubeAudioFile(cachedFile, "") }.isSuccess
                        } else true
                        if (fileExists && validYoutubeAudio) {
                            // Gson leaves newly added primitive fields at zero when loading old files.
                            index[id] = if (entry.lastAccessedAt <= 0L) {
                                entry.copy(lastAccessedAt = entry.cachedAt)
                            } else entry
                        } else if (cachedFile.exists()) {
                            cachedFile.delete()
                        }
                    }
                }
            } catch (_: Exception) {
                synchronized(index) { index.clear() }
            }
        }
        _cachedSongIds.value = synchronized(index) { index.keys.toSet() }
    }

    private fun saveIndex() {
        val snapshot = synchronized(index) { index.toMap() }
        indexFile.writeText(gson.toJson(snapshot))
        _cachedSongIds.value = snapshot.keys
    }

    fun getPlaybackUri(songId: String): String {
        // Prefer a completed offline file for both Navidrome and YouTube tracks.
        val entry = synchronized(index) { index[songId] }
        if (entry != null) {
            val file = File(cacheDir, entry.fileName)
            if (file.exists()) return file.toURI().toString()
        }
        if (songId.startsWith("yt:")) {
            return YoutubeClient.getCachedStreamUrl(songId.removePrefix("yt:")) ?: ""
        }
        return SubsonicClient.getStreamUrl(songId)
    }

    /** Called when Media3 actually transitions to a track, not when a queue is merely prepared. */
    fun markPlayed(songId: String?) {
        currentlyPlayingSongId = songId
        if (songId.isNullOrBlank()) return
        val updated = synchronized(index) {
            val entry = index[songId] ?: return@synchronized false
            index[songId] = entry.copy(lastAccessedAt = System.currentTimeMillis())
            true
        }
        if (updated) saveIndex()
        enforceCacheLimit()
    }

    /** Starts a download independently of any UI/composition lifecycle. */
    fun enqueueDownload(song: Song) {
        if (song.isYoutube) return
        activeDownloads[song.id]?.let { existing ->
            if (existing.isCompleted) activeDownloads.remove(song.id, existing)
            else return
        }
        val job = downloadScope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) { downloadSong(song) }
        if (activeDownloads.putIfAbsent(song.id, job) != null) {
            job.cancel()
            return
        }
        _downloadTasks.value = _downloadTasks.value + (song.id to song)
        job.invokeOnCompletion {
            val wasCurrentJob = activeDownloads.remove(song.id, job)
            if (wasCurrentJob) {
                if (_downloadStates.value[song.id] != DownloadState.ERROR) {
                    _downloadTasks.value = _downloadTasks.value - song.id
                }
                if (_downloadStates.value[song.id] != DownloadState.DOWNLOADING) {
                    _downloadProgress.value = _downloadProgress.value - song.id
                }
            }
        }
        job.start()
    }

    fun cancelDownload(songId: String) {
        activeCalls.remove(songId)?.cancel()
        activeDownloads[songId]?.cancel()
        _downloadStates.value = _downloadStates.value - songId
        _downloadErrors.value = _downloadErrors.value - songId
        _downloadProgress.value = _downloadProgress.value - songId
        _downloadTasks.value = _downloadTasks.value - songId
    }

    fun retryDownload(song: Song) {
        if (song.isYoutube) return
        _downloadErrors.value = _downloadErrors.value - song.id
        _downloadStates.value = _downloadStates.value - song.id
        enqueueDownload(song)
    }

    /** Queues only Navidrome downloads; YouTube downloads are intentionally unsupported. */
    fun enqueueDownloads(songs: List<Song>) {
        songs.filterNot { it.isYoutube }.forEach(::enqueueDownload)
    }

    suspend fun downloadSong(song: Song) {
        if (song.isYoutube) return
        downloadMutex.withLock {
            if (synchronized(index) { index.containsKey(song.id) }) return
            _downloadErrors.value = _downloadErrors.value - song.id
            _downloadStates.value = _downloadStates.value + (song.id to DownloadState.DOWNLOADING)

            var targetFile: File? = null
            var tempFile: File? = null
            try {
                // Use NewPipe's media format instead of guessing from signed URL query parameters.
                val youtubeStream = if (song.isYoutube) {
                    withTimeoutOrNull(90_000L) { YoutubeClient.getDownloadStream(song.youtubeId) }
                        ?: throw IllegalStateException("YouTube took too long to prepare this download. Please retry.")
                } else null
                val url = youtubeStream?.url ?: SubsonicClient.getStreamUrl(song.id)
                val suffix = youtubeStream?.suffix
                    ?: (song.suffix ?: "mp3").lowercase().filter { it.isLetterOrDigit() }.ifBlank { "mp3" }
                val expectedMime = youtubeStream?.mimeType.orEmpty()
                val safeId = song.id.replace(Regex("[^A-Za-z0-9._-]"), "_")
                val fileName = "$safeId.$suffix"
                val target = File(cacheDir, fileName)
                val temp = File(cacheDir, "$fileName.part")
                targetFile = target
                tempFile = temp

                withContext(Dispatchers.IO) {
                    temp.delete()
                    suspend fun downloadFrom(streamUrl: String) {
                        val requestBuilder = Request.Builder().url(streamUrl)
                        if (song.isYoutube) requestBuilder
                            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 Chrome/131.0.0.0 Mobile Safari/537.36")
                            .header("Referer", "https://www.youtube.com/")
                            .header("Origin", "https://www.youtube.com")
                            .header("Accept", "*/*")
                            .header("Accept-Encoding", "identity")
                        val call = httpClient.newCall(requestBuilder.build())
                        activeCalls[song.id] = call
                        try {
                            call.execute().use { response ->
                            if (response.code == 403 && song.isYoutube) throw YoutubeForbiddenException()
                            if (!response.isSuccessful) throw IllegalStateException("Download failed (HTTP ${response.code})")
                            val body = response.body ?: throw IllegalStateException("The server returned an empty audio file")
                            val contentType = body.contentType()?.let { "${it.type}/${it.subtype}" }?.lowercase().orEmpty()
                            if (song.isYoutube && contentType.isNotBlank() && !contentType.startsWith("audio/") &&
                                contentType !in setOf("video/webm", "video/mp4", "application/octet-stream")) {
                                throw IllegalStateException("YouTube returned $contentType instead of audio. The response was rejected.")
                            }
                            val total = body.contentLength()
                            var downloaded = 0L
                            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                            temp.outputStream().buffered().use { output ->
                                body.byteStream().use { input ->
                                    while (true) {
                                        currentCoroutineContext().ensureActive()
                                        val count = input.read(buffer)
                                        if (count < 0) break
                                        output.write(buffer, 0, count)
                                        downloaded += count
                                        _downloadProgress.value = _downloadProgress.value +
                                            (song.id to DownloadProgress(downloaded, total))
                                    }
                                }
                            }
                            }
                        } finally {
                            activeCalls.remove(song.id, call)
                        }
                    }
                    try { downloadFrom(url) }
                    catch (_: YoutubeForbiddenException) {
                        temp.delete()
                        val refreshed = withTimeoutOrNull(90_000L) { YoutubeClient.getDownloadStream(song.youtubeId) }
                            ?: throw IllegalStateException("YouTube took too long to refresh the download URL.")
                        downloadFrom(refreshed.url)
                    }
                    currentCoroutineContext().ensureActive()
                    if (!temp.exists() || temp.length() < 1024L) throw IllegalStateException("The response is too small to be a valid audio file.")
                    if (song.isYoutube) validateYoutubeAudioFile(temp, expectedMime)
                    if (target.exists() && !target.delete()) throw IllegalStateException("Could not replace the existing cached file")
                    if (!temp.renameTo(target)) throw IllegalStateException("Could not finalize the downloaded audio file")
                    currentCoroutineContext().ensureActive()
                }

                val now = System.currentTimeMillis()
                val entry = CacheEntry(
                    songId = song.id,
                    title = song.title,
                    artist = song.artist,
                    album = song.album,
                    albumId = song.albumId,
                    coverArt = song.coverArt,
                    duration = song.duration,
                    suffix = suffix,
                    fileName = fileName,
                    cachedAt = now,
                    lastAccessedAt = now
                )
                synchronized(index) { index[song.id] = entry }
                saveIndex()
                _downloadStates.value = _downloadStates.value + (song.id to DownloadState.DONE)
                _downloadErrors.value = _downloadErrors.value - song.id
                enforceCacheLimit()
            } catch (e: CancellationException) {
                tempFile?.delete()
                if (!synchronized(index) { index.containsKey(song.id) }) targetFile?.delete()
                throw e
            } catch (e: Exception) {
                tempFile?.delete()
                if (!synchronized(index) { index.containsKey(song.id) }) targetFile?.delete()
                currentCoroutineContext().ensureActive()
                android.util.Log.e("CacheManager", "Download failed for ${song.title} (${song.id})", e)
                _downloadErrors.value = _downloadErrors.value + (song.id to (e.message ?: e.javaClass.simpleName))
                _downloadStates.value = _downloadStates.value + (song.id to DownloadState.ERROR)
            }
        }
    }

    private class YoutubeForbiddenException : Exception()

    /** Parse the temp file before indexing it; HTML/JSON challenge pages are not audio. */
    private fun validateYoutubeAudioFile(file: File, expectedMime: String) {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(file.absolutePath)
            if (extractor.trackCount <= 0) throw IllegalStateException("YouTube download is not a playable media file; it was discarded.")
            val audioMimes = (0 until extractor.trackCount).mapNotNull { i ->
                val f = extractor.getTrackFormat(i)
                if (f.containsKey(MediaFormat.KEY_MIME)) f.getString(MediaFormat.KEY_MIME) else null
            }.filter { it.startsWith("audio/") }
            if (audioMimes.isEmpty()) throw IllegalStateException("YouTube response contains no audio track; it was discarded.")
            if (expectedMime.isNotBlank() && audioMimes.none { it == expectedMime }) {
                android.util.Log.w("CacheManager", "Extracted MIME $expectedMime differs from downloaded tracks $audioMimes")
            }
        } catch (e: IllegalStateException) { throw e }
        catch (e: Exception) { throw IllegalStateException("YouTube download is corrupt or unsupported; it was discarded.", e) }
        finally { extractor.release() }
    }

    suspend fun downloadSongs(songs: List<Song>) {
        for (song in songs) downloadSong(song)
    }

    fun removeSong(songId: String) {
        val entry = synchronized(index) { index.remove(songId) } ?: return
        File(cacheDir, entry.fileName).delete()
        saveIndex()
        _downloadStates.value = _downloadStates.value - songId
    }

    fun clearCache() {
        // Explicit user action means clear every cached entry, including the current one.
        synchronized(index) { index.keys.toList() }.forEach { removeSong(it) }
    }

    fun getCacheSizeBytes(): Long {
        return synchronized(index) { index.values.toList() }.sumOf { entry ->
            File(cacheDir, entry.fileName).let { if (it.exists()) it.length() else 0L }
        }
    }

    fun enforceCacheLimit() {
        val limit = maxCacheSizeBytes
        if (limit > 0L) evictToLimit(limit)
    }

    /** Evicts least-recently-played entries first; the active track is never deleted. */
    fun evictToLimit(maxBytes: Long) {
        if (maxBytes <= 0L || getCacheSizeBytes() <= maxBytes) return
        val protectedId = currentlyPlayingSongId
        val oldestFirst = synchronized(index) { index.values.toList() }
            .filter { it.songId != protectedId }
            .sortedBy { it.lastAccessedAt }
        for (entry in oldestFirst) {
            removeSong(entry.songId)
            if (getCacheSizeBytes() <= maxBytes) break
        }
    }

    fun getCachedSongs(): List<CacheEntry> {
        return synchronized(index) { index.values.sortedByDescending { it.cachedAt } }
    }

    fun toSong(entry: CacheEntry): Song {
        return Song(
            id = entry.songId,
            title = entry.title,
            artist = entry.artist,
            album = entry.album,
            albumId = entry.albumId,
            coverArt = entry.coverArt,
            duration = entry.duration,
            suffix = entry.suffix
        )
    }
}
