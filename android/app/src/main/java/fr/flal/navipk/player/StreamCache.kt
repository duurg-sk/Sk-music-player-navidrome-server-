package fr.flal.navipk.player

import android.content.Context
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSink
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSink
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheEvictor
import androidx.media3.datasource.cache.CacheSpan
import androidx.media3.datasource.cache.SimpleCache
import fr.flal.navipk.data.PreferencesManager
import java.io.File
import java.util.TreeSet

/**
 * Temporary cache of streamed Navidrome audio. It is separate from downloads: it lives in
 * cacheDir, is trimmed least-recently-used first and may be cleared by Android.
 */
object StreamCache {
    private const val EXPIRY_MS = 30L * 86_400_000L
    private const val MIN_FREE_BYTES = 300L * 1024L * 1024L

    private var cache: SimpleCache? = null
    private lateinit var directory: File
    private val evictor = LruEvictor()
    @Volatile private var enabled = true
    @Volatile private var currentKey: String? = null

    @Synchronized
    fun init(context: Context, preferences: PreferencesManager) {
        enabled = preferences.isAudioCacheEnabled()
        evictor.maxBytes = preferences.getAudioCacheMb() * 1024L * 1024L
        if (cache != null) return
        directory = File(context.cacheDir, "stream-audio")
        cache = runCatching {
            SimpleCache(directory, evictor, StandaloneDatabaseProvider(context.applicationContext))
        }.getOrNull()
        if (preferences.isAutoCleanupEnabled()) removeExpired()
    }

    fun setEnabled(value: Boolean) { enabled = value }

    fun setMaxMb(value: Int) {
        evictor.maxBytes = value * 1024L * 1024L
        cache?.let { evictor.trim(it, 0L) }
    }

    fun sizeBytes(): Long = cache?.cacheSpace ?: 0L

    /** Deletes everything except the track that is playing. */
    fun clear() {
        val c = cache ?: return
        c.keys.toList().filter { it != currentKey }.forEach { c.removeResource(it) }
    }

    /** Drops one song's cached bytes, for example after they failed to play. */
    fun invalidate(songId: String) {
        val c = cache ?: return
        c.keys.toList().filter { it.substringAfterLast('|') == songId }.forEach { c.removeResource(it) }
    }

    private fun removeExpired() {
        val c = cache ?: return
        val cutoff = System.currentTimeMillis() - EXPIRY_MS
        c.keys.toList().forEach { key ->
            if (c.getCachedSpans(key).all { it.lastTouchTimestamp < cutoff }) c.removeResource(key)
        }
    }

    /** Stream URLs carry a new login token each session, so key on server and song only. */
    private fun keyFor(uri: Uri): String? {
        if (uri.path?.endsWith("/rest/stream.view") != true) return null
        val id = uri.getQueryParameter("id") ?: return null
        return "${uri.authority}|${uri.getQueryParameter("u")}|$id"
    }

    /** Routes Navidrome streams through the cache; files and YouTube go straight through. */
    fun dataSourceFactory(upstream: DataSource.Factory): DataSource.Factory = DataSource.Factory {
        val direct = upstream.createDataSource()
        val c = cache
        val cached = c?.let {
            CacheDataSource.Factory()
                .setCache(it)
                .setUpstreamDataSourceFactory(upstream)
                .setCacheKeyFactory { spec -> keyFor(spec.uri) ?: spec.uri.toString() }
                .setCacheWriteDataSinkFactory { GuardedSink(CacheDataSink(it, CacheDataSink.DEFAULT_FRAGMENT_SIZE)) }
                .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
                .createDataSource()
        }
        RoutingDataSource(direct, cached)
    }

    private class RoutingDataSource(private val direct: DataSource, private val cached: DataSource?) : DataSource {
        private var active: DataSource = direct

        override fun addTransferListener(transferListener: TransferListener) {
            direct.addTransferListener(transferListener)
            cached?.addTransferListener(transferListener)
        }

        override fun open(dataSpec: DataSpec): Long {
            val key = keyFor(dataSpec.uri)
            active = if (key != null && cached != null && enabled) {
                currentKey = key
                cached
            } else direct
            return active.open(dataSpec)
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int) = active.read(buffer, offset, length)
        override fun getUri(): Uri? = active.uri
        override fun getResponseHeaders(): Map<String, List<String>> = active.responseHeaders
        override fun close() = active.close()
    }

    /**
     * Skips writing when the length is unknown (on-the-fly transcodes, whose bytes are not
     * stable enough to seek in later) or when the device is nearly full.
     */
    private class GuardedSink(private val sink: DataSink) : DataSink {
        private var writing = false

        override fun open(dataSpec: DataSpec) {
            writing = dataSpec.length != C.LENGTH_UNSET.toLong() && directory.usableSpace > MIN_FREE_BYTES
            if (writing) sink.open(dataSpec)
        }

        override fun write(buffer: ByteArray, offset: Int, length: Int) {
            if (writing) sink.write(buffer, offset, length)
        }

        override fun close() {
            if (writing) sink.close()
            writing = false
        }
    }

    /** Least-recently-used eviction with a limit that can change at runtime. */
    private class LruEvictor : CacheEvictor {
        @Volatile var maxBytes = 512L * 1024L * 1024L
        private val spans = TreeSet<CacheSpan> { a, b ->
            if (a.lastTouchTimestamp != b.lastTouchTimestamp) a.lastTouchTimestamp.compareTo(b.lastTouchTimestamp)
            else a.compareTo(b)
        }
        private var size = 0L

        override fun requiresCacheSpanTouches() = true
        override fun onCacheInitialized() = Unit

        override fun onStartFile(cache: Cache, key: String, position: Long, length: Long) {
            if (length != C.LENGTH_UNSET.toLong()) trim(cache, length)
        }

        override fun onSpanAdded(cache: Cache, span: CacheSpan) {
            synchronized(spans) { spans.add(span); size += span.length }
            trim(cache, 0L)
        }

        override fun onSpanRemoved(cache: Cache, span: CacheSpan) {
            synchronized(spans) { if (spans.remove(span)) size -= span.length }
        }

        override fun onSpanTouched(cache: Cache, oldSpan: CacheSpan, newSpan: CacheSpan) {
            onSpanRemoved(cache, oldSpan)
            onSpanAdded(cache, newSpan)
        }

        fun trim(cache: Cache, incoming: Long) {
            while (true) {
                val oldest = synchronized(spans) {
                    if (size + incoming <= maxBytes) null else spans.firstOrNull { it.key != currentKey }
                } ?: return
                cache.removeSpan(oldest)
                synchronized(spans) { if (spans.remove(oldest)) size -= oldest.length }
            }
        }
    }
}
