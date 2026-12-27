package fr.flal.navipk.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.flal.navipk.api.Song
import fr.flal.navipk.api.SubsonicClient
import fr.flal.navipk.api.isYoutube
import com.google.gson.JsonParser
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import fr.flal.navipk.player.LrcParser
import fr.flal.navipk.player.LyricLine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun LyricsPanel(
    song: Song?,
    positionMs: Long,
    onSeek: (Long) -> Unit = {},
    fontSizeSp: Float = 18f,
    modifier: Modifier = Modifier
) {
    var lines by remember(song?.id) { mutableStateOf<List<LyricLine>>(emptyList()) }
    var loading by remember(song?.id) { mutableStateOf(false) }
    var error by remember(song?.id) { mutableStateOf(false) }

    LaunchedEffect(song?.id) {
        lines = emptyList()
        error = false
        val current = song ?: return@LaunchedEffect
        loading = true
        try {
            if (!current.isYoutube) {
                try {
                    val response = withContext(Dispatchers.IO) {
                        SubsonicClient.getApi().getLyricsBySongId(current.id).subsonicResponse
                    }
                    val structured = response.lyricsList?.structuredLyrics
                        ?.firstOrNull { it.synced == true && !it.line.isNullOrEmpty() }
                    val parsed = structured?.line.orEmpty().mapNotNull { lyric ->
                        val text = lyric.value?.trim().orEmpty()
                        val start = lyric.start
                        if (text.isBlank() || start == null) null else LyricLine(start, text)
                    }
                    lines = if (parsed.isNotEmpty()) parsed else {
                        val plain = response.lyricsList?.lyrics?.value.orEmpty()
                        LrcParser.parse(plain).ifEmpty {
                            plain.lineSequence().map { LyricLine(Long.MAX_VALUE, it) }.filter { it.text.isNotBlank() }.toList()
                        }
                    }
                    if (lines.isEmpty()) {
                        val fallback = withContext(Dispatchers.IO) {
                            SubsonicClient.getApi().getLyrics(artist = current.artist, title = current.title).subsonicResponse
                        }
                        val plain = fallback.lyrics?.value.orEmpty()
                        lines = LrcParser.parse(plain).ifEmpty {
                            plain.lineSequence().map { LyricLine(Long.MAX_VALUE, it) }.filter { it.text.isNotBlank() }.toList()
                        }
                    }
                } catch (_: Exception) {
                    // A missing server lyric is not fatal; try the optional online lookup below.
                }
            }
            if (lines.isEmpty()) lines = lookupLrcLib(current)
            error = lines.isEmpty()
        } catch (_: Exception) {
            error = true
        } finally {
            loading = false
        }
    }

    val hasSyncedLyrics = lines.any { it.timeMs != Long.MAX_VALUE }
    val activeIndex = if (hasSyncedLyrics) lines.indexOfLast { it.timeMs <= positionMs }.coerceAtLeast(0) else -1
    val listState = rememberLazyListState()
    LaunchedEffect(activeIndex, lines.size, hasSyncedLyrics) {
        if (hasSyncedLyrics && lines.isNotEmpty()) {
            listState.animateScrollToItem((activeIndex + 1).coerceAtMost(lines.size))
        }
    }
    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxWidth().heightIn(min = 240.dp, max = 520.dp)
    ) {
        item {
            Text(
                "LYRICS",
                color = MaterialTheme.colorScheme.primary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.4.sp
            )
        }
        when {
            loading -> item { CircularProgressIndicator() }
            lines.isEmpty() -> item {
                Text(
                    if (error) "Lyrics couldn't be loaded" else "No lyrics available",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
            }
            else -> itemsIndexed(lines) { index, line ->
                val isActiveLine = hasSyncedLyrics && index == activeIndex
                Text(
                    text = line.text,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(
                            if (isActiveLine) MaterialTheme.colorScheme.primary.copy(alpha = 0.13f)
                            else Color.Transparent
                        )
                        .then(if (line.timeMs != Long.MAX_VALUE) Modifier.clickable { onSeek(line.timeMs) } else Modifier)
                        .padding(vertical = 12.dp, horizontal = 12.dp),
                    color = if (isActiveLine) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                    fontSize = if (isActiveLine) (fontSizeSp + 3f).sp else fontSizeSp.sp,
                    fontWeight = if (isActiveLine) FontWeight.Bold else FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    lineHeight = (fontSizeSp * 1.45f).sp
                )
            }
        }
    }
}


private val lyricsHttpClient = OkHttpClient.Builder()
    .callTimeout(12, TimeUnit.SECONDS)
    .connectTimeout(8, TimeUnit.SECONDS)
    .build()

/** Optional LRCLIB fallback for YouTube tracks and tracks without server lyrics. */
private suspend fun lookupLrcLib(song: Song): List<LyricLine> = withContext(Dispatchers.IO) {
    val title = URLEncoder.encode(song.title, Charsets.UTF_8.name())
    val artist = URLEncoder.encode(song.artist.orEmpty(), Charsets.UTF_8.name())
    val url = "https://lrclib.net/api/search?track_name=$title&artist_name=$artist"
    val request = Request.Builder()
        .url(url)
        .header("User-Agent", "SKMusicPlayer/1.5.1")
        .header("Accept", "application/json")
        .build()
    lyricsHttpClient.newCall(request).execute().use { response ->
        if (!response.isSuccessful) return@withContext emptyList()
        val body = response.body?.string().orEmpty()
        if (body.isBlank()) return@withContext emptyList()
        val candidates = JsonParser.parseString(body).asJsonArray.mapNotNull { item ->
            item.takeIf { it.isJsonObject }?.asJsonObject
        }
        val duration = song.duration?.toDouble()
        val best = candidates.sortedBy { candidate ->
            val candidateDuration = candidate.get("duration")?.takeIf { it.isJsonPrimitive }?.asDouble
            if (duration != null && candidateDuration != null) kotlin.math.abs(duration - candidateDuration)
            else Double.MAX_VALUE
        }.firstOrNull { candidate ->
            candidate.get("syncedLyrics")?.takeIf { it.isJsonPrimitive }?.asString?.isNotBlank() == true ||
                candidate.get("plainLyrics")?.takeIf { it.isJsonPrimitive }?.asString?.isNotBlank() == true
        } ?: return@withContext emptyList()
        val synced = best.get("syncedLyrics")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
        val plain = best.get("plainLyrics")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
        LrcParser.parse(synced).ifEmpty {
            plain.lineSequence().map { LyricLine(0L, it) }.filter { it.text.isNotBlank() }.toList()
        }
    }
}
