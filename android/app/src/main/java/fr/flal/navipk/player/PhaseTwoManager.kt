package fr.flal.navipk.player

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import fr.flal.navipk.api.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Durable playback extras: history, queue snapshot and a sleep timer independent of Compose. */
object PhaseTwoManager {
    data class HistoryEntry(val song: Song, val playedAt: Long, val positionMs: Long)
    data class QueueSnapshot(
        val songs: List<Song>,
        val currentIndex: Int,
        val positionMs: Long,
        val repeatMode: Int,
        val shuffled: Boolean,
        val wasPlaying: Boolean = false,
        val originalQueue: List<Song>? = null
    )
    data class SleepTimer(
        val deadlineMillis: Long,
        val endOfTrack: Boolean,
        val remainingTracks: Int? = null
    )
    data class SavedMediaQueue(
        val id: String,
        val name: String,
        val snapshot: QueueSnapshot,
        val updatedAt: Long
    )

    private val gson = Gson()
    private lateinit var preferences: android.content.SharedPreferences
    private val scope = CoroutineScope(Dispatchers.Main)
    private var timerJob: Job? = null
    private val _sleepTimer = MutableStateFlow<SleepTimer?>(null)
    val sleepTimer: StateFlow<SleepTimer?> = _sleepTimer.asStateFlow()
    private val _mediaQueues = MutableStateFlow<List<SavedMediaQueue>>(emptyList())
    val mediaQueues: StateFlow<List<SavedMediaQueue>> = _mediaQueues.asStateFlow()
    private val _activeMediaQueueId = MutableStateFlow<String?>(null)
    val activeMediaQueueId: StateFlow<String?> = _activeMediaQueueId.asStateFlow()

    fun init(context: Context) {
        if (::preferences.isInitialized) return
        preferences = context.applicationContext.getSharedPreferences("phase_two_player", Context.MODE_PRIVATE)
        val timerJson = preferences.getString("sleep_timer", null)
        _sleepTimer.value = timerJson?.let { runCatching { gson.fromJson(it, SleepTimer::class.java) }.getOrNull() }
        val queueType = object : TypeToken<List<SavedMediaQueue>>() {}.type
        _mediaQueues.value = runCatching {
            gson.fromJson<List<SavedMediaQueue>>(preferences.getString("media_queues", "[]"), queueType) ?: emptyList()
        }.getOrDefault(emptyList()).sortedByDescending { it.updatedAt }.take(15)
        _activeMediaQueueId.value = preferences.getString("active_media_queue_id", null)
            ?.takeIf { id -> _mediaQueues.value.any { it.id == id } }
            ?: _mediaQueues.value.firstOrNull()?.id
        _sleepTimer.value?.let { timer ->
            if (timer.remainingTracks != null) {
                // Track-count timers are advanced by playback transitions, not wall-clock time.
            } else if (!timer.endOfTrack && timer.deadlineMillis <= System.currentTimeMillis()) {
                clearSleepTimer()
            } else if (!timer.endOfTrack) {
                startTimer(timer)
            }
        }
    }

    fun addHistory(song: Song, positionMs: Long = 0L) {
        if (!::preferences.isInitialized) return
        val type = object : TypeToken<List<HistoryEntry>>() {}.type
        val old: List<HistoryEntry> = runCatching {
            gson.fromJson<List<HistoryEntry>>(preferences.getString("history", "[]"), type) ?: emptyList()
        }.getOrDefault(emptyList())
        val next = (listOf(HistoryEntry(song, System.currentTimeMillis(), positionMs)) +
            old.filterNot { it.song.id == song.id }).take(500)
        preferences.edit().putString("history", gson.toJson(next)).apply()
    }

    fun getHistory(): List<HistoryEntry> {
        if (!::preferences.isInitialized) return emptyList()
        val type = object : TypeToken<List<HistoryEntry>>() {}.type
        return runCatching {
            gson.fromJson<List<HistoryEntry>>(preferences.getString("history", "[]"), type) ?: emptyList()
        }.getOrDefault(emptyList())
    }

    fun saveQueue(snapshot: QueueSnapshot) {
        if (!::preferences.isInitialized) return
        preferences.edit().putString("queue", gson.toJson(snapshot)).apply()
        val activeId = _activeMediaQueueId.value
        val existing = _mediaQueues.value.firstOrNull { it.id == activeId }
        if (existing == null) {
            startNewMediaQueue(snapshot, defaultQueueName(snapshot))
        } else {
            _mediaQueues.value = (_mediaQueues.value.filterNot { it.id == existing.id } +
                existing.copy(snapshot = snapshot, updatedAt = System.currentTimeMillis()))
                .sortedByDescending { it.updatedAt }.take(15)
            persistMediaQueues()
        }
    }

    fun startNewMediaQueue(snapshot: QueueSnapshot, name: String = defaultQueueName(snapshot)): String {
        val id = java.util.UUID.randomUUID().toString()
        val cleanName = name.trim().ifBlank { "Queue ${_mediaQueues.value.size + 1}" }
        _mediaQueues.value = (listOf(SavedMediaQueue(id, cleanName, snapshot, System.currentTimeMillis())) + _mediaQueues.value)
            .take(15)
        _activeMediaQueueId.value = id
        persistMediaQueues()
        return id
    }

    fun getMediaQueueSnapshot(id: String): QueueSnapshot? =
        _mediaQueues.value.firstOrNull { it.id == id }?.snapshot

    fun activateMediaQueue(id: String): QueueSnapshot? {
        val queue = _mediaQueues.value.firstOrNull { it.id == id } ?: return null
        _activeMediaQueueId.value = id
        persistMediaQueues()
        return queue.snapshot
    }

    fun renameMediaQueue(id: String, name: String) {
        val cleanName = name.trim()
        if (cleanName.isBlank()) return
        _mediaQueues.value = _mediaQueues.value.map { if (it.id == id) it.copy(name = cleanName) else it }
        persistMediaQueues()
    }

    fun deleteMediaQueue(id: String) {
        if (_activeMediaQueueId.value == id) return
        _mediaQueues.value = _mediaQueues.value.filterNot { it.id == id }
        persistMediaQueues()
    }

    fun getActiveQueueSnapshot(): QueueSnapshot? =
        _mediaQueues.value.firstOrNull { it.id == _activeMediaQueueId.value }?.snapshot ?: getQueue()

    private fun defaultQueueName(snapshot: QueueSnapshot): String {
        val current = snapshot.songs.getOrNull(snapshot.currentIndex)
        return current?.album?.takeIf { it.isNotBlank() }
            ?: current?.artist?.takeIf { it.isNotBlank() }?.let { "$it mix" }
            ?: "Music queue"
    }

    private fun persistMediaQueues() {
        if (!::preferences.isInitialized) return
        preferences.edit()
            .putString("media_queues", gson.toJson(_mediaQueues.value))
            .putString("active_media_queue_id", _activeMediaQueueId.value)
            .apply()
    }

    fun getQueue(): QueueSnapshot? {
        if (!::preferences.isInitialized) return null
        return runCatching { gson.fromJson(preferences.getString("queue", null), QueueSnapshot::class.java) }.getOrNull()
    }

    fun setSleepTimer(minutes: Int) {
        require(minutes > 0)
        val timer = SleepTimer(System.currentTimeMillis() + minutes * 60_000L, false)
        _sleepTimer.value = timer
        preferences.edit().putString("sleep_timer", gson.toJson(timer)).apply()
        startTimer(timer)
    }

    fun setSleepAfterTracks(tracks: Int) {
        require(tracks > 0)
        timerJob?.cancel()
        val timer = SleepTimer(0L, false, tracks)
        _sleepTimer.value = timer
        preferences.edit().putString("sleep_timer", gson.toJson(timer)).apply()
    }

    fun setSleepAtEndOfTrack() {
        val timer = SleepTimer(0L, true)
        _sleepTimer.value = timer
        preferences.edit().putString("sleep_timer", gson.toJson(timer)).apply()
        timerJob?.cancel()
    }

    fun onTrackEnded(): Boolean {
        val timer = _sleepTimer.value ?: return false
        if (timer.endOfTrack) {
            PlayerManager.pauseForSleepTimer()
            clearSleepTimer()
            return true
        }
        val remaining = timer.remainingTracks ?: return false
        if (remaining <= 1) {
            PlayerManager.pauseForSleepTimer()
            clearSleepTimer()
            return true
        }
        val updated = timer.copy(remainingTracks = remaining - 1)
        _sleepTimer.value = updated
        if (::preferences.isInitialized) preferences.edit().putString("sleep_timer", gson.toJson(updated)).apply()
        return false
    }

    fun clearSleepTimer() {
        timerJob?.cancel()
        timerJob = null
        _sleepTimer.value = null
        if (::preferences.isInitialized) preferences.edit().remove("sleep_timer").apply()
    }

    private fun startTimer(timer: SleepTimer) {
        timerJob?.cancel()
        timerJob = scope.launch {
            val remaining = (timer.deadlineMillis - System.currentTimeMillis()).coerceAtLeast(0L)
            delay(remaining)
            if (_sleepTimer.value == timer) {
                PlayerManager.pauseForSleepTimer()
                clearSleepTimer()
            }
        }
    }
}

/** Parses standard LRC timestamps into seekable lyric lines. */
data class LyricLine(val timeMs: Long, val text: String)

object LrcParser {
    private val timestamp = Regex("\\[(\\d{1,2}):(\\d{2})(?:\\.(\\d{1,3}))?\\]")
    fun parse(raw: String): List<LyricLine> = raw.lineSequence().flatMap { line ->
        val matches = timestamp.findAll(line).toList()
        val text = line.replace(timestamp, "").trim()
        matches.mapNotNull { match ->
            val minutes = match.groupValues[1].toLongOrNull() ?: return@mapNotNull null
            val seconds = match.groupValues[2].toLongOrNull() ?: return@mapNotNull null
            val fraction = match.groupValues[3].padEnd(3, '0').take(3).toLongOrNull() ?: 0L
            LyricLine((minutes * 60L + seconds) * 1000L + fraction, text)
        }
    }.sortedBy { it.timeMs }.toList()
}
