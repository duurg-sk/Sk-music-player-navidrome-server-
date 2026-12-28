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
import fr.flal.navipk.player.LyricLine
import fr.flal.navipk.data.MusicLibrary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment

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
    var reload by remember(song?.id) { mutableIntStateOf(0) }
    var removed by remember(song?.id) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(song?.id, reload) {
        lines = emptyList()
        error = false
        removed = false
        val current = song ?: return@LaunchedEffect
        loading = true
        try {
            val cached = MusicLibrary.cachedLyrics(current.id)
            if (cached != null) {
                lines = cached
                loading = false
                // Show the saved copy at once, then pick up changes on the server.
                if (MusicLibrary.lyricsAreStale(current.id)) {
                    val fresh = MusicLibrary.fetchLyrics(current)
                    if (fresh.isNotEmpty()) lines = fresh
                }
            } else {
                lines = MusicLibrary.fetchLyrics(current)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            error = lines.isEmpty()
        } finally {
            loading = false
        }
    }

    val hasSyncedLyrics = lines.any { it.timeMs != Long.MAX_VALUE }
    val activeIndex = if (hasSyncedLyrics) lines.indexOfLast { it.timeMs <= positionMs }.coerceAtLeast(0) else -1
    val listState = rememberLazyListState()
    LaunchedEffect(activeIndex, lines.size, hasSyncedLyrics) {
        if (hasSyncedLyrics && lines.isNotEmpty()) {
            val offset = -(listState.layoutInfo.viewportSize.height / 3)
            listState.animateScrollToItem((activeIndex + 1).coerceAtMost(lines.size), offset)
        }
    }
    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxWidth().heightIn(min = 240.dp, max = 520.dp)
    ) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Lyrics",
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                if (song != null && !loading && (lines.isNotEmpty() || removed)) {
                    TextButton(onClick = {
                        if (removed) reload++
                        else scope.launch {
                            MusicLibrary.removeLyrics(song.id)
                            removed = true
                        }
                    }) {
                        Text(if (removed) "Fetch again" else "Remove saved copy", fontSize = 11.sp)
                    }
                }
            }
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
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (isActiveLine) MaterialTheme.colorScheme.primary.copy(alpha = 0.13f)
                            else Color.Transparent
                        )
                        .then(if (line.timeMs != Long.MAX_VALUE) Modifier.clickable { onSeek(line.timeMs) } else Modifier)
                        .padding(vertical = 12.dp, horizontal = 12.dp),
                    color = if (isActiveLine) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                    fontSize = if (isActiveLine) (fontSizeSp + 5f).sp else fontSizeSp.sp,
                    fontWeight = if (isActiveLine) FontWeight.Bold else FontWeight.SemiBold,
                    textAlign = TextAlign.Start,
                    lineHeight = (fontSizeSp * 1.5f).sp
                )
            }
        }
    }
}

