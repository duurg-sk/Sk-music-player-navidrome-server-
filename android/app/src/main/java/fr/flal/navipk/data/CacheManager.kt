package fr.flal.navipk.data

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import fr.flal.navipk.api.Song
import fr.flal.navipk.api.SubsonicClient
import fr.flal.navipk.api.isYoutube
import fr.flal.navipk.api.youtube.YoutubeClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

enum class DownloadState { DOWNLOADING, DONE, ERROR }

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
    @Volatile private var maxCacheSizeBytes: Long = 1024L * 1024L * 1024L
    @Volatile private var currentlyPlayingSongId: String? = null

    private val _cachedSongIds = MutableStateFlow<Set<String>>(emptySet())
    val cachedSongIds: StateFlow<Set<String>> = _cachedSongIds.asStateFlow()

    private val _downloadStates = MutableStateFlow<Map<String, DownloadState>>(emptyMap())
    val downloadStates: StateFlow<Map<String, DownloadState>> = _downloadStates.asStateFlow()

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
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
                        // Gson leaves newly added primitive fields at zero when loading old files.
                        index[id] = if (entry.lastAccessedAt <= 0L) {
                            entry.copy(lastAccessedAt = entry.cachedAt)
                        } else entry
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
        if (songId.startsWith("yt:")) {
            return YoutubeClient.getCachedStreamUrl(songId.removePrefix("yt:")) ?: ""
        }
        val entry = synchronized(index) { index[songId] }
        if (entry != null) {
            val file = File(cacheDir, entry.fileName)
            if (file.exists()) return file.toURI().toString()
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

    suspend fun downloadSong(song: Song) {
        // YouTube URLs are temporary stream URLs, not Navidrome file IDs. They must not enter this cache.
        if (song.isYoutube) {
            _downloadStates.value = _downloadStates.value - song.id
            return
        }

        downloadMutex.withLock {
            if (synchronized(index) { index.containsKey(song.id) }) return
            _downloadStates.value = _downloadStates.value + (song.id to DownloadState.DOWNLOADING)

            val suffix = (song.suffix ?: "mp3").lowercase().filter { it.isLetterOrDigit() }.ifBlank { "mp3" }
            val safeId = song.id.replace(Regex("[^A-Za-z0-9._-]"), "_")
            val fileName = "$safeId.$suffix"
            val targetFile = File(cacheDir, fileName)
            val tempFile = File(cacheDir, "$fileName.part")

            try {
                val url = SubsonicClient.getStreamUrl(song.id)
                withContext(Dispatchers.IO) {
                    tempFile.delete()
                    val request = Request.Builder().url(url).build()
                    val response = httpClient.newCall(request).execute()
                    response.use { resp ->
                        if (!resp.isSuccessful) throw IllegalStateException("Download failed (HTTP ${resp.code})")
                        val body = resp.body ?: throw IllegalStateException("The server returned an empty audio file")
                        body.byteStream().use { input ->
                            tempFile.outputStream().use { output -> input.copyTo(output) }
                        }
                    }
                    if (!tempFile.exists() || tempFile.length() == 0L) {
                        throw IllegalStateException("The downloaded audio file is empty")
                    }
                    if (targetFile.exists() && !targetFile.delete()) {
                        throw IllegalStateException("Could not replace the existing cached file")
                    }
                    if (!tempFile.renameTo(targetFile)) {
                        throw IllegalStateException("Could not finalize the downloaded audio file")
                    }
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
                // Enforce the configured limit after every successful download.
                // The currently playing track is protected from eviction.
                enforceCacheLimit()
            } catch (_: Exception) {
                tempFile.delete()
                if (!synchronized(index) { index.containsKey(song.id) }) targetFile.delete()
                _downloadStates.value = _downloadStates.value + (song.id to DownloadState.ERROR)
            }
        }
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
