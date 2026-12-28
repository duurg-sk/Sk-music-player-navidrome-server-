package fr.flal.navipk.data

import android.content.Context
import com.google.gson.JsonParser
import fr.flal.navipk.api.Song
import fr.flal.navipk.api.SubsonicClient
import fr.flal.navipk.api.isYoutube
import fr.flal.navipk.player.LrcParser
import fr.flal.navipk.player.LyricLine
import fr.flal.navipk.search.LyricsMatch
import fr.flal.navipk.search.LyricsSearchEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

data class LyricsHit(val song: Song, val match: LyricsMatch)

/** Local song metadata, lyrics and play history for the signed-in account. */
object MusicLibrary {
    private const val PAGE_SIZE = 500
    private const val SYNC_AFTER_MS = 12 * 3_600_000L
    private const val LYRICS_REFRESH_MS = 7 * 86_400_000L
    private const val MISSING_RETRY_MS = 86_400_000L

    private lateinit var appContext: Context
    @Volatile private var db: SmartDb? = null
    private var account = ""

    private val engine = LyricsSearchEngine()
    private val indexMutex = Mutex()
    @Volatile private var indexLoaded = false
    private val syncMutex = Mutex()

    /** Bumped when lyrics change so open searches can refresh. */
    private val _revision = MutableStateFlow(0)
    val revision: StateFlow<Int> = _revision

    /** Safe to call repeatedly; reopens the database when the account changes. */
    @Synchronized
    fun open(context: Context, serverUrl: String, username: String) {
        appContext = context.applicationContext
        val id = MessageDigest.getInstance("SHA-256")
            .digest("${serverUrl.trimEnd('/')}|$username".toByteArray())
            .take(8).joinToString("") { "%02x".format(it) }
        if (id == account && db != null) return
        db?.close()
        account = id
        db = SmartDb(appContext, "smart_$id.db")
        engine.clear()
        indexLoaded = false
    }

    val accountId: String get() = account

    private fun database(): SmartDb = db ?: throw IllegalStateException("Sign in to use the local library.")

    // Metadata cache

    suspend fun cachedSongs(): List<Song> = withContext(Dispatchers.IO) { db?.songs().orEmpty() }

    fun lastSyncAt(): Long = appContext.getSharedPreferences("smart_library", Context.MODE_PRIVATE)
        .getLong("synced_$account", 0L)

    private fun setLastSync(at: Long) {
        appContext.getSharedPreferences("smart_library", Context.MODE_PRIVATE).edit().putLong("synced_$account", at).apply()
    }

    fun needsSync(): Boolean = (db?.songCount() ?: 0) == 0 || System.currentTimeMillis() - lastSyncAt() > SYNC_AFTER_MS

    /** Replaces the metadata cache with the server's catalogue. Audio is never downloaded. */
    suspend fun sync(): List<Song> = syncMutex.withLock {
        withContext(Dispatchers.IO) {
            val target = database()
            val all = LinkedHashMap<String, Song>()
            var offset = 0
            while (true) {
                currentCoroutineContext().ensureActive()
                val body = SubsonicClient.getApi()
                    .search3(query = "", artistCount = 0, albumCount = 0, songCount = PAGE_SIZE, songOffset = offset)
                    .subsonicResponse
                if (body.status != "ok") {
                    throw IllegalStateException(body.error?.message ?: "The server could not load the song catalogue.")
                }
                val page = body.searchResult3?.song.orEmpty()
                val before = all.size
                page.forEach { all.putIfAbsent(it.id, it) }
                if (page.size < PAGE_SIZE || all.size == before) break
                offset += page.size
            }
            // Keep the previous cache if the server unexpectedly returns nothing.
            if (all.isNotEmpty()) {
                target.replaceSongs(all.values.toList())
                setLastSync(System.currentTimeMillis())
            }
            all.values.toList()
        }
    }

    // Lyrics cache

    private fun toLines(body: String, synced: Boolean): List<LyricLine> =
        if (synced) LrcParser.parse(body)
        else body.lineSequence().map { LyricLine(Long.MAX_VALUE, it.trim()) }.filter { it.text.isNotEmpty() }.toList()

    private fun toLrc(lines: List<LyricLine>): String = lines.joinToString("\n") {
        "[%02d:%02d.%03d]%s".format(java.util.Locale.ROOT, it.timeMs / 60_000, (it.timeMs / 1000) % 60, it.timeMs % 1000, it.text)
    }

    /** Cached lines, or null when nothing has been stored yet (or a "missing" answer expired). */
    suspend fun cachedLyrics(songId: String): List<LyricLine>? = withContext(Dispatchers.IO) {
        val entry = db?.lyrics(songId) ?: return@withContext null
        val expired = System.currentTimeMillis() - entry.fetchedAt > MISSING_RETRY_MS
        // "Nothing on the server" from indexing must not block the online lookup.
        if (entry.body.isEmpty() && (!entry.onlineChecked || expired)) null
        else toLines(entry.body, entry.synced)
    }

    suspend fun lyricsAreStale(songId: String): Boolean = withContext(Dispatchers.IO) {
        val entry = db?.lyrics(songId) ?: return@withContext false
        System.currentTimeMillis() - entry.fetchedAt > LYRICS_REFRESH_MS
    }

    /**
     * Asks Navidrome, then optionally LRCLIB, and stores the answer. A failed request is
     * never stored as "no lyrics", and never overwrites a previously cached copy.
     */
    suspend fun fetchLyrics(song: Song, useOnlineFallback: Boolean = true): List<LyricLine> =
        withContext(Dispatchers.IO) {
            val target = db
            var failure: Exception? = null
            var lines = emptyList<LyricLine>()
            if (!song.isYoutube) {
                try { lines = serverLyrics(song) }
                catch (e: CancellationException) { throw e }
                catch (e: Exception) { failure = e }
            }
            if (lines.isEmpty() && useOnlineFallback) {
                try { lines = lrcLibLyrics(song) }
                catch (e: CancellationException) { throw e }
                catch (e: Exception) { failure = e }
            }
            if (lines.isEmpty()) {
                failure?.let { throw it }
                val previous = target?.lyrics(song.id)
                if (previous != null && previous.body.isNotEmpty()) {
                    // The server-only indexer must not erase lyrics found online earlier.
                    if (!useOnlineFallback) {
                        target.putLyrics(previous.copy(fetchedAt = System.currentTimeMillis()))
                        return@withContext toLines(previous.body, previous.synced)
                    }
                }
            }
            if (target != null) store(target, song, lines, useOnlineFallback)
            lines
        }

    private suspend fun store(target: SmartDb, song: Song, lines: List<LyricLine>, onlineChecked: Boolean) {
        val synced = lines.any { it.timeMs != Long.MAX_VALUE }
        val body = if (synced) toLrc(lines.filter { it.timeMs != Long.MAX_VALUE }) else lines.joinToString("\n") { it.text }
        val changed = target.lyrics(song.id)?.body != body
        target.putLyrics(CachedLyrics(song.id, song, body, synced, System.currentTimeMillis(), onlineChecked))
        if (!changed) return
        indexMutex.withLock {
            if (indexLoaded && db === target) engine.put(song.id, lines.map { it.text })
        }
        _revision.value++
    }

    private suspend fun serverLyrics(song: Song): List<LyricLine> {
        val api = SubsonicClient.getApi()
        var failure: Exception? = null
        try {
            val body = api.getLyricsBySongId(song.id).subsonicResponse
            if (body.status == "ok") {
                val sets = body.lyricsList?.structuredLyrics.orEmpty().filter { !it.line.isNullOrEmpty() }
                val best = sets.firstOrNull { it.synced == true } ?: sets.firstOrNull()
                if (best != null) {
                    val timed = best.synced == true
                    val lines = best.line.orEmpty().mapNotNull { l ->
                        val text = l.value?.trim().orEmpty()
                        val start = l.start
                        when {
                            text.isEmpty() -> null
                            timed -> start?.let { LyricLine(it, text) }
                            else -> LyricLine(Long.MAX_VALUE, text)
                        }
                    }
                    if (lines.isNotEmpty()) return lines
                }
                val plain = body.lyricsList?.lyrics?.value.orEmpty()
                if (plain.isNotBlank()) return LrcParser.parse(plain).ifEmpty { toLines(plain, false) }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failure = e
        }
        val fallback = api.getLyrics(artist = song.artist, title = song.title).subsonicResponse
        val plain = fallback.lyrics?.value.orEmpty()
        val lines = LrcParser.parse(plain).ifEmpty { toLines(plain, false) }
        if (lines.isEmpty()) failure?.let { throw it }
        return lines
    }

    private val lyricsHttp = OkHttpClient.Builder()
        .callTimeout(12, TimeUnit.SECONDS)
        .connectTimeout(8, TimeUnit.SECONDS)
        .build()

    /** Optional LRCLIB fallback for YouTube tracks and tracks without server lyrics. */
    private fun lrcLibLyrics(song: Song): List<LyricLine> {
        val title = URLEncoder.encode(song.title, Charsets.UTF_8.name())
        val artist = URLEncoder.encode(song.artist.orEmpty(), Charsets.UTF_8.name())
        val request = Request.Builder()
            .url("https://lrclib.net/api/search?track_name=$title&artist_name=$artist")
            .header("User-Agent", "SKMusicPlayer/1.5.1")
            .header("Accept", "application/json")
            .build()
        lyricsHttp.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IllegalStateException("Lyrics lookup failed (HTTP ${response.code})")
            val body = response.body?.string().orEmpty()
            if (body.isBlank()) return emptyList()
            val candidates = JsonParser.parseString(body).asJsonArray.mapNotNull { it.takeIf { e -> e.isJsonObject }?.asJsonObject }
            val duration = song.duration?.toDouble()
            fun text(o: com.google.gson.JsonObject, name: String) =
                o.get(name)?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
            val best = candidates.sortedBy { c ->
                val d = c.get("duration")?.takeIf { it.isJsonPrimitive }?.asDouble
                if (duration != null && d != null) kotlin.math.abs(duration - d) else Double.MAX_VALUE
            }.firstOrNull { text(it, "syncedLyrics").isNotBlank() || text(it, "plainLyrics").isNotBlank() }
                ?: return emptyList()
            return LrcParser.parse(text(best, "syncedLyrics")).filter { it.text.isNotBlank() }
                .ifEmpty { toLines(text(best, "plainLyrics"), false) }
        }
    }

    suspend fun removeLyrics(songId: String) = withContext(Dispatchers.IO) {
        db?.deleteLyrics(songId)
        indexMutex.withLock { engine.remove(songId) }
        _revision.value++
    }

    suspend fun clearLyrics() = withContext(Dispatchers.IO) {
        db?.clearLyrics()
        indexMutex.withLock { engine.clear() }
        _revision.value++
    }

    suspend fun searchLyrics(query: String): List<LyricsHit> = withContext(Dispatchers.Default) {
        val target = db ?: return@withContext emptyList()
        indexMutex.withLock {
            if (!indexLoaded) {
                engine.clear()
                for (entry in target.allLyrics()) {
                    currentCoroutineContext().ensureActive()
                    engine.put(entry.songId, toLines(entry.body, entry.synced).map { it.text })
                }
                indexLoaded = true
            }
        }
        engine.search(query).mapNotNull { match ->
            currentCoroutineContext().ensureActive()
            target.lyrics(match.songId)?.let { LyricsHit(it.song, match) }
        }
    }

    /**
     * Fetches server (embedded) lyrics for songs that are not cached yet, so they become
     * searchable. Returns false when it stopped early and should be run again.
     */
    suspend fun indexLibrary(timeLimitMs: Long): Boolean {
        val target = db ?: return true
        val songs = if (needsSync()) sync() else cachedSongs()
        val started = System.currentTimeMillis()
        var failures = 0
        for (song in songs) {
            currentCoroutineContext().ensureActive()
            if (db !== target) return true
            val entry = withContext(Dispatchers.IO) { target.lyrics(song.id) }
            val age = entry?.let { System.currentTimeMillis() - it.fetchedAt }
            if (age != null && age < LYRICS_REFRESH_MS) continue
            if (System.currentTimeMillis() - started > timeLimitMs) return false
            try {
                fetchLyrics(song, useOnlineFallback = false)
                failures = 0
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Stop when the server looks unreachable instead of failing on every song.
                if (++failures >= 5) throw e
            }
            delay(100)
        }
        return true
    }

    // Play history

    suspend fun recordPlay(song: Song) = withContext(Dispatchers.IO) {
        db?.recordPlay(song, System.currentTimeMillis())
    }

    suspend fun playStats(): List<PlayStat> = withContext(Dispatchers.IO) { db?.playStats().orEmpty() }

    // Storage management

    fun metadataBytes(): Long = db?.metadataBytes() ?: 0L
    fun lyricsBytes(): Long = db?.lyricsBytes() ?: 0L
    fun songCount(): Int = db?.songCount() ?: 0
    fun lyricsCount(): Int = db?.lyricsCount() ?: 0

    suspend fun clearMetadata() = withContext(Dispatchers.IO) {
        db?.clearSongs()
        setLastSync(0L)
    }
}
