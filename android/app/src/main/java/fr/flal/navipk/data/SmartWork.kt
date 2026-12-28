package fr.flal.navipk.data

import android.content.Context
import android.net.ConnectivityManager
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import fr.flal.navipk.api.SubsonicClient
import fr.flal.navipk.player.PlayerManager
import fr.flal.navipk.search.SmartDownloadPlanner
import kotlinx.coroutines.CancellationException
import java.util.concurrent.TimeUnit

/** Scheduling for Smart Downloads and lyrics indexing. WorkManager prevents duplicate jobs. */
object SmartWork {
    private const val PERIODIC = "smart-downloads"
    private const val NOW = "smart-downloads-now"
    private const val INDEX = "lyrics-index"

    /** Configures everything a background worker needs when no activity is running. */
    fun prepare(context: Context): PreferencesManager? {
        val preferences = PreferencesManager(context.applicationContext)
        if (!preferences.isLoggedIn()) return null
        CacheManager.init(context.applicationContext)
        // Reconfiguring would change the token under a running player, so only do it when needed.
        if (!SubsonicClient.isConfigured()) {
            SubsonicClient.configure(preferences.getServerUrl(), preferences.getUsername(), preferences.getPassword())
        }
        MusicLibrary.open(context.applicationContext, preferences.getServerUrl(), preferences.getUsername())
        return preferences
    }

    private fun constraints(wifiOnly: Boolean) = Constraints.Builder()
        .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
        .setRequiresBatteryNotLow(true)
        .build()

    /** Call on start-up and whenever Smart Download settings change. */
    fun schedule(context: Context, preferences: PreferencesManager) {
        val work = WorkManager.getInstance(context)
        if (!preferences.isSmartDownloadsEnabled()) {
            work.cancelUniqueWork(PERIODIC)
            work.cancelUniqueWork(NOW)
            return
        }
        val rules = constraints(preferences.isSmartWifiOnly())
        work.enqueueUniquePeriodicWork(
            PERIODIC, ExistingPeriodicWorkPolicy.UPDATE,
            PeriodicWorkRequestBuilder<SmartDownloadWorker>(6, TimeUnit.HOURS).setConstraints(rules).build()
        )
        work.enqueueUniqueWork(
            NOW, ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<SmartDownloadWorker>().setConstraints(rules).build()
        )
    }

    /** Automatic indexing waits for Wi-Fi; a user request runs on any connection. */
    fun indexLyrics(context: Context, userRequested: Boolean, continuation: Boolean = false) {
        val policy = when {
            continuation -> ExistingWorkPolicy.APPEND_OR_REPLACE
            userRequested -> ExistingWorkPolicy.REPLACE
            else -> ExistingWorkPolicy.KEEP
        }
        WorkManager.getInstance(context).enqueueUniqueWork(
            INDEX, policy,
            OneTimeWorkRequestBuilder<LyricsIndexWorker>()
                .setConstraints(constraints(wifiOnly = !userRequested))
                .setInputData(androidx.work.workDataOf("user" to userRequested))
                .build()
        )
    }

    fun cancelAll(context: Context) {
        val work = WorkManager.getInstance(context)
        listOf(PERIODIC, NOW, INDEX).forEach(work::cancelUniqueWork)
    }
}

class SmartDownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val preferences = SmartWork.prepare(applicationContext) ?: return Result.success()
        if (!preferences.isSmartDownloadsEnabled()) return Result.success()
        return try {
            run(preferences)
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.w("SmartDownloads", "Run failed", e)
            Result.retry()
        }
    }

    private suspend fun run(preferences: PreferencesManager) {
        val stats = MusicLibrary.playStats()
        val songs = stats.associate { it.song.id to it.song }
        val entries = CacheManager.getCachedSongs()
        val candidates = stats.map {
            val estimated = it.song.size ?: ((it.song.duration ?: 240) * (it.song.bitRate ?: 320) * 125L)
            SmartDownloadPlanner.Candidate(it.song.id, it.plays, it.lastPlayedAt, estimated)
        }
        val player = PlayerManager.state.value
        val plan = SmartDownloadPlanner.plan(
            candidates = candidates,
            existingSmart = entries.filter { it.smart }
                .map { SmartDownloadPlanner.Existing(it.songId, CacheManager.fileSize(it.songId)) },
            manualIds = entries.filterNot { it.smart }.map { it.songId }.toSet(),
            protectedIds = (player.queue.map { it.id } + listOfNotNull(player.currentSong?.id)).toSet(),
            rules = SmartDownloadPlanner.Rules(
                maxBytes = preferences.getSmartMaxMb() * 1024L * 1024L,
                maxSongs = preferences.getSmartMaxSongs(),
                includeRecent = preferences.isSmartRecentEnabled(),
                includeFrequent = preferences.isSmartFrequentEnabled(),
                minPlays = preferences.getSmartMinPlays(),
                autoCleanup = preferences.isSmartCleanupEnabled()
            ),
            now = System.currentTimeMillis()
        )
        plan.remove.forEach(CacheManager::evictSmart)

        val connectivity = applicationContext.getSystemService(ConnectivityManager::class.java)
        val started = System.currentTimeMillis()
        for (id in plan.download) {
            // Android limits a worker to ten minutes; the rest is picked up on the next run.
            if (System.currentTimeMillis() - started > 8 * 60_000L) break
            if (preferences.isSmartWifiOnly() && connectivity.isActiveNetworkMetered) break
            val song = songs[id] ?: continue
            val job = CacheManager.enqueueSmartDownload(song) ?: continue
            try {
                job.join()
            } catch (e: CancellationException) {
                CacheManager.cancelDownload(id)
                throw e
            }
        }
    }
}

class LyricsIndexWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        SmartWork.prepare(applicationContext) ?: return Result.success()
        return try {
            if (!MusicLibrary.indexLibrary(timeLimitMs = 8 * 60_000L)) {
                SmartWork.indexLyrics(applicationContext, inputData.getBoolean("user", false), continuation = true)
            }
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.w("LyricsIndex", "Indexing stopped", e)
            if (runAttemptCount < 3) Result.retry() else Result.success()
        }
    }
}
