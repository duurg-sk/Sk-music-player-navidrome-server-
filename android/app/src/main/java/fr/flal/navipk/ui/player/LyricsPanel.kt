package fr.flal.navipk.ui.player

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.flal.navipk.api.Song
import fr.flal.navipk.api.SubsonicClient
import fr.flal.navipk.api.isYoutube
import fr.flal.navipk.player.LrcParser
import fr.flal.navipk.player.LyricLine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun LyricsPanel(song: Song?, positionMs: Long) {
    var lines by remember(song?.id) { mutableStateOf<List<LyricLine>>(emptyList()) }
    var loading by remember(song?.id) { mutableStateOf(false) }
    var error by remember(song?.id) { mutableStateOf(false) }

    LaunchedEffect(song?.id) {
        lines = emptyList()
        error = false
        val current = song ?: return@LaunchedEffect
        if (current.isYoutube) return@LaunchedEffect
        loading = true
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
                    plain.lineSequence().map { LyricLine(0L, it) }.filter { it.text.isNotBlank() }.toList()
                }
            }
            if (lines.isEmpty()) {
                val fallback = withContext(Dispatchers.IO) {
                    SubsonicClient.getApi().getLyrics(artist = current.artist, title = current.title).subsonicResponse
                }
                val plain = fallback.lyrics?.value.orEmpty()
                lines = LrcParser.parse(plain).ifEmpty {
                    plain.lineSequence().map { LyricLine(0L, it) }.filter { it.text.isNotBlank() }.toList()
                }
            }
        } catch (_: Exception) {
            error = true
        } finally {
            loading = false
        }
    }

    val activeIndex = lines.indexOfLast { it.timeMs <= positionMs }.coerceAtLeast(0)
    val listState = rememberLazyListState()
    LaunchedEffect(activeIndex, lines.size) {
        if (lines.isNotEmpty()) listState.animateScrollToItem((activeIndex + 1).coerceAtMost(lines.size))
    }
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxWidth().heightIn(max = 170.dp)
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
                Text(
                    text = line.text,
                    modifier = Modifier.fillMaxWidth(),
                    color = if (index == activeIndex) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = if (index == activeIndex) 17.sp else 14.sp,
                    fontWeight = if (index == activeIndex) FontWeight.Bold else FontWeight.Normal,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}
