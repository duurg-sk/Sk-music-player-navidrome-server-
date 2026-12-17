package fr.flal.navipk.player

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * In-app diagnostics for Navidrome playback reports.
 * Never store credentials, auth query parameters, or the server URL here.
 */
object PlaybackReportDiagnostics {
    const val CLIENT_ID = "NaviPK"
    const val USER_AGENT = "Mozilla/5.0 (Linux; Android 14) NaviPK/1.1.0"

    data class Entry(
        val time: String,
        val songId: String,
        val state: String,
        val positionMs: Long,
        val result: String,
        val detail: String
    ) {
        fun asLine(): String =
            "$time | $state | songId=$songId | positionMs=$positionMs | $result" +
                if (detail.isBlank()) "" else " | $detail"
    }

    private val lock = Any()
    private val formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
    private val _entries = MutableStateFlow<List<Entry>>(emptyList())
    val entries: StateFlow<List<Entry>> = _entries.asStateFlow()

    fun record(
        songId: String,
        state: String,
        positionMs: Long,
        result: String,
        detail: String = ""
    ) {
        val secretParameter = Regex("(?i)([?&](?:u|p|t|s|apiKey|token)=)[^&\\s]+")
        val safeDetail = secretParameter.replace(detail) { match ->
            match.groupValues[1] + "[REDACTED]"
        }.take(500)
        val entry = Entry(
            time = LocalDateTime.now().format(formatter),
            songId = songId,
            state = state,
            positionMs = positionMs,
            result = result,
            detail = safeDetail
        )
        synchronized(lock) {
            _entries.value = (_entries.value + entry).takeLast(100)
        }
    }

    fun exportText(): String {
        val snapshot = synchronized(lock) { _entries.value }
        return buildString {
            appendLine("sk Music Player - Navidrome playback report diagnostics")
            appendLine("Client ID: $CLIENT_ID")
            appendLine("User-Agent: $USER_AGENT")
            appendLine("Reports are sent to Navidrome; the server forwards eligible plays to ListenBrainz.")
            appendLine("Credentials and server URL are not included.")
            appendLine()
            if (snapshot.isEmpty()) {
                appendLine("No playback report has been recorded in this app session.")
            } else {
                snapshot.forEach { appendLine(it.asLine()) }
            }
        }
    }

    fun clear() {
        synchronized(lock) { _entries.value = emptyList() }
    }
}
