package fr.flal.navipk.data

import android.content.Context
import coil.Coil
import coil.ImageLoader
import coil.annotation.ExperimentalCoilApi
import coil.disk.DiskCache
import coil.intercept.Interceptor
import coil.memory.MemoryCache
import coil.request.ImageResult
import okhttp3.Dispatcher
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import java.io.File

/**
 * Persistent artwork cache. Navidrome cover URLs carry a per-session login token and a size,
 * so without a stable key the same picture would be downloaded again and again.
 */
object Artwork {
    private const val SIZE = "500"

    private object StableCovers : Interceptor {
        override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
            val request = chain.request
            val url = (request.data as? String)?.toHttpUrlOrNull()
            val id = url?.takeIf { it.encodedPath.endsWith("/rest/getCoverArt.view") }?.queryParameter("id")
                ?: return chain.proceed(request)
            val key = "cover:${url.host}:${url.port}:$id"
            // One download at one size serves the list, queue and player; Coil downsamples it.
            val stable = request.newBuilder()
                .data(url.newBuilder().setQueryParameter("size", SIZE).build().toString())
                .diskCacheKey(key)
                .memoryCacheKey("$key:${chain.size}")
                .build()
            return chain.proceed(stable)
        }
    }

    fun install(context: Context, maxMb: Int) {
        val app = context.applicationContext
        val networkDispatcher = Dispatcher().apply {
            // Navidrome recommends keeping concurrent cover-art requests at four or fewer.
            maxRequests = 4
            maxRequestsPerHost = 3
        }
        // The previous 128 MB cache used token-based keys that can never be hit again.
        File(app.cacheDir, "navipk-artwork").takeIf { it.exists() }?.deleteRecursively()
        Coil.setImageLoader(
            ImageLoader.Builder(app)
                .okHttpClient { OkHttpClient.Builder().dispatcher(networkDispatcher).build() }
                .components { add(StableCovers) }
                .respectCacheHeaders(false)
                .memoryCache { MemoryCache.Builder(app).maxSizePercent(0.20).build() }
                .diskCache {
                    DiskCache.Builder()
                        .directory(File(app.filesDir, "artwork"))
                        .maxSizeBytes(maxMb * 1024L * 1024L)
                        .build()
                }
                .build()
        )
    }

    @OptIn(ExperimentalCoilApi::class)
    fun sizeBytes(context: Context): Long = Coil.imageLoader(context).diskCache?.size ?: 0L

    @OptIn(ExperimentalCoilApi::class)
    fun clear(context: Context) {
        val loader = Coil.imageLoader(context)
        loader.memoryCache?.clear()
        loader.diskCache?.clear()
    }
}
