package fr.flal.navipk.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.flal.navipk.api.Song
import fr.flal.navipk.data.CacheManager
import fr.flal.navipk.data.PreferencesManager
import fr.flal.navipk.player.PlayerManager
import fr.flal.navipk.ui.theme.*

private data class CacheSizeOption(val label: String, val sizeMb: Int)

private val cacheSizeOptions = listOf(
    CacheSizeOption("512 MB", 512),
    CacheSizeOption("1 GB", 1024),
    CacheSizeOption("2 GB", 2048),
    CacheSizeOption("5 GB", 5120),
    CacheSizeOption("10 GB", 10240),
    CacheSizeOption("Unlimited", 0)
)

@Composable
fun DownloadsScreen(
    onPlaySong: (Song, List<Song>) -> Unit,
    preferencesManager: PreferencesManager
) {
    val cachedIds by CacheManager.cachedSongIds.collectAsState()
    val activeDownloads by CacheManager.downloadTasks.collectAsState()
    val downloadProgress by CacheManager.downloadProgress.collectAsState()
    val downloadStates by CacheManager.downloadStates.collectAsState()
    val downloadErrors by CacheManager.downloadErrors.collectAsState()
    val entries = remember(cachedIds) { CacheManager.getCachedSongs() }
    val songs = remember(entries) { entries.map { CacheManager.toSong(it) } }
    val cacheSize = remember(cachedIds) { CacheManager.getCacheSizeBytes() }
    var currentMaxMb by remember { mutableIntStateOf(preferencesManager.getMaxCacheSizeMb()) }

    val limitText = if (currentMaxMb == 0) "Unlimited"
    else cacheSizeOptions.find { it.sizeMb == currentMaxMb }?.label ?: "${currentMaxMb} MB"

    LazyColumn(
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxSize()
            .background(NearBlack)
    ) {
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(SurfaceVariantDark)
                    .border(1.dp, SkCardBorder, RoundedCornerShape(22.dp))
                    .padding(14.dp)
            ) {
                Text(
                    text = "Storage & Offline Cache",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = AccentBlue
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Cache: ${formatSize(cacheSize)} — ${songs.size} tracks — Limit: $limitText",
                    fontSize = 12.sp,
                    color = TextSecondary
                )

                if (songs.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = { onPlaySong(songs.first(), songs) },
                            colors = ButtonDefaults.buttonColors(containerColor = AccentBlueDark),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Play All")
                        }
                        OutlinedButton(
                            onClick = { PlayerManager.shufflePlay(songs) },
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Shuffle, contentDescription = null, modifier = Modifier.size(18.dp), tint = TextPrimary)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Shuffle", color = TextPrimary)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedButton(
                    onClick = { CacheManager.clearCache() },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = AccentRose
                    )
                ) {
                    Icon(Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Clear Cache")
                }
            }
        }

        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(SurfaceVariantDark)
                    .border(1.dp, SkCardBorder, RoundedCornerShape(22.dp))
                    .padding(vertical = 10.dp)
            ) {
                Text(
                    text = "Max Cache Size",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                )

                cacheSizeOptions.forEach { option ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                currentMaxMb = option.sizeMb
                                preferencesManager.setMaxCacheSizeMb(option.sizeMb)
                                CacheManager.setMaxCacheSizeMb(option.sizeMb)
                            }
                            .padding(horizontal = 12.dp, vertical = 2.dp)
                    ) {
                        RadioButton(
                            selected = currentMaxMb == option.sizeMb,
                            onClick = {
                                currentMaxMb = option.sizeMb
                                preferencesManager.setMaxCacheSizeMb(option.sizeMb)
                                CacheManager.setMaxCacheSizeMb(option.sizeMb)
                            },
                            colors = RadioButtonDefaults.colors(selectedColor = AccentBlue)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(option.label, fontSize = 13.sp, color = TextPrimary)
                    }
                }
            }
        }

        if (activeDownloads.isNotEmpty()) {
            item {
                Column(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
                        .background(SurfaceVariantDark).border(1.dp, SkCardBorder, RoundedCornerShape(20.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("Download activity", color = AccentBlue, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    activeDownloads.values.forEach { song ->
                        val progress = downloadProgress[song.id]
                        val failed = downloadStates[song.id] == fr.flal.navipk.data.DownloadState.ERROR
                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(song.title, color = TextPrimary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(song.artist ?: "Unknown Artist", color = TextSecondary, fontSize = 11.sp, maxLines = 1)
                                }
                                TextButton(
                                    onClick = {
                                        if (failed) CacheManager.retryDownload(song)
                                        else CacheManager.cancelDownload(song.id)
                                    }
                                ) {
                                    Text(if (failed) "Retry" else "Cancel", color = if (failed) AccentBlue else AccentRose)
                                }
                            }
                            if (failed) {
                                Text(
                                    downloadErrors[song.id] ?: "Download failed",
                                    color = AccentRose,
                                    fontSize = 10.sp
                                )
                            } else {
                                LinearProgressIndicator(
                                    progress = { progress?.fraction ?: 0f },
                                    modifier = Modifier.fillMaxWidth(),
                                    color = AccentBlue
                                )
                                Text(
                                    progress?.let {
                                        if (it.totalBytes > 0L) "%.1f / %.1f MB".format(
                                            it.downloadedBytes / 1048576.0, it.totalBytes / 1048576.0
                                        ) else "%.1f MB".format(it.downloadedBytes / 1048576.0)
                                    } ?: "Preparing…",
                                    color = TextSecondary,
                                    fontSize = 10.sp
                                )
                            }
                        }
                    }
                }
            }
        }

        if (songs.isEmpty()) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(28.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("No downloaded tracks", fontSize = 14.sp, color = TextSecondary)
                }
            }
        }

        itemsIndexed(songs) { index, song ->
            ListItem(
                colors = ListItemDefaults.colors(
                    containerColor = CardDark,
                    headlineColor = TextPrimary,
                    supportingColor = TextSecondary
                ),
                headlineContent = {
                    Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                supportingContent = {
                    Text(song.artist ?: "Unknown Artist", maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                leadingContent = {
                    Text(
                        "${index + 1}",
                        fontSize = 12.sp,
                        color = TextSecondary
                    )
                },
                trailingContent = {
                    IconButton(onClick = { CacheManager.removeSong(song.id) }) {
                        Icon(
                            Icons.Default.Delete,
                            contentDescription = "Delete",
                            tint = AccentRose
                        )
                    }
                },
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .border(1.dp, SkCardBorder, RoundedCornerShape(16.dp))
                    .clickable { onPlaySong(song, songs) }
            )
        }
    }
}

private fun formatSize(bytes: Long): String {
    return when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "%.1f KB".format(bytes / 1024.0)
        bytes < 1024 * 1024 * 1024 -> "%.1f MB".format(bytes / (1024.0 * 1024))
        else -> "%.2f GB".format(bytes / (1024.0 * 1024 * 1024))
    }
}
